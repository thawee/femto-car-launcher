package io.github.seijikohara.femto.ui.camp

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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MoonStar
import com.composables.icons.lucide.Pencil
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.data.weather.WeatherSnapshot
import io.github.seijikohara.femto.ui.camp.components.CampDevices
import io.github.seijikohara.femto.ui.camp.components.CampPlaces
import io.github.seijikohara.femto.ui.camp.components.LeavingChecklist
import io.github.seijikohara.femto.ui.camp.components.NightClock
import io.github.seijikohara.femto.ui.camp.components.TonightCard
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.common.MaximizePanel
import io.github.seijikohara.femto.ui.common.PageButtonsFrame
import io.github.seijikohara.femto.ui.common.PanelIconButton
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.theme.FemtoDimens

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
    val onOpenGoodmiles: () -> Unit,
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
) {
    var nightClock by rememberSaveable { mutableStateOf(false) }
    if (nightClock) NightClock(is24Hour = formats.is24Hour, onClose = { nightClock = false })
    MaximizePanel(
        title = stringResource(R.string.nav_camp),
        onClose = onClose,
        actions = {
            PanelIconButton(
                icon = Lucide.MoonStar,
                description = stringResource(R.string.camp_night_clock),
                onClick = { nightClock = true },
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
        val stay: @Composable (Modifier) -> Unit = { part ->
            Column(modifier = part, verticalArrangement = Arrangement.spacedBy(FemtoDimens.GridGutter)) {
                TonightCard(weather = weather, formats = formats, onOpenWeather = links.onOpenWeather)
                CampDevices(
                    state = uiState.devices,
                    editing = uiState.editing,
                    columns = columns,
                    temperatureUnit = formats.temperatureUnit,
                    onOpenGoodmiles = links.onOpenGoodmiles,
                    onAction = onAction,
                )
                CampPlaces(
                    uiState = uiState,
                    here = here,
                    columns = columns,
                    speedUnit = formats.speedUnit,
                    links = links,
                    onAction = onAction,
                )
            }
        }
        val leave: @Composable (Modifier) -> Unit = { part ->
            LeavingChecklist(uiState = uiState, here = here, onAction = onAction, modifier = part)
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
