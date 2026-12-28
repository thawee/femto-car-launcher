package io.github.seijikohara.femto.data.devices

import java.util.UUID

/** What a temperature sensor broadcasts. */
internal data class SensorReading(
    val temperatureC: Double,
    val humidityPercent: Int? = null,
    val batteryPercent: Int? = null,
) : DeviceReply

/** One broadcast of the sensor at [address]; [reading] is null when it is encrypted. */
internal data class SensorReport(
    val address: String,
    val reading: SensorReading?,
)

internal val SensorService: UUID = bluetoothUuid(0xFCD2)

private const val ENCRYPTED = 0x01
private const val VERSION_SHIFT = 5
private const val VERSION = 2

private const val BATTERY = 0x01
private const val FINE_TEMPERATURE = 0x02
private const val FINE_HUMIDITY = 0x03
private const val HUMIDITY = 0x2E
private const val TEMPERATURE = 0x45

// Bytes of each value up to the temperature: a packet number, the readings and a button press.
private val ValueSizes =
    mapOf(
        0x00 to 1,
        BATTERY to 1,
        FINE_TEMPERATURE to 2,
        FINE_HUMIDITY to 2,
        HUMIDITY to 1,
        0x3A to 1,
        TEMPERATURE to 2,
    )

/** Whether [data] is a BTHome broadcast that needs a key to read. */
internal fun isEncryptedSensor(data: ByteArray): Boolean = data.isBthome() && data.u8(0) and ENCRYPTED != 0

/**
 * Return the reading in the BTHome v2 service data [data], or null when it holds no temperature. The data is an
 * information byte and then an id and a value for each measurement, in the order of the ids, so an unknown id ends
 * the reading. The format is described at bthome.io/format.
 */
internal fun sensorReadingOrNull(data: ByteArray): SensorReading? {
    if (!data.isBthome() || isEncryptedSensor(data)) return null
    val values = mutableMapOf<Int, Int>()
    var at = 1
    while (at < data.size) {
        val id = data.u8(at)
        val size = ValueSizes[id] ?: break
        if (at + size >= data.size) break
        values[id] = if (size == 1) data.u8(at + 1) else data.u8(at + 1) or (data[at + 2].toInt() shl 8)
        at += 1 + size
    }
    val celsius = values[TEMPERATURE]?.let { it / 10.0 } ?: values[FINE_TEMPERATURE]?.let { it / 100.0 }
    return celsius?.let {
        SensorReading(
            temperatureC = it,
            humidityPercent = values[HUMIDITY] ?: values[FINE_HUMIDITY]?.let { fine -> (fine and 0xFFFF) / 100 },
            batteryPercent = values[BATTERY],
        )
    }
}

private fun ByteArray.isBthome(): Boolean = isNotEmpty() && u8(0) shr VERSION_SHIFT == VERSION
