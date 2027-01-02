package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.Canvas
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.TriangleAlert
import dev.chrisbanes.haze.HazeState
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.goodmiles.GoodmilesConnection
import io.github.seijikohara.femto.data.goodmiles.GoodmilesScreen
import io.github.seijikohara.femto.data.goodmiles.GoodmilesSnapshot
import io.github.seijikohara.femto.data.goodmiles.formatContinuousDrive
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.common.GlassSurface
import io.github.seijikohara.femto.ui.locale.TemperatureUnit
import io.github.seijikohara.femto.ui.locale.displayDegrees
import io.github.seijikohara.femto.ui.locale.label
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoIcon
import java.util.Locale

@Composable
internal fun GoodmilesCard(
    snapshot: GoodmilesSnapshot,
    temperatureUnit: TemperatureUnit,
    onOpen: () -> Unit,
    moving: Boolean,
    onScreen: (GoodmilesScreen) -> Unit,
    hazeState: HazeState,
    glassConfig: GlassConfig,
    modifier: Modifier = Modifier,
) {
    var showEnginePanel by remember { mutableStateOf(false) }
    val status =
        when (snapshot.connection) {
            GoodmilesConnection.INACTIVE -> R.string.goodmiles_inactive
            GoodmilesConnection.CONNECTING -> R.string.goodmiles_connecting
            GoodmilesConnection.CONNECTED -> R.string.goodmiles_connected
            GoodmilesConnection.LOST -> R.string.goodmiles_lost
        }
    val hasAlert = snapshot.connection == GoodmilesConnection.LOST || snapshot.milOn || snapshot.dtcCodes.isNotEmpty()
    val hasNotice = snapshot.breakDue || snapshot.nextServiceOverdue || snapshot.expiringPaper != null
    val statusColor =
        when {
            hasAlert -> MaterialTheme.colorScheme.error
            hasNotice -> MaterialTheme.colorScheme.tertiary
            snapshot.connection == GoodmilesConnection.CONNECTED -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.outline
        }

    GlassSurface(hazeState = hazeState, glassConfig = glassConfig, modifier = modifier) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) {
                        showEnginePanel = true
                    }.heightIn(min = FemtoDimens.MinTouchTarget)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CampervanHeroSilhouette(
                hoodStatusColor = statusColor,
                bodyTint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(width = 30.dp, height = 52.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp, alignment = Alignment.CenterVertically),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = snapshot.carName ?: stringResource(R.string.goodmiles_name),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (snapshot.milOn || snapshot.dtcCodes.isNotEmpty()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FemtoIcon(
                                imageVector = Lucide.TriangleAlert,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text =
                                    snapshot.dtcCodes.firstOrNull() ?: stringResource(R.string.goodmiles_check_engine),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
                if (snapshot.connection == GoodmilesConnection.LOST) {
                    LostStatus(text = stringResource(status))
                } else {
                    Text(
                        text = stringResource(status),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (snapshot.connection == GoodmilesConnection.INACTIVE && !snapshot.hasRichDetails) {
                    Text(
                        text = stringResource(R.string.goodmiles_tap_to_open),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                val liveItems =
                    buildList {
                        snapshot.coolantC?.let {
                            add(
                                stringResource(
                                    R.string.goodmiles_coolant,
                                    temperatureUnit.displayDegrees(it.toDouble()),
                                    temperatureUnit.label(),
                                ),
                            )
                        }
                        snapshot.atfC?.let {
                            add(
                                stringResource(
                                    R.string.goodmiles_atf,
                                    temperatureUnit.displayDegrees(it.toDouble()),
                                    temperatureUnit.label(),
                                ),
                            )
                        }
                        snapshot.rpm?.let { add("${String.format(Locale.US, "%,d", it)} rpm") }
                        snapshot.batteryV?.let { add(String.format(Locale.US, "%.1fV", it)) }
                        snapshot.boostKpa?.let { add("${it}kPa") }
                        snapshot.rangeKm?.let { add("~${it}km") }
                    }
                if (liveItems.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        liveItems.take(4).forEach { metric ->
                            Text(text = metric, style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
                val breakNotice =
                    if (snapshot.breakDue) {
                        val mins = (snapshot.continuousDriveMin ?: 120).coerceAtLeast(1)
                        "Coffee break · ${formatContinuousDrive(mins)} driving"
                    } else {
                        null
                    }
                val reminder = breakNotice ?: snapshot.expiringPaper ?: snapshot.nextService
                if (reminder != null) {
                    Text(
                        text = reminder,
                        style = MaterialTheme.typography.bodySmall,
                        color =
                            if (snapshot.breakDue || snapshot.nextServiceOverdue || snapshot.expiringPaper != null) {
                                MaterialTheme.colorScheme.tertiary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    if (showEnginePanel) {
        GoodmilesEngineDialog(
            snapshot = snapshot,
            temperatureUnit = temperatureUnit,
            onOpenGoodmiles = onOpen,
            moving = moving,
            onScreen = onScreen,
            onDismiss = { showEnginePanel = false },
        )
    }
}

/** Stylized top-down campervan silhouette with a live hood/engine telemetry beacon. */
@Composable
private fun CampervanHeroSilhouette(
    hoodStatusColor: Color,
    bodyTint: Color,
    modifier: Modifier = Modifier,
) = Canvas(modifier = modifier) {
    val w = size.width
    val h = size.height
    val bodyLeft = w * 0.14f
    val bodyWidth = w * 0.72f
    val bodyTop = h * 0.06f
    val bodyHeight = h * 0.88f

    // Campervan roof / shell outline
    drawRoundRect(
        color = bodyTint.copy(alpha = 0.12f),
        topLeft = Offset(bodyLeft, bodyTop),
        size = Size(bodyWidth, bodyHeight),
        cornerRadius = CornerRadius(w * 0.24f, w * 0.24f),
    )
    drawRoundRect(
        color = bodyTint.copy(alpha = 0.55f),
        topLeft = Offset(bodyLeft, bodyTop),
        size = Size(bodyWidth, bodyHeight),
        cornerRadius = CornerRadius(w * 0.24f, w * 0.24f),
        style = Stroke(width = 1.6.dp.toPx()),
    )
    // Windshield visor
    drawRoundRect(
        color = bodyTint.copy(alpha = 0.28f),
        topLeft = Offset(bodyLeft + bodyWidth * 0.14f, bodyTop + bodyHeight * 0.22f),
        size = Size(bodyWidth * 0.72f, bodyHeight * 0.14f),
        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
    )
    // Roof rack / solar panel accent
    drawRoundRect(
        color = bodyTint.copy(alpha = 0.2f),
        topLeft = Offset(bodyLeft + bodyWidth * 0.18f, bodyTop + bodyHeight * 0.48f),
        size = Size(bodyWidth * 0.64f, bodyHeight * 0.34f),
        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
    )
    // Live hood engine beacon
    drawCircle(
        color = hoodStatusColor.copy(alpha = 0.26f),
        radius = w * 0.22f,
        center = Offset(w * 0.5f, bodyTop + bodyHeight * 0.12f),
    )
    drawCircle(
        color = hoodStatusColor,
        radius = w * 0.11f,
        center = Offset(w * 0.5f, bodyTop + bodyHeight * 0.12f),
    )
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
