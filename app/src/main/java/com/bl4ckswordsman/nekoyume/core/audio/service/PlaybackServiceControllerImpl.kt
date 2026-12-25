package com.bl4ckswordsman.nekoyume.core.audio.service

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.bl4ckswordsman.nekoyume.core.audio.AudioLoopEngine
import com.bl4ckswordsman.nekoyume.core.audio.model.AudioMixState
import com.bl4ckswordsman.nekoyume.core.audio.model.TrackPlaybackStatus
import com.bl4ckswordsman.nekoyume.core.audio.repository.SoundCatalogRepository
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Default implementation of [PlaybackServiceController] coordinating between
 * UI callers, the headless [AudioLoopEngine], [SoundCatalogRepository], and the background
 * [NekoyumePlaybackService] via Media3's [MediaController] and [SessionToken] API (FR-012).
 */
@Singleton
class PlaybackServiceControllerImpl(
    private val context: Context,
    private val audioEngine: AudioLoopEngine,
    private val mixPersistence: MixStatePersistence?,
    private val catalogRepository: SoundCatalogRepository?,
    private val sessionToken: SessionToken?,
    private val scope: CoroutineScope,
    private val ownsScope: Boolean = false
) : PlaybackServiceController {

    @Inject
    constructor(
        context: Context,
        audioEngine: AudioLoopEngine,
        mixPersistence: MixStatePersistence,
        catalogRepository: SoundCatalogRepository,
        sessionToken: SessionToken
    ) : this(
        context = context,
        audioEngine = audioEngine,
        mixPersistence = mixPersistence,
        catalogRepository = catalogRepository,
        sessionToken = sessionToken,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
        ownsScope = true
    )

    constructor(
        context: Context,
        audioEngine: AudioLoopEngine,
        scope: CoroutineScope
    ) : this(
        context = context,
        audioEngine = audioEngine,
        mixPersistence = null,
        catalogRepository = null,
        sessionToken = null,
        scope = scope,
        ownsScope = false
    )

    constructor(
        context: Context,
        audioEngine: AudioLoopEngine,
        mixPersistence: MixStatePersistence?,
        scope: CoroutineScope
    ) : this(
        context = context,
        audioEngine = audioEngine,
        mixPersistence = mixPersistence,
        catalogRepository = null,
        sessionToken = null,
        scope = scope,
        ownsScope = false
    )

    constructor(
        context: Context,
        audioEngine: AudioLoopEngine,
        mixPersistence: MixStatePersistence?,
        catalogRepository: SoundCatalogRepository?,
        scope: CoroutineScope
    ) : this(
        context = context,
        audioEngine = audioEngine,
        mixPersistence = mixPersistence,
        catalogRepository = catalogRepository,
        sessionToken = null,
        scope = scope,
        ownsScope = false
    )

    private val _serviceState = MutableStateFlow(ServiceState())
    override val serviceState: StateFlow<ServiceState> = _serviceState.asStateFlow()

    private val _mixState = MutableStateFlow(AudioMixState())
    override val mixState: StateFlow<AudioMixState> = _mixState.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null

    @Volatile
    private var showingColdLaunchRestore: Boolean = false

    @Volatile
    private var restoredColdLaunchMix: AudioMixState? = null

    init {
        connectMediaController()
        initializeStateObservation()
    }

    private fun connectMediaController() {
        try {
            val token = sessionToken ?: SessionToken(
                context,
                ComponentName(context, NekoyumePlaybackService::class.java)
            )
            val future = MediaController.Builder(context, token).buildAsync()
            controllerFuture = future
            future.addListener({
                try {
                    mediaController = future.get()
                } catch (_: Throwable) {
                    // Ignored if controller cannot be resolved in current context
                }
            }, ContextCompat.getMainExecutor(context))
        } catch (_: Throwable) {
            // Ignored in local unit test environments
        }
    }

    private fun initializeStateObservation() {
        scope.launch {
            // Run cold-launch restore strictly before observing engine emissions to eliminate races.
            if (mixPersistence != null) {
                try {
                    val saved = mixPersistence.getSavedMixState()
                    if (saved != null && saved.hasActiveTracks && !audioEngine.mixState.value.hasActiveTracks) {
                        val inactiveTracks = saved.activeTracks.mapValues { (_, track) ->
                            track.copy(status = TrackPlaybackStatus.PAUSED)
                        }
                        val inactiveMix = saved.copy(
                            isMasterPaused = true,
                            activeTracks = inactiveTracks
                        )
                        restoredColdLaunchMix = inactiveMix
                        showingColdLaunchRestore = true
                        _mixState.value = inactiveMix
                        _serviceState.value = ServiceState(
                            playbackState = ServicePlaybackState.STOPPED,
                            isForeground = false,
                            activeTrackCount = inactiveTracks.size,
                            pausedTimestampEpochMs = null,
                            hasNotificationPermission = _serviceState.value.hasNotificationPermission
                        )
                    }
                } catch (_: Throwable) {
                    // Ignore restore failures on cold launch
                }
            }

            audioEngine.mixState.collect { mix ->
                if (mix.hasActiveTracks) {
                    showingColdLaunchRestore = false
                    restoredColdLaunchMix = null
                }

                if (showingColdLaunchRestore && !mix.hasActiveTracks) {
                    return@collect
                }

                _mixState.value = mix
                val activeCount = mix.activeTracks.size
                val current = _serviceState.value

                val newState = when {
                    mix.isPlaying -> {
                        ServiceState(
                            playbackState = ServicePlaybackState.PLAYING,
                            isForeground = true,
                            activeTrackCount = activeCount,
                            pausedTimestampEpochMs = null,
                            hasNotificationPermission = current.hasNotificationPermission
                        )
                    }
                    activeCount > 0 || mix.hasActiveTracks -> {
                        val timestamp = current.pausedTimestampEpochMs ?: System.currentTimeMillis()
                        ServiceState(
                            playbackState = ServicePlaybackState.PAUSED,
                            isForeground = false,
                            activeTrackCount = activeCount,
                            pausedTimestampEpochMs = timestamp,
                            hasNotificationPermission = current.hasNotificationPermission
                        )
                    }
                    else -> {
                        ServiceState(
                            playbackState = ServicePlaybackState.STOPPED,
                            isForeground = false,
                            activeTrackCount = 0,
                            pausedTimestampEpochMs = null,
                            hasNotificationPermission = current.hasNotificationPermission
                        )
                    }
                }
                _serviceState.value = newState
            }
        }
    }

    override fun play() {
        val engineMix = audioEngine.mixState.value
        val pendingRestore = restoredColdLaunchMix
        if (!engineMix.hasActiveTracks && pendingRestore != null && catalogRepository != null) {
            scope.launch {
                showingColdLaunchRestore = false
                restoredColdLaunchMix = null
                audioEngine.setMasterVolume(pendingRestore.masterVolume)
                pendingRestore.activeTracks.values.forEach { savedTrack ->
                    val catalogTrack = catalogRepository.getSoundById(savedTrack.soundId) ?: return@forEach
                    audioEngine.startTrack(
                        soundId = catalogTrack.id,
                        assetPath = catalogTrack.assetPath,
                        initialVolume = savedTrack.volume
                    )
                    if (savedTrack.isMuted) {
                        audioEngine.setTrackMuted(catalogTrack.id, true)
                    }
                }
                issueResume()
            }
            return
        }

        if (!engineMix.hasActiveTracks && catalogRepository != null) {
            scope.launch {
                val firstTrack = catalogRepository.getAvailableSounds().getOrNull()?.firstOrNull()
                if (firstTrack != null) {
                    showingColdLaunchRestore = false
                    audioEngine.startTrack(
                        soundId = firstTrack.id,
                        assetPath = firstTrack.assetPath,
                        initialVolume = firstTrack.defaultVolume
                    )
                }
                issueResume()
            }
            return
        }

        issueResume()
    }

    override fun pause() {
        val controller = mediaController
        if (controller != null) {
            controller.pause()
        } else {
            audioEngine.pauseAll()
        }
    }

    override fun stop() {
        showingColdLaunchRestore = false
        restoredColdLaunchMix = null
        val controller = mediaController
        if (controller != null) {
            controller.stop()
        } else {
            audioEngine.stopAll()
        }
    }

    override fun toggleTrack(trackId: String) {
        scope.launch {
            val engineTrack = audioEngine.mixState.value.activeTracks[trackId]
            if (engineTrack != null) {
                audioEngine.stopTrack(trackId)
                return@launch
            }

            if (showingColdLaunchRestore && _mixState.value.activeTracks.containsKey(trackId)) {
                val remaining = _mixState.value.activeTracks.toMutableMap().apply { remove(trackId) }
                val updated = _mixState.value.copy(activeTracks = remaining)
                restoredColdLaunchMix = if (remaining.isEmpty()) null else updated
                showingColdLaunchRestore = remaining.isNotEmpty()
                _mixState.value = updated
                _serviceState.update { it.copy(activeTrackCount = remaining.size) }
                return@launch
            }

            val catalogTrack = catalogRepository?.getSoundById(trackId) ?: return@launch
            showingColdLaunchRestore = false
            restoredColdLaunchMix = null
            audioEngine.startTrack(
                soundId = catalogTrack.id,
                assetPath = catalogTrack.assetPath,
                initialVolume = catalogTrack.defaultVolume
            )
        }
    }

    override fun setTrackMuted(trackId: String, isMuted: Boolean) {
        if (showingColdLaunchRestore) {
            val current = _mixState.value.activeTracks[trackId] ?: return
            val updatedTracks = _mixState.value.activeTracks.toMutableMap()
            updatedTracks[trackId] = current.copy(isMuted = isMuted)
            val updatedMix = _mixState.value.copy(activeTracks = updatedTracks)
            restoredColdLaunchMix = updatedMix
            _mixState.value = updatedMix
            return
        }
        audioEngine.setTrackMuted(trackId, isMuted)
    }

    override fun setTrackVolume(trackId: String, volume: Float) {
        val clamped = if (volume.isFinite()) volume.coerceIn(0.0f, 1.0f) else 0.0f
        if (showingColdLaunchRestore) {
            val current = _mixState.value.activeTracks[trackId] ?: return
            val updatedTracks = _mixState.value.activeTracks.toMutableMap()
            updatedTracks[trackId] = current.copy(volume = clamped)
            val updatedMix = _mixState.value.copy(activeTracks = updatedTracks)
            restoredColdLaunchMix = updatedMix
            _mixState.value = updatedMix
            return
        }
        audioEngine.setTrackVolume(trackId, clamped)
    }

    override fun setMasterVolume(volume: Float) {
        val clamped = if (volume.isFinite()) volume.coerceIn(0.0f, 1.0f) else 0.0f
        if (showingColdLaunchRestore) {
            val updatedMix = _mixState.value.copy(masterVolume = clamped)
            restoredColdLaunchMix = updatedMix
            _mixState.value = updatedMix
            return
        }
        audioEngine.setMasterVolume(clamped)
    }

    override fun updateNotificationPermission(granted: Boolean) {
        _serviceState.update { it.copy(hasNotificationPermission = granted) }
    }

    override fun release() {
        controllerFuture?.let { future ->
            try {
                MediaController.releaseFuture(future)
            } catch (_: Throwable) {
                // Ignore release errors
            }
        }
        controllerFuture = null
        mediaController = null
        if (ownsScope) {
            scope.cancel()
        }
    }

    private fun issueResume() {
        val controller = mediaController
        if (controller != null) {
            controller.play()
        } else {
            audioEngine.resumeAll()
        }
    }
}
