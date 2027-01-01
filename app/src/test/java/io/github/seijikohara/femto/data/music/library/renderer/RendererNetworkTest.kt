package io.github.seijikohara.femto.data.music.library.renderer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.net.Inet4Address
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RendererNetworkTest {
    private val link = WifiLink(InetAddress.getByName("192.168.12.129") as Inet4Address, 25)

    @Test
    fun `the first run and clearing a custom nickname both advertise Campervan`() {
        assertEquals("Campervan", RendererOptions().nickname)
        assertEquals("Campervan", cabinNickname(null))
        assertEquals("Campervan", cabinNickname("  \n "))
        assertEquals("Blue Van", cabinNickname(" Blue Van "))
        assertFalse(RendererOptions().enabled)
        assertFalse(RendererOptions().allowVolume)
    }

    @Test
    fun `only literal addresses from the Wi-Fi subnet are accepted`() {
        assertTrue(link.accepts("192.168.12.130"))
        assertFalse(link.accepts("192.168.12.126"))
        assertFalse(link.accepts("127.0.0.1"))
        assertFalse(link.accepts("192.168.12.130.example.org"))
        assertFalse(link.accepts("192.168.12.999"))
    }

    @Test
    fun `iPad searches find the renderer but not a media server`() {
        val discovery = RendererDiscovery(link, "test", 8453)

        fun find(target: String) =
            discovery.responses("M-SEARCH * HTTP/1.1\r\nMAN: \"ssdp:discover\"\r\nST: $target\r\n\r\n")
        val renderer = find("urn:schemas-upnp-org:device:MediaRenderer:1").single()
        assertTrue(renderer.contains("LOCATION: http://192.168.12.129:8453/description.xml"))
        assertTrue(renderer.contains("USN: uuid:test::urn:schemas-upnp-org:device:MediaRenderer:1"))
        assertEquals(6, find("ssdp:all").size)
        assertTrue(find("urn:schemas-upnp-org:device:MediaServer:1").isEmpty())
    }

    @Test
    fun `real HTTP socket serves description routes controls and rejects off-device callbacks`() =
        runBlocking {
            val received = mutableListOf<RendererCommand>()
            val server = RendererServer(
                link,
                "Van & family",
                "test",
                { RendererState(uri = "http://192.168.12.130/song") },
            ) {
                received.add(it)
            }

            suspend fun exchange(request: String): String =
                ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { listener ->
                    val job = async(Dispatchers.IO) { listener.accept().use { server.handle(it) } }
                    Socket(listener.inetAddress, listener.localPort).use { socket ->
                        socket.soTimeout = 5000
                        socket.getOutputStream().write(request.toByteArray())
                        val reply = socket.getInputStream().bufferedReader().readText()
                        job.await()
                        reply
                    }
                }
            assertTrue(exchange("GET /description.xml HTTP/1.1\r\n\r\n").contains("Van &amp; family"))
            val body = """<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/">""" +
                """<s:Body><u:Play xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">""" +
                """<InstanceID>0</InstanceID><Speed>1</Speed></u:Play></s:Body></s:Envelope>"""
            val response = exchange("POST /AVTransport/control HTTP/1.1\r\nContent-Length: ${body.length}\r\n\r\n$body")
            assertTrue(response.contains("PlayResponse"))
            assertEquals(RendererCommand.Play, received.single())
            val subscription = "SUBSCRIBE /AVTransport/event HTTP/1.1\r\n" +
                "CALLBACK: <http://192.168.12.131:1234/>\r\n\r\n"
            assertTrue(exchange(subscription).startsWith("HTTP/1.1 412"))
            assertTrue(exchange(subscription.replace("192.168.12.131", "127.0.0.1")).contains("SID: uuid:"))
        }
}
