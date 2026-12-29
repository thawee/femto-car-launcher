package io.github.seijikohara.femto.data.camp

import android.util.Xml
import io.github.seijikohara.femto.data.location.isRealCoordinate
import io.github.seijikohara.femto.data.places.capPlaceName
import kotlinx.serialization.Serializable
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.InputStream

/** The places of one Google My Maps map, as last read. */
@Serializable
internal data class CampMap(
    val name: String,
    val places: List<CampMapPlace>,
    val readAtMs: Long,
)

@Serializable
internal data class CampMapPlace(
    val name: String,
    val latitude: Double,
    val longitude: Double,
)

/** More than any one person's map of camps holds, and few enough to sort by distance on a head unit. */
internal const val MAX_CAMP_MAP_PLACES = 5_000

private val MyMapsLink = Regex("""^https://(?:www\.)?google\.[a-z.]+/maps/d/\S*?[?&]mid=([A-Za-z0-9_.-]{10,80})""")

/**
 * Return the id of the Google My Maps map [url] opens, or null for any other link. A saved list of Google Maps has no
 * such id: Google offers no way to read another person's list.
 */
internal fun campMapIdOrNull(url: String): String? = MyMapsLink.find(url)?.groupValues?.get(1)

/**
 * Read a map's name and its places from [input], a KML document. Lines and areas are left out, and so is a place that
 * My Maps knows by address only, which its KML gives no position for. Throws [XmlPullParserException] for input that
 * is not a whole KML document.
 */
internal fun readCampMap(
    input: InputStream,
    readAtMs: Long,
): CampMap {
    val parser = Xml.newPullParser().apply { setInput(input, null) }
    parser.nextTag()
    parser.require(XmlPullParser.START_TAG, null, "kml")
    // The elements around the parser's position, which tell a map's name from a place's and a point from a line.
    val path = ArrayDeque<String>()
    val places = mutableListOf<CampMapPlace>()
    var mapName = ""
    var placeName = ""
    var coordinates = ""
    var point: Pair<Double, Double>? = null
    while (parser.next() != XmlPullParser.END_DOCUMENT) {
        when (parser.eventType) {
            XmlPullParser.START_TAG -> {
                path.addLast(parser.name)
                if (parser.name == PLACEMARK) {
                    placeName = ""
                    point = null
                } else if (path.takeLast(2) == listOf("Point", "coordinates")) {
                    coordinates = ""
                }
            }

            XmlPullParser.TEXT -> {
                when (path.takeLast(2)) {
                    listOf("Document", "name") -> mapName += parser.text
                    listOf(PLACEMARK, "name") -> placeName += parser.text
                    listOf("Point", "coordinates") -> coordinates += parser.text
                }
            }

            XmlPullParser.END_TAG -> {
                if (path.takeLast(2) == listOf("Point", "coordinates")) {
                    point = point ?: pointOrNull(coordinates)
                    coordinates = ""
                }
                path.removeLastOrNull()
                val (latitude, longitude) = point.takeIf { parser.name == PLACEMARK } ?: continue
                if (places.size < MAX_CAMP_MAP_PLACES) {
                    places += CampMapPlace(capPlaceName(placeName.trim()), latitude, longitude)
                }
            }
        }
    }
    return CampMap(capPlaceName(mapName.trim()), places, readAtMs)
}

private const val PLACEMARK = "Placemark"
private const val WAYPOINT = "wpt"

/**
 * Read places from either a KML (`<kml>`) or GPX (`<gpx>`) file, such as one exported from a maps app or copied onto
 * a USB stick. Throws [XmlPullParserException] for any other XML or truncated file.
 */
internal fun readPlacesFile(input: InputStream): List<CampMapPlace> {
    val parser = Xml.newPullParser().apply { setInput(input, null) }
    parser.nextTag()
    return when (parser.name) {
        "kml" -> readKmlPlaces(parser)
        "gpx" -> readGpxPlaces(parser)
        else -> throw XmlPullParserException("Expected <kml> or <gpx>, got <${parser.name}>")
    }
}

private fun readKmlPlaces(parser: XmlPullParser): List<CampMapPlace> {
    val path = ArrayDeque<String>()
    val places = mutableListOf<CampMapPlace>()
    var placeName = ""
    var coordinates = ""
    var point: Pair<Double, Double>? = null
    while (parser.next() != XmlPullParser.END_DOCUMENT) {
        when (parser.eventType) {
            XmlPullParser.START_TAG -> {
                path.addLast(parser.name)
                if (parser.name == PLACEMARK) {
                    placeName = ""
                    point = null
                } else if (path.takeLast(2) == listOf("Point", "coordinates")) {
                    coordinates = ""
                }
            }

            XmlPullParser.TEXT -> {
                when (path.takeLast(2)) {
                    listOf(PLACEMARK, "name") -> placeName += parser.text
                    listOf("Point", "coordinates") -> coordinates += parser.text
                }
            }

            XmlPullParser.END_TAG -> {
                if (path.takeLast(2) == listOf("Point", "coordinates")) {
                    point = point ?: pointOrNull(coordinates)
                    coordinates = ""
                }
                path.removeLastOrNull()
                val (latitude, longitude) = point.takeIf { parser.name == PLACEMARK } ?: continue
                if (places.size < MAX_CAMP_MAP_PLACES) {
                    places += CampMapPlace(capPlaceName(placeName.trim()), latitude, longitude)
                }
            }
        }
    }
    return places
}

private fun readGpxPlaces(parser: XmlPullParser): List<CampMapPlace> {
    val path = ArrayDeque<String>()
    val places = mutableListOf<CampMapPlace>()
    var point: Pair<Double, Double>? = null
    var placeName = ""
    while (parser.next() != XmlPullParser.END_DOCUMENT) {
        when (parser.eventType) {
            XmlPullParser.START_TAG -> {
                path.addLast(parser.name)
                if (parser.name == WAYPOINT) {
                    placeName = ""
                    val lat = parser.getAttributeValue(null, "lat")?.toDoubleOrNull()
                    val lon = parser.getAttributeValue(null, "lon")?.toDoubleOrNull()
                    point =
                        if (lat != null && lon != null && isRealCoordinate(lat, lon)) {
                            lat to lon
                        } else {
                            null
                        }
                }
            }

            XmlPullParser.TEXT -> {
                if (path.takeLast(2) == listOf(WAYPOINT, "name")) placeName += parser.text
            }

            XmlPullParser.END_TAG -> {
                path.removeLastOrNull()
                val (latitude, longitude) = point.takeIf { parser.name == WAYPOINT } ?: continue
                if (places.size < MAX_CAMP_MAP_PLACES) {
                    places += CampMapPlace(capPlaceName(placeName.trim()), latitude, longitude)
                }
            }
        }
    }
    return places
}

// KML writes the longitude first, with an optional height after the latitude.
private fun pointOrNull(text: String): Pair<Double, Double>? =
    text
        .trim()
        .split(',')
        .mapNotNull { it.trim().toDoubleOrNull() }
        .takeIf { it.size >= 2 }
        ?.let { (longitude, latitude) -> latitude to longitude }
        ?.takeIf { (latitude, longitude) -> isRealCoordinate(latitude, longitude) }
