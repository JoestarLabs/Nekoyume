package com.bl4ckswordsman.nekoyume.ui.mixer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bl4ckswordsman.nekoyume.core.audio.model.SoundCategory
import com.bl4ckswordsman.nekoyume.core.audio.model.SoundTrack
import com.bl4ckswordsman.nekoyume.core.audio.model.TrackPlaybackStatus
import com.bl4ckswordsman.nekoyume.core.audio.repository.SoundCatalogRepository
import com.bl4ckswordsman.nekoyume.core.audio.service.PlaybackServiceController
import com.bl4ckswordsman.nekoyume.core.audio.service.ServiceState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * UI representation of a single sound track card merging catalog metadata with runtime state.
 */
data class SoundTrackUiItem(
    val id: String,
    val name: String,
    val category: SoundCategory,
    val volume: Float,
    val isActive: Boolean = false,
    val isPlaying: Boolean = false,
    val isMuted: Boolean = false,
    val status: TrackPlaybackStatus = TrackPlaybackStatus.IDLE,
    val errorMessage: String? = null
)

/**
 * Immutable aggregate UI state for the Sound Mixer screen.
 */
data class SoundMixerUiState(
    val tracks: List<SoundTrackUiItem> = emptyList(),
    val masterVolume: Float = 1.0f,
    val serviceState: ServiceState = ServiceState(),
    val isLoading: Boolean = true,
    val catalogError: String? = null,
    val showNotificationPermissionWarning: Boolean = false
) {
    val isPlaying: Boolean
        get() = serviceState.isPlaying

    val activeTrackCount: Int
        get() = tracks.count { it.isActive }
}

/**
 * ViewModel exposing unidirectional state and actions for [SoundMixerScreen].
 */
@HiltViewModel
class SoundMixerViewModel @Inject constructor(
    private val catalogRepository: SoundCatalogRepository,
    private val playbackController: PlaybackServiceController
) : ViewModel() {

    private val catalogTracks = MutableStateFlow<List<SoundTrack>>(emptyList())
    private val isLoading = MutableStateFlow(true)
    private val catalogError = MutableStateFlow<String?>(null)
    private val showPermissionWarning = MutableStateFlow(false)

    private val _uiState = MutableStateFlow(SoundMixerUiState())
    val uiState: StateFlow<SoundMixerUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                catalogTracks,
                playbackController.mixState,
                playbackController.serviceState,
                isLoading,
                catalogError
            ) { catalog, mix, service, loading, error ->
                val mergedTracks = catalog.map { track ->
                    val activeState = mix.activeTracks[track.id]
                    if (activeState != null) {
                        SoundTrackUiItem(
                            id = track.id,
                            name = track.name,
                            category = track.category,
                            volume = activeState.volume,
                            isActive = true,
                            isPlaying = !mix.isMasterPaused && activeState.status == TrackPlaybackStatus.PLAYING,
                            isMuted = activeState.isMuted,
                            status = activeState.status,
                            errorMessage = activeState.errorMessage
                        )
                    } else {
                        SoundTrackUiItem(
                            id = track.id,
                            name = track.name,
                            category = track.category,
                            volume = track.defaultVolume
                        )
                    }
                }
                SoundMixerUiState(
                    tracks = mergedTracks,
                    masterVolume = mix.masterVolume,
                    serviceState = service,
                    isLoading = loading,
                    catalogError = error,
                    showNotificationPermissionWarning = showPermissionWarning.value
                )
            }.collect { state ->
                _uiState.value = state
            }
        }

        viewModelScope.launch {
            showPermissionWarning.collect { show ->
                _uiState.update { it.copy(showNotificationPermissionWarning = show) }
            }
        }

        loadCatalog()
    }

    fun loadCatalog() {
        viewModelScope.launch {
            isLoading.value = true
            catalogError.value = null
            catalogRepository.getAvailableSounds()
                .onSuccess { sounds ->
                    catalogTracks.value = sounds
                }
                .onFailure { error ->
                    catalogError.value = error.message ?: "Unable to load sounds"
                }
            isLoading.value = false
        }
    }

    fun onToggleTrack(trackId: String) {
        playbackController.toggleTrack(trackId)
    }

    fun onTrackVolumeChange(trackId: String, volume: Float) {
        playbackController.setTrackVolume(trackId, volume)
    }

    fun onTrackMuteToggle(trackId: String) {
        val current = _uiState.value.tracks.firstOrNull { it.id == trackId } ?: return
        if (current.isActive) {
            playbackController.setTrackMuted(trackId, !current.isMuted)
        }
    }

    fun onMasterVolumeChange(volume: Float) {
        playbackController.setMasterVolume(volume)
    }

    fun onPlayPauseClick() {
        if (_uiState.value.isPlaying) {
            playbackController.pause()
        } else {
            playbackController.play()
        }
    }

    fun onStopClick() {
        playbackController.stop()
    }

    fun onNotificationPermissionChecked(granted: Boolean) {
        playbackController.updateNotificationPermission(granted)
        if (granted) {
            showPermissionWarning.value = false
        }
    }

    fun onNotificationPermissionResult(granted: Boolean) {
        playbackController.updateNotificationPermission(granted)
        showPermissionWarning.value = !granted
    }

    fun onDismissNotificationWarning() {
        showPermissionWarning.value = false
    }
}
