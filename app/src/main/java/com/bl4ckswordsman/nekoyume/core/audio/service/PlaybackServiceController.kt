package com.bl4ckswordsman.nekoyume.core.audio.service

import com.bl4ckswordsman.nekoyume.core.audio.model.AudioMixState
import kotlinx.coroutines.flow.StateFlow

/**
 * High-level controller interface mediated by Hilt for observing
 * background audio service state and issuing transport commands.
 */
interface PlaybackServiceController {
    /**
     * Reactive stream of aggregate background service state.
     */
    val serviceState: StateFlow<ServiceState>

    /**
     * Reactive stream of current multi-stream audio mix state.
     */
    val mixState: StateFlow<AudioMixState>

    /**
     * Starts or resumes playback across active (or restored/default) sound tracks.
     */
    fun play()

    /**
     * Smoothly pauses playback across all active sound tracks.
     */
    fun pause()

    /**
     * Stops playback and demotes foreground service while preserving saved mix state.
     */
    fun stop()

    /**
     * Activates or deactivates a specific sound track by catalog ID.
     */
    fun toggleTrack(trackId: String)

    /**
     * Mutes or unmutes an individual active sound track without stopping it.
     */
    fun setTrackMuted(trackId: String, isMuted: Boolean)

    /**
     * Sets volume for an individual sound track [0.0f..1.0f].
     */
    fun setTrackVolume(trackId: String, volume: Float)

    /**
     * Sets master attenuation volume [0.0f..1.0f].
     */
    fun setMasterVolume(volume: Float)

    /**
     * Records the current Android notification runtime permission status.
     */
    fun updateNotificationPermission(granted: Boolean)

    /**
     * Releases any bound [androidx.media3.session.MediaController] future and owned coroutine scope.
     */
    fun release()
}
