package io.github.seijikohara.femto.data.music.library

import android.graphics.Bitmap
import androidx.core.net.toUri
import androidx.media3.datasource.DataSpec
import io.github.seijikohara.femto.testfixtures.loopbackHttpUrl
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketException
import kotlin.concurrent.thread
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Finding a media server and reading its lists, against the shapes a jUPnP server such as MusicMate sends. */
@RunWith(RobolectricTestRunner::class)
class ContentDirectoryApiTest {
    @get:Rule
    val web = MockWebServer()

    private val api = ContentDirectoryApi(OkHttpClient())
    private val location get() = web.loopbackHttpUrl("/dms/dev/abc/desc")

    @Test
    fun `a seek identifies Campervan and requests only the remaining bytes`() {
        web.enqueue(MockResponse().setResponseCode(206).setHeader("Content-Range", "bytes 4-7/8").setBody("abcd"))
        val stream = libraryHttp().createDataSource()
        try {
            stream.open(
                DataSpec
                    .Builder()
                    .setUri(
                        web.loopbackHttpUrl("/music/1/file.flac").toString().toUri(),
                    ).setPosition(4)
                    .build(),
            )
            val sent = web.takeRequest()
            assertEquals("Campervan", sent.getHeader("User-Agent")?.substringBefore('/'))
            assertEquals("bytes=4-", sent.getHeader("Range"))
            assertEquals(4, stream.read(ByteArray(4), 0, 4))
        } finally {
            stream.close()
        }
    }

    @Test
    fun `a missing thumbnail falls back to a decodable full cover on the same server`() =
        runTest {
            val bytes = Buffer()
            val image = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
            image.compress(Bitmap.CompressFormat.PNG, 100, bytes.outputStream())
            web.enqueue(MockResponse().setResponseCode(404))
            web.enqueue(MockResponse().setBody(bytes))
            val cover = TrackCover(
                web.loopbackHttpUrl("/coverart/tn_album").toString(),
                web.loopbackHttpUrl("/coverart/album").toString(),
                null,
            )
            assertEquals(32, cover.load(::loadCover)?.width)
            assertEquals("/coverart/tn_album", web.takeRequest().path)
            val full = web.takeRequest()
            assertEquals("/coverart/album", full.path)
            assertEquals(LIBRARY_USER_AGENT, full.getHeader("User-Agent"))
        }

    @Test
    fun `the description names the server and its content directory`() =
        runTest {
            web.enqueue(MockResponse().setBody(DESCRIPTION))

            val server = api.describe(location).getOrThrow()

            assertEquals(MusicServer("uuid:abc", "MusicMate (Phone)", location.resolve(CONTROL_PATH)!!), server)
        }

    @Test
    fun `a device without a content directory is no music server`() =
        runTest {
            web.enqueue(MockResponse().setBody(DESCRIPTION.replace("ContentDirectory", "RenderingControl")))

            assertNull(api.describe(location).getOrThrow())
        }

    @Test
    fun `a folder gives its folders and tracks, moved to the address that answered`() =
        runTest {
            web.enqueue(MockResponse().setBody(browseAnswer(DIDL, total = 412)))

            val page = api.browse(server(), "0", start = 0, count = 200).getOrThrow()

            val host = location.host
            assertEquals(412, page.total)
            assertEquals(
                listOf(
                    LibraryEntry.Folder("210999** Recently Added", "Recently Added"),
                    LibraryEntry.Track(
                        id = "8209997",
                        title = "Rock & Roll",
                        artist = "The Wayfinders",
                        album = "Night Routes",
                        url = "http://$host:9000/music/7/file.flac",
                        artUrl = "http://$host:9000/coverart/tn_a",
                        fallbackArtUrl = "http://$host:9000/coverart/a.jpg",
                        mimeType = "audio/flac",
                    ),
                ),
                page.entries,
            )
        }

    @Test
    fun `a folder id with markup characters is asked for as written`() =
        runTest {
            web.enqueue(MockResponse().setBody(browseAnswer("", total = 0)))

            assertTrue(api.browse(server(), "910999AC/DC <Live> & More", start = 200, count = 200).isSuccess)

            val sent = web.takeRequest()
            assertEquals(LIBRARY_USER_AGENT, sent.getHeader("User-Agent"))
            val body = sent.body.readUtf8()
            assertEquals("\"urn:schemas-upnp-org:service:ContentDirectory:1#Browse\"", sent.getHeader("SOAPACTION"))
            assertTrue("<ObjectID>910999AC/DC &lt;Live&gt; &amp; More</ObjectID>" in body)
            assertTrue("<StartingIndex>200</StartingIndex>" in body)
        }

    @Test
    fun `an error or an answer that is no list is a failure`() =
        runTest {
            web.enqueue(MockResponse().setResponseCode(500).setBody("<s:Fault/>"))
            web.enqueue(MockResponse().setBody("<html><body>Sign in</body></html>"))

            assertTrue(api.browse(server(), "0", 0, 200).isFailure)
            assertTrue(api.browse(server(), "0", 0, 200).isFailure)
        }

    @Test
    fun `the formats Android has no reader for are not playable`() =
        runTest {
            val dsd = DIDL.replace("audio/flac", "audio/x-dsd")
            web.enqueue(MockResponse().setBody(browseAnswer(dsd, total = 2)))

            val track = api
                .browse(server(), "0", 0, 200)
                .getOrThrow()
                .entries
                .last()

            assertFalse(assertIs<LibraryEntry.Track>(track).playable)
        }

    @Test
    fun `the search emits a server that answers several times once`() {
        web.enqueue(MockResponse().setBody(DESCRIPTION))
        val loopback = InetAddress.getByName("127.0.0.1")
        DatagramSocket(InetSocketAddress(loopback, 0)).use { device ->
            // The host in the reply is the device's address on another of its networks.
            val reply = "HTTP/1.1 200 OK\r\nLocation: http://10.9.9.9:${web.port}/dms/dev/abc/desc\r\n\r\n"
                .toByteArray()
            thread(isDaemon = true) {
                // Ends with the socket, which the test closes.
                while (!device.isClosed) {
                    try {
                        val question = DatagramPacket(ByteArray(2048), 2048).also(device::receive)
                        device.send(DatagramPacket(reply, reply.size, question.socketAddress))
                    } catch (_: SocketException) {
                        break
                    }
                }
            }
            val discovery =
                SsdpServerDiscovery(
                    api = api,
                    localAddresses = { listOf(loopback) },
                    searchTarget = InetSocketAddress(loopback, device.localPort),
                )

            assertEquals(listOf("uuid:abc"), runBlocking { discovery.servers().toList() }.map { it.id })
        }
    }

    @Test
    fun `a reply from outside the local network is ignored`() {
        val reply = "HTTP/1.1 200 OK\r\nLOCATION: http://192.168.1.2/desc\r\n\r\n"

        assertNull(locationOrNull(reply, InetAddress.getByName("8.8.8.8")))
        assertEquals("192.168.1.9", locationOrNull(reply, InetAddress.getByName("192.168.1.9"))?.host)
    }

    private fun server() = MusicServer("uuid:abc", "MusicMate", web.loopbackHttpUrl(CONTROL_PATH))
}

private const val CONTROL_PATH = "/dms/svc/upnp-org/ContentDirectory/action"

private const val DESCRIPTION =
    """<?xml version="1.0"?><root xmlns="urn:schemas-upnp-org:device-1-0"><device>
<deviceType>urn:schemas-upnp-org:device:MediaServer:1</deviceType><friendlyName>MusicMate (Phone)</friendlyName>
<UDN>uuid:abc</UDN><serviceList>
<service><serviceType>urn:schemas-upnp-org:service:ConnectionManager:1</serviceType>
<controlURL>/dms/svc/upnp-org/ConnectionManager/action</controlURL></service>
<service><serviceType>urn:schemas-upnp-org:service:ContentDirectory:1</serviceType>
<controlURL>$CONTROL_PATH</controlURL></service></serviceList></device></root>"""

private const val DIDL =
    """<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/"
 xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/">
<container id="210999** Recently Added" parentID="0" childCount="9"><dc:title>** Recently Added</dc:title>
<upnp:class>object.container.storageFolder</upnp:class></container>
<item id="8209997" parentID="0"><dc:title>Rock &amp; Roll</dc:title><dc:creator>Someone</dc:creator>
<upnp:artist>The Wayfinders</upnp:artist><upnp:album>Night Routes</upnp:album>
<upnp:albumArtURI>http://10.9.9.9:9000/coverart/a.jpg</upnp:albumArtURI>
<upnp:albumArtURI>http://10.9.9.9:9000/coverart/tn_a</upnp:albumArtURI>
<res protocolInfo="http-get:*:audio/flac:DLNA.ORG_PN=FLAC" duration="0:03:20">http://10.9.9.9:9000/music/7/file.flac</res>
</item></DIDL-Lite>"""

private fun browseAnswer(
    didl: String,
    total: Int,
): String =
    """<?xml version="1.0"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body>
<u:BrowseResponse xmlns:u="urn:schemas-upnp-org:service:ContentDirectory:1"><Result>${didl.xmlEscaped()}</Result>
<NumberReturned>2</NumberReturned><TotalMatches>$total</TotalMatches></u:BrowseResponse></s:Body></s:Envelope>"""
