package com.bl4ckswordsman.nekoyume.core.audio

import android.media.AudioManager
import com.bl4ckswordsman.nekoyume.core.audio.focus.AudioFocusChangeListener
import com.bl4ckswordsman.nekoyume.core.audio.focus.NekoyumeAudioFocusManager
import com.bl4ckswordsman.nekoyume.core.audio.model.AudioFocusState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFocusManagerTest {

    private class TestFocusListener : AudioFocusChangeListener {
        var gainedCalled = false
        var duckedCalled = false
        var lostTransientCalled = false
        var lostCalled = false
        var noisyCalled = false

        override fun onFocusGained() {
            gainedCalled = true
        }

        override fun onFocusDucked() {
            duckedCalled = true
        }

        override fun onFocusLostTransient() {
            lostTransientCalled = true
        }

        override fun onFocusLost() {
            lostCalled = true
        }

        override fun onBecomingNoisy() {
            noisyCalled = true
        }

        fun reset() {
            gainedCalled = false
            duckedCalled = false
            lostTransientCalled = false
            lostCalled = false
            noisyCalled = false
        }
    }

    @Test
    fun handleFocusChange_transientCanDuck_transitionsToDucked() {
        val listener = TestFocusListener()
        val manager = NekoyumeAudioFocusManager(listener = listener)

        manager.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)

        assertEquals(AudioFocusState.DUCKED, manager.focusState.value)
        assertTrue(listener.duckedCalled)
    }

    @Test
    fun handleFocusChange_transientLoss_invokesTransientCallbackOnly() {
        val listener = TestFocusListener()
        val manager = NekoyumeAudioFocusManager(listener = listener)

        manager.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)

        assertEquals(AudioFocusState.LOST, manager.focusState.value)
        assertTrue(listener.lostTransientCalled)
        assertFalse(listener.lostCalled)
    }

    @Test
    fun handleFocusChange_gain_transitionsToAcquired() {
        val listener = TestFocusListener()
        val manager = NekoyumeAudioFocusManager(listener = listener)

        manager.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
        listener.reset()

        manager.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)

        assertEquals(AudioFocusState.ACQUIRED, manager.focusState.value)
        assertTrue(listener.gainedCalled)
    }

    @Test
    fun handleFocusChange_permanentLoss_transitionsToLost() {
        val listener = TestFocusListener()
        val manager = NekoyumeAudioFocusManager(listener = listener)

        manager.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)

        assertEquals(AudioFocusState.LOST, manager.focusState.value)
        assertTrue(listener.lostCalled)
        assertFalse(listener.lostTransientCalled)
    }

    @Test
    fun requestAndAbandonAudioFocus_withNullAudioManager_updatesFocusState() {
        val manager = NekoyumeAudioFocusManager(listener = TestFocusListener())

        assertTrue(manager.requestAudioFocus())
        assertEquals(AudioFocusState.ACQUIRED, manager.focusState.value)

        manager.abandonAudioFocus()
        assertEquals(AudioFocusState.NONE, manager.focusState.value)
    }

    @Test
    fun handleBecomingNoisy_triggersListenerCallback() {
        val listener = TestFocusListener()
        val manager = NekoyumeAudioFocusManager(listener = listener)

        manager.onBecomingNoisy()

        assertTrue(listener.noisyCalled)
    }
}
