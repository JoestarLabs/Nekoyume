package com.bl4ckswordsman.nekoyume.core.audio.service

import com.bl4ckswordsman.nekoyume.core.audio.model.AudioMixState
import com.bl4ckswordsman.nekoyume.core.audio.model.TrackPlaybackState
import com.bl4ckswordsman.nekoyume.core.audio.model.TrackPlaybackStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServiceLifecycleRecoveryTest {

    @Test
    fun onTaskRemoved_sustainsPlayingAudioAndDismissesPausedAudio() {
        var stopSelfCalled = false

        ServiceLifecycleHandler.handleTaskRemoved(
            isPlaying = true,
            onStopService = { stopSelfCalled = true }
        )
        assertFalse("Service must NOT be stopped when playing on task removed", stopSelfCalled)

        ServiceLifecycleHandler.handleTaskRemoved(
            isPlaying = false,
            onStopService = { stopSelfCalled = true }
        )
        assertTrue("Service must be stopped when not playing on task removed", stopSelfCalled)
    }

    @Test
    fun processRevival_restoresSavedMixStateInPausedCondition() {
        val originalMix = AudioMixState(
            isMasterPaused = false,
            masterVolume = 0.85f,
            activeTracks = mapOf(
                "rain" to TrackPlaybackState("rain", TrackPlaybackStatus.PLAYING, 0.75f, isMuted = false),
                "fire" to TrackPlaybackState("fire", TrackPlaybackStatus.PLAYING, 0.40f, isMuted = true)
            )
        )

        val serialized = ServiceStateRestorer.serialize(originalMix)
        val restored = ServiceStateRestorer.deserialize(serialized)
        assertNotNull(restored)

        assertTrue("Restored mix must have isMasterPaused = true", restored!!.isMasterPaused)
        assertEquals(0.85f, restored.masterVolume, 0.001f)
        assertEquals(2, restored.activeTracks.size)

        val rainTrack = restored.activeTracks["rain"]
        assertNotNull(rainTrack)
        assertEquals(TrackPlaybackStatus.PAUSED, rainTrack!!.status)
        assertEquals(0.75f, rainTrack.volume, 0.001f)
        assertFalse(rainTrack.isMuted)

        val fireTrack = restored.activeTracks["fire"]
        assertNotNull(fireTrack)
        assertEquals(TrackPlaybackStatus.PAUSED, fireTrack!!.status)
        assertEquals(0.40f, fireTrack.volume, 0.001f)
        assertTrue(fireTrack.isMuted)
        assertFalse(restored.isPlaying)
    }

    @Test
    fun processRevival_sanitizesOutOfRangeVolumesAndCapsTracksAndSkipsBlankIds() {
        val messyJson = """
            {
              "masterVolume": 2.5,
              "tracks": [
                { "soundId": "   ", "volume": 0.5 },
                { "soundId": "t1", "volume": -0.4 },
                { "soundId": "t2", "volume": 1.8 },
                { "soundId": "t3", "volume": 0.3 },
                { "soundId": "t4", "volume": 0.4 },
                { "soundId": "t5", "volume": 0.5 },
                { "soundId": "t6", "volume": 0.6 },
                { "soundId": "t7", "volume": 0.7 },
                { "soundId": "t8", "volume": 0.8 },
                { "soundId": "t9", "volume": 0.9 }
              ]
            }
        """.trimIndent()

        val restored = ServiceStateRestorer.deserialize(messyJson)
        assertNotNull(restored)
        assertEquals(1.0f, restored!!.masterVolume, 0.001f)
        assertEquals(AudioMixState.MAX_CONCURRENT_TRACKS, restored.activeTracks.size)
        assertEquals(0.0f, restored.activeTracks["t1"]!!.volume, 0.001f)
        assertEquals(1.0f, restored.activeTracks["t2"]!!.volume, 0.001f)
        assertNull(restored.activeTracks["t9"])
    }

    @Test
    fun processRevival_emptyOrCorruptState_returnsNull() {
        assertNull(ServiceStateRestorer.deserialize(""))
        assertNull(ServiceStateRestorer.deserialize("invalid json string"))
        assertNull(ServiceStateRestorer.deserialize("""{"masterVolume": 0.8, "tracks": []}"""))
    }
}
