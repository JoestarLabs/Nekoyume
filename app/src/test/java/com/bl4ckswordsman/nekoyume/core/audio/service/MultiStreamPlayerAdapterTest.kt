package com.bl4ckswordsman.nekoyume.core.audio.service

import androidx.media3.common.Player
import com.bl4ckswordsman.nekoyume.core.audio.model.AudioMixState
import com.bl4ckswordsman.nekoyume.core.audio.model.TrackPlaybackState
import com.bl4ckswordsman.nekoyume.core.audio.model.TrackPlaybackStatus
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
import java.lang.reflect.Proxy

@OptIn(ExperimentalCoroutinesApi::class)
class MultiStreamPlayerAdapterTest {

    private lateinit var fakeEngine: FakeAudioLoopEngine
    private lateinit var dummyPlayer: Player
    private var delegateAddListenerCalled = false
    private lateinit var testDispatcher: kotlinx.coroutines.test.TestDispatcher
    private lateinit var testScope: TestScope

    @Before
    fun setUp() {
        fakeEngine = FakeAudioLoopEngine()
        delegateAddListenerCalled = false
        testDispatcher = StandardTestDispatcher()
        testScope = TestScope(testDispatcher)
        dummyPlayer = Proxy.newProxyInstance(
            Player::class.java.classLoader,
            arrayOf(Player::class.java)
        ) { _, method, _ ->
            if (method.name == "addListener") {
                delegateAddListenerCalled = true
            }
            when (method.returnType) {
                Boolean::class.javaPrimitiveType -> false
                Int::class.javaPrimitiveType -> 0
                Long::class.javaPrimitiveType -> 0L
                Float::class.javaPrimitiveType -> 0f
                else -> null
            }
        } as Player
    }

    @Test
    fun adapter_transportCommandsAndPlayWhenReady_forwardToEngine() {
        val adapter = MultiStreamPlayerAdapter(dummyPlayer, fakeEngine, testScope)
        adapter.play()
        assertTrue(fakeEngine.resumeAllCalled)

        adapter.pause()
        assertTrue(fakeEngine.pauseAllCalled)

        adapter.stop()
        assertTrue(fakeEngine.stopAllCalled)

        fakeEngine.resumeAllCalled = false
        fakeEngine.pauseAllCalled = false
        adapter.playWhenReady = true
        assertTrue(fakeEngine.resumeAllCalled)
        adapter.playWhenReady = false
        assertTrue(fakeEngine.pauseAllCalled)
    }

    @Test
    fun adapter_doesNotForwardListenersToIdleDelegatePlayer() {
        val adapter = MultiStreamPlayerAdapter(dummyPlayer, fakeEngine, testScope)
        val listener = object : Player.Listener {}
        adapter.addListener(listener)
        assertFalse(delegateAddListenerCalled)
        adapter.removeListener(listener)
    }

    @Test
    fun adapter_commandsAvailable_includesTransportControls() {
        val adapter = MultiStreamPlayerAdapter(dummyPlayer, fakeEngine, testScope)
        val commands = adapter.availableCommands
        assertNotNull(commands)

        assertTrue(adapter.isCommandAvailable(Player.COMMAND_PLAY_PAUSE))
        assertTrue(adapter.isCommandAvailable(Player.COMMAND_STOP))
        assertTrue(adapter.isCommandAvailable(Player.COMMAND_GET_CURRENT_MEDIA_ITEM))
        assertTrue(adapter.isCommandAvailable(Player.COMMAND_GET_METADATA))
        assertFalse(adapter.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))
    }

    @Test
    fun adapter_mediaMetadata_usesDisplayNameResolverAndHandlesPausedState() = runTest {
        val names = mapOf(
            "rain" to "Gentle Rain",
            "white_noise" to "Classic White Noise"
        )
        val adapter = MultiStreamPlayerAdapter(
            player = dummyPlayer,
            audioEngine = fakeEngine,
            scope = testScope,
            displayNameResolver = { names[it] ?: MultiStreamPlayerAdapter.defaultDisplayName(it) }
        )

        val metadataZero = adapter.mediaMetadata
        assertEquals("Nekoyume", metadataZero.title.toString())
        assertEquals("Ready", metadataZero.artist.toString())
        assertNull(adapter.currentMediaItem)

        fakeEngine.emitMixState(
            AudioMixState(
                isMasterPaused = false,
                activeTracks = mapOf(
                    "rain" to TrackPlaybackState("rain", TrackPlaybackStatus.PLAYING, 0.8f),
                    "white_noise" to TrackPlaybackState("white_noise", TrackPlaybackStatus.PLAYING, 0.5f)
                )
            )
        )
        testScope.advanceUntilIdle()

        val metadataPlaying = adapter.mediaMetadata
        assertEquals("Nekoyume Soundscape", metadataPlaying.title.toString())
        assertEquals("Gentle Rain · Classic White Noise", metadataPlaying.displayTitle.toString())
        assertEquals("2 sounds playing", metadataPlaying.artist.toString())
        assertEquals(MultiStreamPlayerAdapter.MULTI_STREAM_MEDIA_ID, adapter.currentMediaItem?.mediaId)

        fakeEngine.pauseAll()
        testScope.advanceUntilIdle()

        val metadataPaused = adapter.mediaMetadata
        assertEquals("Gentle Rain · Classic White Noise", metadataPaused.displayTitle.toString())
        assertEquals("Paused", metadataPaused.artist.toString())
    }

    @Test
    fun adapter_listenerNotifications_firesOnEventsAndPausedToStopped() = runTest {
        val adapter = MultiStreamPlayerAdapter(dummyPlayer, fakeEngine, testScope)
        val observedStates = mutableListOf<Int>()
        var isPlayingReported: Boolean? = null
        var onEventsCount = 0

        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                isPlayingReported = isPlaying
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                observedStates.add(playbackState)
            }

            override fun onEvents(player: Player, events: Player.Events) {
                onEventsCount++
            }
        }

        adapter.addListener(listener)

        fakeEngine.emitMixState(
            AudioMixState(
                isMasterPaused = false,
                activeTracks = mapOf("rain" to TrackPlaybackState("rain", TrackPlaybackStatus.PLAYING, 0.8f))
            )
        )
        testScope.advanceUntilIdle()

        fakeEngine.pauseAll()
        testScope.advanceUntilIdle()

        fakeEngine.stopAll()
        testScope.advanceUntilIdle()

        assertEquals(false, isPlayingReported)
        assertTrue(observedStates.contains(Player.STATE_READY))
        assertEquals(Player.STATE_IDLE, observedStates.last())
        assertTrue("onEvents must be dispatched", onEventsCount >= 3)

        adapter.removeListener(listener)
    }
}
