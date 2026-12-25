package com.bl4ckswordsman.nekoyume.core.audio

import android.content.Context
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.bl4ckswordsman.nekoyume.core.audio.focus.AudioFocusChangeListener
import com.bl4ckswordsman.nekoyume.core.audio.focus.NekoyumeAudioFocusManager
import com.bl4ckswordsman.nekoyume.core.audio.model.AudioFocusState
import com.bl4ckswordsman.nekoyume.core.audio.model.AudioMixState
import com.bl4ckswordsman.nekoyume.core.audio.model.TrackPlaybackState
import com.bl4ckswordsman.nekoyume.core.audio.model.TrackPlaybackStatus
import com.bl4ckswordsman.nekoyume.core.audio.ramp.VolumeRampHandler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Pure domain calculation for a track's effective hardware output gain.
 *
 * Centralizes volume attenuation math so scaling rules stay consistent and directly testable.
 */
internal fun computeEffectiveVolume(
    trackVolume: Float,
    masterVolume: Float,
    isMuted: Boolean,
    isDucked: Boolean
): Float {
    if (isMuted) return 0.0f
    val safeTrack = if (trackVolume.isFinite()) trackVolume.coerceIn(0.0f, 1.0f) else 0.0f
    val safeMaster = if (masterVolume.isFinite()) masterVolume.coerceIn(0.0f, 1.0f) else 0.0f
    val duckMultiplier = if (isDucked) DUCKING_MULTIPLIER else 1.0f
    return (safeTrack * safeMaster * duckMultiplier).coerceIn(0.0f, 1.0f)
}

internal const val DUCKING_MULTIPLIER: Float = 0.3f

/**
 * AndroidX Media3 implementation of [AudioLoopEngine].
 *
 * Coordinates a pool of up to 8 lightweight [Player] instances with hardware-mixed output,
 * seamless continuous looping, independent volume attenuation, master volume scaling,
 * platform audio focus management, and reactive [AudioMixState] distribution.
 *
 * Looping uses [Player.REPEAT_MODE_ONE] for sample-accurate OGG/Vorbis gapless looping paired with
 * a 30ms anti-click fade-in ramp when tracks begin playback. Dual-player ping-pong crossfading is
 * intentionally avoided here because it would double decoder/AudioTrack usage (up to 16 active
 * ExoPlayer instances) and introduce audible rhythmic dips on short ambient loops.
 */
class Media3AudioLoopEngine(
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
    private val ownsScope: Boolean,
    private val focusManager: NekoyumeAudioFocusManager?,
    private val playerFactory: (soundId: String, assetPath: String) -> Player
) : AudioLoopEngine, AudioFocusChangeListener {

    /**
     * Flexible constructor primarily used in unit tests and custom DI configurations.
     */
    constructor(
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
        dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
        focusManagerFactory: ((AudioFocusChangeListener) -> NekoyumeAudioFocusManager)? = null,
        playerFactory: (soundId: String, assetPath: String) -> Player
    ) : this(
        scope = scope,
        dispatcher = dispatcher,
        ownsScope = false,
        focusManager = focusManagerFactory?.invoke(NoOpFocusListener),
        playerFactory = playerFactory
    )

    /**
     * Primary Android runtime constructor sharing the Hilt-provided [NekoyumeAudioFocusManager].
     */
    constructor(
        context: Context,
        focusManager: NekoyumeAudioFocusManager
    ) : this(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
        dispatcher = Dispatchers.Main.immediate,
        ownsScope = true,
        focusManager = focusManager,
        playerFactory = createExoPlayerFactory(context)
    )

    /**
     * Convenience Android runtime constructor creating its own [NekoyumeAudioFocusManager].
     */
    constructor(context: Context) : this(
        context = context,
        focusManager = NekoyumeAudioFocusManager(context = context)
    )

    private val mutex = Mutex()
    private val playerLock = Any()
    private val players = ConcurrentHashMap<String, Player>()
    private val rampHandler = VolumeRampHandler(scope, dispatcher)

    @Volatile
    private var pausedByTransientFocusLoss: Boolean = false

    private val _mixState = MutableStateFlow(AudioMixState())
    override val mixState: StateFlow<AudioMixState> = _mixState.asStateFlow()

    init {
        focusManager?.listener = this
    }

    override suspend fun startTrack(
        soundId: String,
        assetPath: String,
        initialVolume: Float
    ): Result<Unit> = mutex.withLock {
        require(soundId.isNotBlank()) { "soundId cannot be blank" }
        val clampedVolume = if (initialVolume.isFinite()) initialVolume.coerceIn(0.0f, 1.0f) else 0.0f

        if (players.containsKey(soundId)) {
            return Result.success(Unit)
        }

        if (players.size >= AudioMixState.MAX_CONCURRENT_TRACKS) {
            return Result.failure(MaxTracksExceededException())
        }

        val wasEmpty = players.isEmpty()
        var createdPlayer: Player? = null

        try {
            if (wasEmpty && focusManager != null) {
                val granted = focusManager.requestAudioFocus()
                if (!granted) {
                    _mixState.update { it.copy(audioFocusState = AudioFocusState.LOST) }
                    return Result.failure(IllegalStateException("Audio focus denied"))
                }
            }

            withContext(dispatcher) {
                val player = playerFactory(soundId, assetPath)
                createdPlayer = player
                player.repeatMode = Player.REPEAT_MODE_ONE
                player.volume = 0.0f

                player.addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        when (playbackState) {
                            Player.STATE_BUFFERING -> updateTrackStatus(soundId, TrackPlaybackStatus.LOADING)
                            Player.STATE_READY -> {
                                val currentStatus = if (_mixState.value.isMasterPaused) {
                                    TrackPlaybackStatus.PAUSED
                                } else {
                                    TrackPlaybackStatus.PLAYING
                                }
                                updateTrackStatus(soundId, currentStatus)
                            }
                            Player.STATE_IDLE, Player.STATE_ENDED -> {
                                // Handled explicitly on stop/release
                            }
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        handleTrackError(soundId, error)
                    }
                })

                synchronized(playerLock) {
                    players[soundId] = player
                }

                _mixState.update { state ->
                    val updated = state.activeTracks.toMutableMap()
                    updated[soundId] = TrackPlaybackState(
                        soundId = soundId,
                        status = TrackPlaybackStatus.LOADING,
                        volume = clampedVolume
                    )
                    state.copy(activeTracks = updated)
                }

                player.prepare()
                val targetVolume = calculateEffectiveVolume(clampedVolume, isMuted = false)
                if (!_mixState.value.isMasterPaused) {
                    player.play()
                    rampHandler.rampVolume(
                        targetId = soundId,
                        fromVolume = 0.0f,
                        toVolume = targetVolume,
                        onVolumeStep = { stepVolume -> setPlayerVolumeSafely(soundId, stepVolume) }
                    )
                } else {
                    player.volume = targetVolume
                    updateTrackStatus(soundId, TrackPlaybackStatus.PAUSED)
                }
            }

            Result.success(Unit)
        } catch (ce: CancellationException) {
            cleanupFailedStart(soundId, createdPlayer)
            throw ce
        } catch (e: Exception) {
            cleanupFailedStart(soundId, createdPlayer)
            Result.failure(e)
        }
    }

    override suspend fun stopTrack(soundId: String): Result<Unit> = mutex.withLock {
        rampHandler.cancel(soundId)
        val removedPlayer: Player?
        val isNowEmpty: Boolean
        synchronized(playerLock) {
            removedPlayer = players.remove(soundId)
            isNowEmpty = players.isEmpty()
        }
        if (removedPlayer == null) {
            return Result.success(Unit)
        }

        withContext(dispatcher) {
            releasePlayer(removedPlayer)
        }

        _mixState.update { state ->
            val updated = state.activeTracks.toMutableMap()
            updated.remove(soundId)
            state.copy(activeTracks = updated)
        }

        if (isNowEmpty) {
            pausedByTransientFocusLoss = false
            focusManager?.abandonAudioFocus()
        }
        Result.success(Unit)
    }

    override fun setTrackVolume(soundId: String, volume: Float) {
        val clamped = if (volume.isFinite()) volume.coerceIn(0.0f, 1.0f) else 0.0f
        _mixState.update { state ->
            val updated = state.activeTracks.toMutableMap()
            val current = updated[soundId] ?: return@update state
            updated[soundId] = current.copy(volume = clamped)
            state.copy(activeTracks = updated)
        }
        applyTrackHardwareVolume(soundId)
    }

    override fun setTrackMuted(soundId: String, isMuted: Boolean) {
        _mixState.update { state ->
            val updated = state.activeTracks.toMutableMap()
            val current = updated[soundId] ?: return@update state
            updated[soundId] = current.copy(isMuted = isMuted)
            state.copy(activeTracks = updated)
        }
        applyTrackHardwareVolume(soundId)
    }

    override fun setMasterVolume(volume: Float) {
        val clamped = if (volume.isFinite()) volume.coerceIn(0.0f, 1.0f) else 0.0f
        _mixState.update { it.copy(masterVolume = clamped) }
        val activeIds = synchronized(playerLock) { players.keys.toList() }
        activeIds.forEach { applyTrackHardwareVolume(it) }
    }

    override fun pauseAll() {
        pausedByTransientFocusLoss = false
        pauseAllInternal()
    }

    override fun resumeAll() {
        pausedByTransientFocusLoss = false
        val activePlayers = synchronized(playerLock) { players.values.toList() }
        _mixState.update { state ->
            val updated = state.activeTracks.mapValues { (_, track) ->
                if (track.status == TrackPlaybackStatus.PAUSED) {
                    track.copy(status = TrackPlaybackStatus.PLAYING)
                } else {
                    track
                }
            }
            state.copy(isMasterPaused = false, activeTracks = updated)
        }
        activePlayers.forEach { it.play() }
    }

    override fun stopAll() {
        pausedByTransientFocusLoss = false
        rampHandler.cancelAll()
        val playersToRelease: List<Player>
        synchronized(playerLock) {
            playersToRelease = players.values.toList()
            players.clear()
        }
        playersToRelease.forEach { releasePlayer(it) }
        focusManager?.abandonAudioFocus()
        _mixState.update { it.copy(activeTracks = emptyMap(), isMasterPaused = false) }
    }

    override fun getTrackState(soundId: String): Flow<TrackPlaybackState?> {
        return mixState.map { it.activeTracks[soundId] }.distinctUntilChanged()
    }

    override fun release() {
        stopAll()
        if (ownsScope) {
            scope.cancel()
        }
    }

    override fun onFocusGained() {
        val shouldResume = pausedByTransientFocusLoss
        pausedByTransientFocusLoss = false
        _mixState.update { it.copy(audioFocusState = AudioFocusState.ACQUIRED) }
        val activeIds = synchronized(playerLock) { players.keys.toList() }
        activeIds.forEach { applyTrackHardwareVolume(it) }
        if (shouldResume) {
            resumeAll()
        }
    }

    override fun onFocusDucked() {
        _mixState.update { it.copy(audioFocusState = AudioFocusState.DUCKED) }
        val activeIds = synchronized(playerLock) { players.keys.toList() }
        activeIds.forEach { applyTrackHardwareVolume(it) }
    }

    override fun onFocusLostTransient() {
        val wasActivelyPlaying = !_mixState.value.isMasterPaused && _mixState.value.hasActiveTracks
        _mixState.update { it.copy(audioFocusState = AudioFocusState.LOST) }
        if (wasActivelyPlaying) {
            pausedByTransientFocusLoss = true
            pauseAllInternal()
        }
    }

    override fun onFocusLost() {
        pausedByTransientFocusLoss = false
        _mixState.update { it.copy(audioFocusState = AudioFocusState.LOST) }
        pauseAllInternal()
    }

    override fun onBecomingNoisy() {
        pauseAll()
    }

    private fun pauseAllInternal() {
        val activePlayers = synchronized(playerLock) { players.values.toList() }
        _mixState.update { state ->
            val updated = state.activeTracks.mapValues { (_, track) ->
                if (track.status == TrackPlaybackStatus.PLAYING) {
                    track.copy(status = TrackPlaybackStatus.PAUSED)
                } else {
                    track
                }
            }
            state.copy(isMasterPaused = true, activeTracks = updated)
        }
        activePlayers.forEach { it.pause() }
    }

    private fun cleanupFailedStart(soundId: String, createdPlayer: Player?) {
        rampHandler.cancel(soundId)
        val removedPlayer: Player?
        val isNowEmpty: Boolean
        synchronized(playerLock) {
            removedPlayer = players.remove(soundId)
            isNowEmpty = players.isEmpty()
        }
        (removedPlayer ?: createdPlayer)?.let { releasePlayer(it) }
        _mixState.update { state ->
            if (!state.activeTracks.containsKey(soundId)) return@update state
            val updated = state.activeTracks.toMutableMap()
            updated.remove(soundId)
            state.copy(activeTracks = updated)
        }
        if (isNowEmpty) {
            focusManager?.abandonAudioFocus()
        }
    }

    private fun handleTrackError(soundId: String, error: PlaybackException) {
        rampHandler.cancel(soundId)
        val brokenPlayer: Player?
        val isNowEmpty: Boolean
        synchronized(playerLock) {
            brokenPlayer = players.remove(soundId)
            isNowEmpty = players.isEmpty()
        }
        brokenPlayer?.let { releasePlayer(it) }
        _mixState.update { state ->
            val updated = state.activeTracks.toMutableMap()
            val current = updated[soundId] ?: return@update state
            updated[soundId] = current.copy(
                status = TrackPlaybackStatus.ERROR,
                errorMessage = error.message ?: "Playback error"
            )
            state.copy(activeTracks = updated)
        }
        if (isNowEmpty) {
            pausedByTransientFocusLoss = false
            focusManager?.abandonAudioFocus()
        }
    }

    private fun updateTrackStatus(soundId: String, status: TrackPlaybackStatus) {
        _mixState.update { state ->
            val updated = state.activeTracks.toMutableMap()
            val current = updated[soundId] ?: return@update state
            if (current.status == TrackPlaybackStatus.ERROR) return@update state
            updated[soundId] = current.copy(status = status)
            state.copy(activeTracks = updated)
        }
    }

    private fun calculateEffectiveVolume(trackVolume: Float, isMuted: Boolean): Float {
        val state = _mixState.value
        return computeEffectiveVolume(
            trackVolume = trackVolume,
            masterVolume = state.masterVolume,
            isMuted = isMuted,
            isDucked = state.audioFocusState == AudioFocusState.DUCKED
        )
    }

    private fun setPlayerVolumeSafely(soundId: String, volume: Float) {
        val player = synchronized(playerLock) { players[soundId] } ?: return
        try {
            player.volume = volume
        } catch (_: Exception) {
            // Player released concurrently
        }
    }

    private fun applyTrackHardwareVolume(soundId: String) {
        val player = synchronized(playerLock) { players[soundId] } ?: return
        val track = _mixState.value.activeTracks[soundId] ?: return
        val targetVolume = calculateEffectiveVolume(track.volume, track.isMuted)
        val currentVolume = try {
            player.volume
        } catch (_: Exception) {
            return
        }
        rampHandler.rampVolume(
            targetId = soundId,
            fromVolume = currentVolume,
            toVolume = targetVolume,
            onVolumeStep = { stepVolume -> setPlayerVolumeSafely(soundId, stepVolume) }
        )
    }

    private fun releasePlayer(player: Player) {
        try {
            player.stop()
            player.release()
        } catch (_: Exception) {
            // Player already stopped or released
        }
    }

    private object NoOpFocusListener : AudioFocusChangeListener {
        override fun onFocusGained() {}
        override fun onFocusDucked() {}
        override fun onFocusLost() {}
        override fun onBecomingNoisy() {}
    }

    companion object {
        private fun createExoPlayerFactory(context: Context): (String, String) -> Player {
            val appContext = context.applicationContext
            val audioAttributes = AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build()
            return { _, assetPath ->
                val player = ExoPlayer.Builder(appContext)
                    .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ false)
                    .setWakeMode(C.WAKE_MODE_LOCAL)
                    .build()
                val uri = "asset:///$assetPath".toUri()
                player.setMediaItem(MediaItem.fromUri(uri))
                player
            }
        }
    }
}
