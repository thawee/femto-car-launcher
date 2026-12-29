package io.github.seijikohara.femto.data.devices

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import io.github.seijikohara.femto.data.common.LegacyAndroidApis
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

private const val CONNECT_MS = 15_000L
private const val STEP_MS = 5_000L

// The default Bluetooth Low Energy packet carries 20 bytes, so longer writes go in pieces.
private const val PACKET_BYTES = 20

private val NotifySwitch = bluetoothUuid(0x2902)

/**
 * A Bluetooth Low Energy device. GATT runs one operation at a time, so each step waits for its callback before the
 * next. The client is always closed, not only disconnected, because a leaked client makes later connections fail.
 */
internal class GattLink(
    private val context: Context,
    private val device: BluetoothDevice,
    private val pick: (List<GattServiceInfo>) -> SerialPort?,
) : DeviceLink {
    private val incoming = Channel<ByteArray>(Channel.UNLIMITED)

    // The status of the operation in progress.
    private val done = Channel<Int>(Channel.UNLIMITED)

    @Volatile
    private var gatt: BluetoothGatt? = null
    private var writer: BluetoothGattCharacteristic? = null

    private val callback =
        object : BluetoothGattCallback() {
            override fun onConnectionStateChange(
                gatt: BluetoothGatt,
                status: Int,
                newState: Int,
            ) {
                if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                    done.trySend(status)
                } else {
                    val ended = IOException("disconnected, GATT status $status")
                    done.close(ended)
                    incoming.close(ended)
                }
            }

            override fun onServicesDiscovered(
                gatt: BluetoothGatt,
                status: Int,
            ) {
                done.trySend(status)
            }

            override fun onDescriptorWrite(
                gatt: BluetoothGatt,
                descriptor: BluetoothGattDescriptor,
                status: Int,
            ) {
                done.trySend(status)
            }

            override fun onCharacteristicWrite(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                status: Int,
            ) {
                done.trySend(status)
            }

            override fun onCharacteristicChanged(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray,
            ) {
                incoming.trySend(value)
            }

            @Deprecated("Called instead of the overload above before Android 13")
            override fun onCharacteristicChanged(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
            ) {
                LegacyAndroidApis.value(characteristic)?.let(incoming::trySend)
            }
        }

    override suspend fun open() {
        val client =
            try {
                LegacyAndroidApis.connect(device, context, callback)
            } catch (_: SecurityException) {
                throw DeviceException(DeviceProblem.NO_ACCESS)
            } ?: throw IOException("no GATT client")
        gatt = client
        await("connect", CONNECT_MS)
        start("list the services", client::listServices)
        val services =
            client.services.map { service ->
                GattServiceInfo(
                    service.uuid,
                    service.characteristics.map { GattCharacteristicInfo(it.uuid, it.properties) },
                )
            }
        val port = pick(services) ?: throw DeviceException(DeviceProblem.UNSUPPORTED)

        val service = client.getService(port.service) ?: throw IOException("service disappeared")

        // By properties too, because a battery board can give two characteristics the same UUID.
        fun find(wanted: GattCharacteristicInfo) =
            service.characteristics.firstOrNull { it.uuid == wanted.uuid && it.properties == wanted.properties }
                ?: throw IOException("characteristic disappeared")
        val notifier = find(port.notify)
        writer =
            find(port.write).apply {
                writeType =
                    if (properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) {
                        BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                    } else {
                        BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                    }
            }
        val switch = notifier.getDescriptor(NotifySwitch) ?: throw DeviceException(DeviceProblem.UNSUPPORTED)
        start("turn on the replies") {
            client.turnOn(notifier, switch)
        }
    }

    override suspend fun write(bytes: ByteArray) {
        val client = gatt ?: throw IOException("not connected")
        val target = writer ?: throw IOException("not connected")
        bytes.asList().chunked(PACKET_BYTES).forEach { piece ->
            start("send") { client.send(target, piece.toByteArray()) }
        }
    }

    override suspend fun read(): ByteArray =
        try {
            incoming.receive()
        } catch (_: ClosedReceiveChannelException) {
            throw IOException("closed")
        }

    override fun close() {
        incoming.close()
        done.close()
        try {
            gatt?.run {
                disconnect()
                close()
            }
        } catch (_: SecurityException) {
            // The grant was taken back, which has already ended the connection.
        }
    }

    // Run one GATT operation and wait for its callback.
    private suspend fun start(
        step: String,
        operation: () -> Boolean,
    ) {
        val started =
            try {
                operation()
            } catch (_: SecurityException) {
                throw DeviceException(DeviceProblem.NO_ACCESS)
            }
        if (!started) throw IOException("could not $step")
        await(step, STEP_MS)
    }

    private suspend fun await(
        step: String,
        timeoutMs: Long,
    ) {
        val status =
            try {
                withTimeoutOrNull(timeoutMs) { done.receive() }
            } catch (_: ClosedReceiveChannelException) {
                throw IOException("closed")
            }
        if (status != BluetoothGatt.GATT_SUCCESS) throw IOException("could not $step, GATT status $status")
    }
}

// The three below leave a refused permission to GattLink.start, which turns it into a DeviceException.
@Throws(SecurityException::class)
private fun BluetoothGatt.listServices(): Boolean = discoverServices()

@Throws(SecurityException::class)
private fun BluetoothGatt.turnOn(
    notifier: BluetoothGattCharacteristic,
    switch: BluetoothGattDescriptor,
): Boolean =
    if (!setCharacteristicNotification(notifier, true)) {
        false
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        writeDescriptor(switch, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == BluetoothStatusCodes.SUCCESS
    } else {
        LegacyAndroidApis.write(this, switch, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
    }

@Throws(SecurityException::class)
private fun BluetoothGatt.send(
    target: BluetoothGattCharacteristic,
    value: ByteArray,
): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        writeCharacteristic(target, value, target.writeType) == BluetoothStatusCodes.SUCCESS
    } else {
        LegacyAndroidApis.write(this, target, value)
    }
