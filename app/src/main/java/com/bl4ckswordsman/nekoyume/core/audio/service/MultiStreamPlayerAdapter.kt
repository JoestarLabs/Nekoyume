package com.bl4ckswordsman.nekoyume.core.audio.service

import androidx.annotation.OptIn
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.bl4ckswordsman.nekoyume.core.audio.AudioLoopEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Bridges the multi-stream [AudioLoopEngine] to AndroidX Media3's [Player] interface.
 *
 * Forwards system transport commands (play, pause, stop, playWhenReady) to the underlying
 * multi-stream engine and reflects aggregate playback state and soundscape metadata to the
 * [androidx.media3.session.MediaSession] without leaking events from the delegate player.
 */
@OptIn(UnstableApi::class)
class MultiStreamPlayerAdapter(
    player: Player,
    private val audioEngine: AudioLoopEngine,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    private val displayNameResolver: (String) -> String = ::defaultDisplayName
) : ForwardingPlayer(player) {

    private val customListeners = CopyOnWriteArraySet<Player.Listener>()

    init {
        scope.launch {
            audioEngine.mixState
                .map { Triple(it.isPlaying, it.hasActiveTracks, it.isMasterPaused) }
                .distinctUntilChanged()
                .collect { (isPlaying, hasActiveTracks, _) ->
                    val playbackState = if (hasActiveTracks) Player.STATE_READY else Player.STATE_IDLE
                    val events = Player.Events(
                        FlagSet.Builder()
                            .addAll(
                                Player.EVENT_IS_PLAYING_CHANGED,
                                Player.EVENT_PLAY_WHEN_READY_CHANGED,
                                Player.EVENT_PLAYBACK_STATE_CHANGED
                            )
                            .build()
                    )
                    for (listener in customListeners) {
                        listener.onIsPlayingChanged(isPlaying)
                        listener.onPlayWhenReadyChanged(
                            isPlaying,
                            Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST
                        )
                        listener.onPlaybackStateChanged(playbackState)
                        listener.onEvents(this@MultiStreamPlayerAdapter, events)
                    }
                }
        }

        scope.launch {
            audioEngine.mixState
                .map { state ->
                    Triple(state.activeTracks.keys, state.playingTrackCount, state.isMasterPaused)
                }
                .distinctUntilChanged()
                .collect {
                    val metadata = mediaMetadata
                    val events = Player.Events(
                        FlagSet.Builder()
                            .add(Player.EVENT_MEDIA_METADATA_CHANGED)
                            .build()
                    )
                    for (listener in customListeners) {
                        listener.onMediaMetadataChanged(metadata)
                        listener.onEvents(this@MultiStreamPlayerAdapter, events)
                    }
                }
        }
    }

    override fun addListener(listener: Player.Listener) {
        // Intentionally do not forward to super so idle delegate events never leak to MediaSession.
        customListeners.add(listener)
    }

    override fun removeListener(listener: Player.Listener) {
        customListeners.remove(listener)
    }

    override fun play() {
        audioEngine.resumeAll()
    }

    override fun pause() {
        audioEngine.pauseAll()
    }

    override fun stop() {
        audioEngine.stopAll()
    }

    override fun setPlayWhenReady(playWhenReady: Boolean) {
        if (playWhenReady) {
            play()
        } else {
            pause()
        }
    }

    override fun isPlaying(): Boolean {
        return audioEngine.mixState.value.isPlaying
    }

    override fun getPlayWhenReady(): Boolean {
        return audioEngine.mixState.value.isPlaying
    }

    override fun getPlaybackState(): Int {
        val mix = audioEngine.mixState.value
        return if (mix.hasActiveTracks) Player.STATE_READY else Player.STATE_IDLE
    }

    override fun getAvailableCommands(): Player.Commands {
        return Player.Commands.Builder()
            .add(Player.COMMAND_PLAY_PAUSE)
            .add(Player.COMMAND_STOP)
            .add(Player.COMMAND_GET_CURRENT_MEDIA_ITEM)
            .add(Player.COMMAND_GET_METADATA)
            .build()
    }

    override fun isCommandAvailable(command: Int): Boolean {
        return command == Player.COMMAND_PLAY_PAUSE ||
            command == Player.COMMAND_STOP ||
            command == Player.COMMAND_GET_CURRENT_MEDIA_ITEM ||
            command == Player.COMMAND_GET_METADATA
    }

    override fun getMediaMetadata(): MediaMetadata {
        val mix = audioEngine.mixState.value
        val activeKeys = mix.activeTracks.keys
        if (activeKeys.isEmpty()) {
            return MediaMetadata.Builder()
                .setTitle("Nekoyume")
                .setArtist("Ready")
                .setDescription("Ready")
                .build()
        }

        val soundNames = activeKeys.joinToString(" · ") { displayNameResolver(it) }
        val secondaryText = if (mix.isPlaying) {
            val count = mix.playingTrackCount
            if (count == 1) "1 sound playing" else "$count sounds playing"
        } else {
            "Paused"
        }

        return MediaMetadata.Builder()
            .setTitle("Nekoyume Soundscape")
            .setDisplayTitle(soundNames)
            .setSubtitle(soundNames)
            .setArtist(secondaryText)
            .setDescription(secondaryText)
            .build()
    }

    override fun getCurrentMediaItem(): MediaItem? {
        if (!audioEngine.mixState.value.hasActiveTracks) {
            return null
        }
        return MediaItem.Builder()
            .setMediaId(MULTI_STREAM_MEDIA_ID)
            .setMediaMetadata(mediaMetadata)
            .build()
    }

    fun releaseAdapter() {
        scope.cancel()
        customListeners.clear()
    }

    companion object {
        const val MULTI_STREAM_MEDIA_ID = "nekoyume_multi_stream"

        internal fun defaultDisplayName(soundId: String): String {
            return soundId
                .replace('_', ' ')
                .replace('-', ' ')
                .split(' ')
                .filter { it.isNotBlank() }
                .joinToString(" ") { part ->
                    part.replaceFirstChar { ch ->
                        if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString()
                    }
                }
        }
    }
}
