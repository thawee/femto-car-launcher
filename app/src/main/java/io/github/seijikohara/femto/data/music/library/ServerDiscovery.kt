package io.github.seijikohara.femto.data.music.library

import android.util.Log
import io.github.seijikohara.femto.data.common.runCatchingUnlessCancelled
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "ServerDiscovery"
private const val SEARCH_ADDRESS = "239.255.255.250"
private const val SEARCH_PORT = 1900
private const val SEARCH_COUNT = 3
private const val SEARCH_WINDOW_MS = 1_500
private const val MAX_BLOCK_MS = 200L
private const val MAX_REPLY_BYTES = 4096

private val SearchMessage =
    listOf(
        "M-SEARCH * HTTP/1.1",
        "HOST: $SEARCH_ADDRESS:$SEARCH_PORT",
        "MAN: \"ssdp:discover\"",
        "MX: 1",
        "ST: urn:schemas-upnp-org:device:MediaServer:1",
        "",
        "",
    ).joinToString("\r\n").toByteArray()

/** Finds the media servers of the local network. */
internal fun interface ServerDiscovery {
    /** Search for a few seconds and emit each server once, as it answers; the flow ends with the search. */
    fun servers(): Flow<MusicServer>
}

/**
 * [ServerDiscovery] by SSDP, the search every DLNA device answers. The question goes out on each local network the
 * device is on, its own hotspot included, a few times over because it travels as UDP. The answers come straight back
 * to the socket that asked, so no multicast lock is needed.
 */
internal class SsdpServerDiscovery(
    private val api: ContentDirectoryApi,
    private val localAddresses: () -> List<InetAddress> = ::localIpv4Addresses,
    private val searchTarget: InetSocketAddress = InetSocketAddress(SEARCH_ADDRESS, SEARCH_PORT),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ServerDiscovery {
    override fun servers(): Flow<MusicServer> =
        channelFlow {
            val asked = ConcurrentHashMap.newKeySet<HttpUrl>()
            val found = ConcurrentHashMap.newKeySet<String>()
            localAddresses().forEach { address ->
                launch {
                    runCatchingUnlessCancelled(
                        onFailure = { Log.w(TAG, "search failed: ${it.javaClass.simpleName}") },
                    ) { search(address, asked, found) }
                }
            }
        }.flowOn(ioDispatcher)

    private fun ProducerScope<MusicServer>.search(
        from: InetAddress,
        asked: MutableSet<HttpUrl>,
        found: MutableSet<String>,
    ) = DatagramSocket(InetSocketAddress(from, 0)).use { socket ->
        repeat(SEARCH_COUNT) {
            ensureActive()
            socket.send(DatagramPacket(SearchMessage, SearchMessage.size, searchTarget))
            socket.forEachReply(isActive = { isActive }) { reply, sender ->
                val location = locationOrNull(reply, sender)?.takeIf(asked::add) ?: return@forEachReply
                launch {
                    api
                        .describe(location)
                        .onFailure {
                            Log.w(TAG, "description unreadable: ${it.javaClass.simpleName}")
                            // The next round of the search asks again.
                            asked.remove(location)
                        }.getOrNull()
                        ?.takeIf { found.add(it.id) }
                        ?.let { send(it) }
                }
            }
        }
    }
}

// The wait is cut in short pieces, because a blocked socket does not notice that nobody wants the answer any more.
private inline fun DatagramSocket.forEachReply(
    isActive: () -> Boolean,
    handle: (reply: String, sender: InetAddress) -> Unit,
) {
    val until = System.nanoTime() + SEARCH_WINDOW_MS * 1_000_000L
    val packet = DatagramPacket(ByteArray(MAX_REPLY_BYTES), MAX_REPLY_BYTES)
    while (isActive()) {
        val leftMs = (until - System.nanoTime()) / 1_000_000L
        if (leftMs <= 0) return
        soTimeout = minOf(leftMs, MAX_BLOCK_MS).toInt()
        packet.length = MAX_REPLY_BYTES
        try {
            receive(packet)
        } catch (_: SocketTimeoutException) {
            continue
        }
        handle(String(packet.data, 0, packet.length), packet.address)
    }
}

/**
 * Return where a search [reply] says its device description is, on the [sender]'s own address, or null when it names no
 * place or the sender is not on the local network. A device answers for itself: the host it wrote can be one of its
 * other networks, and must not send the app to another machine.
 */
internal fun locationOrNull(
    reply: String,
    sender: InetAddress,
): HttpUrl? =
    sender.hostAddress?.takeIf { sender.isLocal() }?.let { host ->
        reply
            .lineSequence()
            .firstOrNull { it.startsWith("LOCATION:", ignoreCase = true) }
            ?.substringAfter(':')
            ?.trim()
            ?.toHttpUrlOrNull()
            ?.newBuilder()
            ?.host(host)
            ?.build()
    }

// The private ranges, link-local, and the device itself.
internal fun InetAddress.isLocal(): Boolean = isSiteLocalAddress || isLinkLocalAddress || isLoopbackAddress

private fun localIpv4Addresses(): List<InetAddress> =
    NetworkInterface
        .getNetworkInterfaces()
        ?.toList()
        .orEmpty()
        .filter { runCatching { it.isUp && !it.isLoopback && !it.isPointToPoint }.getOrDefault(false) }
        .flatMap { it.inetAddresses.toList() }
        .filter { it is Inet4Address && it.isLocal() }
