package io.github.seijikohara.femto.data.devices

import android.bluetooth.BluetoothGattCharacteristic
import java.io.IOException
import java.util.UUID

/** Why a camping device cannot be found or read, in terms the panel words for the user. */
internal enum class DeviceProblem { BLUETOOTH_OFF, LOCATION_OFF, NO_ACCESS, UNREACHABLE, UNSUPPORTED, ENCRYPTED }

/** An [IOException], so it ends a connection like any other failure of the link. */
internal class DeviceException(
    val problem: DeviceProblem,
) : IOException(problem.name)

/** A byte pipe to one device. */
internal interface DeviceLink : AutoCloseable {
    suspend fun open()

    suspend fun write(bytes: ByteArray)

    /** Suspend until bytes arrive; throw [IOException] when the link is closed or broken. */
    suspend fun read(): ByteArray
}

internal data class GattCharacteristicInfo(
    val uuid: UUID,
    val properties: Int,
)

internal data class GattServiceInfo(
    val uuid: UUID,
    val characteristics: List<GattCharacteristicInfo>,
)

/** The pair of characteristics a device talks over. */
internal data class SerialPort(
    val service: UUID,
    val notify: GattCharacteristicInfo,
    val write: GattCharacteristicInfo,
)

internal fun bluetoothUuid(short: Int): UUID = UUID(short.toLong() shl 32 or 0x1000L, -0x7FFFFF7FA064CB05L)

private const val WRITES =
    BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE

private fun GattCharacteristicInfo.can(property: Int): Boolean = properties and property != 0

internal val JkService: UUID = bluetoothUuid(0xFFE0)
private val JkData = bluetoothUuid(0xFFE1)
private val FridgeService = bluetoothUuid(0x1234)
private val FridgeWrite = bluetoothUuid(0x1235)
private val FridgeNotify = bluetoothUuid(0x1236)

/**
 * Old boards answer and listen on one FFE1 and carry an FFE2 that leads nowhere; new ones have two FFE1s, the first
 * for writing and the second for answers.
 */
internal fun jkPortOrNull(services: List<GattServiceInfo>): SerialPort? =
    services
        .firstOrNull { it.uuid == JkService }
        ?.characteristics
        ?.filter { it.uuid == JkData }
        ?.let { portOrNull(JkService, notify = it, write = it) }

/** The fridge listens on 1235 and answers on 1236. */
internal fun fridgePortOrNull(services: List<GattServiceInfo>): SerialPort? =
    services
        .firstOrNull { it.uuid == FridgeService }
        ?.characteristics
        ?.let { all ->
            portOrNull(
                FridgeService,
                notify = all.filter { it.uuid == FridgeNotify },
                write = all.filter { it.uuid == FridgeWrite },
            )
        }

private fun portOrNull(
    service: UUID,
    notify: List<GattCharacteristicInfo>,
    write: List<GattCharacteristicInfo>,
): SerialPort? {
    val from = notify.firstOrNull { it.can(BluetoothGattCharacteristic.PROPERTY_NOTIFY) } ?: return null
    val to = write.firstOrNull { it.can(WRITES) } ?: return null
    return SerialPort(service, from, to)
}

internal fun CampDeviceKind.portOrNull(services: List<GattServiceInfo>): SerialPort? =
    when (this) {
        CampDeviceKind.BATTERY -> jkPortOrNull(services)
        CampDeviceKind.FRIDGE -> fridgePortOrNull(services)
        CampDeviceKind.SENSOR, CampDeviceKind.WATER, CampDeviceKind.GREY_TANK, CampDeviceKind.METERED_BATTERY -> null
    }
