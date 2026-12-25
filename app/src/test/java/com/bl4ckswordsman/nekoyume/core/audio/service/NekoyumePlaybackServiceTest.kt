package com.bl4ckswordsman.nekoyume.core.audio.service

import androidx.media3.session.MediaSessionService
import com.bl4ckswordsman.nekoyume.core.audio.model.AudioMixState
import com.bl4ckswordsman.nekoyume.core.audio.model.SoundCategory
import com.bl4ckswordsman.nekoyume.core.audio.model.SoundTrack
import com.bl4ckswordsman.nekoyume.core.audio.model.TrackPlaybackState
import com.bl4ckswordsman.nekoyume.core.audio.model.TrackPlaybackStatus
import com.bl4ckswordsman.nekoyume.core.audio.repository.SoundCatalogRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NekoyumePlaybackServiceTest {

    private class FakePersistence(
        private var saved: AudioMixState? = null
    ) : MixStatePersistence {
        val savedCalls = mutableListOf<AudioMixState>()
        override val savedMixState = flowOf(saved)
        override suspend fun getSavedMixState(): AudioMixState? = saved
        override suspend fun saveMixState(mixState: AudioMixState) {
            saved = mixState
            savedCalls.add(mixState)
        }
    }

    private class FakeCatalogRepository(
        private val tracks: List<SoundTrack>
    ) : SoundCatalogRepository {
        override suspend fun getAvailableSounds(): Result<List<SoundTrack>> = Result.success(tracks)
        override suspend fun getSoundsByCategory(category: SoundCategory): Result<List<SoundTrack>> =
            Result.success(tracks.filter { it.category == category })
        override suspend fun getSoundById(id: String): SoundTrack? = tracks.find { it.id == id }
    }

    private val sampleCatalog = listOf(
        SoundTrack("rain", "Gentle Rain", SoundCategory.WEATHER, "sounds/rain.ogg", 0.7f),
        SoundTrack("forest", "Forest Ambience", SoundCategory.NATURE, "sounds/forest.ogg", 0.6f)
    )

    @Test
    fun playbackService_hasRequiredAnnotationsAndInheritance() {
        val serviceClass = NekoyumePlaybackService::class.java
        assertTrue(MediaSessionService::class.java.isAssignableFrom(serviceClass))
        assertTrue(
            serviceClass.superclass?.name?.contains("Hilt_") == true ||
                dagger.hilt.internal.GeneratedComponentManager::class.java.isAssignableFrom(serviceClass) ||
                dagger.hilt.internal.GeneratedComponentManagerHolder::class.java.isAssignableFrom(serviceClass)
        )
    }

    @Test
    fun coordinator_doesNotStopSelfOnInitialEmptyState_stopsOnActiveToEmpty() = runTest {
        val engine = FakeAudioLoopEngine()
        val persistence = FakePersistence()
        val catalog = FakeCatalogRepository(sampleCatalog)
        var stopSelfCalls = 0
        val idleHandler = ServiceIdleTimeoutHandler(backgroundScope) {}

        val coordinator = PlaybackServiceCoordinator(
            scope = backgroundScope,
            audioEngine = engine,
            mixPersistence = persistence,
            catalogRepository = catalog,
            idleTimeoutHandler = idleHandler,
            onStopSelf = { stopSelfCalls++ },
            persistDebounceMs = 300L
        )
        coordinator.start()
        runCurrent()

        assertEquals("Service must NOT stop on initial empty state", 0, stopSelfCalls)

        engine.startTrack("rain", "sounds/rain.ogg", 0.7f)
        runCurrent()
        assertEquals(0, stopSelfCalls)

        engine.stopAll()
        runCurrent()
        assertEquals("Service must stop when transitioning from active to empty", 1, stopSelfCalls)
    }

    @Test
    fun coordinator_restoresSavedTracksInPausedStateOnRevival() = runTest {
        val engine = FakeAudioLoopEngine()
        val savedMix = AudioMixState(
            masterVolume = 0.65f,
            isMasterPaused = true,
            activeTracks = mapOf(
                "rain" to TrackPlaybackState("rain", TrackPlaybackStatus.PAUSED, 0.8f, isMuted = false),
                "forest" to TrackPlaybackState("forest", TrackPlaybackStatus.PAUSED, 0.4f, isMuted = true)
            )
        )
        val persistence = FakePersistence(savedMix)
        val catalog = FakeCatalogRepository(sampleCatalog)
        val idleHandler = ServiceIdleTimeoutHandler(backgroundScope) {}

        val coordinator = PlaybackServiceCoordinator(
            scope = backgroundScope,
            audioEngine = engine,
            mixPersistence = persistence,
            catalogRepository = catalog,
            idleTimeoutHandler = idleHandler,
            onStopSelf = {},
            persistDebounceMs = 300L
        )

        coordinator.restoreSavedMixIfAvailableSync()

        assertEquals(0.65f, engine.mixState.value.masterVolume, 0.001f)
        assertTrue(engine.mixState.value.isMasterPaused)
        assertFalse(engine.mixState.value.isPlaying)
        assertEquals(2, engine.mixState.value.activeTracks.size)
        assertEquals(TrackPlaybackStatus.PAUSED, engine.mixState.value.activeTracks["rain"]?.status)
        assertEquals(0.8f, engine.mixState.value.activeTracks["rain"]!!.volume, 0.001f)
        assertEquals(true, engine.mixState.value.activeTracks["forest"]?.isMuted)
    }

    @Test
    fun coordinator_debouncesRapidVolumeUpdatesBeforePersisting() = runTest {
        val engine = FakeAudioLoopEngine()
        val persistence = FakePersistence()
        val catalog = FakeCatalogRepository(sampleCatalog)
        val idleHandler = ServiceIdleTimeoutHandler(backgroundScope) {}

        val coordinator = PlaybackServiceCoordinator(
            scope = backgroundScope,
            audioEngine = engine,
            mixPersistence = persistence,
            catalogRepository = catalog,
            idleTimeoutHandler = idleHandler,
            onStopSelf = {},
            persistDebounceMs = 300L
        )
        coordinator.start()
        runCurrent()

        engine.startTrack("rain", "sounds/rain.ogg", 0.5f)
        runCurrent()
        engine.setTrackVolume("rain", 0.6f)
        runCurrent()
        engine.setTrackVolume("rain", 0.7f)
        runCurrent()
        engine.setTrackVolume("rain", 0.8f)
        runCurrent()

        assertEquals("Should not write before debounce window", 0, persistence.savedCalls.size)

        advanceTimeBy(350L)
        runCurrent()

        assertEquals("Should coalesce rapid edits into a single write", 1, persistence.savedCalls.size)
        assertEquals(0.8f, persistence.savedCalls.single().activeTracks["rain"]!!.volume, 0.001f)
    }
}
