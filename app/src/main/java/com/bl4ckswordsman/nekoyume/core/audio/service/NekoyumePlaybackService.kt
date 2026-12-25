package com.bl4ckswordsman.nekoyume.core.audio.service

import android.app.PendingIntent
import android.content.Intent
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.bl4ckswordsman.nekoyume.MainActivity
import com.bl4ckswordsman.nekoyume.core.audio.AudioLoopEngine
import com.bl4ckswordsman.nekoyume.core.audio.model.AudioMixState
import com.bl4ckswordsman.nekoyume.core.audio.model.TrackPlaybackState
import com.bl4ckswordsman.nekoyume.core.audio.model.TrackPlaybackStatus
import com.bl4ckswordsman.nekoyume.core.audio.repository.SoundCatalogRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

/**
 * Snapshot of only the user-configurable mix fields that should be persisted to DataStore.
 * Excludes transient runtime status flips (`LOADING -> PLAYING`) so disk writes stay minimal.
 */
internal data class PersistableTrackSnapshot(
    val soundId: String,
    val volume: Float,
    val isMuted: Boolean
)

internal data class PersistableMixSnapshot(
    val masterVolume: Float,
    val tracks: Map<String, PersistableTrackSnapshot>
) {
    fun toAudioMixState(): AudioMixState {
        return AudioMixState(
            masterVolume = masterVolume,
            isMasterPaused = true,
            activeTracks = tracks.mapValues { (id, snapshot) ->
                TrackPlaybackState(
                    soundId = id,
                    status = TrackPlaybackStatus.PAUSED,
                    volume = snapshot.volume,
                    isMuted = snapshot.isMuted
                )
            }
        )
    }

    companion object {
        fun from(mixState: AudioMixState): PersistableMixSnapshot {
            return PersistableMixSnapshot(
                masterVolume = mixState.masterVolume,
                tracks = mixState.activeTracks.mapValues { (id, track) ->
                    PersistableTrackSnapshot(
                        soundId = id,
                        volume = track.volume,
                        isMuted = track.isMuted
                    )
                }
            )
        }
    }
}

/**
 * Testable lifecycle coordinator extracted from [NekoyumePlaybackService].
 *
 * Responsibilities:
 * - Drives [ServiceIdleTimeoutHandler] from engine playback state.
 * - Stops the service only on an active -> empty transition (never on initial empty state).
 * - Debounces and deduplicates DataStore writes for persistable mix changes.
 * - Restores saved tracks in a paused condition on process revival (FR-014).
 */
@kotlin.OptIn(FlowPreview::class)
internal class PlaybackServiceCoordinator(
    private val scope: CoroutineScope,
    private val audioEngine: AudioLoopEngine,
    private val mixPersistence: MixStatePersistence,
    private val catalogRepository: SoundCatalogRepository,
    private val idleTimeoutHandler: ServiceIdleTimeoutHandler,
    private val onStopSelf: () -> Unit,
    private val persistDebounceMs: Long = DEFAULT_PERSIST_DEBOUNCE_MS
) {
    private var hasObservedActiveTracks: Boolean = false

    fun start() {
        observePlaybackLifecycle()
        observePersistableMix()
        restoreSavedMixIfAvailable()
    }

    private fun observePlaybackLifecycle() {
        scope.launch {
            audioEngine.mixState.collect { mixState ->
                idleTimeoutHandler.onPlaybackStateChanged(
                    isPlaying = mixState.isPlaying,
                    hasActiveTracks = mixState.hasActiveTracks
                )

                if (mixState.hasActiveTracks) {
                    hasObservedActiveTracks = true
                } else if (hasObservedActiveTracks) {
                    hasObservedActiveTracks = false
                    onStopSelf()
                }
            }
        }
    }

    private fun observePersistableMix() {
        scope.launch {
            audioEngine.mixState
                .map(PersistableMixSnapshot::from)
                .filter { it.tracks.isNotEmpty() }
                .distinctUntilChanged()
                .debounce(persistDebounceMs)
                .collect { snapshot ->
                    mixPersistence.saveMixState(snapshot.toAudioMixState())
                }
        }
    }

    internal suspend fun restoreSavedMixIfAvailableSync() {
        val restored = mixPersistence.getSavedMixState() ?: return
        if (!restored.hasActiveTracks || audioEngine.mixState.value.hasActiveTracks) {
            return
        }

        // In accordance with FR-014: restore saved tracks strictly in paused condition
        audioEngine.setMasterVolume(restored.masterVolume)
        audioEngine.pauseAll()

        restored.activeTracks.values.forEach { savedTrack ->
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
    }

    private fun restoreSavedMixIfAvailable() {
        scope.launch {
            restoreSavedMixIfAvailableSync()
        }
    }

    companion object {
        const val DEFAULT_PERSIST_DEBOUNCE_MS = 300L
    }
}

/**
 * Lightweight no-op [SimpleBasePlayer] delegate replacing an unused [androidx.media3.exoplayer.ExoPlayer]
 * inside [NekoyumePlaybackService].
 */
@OptIn(UnstableApi::class)
private class IdleBasePlayer(looper: Looper) : SimpleBasePlayer(looper) {
    override fun getState(): State = State.Builder().build()
}

/**
 * AndroidX Media3 foreground playback service hosting the system [MediaSession]
 * for continuous background white noise and ambient multi-stream playback.
 */
@AndroidEntryPoint
class NekoyumePlaybackService : MediaSessionService() {

    @Inject
    lateinit var audioEngine: AudioLoopEngine

    @Inject
    lateinit var mixPersistence: MixStatePersistence

    @Inject
    lateinit var catalogRepository: SoundCatalogRepository

    private var mediaSession: MediaSession? = null
    private var playerAdapter: MultiStreamPlayerAdapter? = null
    private var basePlayer: androidx.media3.common.Player? = null

    private val displayNames = ConcurrentHashMap<String, String>()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var idleTimeoutHandler: ServiceIdleTimeoutHandler
    private lateinit var coordinator: PlaybackServiceCoordinator

    override fun onCreate() {
        super.onCreate()

        idleTimeoutHandler = ServiceIdleTimeoutHandler(
            scope = serviceScope,
            timeoutMs = ServiceIdleTimeoutHandler.DEFAULT_IDLE_TIMEOUT_MS,
            onTimeout = {
                if (!audioEngine.mixState.value.isPlaying) {
                    audioEngine.stopAll()
                    stopSelf()
                }
            }
        )

        serviceScope.launch {
            catalogRepository.getAvailableSounds().getOrNull()?.forEach { track ->
                displayNames[track.id] = track.name
            }
        }

        val player = IdleBasePlayer(Looper.getMainLooper())
        basePlayer = player

        val adapter = MultiStreamPlayerAdapter(
            player = player,
            audioEngine = audioEngine,
            displayNameResolver = { id ->
                displayNames[id] ?: MultiStreamPlayerAdapter.defaultDisplayName(id)
            }
        )
        playerAdapter = adapter

        val sessionActivityIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val sessionActivity = PendingIntent.getActivity(this, 0, sessionActivityIntent, flags)

        mediaSession = MediaSession.Builder(this, adapter)
            .setSessionActivity(sessionActivity)
            .build()

        coordinator = PlaybackServiceCoordinator(
            scope = serviceScope,
            audioEngine = audioEngine,
            mixPersistence = mixPersistence,
            catalogRepository = catalogRepository,
            idleTimeoutHandler = idleTimeoutHandler,
            onStopSelf = { stopSelf() }
        )
        coordinator.start()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // FR-013: If audio is actively playing, sustain background playback across task removal.
        ServiceLifecycleHandler.handleTaskRemoved(
            isPlaying = audioEngine.mixState.value.isPlaying,
            onStopService = { stopSelf() }
        )
    }

    override fun onDestroy() {
        idleTimeoutHandler.cancel()
        playerAdapter?.releaseAdapter()
        playerAdapter = null
        serviceScope.cancel()

        mediaSession?.release()
        mediaSession = null

        basePlayer?.release()
        basePlayer = null

        super.onDestroy()
    }
}
