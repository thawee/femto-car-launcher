package io.github.seijikohara.femto

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.seijikohara.femto.data.common.finishAsync
import io.github.seijikohara.femto.data.devices.CampDevice
import io.github.seijikohara.femto.data.devices.CampDeviceKind
import io.github.seijikohara.femto.data.devices.CampDevices
import io.github.seijikohara.femto.data.devices.DeviceLink
import io.github.seijikohara.femto.data.devices.SensorReport
import io.github.seijikohara.femto.data.devices.broadcastReadingOrNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Adds a simulated camping device over the network, since the emulator has no Bluetooth to a real one:
 *
 * `adb shell am broadcast -n <package>/io.github.seijikohara.femto.SimulatedDeviceReceiver --es address
 * 10.0.2.2:36002 --es kind FRIDGE --es name Fridge`
 *
 * A sensor takes its broadcast instead of a server, here 25.0 °C and 45%, and each call sends another:
 *
 * `... --es address inside --es kind SENSOR --es name Inside --es data 4001642E2D45FA00`
 *
 * Without extras it only makes the simulated devices reachable again after a restart.
 */
internal class SimulatedDeviceReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        CampDevices.simulated = { address ->
            address.split(':').takeIf { it.size == 2 }?.let { (host, port) -> SocketLink(host, port.toInt()) }
        }
        CampDevices.simulatedReports = SensorReports
        val address = intent.getStringExtra("address") ?: return
        intent.getStringExtra("data")?.let { hex ->
            val data = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
            SensorReports.tryEmit(SensorReport(address, broadcastReadingOrNull(data)))
        }
        val kind = CampDeviceKind.valueOf(intent.getStringExtra("kind") ?: return)
        val device = CampDevice(address, kind, intent.getStringExtra("name") ?: address)
        val devices = CampDevices.shared.get(context)
        finishAsync("SimulatedDevice") { devices.saveDevice(device) }
    }
}

// Kept for the sensors that are listened to only after their broadcast.
private val SensorReports = MutableSharedFlow<SensorReport>(replay = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)

private class SocketLink(
    private val host: String,
    private val port: Int,
) : DeviceLink {
    private val socket = Socket()
    private val scope = CoroutineScope(Dispatchers.IO)
    private val incoming = Channel<ByteArray>(Channel.UNLIMITED)

    override suspend fun open() {
        withContext(Dispatchers.IO) { socket.connect(InetSocketAddress(host, port), 5_000) }
        scope.launch {
            val buffer = ByteArray(512)
            try {
                while (true) {
                    val count = socket.getInputStream().read(buffer)
                    if (count < 0) break
                    incoming.send(buffer.copyOf(count))
                }
                incoming.close(IOException("closed"))
            } catch (e: IOException) {
                incoming.close(e)
            }
        }
    }

    override suspend fun write(bytes: ByteArray) = withContext(Dispatchers.IO) { socket.getOutputStream().write(bytes) }

    override suspend fun read(): ByteArray = incoming.receive()

    override fun close() {
        scope.cancel()
        socket.close()
    }
}
