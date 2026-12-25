package com.bl4ckswordsman.nekoyume.core.audio.service

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.bl4ckswordsman.nekoyume.core.audio.model.AudioMixState
import com.bl4ckswordsman.nekoyume.core.audio.model.TrackPlaybackState
import com.bl4ckswordsman.nekoyume.core.audio.model.TrackPlaybackStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class DataStoreMixStatePersistenceTest {

    private class InMemoryPreferencesDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val updated = transform(state.value)
            state.value = updated
            return updated
        }
    }

    private class ThrowingDataStore : DataStore<Preferences> {
        override val data: Flow<Preferences> = flow { throw IOException("Disk read failed") }
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            return transform(emptyPreferences())
        }
    }

    @Test
    fun saveAndGetSavedMixState_roundTripsAndPreservesOnEmptySave() = runTest {
        val persistence = DataStoreMixStatePersistence(InMemoryPreferencesDataStore())
        assertNull(persistence.getSavedMixState())

        val mix = AudioMixState(
            masterVolume = 0.75f,
            isMasterPaused = false,
            activeTracks = mapOf(
                "rain" to TrackPlaybackState("rain", TrackPlaybackStatus.PLAYING, 0.8f, isMuted = false)
            )
        )
        persistence.saveMixState(mix)

        val restored = persistence.getSavedMixState()
        assertNotNull(restored)
        assertEquals(0.75f, restored!!.masterVolume, 0.001f)
        assertTrue(restored.isMasterPaused)
        assertEquals(TrackPlaybackStatus.PAUSED, restored.activeTracks["rain"]?.status)

        // Saving an empty mix must NOT erase previously saved mix (FR-008)
        persistence.saveMixState(AudioMixState())
        assertNotNull(persistence.getSavedMixState())
    }

    @Test
    fun getSavedMixState_recoversFromIOExceptionWithNull() = runTest {
        val persistence = DataStoreMixStatePersistence(ThrowingDataStore())
        assertNull(persistence.getSavedMixState())
        assertNull(persistence.savedMixState.first())
    }
}
