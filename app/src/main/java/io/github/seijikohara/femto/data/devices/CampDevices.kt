package io.github.seijikohara.femto.data.devices

import android.bluetooth.BluetoothManager
import android.content.Context
import android.os.SystemClock
import android.util.Log
import io.github.seijikohara.femto.data.camp.CampPreferences
import io.github.seijikohara.femto.data.common.ProcessSingleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "CampDevices"
private const val TICK_MS = 2_000L

// Android slows down a search that runs for half an hour, and one that Bluetooth being off has ended stays silent.
private const val LISTEN_MS = 5 * 60_000L
private const val LISTEN_AGAIN_MS = 10_000L

/** Where the added devices are kept. */
internal interface CampDeviceStore {
    val devices: Flow<List<CampDevice>>

    /** Store [device], in place of the one with its address if there is one. */
    suspend fun saveDevice(device: CampDevice)

    suspend fun deleteDevice(address: String)
}

/** The camping devices as the panel uses them. */
internal interface CampDeviceSource : CampDeviceStore {
    val views: StateFlow<List<CampDeviceView>>

    /** Whether the devices are left alone for now, so that a phone app can connect to them. */
    val paused: StateFlow<Boolean>

    fun setPaused(paused: Boolean)

    fun searchProblemOrNull(): DeviceProblem?

    fun nearby(): Flow<List<NearbyDevice>>

    /** Return what the device is, or null for one this app does not read. */
    suspend fun identify(address: String): CampDeviceKind?
}

/**
 * Reads the added devices for the life of the process, so a warning also comes while another app is in
 * front. Without any device it does nothing.
 */
internal class CampDevices(
    private val store: CampDeviceStore,
    private val connect: (address: String, pick: (List<GattServiceInfo>) -> SerialPort?) -> DeviceLink,
    private val listen: (addresses: Set<String>) -> Flow<SensorReport>,
    private val search: () -> Flow<List<NearbyDevice>>,
    private val searchProblem: () -> DeviceProblem?,
    private val onWarnings: (warned: List<CampDeviceView>, started: Boolean) -> Unit,
    private val scope: CoroutineScope,
    private val now: () -> Long,
) : CampDeviceSource,
    CampDeviceStore by store {
    private val tracks = MutableStateFlow(emptyMap<String, DeviceTrack>())
    private val pausedUntilMs = MutableStateFlow<Long?>(null)
    private val _views = MutableStateFlow(emptyList<CampDeviceView>())
    private val _paused = MutableStateFlow(false)
    override val views: StateFlow<List<CampDeviceView>> = _views.asStateFlow()
    override val paused: StateFlow<Boolean> = _paused.asStateFlow()

    private val kinds: Flow<Map<String, CampDeviceKind>> =
        store.devices.map { devices -> devices.associate { it.address to it.kind } }.distinctUntilChanged()

    init {
        scope.launch { follow() }
        scope.launch { listenToSensors() }
        scope.launch { watch() }
    }

    // A new name or limit does not disturb the connections.
    private suspend fun follow() =
        combine(
            kinds.map { all -> all.filterValues { it != CampDeviceKind.SENSOR } }.distinctUntilChanged(),
            paused,
            ::Pair,
        ).collectLatest { (devices, paused) ->
            if (paused || devices.isEmpty()) return@collectLatest
            DeviceMonitor(
                devices = devices,
                connect = { address, kind -> connect(address, kind::portOrNull) },
                received = { address, reply -> change(address) { received(reply, now()) } },
                failed = { address, problem ->
                    // The address stays out of the log, which the user may pass on.
                    Log.i(TAG, "device ${devices.keys.indexOf(address) + 1}: $problem")
                    change(address) { failed(problem) }
                },
            ).run()
        }

    // A pause leaves this running, since listening keeps no sensor from its own app.
    private suspend fun listenToSensors() =
        kinds
            .map { all -> all.filterValues { it == CampDeviceKind.SENSOR }.keys }
            .distinctUntilChanged()
            .collectLatest { sensors ->
                while (sensors.isNotEmpty()) {
                    try {
                        withTimeoutOrNull(LISTEN_MS) {
                            listen(sensors).collect { (address, reading) ->
                                change(address) {
                                    if (reading == null) failed(DeviceProblem.ENCRYPTED) else received(reading, now())
                                }
                            }
                        }
                    } catch (e: DeviceException) {
                        Log.i(TAG, "sensors: ${e.problem}")
                        sensors.forEach { change(it) { failed(e.problem) } }
                    }
                    delay(LISTEN_AGAIN_MS)
                }
            }

    private fun change(
        address: String,
        by: DeviceTrack.() -> DeviceTrack,
    ) = tracks.update { it + (address to (it[address] ?: DeviceTrack()).by()) }

    private suspend fun watch() {
        var warnedBefore = emptyMap<String?, Any?>()
        combine(store.devices, paused, ::Pair).collectLatest { (devices, paused) ->
            while (true) {
                val nowMs = now()
                if (pausedUntilMs.value?.let { nowMs >= it } == true) setPaused(false)
                tracks.update { all -> all.filterKeys { address -> devices.any { it.address == address } } }
                devices.forEach { change(it.address) { watched(it, nowMs) } }
                _views.value =
                    devices.map {
                        (tracks.value[it.address] ?: DeviceTrack()).view(
                            it,
                            paused && it.kind != CampDeviceKind.SENSOR,
                            nowMs,
                        )
                    }
                val warned = _views.value.filter { it.hasWarning }
                val warnings = warned.associate { it.address to it.warningLabelOrNull() }
                if (warnings != warnedBefore) {
                    onWarnings(warned, warnings.any { (address, label) -> warnedBefore[address] != label })
                    warnedBefore = warnings
                }
                if (devices.isEmpty()) return@collectLatest
                delay(TICK_MS)
            }
        }
    }

    override fun setPaused(paused: Boolean) {
        pausedUntilMs.value = if (paused) now() + PAUSE_MS else null
        _paused.value = paused
    }

    override fun searchProblemOrNull(): DeviceProblem? = searchProblem()

    override fun nearby(): Flow<List<NearbyDevice>> = search()

    override suspend fun identify(address: String): CampDeviceKind? = identify { pick -> connect(address, pick) }

    companion object {
        /** Not kept across a restart, so a forgotten pause cannot silence the warnings for long. */
        const val PAUSE_MS = 15 * 60_000L

        /** Stands in for the Bluetooth link of an address in the debug build, which has a simulator to talk to. */
        @Volatile
        var simulated: ((address: String) -> DeviceLink?)? = null

        /** Stands in for the broadcasts of sensors in the debug build. */
        @Volatile
        var simulatedReports: Flow<SensorReport>? = null

        val shared =
            ProcessSingleton { app ->
                CampDevices(
                    store = CampPreferences(app),
                    connect = { address, pick -> simulated?.invoke(address) ?: app.gattLink(address, pick) },
                    listen = { simulatedReports ?: app.sensorReports(it) },
                    search = app::nearbyDevices,
                    searchProblem = app::deviceSearchProblemOrNull,
                    onWarnings = app::notifyCampWarnings,
                    // One at a time: the readings, the ticks and the pause change the same state.
                    scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1)),
                    now = SystemClock::elapsedRealtime,
                )
            }
    }
}

private fun Context.gattLink(
    address: String,
    pick: (List<GattServiceInfo>) -> SerialPort?,
): DeviceLink {
    val adapter = getSystemService(BluetoothManager::class.java)?.adapter
    if (adapter?.isEnabled != true) throw DeviceException(DeviceProblem.BLUETOOTH_OFF)
    return GattLink(this, adapter.getRemoteDevice(address), pick)
}
