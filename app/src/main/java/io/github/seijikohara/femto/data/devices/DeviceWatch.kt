package io.github.seijikohara.femto.data.devices

import kotlin.math.abs
import kotlin.math.roundToInt

/** Longer than a round of reading every device in turn. */
internal const val FRESH_MS = 120_000L

/** A sensor broadcasts once a minute, and many of its broadcasts go by unheard. */
internal const val SENSOR_FRESH_MS = 15 * 60_000L

private const val HOT_C = 50.0

private data class LowRule(
    val holdMs: Long,
    val clearGap: Double,
)

private val LowCharge = LowRule(holdMs = 30_000, clearGap = 3.0)
private val Heat = LowRule(holdMs = 30_000, clearGap = 3.0)

// Long enough to pass a compressor start.
private val LowSupply = LowRule(holdMs = 60_000, clearGap = 0.4)

private val RoomTemperature = LowRule(holdMs = 60_000, clearGap = 1.0)

/** Warns once a value has stayed under a limit, and clears only with some margin, so it does not flicker. */
internal data class LimitWatch(
    val sinceMs: Long? = null,
    val warning: Boolean = false,
) {
    private fun next(
        value: Double?,
        limit: Double?,
        rule: LowRule,
        nowMs: Long,
    ): LimitWatch =
        when {
            value == null || limit == null -> LimitWatch()
            warning -> if (value >= limit + rule.clearGap) LimitWatch() else this
            value >= limit -> LimitWatch()
            else -> (sinceMs ?: nowMs).let { LimitWatch(it, nowMs - it >= rule.holdMs) }
        }

    fun charge(
        percent: Int?,
        limit: Int?,
        nowMs: Long,
    ) = next(percent?.toDouble(), limit?.toDouble(), LowCharge, nowMs)

    fun supply(
        volts: Double?,
        limit: Double?,
        nowMs: Long,
    ) = next(volts, limit, LowSupply, nowMs)

    /** Heat is the same watch turned over. */
    fun heat(
        celsius: Double?,
        nowMs: Long,
    ) = next(celsius?.let { -it }, -HOT_C, Heat, nowMs)

    fun roomHeat(
        celsius: Double?,
        limit: Int?,
        nowMs: Long,
    ) = next(celsius?.let { -it }, limit?.let { -it.toDouble() }, RoomTemperature, nowMs)

    fun roomCold(
        celsius: Double?,
        limit: Int?,
        nowMs: Long,
    ) = next(celsius, limit?.toDouble(), RoomTemperature, nowMs)
}

/**
 * The average current over the last [WINDOW_MS], because a fridge or an air conditioner switches on and off and the
 * time left would otherwise jump with it. Plugging in or unplugging a charger starts again.
 */
internal data class UseWatch(
    private val samples: List<Pair<Long, Int>> = emptyList(),
) {
    private val averageMa: Double? get() = samples.takeIf { it.isNotEmpty() }?.map { it.second }?.average()

    // Null until SETTLED_MS of samples, so the first moments show no wild guess.
    private val settledMa: Double?
        get() = averageMa?.takeIf { samples.last().first - samples.first().first >= SETTLED_MS }

    fun next(
        currentMa: Int,
        nowMs: Long,
    ): UseWatch {
        val last = samples.lastOrNull()
        if (last != null && nowMs - last.first < STEP_MS) return this
        val turned = abs(currentMa) >= RESTING_MA && (averageMa ?: 0.0) * currentMa < 0
        val gap = last != null && nowMs - last.first > FRESH_MS
        val kept = if (turned || gap) emptyList() else samples.filter { nowMs - it.first <= WINDOW_MS }
        return UseWatch(kept + (nowMs to currentMa))
    }

    fun minutesLeft(
        remainingMah: Double,
        fullMah: Double,
    ): Int? =
        settledMa
            ?.takeIf { it <= -RESTING_MA }
            ?.let { minutes(remainingMah - fullMah * RESERVE, -it) }

    fun minutesToFull(
        remainingMah: Double,
        fullMah: Double,
    ): Int? =
        settledMa
            ?.takeIf { it >= RESTING_MA && remainingMah < fullMah }
            ?.let { minutes(fullMah - remainingMah, it) }

    private fun minutes(
        mah: Double,
        ma: Double,
    ): Int = (mah.coerceAtLeast(0.0) / ma * 60).roundToInt()

    companion object {
        const val WINDOW_MS = 15 * 60_000L
        const val STEP_MS = 10_000L
        const val SETTLED_MS = 60_000L
        const val RESTING_MA = 300

        // Planning margin only. The battery controller owns its physical cutoff.
        const val RESERVE_PERCENT = 20
        const val RESERVE = RESERVE_PERCENT / 100.0
    }
}

/**
 * Warm means well above the set temperature and no longer getting cooler, so a fridge that is still cooling down
 * after a start or a new setting does not warn. A gap in the readings changes nothing.
 */
internal data class WarmWatch(
    val lowestC: Double? = null,
    val sinceMs: Long = 0,
    val warning: Boolean = false,
) {
    fun next(
        reading: FridgeReading?,
        nowMs: Long,
    ): WarmWatch =
        when {
            reading == null -> this
            !reading.on || reading.currentC - reading.targetC <= MARGIN_C + ROUNDING -> WarmWatch()
            lowestC == null || reading.currentC < lowestC -> WarmWatch(reading.currentC, nowMs, warning)
            else -> copy(warning = warning || nowMs - sinceMs >= HOLD_MS)
        }

    companion object {
        const val MARGIN_C = 5.0
        const val HOLD_MS = 30 * 60_000L

        // Temperatures turned from °F carry a remainder.
        private const val ROUNDING = 1e-6
    }
}

/** What is known of one device: its last reply, and the warnings that follow from it. */
internal data class DeviceTrack(
    private val reply: DeviceReply? = null,
    private val atMs: Long = 0,
    private val problem: DeviceProblem? = null,
    private val use: UseWatch = UseWatch(),
    private val low: LimitWatch = LimitWatch(),
    private val hot: LimitWatch = LimitWatch(),
    private val warm: WarmWatch = WarmWatch(),
) {
    fun received(
        reply: DeviceReply,
        nowMs: Long,
    ): DeviceTrack =
        copy(
            reply = reply,
            atMs = nowMs,
            problem = null,
            use =
                when (reply) {
                    is JkStatus -> use.next(reply.currentMa, nowMs)
                    is BatteryReading -> use.next(reply.currentMa, nowMs)
                    else -> use
                },
        )

    fun failed(problem: DeviceProblem): DeviceTrack = copy(problem = problem)

    private fun freshOrNull(
        kind: CampDeviceKind,
        nowMs: Long,
    ): DeviceReply? {
        // Battery forecasts age much faster than temperature and tank readings.
        val slowSensor = kind.broadcasts && kind != CampDeviceKind.METERED_BATTERY
        return reply?.takeIf { nowMs - atMs <= if (slowSensor) SENSOR_FRESH_MS else FRESH_MS }
    }

    fun watched(
        device: CampDevice,
        nowMs: Long,
    ): DeviceTrack {
        val now = freshOrNull(device.kind, nowMs)
        return when (device.kind) {
            CampDeviceKind.BATTERY -> {
                val status = now as? JkStatus
                copy(
                    low = low.charge(status?.chargePercent, device.lowPercent.takeIf { device.warn }, nowMs),
                    hot = hot.heat(status?.hottestC, nowMs),
                )
            }

            CampDeviceKind.FRIDGE -> {
                val volts = (now as? FridgeReading)?.volts
                copy(
                    low = low.supply(volts, device.supplyLimit(volts).takeIf { device.warnSupply }, nowMs),
                    warm = if (device.warn) warm.next(now as? FridgeReading, nowMs) else WarmWatch(),
                )
            }

            CampDeviceKind.SENSOR -> {
                val celsius = (now as? SensorReading)?.temperatureC
                copy(
                    hot = hot.roomHeat(celsius, device.hotC.takeIf { device.warnHot }, nowMs),
                    low = low.roomCold(celsius, device.coldC.takeIf { device.warnCold }, nowMs),
                )
            }

            CampDeviceKind.WATER -> {
                val percent = (now as? WaterReading)?.percentOf(device)
                copy(low = low.charge(percent, device.lowPercent.takeIf { device.warn }, nowMs))
            }

            CampDeviceKind.METERED_BATTERY -> {
                val percent = (now as? BatteryReading)?.chargePercent
                copy(low = low.charge(percent, device.lowPercent.takeIf { device.warn }, nowMs))
            }

            // The tank's own sensor has waited for the water to settle.
            CampDeviceKind.GREY_TANK -> {
                this
            }
        }
    }

    fun view(
        device: CampDevice,
        paused: Boolean,
        nowMs: Long,
    ): CampDeviceView {
        val now = freshOrNull(device.kind, nowMs)?.takeUnless { paused }
        val state =
            when {
                paused -> CampDeviceState.PAUSED
                now != null -> CampDeviceState.CONNECTED
                problem != null || reply != null -> CampDeviceState.LOST
                else -> CampDeviceState.CONNECTING
            }
        val shown = problem.takeIf { state == CampDeviceState.LOST }
        return when (device.kind) {
            CampDeviceKind.BATTERY -> {
                battery(
                    now as? JkStatus,
                    CampBattery(
                        device.name,
                        state,
                        device.address,
                        shown,
                        nominalVolts = when ((reply as? JkStatus)?.cellsMv?.size) {
                            8 -> 24
                            4 -> 12
                            else -> null
                        },
                    ),
                )
            }

            CampDeviceKind.FRIDGE -> {
                CampFridge(
                    name = device.name,
                    state = state,
                    address = device.address,
                    problem = shown,
                    reading = now as? FridgeReading,
                    warning =
                        when {
                            now == null -> null
                            warm.warning -> CampFridgeWarning.WARM
                            low.warning -> CampFridgeWarning.LOW_SUPPLY
                            else -> null
                        },
                )
            }

            CampDeviceKind.SENSOR -> {
                CampSensor(
                    name = device.name,
                    state = state,
                    address = device.address,
                    problem = shown,
                    reading = now as? SensorReading,
                    warning =
                        when {
                            now == null -> null
                            hot.warning -> CampSensorWarning.HOT
                            low.warning -> CampSensorWarning.COLD
                            else -> null
                        },
                    statusBar = device.statusBar,
                    inside = device.inside,
                )
            }

            CampDeviceKind.WATER -> {
                val water = now as? WaterReading
                CampWater(
                    name = device.name,
                    state = state,
                    address = device.address,
                    problem = shown,
                    litres = water?.litres,
                    percent = water?.percentOf(device),
                    warning =
                        when {
                            water == null -> null
                            water.problem -> CampWaterWarning.PROBLEM
                            low.warning -> CampWaterWarning.LOW
                            else -> null
                        },
                )
            }

            CampDeviceKind.METERED_BATTERY -> {
                metered(
                    now as? BatteryReading,
                    device.ampHours * 1_000L,
                    CampBattery(
                        device.name,
                        state,
                        device.address,
                        shown,
                        metered = true,
                        nominalVolts = when ((reply as? BatteryReading)?.voltageMv) {
                            in 10_000..15_000 -> 12
                            in 20_000..30_000 -> 24
                            else -> null
                        },
                    ),
                )
            }

            CampDeviceKind.GREY_TANK -> {
                val full = (now as? GreyTankReading)?.full
                CampGreyTank(
                    name = device.name,
                    state = state,
                    address = device.address,
                    problem = shown,
                    full = full,
                    hasWarning = device.warn && full == true,
                )
            }
        }
    }

    private fun metered(
        now: BatteryReading?,
        fullMah: Long,
        silent: CampBattery,
    ): CampBattery {
        if (now == null) return silent
        val remainingMah = now.chargePercent?.let { fullMah * it / 100 }
        return silent.copy(
            chargePercent = now.chargePercent,
            powerWatts = now.powerWatts.roundToInt(),
            currentMa = now.currentMa,
            voltageMillivolts = now.voltageMv,
            minutesLeft = remainingMah?.let { use.minutesLeft(it.toDouble(), fullMah.toDouble()) },
            minutesToFull = remainingMah?.let { use.minutesToFull(it.toDouble(), fullMah.toDouble()) },
            warning = CampBatteryWarning.LOW.takeIf { low.warning },
            remainingMah = remainingMah,
            fullMah = fullMah,
        )
    }

    private fun battery(
        now: JkStatus?,
        silent: CampBattery,
    ): CampBattery =
        if (now == null) {
            silent
        } else {
            silent.copy(
                chargePercent = now.chargePercent,
                powerWatts = now.powerWatts.roundToInt(),
                currentMa = now.currentMa,
                voltageMillivolts = now.voltageMv.toInt(),
                temperatureC = now.hottestC,
                minutesLeft = use.minutesLeft(now.remainingMah.toDouble(), now.fullMah.toDouble()),
                minutesToFull = use.minutesToFull(now.remainingMah.toDouble(), now.fullMah.toDouble()).takeIf {
                    now.chargePercent <
                        100
                },
                warning =
                    now.fault
                        ?: CampBatteryWarning.HOT.takeIf { hot.warning }
                        ?: CampBatteryWarning.LOW.takeIf { low.warning },
                remainingMah = now.remainingMah,
                fullMah = now.fullMah,
                cellGapMillivolts = now.cellGapMv,
                cycles = now.cycles,
            )
        }
}

private fun WaterReading.percentOf(device: CampDevice): Int =
    (litres / device.litres * 100).roundToInt().coerceIn(0, 100)
