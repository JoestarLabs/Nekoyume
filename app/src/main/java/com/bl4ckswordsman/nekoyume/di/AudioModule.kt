package com.bl4ckswordsman.nekoyume.di

import android.content.ComponentName
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import androidx.media3.session.SessionToken
import com.bl4ckswordsman.nekoyume.core.audio.AudioLoopEngine
import com.bl4ckswordsman.nekoyume.core.audio.Media3AudioLoopEngine
import com.bl4ckswordsman.nekoyume.core.audio.focus.NekoyumeAudioFocusManager
import com.bl4ckswordsman.nekoyume.core.audio.repository.AssetSoundCatalogRepository
import com.bl4ckswordsman.nekoyume.core.audio.repository.SoundCatalogRepository
import com.bl4ckswordsman.nekoyume.core.audio.service.DataStoreMixStatePersistence
import com.bl4ckswordsman.nekoyume.core.audio.service.MixStatePersistence
import com.bl4ckswordsman.nekoyume.core.audio.service.NekoyumePlaybackService
import com.bl4ckswordsman.nekoyume.core.audio.service.PlaybackServiceController
import com.bl4ckswordsman.nekoyume.core.audio.service.PlaybackServiceControllerImpl
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

private val Context.playbackDataStore: DataStore<Preferences> by preferencesDataStore(name = "nekoyume_playback_prefs")

/**
 * Hilt dependency injection module providing singleton bindings for core audio components.
 */
@Module
@InstallIn(SingletonComponent::class)
object AudioModule {

    @Provides
    @Singleton
    fun providePreferencesDataStore(
        @ApplicationContext context: Context
    ): DataStore<Preferences> {
        return context.playbackDataStore
    }

    @Provides
    @Singleton
    fun provideMixStatePersistence(
        dataStore: DataStore<Preferences>
    ): MixStatePersistence {
        return DataStoreMixStatePersistence(dataStore)
    }

    @Provides
    @Singleton
    fun provideSoundCatalogRepository(
        @ApplicationContext context: Context
    ): SoundCatalogRepository {
        return AssetSoundCatalogRepository(context.assets)
    }

    @Provides
    @Singleton
    fun provideAudioFocusManager(
        @ApplicationContext context: Context
    ): NekoyumeAudioFocusManager {
        return NekoyumeAudioFocusManager(context = context)
    }

    @Provides
    @Singleton
    fun provideAudioLoopEngine(
        @ApplicationContext context: Context,
        focusManager: NekoyumeAudioFocusManager
    ): AudioLoopEngine {
        return Media3AudioLoopEngine(context = context, focusManager = focusManager)
    }

    @Provides
    @Singleton
    fun provideSessionToken(
        @ApplicationContext context: Context
    ): SessionToken {
        return SessionToken(
            context,
            ComponentName(context, NekoyumePlaybackService::class.java)
        )
    }

    @Provides
    @Singleton
    fun providePlaybackServiceController(
        @ApplicationContext context: Context,
        audioEngine: AudioLoopEngine,
        mixPersistence: MixStatePersistence,
        soundCatalogRepository: SoundCatalogRepository,
        sessionToken: SessionToken
    ): PlaybackServiceController {
        return PlaybackServiceControllerImpl(
            context = context,
            audioEngine = audioEngine,
            mixPersistence = mixPersistence,
            catalogRepository = soundCatalogRepository,
            sessionToken = sessionToken
        )
    }
}
