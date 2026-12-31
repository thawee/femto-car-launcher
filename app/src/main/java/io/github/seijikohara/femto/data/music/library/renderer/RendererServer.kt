package io.github.seijikohara.femto.data.music.library.renderer

import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okio.buffer
import okio.sink
import okio.source
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

internal class RendererServer(
    private val link: WifiLink,
    name: String,
    private val uuid: String,
    private val state: suspend () -> RendererState,
    private val execute: suspend (RendererCommand) -> Boolean,
) {
    private val protocol = RendererProtocol(name, uuid)
    private val commands = Mutex()
    private val subscriptions = ConcurrentHashMap<String, Subscription>()

    suspend fun run() =
        coroutineScope {
            ServerSocket(0, 12, link.address).use { server ->
                server.soTimeout = 500
                launch { RendererDiscovery(link, uuid, server.localPort).run() }
                launch { publishEvents() }
                val slots = Semaphore(8)
                while (isActive) {
                    val socket = try {
                        server.accept()
                    } catch (_: SocketTimeoutException) {
                        continue
                    }
                    if (!link.accepts(socket.inetAddress.hostAddress.orEmpty()) || !slots.tryAcquire()) {
                        socket.close()
                        continue
                    }
                    launch {
                        try {
                            socket.use { handle(it) }
                        } catch (_: IOException) {
                            // A controller may leave the network between discovery and playback.
                        } catch (_: IllegalArgumentException) {
                            // Invalid HTTP request.
                        } finally {
                            slots.release()
                        }
                    }
                }
            }
        }

    internal suspend fun handle(socket: Socket) {
        socket.soTimeout = 3500
        val input = socket.source().buffer()
        input.timeout().deadline(6, TimeUnit.SECONDS)
        val line = input.readUtf8LineStrict(2048).split(' ')
        require(line.size == 3)
        val (method, path) = line
        val headers = mutableMapOf<String, String>()
        var remaining = 16384L
        while (true) {
            val header = input.readUtf8LineStrict(remaining)
            if (header.isEmpty()) break
            remaining -= header.length + 2
            require(remaining > 0 && ':' in header)
            headers[header.substringBefore(':').lowercase()] = header.substringAfter(':').trim()
        }
        require("transfer-encoding" !in headers && "origin" !in headers)
        val peer = socket.inetAddress.hostAddress.orEmpty()
        var extra = ""
        val reply = when (method) {
            "GET", "HEAD" -> {
                protocol.document(path)?.let { RendererReply(200, it) } ?: RendererReply(404, "")
            }

            "POST" -> {
                val size = headers["content-length"]?.toLongOrNull() ?: return
                require(size in 1..262144)
                if (headers["expect"].equals("100-continue", true)) socket.writeText("HTTP/1.1 100 Continue\r\n\r\n")
                val body = input.readUtf8(size)
                commands.withLock {
                    currentCoroutineContext().ensureActive()
                    var action: RendererCommand? = null
                    val result = protocol.invoke(path, body, state()) {
                        action = it
                        true
                    }
                    val requested = action
                    if (requested != null && result.status == 200 &&
                        !execute(requested)
                    ) {
                        protocol.commandFailed()
                    } else {
                        result
                    }
                }
            }

            "SUBSCRIBE", "UNSUBSCRIBE" -> {
                val sid = subscribe(method, path, peer, headers)
                if (sid == null) {
                    RendererReply(412, "")
                } else {
                    if (method == "SUBSCRIBE") extra = "SID: $sid\r\nTIMEOUT: Second-300\r\n"
                    RendererReply(200, "")
                }
            }

            else -> {
                RendererReply(405, "")
            }
        }
        val reason = when (reply.status) {
            200 -> "OK"
            500 -> "Internal Server Error"
            412 -> "Precondition Failed"
            405 -> "Method Not Allowed"
            else -> "Not Found"
        }
        val body = reply.body.toByteArray()
        val output = okioOutput(socket)
        output.timeout().deadline(4, TimeUnit.SECONDS)
        output.writeUtf8(
            "HTTP/1.1 ${reply.status} $reason\r\nSERVER: $SERVER_ID\r\n${extra}Content-Type: text/xml; charset=\"utf-8\"\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n",
        )
        if (method != "HEAD") output.write(body)
        output.flush()
    }

    @Synchronized
    private fun subscribe(
        method: String,
        path: String,
        peer: String,
        headers: Map<String, String>,
    ): String? {
        val sid = headers["sid"]
        if (sid != null) {
            val sub = subscriptions[sid] ?: return null
            if (sub.callback.host != peer || sub.path != path) return null
            if (method == "UNSUBSCRIBE") subscriptions.remove(sid) else sub.renewed = System.nanoTime()
            return sid
        }
        if (method != "SUBSCRIBE" || subscriptions.size >= 24 ||
            protocol.event(path, RendererState()) == null
        ) {
            return null
        }
        val url = headers["callback"]?.removeSurrounding("<", ">")?.toHttpUrlOrNull() ?: return null
        if (url.scheme != "http" || url.host != peer || url.username.isNotEmpty() ||
            url.password.isNotEmpty()
        ) {
            return null
        }
        return "uuid:${UUID.randomUUID()}".also { subscriptions[it] = Subscription(path, url) }
    }

    private suspend fun publishEvents() {
        while (currentCoroutineContext().isActive) {
            delay(600)
            if (subscriptions.isEmpty()) continue
            val current = state()
            for ((id, sub) in subscriptions) {
                if (System.nanoTime() - sub.renewed > TimeUnit.SECONDS.toNanos(300)) {
                    subscriptions.remove(id)
                    continue
                }
                val event = protocol.event(sub.path, current) ?: continue
                if (event == sub.last || sub.busy) continue
                sub.busy = true
                kotlinx.coroutines.CoroutineScope(currentCoroutineContext()).launch {
                    try {
                        sub.notifyController(id, event)
                        sub.last = event
                    } catch (_: IOException) {
                        subscriptions.remove(id)
                    } finally {
                        sub.busy = false
                    }
                }
            }
        }
    }

    private class Subscription(
        val path: String,
        val callback: HttpUrl,
    ) {
        @Volatile var renewed = System.nanoTime()

        @Volatile var busy = false
        var last = ""
        var sequence = 0L

        fun notifyController(
            id: String,
            event: String,
        ) {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(callback.host, callback.port), 1500)
                socket.soTimeout = 1500
                val resource = callback.encodedPath + (callback.encodedQuery?.let { "?$it" } ?: "")
                val body = event.toByteArray()
                val output = okioOutput(socket)
                output.timeout().deadline(2, TimeUnit.SECONDS)
                output.writeUtf8(
                    "NOTIFY $resource HTTP/1.1\r\nHOST: ${callback.host}:${callback.port}\r\nNT: upnp:event\r\nNTS: upnp:propchange\r\nSID: $id\r\nSEQ: ${sequence++}\r\nContent-Type: text/xml; charset=\"utf-8\"\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n",
                )
                output.write(body).flush()
                socket.getInputStream().read()
            }
        }
    }
}

private fun Socket.writeText(text: String) = getOutputStream().write(text.toByteArray())

private fun okioOutput(socket: Socket) = socket.sink().buffer()
