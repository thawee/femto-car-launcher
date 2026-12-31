package io.github.seijikohara.femto.data.music.library.renderer

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import java.io.IOException
import java.net.DatagramPacket
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

internal data class WifiLink(
    val address: Inet4Address,
    val prefix: Int,
) {
    fun accepts(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size != 4 || prefix !in 8..32) return false
        return parts.indices.all { index ->
            val octet = parts[index].toIntOrNull() ?: return false
            val bits = (prefix - 8 * index).coerceIn(0, 8)
            octet in 0..255 && parts[index] == octet.toString() &&
                ((address.address[index].toInt() and 255) xor octet) ushr (8 - bits) == 0
        }
    }
}

internal const val SERVER_ID = "Android/10 UPnP/1.0 GoodmilesCabin/1.0"

internal class RendererDiscovery(
    private val link: WifiLink,
    uuid: String,
    port: Int,
) {
    private val id = "uuid:$uuid"
    private val group = InetSocketAddress("239.255.255.250", 1900)
    private val targets = listOf(
        id,
        "upnp:rootdevice",
        "urn:schemas-upnp-org:device:MediaRenderer:1",
        "urn:schemas-upnp-org:service:AVTransport:1",
        "urn:schemas-upnp-org:service:RenderingControl:1",
        "urn:schemas-upnp-org:service:ConnectionManager:1",
    )
    private val details = "CACHE-CONTROL: max-age=180\r\n" +
        "LOCATION: http://${link.address.hostAddress}:$port/description.xml\r\n" +
        "SERVER: $SERVER_ID\r\n"

    private fun usn(target: String) = if (target == id) id else "$id::$target"

    fun responses(request: String): List<String> {
        val lines = request.lineSequence().iterator()
        if (!lines.hasNext() || !lines.next().equals("M-SEARCH * HTTP/1.1", true)) return emptyList()
        val headers = lines.asSequence().takeWhile { it.isNotBlank() }.associate {
            it.substringBefore(':').lowercase() to it.substringAfter(':').trim()
        }
        if (!headers["man"].equals("\"ssdp:discover\"", true)) return emptyList()
        val search = headers["st"]
        return targets.filter { search.equals("ssdp:all", true) || it.equals(search, true) }.map {
            "HTTP/1.1 200 OK\r\n${details}EXT:\r\nST: $it\r\nUSN: ${usn(it)}\r\n\r\n"
        }
    }

    private fun MulticastSocket.announce(alive: Boolean) {
        val type = if (alive) "alive" else "byebye"
        for (target in targets) {
            val packet = (
                "NOTIFY * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\n" +
                    (if (alive) details else "") + "NT: $target\r\nNTS: ssdp:$type\r\nUSN: ${usn(target)}\r\n\r\n"
            ).toByteArray()
            send(DatagramPacket(packet, packet.size, group))
        }
    }

    suspend fun run() {
        MulticastSocket(null).use { socket ->
            socket.reuseAddress = true
            socket.bind(InetSocketAddress(1900))
            socket.networkInterface = NetworkInterface.getByInetAddress(link.address)
            socket.joinGroup(group, socket.networkInterface)
            socket.timeToLive = 1
            socket.soTimeout = 750
            val buffer = ByteArray(4096)
            var last: Long? = null
            try {
                while (currentCoroutineContext().isActive) {
                    val now = System.nanoTime()
                    if (last == null || now - last > TimeUnit.SECONDS.toNanos(75)) {
                        socket.announce(true)
                        last = now
                    }
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(packet)
                    } catch (_: SocketTimeoutException) {
                        continue
                    }
                    if (packet.port == 0 || !link.accepts(packet.address.hostAddress.orEmpty())) continue
                    for (response in responses(String(buffer, 0, packet.length, Charsets.US_ASCII))) {
                        val bytes = response.toByteArray()
                        socket.send(DatagramPacket(bytes, bytes.size, packet.socketAddress))
                    }
                }
            } finally {
                try {
                    socket.announce(false)
                } catch (_: IOException) {
                    // Wi-Fi may have gone away.
                }
            }
        }
    }
}
