package io.github.seijikohara.femto.ui.camp

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.BatteryMedium
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.Compass
import com.composables.icons.lucide.Download
import com.composables.icons.lucide.FolderOpen
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MapPin
import com.composables.icons.lucide.MoonStar
import com.composables.icons.lucide.Pencil
import com.composables.icons.lucide.Smartphone
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.camp.CampBackup
import io.github.seijikohara.femto.data.camp.decodeCampBackup
import io.github.seijikohara.femto.data.camp.encodeCampBackup
import io.github.seijikohara.femto.data.camp.readPlacesFile
import io.github.seijikohara.femto.data.camp.toBackupSpot
import io.github.seijikohara.femto.data.copilot.TripPlanStore
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.weather.WeatherSnapshot
import io.github.seijikohara.femto.ui.camp.components.ButtonGrid
import io.github.seijikohara.femto.ui.camp.components.CampButton
import io.github.seijikohara.femto.ui.camp.components.CampDevices
import io.github.seijikohara.femto.ui.camp.components.CampEnergyDialog
import io.github.seijikohara.femto.ui.camp.components.CampLevelDialog
import io.github.seijikohara.femto.ui.camp.components.CampPlaces
import io.github.seijikohara.femto.ui.camp.components.CampSectionTitle
import io.github.seijikohara.femto.ui.camp.components.LeavingChecklist
import io.github.seijikohara.femto.ui.camp.components.NightClock
import io.github.seijikohara.femto.ui.camp.components.TonightCard
import io.github.seijikohara.femto.ui.camp.components.TripPlanDialog
import io.github.seijikohara.femto.ui.camp.components.formatStopDistance
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.common.MaximizePanel
import io.github.seijikohara.femto.ui.common.PageButtonsFrame
import io.github.seijikohara.femto.ui.common.PanelIconButton
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** How the camp panel writes its readings. */
internal data class CampFormats(
    val is24Hour: Boolean,
    val speedUnit: SpeedUnit,
    val temperatureUnit: TemperatureUnit,
)

/** What a tap on the camp panel asks of the dashboard. */
internal class CampLinks(
    val onNavigate: (target: PlaceTarget, label: String) -> Unit,
    val onOpenUrl: (String) -> Unit,
    val onOpenPlaces: () -> Unit,
    val onOpenWeather: () -> Unit,
)

/**
 * The camp panel, for a parked van: the coming night, the camping batteries and fridges, ways to find a place, the nearest saved camp spots and the
 * checklist to go through before leaving. The pencil turns on editing of the links and the checklist, and the moon
 * dims the screen to a night clock.
 */
@Composable
internal fun CampPanel(
    uiState: CampUiState,
    weather: WeatherSnapshot?,
    here: PlaceTarget.Point?,
    formats: CampFormats,
    links: CampLinks,
    onAction: (CampAction) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState = rememberHazeState(),
    glassConfig: GlassConfig = GlassConfig(),
    remoteRunning: Boolean = false,
    onOpenRemote: () -> Unit = {},
    nightClock: Boolean = false,
    onNightClockChange: (Boolean) -> Unit = {},
) {
    var energy by rememberSaveable { mutableStateOf(false) }
    var leveler by rememberSaveable { mutableStateOf(false) }
    var showTripDialog by rememberSaveable { mutableStateOf(false) }
    val tripPlan by TripPlanStore.plan.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val importPlaces =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                val imported =
                    withContext(Dispatchers.IO) {
                        runCatching {
                            context.contentResolver.openInputStream(uri)?.use(::readPlacesFile)
                        }.getOrNull()
                    }
                if (imported.isNullOrEmpty()) {
                    Toast.makeText(context, R.string.camp_import_failed, Toast.LENGTH_LONG).show()
                } else {
                    onAction(CampAction.ImportPlaces(imported))
                    Toast
                        .makeText(
                            context,
                            resources.getString(R.string.camp_import_places_done, "${imported.size}"),
                            Toast.LENGTH_LONG,
                        ).show()
                }
            }
        }
    val exportBackup =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            val backup =
                CampBackup(
                    links = uiState.links,
                    checklist = uiState.checklist,
                    devices = uiState.devices.added,
                    levelZero = uiState.levelZero,
                    spots = uiState.spots.map { it.toBackupSpot() },
                )
            scope.launch {
                val ok =
                    withContext(Dispatchers.IO) {
                        runCatching {
                            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                                out.write(encodeCampBackup(backup))
                            } != null
                        }.getOrDefault(false)
                    }
                Toast
                    .makeText(
                        context,
                        if (ok) R.string.camp_backup_exported else R.string.camp_backup_failed,
                        Toast.LENGTH_LONG,
                    ).show()
            }
        }
    val importBackup =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                val backup =
                    withContext(Dispatchers.IO) {
                        runCatching {
                            context.contentResolver.openInputStream(uri)?.use(::decodeCampBackup)
                        }.getOrNull()
                    }
                if (backup == null) {
                    Toast.makeText(context, R.string.camp_backup_failed, Toast.LENGTH_LONG).show()
                } else {
                    onAction(CampAction.RestoreBackup(backup))
                    Toast.makeText(context, R.string.camp_backup_imported, Toast.LENGTH_LONG).show()
                }
            }
        }
    if (energy) {
        CampEnergyDialog(uiState.devices.views, weather?.sunrise, formats, onClose = { energy = false })
    }
    if (nightClock) {
        NightClock(
            is24Hour = formats.is24Hour,
            devices = uiState.devices.views,
            temperatureUnit = formats.temperatureUnit,
            onClose = { onNightClockChange(false) },
        )
    }
    if (leveler) {
        CampLevelDialog(
            zero = uiState.levelZero,
            onSetZero = { onAction(CampAction.SetLevelZero(it)) },
            onDismiss = { leveler = false },
        )
    }
    val activeTrip = tripPlan?.takeIf { it.stops.isNotEmpty() }
    if (showTripDialog && activeTrip != null) {
        TripPlanDialog(
            plan = activeTrip,
            hereLat = here?.latitude,
            hereLon = here?.longitude,
            speedUnit = formats.speedUnit,
            is24Hour = formats.is24Hour,
            onNavigate = links.onNavigate,
            onDismiss = { showTripDialog = false },
        )
    }
    MaximizePanel(
        title = stringResource(R.string.nav_camp),
        onClose = onClose,
        actions = {
            PanelIconButton(
                icon = Lucide.Smartphone,
                description = stringResource(R.string.camp_remote_title),
                onClick = onOpenRemote,
            )
            PanelIconButton(
                icon = Lucide.Compass,
                description = stringResource(R.string.camp_level_title),
                onClick = { leveler = true },
            )
            PanelIconButton(
                icon = Lucide.MoonStar,
                description = stringResource(R.string.camp_night_clock),
                onClick = { onNightClockChange(true) },
            )
            PanelIconButton(
                icon = if (uiState.editing) Lucide.Check else Lucide.Pencil,
                description = stringResource(if (uiState.editing) R.string.edit_done else R.string.camp_edit),
                onClick = { onAction(CampAction.SetEditing(!uiState.editing)) },
            )
        },
        modifier = modifier,
        hazeState = hazeState,
        glassConfig = glassConfig,
    ) {
        val portrait = maxHeight > maxWidth
        val columns =
            when {
                portrait && maxWidth < TwoColumnMinWidth -> 1
                maxWidth < ThreeColumnMinWidth -> 2
                else -> 3
            }
        val scroll = rememberScrollState()
        val shownWeather = if (uiState.selectedWeatherSpotId != null) uiState.spotWeather else weather
        val stay: @Composable (Modifier) -> Unit = { part ->
            Column(modifier = part, verticalArrangement = Arrangement.spacedBy(FemtoDimens.GridGutter)) {
                Row(horizontalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap)) {
                    CampButton(
                        icon = Lucide.BatteryMedium,
                        label = stringResource(R.string.status_battery),
                        onClick = { energy = true },
                        modifier = Modifier.weight(1f),
                    )
                    CampButton(
                        icon = Lucide.MoonStar,
                        label = stringResource(R.string.camp_night_clock),
                        onClick = { onNightClockChange(true) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (remoteRunning) {
                    CampButton(
                        icon = Lucide.Smartphone,
                        label = stringResource(R.string.camp_remote_running_banner),
                        onClick = onOpenRemote,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (activeTrip != null) {
                    val next = activeTrip.nextStop
                    val dist = next?.let { formatStopDistance(it, here?.latitude, here?.longitude, formats.speedUnit) }
                    val progress =
                        stringResource(
                            R.string.trip_plan_progress,
                            "${activeTrip.visitedStops.size}",
                            "${activeTrip.stops.size}",
                        )
                    val detail =
                        if (next != null) {
                            listOfNotNull(
                                progress,
                                stringResource(R.string.trip_plan_next_stop, next.name),
                                dist,
                            ).joinToString(" · ")
                        } else {
                            "$progress · ${stringResource(R.string.trip_plan_all_visited)}"
                        }
                    CampButton(
                        icon = Lucide.MapPin,
                        label = activeTrip.title,
                        detail = detail,
                        onClick = { showTripDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                TonightCard(
                    weather = shownWeather,
                    formats = formats,
                    onOpenWeather = links.onOpenWeather,
                    spots = uiState.spots,
                    selectedSpotId = uiState.selectedWeatherSpotId,
                    loading = uiState.spotWeatherLoading,
                    onSelectSpot = { onAction(CampAction.SelectWeatherSpot(it)) },
                )
                CampDevices(
                    state = uiState.devices,
                    editing = uiState.editing,
                    columns = columns,
                    temperatureUnit = formats.temperatureUnit,
                    onAction = onAction,
                    sunrise = weather?.sunrise,
                    is24Hour = formats.is24Hour,
                )
                CampPlaces(
                    uiState = uiState,
                    here = here,
                    columns = columns,
                    speedUnit = formats.speedUnit,
                    links = links,
                    onAction = onAction,
                )
                if (uiState.editing) {
                    Column(verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap)) {
                        CampSectionTitle(text = stringResource(R.string.camp_data))
                        val openPicker: (() -> Unit) -> Unit = { launch ->
                            try {
                                launch()
                            } catch (_: ActivityNotFoundException) {
                                Toast.makeText(context, R.string.camp_no_file_picker, Toast.LENGTH_LONG).show()
                            }
                        }
                        ButtonGrid(
                            listOf(
                                { cell ->
                                    CampButton(
                                        icon = Lucide.FolderOpen,
                                        label = stringResource(R.string.camp_import_places),
                                        onClick = { openPicker { importPlaces.launch(arrayOf("*/*")) } },
                                        modifier = cell,
                                    )
                                },
                                { cell ->
                                    CampButton(
                                        icon = Lucide.Download,
                                        label = stringResource(R.string.camp_backup_export),
                                        onClick = {
                                            openPicker {
                                                exportBackup.launch("goodmiles-cabin-camp-${LocalDate.now()}.json")
                                            }
                                        },
                                        modifier = cell,
                                    )
                                },
                                { cell ->
                                    CampButton(
                                        icon = Lucide.FolderOpen,
                                        label = stringResource(R.string.camp_backup_import),
                                        onClick = {
                                            openPicker {
                                                importBackup.launch(arrayOf("application/json", "text/plain", "*/*"))
                                            }
                                        },
                                        modifier = cell,
                                    )
                                },
                            ),
                            columns,
                        )
                    }
                }
            }
        }
        val leave: @Composable (Modifier) -> Unit = { part ->
            LeavingChecklist(
                uiState = uiState,
                here = here,
                onAction = onAction,
                onReturnToDrive = onClose,
                modifier = part,
            )
        }
        PageButtonsFrame(scroll = scroll, modifier = Modifier.fillMaxSize()) {
            if (portrait) {
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(scroll),
                    verticalArrangement = Arrangement.spacedBy(FemtoDimens.ScreenPadding),
                ) {
                    stay(Modifier.fillMaxWidth())
                    leave(Modifier.fillMaxWidth())
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxSize().verticalScroll(scroll),
                    horizontalArrangement = Arrangement.spacedBy(FemtoDimens.ScreenPadding),
                ) {
                    stay(Modifier.weight(STAY_WEIGHT))
                    leave(Modifier.weight(1f))
                }
            }
        }
    }
}

// The places' columns of names beside the checklist's one.
private const val STAY_WEIGHT = 2.4f

// Where a cell still holds a name such as "Campsites near me" whole.
private val TwoColumnMinWidth = 500.dp
private val ThreeColumnMinWidth = 1100.dp
