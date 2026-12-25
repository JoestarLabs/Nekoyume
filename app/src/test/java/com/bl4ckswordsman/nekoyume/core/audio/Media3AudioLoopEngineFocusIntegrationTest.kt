package com.bl4ckswordsman.nekoyume.core.audio

import androidx.media3.common.Player
import com.bl4ckswordsman.nekoyume.core.audio.model.AudioFocusState
import com.bl4ckswordsman.nekoyume.core.audio.model.TrackPlaybackStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap

@OptIn(ExperimentalCoroutinesApi::class)
class Media3AudioLoopEngineFocusIntegrationTest {

    private class VolumeTrackingPlayer : Player by FakePlayerStub() {
        var hardwareVolume: Float = 1.0f
        var isPlayingInternal: Boolean = false
        val listeners = mutableListOf<Player.Listener>()

        override fun play() {
            isPlayingInternal = true
            listeners.forEach { it.onPlaybackStateChanged(Player.STATE_READY) }
        }

        override fun pause() {
            isPlayingInternal = false
        }

        override fun setVolume(volume: Float) {
            hardwareVolume = volume
        }

        override fun getVolume(): Float = hardwareVolume

        override fun addListener(listener: Player.Listener) {
            listeners.add(listener)
        }
    }

    @Test
    fun computeEffectiveVolume_handlesMuteDuckAndNonFinite() {
        assertEquals(0.0f, computeEffectiveVolume(0.8f, 1.0f, isMuted = true, isDucked = false), 0.001f)
        assertEquals(0.24f, computeEffectiveVolume(0.8f, 1.0f, isMuted = false, isDucked = true), 0.001f)
        assertEquals(0.4f, computeEffectiveVolume(0.8f, 0.5f, isMuted = false, isDucked = false), 0.001f)
        assertEquals(0.0f, computeEffectiveVolume(Float.NaN, 1.0f, isMuted = false, isDucked = false), 0.001f)
    }

    @Test
    fun onFocusDucked_smoothlyAttenuatesHardwareVolumeByAtLeast60Percent() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val players = ConcurrentHashMap<String, VolumeTrackingPlayer>()

        val engine = Media3AudioLoopEngine(
            scope = testScope,
            dispatcher = testDispatcher,
            playerFactory = { soundId, _ ->
                VolumeTrackingPlayer().also { players[soundId] = it }
            }
        )

        engine.startTrack("rain", "sounds/rain.ogg", 1.0f)
        testScheduler.advanceTimeBy(35L)
        assertEquals(1.0f, players["rain"]?.hardwareVolume ?: 0f, 0.01f)

        engine.onFocusDucked()
        testScheduler.advanceTimeBy(35L)

        assertEquals(AudioFocusState.DUCKED, engine.mixState.first().audioFocusState)
        assertEquals(0.3f, players["rain"]?.hardwareVolume ?: 0f, 0.01f)

        engine.onFocusGained()
        testScheduler.advanceTimeBy(35L)

        assertEquals(AudioFocusState.ACQUIRED, engine.mixState.first().audioFocusState)
        assertEquals(1.0f, players["rain"]?.hardwareVolume ?: 0f, 0.01f)
    }

    @Test
    fun onFocusLostTransient_autoResumesWhenFocusRegained() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val players = ConcurrentHashMap<String, VolumeTrackingPlayer>()

        val engine = Media3AudioLoopEngine(
            scope = testScope,
            dispatcher = testDispatcher,
            playerFactory = { soundId, _ ->
                VolumeTrackingPlayer().also { players[soundId] = it }
            }
        )

        engine.startTrack("rain", "sounds/rain.ogg", 1.0f)
        testScheduler.advanceTimeBy(35L)

        engine.onFocusLostTransient()
        assertTrue(engine.mixState.first().isMasterPaused)
        assertFalse(players["rain"]!!.isPlayingInternal)

        engine.onFocusGained()
        assertFalse(engine.mixState.first().isMasterPaused)
        assertTrue(players["rain"]!!.isPlayingInternal)
        assertEquals(TrackPlaybackStatus.PLAYING, engine.mixState.first().activeTracks["rain"]?.status)
    }

    @Test
    fun onFocusLost_permanentLossDoesNotAutoResumeOnFocusGained() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val players = ConcurrentHashMap<String, VolumeTrackingPlayer>()

        val engine = Media3AudioLoopEngine(
            scope = testScope,
            dispatcher = testDispatcher,
            playerFactory = { soundId, _ ->
                VolumeTrackingPlayer().also { players[soundId] = it }
            }
        )

        engine.startTrack("rain", "sounds/rain.ogg", 1.0f)
        engine.startTrack("forest", "sounds/forest.ogg", 1.0f)
        testScheduler.advanceTimeBy(35L)

        engine.onFocusLost()
        assertEquals(AudioFocusState.LOST, engine.mixState.first().audioFocusState)
        assertTrue(engine.mixState.first().isMasterPaused)

        engine.onFocusGained()
        assertTrue(engine.mixState.first().isMasterPaused)
        assertFalse(players["rain"]!!.isPlayingInternal)
    }

    @Test
    fun onBecomingNoisy_pausesPlaybackImmediately() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val players = ConcurrentHashMap<String, VolumeTrackingPlayer>()

        val engine = Media3AudioLoopEngine(
            scope = testScope,
            dispatcher = testDispatcher,
            playerFactory = { soundId, _ ->
                VolumeTrackingPlayer().also { players[soundId] = it }
            }
        )

        engine.startTrack("rain", "sounds/rain.ogg", 1.0f)
        testScheduler.advanceTimeBy(35L)

        engine.onBecomingNoisy()
        assertTrue(engine.mixState.first().isMasterPaused)
        assertEquals(false, players["rain"]?.isPlayingInternal)
    }
}
