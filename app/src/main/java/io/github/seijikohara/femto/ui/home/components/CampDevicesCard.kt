package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.TriangleAlert
import dev.chrisbanes.haze.HazeState
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.devices.CampBattery
import io.github.seijikohara.femto.data.devices.CampBroadcastView
import io.github.seijikohara.femto.data.devices.CampDeviceView
import io.github.seijikohara.femto.data.devices.CampFridge
import io.github.seijikohara.femto.data.devices.CampGreyTank
import io.github.seijikohara.femto.data.devices.CampSensor
import io.github.seijikohara.femto.data.devices.CampWater
import io.github.seijikohara.femto.data.devices.warningLabelOrNull
import io.github.seijikohara.femto.ui.camp.components.fillTextOrNull
import io.github.seijikohara.femto.ui.camp.components.headline
import io.github.seijikohara.femto.ui.camp.components.humidityTextOrNull
import io.github.seijikohara.femto.ui.camp.components.icon
import io.github.seijikohara.femto.ui.camp.components.litresTextOrNull
import io.github.seijikohara.femto.ui.camp.components.powerTextOrNull
import io.github.seijikohara.femto.ui.camp.components.stateLabelOrNull
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.common.GlassSurface
import io.github.seijikohara.femto.ui.common.expandOnClick
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.locale.bidiIsolated
import io.github.seijikohara.femto.ui.locale.contentDirection
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoIcon

// More lines would push the weather card out on a 720 dp high screen.
private const val MOST_DEVICES = 4

/**
 * One line for each camping device, those with a warning first when not all fit. Sensors and fresh water without
 * one share the last line, and a grey tank without one gives way first. A tap opens Camp.
 */
@Composable
internal fun CampDevicesCard(
    devices: List<CampDeviceView>,
    temperatureUnit: TemperatureUnit,
    onOpen: () -> Unit,
    hazeState: HazeState,
    glassConfig: GlassConfig,
    modifier: Modifier = Modifier,
) = GlassSurface(hazeState = hazeState, glassConfig = glassConfig, modifier = modifier) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .expandOnClick(stringResource(R.string.nav_camp), onOpen)
                .heightIn(min = FemtoDimens.MinTouchTarget)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp, alignment = Alignment.CenterVertically),
    ) {
        val shared =
            devices
                .filterIsInstance<CampBroadcastView>()
                .filterNot { it.hasWarning || it is CampGreyTank }
                .takeIf { it.size > 1 }
                .orEmpty()
        val single = devices - shared.toSet()
        val room = if (shared.isEmpty()) MOST_DEVICES else MOST_DEVICES - 1
        val shown = if (single.size > room) single.sortedBy { it.rank } else single
        shown.take(room).forEach { DeviceLine(view = it, temperatureUnit = temperatureUnit) }
        if (shared.isNotEmpty()) SharedLine(views = shared, temperatureUnit = temperatureUnit)
    }
}

private val CampDeviceView.rank: Int
    get() =
        when {
            hasWarning -> 0
            this is CampGreyTank -> 2
            else -> 1
        }

@Composable
private fun SharedLine(
    views: List<CampBroadcastView>,
    temperatureUnit: TemperatureUnit,
    modifier: Modifier = Modifier,
) = Row(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    FemtoIcon(
        imageVector = views.first().icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.size(FemtoDimens.InlineIconSize),
    )
    Text(
        text = views.joinToString(" · ") { "${it.name.bidiIsolated()} ${it.headline(temperatureUnit) ?: "–"}" },
        style = MaterialTheme.typography.bodyMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun DeviceLine(
    view: CampDeviceView,
    temperatureUnit: TemperatureUnit,
    modifier: Modifier = Modifier,
) = Row(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val ink = if (view.hasWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    FemtoIcon(
        imageVector = if (view.hasWarning) Lucide.TriangleAlert else view.icon,
        contentDescription = null,
        tint = ink,
        modifier = Modifier.size(FemtoDimens.InlineIconSize),
    )
    Text(
        text = view.name,
        style = MaterialTheme.typography.bodyMedium.contentDirection(),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
    )
    view.detailOrNull()?.let {
        Text(
            text = it,
            style = MaterialTheme.typography.bodyMedium,
            color = if (view.hasWarning) ink else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    view.headline(temperatureUnit)?.let {
        Text(text = it, style = MaterialTheme.typography.titleMedium, color = ink, maxLines = 1)
    }
}

/** The warning, else the connection, else whether the battery charges or is in use, or that the fridge is off. */
@Composable
private fun CampDeviceView.detailOrNull(): String? =
    warningLabelOrNull()?.let { stringResource(it) }
        ?: stateLabelOrNull()
        ?: when (this) {
            is CampBattery -> powerTextOrNull()
            is CampFridge -> if (reading?.on == false) stringResource(R.string.camp_fridge_off) else null
            is CampSensor -> humidityTextOrNull()
            is CampWater -> litresTextOrNull()
            is CampGreyTank -> fillTextOrNull()
        }
