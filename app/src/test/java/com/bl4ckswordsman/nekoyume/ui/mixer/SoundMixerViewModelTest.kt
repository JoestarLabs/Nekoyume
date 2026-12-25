package com.bl4ckswordsman.nekoyume.ui.mixer

import com.bl4ckswordsman.nekoyume.core.audio.model.AudioMixState
import com.bl4ckswordsman.nekoyume.core.audio.model.SoundCategory
import com.bl4ckswordsman.nekoyume.core.audio.model.SoundTrack
import com.bl4ckswordsman.nekoyume.core.audio.model.TrackPlaybackState
import com.bl4ckswordsman.nekoyume.core.audio.model.TrackPlaybackStatus
import com.bl4ckswordsman.nekoyume.core.audio.repository.SoundCatalogRepository
import com.bl4ckswordsman.nekoyume.core.audio.service.PlaybackServiceController
import com.bl4ckswordsman.nekoyume.core.audio.service.ServicePlaybackState
import com.bl4ckswordsman.nekoyume.core.audio.service.ServiceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class SoundMixerViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private class FakeCatalog(
        var result: Result<List<SoundTrack>>
    ) : SoundCatalogRepository {
        override suspend fun getAvailableSounds(): Result<List<SoundTrack>> = result
        override suspend fun getSoundsByCategory(category: SoundCategory): Result<List<SoundTrack>> =
            result.map { list -> list.filter { it.category == category } }
        override suspend fun getSoundById(id: String): SoundTrack? = result.getOrNull()?.find { it.id == id }
    }

    private class FakeController : PlaybackServiceController {
        private val _serviceState = MutableStateFlow(ServiceState())
        override val serviceState: StateFlow<ServiceState> = _serviceState

        private val _mixState = MutableStateFlow(AudioMixState())
        override val mixState: StateFlow<AudioMixState> = _mixState

        var playCalled = false
        var pauseCalled = false
        var stopCalled = false
        var lastToggledTrack: String? = null
        var lastMuted: Pair<String, Boolean>? = null
        var lastTrackVolume: Pair<String, Float>? = null
        var lastMasterVolume: Float? = null
        var lastPermission: Boolean? = null

        fun emit(mix: AudioMixState, service: ServiceState) {
            _mixState.value = mix
            _serviceState.value = service
        }

        override fun play() { playCalled = true }
        override fun pause() { pauseCalled = true }
        override fun stop() { stopCalled = true }
        override fun toggleTrack(trackId: String) { lastToggledTrack = trackId }
        override fun setTrackMuted(trackId: String, isMuted: Boolean) { lastMuted = trackId to isMuted }
        override fun setTrackVolume(trackId: String, volume: Float) { lastTrackVolume = trackId to volume }
        override fun setMasterVolume(volume: Float) { lastMasterVolume = volume }
        override fun updateNotificationPermission(granted: Boolean) {
            lastPermission = granted
            _serviceState.value = _serviceState.value.copy(hasNotificationPermission = granted)
        }
        override fun release() {}
    }

    private val sampleTracks = listOf(
        SoundTrack("rain", "Gentle Rain", SoundCategory.WEATHER, "sounds/rain.ogg", 0.7f),
        SoundTrack("forest", "Forest Ambience", SoundCategory.NATURE, "sounds/forest.ogg", 0.6f)
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun loadsCatalogAndMergesActiveMixState() = runTest {
        val controller = FakeController()
        val viewModel = SoundMixerViewModel(FakeCatalog(Result.success(sampleTracks)), controller)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals(2, viewModel.uiState.value.tracks.size)
        assertEquals(0, viewModel.uiState.value.activeTrackCount)

        controller.emit(
            mix = AudioMixState(
                masterVolume = 0.8f,
                isMasterPaused = false,
                activeTracks = mapOf(
                    "rain" to TrackPlaybackState("rain", TrackPlaybackStatus.PLAYING, 0.4f, isMuted = false)
                )
            ),
            service = ServiceState(
                playbackState = ServicePlaybackState.PLAYING,
                isForeground = true,
                activeTrackCount = 1
            )
        )
        advanceUntilIdle()

        val rain = viewModel.uiState.value.tracks.first { it.id == "rain" }
        assertTrue(rain.isActive)
        assertTrue(rain.isPlaying)
        assertEquals(0.4f, rain.volume, 0.001f)
        assertEquals(0.8f, viewModel.uiState.value.masterVolume, 0.001f)
        assertTrue(viewModel.uiState.value.isPlaying)
    }

    @Test
    fun handlesCatalogErrorAndRetry() = runTest {
        val catalog = FakeCatalog(Result.failure(IOException("Asset missing")))
        val viewModel = SoundMixerViewModel(catalog, FakeController())
        advanceUntilIdle()

        assertNotNull(viewModel.uiState.value.catalogError)

        catalog.result = Result.success(sampleTracks)
        viewModel.loadCatalog()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.catalogError)
        assertEquals(2, viewModel.uiState.value.tracks.size)
    }

    @Test
    fun delegatesUserActionsAndNotificationPermissionBanner() = runTest {
        val controller = FakeController()
        val viewModel = SoundMixerViewModel(FakeCatalog(Result.success(sampleTracks)), controller)
        advanceUntilIdle()

        controller.emit(
            mix = AudioMixState(
                activeTracks = mapOf("rain" to TrackPlaybackState("rain", TrackPlaybackStatus.PLAYING, 0.7f))
            ),
            service = ServiceState(ServicePlaybackState.PLAYING, isForeground = true, activeTrackCount = 1)
        )
        advanceUntilIdle()

        viewModel.onToggleTrack("forest")
        assertEquals("forest", controller.lastToggledTrack)

        viewModel.onTrackVolumeChange("rain", 0.3f)
        assertEquals("rain" to 0.3f, controller.lastTrackVolume)

        viewModel.onTrackMuteToggle("rain")
        assertEquals("rain" to true, controller.lastMuted)

        viewModel.onMasterVolumeChange(0.5f)
        assertEquals(0.5f, controller.lastMasterVolume)

        viewModel.onPlayPauseClick()
        assertTrue(controller.pauseCalled)

        viewModel.onStopClick()
        assertTrue(controller.stopCalled)

        // Checking before prompt should not flash warning banner
        viewModel.onNotificationPermissionChecked(false)
        assertEquals(false, controller.lastPermission)
        assertFalse(viewModel.uiState.value.showNotificationPermissionWarning)

        // Explicit denial shows banner; dismiss hides it
        viewModel.onNotificationPermissionResult(false)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.showNotificationPermissionWarning)

        viewModel.onDismissNotificationWarning()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.showNotificationPermissionWarning)
    }
}
