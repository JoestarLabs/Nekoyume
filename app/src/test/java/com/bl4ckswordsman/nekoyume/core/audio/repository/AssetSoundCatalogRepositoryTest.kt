package com.bl4ckswordsman.nekoyume.core.audio.repository

import com.bl4ckswordsman.nekoyume.core.audio.model.SoundCategory
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

class AssetSoundCatalogRepositoryTest {

    private val validManifestJson = """
        {
          "version": 1,
          "sounds": [
            {
              "id": "rain",
              "name": "Gentle Rain",
              "category": "WEATHER",
              "assetPath": "sounds/rain.ogg",
              "defaultVolume": 0.7
            },
            {
              "id": "forest",
              "name": "Deep Forest",
              "category": "NATURE",
              "assetPath": "sounds/forest.ogg",
              "defaultVolume": 0.6
            },
            {
              "id": "white_noise",
              "name": "White Noise",
              "category": "NOISE",
              "assetPath": "sounds/white_noise.ogg",
              "defaultVolume": 0.5
            }
          ]
        }
    """.trimIndent()

    @Test
    fun getAvailableSounds_parsesManifestCorrectly() = runTest {
        val repository = AssetSoundCatalogRepository(StandardTestDispatcher(testScheduler)) {
            ByteArrayInputStream(validManifestJson.toByteArray())
        }

        val result = repository.getAvailableSounds()

        assertTrue("Expected successful parse", result.isSuccess)
        val sounds = result.getOrThrow()
        assertEquals(3, sounds.size)

        val rain = sounds[0]
        assertEquals("rain", rain.id)
        assertEquals("Gentle Rain", rain.name)
        assertEquals(SoundCategory.WEATHER, rain.category)
        assertEquals("sounds/rain.ogg", rain.assetPath)
        assertEquals(0.7f, rain.defaultVolume, 0.001f)
    }

    @Test
    fun getAvailableSounds_cachesResultsAfterFirstRead() = runTest {
        val openCount = AtomicInteger(0)
        val repository = AssetSoundCatalogRepository(StandardTestDispatcher(testScheduler)) {
            openCount.incrementAndGet()
            ByteArrayInputStream(validManifestJson.toByteArray())
        }

        val firstCall = repository.getAvailableSounds()
        val secondCall = repository.getAvailableSounds()

        assertTrue(firstCall.isSuccess)
        assertTrue(secondCall.isSuccess)
        assertEquals("Should only open asset stream once due to caching", 1, openCount.get())
    }

    @Test
    fun getAvailableSounds_parsesLowercaseCategoryInTurkishLocale() = runTest {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"))
            val json = """
                {
                  "version": 1,
                  "sounds": [
                    {
                      "id": "cafe",
                      "name": "Cafe Ambience",
                      "category": "ambience",
                      "assetPath": "sounds/cafe.ogg",
                      "defaultVolume": 0.5
                    }
                  ]
                }
            """.trimIndent()
            val repository = AssetSoundCatalogRepository(StandardTestDispatcher(testScheduler)) {
                ByteArrayInputStream(json.toByteArray())
            }

            val result = repository.getAvailableSounds()
            assertTrue(result.isSuccess)
            assertEquals(SoundCategory.AMBIENCE, result.getOrThrow().single().category)
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun getAvailableSounds_invalidVersion_returnsFailure() = runTest {
        val json = """{ "version": 0, "sounds": [] }"""
        val repository = AssetSoundCatalogRepository(StandardTestDispatcher(testScheduler)) {
            ByteArrayInputStream(json.toByteArray())
        }

        val result = repository.getAvailableSounds()
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun getAvailableSounds_duplicateIds_returnsFailure() = runTest {
        val json = """
            {
              "version": 1,
              "sounds": [
                { "id": "rain", "name": "Rain 1", "category": "WEATHER", "assetPath": "sounds/rain.ogg" },
                { "id": "rain", "name": "Rain 2", "category": "WEATHER", "assetPath": "sounds/rain2.ogg" }
              ]
            }
        """.trimIndent()
        val repository = AssetSoundCatalogRepository(StandardTestDispatcher(testScheduler)) {
            ByteArrayInputStream(json.toByteArray())
        }

        val result = repository.getAvailableSounds()
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun getAvailableSounds_outOfRangeVolume_returnsFailure() = runTest {
        val json = """
            {
              "version": 1,
              "sounds": [
                { "id": "rain", "name": "Rain", "category": "WEATHER", "assetPath": "sounds/rain.ogg", "defaultVolume": 1.5 }
              ]
            }
        """.trimIndent()
        val repository = AssetSoundCatalogRepository(StandardTestDispatcher(testScheduler)) {
            ByteArrayInputStream(json.toByteArray())
        }

        assertTrue(repository.getAvailableSounds().isFailure)
    }

    @Test
    fun getSoundsByCategory_filtersProperly() = runTest {
        val repository = AssetSoundCatalogRepository(StandardTestDispatcher(testScheduler)) {
            ByteArrayInputStream(validManifestJson.toByteArray())
        }

        val weatherResult = repository.getSoundsByCategory(SoundCategory.WEATHER)
        assertTrue(weatherResult.isSuccess)
        assertEquals("rain", weatherResult.getOrThrow().single().id)

        val sleepResult = repository.getSoundsByCategory(SoundCategory.SLEEP)
        assertTrue(sleepResult.isSuccess)
        assertTrue(sleepResult.getOrThrow().isEmpty())
    }

    @Test
    fun getSoundById_returnsCorrectTrackOrNull() = runTest {
        val repository = AssetSoundCatalogRepository(StandardTestDispatcher(testScheduler)) {
            ByteArrayInputStream(validManifestJson.toByteArray())
        }

        val forest = repository.getSoundById("forest")
        assertNotNull(forest)
        assertEquals("Deep Forest", forest?.name)
        assertNull(repository.getSoundById("ocean_waves"))
    }

    @Test
    fun getAvailableSounds_missingFile_returnsFailure() = runTest {
        val repository = AssetSoundCatalogRepository(StandardTestDispatcher(testScheduler)) {
            throw FileNotFoundException("sounds.json not found")
        }

        val result = repository.getAvailableSounds()
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is FileNotFoundException)
    }

    @Test
    fun getAvailableSounds_malformedJson_returnsFailure() = runTest {
        val repository = AssetSoundCatalogRepository(StandardTestDispatcher(testScheduler)) {
            ByteArrayInputStream("{ invalid json content".toByteArray())
        }

        assertTrue(repository.getAvailableSounds().isFailure)
    }
}
