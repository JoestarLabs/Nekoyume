package com.bl4ckswordsman.nekoyume.core.audio.service

import android.content.Context
import com.bl4ckswordsman.nekoyume.core.audio.model.AudioMixState
import com.bl4ckswordsman.nekoyume.core.audio.model.SoundCategory
import com.bl4ckswordsman.nekoyume.core.audio.model.SoundTrack
import com.bl4ckswordsman.nekoyume.core.audio.model.TrackPlaybackState
import com.bl4ckswordsman.nekoyume.core.audio.model.TrackPlaybackStatus
import com.bl4ckswordsman.nekoyume.core.audio.repository.SoundCatalogRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackServiceControllerTest {

    private lateinit var fakeEngine: FakeAudioLoopEngine
    private lateinit var fakeContext: Context
    private lateinit var testScope: TestScope

    private val catalog = listOf(
        SoundTrack("rain", "Gentle Rain", SoundCategory.WEATHER, "sounds/rain.ogg", 0.7f),
        SoundTrack("fire", "Fireplace", SoundCategory.AMBIENCE, "sounds/fire.ogg", 0.5f)
    )

    private class FakeContext : android.content.ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
        override fun startForegroundService(service: android.content.Intent?): android.content.ComponentName? = null
        override fun startService(service: android.content.Intent?): android.content.ComponentName? = null
        override fun stopService(name: android.content.Intent?): Boolean = true
    }

    private class FakeMixStatePersistence(
        private var savedState: AudioMixState? = null
    ) : MixStatePersistence {
        override val savedMixState = kotlinx.coroutines.flow.flowOf(savedState)
        override suspend fun getSavedMixState(): AudioMixState? = savedState
        override suspend fun saveMixState(mixState: AudioMixState) {
            savedState = mixState
        }
    }

    private class FakeCatalog(
        private val items: List<SoundTrack>
    ) : SoundCatalogRepository {
        override suspend fun getAvailableSounds(): Result<List<SoundTrack>> = Result.success(items)
        override suspend fun getSoundsByCategory(category: SoundCategory): Result<List<SoundTrack>> =
            Result.success(items.filter { it.category == category })
        override suspend fun getSoundById(id: String): SoundTrack? = items.find { it.id == id }
    }

    @Before
    fun setUp() {
        fakeEngine = FakeAudioLoopEngine()
        fakeContext = FakeContext()
        testScope = TestScope(StandardTestDispatcher())
    }

    @Test
    fun controller_synchronizesStateFlowWithEngineMixState() = runTest {
        val controller = PlaybackServiceControllerImpl(fakeContext, fakeEngine, testScope)
        testScope.advanceUntilIdle()

        assertEquals(ServicePlaybackState.STOPPED, controller.serviceState.value.playbackState)
        assertFalse(controller.serviceState.value.isForeground)

        fakeEngine.emitMixState(
            AudioMixState(
                isMasterPaused = false,
                activeTracks = mapOf(
                    "rain" to TrackPlaybackState("rain", TrackPlaybackStatus.PLAYING, 0.7f),
                    "fire" to TrackPlaybackState("fire", TrackPlaybackStatus.PLAYING, 0.4f)
                )
            )
        )
        testScope.advanceUntilIdle()

        assertEquals(ServicePlaybackState.PLAYING, controller.serviceState.value.playbackState)
        assertTrue(controller.serviceState.value.isForeground)
        assertEquals(2, controller.serviceState.value.activeTrackCount)
        assertNull(controller.serviceState.value.pausedTimestampEpochMs)

        fakeEngine.pauseAll()
        testScope.advanceUntilIdle()

        assertEquals(ServicePlaybackState.PAUSED, controller.serviceState.value.playbackState)
        assertFalse(controller.serviceState.value.isForeground)
        assertNotNull(controller.serviceState.value.pausedTimestampEpochMs)

        fakeEngine.stopAll()
        testScope.advanceUntilIdle()

        assertEquals(ServicePlaybackState.STOPPED, controller.serviceState.value.playbackState)
        assertTrue(controller.mixState.value.activeTracks.isEmpty())
        assertNull(controller.serviceState.value.pausedTimestampEpochMs)
    }

    @Test
    fun controller_toggleTrack_startsAndStopsViaCatalog() = runTest {
        val controller = PlaybackServiceControllerImpl(
            context = fakeContext,
            audioEngine = fakeEngine,
            mixPersistence = null,
            catalogRepository = FakeCatalog(catalog),
            scope = testScope
        )
        testScope.advanceUntilIdle()

        controller.toggleTrack("rain")
        testScope.advanceUntilIdle()

        assertEquals(1, fakeEngine.startedTracks.size)
        assertEquals("rain", fakeEngine.startedTracks.first().first)
        assertTrue(controller.mixState.value.activeTracks.containsKey("rain"))

        controller.toggleTrack("rain")
        testScope.advanceUntilIdle()

        assertEquals(listOf("rain"), fakeEngine.stoppedTracks)
        assertTrue(controller.mixState.value.activeTracks.isEmpty())
    }

    @Test
    fun controller_coldLaunchRestore_materializesOnPlayAndClearsOnStop() = runTest {
        val savedMix = AudioMixState(
            isMasterPaused = false,
            masterVolume = 0.9f,
            activeTracks = mapOf(
                "rain" to TrackPlaybackState("rain", TrackPlaybackStatus.PLAYING, 0.8f),
                "fire" to TrackPlaybackState("fire", TrackPlaybackStatus.PLAYING, 0.5f, isMuted = true)
            )
        )
        val fakePersistence = FakeMixStatePersistence(savedMix)

        val controller = PlaybackServiceControllerImpl(
            context = fakeContext,
            audioEngine = fakeEngine,
            mixPersistence = fakePersistence,
            catalogRepository = FakeCatalog(catalog),
            scope = testScope
        )
        testScope.advanceUntilIdle()

        val restoredMix = controller.mixState.value
        assertEquals(2, restoredMix.activeTracks.size)
        assertTrue(restoredMix.isMasterPaused)
        assertFalse(restoredMix.isPlaying)
        assertEquals(ServicePlaybackState.STOPPED, controller.serviceState.value.playbackState)
        assertFalse(fakeEngine.resumeAllCalled)

        // Materialize & play
        controller.play()
        testScope.advanceUntilIdle()

        assertEquals(2, fakeEngine.startedTracks.size)
        assertTrue(fakeEngine.resumeAllCalled)
        assertTrue(controller.mixState.value.isPlaying)
        assertEquals(0.9f, fakeEngine.lastMasterVolumeSet)

        // Stop must clear _mixState even when mixPersistence != null
        controller.stop()
        testScope.advanceUntilIdle()

        assertTrue(controller.mixState.value.activeTracks.isEmpty())
        assertEquals(ServicePlaybackState.STOPPED, controller.serviceState.value.playbackState)
        // DataStore must remain preserved (FR-008)
        assertNotNull(fakePersistence.getSavedMixState())
    }

    @Test
    fun controller_firstLaunchPlay_startsDefaultCatalogTrack() = runTest {
        val controller = PlaybackServiceControllerImpl(
            context = fakeContext,
            audioEngine = fakeEngine,
            mixPersistence = FakeMixStatePersistence(null),
            catalogRepository = FakeCatalog(catalog),
            scope = testScope
        )
        testScope.advanceUntilIdle()

        controller.play()
        testScope.advanceUntilIdle()

        assertEquals(1, fakeEngine.startedTracks.size)
        assertEquals("rain", fakeEngine.startedTracks.first().first)
        assertTrue(controller.mixState.value.isPlaying)
    }

    @Test
    fun controller_updateNotificationPermission_updatesServiceState() = runTest {
        val controller = PlaybackServiceControllerImpl(fakeContext, fakeEngine, testScope)
        testScope.advanceUntilIdle()

        controller.updateNotificationPermission(false)
        assertFalse(controller.serviceState.value.hasNotificationPermission)

        controller.updateNotificationPermission(true)
        assertTrue(controller.serviceState.value.hasNotificationPermission)
    }

    @Test
    fun controller_release_doesNotThrow() {
        val controller = PlaybackServiceControllerImpl(fakeContext, fakeEngine, testScope)
        controller.release()
    }
}
