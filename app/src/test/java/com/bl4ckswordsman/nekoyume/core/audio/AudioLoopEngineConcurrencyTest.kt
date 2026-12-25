package com.bl4ckswordsman.nekoyume.core.audio

import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import com.bl4ckswordsman.nekoyume.core.audio.model.TrackPlaybackStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap

@OptIn(ExperimentalCoroutinesApi::class)
class AudioLoopEngineConcurrencyTest {

    private class FakeAudioPlayer(
        private val failOnPrepare: Boolean = false
    ) : Player by FakePlayerStub() {
        var isPlayingInternal = false
        var repeatModeInternal = Player.REPEAT_MODE_OFF
        var volumeInternal = 1.0f
        var isReleased = false
        var volumeWritesAfterRelease = 0
        val listeners = mutableListOf<Player.Listener>()

        override fun prepare() {
            if (failOnPrepare) {
                throw IllegalStateException("Simulated prepare failure")
            }
        }

        override fun play() {
            isPlayingInternal = true
            listeners.forEach { it.onIsPlayingChanged(true) }
            listeners.forEach { it.onPlaybackStateChanged(Player.STATE_READY) }
        }

        override fun pause() {
            isPlayingInternal = false
            listeners.forEach { it.onIsPlayingChanged(false) }
        }

        override fun stop() {
            isPlayingInternal = false
            listeners.forEach { it.onPlaybackStateChanged(Player.STATE_IDLE) }
        }

        override fun release() {
            isReleased = true
            isPlayingInternal = false
        }

        override fun setRepeatMode(repeatMode: Int) {
            repeatModeInternal = repeatMode
        }

        override fun getRepeatMode(): Int = repeatModeInternal

        override fun setVolume(volume: Float) {
            if (isReleased) {
                volumeWritesAfterRelease++
            }
            volumeInternal = volume
        }

        override fun getVolume(): Float = volumeInternal

        override fun addListener(listener: Player.Listener) {
            listeners.add(listener)
        }

        override fun removeListener(listener: Player.Listener) {
            listeners.remove(listener)
        }

        fun triggerError(message: String) {
            val exception = PlaybackException(message, null, PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
            listeners.toList().forEach { it.onPlayerError(exception) }
        }
    }

    private fun createEngine(
        testScope: TestScope,
        createdPlayers: ConcurrentHashMap<String, FakeAudioPlayer> = ConcurrentHashMap(),
        failOnPrepare: (String) -> Boolean = { false }
    ): Media3AudioLoopEngine {
        return Media3AudioLoopEngine(
            scope = testScope,
            dispatcher = StandardTestDispatcher(testScope.testScheduler),
            playerFactory = { soundId, _ ->
                FakeAudioPlayer(failOnPrepare = failOnPrepare(soundId)).also {
                    createdPlayers[soundId] = it
                }
            }
        )
    }

    @Test
    fun startTrack_allowsUpTo8ConcurrentTracks() = runTest {
        val createdPlayers = ConcurrentHashMap<String, FakeAudioPlayer>()
        val engine = createEngine(this, createdPlayers)

        for (i in 1..8) {
            val result = engine.startTrack("track_$i", "sounds/track_$i.ogg", 0.5f)
            assertTrue("Track $i should start successfully", result.isSuccess)
        }

        val state = engine.mixState.first()
        assertEquals(8, state.activeTracks.size)
        assertEquals(8, createdPlayers.size)
    }

    @Test
    fun startTrack_rejects9thTrackWithMaxTracksExceededException() = runTest {
        val engine = createEngine(this)

        for (i in 1..8) {
            assertTrue(engine.startTrack("track_$i", "sounds/track_$i.ogg").isSuccess)
        }

        val overflowResult = engine.startTrack("track_9", "sounds/track_9.ogg")
        assertTrue("9th track should fail", overflowResult.isFailure)
        assertTrue(overflowResult.exceptionOrNull() is MaxTracksExceededException)
        assertEquals(8, engine.mixState.first().activeTracks.size)
    }

    @Test
    fun startTrack_failureOnPrepare_releasesPlayerAndCleansState() = runTest {
        val createdPlayers = ConcurrentHashMap<String, FakeAudioPlayer>()
        val engine = createEngine(this, createdPlayers, failOnPrepare = { it == "broken" })

        val result = engine.startTrack("broken", "sounds/broken.ogg", 0.7f)
        assertTrue(result.isFailure)
        assertTrue(createdPlayers["broken"]?.isReleased == true)
        assertTrue(engine.mixState.first().activeTracks.isEmpty())
    }

    @Test
    fun stopTrack_cancelsInFlightRampBeforeWritingToReleasedPlayer() = runTest {
        val createdPlayers = ConcurrentHashMap<String, FakeAudioPlayer>()
        val engine = createEngine(this, createdPlayers)

        engine.startTrack("rain", "sounds/rain.ogg", 1.0f)
        testScheduler.runCurrent()
        engine.stopTrack("rain")
        testScheduler.advanceTimeBy(50L)
        testScheduler.runCurrent()

        assertTrue(createdPlayers["rain"]?.isReleased == true)
        assertEquals(0, createdPlayers["rain"]?.volumeWritesAfterRelease)
    }

    @Test
    fun onPlayerError_releasesPlayerAndPreservesErrorState() = runTest {
        val createdPlayers = ConcurrentHashMap<String, FakeAudioPlayer>()
        val engine = createEngine(this, createdPlayers)

        engine.startTrack("rain", "sounds/rain.ogg", 0.8f)
        createdPlayers["rain"]!!.triggerError("Decoder failed")

        assertTrue(createdPlayers["rain"]?.isReleased == true)
        val trackState = engine.mixState.first().activeTracks["rain"]
        assertNotNull(trackState)
        assertEquals(TrackPlaybackStatus.ERROR, trackState?.status)
        assertEquals("Decoder failed", trackState?.errorMessage)
    }

    @Test
    fun stopTrack_freesSlotForNewTrack() = runTest {
        val engine = createEngine(this)

        for (i in 1..8) {
            engine.startTrack("track_$i", "sounds/track_$i.ogg")
        }

        assertTrue(engine.stopTrack("track_1").isSuccess)
        assertEquals(7, engine.mixState.first().activeTracks.size)

        assertTrue(engine.startTrack("track_9", "sounds/track_9.ogg").isSuccess)
        assertEquals(8, engine.mixState.first().activeTracks.size)
        assertNotNull(engine.mixState.first().activeTracks["track_9"])
    }

    @Test
    fun stopAll_releasesAllPlayersAndEmitsIdleState() = runTest {
        val createdPlayers = ConcurrentHashMap<String, FakeAudioPlayer>()
        val engine = createEngine(this, createdPlayers)

        engine.startTrack("rain", "sounds/rain.ogg")
        engine.startTrack("forest", "sounds/forest.ogg")
        assertEquals(2, engine.mixState.first().activeTracks.size)

        engine.stopAll()

        assertEquals(0, engine.mixState.first().activeTracks.size)
        assertTrue(createdPlayers["rain"]?.isReleased == true)
        assertTrue(createdPlayers["forest"]?.isReleased == true)
    }
}
