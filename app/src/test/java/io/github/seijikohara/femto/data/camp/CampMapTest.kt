package io.github.seijikohara.femto.data.camp

import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.xmlpull.v1.XmlPullParserException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

internal const val CAMPS_KML =
    """<?xml version="1.0" encoding="UTF-8"?>
<kml xmlns="http://www.opengis.net/kml/2.2">
  <Document>
    <name>Van camps</name>
    <Style id="icon"><IconStyle><scale>1.1</scale></IconStyle></Style>
    <Folder>
      <name>North</name>
      <Placemark>
        <name><![CDATA[ลานกางเต็นท์ & น้ำ]]></name>
        <description><![CDATA[By the river<br>free]]></description>
        <Point>
          <coordinates>
            98.9817,18.7883,0
          </coordinates>
        </Point>
      </Placemark>
      <Placemark><name>By address</name><address>1 Camp Road</address></Placemark>
      <Placemark>
        <name>A road</name>
        <LineString><coordinates>98.1,18.1,0 98.2,18.2,0</coordinates></LineString>
      </Placemark>
      <Placemark><name>Nowhere</name><Point><coordinates>200,95</coordinates></Point></Placemark>
      <Placemark><Point><coordinates>99.0,19.0</coordinates></Point></Placemark>
    </Folder>
  </Document>
</kml>"""

@RunWith(RobolectricTestRunner::class)
class CampMapTest {
    @Test
    fun `a map gives its name and its places with a position`() =
        assertEquals(
            CampMap(
                name = "Van camps",
                places =
                    listOf(
                        CampMapPlace("ลานกางเต็นท์ & น้ำ", latitude = 18.7883, longitude = 98.9817),
                        CampMapPlace("", latitude = 19.0, longitude = 99.0),
                    ),
                readAtMs = 7,
            ),
            readCampMap(CAMPS_KML.byteInputStream(), readAtMs = 7),
        )

    @Test
    fun `coordinates split across XML text events still parse`() {
        val kml =
            """<?xml version="1.0" encoding="UTF-8"?>
            <kml xmlns="http://www.opengis.net/kml/2.2">
              <Document>
                <name>Split</name>
                <Placemark>
                  <name>Camp</name>
                  <Point><coordinates>98.98<!-- split -->17,18.7883,0</coordinates></Point>
                </Placemark>
              </Document>
            </kml>"""
        assertEquals(
            CampMap(
                name = "Split",
                places = listOf(CampMapPlace("Camp", latitude = 18.7883, longitude = 98.9817)),
                readAtMs = 9,
            ),
            readCampMap(kml.byteInputStream(), readAtMs = 9),
        )
    }

    @Test
    fun `readPlacesFile reads GPX waypoints and KML placemarks`() {
        val gpx =
            """<?xml version="1.0" encoding="UTF-8"?>
            <gpx version="1.1">
              <wpt lat="18.7883" lon="98.9817"><name>Chiang Mai Camp</name></wpt>
              <wpt lat="999" lon="98.0"><name>Bad</name></wpt>
            </gpx>"""
        assertEquals(
            listOf(CampMapPlace("Chiang Mai Camp", latitude = 18.7883, longitude = 98.9817)),
            readPlacesFile(gpx.byteInputStream()),
        )
        assertEquals(2, readPlacesFile(CAMPS_KML.byteInputStream()).size)
    }

    @Test
    fun `a sign-in page or a cut file is no map`() {
        listOf("<html><body>Sign in</body></html>", CAMPS_KML.dropLast(200)).forEach { body ->
            assertFailsWith<XmlPullParserException> { readCampMap(body.byteInputStream(), readAtMs = 7) }
        }
    }

    @Test
    fun `only a My Maps link names a map`() {
        listOf(
            "https://www.google.com/maps/d/viewer?mid=1jyj0dAarOk0NwmbD5wc&usp=sharing",
            "https://www.google.com/maps/d/u/0/edit?hl=th&mid=1jyj0dAarOk0NwmbD5wc",
            "https://google.co.th/maps/d/embed?mid=1jyj0dAarOk0NwmbD5wc",
        ).forEach { assertEquals("1jyj0dAarOk0NwmbD5wc", campMapIdOrNull(it), it) }
        listOf(
            "https://maps.app.goo.gl/abc",
            "https://example.com/maps/d/viewer?mid=1jyj0dAarOk0NwmbD5wc",
            "https://www.google.com/maps/d/viewer?mid=../../../etc",
        ).forEach { assertNull(campMapIdOrNull(it), it) }
    }
}
