package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.TriangleAlert
import dev.chrisbanes.haze.HazeState
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.goodmiles.GoodmilesConnection
import io.github.seijikohara.femto.data.goodmiles.GoodmilesSnapshot
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.common.GlassSurface
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.locale.displayDegrees
import io.github.seijikohara.femto.ui.locale.label
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoIcon

@Composable
internal fun GoodmilesCard(
    snapshot: GoodmilesSnapshot,
    temperatureUnit: TemperatureUnit,
    onOpen: () -> Unit,
    hazeState: HazeState,
    glassConfig: GlassConfig,
    modifier: Modifier = Modifier,
) {
    val status =
        when (snapshot.connection) {
            GoodmilesConnection.INACTIVE -> R.string.goodmiles_inactive
            GoodmilesConnection.CONNECTING -> R.string.goodmiles_connecting
            GoodmilesConnection.CONNECTED -> R.string.goodmiles_connected
            GoodmilesConnection.LOST -> R.string.goodmiles_lost
        }
    GlassSurface(hazeState = hazeState, glassConfig = glassConfig, modifier = modifier) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onOpen)
                    .heightIn(min = FemtoDimens.MinTouchTarget)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp, alignment = Alignment.CenterVertically),
        ) {
            Text(text = stringResource(R.string.goodmiles_name), style = MaterialTheme.typography.titleSmall)
            if (snapshot.connection == GoodmilesConnection.LOST) {
                LostStatus(text = stringResource(status))
            } else {
                Text(text = stringResource(status), style = MaterialTheme.typography.bodyMedium)
            }
            if (snapshot.connection == GoodmilesConnection.INACTIVE) {
                Text(
                    text = stringResource(R.string.notification_update_text),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (snapshot.coolantC != null || snapshot.atfC != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    snapshot.coolantC?.let { celsius ->
                        GoodmilesTemperature(R.string.goodmiles_coolant, celsius, temperatureUnit)
                    }
                    snapshot.atfC?.let { celsius ->
                        GoodmilesTemperature(R.string.goodmiles_atf, celsius, temperatureUnit)
                    }
                }
            }
        }
    }
}

// The icon carries the warning as well as the colour, for a driver who cannot tell the colours apart.
@Composable
private fun LostStatus(
    text: String,
    modifier: Modifier = Modifier,
) = Row(
    modifier = modifier,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    FemtoIcon(
        imageVector = Lucide.TriangleAlert,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.error,
        modifier = Modifier.size(FemtoDimens.InlineIconSize),
    )
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
}

@Composable
private fun GoodmilesTemperature(
    label: Int,
    celsius: Int,
    unit: TemperatureUnit,
    modifier: Modifier = Modifier,
) {
    Text(
        text = stringResource(label, unit.displayDegrees(celsius.toDouble()), unit.label()),
        modifier = modifier,
        style = MaterialTheme.typography.titleSmall,
    )
}
