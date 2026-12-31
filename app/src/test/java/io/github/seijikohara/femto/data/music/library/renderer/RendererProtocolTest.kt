package io.github.seijikohara.femto.data.music.library.renderer

import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RendererProtocolTest {
    private val protocol = RendererProtocol("Camper & Music", "test-renderer")

    @Test
    fun `a track selected locally exposes its title artist and cover to controllers`() {
        val track =
            RendererMedia("http://192.168.1.7/music?a=1&b=2", "A & B", "Artist", "Album", "http://192.168.1.7/art")
        val item = document(track.asDidl())
        assertEquals(track.title, item.text("title"))
        assertEquals(track.artist, item.text("artist"))
        assertEquals(track.artworkUri, item.text("albumArtURI"))
        assertEquals(track.uri, item.text("res"))
    }

    @Test
    fun `description publishes all services and escapes the friendly name`() {
        val root = document(assertNotNull(protocol.document("/description.xml")))
        assertEquals("Camper & Music", root.text("friendlyName"))
        assertEquals("uuid:test-renderer", root.text("UDN"))
        assertEquals("urn:schemas-upnp-org:device:MediaRenderer:1", root.text("deviceType"))
        val services = root.elements("service")
        assertEquals(3, services.size)
        services.forEach {
            assertNotNull(protocol.document(it.text("SCPDURL")))
            assertTrue(it.text("controlURL").endsWith("/control"))
            assertTrue(it.text("eventSubURL").endsWith("/event"))
        }
        assertNull(protocol.document("/missing.xml"))
    }

    @Test
    fun `every advertised action argument refers to a declared state variable`() {
        listOf("AVTransport", "RenderingControl", "ConnectionManager").forEach { service ->
            val root = document(assertNotNull(protocol.document("/$service/scpd.xml")))
            val declared = root.elements("stateVariable").map { it.text("name") }.toSet()
            root.elements("relatedStateVariable").forEach { assertTrue(it.textContent in declared) }
            assertEquals(
                root.elements("action").size,
                root
                    .elements("action")
                    .map { it.text("name") }
                    .toSet()
                    .size,
            )
        }
    }

    @Test
    fun `SetAVTransportURI decodes DIDL metadata without changing the supplied URI`() {
        val uri = "http://192.168.1.20/music?a=1&b=2"
        val metadata = """<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/"""" +
            """ xmlns:dc="http://purl.org/dc/elements/1.1/"""" +
            """ xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/">""" +
            """<item id="1"><dc:title>A &amp; B</dc:title><upnp:artist>Artist</upnp:artist>""" +
            """<upnp:album>Album</upnp:album>""" +
            """<upnp:albumArtURI>http://192.168.1.20/art.jpg</upnp:albumArtURI>""" +
            """<res duration="0:03:02.450">${escape(uri)}</res></item></DIDL-Lite>"""
        var received: RendererCommand? = null
        val response = protocol.invoke(
            "/AVTransport/control",
            request(
                "AVTransport",
                "SetAVTransportURI",
                "InstanceID" to "0",
                "CurrentURI" to uri,
                "CurrentURIMetaData" to metadata,
            ),
            RendererState(),
        ) {
            received = it
            true
        }
        assertEquals(200, response.status)
        val command = assertIs<RendererCommand.SetUri>(received)
        assertEquals(uri, command.uri)
        assertEquals(metadata, command.metadata)
        assertEquals(
            RendererMedia(
                uri,
                "A & B",
                "Artist",
                "Album",
                "http://192.168.1.20/art.jpg",
                182450,
            ),
            command.media,
        )
    }

    @Test
    fun `SetNextAVTransportURI can clear an already queued next item`() {
        var received: RendererCommand? = null
        val response = protocol.invoke(
            "/AVTransport/control",
            request(
                "AVTransport",
                "SetNextAVTransportURI",
                "InstanceID" to "0",
                "NextURI" to "",
                "NextURIMetaData" to "",
            ),
            RendererState(),
        ) {
            received = it
            true
        }
        assertEquals(200, response.status)
        assertEquals(RendererCommand.SetNextUri("", "", null), received)
    }

    @Test
    fun `malformed metadata is optional and never prevents setting a valid stream`() {
        var received: RendererCommand? = null
        val response = protocol.invoke(
            "/AVTransport/control",
            request(
                "AVTransport",
                "SetAVTransportURI",
                "InstanceID" to "0",
                "CurrentURI" to "https://music.test/track.flac",
                "CurrentURIMetaData" to "<broken",
            ),
            RendererState(),
        ) {
            received = it
            true
        }
        assertEquals(200, response.status)
        assertEquals("", assertIs<RendererCommand.SetUri>(received).media.title)
    }

    @Test
    fun `relative seek accepts fractional seconds and dispatches milliseconds`() {
        var received: RendererCommand? = null
        val response = protocol.invoke(
            "/AVTransport/control",
            request(
                "AVTransport",
                "Seek",
                "InstanceID" to "0",
                "Unit" to "REL_TIME",
                "Target" to "1:02:03.4",
            ),
            RendererState(uri = "https://music.test/track"),
        ) {
            received = it
            true
        }
        assertEquals(200, response.status)
        assertEquals(RendererCommand.Seek(3723400), received)
    }

    @Test
    fun `position and media queries report the supplied snapshot with escaped metadata`() {
        val state = RendererState(
            uri = "https://music.test/a?x=1&y=2",
            metadata = "<DIDL-Lite/>",
            nextUri = "https://music.test/b",
            transportState = "PLAYING",
            positionMs = 65432,
            durationMs = 184000,
        )
        val position = document(
            protocol
                .invoke(
                    "/AVTransport/control",
                    request(
                        "AVTransport",
                        "GetPositionInfo",
                        "InstanceID" to "0",
                    ),
                    state,
                ) { error("Query must not dispatch") }
                .body,
        )
        assertEquals("0:01:05", position.text("RelTime"))
        assertEquals("0:03:04", position.text("TrackDuration"))
        assertEquals(state.uri, position.text("TrackURI"))
        assertEquals(state.metadata, position.text("TrackMetaData"))
        val media = document(
            protocol
                .invoke(
                    "/AVTransport/control",
                    request(
                        "AVTransport",
                        "GetMediaInfo",
                        "InstanceID" to "0",
                    ),
                    state,
                ) { error("Query must not dispatch") }
                .body,
        )
        assertEquals(state.nextUri, media.text("NextURI"))
    }

    @Test
    fun `volume and mute commands use the Master channel`() {
        val received = mutableListOf<RendererCommand>()
        val callback: (RendererCommand) -> Boolean = { received.add(it) }
        assertEquals(
            200,
            protocol
                .invoke(
                    "/RenderingControl/control",
                    request(
                        "RenderingControl",
                        "SetVolume",
                        "InstanceID" to "0",
                        "Channel" to "Master",
                        "DesiredVolume" to "73",
                    ),
                    RendererState(),
                    callback,
                ).status,
        )
        assertEquals(
            200,
            protocol
                .invoke(
                    "/RenderingControl/control",
                    request(
                        "RenderingControl",
                        "SetMute",
                        "InstanceID" to "0",
                        "Channel" to "Master",
                        "DesiredMute" to "true",
                    ),
                    RendererState(),
                    callback,
                ).status,
        )
        assertEquals(listOf(RendererCommand.SetVolume(73), RendererCommand.SetMute(true)), received)
    }

    @Test
    fun `LastChange contains a second XML document with intact metadata attributes`() {
        val state = RendererState(
            uri = "https://music.test/a?x=1&y=2",
            metadata = "<item title=\"A &amp; B\"/>",
            transportState = "PLAYING",
            volume = 73,
            muted = true,
        )
        val event = document(assertNotNull(protocol.event("/AVTransport/event", state)))
        val lastChange = document(event.text("LastChange"))
        assertEquals("urn:schemas-upnp-org:metadata-1-0/AVT/", lastChange.namespaceURI)
        assertEquals(state.uri, lastChange.elements("AVTransportURI").single().getAttribute("val"))
        assertEquals(state.metadata, lastChange.elements("AVTransportURIMetaData").single().getAttribute("val"))
        val rendering = document(
            document(
                assertNotNull(
                    protocol.event(
                        "/RenderingControl/event",
                        state,
                    ),
                ),
            ).text("LastChange"),
        )
        assertEquals("73", rendering.elements("Volume").single().getAttribute("val"))
        assertEquals("Master", rendering.elements("Volume").single().getAttribute("channel"))
        assertEquals("1", rendering.elements("Mute").single().getAttribute("val"))
        assertNull(protocol.event("/missing/event", state))
    }

    @Test
    fun `connection manager advertises audio input and virtual connection zero`() {
        val info = document(
            protocol
                .invoke(
                    "/ConnectionManager/control",
                    request(
                        "ConnectionManager",
                        "GetProtocolInfo",
                    ),
                    RendererState(),
                ) { error("Query must not dispatch") }
                .body,
        )
        assertEquals("", info.text("Source"))
        assertTrue(info.text("Sink").contains("http-get:*:audio/flac:*"))
        val connection = document(
            protocol
                .invoke(
                    "/ConnectionManager/control",
                    request(
                        "ConnectionManager",
                        "GetCurrentConnectionInfo",
                        "ConnectionID" to "0",
                    ),
                    RendererState(),
                ) { error("Query must not dispatch") }
                .body,
        )
        assertEquals("Input", connection.text("Direction"))
        assertEquals("0", connection.text("AVTransportID"))
        val event = document(assertNotNull(protocol.event("/ConnectionManager/event", RendererState())))
        assertEquals(info.text("Sink"), event.text("SinkProtocolInfo"))
    }

    @Test
    fun `external entities and oversized input fail before any command is dispatched`() {
        var dispatched = false
        val entity =
            """<!DOCTYPE s:Envelope [<!ENTITY secret SYSTEM "file:///etc/passwd">]>""" +
                request("AVTransport", "Play", "InstanceID" to "0", "Speed" to "1")
                    .replace("<Speed>1</Speed>", "<Speed>&secret;</Speed>")
        val callback: (RendererCommand) -> Boolean = {
            dispatched = true
            true
        }
        assertEquals(
            "402",
            document(
                protocol
                    .invoke(
                        "/AVTransport/control",
                        entity,
                        RendererState(),
                        callback,
                    ).body,
            ).text("errorCode"),
        )
        assertEquals(
            "402",
            document(
                protocol
                    .invoke(
                        "/AVTransport/control",
                        " ".repeat(262145),
                        RendererState(),
                        callback,
                    ).body,
            ).text("errorCode"),
        )
        assertFalse(dispatched)
    }

    @Test
    fun `failed command dispatch produces the same fault as an asynchronous failure`() {
        val response = protocol.invoke(
            "/AVTransport/control",
            request(
                "AVTransport",
                "Stop",
                "InstanceID" to "0",
            ),
            RendererState(),
        ) { false }
        assertEquals(500, response.status)
        assertEquals(protocol.commandFailed(), response)
        assertEquals("501", document(response.body).text("errorCode"))
    }
}

@RunWith(Parameterized::class)
class RendererProtocolFaultTest(
    private val service: String,
    private val body: String,
    private val code: String,
) {
    @Test
    fun `invalid requests return a precise UPnP fault without dispatching`() {
        val response = RendererProtocol(
            "Femto",
            "test",
        ).invoke(
            "/$service/control",
            body,
            RendererState(uri = "https://music.test/a"),
        ) { error("Invalid request must not dispatch") }
        assertEquals(500, response.status)
        assertEquals(code, document(response.body).text("errorCode"))
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{index}: {0} fault {2}")
        fun cases(): List<Array<String>> =
            listOf(
                arrayOf("AVTransport", request("AVTransport", "Unsupported"), "401"),
                arrayOf("AVTransport", request("AVTransport", "Stop", "InstanceID" to "1"), "718"),
                arrayOf("AVTransport", request("AVTransport", "Play", "InstanceID" to "0"), "402"),
                arrayOf("AVTransport", request("AVTransport", "Play", "InstanceID" to "0", "Speed" to "2"), "717"),
                arrayOf(
                    "AVTransport",
                    request(
                        "AVTransport",
                        "Seek",
                        "InstanceID" to "0",
                        "Unit" to "TRACK_NR",
                        "Target" to "2",
                    ),
                    "710",
                ),
                arrayOf(
                    "AVTransport",
                    request(
                        "AVTransport",
                        "Seek",
                        "InstanceID" to "0",
                        "Unit" to "REL_TIME",
                        "Target" to "0:61:00",
                    ),
                    "711",
                ),
                arrayOf(
                    "AVTransport",
                    request(
                        "AVTransport",
                        "SetAVTransportURI",
                        "InstanceID" to "0",
                        "CurrentURI" to "file:///tmp/music",
                        "CurrentURIMetaData" to "",
                    ),
                    "716",
                ),
                arrayOf("AVTransport", request("AVTransport", "Stop", "InstanceID" to "0", "InstanceID" to "0"), "402"),
                arrayOf("AVTransport", request("RenderingControl", "Stop", "InstanceID" to "0"), "402"),
                arrayOf(
                    "RenderingControl",
                    request(
                        "RenderingControl",
                        "GetVolume",
                        "InstanceID" to "0",
                        "Channel" to "LF",
                    ),
                    "402",
                ),
                arrayOf(
                    "RenderingControl",
                    request(
                        "RenderingControl",
                        "SetVolume",
                        "InstanceID" to "0",
                        "Channel" to "Master",
                        "DesiredVolume" to "101",
                    ),
                    "402",
                ),
                arrayOf(
                    "ConnectionManager",
                    request(
                        "ConnectionManager",
                        "GetCurrentConnectionInfo",
                        "ConnectionID" to "99",
                    ),
                    "706",
                ),
            )
    }
}

private fun request(
    service: String,
    action: String,
    vararg args: Pair<String, String>,
): String =
    "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\">" +
        "<s:Body><u:$action xmlns:u=\"urn:schemas-upnp-org:service:$service:1\">" +
        args.joinToString("") { (name, value) ->
            "<$name>${escape(value)}</$name>"
        } + "</u:$action></s:Body></s:Envelope>"

private fun escape(value: String): String = value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

private fun document(xml: String): Element =
    DocumentBuilderFactory
        .newInstance()
        .apply { isNamespaceAware = true }
        .newDocumentBuilder()
        .parse(InputSource(StringReader(xml)))
        .documentElement

private fun Element.elements(tag: String): List<Element> =
    getElementsByTagNameNS("*", tag).let { nodes ->
        (0 until nodes.length).map { nodes.item(it) as Element }
    }

private fun Element.text(tag: String): String = elements(tag).first().textContent
