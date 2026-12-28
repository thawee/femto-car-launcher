package io.github.seijikohara.femto.data.devices

import java.util.UUID
import kotlin.math.roundToInt

/** What a temperature sensor broadcasts. */
internal data class SensorReading(
    val temperatureC: Double,
    val humidityPercent: Int? = null,
    val batteryPercent: Int? = null,
) : DeviceReply

/** What a fresh water tank broadcasts. A [problem] means its sensors contradict each other. */
internal data class WaterReading(
    val litres: Double,
    val problem: Boolean = false,
) : DeviceReply

/** What a grey water tank broadcasts: whether the water has reached the mark near its top. */
internal data class GreyTankReading(
    val full: Boolean,
) : DeviceReply

/** What a current sensor on a battery broadcasts. */
internal data class BatteryReading(
    /** Null until the sensor has seen one full charge, from which it counts. */
    val chargePercent: Int?,
    val voltageMv: Int,
    /** Positive while charging, negative while in use. */
    val powerWatts: Double,
) : DeviceReply {
    val currentMa: Int get() = if (voltageMv > 0) (powerWatts / voltageMv * 1_000_000).roundToInt() else 0
}

/** One broadcast of the sensor at [address]; [reading] is null when it is encrypted. */
internal data class SensorReport(
    val address: String,
    val reading: DeviceReply?,
)

internal val SensorService: UUID = bluetoothUuid(0xFCD2)

private const val ENCRYPTED = 0x01
private const val VERSION_SHIFT = 5
private const val VERSION = 2

private const val BATTERY = 0x01
private const val FINE_TEMPERATURE = 0x02
private const val FINE_HUMIDITY = 0x03
private const val VOLTAGE = 0x0C
private const val WET = 0x20
private const val PROBLEM = 0x26
private const val HUMIDITY = 0x2E
private const val TEMPERATURE = 0x45
private const val VOLUME = 0x55
private const val POWER = 0x5C

// Bytes of each value this app knows: a packet number, the readings and a button press.
private val ValueSizes =
    mapOf(
        0x00 to 1,
        BATTERY to 1,
        FINE_TEMPERATURE to 2,
        FINE_HUMIDITY to 2,
        VOLTAGE to 2,
        WET to 1,
        PROBLEM to 1,
        HUMIDITY to 1,
        0x3A to 1,
        TEMPERATURE to 2,
        VOLUME to 4,
        POWER to 4,
    )

/** Whether [data] is a BTHome broadcast that needs a key to read. */
internal fun isEncryptedSensor(data: ByteArray): Boolean = data.isBthome() && data.u8(0) and ENCRYPTED != 0

/**
 * Return the reading in the BTHome v2 service data [data], or null when it holds none this app shows. The data is an
 * information byte and then an id and a value for each measurement, in the order of the ids, so an unknown id ends
 * the reading. The format is described at bthome.io/format.
 */
internal fun broadcastReadingOrNull(data: ByteArray): DeviceReply? {
    if (!data.isBthome() || isEncryptedSensor(data)) return null
    val values = mutableMapOf<Int, Int>()
    var at = 1
    while (at < data.size) {
        val id = data.u8(at)
        val size = ValueSizes[id] ?: break
        if (at + size >= data.size) break
        values[id] = data.littleEndian(at + 1, size)
        at += 1 + size
    }
    // The two temperatures are signed.
    val celsius =
        values[TEMPERATURE]?.let { it.toShort() / 10.0 } ?: values[FINE_TEMPERATURE]?.let { it.toShort() / 100.0 }
    val millilitres = values[VOLUME]
    val wet = values[WET]
    val millivolts = values[VOLTAGE]
    val power = values[POWER]
    return when {
        celsius != null -> {
            SensorReading(
                temperatureC = celsius,
                humidityPercent = values[HUMIDITY] ?: values[FINE_HUMIDITY]?.let { it / 100 },
                batteryPercent = values[BATTERY],
            )
        }

        millivolts != null && power != null -> {
            BatteryReading(chargePercent = values[BATTERY], voltageMv = millivolts, powerWatts = power / 100.0)
        }

        millilitres != null -> {
            WaterReading(litres = millilitres.toUInt().toDouble() / 1000, problem = values[PROBLEM] == 1)
        }

        wet != null -> {
            GreyTankReading(full = wet == 1)
        }

        else -> {
            null
        }
    }
}

/** The kind of device that broadcasts [reading], or null for a reply that no broadcast gives. */
internal fun broadcastKindOrNull(reading: DeviceReply?): CampDeviceKind? =
    when (reading) {
        is SensorReading -> CampDeviceKind.SENSOR
        is WaterReading -> CampDeviceKind.WATER
        is GreyTankReading -> CampDeviceKind.GREY_TANK
        is BatteryReading -> CampDeviceKind.METERED_BATTERY
        else -> null
    }

private fun ByteArray.littleEndian(
    at: Int,
    size: Int,
): Int = (0 until size).fold(0) { sum, byte -> sum or (u8(at + byte) shl 8 * byte) }

private fun ByteArray.isBthome(): Boolean = isNotEmpty() && u8(0) shr VERSION_SHIFT == VERSION
