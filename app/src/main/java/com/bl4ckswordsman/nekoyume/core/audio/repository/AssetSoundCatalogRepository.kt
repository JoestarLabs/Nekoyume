package com.bl4ckswordsman.nekoyume.core.audio.repository

import android.content.res.AssetManager
import com.bl4ckswordsman.nekoyume.core.audio.model.SoundCategory
import com.bl4ckswordsman.nekoyume.core.audio.model.SoundTrack
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStream
import java.util.Locale

/**
 * Implementation of [SoundCatalogRepository] that loads packaged sounds from application assets.
 * Results are cached in memory after first successful read.
 */
class AssetSoundCatalogRepository(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val openAsset: (String) -> InputStream
) : SoundCatalogRepository {

    /**
     * Convenience constructor defaulting to [Dispatchers.IO].
     */
    constructor(openAsset: (String) -> InputStream) : this(
        ioDispatcher = Dispatchers.IO,
        openAsset = openAsset
    )

    /**
     * Primary Android constructor using [AssetManager].
     */
    constructor(assetManager: AssetManager) : this(
        ioDispatcher = Dispatchers.IO,
        openAsset = { assetManager.open(it) }
    )

    private val mutex = Mutex()
    private var cachedSounds: List<SoundTrack>? = null

    override suspend fun getAvailableSounds(): Result<List<SoundTrack>> = withContext(ioDispatcher) {
        mutex.withLock {
            cachedSounds?.let { return@withContext Result.success(it) }

            try {
                val inputStream = openAsset(MANIFEST_FILE_PATH)
                val jsonString = inputStream.bufferedReader().use(BufferedReader::readText)
                val sounds = parseManifest(jsonString)
                cachedSounds = sounds
                Result.success(sounds)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    override suspend fun getSoundsByCategory(category: SoundCategory): Result<List<SoundTrack>> {
        return getAvailableSounds().map { sounds ->
            sounds.filter { it.category == category }
        }
    }

    override suspend fun getSoundById(id: String): SoundTrack? {
        return getAvailableSounds().getOrNull()?.find { it.id == id }
    }

    private fun parseManifest(jsonString: String): List<SoundTrack> {
        val root = JSONObject(jsonString)
        val version = root.optInt("version", 0)
        require(version >= 1) { "Manifest version must be >= 1, was: $version" }

        val soundsArray = root.getJSONArray("sounds")
        val seenIds = mutableSetOf<String>()
        val result = mutableListOf<SoundTrack>()

        for (i in 0 until soundsArray.length()) {
            val item = soundsArray.getJSONObject(i)
            val id = item.getString("id")
            require(seenIds.add(id)) { "Duplicate sound track id in manifest: $id" }

            val name = item.getString("name")
            val categoryStr = item.getString("category")
            val category = SoundCategory.valueOf(categoryStr.uppercase(Locale.ROOT))
            val assetPath = item.getString("assetPath")
            val rawVolume = item.optDouble("defaultVolume", 0.7)
            require(rawVolume.isFinite() && rawVolume in 0.0..1.0) {
                "defaultVolume for '$id' must be finite and between 0.0 and 1.0, was: $rawVolume"
            }

            result.add(
                SoundTrack(
                    id = id,
                    name = name,
                    category = category,
                    assetPath = assetPath,
                    defaultVolume = rawVolume.toFloat()
                )
            )
        }
        return result.toList()
    }

    companion object {
        const val MANIFEST_FILE_PATH: String = "sounds/sounds.json"
    }
}
