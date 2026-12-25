package com.bl4ckswordsman.nekoyume.core.audio.ramp

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Handles asynchronous volume ramping over a fixed duration (30ms default)
 * to eliminate digital zipper noise and audible clicks during rapid volume scrubbing.
 */
class VolumeRampHandler(
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val rampDurationMs: Long = DEFAULT_RAMP_DURATION_MS,
    private val stepIntervalMs: Long = DEFAULT_STEP_INTERVAL_MS
) {
    init {
        require(stepIntervalMs > 0L) { "stepIntervalMs must be positive, was: $stepIntervalMs" }
    }

    private val activeRamps = ConcurrentHashMap<String, Job>()

    /**
     * Smoothly ramps volume from [fromVolume] to [toVolume] for a given [targetId].
     * Any existing in-flight ramp for the same [targetId] is cancelled immediately.
     * Non-finite inputs (`NaN`, `Infinity`) are sanitized to `0.0f` before clamping to `[0.0f, 1.0f]`.
     */
    fun rampVolume(
        targetId: String,
        fromVolume: Float,
        toVolume: Float,
        onVolumeStep: (Float) -> Unit,
        onComplete: (() -> Unit)? = null
    ) {
        // Cancel any active in-flight ramp for this target ID
        activeRamps.remove(targetId)?.cancel()

        val safeFrom = sanitizeVolume(fromVolume)
        val safeTo = sanitizeVolume(toVolume)

        if (safeFrom == safeTo || rampDurationMs <= 0L) {
            onVolumeStep(safeTo)
            onComplete?.invoke()
            return
        }

        val stepCount = (rampDurationMs / stepIntervalMs).toInt().coerceAtLeast(1)

        val job = scope.launch(dispatcher) {
            val currentJob = coroutineContext[Job]
            for (i in 1..stepCount) {
                delay(stepIntervalMs)
                val fraction = i.toFloat() / stepCount.toFloat()
                val interpolated = (safeFrom + (safeTo - safeFrom) * fraction).coerceIn(0.0f, 1.0f)
                onVolumeStep(interpolated)
            }
            if (currentJob != null) {
                activeRamps.remove(targetId, currentJob)
            }
            onComplete?.invoke()
        }
        activeRamps[targetId] = job
    }

    /**
     * Cancel any in-flight volume ramp for [targetId].
     */
    fun cancel(targetId: String) {
        activeRamps.remove(targetId)?.cancel()
    }

    /**
     * Cancel all in-flight volume ramps across all targets.
     */
    fun cancelAll() {
        val jobs = activeRamps.values.toList()
        activeRamps.clear()
        jobs.forEach { it.cancel() }
    }

    private fun sanitizeVolume(value: Float): Float {
        return if (value.isFinite()) value.coerceIn(0.0f, 1.0f) else 0.0f
    }

    companion object {
        const val DEFAULT_RAMP_DURATION_MS: Long = 30L
        const val DEFAULT_STEP_INTERVAL_MS: Long = 5L
    }
}
