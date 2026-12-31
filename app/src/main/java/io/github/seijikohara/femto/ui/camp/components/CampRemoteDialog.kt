package io.github.seijikohara.femto.ui.camp.components

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkRequest
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.seijikohara.femto.BuildConfig
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.camp.CampBackup
import io.github.seijikohara.femto.data.camp.CampMapPlace
import io.github.seijikohara.femto.data.camp.CampRemoteBridge
import io.github.seijikohara.femto.data.camp.CampRemoteServer
import io.github.seijikohara.femto.data.camp.CampRemoteStatus
import io.github.seijikohara.femto.data.camp.DEFAULT_CAMP_REMOTE_PORT
import io.github.seijikohara.femto.data.camp.QrMatrix
import io.github.seijikohara.femto.data.camp.RemoteChecklistItem
import io.github.seijikohara.femto.data.camp.RemoteDevice
import io.github.seijikohara.femto.data.camp.RemoteGoodmiles
import io.github.seijikohara.femto.data.camp.RemoteLevel
import io.github.seijikohara.femto.data.camp.RemoteParked
import io.github.seijikohara.femto.data.camp.RemoteTonight
import io.github.seijikohara.femto.data.camp.encodeCampBackup
import io.github.seijikohara.femto.data.camp.encodeQrMatrix
import io.github.seijikohara.femto.data.camp.localWifiAddressOrNull
import io.github.seijikohara.femto.data.camp.toBackupSpot
import io.github.seijikohara.femto.data.copilot.CoPilotStore
import io.github.seijikohara.femto.data.copilot.RemoteTripStopUpdate
import io.github.seijikohara.femto.data.copilot.TripPlan
import io.github.seijikohara.femto.data.copilot.TripPlanStore
import io.github.seijikohara.femto.data.copilot.TripProgressTracker
import io.github.seijikohara.femto.data.devices.CampBattery
import io.github.seijikohara.femto.data.devices.CampDeviceState
import io.github.seijikohara.femto.data.devices.CampDeviceView
import io.github.seijikohara.femto.data.devices.CampFridge
import io.github.seijikohara.femto.data.devices.CampGreyTank
import io.github.seijikohara.femto.data.devices.CampSensor
import io.github.seijikohara.femto.data.devices.CampWater
import io.github.seijikohara.femto.data.devices.CampWaterWarning
import io.github.seijikohara.femto.data.goodmiles.GoodmilesRepository
import io.github.seijikohara.femto.data.goodmiles.GoodmilesSnapshot
import io.github.seijikohara.femto.data.goodmiles.applyGoodmilesCompanionEntries
import io.github.seijikohara.femto.data.goodmiles.readGoodmilesMaintenanceBackup
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.weather.WeatherSnapshot
import io.github.seijikohara.femto.ui.camp.CampAction
import io.github.seijikohara.femto.ui.camp.CampFormats
import io.github.seijikohara.femto.ui.camp.CampUiState
import io.github.seijikohara.femto.ui.camp.tonightOrNull
import io.github.seijikohara.femto.ui.common.DialogButton
import io.github.seijikohara.femto.ui.common.DialogFullscreenEffect
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.locale.degreesLabel
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

private const val NSD_SERVICE_TYPE = "_goodmiles-cabin._tcp."
private const val NSD_SERVICE_NAME = "GoodmilesCabin"
private const val LEVEL_OK_DEG = 1.5
private const val QR_QUIET_MODULES = 2

/**
 * Hosts a local-Wi-Fi remote monitor & sync server while Phone Remote is enabled, optionally
 * showing the pairing QR dialog and advertising `_goodmiles-cabin._tcp.` over mDNS/NSD so a phone
 * browser or Goodmiles Companion stays connected even when the QR dialog is closed or Night Clock opens.
 */
@Composable
internal fun CampRemoteDialog(
    uiState: CampUiState,
    weather: WeatherSnapshot?,
    here: PlaceTarget.Point?,
    formats: CampFormats,
    onAction: (CampAction) -> Unit,
    onDismiss: () -> Unit,
    showDialog: Boolean = true,
    onStopRemote: () -> Unit = onDismiss,
    mode: String = "CAMP",
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val defaultChecklist =
        remember(resources) {
            listOf(
                resources.getString(R.string.camp_check_roof),
                resources.getString(R.string.camp_check_gas),
                resources.getString(R.string.camp_check_step),
                resources.getString(R.string.camp_check_power),
                resources.getString(R.string.camp_check_outside),
            )
        }
    val hereLabel = stringResource(R.string.camp_weather_here)
    val levelRef = remember { AtomicReference<RemoteLevel?>(null) }
    val goodmilesRef = remember { AtomicReference<GoodmilesSnapshot?>(null) }
    var clientConnected by remember { mutableStateOf(false) }
    var tokenVersion by remember { mutableIntStateOf(0) }
    var server by remember { mutableStateOf<CampRemoteServer?>(null) }
    val address by remember(context) { remoteWifiAddresses(context) }.collectAsStateWithLifecycle(initialValue = null)

    val latestMode by rememberUpdatedState(mode)
    val latestState by rememberUpdatedState(uiState)
    val latestWeather by rememberUpdatedState(weather)
    val latestHere by rememberUpdatedState(here)
    val latestFormats by rememberUpdatedState(formats)
    val latestAction by rememberUpdatedState(onAction)

    LaunchedEffect(context) {
        val repo = GoodmilesRepository(context.contentResolver, isInstalled = { false })
        repo.snapshots.collect { goodmilesRef.set(it) }
    }

    DisposableEffect(context) {
        val sensorManager = context.getSystemService(SensorManager::class.java)
        val sensor =
            sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
                ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (sensorManager == null || sensor == null) return@DisposableEffect onDispose {}
        var smoothed: Pair<Double, Double>? = null
        val listener =
            object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    if (event.values.size < 3) return
                    val next = tiltDegrees(event.values[0], event.values[1], event.values[2])
                    val prev = smoothed
                    val cur =
                        if (prev == null) {
                            next
                        } else {
                            (prev.first * 0.8 + next.first * 0.2) to (prev.second * 0.8 + next.second * 0.2)
                        }
                    smoothed = cur
                    val adj = adjustedTilt(cur, latestState.levelZero)
                    levelRef.set(
                        RemoteLevel(
                            pitchDeg = adj.first,
                            rollDeg = adj.second,
                            isLevel = abs(adj.first) <= LEVEL_OK_DEG && abs(adj.second) <= LEVEL_OK_DEG,
                        ),
                    )
                }

                override fun onAccuracyChanged(
                    sensor: Sensor?,
                    accuracy: Int,
                ) = Unit
            }
        sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sensorManager.unregisterListener(listener) }
    }

    DisposableEffect(tokenVersion, context, address) {
        val bindAddress = address
        val bridge =
            object : CampRemoteBridge {
                override fun status(): CampRemoteStatus =
                    buildRemoteStatus(
                        uiState = latestState,
                        weather = latestWeather,
                        formats = latestFormats,
                        defaultChecklist = defaultChecklist,
                        hereLabel = hereLabel,
                        level = levelRef.get(),
                        goodmiles = goodmilesRef.get(),
                        mode = latestMode,
                    )

                override fun backupBytes(): ByteArray {
                    val s = latestState
                    return encodeCampBackup(
                        CampBackup(
                            links = s.links,
                            checklist = s.checklist,
                            devices = s.devices.added,
                            levelZero = s.levelZero,
                            spots = s.spots.map { it.toBackupSpot() },
                        ),
                    )
                }

                override fun goodmilesBackupBytes(): ByteArray? =
                    readGoodmilesMaintenanceBackup(context.contentResolver)

                override fun applyGoodmilesEntries(entriesJson: String): String? =
                    applyGoodmilesCompanionEntries(context.contentResolver, entriesJson)

                override fun tripPlan(): TripPlan? = TripPlanStore.plan.value

                override fun saveTripPlan(plan: TripPlan) {
                    val merged = TripProgressTracker.mergeIncomingPlan(TripPlanStore.plan.value, plan)
                    mainHandler.post {
                        if (merged.stops.isEmpty()) TripPlanStore.save(null) else TripPlanStore.save(merged)
                    }
                }

                override fun updateTripStop(update: RemoteTripStopUpdate) {
                    mainHandler.post {
                        TripPlanStore.updateStop(
                            stopId = update.id,
                            visited = update.visited,
                            skipped = update.skipped,
                        )
                    }
                }

                override fun toggleChecklist(item: String) {
                    mainHandler.post { latestAction(CampAction.Tick(item, latestHere)) }
                }

                override fun addLink(
                    name: String,
                    url: String,
                ) {
                    mainHandler.post { latestAction(CampAction.SaveLink(id = null, name = name, url = url)) }
                }

                override fun importPlaces(places: List<CampMapPlace>) {
                    mainHandler.post { latestAction(CampAction.ImportPlaces(places)) }
                }

                override fun restoreBackup(backup: CampBackup) {
                    mainHandler.post { latestAction(CampAction.RestoreBackup(backup)) }
                }
            }
        val srv =
            if (bindAddress != null) {
                runCatching {
                    CampRemoteServer(
                        address = bindAddress,
                        bridge = bridge,
                        onClientSeen = { mainHandler.post { clientConnected = true } },
                        preferredPort = DEFAULT_CAMP_REMOTE_PORT,
                        explicitToken = CoPilotStore.remoteToken(),
                    )
                }.getOrNull()
            } else {
                null
            }
        server = srv
        val nsd = if (srv != null) context.getSystemService(NsdManager::class.java) else null
        val listener =
            object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(info: NsdServiceInfo) = Unit

                override fun onRegistrationFailed(
                    info: NsdServiceInfo,
                    errorCode: Int,
                ) = Unit

                override fun onServiceUnregistered(info: NsdServiceInfo) = Unit

                override fun onUnregistrationFailed(
                    info: NsdServiceInfo,
                    errorCode: Int,
                ) = Unit
            }
        var registered = false
        if (srv != null && nsd != null) {
            val info =
                NsdServiceInfo().apply {
                    serviceName = NSD_SERVICE_NAME
                    serviceType = NSD_SERVICE_TYPE
                    port = srv.port
                    setAttribute("token", srv.token)
                    setAttribute("ver", BuildConfig.VERSION_NAME)
                }
            registered =
                runCatching {
                    nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
                    true
                }.getOrDefault(false)
        }
        onDispose {
            if (registered) {
                try {
                    nsd?.unregisterService(listener)
                } catch (_: IllegalArgumentException) {
                    // Already unregistered.
                }
            }
            srv?.close()
            server = null
        }
    }

    val activeServer = server
    val qr =
        remember(activeServer?.url) {
            activeServer?.url?.let { runCatching { encodeQrMatrix(it) }.getOrNull() }
        }

    if (!showDialog) return

    AlertDialog(
        onDismissRequest = if (activeServer != null) onDismiss else onStopRemote,
        title = { Text(stringResource(R.string.camp_remote_title)) },
        text = {
            DialogFullscreenEffect()
            if (activeServer == null) {
                Text(
                    text = stringResource(R.string.camp_remote_no_wifi),
                    style = MaterialTheme.typography.bodyLarge,
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(FemtoDimens.ScreenPadding),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    qr?.let { matrix ->
                        QrCodeCanvas(
                            matrix = matrix,
                            modifier =
                                Modifier
                                    .size(180.dp)
                                    .clip(MaterialTheme.shapes.medium)
                                    .background(Color.White)
                                    .padding(8.dp),
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
                    ) {
                        Text(
                            text = stringResource(R.string.camp_remote_hint),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = activeServer.url,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (clientConnected) {
                            Text(
                                text = stringResource(R.string.camp_remote_active),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        },
        dismissButton = {
            if (activeServer != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DialogButton(
                        label = stringResource(R.string.camp_remote_reset_key),
                        onClick = {
                            CoPilotStore.resetRemoteToken()
                            clientConnected = false
                            tokenVersion++
                        },
                    )
                    DialogButton(
                        label = stringResource(R.string.camp_remote_stop),
                        onClick = onStopRemote,
                    )
                }
            }
        },
        confirmButton = {
            DialogButton(
                label =
                    stringResource(
                        if (activeServer != null) R.string.camp_remote_keep_running else R.string.settings_cancel,
                    ),
                onClick = if (activeServer != null) onDismiss else onStopRemote,
            )
        },
    )
}

@Composable
private fun QrCodeCanvas(
    matrix: QrMatrix,
    modifier: Modifier = Modifier,
) = Canvas(modifier = modifier) {
    val total = matrix.size + QR_QUIET_MODULES * 2
    val cell = minOf(size.width, size.height) / total
    val offsetX = (size.width - cell * total) / 2f
    val offsetY = (size.height - cell * total) / 2f
    for (y in 0 until matrix.size) {
        for (x in 0 until matrix.size) {
            if (matrix.get(x, y)) {
                drawRect(
                    color = Color.Black,
                    topLeft = Offset(offsetX + (x + QR_QUIET_MODULES) * cell, offsetY + (y + QR_QUIET_MODULES) * cell),
                    size = Size(cell + 0.5f, cell + 0.5f),
                )
            }
        }
    }
}

private val ISO_TIME = DateTimeFormatter.ofPattern("HH:mm")

/** Rebind when Wi-Fi becomes available or its address changes, including after a cold start. */
private fun remoteWifiAddresses(context: Context) =
    callbackFlow {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(Unit)
            }

            override fun onLost(network: Network) {
                trySend(Unit)
            }

            override fun onLinkPropertiesChanged(
                network: Network,
                linkProperties: LinkProperties,
            ) {
                trySend(Unit)
            }
        }
        connectivity?.registerNetworkCallback(NetworkRequest.Builder().build(), callback)
        trySend(Unit)
        awaitClose { connectivity?.unregisterNetworkCallback(callback) }
    }.map { withContext(Dispatchers.IO) { localWifiAddressOrNull() } }.distinctUntilChanged()

private fun buildRemoteStatus(
    uiState: CampUiState,
    weather: WeatherSnapshot?,
    formats: CampFormats,
    defaultChecklist: List<String>,
    hereLabel: String,
    level: RemoteLevel?,
    goodmiles: GoodmilesSnapshot?,
    mode: String,
): CampRemoteStatus {
    val shownWeather = if (uiState.selectedWeatherSpotId != null) uiState.spotWeather else weather
    val spotName =
        uiState.selectedWeatherSpotId
            ?.let { id -> uiState.spots.firstOrNull { it.id == id }?.title }
            ?: hereLabel
    val tonight =
        shownWeather?.let { snap ->
            tonightOrNull(snap.hourly)?.let { t ->
                RemoteTonight(
                    spotName = spotName,
                    lowC = t.lowC,
                    rainMm = t.rainMm,
                    rainFrom = t.rainFrom?.format(ISO_TIME),
                    windMs = t.windMs,
                    sunrise = snap.sunrise?.format(ISO_TIME),
                    sunset = snap.sunset?.format(ISO_TIME),
                    pm25UgM3 = snap.pm25UgM3,
                )
            }
        }
    val items = uiState.checklist ?: defaultChecklist
    val now = LocalTime.now()
    return CampRemoteStatus(
        version = BuildConfig.VERSION_NAME,
        timestampMs = System.currentTimeMillis(),
        mode = mode,
        goodmiles =
            goodmiles?.let {
                RemoteGoodmiles(
                    connection = it.connection.name.lowercase(),
                    coolantC = it.coolantC,
                    atfC = it.atfC,
                    rpm = it.rpm,
                    batteryV = it.batteryV,
                    boostKpa = it.boostKpa,
                    rangeKm = it.rangeKm,
                    nextService = it.nextService,
                    nextServiceOverdue = it.nextServiceOverdue,
                    carName = it.carName,
                    dtcCodes = it.dtcCodes,
                    expiringPaper = it.expiringPaper,
                    continuousDriveMin = it.continuousDriveMin,
                    breakDue = it.breakDue,
                )
            },
        tonight = tonight,
        level = level,
        devices = uiState.devices.views.map { it.toRemoteDevice(formats.temperatureUnit, weather?.sunrise, now) },
        checklist = items.map { RemoteChecklistItem(item = it, ticked = it in uiState.ticked) },
        spotsCount = uiState.spots.size,
        parked =
            CoPilotStore.parked.value?.let { p ->
                RemoteParked(
                    latitude = p.latitude,
                    longitude = p.longitude,
                    savedAtMs = p.savedAtMs,
                    label = p.label,
                )
            },
        trip = TripPlanStore.plan.value,
    )
}

internal fun CampDeviceView.toRemoteDevice(
    unit: TemperatureUnit,
    sunrise: LocalTime?,
    now: LocalTime,
): RemoteDevice {
    val fresh =
        state == CampDeviceState.CONNECTED &&
            when (this) {
                is CampBattery -> chargePercent != null || voltageMillivolts != null
                is CampFridge -> reading != null
                is CampSensor -> reading != null
                is CampWater -> litres != null || percent != null
                is CampGreyTank -> full != null
            }
    val kind =
        when (this) {
            is CampBattery -> if (metered) "METERED_BATTERY" else "BATTERY"
            is CampFridge -> "FRIDGE"
            is CampSensor -> "SENSOR"
            is CampWater -> "WATER"
            is CampGreyTank -> "GREY_TANK"
        }
    val detail =
        when (this) {
            is CampBattery -> {
                listOfNotNull(
                    powerTextOrNull(),
                    voltageMillivolts?.let { voltsText(it / 1000.0) },
                    temperatureC?.let { unit.degreesLabel(it) },
                ).joinToString(" · ")
            }

            is CampFridge -> {
                listOfNotNull(
                    reading?.let { "Set ${unit.degreesLabel(it.targetC)}" },
                    reading?.let { voltsText(it.volts) },
                ).joinToString(" · ")
            }

            is CampSensor -> {
                listOfNotNull(
                    reading?.humidityPercent?.let { "Humidity $it%" },
                    reading?.batteryPercent?.let { "Battery $it%" },
                ).joinToString(" · ")
            }

            is CampWater -> {
                litresTextOrNull().orEmpty()
            }

            is CampGreyTank -> {
                when (full) {
                    true -> "Nearly full"
                    false -> "OK"
                    null -> ""
                }
            }
        }.ifEmpty { null }
    val warningText =
        if (hasWarning) {
            when (this) {
                is CampBattery -> "Battery warning"
                is CampFridge -> "Fridge warning"
                is CampSensor -> "Temperature alert"
                is CampWater -> "Water tank alert"
                is CampGreyTank -> "Grey tank nearly full"
            }
        } else {
            null
        }
    val sunrisePct = (this as? CampBattery)?.let { sunriseChargeOrNull(it, sunrise, now) }
    return RemoteDevice(
        address = address ?: name,
        name = name,
        kind = kind,
        headline = (if (this is CampGreyTank) detail else headline(unit)).takeIf { fresh },
        detail = detail.takeIf { fresh },
        warning = warningText.takeIf { fresh },
        sunriseChargePercent = sunrisePct.takeIf { fresh },
        fresh = fresh,
        litresLeft = (this as? CampWater)
            ?.takeUnless {
                it.warning == CampWaterWarning.PROBLEM
            }?.litres
            ?.takeIf { fresh },
    )
}
