package io.github.seijikohara.femto.data.camp

import io.github.seijikohara.femto.data.common.LenientJson
import io.github.seijikohara.femto.data.copilot.RemoteTripStopUpdate
import io.github.seijikohara.femto.data.copilot.TripPlan
import io.github.seijikohara.femto.data.location.isRealCoordinate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import kotlin.concurrent.thread

// Fresh and cleared trips must include the revision and an explicit empty stop list.
private val tripWireJson = Json(LenientJson) { encodeDefaults = true }

private const val MAX_REQUEST_HEAD_BYTES = 16 * 1024
private const val MAX_POST_BODY_BYTES = 2 * 1024 * 1024
private const val SOCKET_TIMEOUT_MS = 5_000
internal const val DEFAULT_CAMP_REMOTE_PORT = 51820

@Serializable
internal data class CampRemoteStatus(
    val app: String = "Goodmiles Cabin",
    val version: String,
    val timestampMs: Long,
    val goodmiles: RemoteGoodmiles? = null,
    val tonight: RemoteTonight? = null,
    val level: RemoteLevel? = null,
    val devices: List<RemoteDevice> = emptyList(),
    val checklist: List<RemoteChecklistItem> = emptyList(),
    val spotsCount: Int = 0,
    val parked: RemoteParked? = null,
    val trip: TripPlan? = null,
    /** The visible Cabin surface: DRIVE, CAMP, or SLEEP. */
    val mode: String? = null,
)

@Serializable
internal data class RemoteGoodmiles(
    val connection: String,
    val coolantC: Int? = null,
    val atfC: Int? = null,
    val rpm: Int? = null,
    val batteryV: Double? = null,
    val boostKpa: Int? = null,
    val rangeKm: Int? = null,
    val nextService: String? = null,
    val nextServiceOverdue: Boolean = false,
    val carName: String? = null,
    val dtcCodes: List<String> = emptyList(),
    val expiringPaper: String? = null,
    val continuousDriveMin: Int? = null,
    val breakDue: Boolean = false,
)

@Serializable
internal data class RemoteParked(
    val latitude: Double,
    val longitude: Double,
    val savedAtMs: Long,
    val label: String? = null,
)

@Serializable
internal data class RemoteTonight(
    val spotName: String,
    val lowC: Double,
    val rainMm: Double,
    val rainFrom: String? = null,
    val windMs: Double? = null,
    val sunrise: String? = null,
    val sunset: String? = null,
    val pm25UgM3: Double? = null,
)

@Serializable
internal data class RemoteLevel(
    val pitchDeg: Double,
    val rollDeg: Double,
    val isLevel: Boolean,
)

@Serializable
internal data class RemoteDevice(
    val address: String,
    val name: String,
    val kind: String,
    val headline: String? = null,
    val detail: String? = null,
    val warning: String? = null,
    val sunriseChargePercent: Int? = null,
    /** True only when a current reading is available; null supports older senders. */
    val fresh: Boolean? = null,
    val litresLeft: Double? = null,
)

@Serializable
internal data class RemoteChecklistItem(
    val item: String,
    val ticked: Boolean,
)

@Serializable
internal data class RemoteChecklistRequest(
    val item: String,
)

@Serializable
internal data class RemoteLinkRequest(
    val name: String = "",
    val url: String,
)

@Serializable
internal data class RemoteSpotRequest(
    val name: String,
    val latitude: Double,
    val longitude: Double,
)

@Serializable
internal data class RemoteActionReply(
    val ok: Boolean,
    val message: String,
    val count: Int = 0,
)

internal interface CampRemoteBridge {
    fun status(): CampRemoteStatus

    fun backupBytes(): ByteArray

    fun goodmilesBackupBytes(): ByteArray? = null

    fun tripPlan(): TripPlan? = null

    fun saveTripPlan(plan: TripPlan) = Unit

    fun compareAndSaveTripPlan(
        plan: TripPlan,
        expectedRevision: Long,
    ): TripPlan? =
        synchronized(this) {
            val current = tripPlan() ?: TripPlan()
            if (current.revision != expectedRevision) {
                null
            } else {
                saveTripPlan(plan.copy(revision = Math.addExact(current.revision, 1L)))
                tripPlan()
            }
        }

    fun updateTripStop(update: RemoteTripStopUpdate) = Unit

    fun toggleChecklist(item: String)

    fun addLink(
        name: String,
        url: String,
    )

    fun importPlaces(places: List<CampMapPlace>)

    fun restoreBackup(backup: CampBackup)

    fun applyGoodmilesEntries(entriesJson: String): String? = null
}

/**
 * Local-network HTTP server for monitoring and syncing Camp from a phone browser or the
 * Goodmiles Companion Android app. Runs while Phone Remote is enabled, listens
 * only on the chosen Wi-Fi/hotspot [address], and gates every endpoint behind a random session
 * [token] carried by the QR code.
 */
internal class CampRemoteServer(
    address: InetAddress,
    private val bridge: CampRemoteBridge,
    private val onClientSeen: () -> Unit = {},
    preferredPort: Int = 0,
    explicitToken: String? = null,
) : Closeable {
    val token: String =
        explicitToken?.takeIf { it.isNotBlank() }
            ?: ByteArray(10)
                .also { SecureRandom().nextBytes(it) }
                .joinToString("") { "%02x".format(it) }
    private val socket =
        if (preferredPort > 0) {
            try {
                ServerSocket(preferredPort, 16, address)
            } catch (_: IOException) {
                ServerSocket(0, 16, address)
            }
        } else {
            ServerSocket(0, 16, address)
        }
    private val phoneHealth = CompanionHealth()
    private val workers = Executors.newFixedThreadPool(4)

    val host: String = address.hostAddress.orEmpty()
    val port: Int = socket.localPort
    val url: String = "http://$host:$port/$token/"

    init {
        thread(name = "CampRemoteServer", isDaemon = true) {
            while (!socket.isClosed) {
                val client =
                    try {
                        socket.accept()
                    } catch (_: IOException) {
                        break
                    }
                try {
                    workers.execute {
                        client.use { conn ->
                            try {
                                handle(conn)
                            } catch (_: IOException) {
                                // Client disconnected mid-request.
                            }
                        }
                    }
                } catch (_: RejectedExecutionException) {
                    client.close()
                }
            }
        }
    }

    override fun close() {
        try {
            phoneHealth.close()
            socket.close()
        } catch (_: IOException) {
            // Already closed.
        }
        workers.shutdownNow()
    }

    private fun handle(client: Socket) {
        client.soTimeout = SOCKET_TIMEOUT_MS
        val input = client.getInputStream()
        val head = readRequestHead(input) ?: return
        val lines = head.split("\r\n")
        val first = lines.firstOrNull()?.split(' ') ?: return
        val method = first.getOrNull(0).orEmpty()
        val rawPath = first.getOrNull(1).orEmpty().substringBefore('?')
        val prefix = "/$token"
        if (rawPath != prefix && !rawPath.startsWith("$prefix/")) {
            client.send("404 Not Found", TEXT_PLAIN, "Not found".toByteArray())
            return
        }
        onClientSeen()
        val route = rawPath.removePrefix(prefix).ifEmpty { "/" }
        val contentLength =
            lines
                .drop(1)
                .firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }
                ?.substringAfter(':')
                ?.trim()
                ?.toIntOrNull()
                ?.coerceIn(0, MAX_POST_BODY_BYTES + 1)
                ?: 0
        when {
            method == "GET" && route == "/" -> {
                client.send("200 OK", TEXT_HTML, REMOTE_WEB_HTML.toByteArray(Charsets.UTF_8))
            }

            method == "GET" && route == "/api/status" -> {
                phoneHealth.receive(lines)
                val body = LenientJson.encodeToString(bridge.status()).toByteArray(Charsets.UTF_8)
                client.send("200 OK", APP_JSON, body, "X-Goodmiles-Trip-Sync: 2\r\n")
            }

            method == "GET" && route == "/api/trip" -> {
                val plan = bridge.tripPlan() ?: TripPlan()
                val body = tripWireJson.encodeToString(plan).toByteArray(Charsets.UTF_8)
                client.send("200 OK", APP_JSON, body, "X-Goodmiles-Trip-Sync: 2\r\nETag: \"${plan.revision}\"\r\n")
            }

            method == "POST" && route == "/api/trip" -> {
                val syncV2 = lines.any {
                    it.substringBefore(':').equals("X-Goodmiles-Trip-Sync", ignoreCase = true) &&
                        it.substringAfter(':').trim() == "2"
                }
                if (syncV2) {
                    val match = lines
                        .firstOrNull { it.startsWith("If-Match:", ignoreCase = true) }
                        ?.substringAfter(':')
                        ?.trim()
                    val expected = match
                        ?.takeIf { it.startsWith('"') && it.endsWith('"') }
                        ?.removeSurrounding("\"")
                        ?.toLongOrNull()
                        ?.takeIf { it >= 0 }
                    if (expected == null) {
                        sendJson(
                            client,
                            "412 Precondition Failed",
                            RemoteActionReply(false, "Read the current trip before syncing"),
                        )
                    } else {
                        handleTripSync(client, input, contentLength, expected)
                    }
                } else {
                    handleJsonPost(client, input, contentLength) { body ->
                        val plan = LenientJson.decodeFromString<TripPlan>(body)
                        bridge.saveTripPlan(plan)
                        RemoteActionReply(
                            ok = true,
                            message = "Synced ${plan.stops.size} trip stop(s)",
                            count = plan.stops.size,
                        )
                    }
                }
            }

            method == "POST" && route == "/api/trip/stop" -> {
                handleJsonPost(client, input, contentLength) { body ->
                    val req = LenientJson.decodeFromString<RemoteTripStopUpdate>(body)
                    bridge.updateTripStop(req)
                    RemoteActionReply(ok = true, message = "Trip stop updated")
                }
            }

            method == "GET" && route == "/api/backup" -> {
                client.send(
                    "200 OK",
                    APP_JSON,
                    bridge.backupBytes(),
                    "Content-Disposition: attachment; filename=\"goodmiles-cabin-camp-backup.json\"\r\n",
                )
            }

            method == "GET" && route == "/api/goodmiles-backup" -> {
                val bytes = bridge.goodmilesBackupBytes()
                if (bytes != null) {
                    client.send(
                        "200 OK",
                        APP_JSON,
                        bytes,
                        "Content-Disposition: attachment; filename=\"goodmiles-maintenance-backup.json\"\r\n",
                    )
                } else {
                    val err =
                        LenientJson
                            .encodeToString(
                                RemoteActionReply(
                                    ok = false,
                                    message = "Goodmiles backup unavailable — open Goodmiles once on the head unit",
                                ),
                            ).toByteArray(Charsets.UTF_8)
                    client.send("404 Not Found", APP_JSON, err)
                }
            }

            method == "POST" && route == "/api/goodmiles-entries" -> {
                handleJsonPost(client, input, contentLength) { body ->
                    val replyMsg =
                        requireNotNull(bridge.applyGoodmilesEntries(body)) {
                            "Goodmiles unavailable — update Goodmiles on the head unit"
                        }
                    RemoteActionReply(ok = true, message = replyMsg)
                }
            }

            method == "POST" && route == "/api/checklist" -> {
                handleJsonPost(client, input, contentLength) { body ->
                    val req = LenientJson.decodeFromString<RemoteChecklistRequest>(body)
                    require(req.item.isNotBlank()) { "Checklist item is blank" }
                    bridge.toggleChecklist(req.item)
                    RemoteActionReply(ok = true, message = "Updated")
                }
            }

            method == "POST" && route == "/api/link" -> {
                handleJsonPost(client, input, contentLength) { body ->
                    val req = LenientJson.decodeFromString<RemoteLinkRequest>(body)
                    val cleanUrl = requireNotNull(campLinkUrlOrNull(req.url)) { "URL must start with https://" }
                    bridge.addLink(req.name.trim(), cleanUrl)
                    RemoteActionReply(ok = true, message = "Link added")
                }
            }

            method == "POST" && route == "/api/spot" -> {
                handleJsonPost(client, input, contentLength) { body ->
                    val req = LenientJson.decodeFromString<RemoteSpotRequest>(body)
                    require(req.name.isNotBlank() && isRealCoordinate(req.latitude, req.longitude)) {
                        "Invalid spot name or coordinates"
                    }
                    bridge.importPlaces(listOf(CampMapPlace(req.name.trim(), req.latitude, req.longitude)))
                    RemoteActionReply(ok = true, message = "Spot added", count = 1)
                }
            }

            method == "POST" && route == "/api/places" -> {
                handleRawPost(client, input, contentLength) { bytes ->
                    val places = readPlacesFile(ByteArrayInputStream(bytes))
                    require(places.isNotEmpty()) { "No GPX/KML waypoints found" }
                    bridge.importPlaces(places)
                    RemoteActionReply(ok = true, message = "Imported ${places.size} places", count = places.size)
                }
            }

            method == "POST" && route == "/api/backup" -> {
                handleRawPost(client, input, contentLength) { bytes ->
                    val backup = decodeCampBackup(ByteArrayInputStream(bytes))
                    bridge.restoreBackup(backup)
                    RemoteActionReply(ok = true, message = "Backup restored")
                }
            }

            else -> {
                client.send("404 Not Found", TEXT_PLAIN, "Not found".toByteArray())
            }
        }
    }

    private fun handleTripSync(
        client: Socket,
        input: InputStream,
        length: Int,
        expected: Long,
    ) {
        if (length <= 0 || length > MAX_POST_BODY_BYTES) {
            sendJson(client, "400 Bad Request", RemoteActionReply(false, "Invalid request size"))
            return
        }
        val incoming = runCatching {
            val bytes = requireNotNull(readExact(input, length)) { "Incomplete body" }
            LenientJson.decodeFromString<TripPlan>(bytes.toString(Charsets.UTF_8))
        }.getOrElse {
            sendJson(client, "400 Bad Request", RemoteActionReply(false, "Invalid trip"))
            return
        }
        val saved = runCatching { bridge.compareAndSaveTripPlan(incoming, expected) }.getOrElse {
            sendJson(client, "500 Internal Server Error", RemoteActionReply(false, "Could not save trip"))
            return
        }
        if (saved == null) {
            sendJson(
                client,
                "412 Precondition Failed",
                RemoteActionReply(false, "Trip changed; read it again before syncing"),
            )
        } else {
            client.send(
                "200 OK",
                APP_JSON,
                tripWireJson.encodeToString(saved).toByteArray(Charsets.UTF_8),
                "X-Goodmiles-Trip-Sync: 2\r\nETag: \"${saved.revision}\"\r\n",
            )
        }
    }

    private fun handleJsonPost(
        client: Socket,
        input: InputStream,
        length: Int,
        block: (String) -> RemoteActionReply,
    ) = handleRawPost(client, input, length) { bytes -> block(bytes.toString(Charsets.UTF_8)) }

    private fun handleRawPost(
        client: Socket,
        input: InputStream,
        length: Int,
        block: (ByteArray) -> RemoteActionReply,
    ) {
        if (length <= 0 || length > MAX_POST_BODY_BYTES) {
            sendJson(client, "400 Bad Request", RemoteActionReply(ok = false, message = "Invalid request size"))
            return
        }
        val bytes = readExact(input, length)
        if (bytes == null) {
            sendJson(client, "400 Bad Request", RemoteActionReply(ok = false, message = "Incomplete body"))
            return
        }
        val reply =
            runCatching { block(bytes) }.getOrElse { error ->
                sendJson(
                    client,
                    "400 Bad Request",
                    RemoteActionReply(ok = false, message = error.message ?: "Invalid payload"),
                )
                return
            }
        sendJson(client, "200 OK", reply)
    }

    private fun sendJson(
        client: Socket,
        status: String,
        reply: RemoteActionReply,
    ) {
        client.send(status, APP_JSON, LenientJson.encodeToString(reply).toByteArray(Charsets.UTF_8))
    }

    private fun Socket.send(
        status: String,
        type: String,
        body: ByteArray,
        extraHeaders: String = "",
    ) = getOutputStream().run {
        write(
            (
                "HTTP/1.1 $status\r\n" +
                    "Content-Type: $type\r\n" +
                    "Content-Length: ${body.size}\r\n" +
                    "Cache-Control: no-store\r\n" +
                    "Referrer-Policy: no-referrer\r\n" +
                    "X-Content-Type-Options: nosniff\r\n" +
                    "Connection: close\r\n" +
                    extraHeaders +
                    "\r\n"
            ).toByteArray(Charsets.UTF_8),
        )
        write(body)
        flush()
    }

    private companion object {
        const val TEXT_PLAIN = "text/plain; charset=utf-8"
        const val TEXT_HTML = "text/html; charset=utf-8"
        const val APP_JSON = "application/json; charset=utf-8"
    }
}

private fun readRequestHead(input: InputStream): String? {
    val sb = StringBuilder()
    while (!sb.endsWith("\r\n\r\n")) {
        val c = input.read()
        if (c < 0 || sb.length >= MAX_REQUEST_HEAD_BYTES) return null
        sb.append(c.toChar())
    }
    return sb.toString()
}

private fun readExact(
    input: InputStream,
    length: Int,
): ByteArray? {
    val out = ByteArray(length)
    var offset = 0
    while (offset < length) {
        val n = input.read(out, offset, length - offset)
        if (n < 0) return null
        offset += n
    }
    return out
}

/** Local Wi-Fi / hotspot IPv4 address reachable by a phone beside the head unit, skipping cellular/VPN. */
internal fun localWifiAddressOrNull(): InetAddress? =
    runCatching {
        NetworkInterface
            .getNetworkInterfaces()
            .asSequence()
            .filter { iface ->
                iface.isUp &&
                    !iface.isLoopback &&
                    !iface.isPointToPoint &&
                    DISTANT_INTERFACES.none { iface.name.startsWith(it) }
            }.sortedBy { !it.name.startsWith("wlan") }
            .flatMap { it.inetAddresses.asSequence() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
    }.getOrNull()

private val DISTANT_INTERFACES =
    listOf("rmnet", "r_rmnet", "ccmni", "radio", "pdp", "ppp", "wwan", "v4-", "tun", "dummy")

private const val REMOTE_WEB_HTML = """<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
<title>Goodmiles Cabin Remote</title>
<style>
:root{color-scheme:dark;--bg:#0b1220;--card:#141e33;--line:#243454;--ink:#eef3fb;--soft:#9eb0c9;--blue:#3b82f6;--ok:#22c55e;--warn:#f59e0b;--err:#ef4444}
*{box-sizing:border-box}body{margin:0;background:var(--bg);color:var(--ink);font:16px/1.45 system-ui,-apple-system,sans-serif;padding:16px;max-width:680px;margin-inline:auto}
h1{font-size:22px;margin:0 0 4px}h2{font-size:15px;text-transform:uppercase;letter-spacing:.08em;color:var(--soft);margin:0 0 10px}
.sub{color:var(--soft);font-size:14px;margin-bottom:14px}.card{background:var(--card);border:1px solid var(--line);border-radius:14px;padding:14px 16px;margin-bottom:12px}
.grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(130px,1fr));gap:10px}
.metric b{display:block;font-size:22px}.metric span{font-size:13px;color:var(--soft)}
.dev{display:flex;justify-content:space-between;align-items:center;padding:10px 0;border-top:1px solid var(--line)}.dev:first-of-type{border-top:0;padding-top:0}
.warn{color:var(--warn)}.err{color:var(--err)}.ok{color:var(--ok)}
.chk{display:flex;align-items:center;gap:10px;padding:8px 0;cursor:pointer;border-top:1px solid var(--line)}.chk:first-of-type{border-top:0}
.chk input{width:22px;height:22px;accent-color:var(--blue)}
input[type=text],input[type=url]{width:100%;padding:10px 12px;border-radius:10px;border:1px solid var(--line);background:var(--bg);color:var(--ink);font-size:15px;margin-bottom:8px}
button,a.btn{display:inline-block;padding:11px 16px;border-radius:10px;border:0;background:var(--blue);color:#fff;font:600 15px system-ui;text-decoration:none;cursor:pointer;margin:4px 6px 4px 0}
button.sec,a.sec{background:#1f2e4d;border:1px solid var(--line)}
.lvl{display:flex;align-items:center;gap:18px}svg{flex:none}
#msg{font-size:14px;color:var(--ok);min-height:20px;margin-top:6px}
</style></head><body>
<h1>Goodmiles Cabin Remote</h1>
<div class="sub" id="conn">Connecting to head unit…</div>
<div id="obd"></div>
<div id="trip"></div>
<div id="parked"></div>
<div id="lvl"></div>
<div id="tonight"></div>
<div id="devs"></div>
<div id="chk"></div>
<div class="card">
  <h2>Send to Van &amp; Backup</h2>
  <input id="lname" type="text" placeholder="Camp link or spot label (optional)">
  <input id="lurl" type="url" placeholder="https://maps.app.goo.gl/... or Google My Maps URL">
  <button onclick="sendLink()">Add link to Camp</button>
  <a class="btn sec" href="api/backup">Download Camp backup</a>
  <a class="btn sec" href="api/goodmiles-backup">Download Goodmiles van backup</a>
  <div style="margin-top:10px">
    <label style="font-size:14px;color:var(--soft)">Upload GPX / KML spots or Camp backup JSON:</label><br>
    <input id="up" type="file" accept=".gpx,.kml,.json" style="margin-top:6px;color:var(--soft)">
    <button class="sec" onclick="uploadFile()">Upload to Van</button>
  </div>
  <div id="msg"></div>
</div>
<script>
const esc=s=>String(s??'').replace(/[&<>"]/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c]));
async function poll(){
  try{
    const r=await fetch('api/status',{cache:'no-store'});
    if(!r.ok)throw new Error(r.status);
    const d=await r.json();
    document.getElementById('conn').textContent='Connected · '+d.app+' '+d.version+' · '+d.spotsCount+' saved camp spots';
    document.getElementById('obd').innerHTML=d.goodmiles?'<div class="card"><h2>'+esc(d.goodmiles.carName||'Goodmiles OBD')+'</h2><div class="grid"><div class="metric"><b>'+esc(d.goodmiles.connection)+'</b><span>Connection</span></div>'+(d.goodmiles.coolantC!=null?'<div class="metric"><b>'+d.goodmiles.coolantC+'°C</b><span>Coolant</span></div>':'')+(d.goodmiles.rpm!=null?'<div class="metric"><b>'+d.goodmiles.rpm+'</b><span>RPM</span></div>':'')+(d.goodmiles.batteryV!=null?'<div class="metric"><b>'+d.goodmiles.batteryV.toFixed(1)+' V</b><span>Battery</span></div>':'')+(d.goodmiles.boostKpa!=null?'<div class="metric"><b>'+d.goodmiles.boostKpa+' kPa</b><span>Boost</span></div>':'')+(d.goodmiles.rangeKm!=null?'<div class="metric"><b>~'+d.goodmiles.rangeKm+' km</b><span>Est. Range</span></div>':'')+'</div>'+(d.goodmiles.nextService?'<div class="sub" style="margin:8px 0 0">'+(d.goodmiles.nextServiceOverdue?'<span class="warn">Service: ':'Service: ')+esc(d.goodmiles.nextService)+(d.goodmiles.nextServiceOverdue?'</span>':'')+'</div>':'')+(d.goodmiles.dtcCodes&&d.goodmiles.dtcCodes.length?'<div class="err" style="font-size:14px;margin-top:6px">DTCs: '+esc(d.goodmiles.dtcCodes.join(', '))+'</div>':'')+'</div>':'';
    document.getElementById('trip').innerHTML=(d.trip&&d.trip.stops&&d.trip.stops.length)?(()=>{const vis=d.trip.stops.filter(s=>s.visitedAtMs!=null).length;return '<div class="card"><h2>'+esc(d.trip.title||'Road Trip')+' · '+vis+'/'+d.trip.stops.length+' visited</h2>'+d.trip.stops.map((s,idx)=>'<label class="chk"><input type="checkbox" '+(s.visitedAtMs!=null?'checked':'')+' onchange="toggleTripStop('+s.id+',this.checked)"><span><b>#'+(idx+1)+' '+esc(s.name)+'</b>'+(s.dayLabel?' · '+esc(s.dayLabel):'')+(s.visitedAtMs!=null?' <span class="ok">(Visited)</span>':s.skipped?' <span class="warn">(Skipped)</span>':'')+'</span></label>').join('')+'</div>'})():'';
    document.getElementById('parked').innerHTML=d.parked?'<div class="card"><h2>Parked Van Pin</h2><div class="sub" style="margin:0 0 8px">'+esc(d.parked.label||(d.parked.latitude.toFixed(5)+', '+d.parked.longitude.toFixed(5)))+'</div><a class="btn" href="https://maps.google.com/?q='+d.parked.latitude+','+d.parked.longitude+'" target="_blank">Walk Back to Van</a></div>':'';
    document.getElementById('lvl').innerHTML=d.level?(()=>{const x=Math.max(-36,Math.min(36,d.level.rollDeg*3.6)),y=Math.max(-36,Math.min(36,d.level.pitchDeg*3.6)),c=d.level.isLevel?'#22c55e':'#f59e0b';return '<div class="card"><h2>Van Leveler</h2><div class="lvl"><svg width="96" height="96" viewBox="-50 -50 100 100"><circle r="44" fill="none" stroke="#31466d" stroke-width="2"/><circle r="12" fill="none" stroke="#31466d" stroke-width="1.5"/><line x1="-44" y1="0" x2="44" y2="0" stroke="#243454"/><line x1="0" y1="-44" x2="0" y2="44" stroke="#243454"/><circle cx="'+x.toFixed(1)+'" cy="'+y.toFixed(1)+'" r="9" fill="'+c+'"/></svg><div class="grid" style="flex:1"><div class="metric"><b>'+d.level.pitchDeg.toFixed(1)+'°</b><span>Pitch</span></div><div class="metric"><b>'+d.level.rollDeg.toFixed(1)+'°</b><span>Roll</span></div><div class="metric"><b class="'+(d.level.isLevel?'ok':'warn')+'">'+(d.level.isLevel?'Level':'Adjust')+'</b><span>Status</span></div></div></div></div>'})():'';
    document.getElementById('tonight').innerHTML=d.tonight?'<div class="card"><h2>Tonight · '+esc(d.tonight.spotName)+'</h2><div class="grid"><div class="metric"><b>'+Math.round(d.tonight.lowC)+'°</b><span>Lowest</span></div><div class="metric"><b>'+(d.tonight.rainMm>0?d.tonight.rainMm.toFixed(1)+' mm':'Dry')+'</b><span>'+(d.tonight.rainFrom?'Rain '+esc(d.tonight.rainFrom):'Rain')+'</span></div>'+(d.tonight.sunrise?'<div class="metric"><b>'+esc(d.tonight.sunrise)+'</b><span>Sunrise</span></div>':'')+(d.tonight.pm25UgM3!=null?'<div class="metric"><b class="'+(d.tonight.pm25UgM3>35?'err':'')+'">'+Math.round(d.tonight.pm25UgM3)+' µg/m³</b><span>PM2.5</span></div>':'')+'</div></div>':'';
    document.getElementById('devs').innerHTML=d.devices.length?'<div class="card"><h2>Camp Devices</h2>'+d.devices.map(v=>'<div class="dev"><div><b>'+esc(v.name)+'</b><div class="sub" style="margin:0">'+esc(v.fresh===false?'Waiting for sensor':v.detail||'')+(v.sunriseChargePercent!=null?' · ~'+v.sunriseChargePercent+'% at sunrise':'')+'</div>'+(v.warning?'<div class="err" style="font-size:13px">'+esc(v.warning)+'</div>':'')+'</div><b class="'+(v.warning?'err':'')+'" style="font-size:22px">'+esc(v.fresh===false?'--':v.headline||'--')+'</b></div>').join('')+'</div>':'';
    document.getElementById('chk').innerHTML=d.checklist.length?'<div class="card"><h2>Before Leaving</h2>'+d.checklist.map(c=>'<label class="chk"><input type="checkbox" '+(c.ticked?'checked':'')+' onchange=\'toggleChk('+JSON.stringify(c.item)+')\'><span>'+esc(c.item)+'</span></label>').join('')+'</div>':'';
  }catch(e){document.getElementById('conn').textContent='Disconnected — enable Phone Remote on head unit';}
}
async function toggleChk(item){await fetch('api/checklist',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({item})});poll();}
async function toggleTripStop(id,visited){await fetch('api/trip/stop',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({id,visited})});poll();}
async function sendLink(){const name=document.getElementById('lname').value,url=document.getElementById('lurl').value;const r=await fetch('api/link',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({name,url})});const j=await r.json();document.getElementById('msg').textContent=j.message;if(j.ok){document.getElementById('lname').value='';document.getElementById('lurl').value='';poll();}}
async function uploadFile(){const f=document.getElementById('up').files[0];if(!f)return;const ep=f.name.toLowerCase().endsWith('.json')?'api/backup':'api/places';const r=await fetch(ep,{method:'POST',body:await f.arrayBuffer()});const j=await r.json();document.getElementById('msg').textContent=j.message;poll();}
poll();setInterval(poll,1000);
</script></body></html>"""
