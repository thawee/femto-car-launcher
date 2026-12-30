package io.github.seijikohara.femto.data.copilot

/**
 * Pure, deterministic state machines for Road-Trip Co-Pilot features:
 * - Speed-sensitive media volume boost with hysteresis (respects manual user volume edits)
 * - Continuous-driving fatigue / coffee-break reminder (2 hours default, 30 min snooze)
 * - Automatic "Where I Parked" pin detector on drive-to-park transition
 */
internal class SpeedVolumeController {
    private var appliedBoost: Int = 0
    private var lastSetVolume: Int? = null

    /**
     * Given the current vehicle speed in km/h and Android's current media stream volume,
     * returns the new volume to apply, or null if no change is needed.
     */
    fun step(
        speedKmh: Float,
        currentVolume: Int,
        maxVolume: Int,
    ): Int? {
        if (maxVolume <= 0) return null
        // If user manually adjusted volume since our last change, shift baseline and keep current level.
        val prevSet = lastSetVolume
        if (prevSet != null && currentVolume != prevSet) {
            appliedBoost = 0
            lastSetVolume = null
        }
        val desiredBoost =
            when {
                speedKmh >= 100f -> 2
                speedKmh >= 70f -> if (appliedBoost >= 2 && speedKmh >= 90f) 2 else 1
                speedKmh <= 45f -> 0
                else -> appliedBoost.coerceAtMost(1)
            }
        val delta = desiredBoost - appliedBoost
        if (delta == 0) return null
        val target = (currentVolume + delta).coerceIn(0, maxVolume)
        appliedBoost = desiredBoost
        lastSetVolume = target
        return target.takeIf { it != currentVolume }
    }

    fun reset() {
        appliedBoost = 0
        lastSetVolume = null
    }
}

internal class FatigueReminderTracker(
    private val thresholdMs: Long = TWO_HOURS_MS,
    private val restResetMs: Long = TEN_MINUTES_MS,
    private val snoozeMs: Long = THIRTY_MINUTES_MS,
) {
    private var drivingAccumMs: Long = 0L
    private var stoppedSinceMs: Long? = null
    private var lastTickMs: Long? = null
    private var snoozedUntilMs: Long = 0L
    private var dismissedForSession: Boolean = false

    fun tick(
        speedKmh: Float,
        nowMs: Long,
    ): Long? {
        val prev = lastTickMs
        lastTickMs = nowMs
        val delta = if (prev != null && nowMs > prev) (nowMs - prev).coerceAtMost(60_000L) else 0L

        if (speedKmh >= 15f) {
            stoppedSinceMs = null
            drivingAccumMs += delta
        } else {
            val stoppedStart = stoppedSinceMs ?: nowMs.also { stoppedSinceMs = it }
            if (nowMs - stoppedStart >= restResetMs) {
                drivingAccumMs = 0L
                dismissedForSession = false
                snoozedUntilMs = 0L
            }
        }
        if (dismissedForSession || nowMs < snoozedUntilMs) return null
        return if (drivingAccumMs >= thresholdMs) drivingAccumMs else null
    }

    fun snooze(nowMs: Long) {
        snoozedUntilMs = nowMs + snoozeMs
    }

    fun dismiss() {
        dismissedForSession = true
    }

    companion object {
        const val TWO_HOURS_MS: Long = 2L * 60 * 60 * 1000
        const val TEN_MINUTES_MS: Long = 10L * 60 * 1000
        const val THIRTY_MINUTES_MS: Long = 30L * 60 * 1000
    }
}

internal class AutoParkDetector(
    private val parkHoldMs: Long = 30_000L,
) {
    private var wasDriving: Boolean = false
    private var stoppedSinceMs: Long? = null
    private var parkedAlreadySaved: Boolean = false

    /** Returns true once when the van transitions from driving (>=15 km/h) to parked (<3 km/h) for [parkHoldMs]. */
    fun shouldRecordPark(
        speedKmh: Float,
        nowMs: Long,
    ): Boolean {
        if (speedKmh >= 15f) {
            wasDriving = true
            stoppedSinceMs = null
            parkedAlreadySaved = false
            return false
        }
        if (!wasDriving || parkedAlreadySaved) return false
        if (speedKmh < 3f) {
            val since = stoppedSinceMs ?: nowMs.also { stoppedSinceMs = it }
            if (nowMs - since >= parkHoldMs) {
                parkedAlreadySaved = true
                return true
            }
        } else {
            stoppedSinceMs = null
        }
        return false
    }
}
