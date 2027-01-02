package io.github.seijikohara.femto.data.camp

import io.github.seijikohara.femto.data.common.LenientJson
import io.github.seijikohara.femto.data.copilot.RemoteTripStopUpdate
import io.github.seijikohara.femto.data.copilot.TripPlan
import io.github.seijikohara.femto.data.copilot.TripStop
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URI
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class CampRemoteServerTest {
    @Test
    fun `serves web page, status json, backup, checklist toggle, link, spot, and gpx upload`() {
        val toggled = mutableListOf<String>()
        val links = mutableListOf<Pair<String, String>>()
        val imported = mutableListOf<CampMapPlace>()
        var restored: CampBackup? = null
        var storedTrip: TripPlan? = null
        val bridge =
            object : CampRemoteBridge {
                override fun status() =
                    CampRemoteStatus(
                        version = "2.0.0",
                        timestampMs = 1_700_000_000_000L,
                        goodmiles = RemoteGoodmiles(connection = "connected", coolantC = 86),
                        tonight = RemoteTonight(spotName = "Doi Inthanon", lowC = 11.0, rainMm = 0.0, pm25UgM3 = 18.0),
                        level = RemoteLevel(pitchDeg = 0.4, rollDeg = -0.8, isLevel = true),
                        devices = listOf(
                            RemoteDevice("AA:BB", "House", "BATTERY", "88%", "-30 W", null, 76, fresh = true),
                        ),
                        checklist = listOf(RemoteChecklistItem("Gas off", ticked = true)),
                        spotsCount = 4,
                        mode = "SLEEP",
                    )

                override fun backupBytes() =
                    encodeCampBackup(CampBackup(links = listOf(CampLink(1, "Camp", "https://example.com"))))

                override fun goodmilesBackupBytes(): ByteArray =
                    """{"activeCarId":1,"cars":[{"id":1,"name":"Hyundai H-1"}]}""".toByteArray(Charsets.UTF_8)

                override fun toggleChecklist(item: String) {
                    toggled.add(item)
                }

                override fun addLink(
                    name: String,
                    url: String,
                ) {
                    links.add(name to url)
                }

                override fun importPlaces(places: List<CampMapPlace>) {
                    imported.addAll(places)
                }

                override fun restoreBackup(backup: CampBackup) {
                    restored = backup
                }

                override fun tripPlan(): TripPlan? = storedTrip

                override fun saveTripPlan(plan: TripPlan) {
                    storedTrip = plan
                }

                override fun updateTripStop(update: RemoteTripStopUpdate) {
                    val cur = storedTrip ?: return
                    storedTrip =
                        cur.copy(
                            stops =
                                cur.stops.map { s ->
                                    if (s.id == update.id) {
                                        s.copy(visitedAtMs = if (update.visited == true) 999L else null)
                                    } else {
                                        s
                                    }
                                },
                        )
                }
            }

        CampRemoteServer(InetAddress.getLoopbackAddress(), bridge).use { server ->
            val badToken = get("http://127.0.0.1:${server.port}/wrongtoken/api/status")
            assertEquals(404, badToken.first)

            val html = get(server.url)
            assertEquals(200, html.first)
            assertTrue(html.second.contains("Goodmiles Cabin Remote"))

            val statusResp = get("${server.url}api/status")
            assertEquals(200, statusResp.first)
            val status = LenientJson.decodeFromString<CampRemoteStatus>(statusResp.second)
            assertEquals("Doi Inthanon", status.tonight?.spotName)
            assertEquals(86, status.goodmiles?.coolantC)
            assertEquals(76, status.devices.first().sunriseChargePercent)
            assertEquals(true, status.devices.first().fresh)
            assertEquals("SLEEP", status.mode)

            val chkResp = post("${server.url}api/checklist", """{"item":"Gas off"}""")
            assertEquals(200, chkResp.first)
            assertEquals(listOf("Gas off"), toggled)

            val linkResp = post("${server.url}api/link", """{"name":"North","url":"https://maps.google.com/north"}""")
            assertEquals(200, linkResp.first)
            assertEquals(listOf("North" to "https://maps.google.com/north"), links)

            val spotResp = post("${server.url}api/spot", """{"name":"River","latitude":18.8,"longitude":99.0}""")
            assertEquals(200, spotResp.first)
            assertEquals(1, imported.size)
            assertEquals("River", imported.first().name)

            val gpx = """<gpx><wpt lat="18.7" lon="98.9"><name>Hill</name></wpt></gpx>"""
            val gpxResp = post("${server.url}api/places", gpx)
            assertEquals(200, gpxResp.first)
            assertEquals(2, imported.size)

            val backupResp = get("${server.url}api/backup")
            assertEquals(200, backupResp.first)
            val restoreResp = post("${server.url}api/backup", backupResp.second)
            assertEquals(200, restoreResp.first)
            assertEquals(1, restored?.links?.size)

            val gmBackupResp = get("${server.url}api/goodmiles-backup")
            assertEquals(200, gmBackupResp.first)
            assertTrue(gmBackupResp.second.contains("Hyundai H-1"))

            val emptyTrip = get("${server.url}api/trip").second
            assertTrue(emptyTrip.contains("\"revision\":0"))
            assertTrue(emptyTrip.contains("\"stops\":[]"))

            val tripJson =
                LenientJson.encodeToString(
                    TripPlan(
                        title = "North Loop",
                        updatedAtMs = 100L,
                        stops = listOf(TripStop(id = 7L, name = "Pai Canyon", latitude = 19.308, longitude = 98.448)),
                    ),
                )
            assertEquals(200, post("${server.url}api/trip", tripJson).first)
            assertEquals(200, post("${server.url}api/trip/stop", """{"id":7,"visited":true}""").first)
            val tripResp = get("${server.url}api/trip")
            assertEquals(200, tripResp.first)
            val fetchedTrip = LenientJson.decodeFromString<TripPlan>(tripResp.second)
            assertEquals("North Loop", fetchedTrip.title)
            assertTrue(fetchedTrip.stops.first().isVisited)
            val capability = URI("${server.url}api/trip").toURL().openConnection() as HttpURLConnection
            assertEquals("2", capability.getHeaderField("X-Goodmiles-Trip-Sync"))
            capability.disconnect()
            assertEquals(412, post("${server.url}api/trip", tripJson, mapOf("X-Goodmiles-Trip-Sync" to "2")).first)
            val headers = mapOf("X-Goodmiles-Trip-Sync" to "2", "If-Match" to "\"${fetchedTrip.revision}\"")
            val synced = post("${server.url}api/trip", tripJson, headers)
            assertEquals(200, synced.first)
            assertEquals(fetchedTrip.revision + 1, LenientJson.decodeFromString<TripPlan>(synced.second).revision)
            assertEquals(412, post("${server.url}api/trip", tripJson, headers).first)
        }
    }

    @Test
    fun `supports explicit persistent token and falls back cleanly when preferred port is busy`() {
        val bridge =
            object : CampRemoteBridge {
                override fun status() = CampRemoteStatus(version = "2.4.0", timestampMs = 1L)

                override fun backupBytes() = ByteArray(0)

                override fun toggleChecklist(item: String) = Unit

                override fun addLink(
                    name: String,
                    url: String,
                ) = Unit

                override fun importPlaces(places: List<CampMapPlace>) = Unit

                override fun restoreBackup(backup: CampBackup) = Unit
            }
        val loopback = InetAddress.getLoopbackAddress()
        CampRemoteServer(
            address = loopback,
            bridge = bridge,
            explicitToken = "fixedtoken0123456789",
        ).use { first ->
            assertEquals("fixedtoken0123456789", first.token)
            val missingGm = get("${first.url}api/goodmiles-backup")
            assertEquals(404, missingGm.first)

            // Second server requesting first.port must fall back to an ephemeral port instead of crashing.
            CampRemoteServer(
                address = loopback,
                bridge = bridge,
                preferredPort = first.port,
                explicitToken = "secondtoken012345678",
            ).use { second ->
                assertTrue(second.port > 0 && second.port != first.port)
                assertEquals(200, get("${second.url}api/status").first)
            }
        }
    }

    @Test
    fun `encodes pairing url into valid qr matrix with finder patterns`() {
        val matrix = encodeQrMatrix("http://192.168.43.1:54321/0123456789abcdef0123/")
        assertTrue(matrix.size in 21..41)
        // Top-left 7x7 finder corners must be dark.
        assertTrue(matrix.get(0, 0))
        assertTrue(matrix.get(6, 0))
        assertTrue(matrix.get(0, 6))
        assertTrue(matrix.get(3, 3))
    }

    private fun get(url: String): Pair<Int, String> {
        val conn = (URI(url).toURL().openConnection() as HttpURLConnection)
        conn.connectTimeout = 3_000
        conn.readTimeout = 3_000
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.readText().orEmpty()
        conn.disconnect()
        return code to text
    }

    private fun post(
        url: String,
        body: String,
        headers: Map<String, String> = emptyMap(),
    ): Pair<Int, String> {
        val conn = (URI(url).toURL().openConnection() as HttpURLConnection)
        conn.requestMethod = "POST"
        headers.forEach { (name, value) -> conn.setRequestProperty(name, value) }
        conn.doOutput = true
        conn.connectTimeout = 3_000
        conn.readTimeout = 3_000
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.readText().orEmpty()
        conn.disconnect()
        return code to text
    }
}
