package io.github.seijikohara.femto.data.music.library

import android.util.Xml
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader

private const val CONTENT_DIRECTORY_SERVICE = "urn:schemas-upnp-org:service:ContentDirectory:"

/** Quote [text] for the inside of an XML element: folder ids come from the server and can hold any character. */
internal fun String.xmlEscaped(): String = replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

/**
 * Read a device description that was fetched from [location], or return null when it names no content directory. The
 * control address keeps [location]'s host and port, whatever the document says: that is the address that answered.
 */
internal fun parseServerOrNull(
    xml: String,
    location: HttpUrl,
): MusicServer? {
    var name: String? = null
    var id: String? = null
    var serviceType: String? = null
    var controlPath: String? = null
    xml.forEachElement { tag, text ->
        when (tag) {
            // The first of each names the device itself; embedded devices come later in the document.
            "friendlyName" -> name = name ?: text().trim()

            "UDN" -> id = id ?: text().trim()

            "serviceType" -> serviceType = text().trim()

            "controlURL" -> if (serviceType?.startsWith(CONTENT_DIRECTORY_SERVICE) == true) {
                controlPath = controlPath ?: text().trim()
            }
        }
    }
    val controlUrl = controlPath?.let(location::resolve)?.at(location) ?: return null
    return MusicServer(
        id = id?.takeIf { it.isNotEmpty() } ?: location.toString(),
        name = name?.takeIf { it.isNotEmpty() } ?: location.host,
        controlUrl = controlUrl,
    )
}

/**
 * Read a content directory's answer to Browse, or throw when it is not one. Every address in it is moved to the
 * [server]'s own host: a phone with several networks can name one the player cannot reach, and nothing in the list
 * can then point the player at another machine.
 */
internal fun parseBrowseAnswer(
    xml: String,
    server: HttpUrl,
): LibraryPage {
    var result: String? = null
    var returned: Int? = null
    var total: Int? = null
    xml.forEachElement { tag, text ->
        when (tag) {
            "Result" -> result = text()
            "NumberReturned" -> returned = text().trim().toIntOrNull()
            "TotalMatches" -> total = text().trim().toIntOrNull()
        }
    }
    val entries = parseEntries(requireNotNull(result) { "no Result in the answer" }, server)
    return LibraryPage(
        entries = entries,
        returned = returned ?: entries.size,
        // UPnP's zero beside entries means that the server did not count them.
        total = total?.takeIf { it > 0 },
    )
}

private fun parseEntries(
    didl: String,
    server: HttpUrl,
): List<LibraryEntry> {
    if (didl.isBlank()) return emptyList()
    val entries = mutableListOf<LibraryEntry>()
    val parser = didl.pullParser()
    while (parser.next() != XmlPullParser.END_DOCUMENT) {
        if (parser.eventType != XmlPullParser.START_TAG) continue
        when (parser.name) {
            "container" -> parser.readEntryFields().folderOrNull()?.let(entries::add)
            "item" -> parser.readEntryFields().trackOrNull(server)?.let(entries::add)
        }
    }
    return entries
}

private class EntryFields(
    val id: String?,
) {
    var title: String? = null
    var artist: String? = null
    var creator: String? = null
    var album: String? = null
    var artUrl: String? = null
    var thumbnail: String? = null
    var url: String? = null
    var mimeType: String? = null

    fun folderOrNull(): LibraryEntry.Folder? =
        id?.let { id -> LibraryEntry.Folder(id = id, title = title.orEmpty().folderTitle(id)) }

    fun trackOrNull(server: HttpUrl): LibraryEntry.Track? {
        val trackId = id ?: return null
        val trackUrl = url?.toHttpUrlOrNull()?.at(server) ?: return null
        val small = thumbnail?.let(server::resolve)?.at(server)?.toString()
        val full = artUrl?.let(server::resolve)?.at(server)?.toString()
        return LibraryEntry.Track(
            id = trackId,
            title = title.orBlankTo(trackId),
            artist = artist ?: creator,
            album = album,
            url = trackUrl.toString(),
            artUrl = small ?: full,
            fallbackArtUrl = full?.takeIf { small != null && it != small },
            mimeType = mimeType,
        )
    }
}

// Some servers put marks before a folder's name to sort it first ("** Recently Added"): they are not part of the name.
private fun String.folderTitle(id: String): String = trimStart('*', ' ').orBlankTo(id)

private fun String?.orBlankTo(fallback: String): String = this?.trim()?.takeIf { it.isNotEmpty() } ?: fallback

// Read the children of the container or item the parser stands on, and leave it on the matching end tag. The first
// audio resource is the original. MusicMate also advertises a small JPEG for the dashboard.
private fun XmlPullParser.readEntryFields(): EntryFields {
    val fields = EntryFields(getAttributeValue(null, "id"))
    val depth = depth
    while (!(next() == XmlPullParser.END_TAG && this.depth == depth)) {
        if (eventType == XmlPullParser.END_DOCUMENT) break
        if (eventType != XmlPullParser.START_TAG) continue
        when (name) {
            "title" -> {
                fields.title = textOrNull()
            }

            "artist" -> {
                fields.artist = fields.artist ?: textOrNull()
            }

            "creator" -> {
                fields.creator = textOrNull()
            }

            "album" -> {
                fields.album = textOrNull()
            }

            "albumArtURI" -> {
                val isThumbnail = (0 until attributeCount).any {
                    getAttributeName(it) == "profileID" && getAttributeValue(it) == "JPEG_TN"
                }
                val art = textOrNull()
                if (isThumbnail || art?.substringAfterLast('/')?.startsWith("tn_") == true) {
                    fields.thumbnail = fields.thumbnail ?: art
                } else {
                    fields.artUrl = fields.artUrl ?: art
                }
            }

            "res" -> {
                // protocolInfo is "http-get:*:audio/flac:DLNA.ORG_OP=01".
                val mimeType = getAttributeValue(null, "protocolInfo")?.split(':')?.getOrNull(2)
                val url = textOrNull()
                if (fields.url == null && mimeType?.startsWith("audio/", ignoreCase = true) == true) {
                    fields.url = url
                    fields.mimeType = mimeType
                }
            }
        }
    }
    return fields
}

private fun XmlPullParser.textOrNull(): String? = nextText().trim().takeIf { it.isNotEmpty() }

// This path and query on [server]'s host, with this port: one device serves its lists and its files on two ports.
private fun HttpUrl.at(server: HttpUrl): HttpUrl = newBuilder().scheme(server.scheme).host(server.host).build()

private inline fun String.forEachElement(visit: (tag: String, text: () -> String) -> Unit) {
    val parser = pullParser()
    while (parser.next() != XmlPullParser.END_DOCUMENT) {
        if (parser.eventType == XmlPullParser.START_TAG) visit(parser.name) { parser.nextText() }
    }
}

private fun String.pullParser(): XmlPullParser =
    Xml.newPullParser().apply {
        setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        setInput(StringReader(this@pullParser))
    }
