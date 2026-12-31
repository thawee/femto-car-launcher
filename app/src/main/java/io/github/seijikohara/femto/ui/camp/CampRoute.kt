package io.github.seijikohara.femto.ui.camp

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import io.github.seijikohara.femto.data.copilot.CoPilotStore
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.weather.WeatherSnapshot
import io.github.seijikohara.femto.ui.camp.components.CampRemoteDialog
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.theme.Motion

/** Keeps Phone Remote alive across dashboard panels; Camp itself is visible only while parked. */
@Composable
internal fun CampRoute(
    weather: WeatherSnapshot?,
    here: PlaceTarget.Point?,
    formats: CampFormats,
    links: CampLinks,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState = rememberHazeState(),
    glassConfig: GlassConfig = GlassConfig(),
    visible: Boolean = true,
) {
    val viewModel: CampViewModel = viewModel(factory = CampViewModelFactory)
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by CoPilotStore.settings.collectAsStateWithLifecycle()
    var showRemoteQr by rememberSaveable { mutableStateOf(false) }
    var nightClock by rememberSaveable { mutableStateOf(false) }
    // Ticks are checked again once a position is known and on every return to Camp.
    LaunchedEffect(visible, here != null) {
        if (visible) viewModel.onAction(CampAction.Opened(here))
        if (!visible) {
            showRemoteQr = false
            nightClock = false
        }
    }
    if (settings.keepPhoneRemoteOn) {
        CampRemoteDialog(
            uiState = uiState,
            weather = weather,
            here = here,
            formats = formats,
            onAction = viewModel::onAction,
            showDialog = showRemoteQr && visible,
            mode = cabinMode(visible, nightClock),
            onDismiss = { showRemoteQr = false },
            onStopRemote = {
                showRemoteQr = false
                CoPilotStore.update { it.copy(keepPhoneRemoteOn = false) }
            },
        )
    }
    Motion.Presence(visible = visible, modifier = modifier) {
        CampPanel(
            uiState = uiState,
            weather = weather,
            here = here,
            formats = formats,
            links = links,
            onAction = viewModel::onAction,
            onClose = onClose,
            hazeState = hazeState,
            glassConfig = glassConfig,
            remoteRunning = settings.keepPhoneRemoteOn,
            nightClock = nightClock,
            onNightClockChange = { nightClock = it },
            onOpenRemote = {
                CoPilotStore.update { it.copy(keepPhoneRemoteOn = true) }
                showRemoteQr = true
            },
        )
    }
}

/** Mode describes the visible surface, independently of engine or ignition state. */
internal fun cabinMode(
    campVisible: Boolean,
    nightClock: Boolean,
): String =
    when {
        !campVisible -> "DRIVE"
        nightClock -> "SLEEP"
        else -> "CAMP"
    }
