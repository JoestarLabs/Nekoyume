package com.bl4ckswordsman.nekoyume.core.audio.service

import com.bl4ckswordsman.nekoyume.core.audio.model.AudioMixState
import com.bl4ckswordsman.nekoyume.core.audio.model.TrackPlaybackState
import com.bl4ckswordsman.nekoyume.core.audio.model.TrackPlaybackStatus
import org.json.JSONArray
import org.json.JSONObject

/**
 * Handles serialization and restoration of active mix state across low-memory killer process revival (FR-014).
 * Restores mix configurations strictly in a PAUSED state with defensive bounds sanitization.
 */
object ServiceStateRestorer {

    /**
     * Serializes current mix state to a JSON string.
     */
    fun serialize(mixState: AudioMixState): String {
        val root = JSONObject()
        root.put("masterVolume", mixState.masterVolume.toDouble())

        val tracksArray = JSONArray()
        for ((_, track) in mixState.activeTracks) {
            val trackObj = JSONObject()
            trackObj.put("soundId", track.soundId)
            trackObj.put("volume", track.volume.toDouble())
            trackObj.put("isMuted", track.isMuted)
            tracksArray.put(trackObj)
        }
        root.put("tracks", tracksArray)
        return root.toString()
    }

    /**
     * Deserializes a saved JSON string into an [AudioMixState] restored strictly in a PAUSED condition.
     *
     * Sanitizes non-finite or out-of-range volumes, skips blank IDs, caps entries at
     * [AudioMixState.MAX_CONCURRENT_TRACKS], and returns `null` when no valid tracks remain.
     */
    fun deserialize(json: String?): AudioMixState? {
        if (json.isNullOrBlank()) return null
        return try {
            val root = JSONObject(json)
            val masterVolume = sanitizeVolume(root.optDouble("masterVolume", 1.0))
            val tracksArray = root.optJSONArray("tracks") ?: return null

            val activeTracks = linkedMapOf<String, TrackPlaybackState>()
            for (i in 0 until tracksArray.length()) {
                if (activeTracks.size >= AudioMixState.MAX_CONCURRENT_TRACKS) break
                val trackObj = tracksArray.optJSONObject(i) ?: continue
                val soundId = trackObj.optString("soundId", "").trim()
                if (soundId.isBlank()) continue
                val volume = sanitizeVolume(trackObj.optDouble("volume", 1.0))
                val isMuted = trackObj.optBoolean("isMuted", false)

                // In accordance with FR-014: restore in PAUSED condition
                activeTracks[soundId] = TrackPlaybackState(
                    soundId = soundId,
                    status = TrackPlaybackStatus.PAUSED,
                    volume = volume,
                    isMuted = isMuted
                )
            }

            if (activeTracks.isEmpty()) {
                return null
            }

            AudioMixState(
                isMasterPaused = true,
                masterVolume = masterVolume,
                activeTracks = activeTracks
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun sanitizeVolume(raw: Double): Float {
        return if (raw.isFinite()) raw.toFloat().coerceIn(0.0f, 1.0f) else 1.0f
    }
}
