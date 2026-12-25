package com.bl4ckswordsman.nekoyume.di

import com.bl4ckswordsman.nekoyume.core.audio.AudioLoopEngine
import com.bl4ckswordsman.nekoyume.core.audio.focus.NekoyumeAudioFocusManager
import com.bl4ckswordsman.nekoyume.core.audio.repository.SoundCatalogRepository
import com.bl4ckswordsman.nekoyume.core.audio.service.MixStatePersistence
import com.bl4ckswordsman.nekoyume.core.audio.service.PlaybackServiceController
import com.bl4ckswordsman.nekoyume.core.audio.service.ServicePlaybackState
import com.bl4ckswordsman.nekoyume.core.audio.service.ServiceState
import dagger.Provides
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.inject.Singleton

class AudioModuleTest {

    @Test
    fun audioModule_hasRequiredAnnotations() {
        val moduleClass = AudioModule::class.java
        val annotationNames = moduleClass.annotations.map { it.annotationClass.java.name }
        assertTrue(
            "AudioModule must have @Module or @InstallIn, found: $annotationNames",
            annotationNames.any { it.contains("Module") || it.contains("InstallIn") }
        )
    }

    @Test
    fun provideAudioLoopEngine_injectsSharedAudioFocusManager() {
        val method = AudioModule::class.java.methods.firstOrNull { it.name == "provideAudioLoopEngine" }
        assertNotNull(method)
        assertTrue(method!!.isAnnotationPresent(Provides::class.java))
        assertTrue(method.isAnnotationPresent(Singleton::class.java))
        assertEquals(AudioLoopEngine::class.java, method.returnType)
        assertTrue(
            "provideAudioLoopEngine must inject the singleton NekoyumeAudioFocusManager",
            method.parameterTypes.contains(NekoyumeAudioFocusManager::class.java)
        )
    }

    @Test
    fun providePlaybackServiceController_injectsCatalogRepositoryAndPersistence() {
        val method = AudioModule::class.java.methods.firstOrNull { it.name == "providePlaybackServiceController" }
        assertNotNull(method)
        assertTrue(method!!.isAnnotationPresent(Provides::class.java))
        assertTrue(method.isAnnotationPresent(Singleton::class.java))
        assertEquals(PlaybackServiceController::class.java, method.returnType)
        assertTrue(method.parameterTypes.contains(SoundCatalogRepository::class.java))
        assertTrue(method.parameterTypes.contains(MixStatePersistence::class.java))
    }

    @Test
    fun provideAllCoreSingletons_areAnnotated() {
        val expected = mapOf(
            "provideSoundCatalogRepository" to SoundCatalogRepository::class.java,
            "provideAudioFocusManager" to NekoyumeAudioFocusManager::class.java,
            "provideMixStatePersistence" to MixStatePersistence::class.java,
            "provideSessionToken" to androidx.media3.session.SessionToken::class.java
        )
        expected.forEach { (name, returnType) ->
            val method = AudioModule::class.java.methods.firstOrNull { it.name == name }
            assertNotNull("$name must exist", method)
            assertTrue("$name must have @Provides", method!!.isAnnotationPresent(Provides::class.java))
            assertTrue("$name must have @Singleton", method.isAnnotationPresent(Singleton::class.java))
            assertEquals(returnType, method.returnType)
        }
    }

    @Test
    fun serviceState_enforcesInvariants() {
        val defaultState = ServiceState()
        assertEquals(ServicePlaybackState.STOPPED, defaultState.playbackState)
        assertEquals(false, defaultState.isForeground)
        assertEquals(0, defaultState.activeTrackCount)
        assertNull(defaultState.pausedTimestampEpochMs)
        assertTrue(defaultState.hasNotificationPermission)

        val validPlaying = ServiceState(
            playbackState = ServicePlaybackState.PLAYING,
            isForeground = true,
            activeTrackCount = 2
        )
        assertTrue(validPlaying.isPlaying)
    }

    @Test(expected = IllegalArgumentException::class)
    fun serviceState_playingState_throwsIfForegroundIsFalse() {
        ServiceState(playbackState = ServicePlaybackState.PLAYING, isForeground = false, activeTrackCount = 2)
    }

    @Test(expected = IllegalArgumentException::class)
    fun serviceState_pausedState_throwsIfTimestampIsNull() {
        ServiceState(playbackState = ServicePlaybackState.PAUSED, isForeground = false, activeTrackCount = 1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun serviceState_stoppedState_throwsIfTimestampIsNotNull() {
        ServiceState(
            playbackState = ServicePlaybackState.STOPPED,
            isForeground = false,
            activeTrackCount = 0,
            pausedTimestampEpochMs = 9999L
        )
    }
}
