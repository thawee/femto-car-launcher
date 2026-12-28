package io.github.seijikohara.femto

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.seijikohara.femto.data.common.finishAsync
import io.github.seijikohara.femto.data.devices.CampDevice
import io.github.seijikohara.femto.data.devices.CampDeviceKind
import io.github.seijikohara.femto.data.devices.CampDevices
import io.github.seijikohara.femto.data.devices.DeviceLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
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
        val address = intent.getStringExtra("address") ?: return
        val kind = CampDeviceKind.valueOf(intent.getStringExtra("kind") ?: return)
        val device = CampDevice(address, kind, intent.getStringExtra("name") ?: address)
        val devices = CampDevices.shared.get(context)
        finishAsync("SimulatedDevice") { devices.saveDevice(device) }
    }
}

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
