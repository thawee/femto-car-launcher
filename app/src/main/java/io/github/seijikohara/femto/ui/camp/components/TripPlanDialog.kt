package io.github.seijikohara.femto.ui.camp.components

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.copilot.TripPlan
import io.github.seijikohara.femto.data.copilot.TripPlanStore
import io.github.seijikohara.femto.data.copilot.TripProgressTracker
import io.github.seijikohara.femto.data.copilot.TripStop
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.ui.common.DialogButton
import io.github.seijikohara.femto.ui.common.DialogFullscreenEffect
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val VISIT_TIME_24H = DateTimeFormatter.ofPattern("HH:mm")
private val VISIT_TIME_12H = DateTimeFormatter.ofPattern("h:mm a")

internal fun formatStopDistance(
    stop: TripStop,
    hereLat: Double?,
    hereLon: Double?,
    speedUnit: SpeedUnit,
): String? {
    if (!stop.hasCoordinates || hereLat == null || hereLon == null) return null
    val meters = TripProgressTracker.distanceMeters(hereLat, hereLon, stop.latitude!!, stop.longitude!!)
    return if (speedUnit == SpeedUnit.MILES_PER_HOUR) {
        val miles = meters / 1609.344
        if (miles < 10.0) String.format(Locale.ROOT, "%.1f mi", miles) else "${miles.roundToInt()} mi"
    } else {
        if (meters < 1_000.0) {
            "${(meters / 10.0).roundToInt() * 10} m"
        } else {
            val km = meters / 1_000.0
            if (km < 10.0) String.format(Locale.ROOT, "%.1f km", km) else "${km.roundToInt()} km"
        }
    }
}

internal fun navigateToTripStop(
    context: android.content.Context,
    stop: TripStop,
    onNavigate: (PlaceTarget, String) -> Unit,
) {
    when {
        stop.hasCoordinates -> {
            onNavigate(PlaceTarget.Point(stop.latitude!!, stop.longitude!!), stop.name)
        }

        !stop.url.isNullOrBlank() && stop.url.startsWith("https://") -> {
            val opened =
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, stop.url.toUri()))
                }.isSuccess
            if (!opened) onNavigate(PlaceTarget.Query(stop.name), stop.name)
        }

        else -> {
            onNavigate(PlaceTarget.Query(stop.name), stop.name)
        }
    }
}

/**
 * Full multi-stop Road-Trip Plan modal showing progress bar, Next Stop with 1-tap navigation,
 * Upcoming Stops in order, and Already Visited stops (auto-checked by GPS or manually checked).
 */
@Composable
internal fun TripPlanDialog(
    plan: TripPlan,
    hereLat: Double?,
    hereLon: Double?,
    speedUnit: SpeedUnit,
    is24Hour: Boolean,
    onNavigate: (PlaceTarget, String) -> Unit,
    onDismiss: () -> Unit,
    onCamp: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val indexById = plan.stops.mapIndexed { index, stop -> stop.id to (index + 1) }.toMap()
    val visitedCount = plan.visitedStops.size
    val totalCount = plan.stops.size
    val progress = if (totalCount > 0) visitedCount.toFloat() / totalCount.toFloat() else 0f
    val nextStop = plan.nextStop
    val upcoming = plan.upcomingAfterNext
    val visited = plan.visitedStops
    val timeFmt = if (is24Hour) VISIT_TIME_24H else VISIT_TIME_12H

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = plan.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = stringResource(R.string.trip_plan_progress, "$visitedCount", "$totalCount"),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        text = {
            DialogFullscreenEffect()
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (nextStop != null) {
                    val stopNum = indexById[nextStop.id] ?: 1
                    val dist = formatStopDistance(nextStop, hereLat, hereLon, speedUnit)
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.medium)
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.trip_plan_next_stop, "#$stopNum ${nextStop.name}"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f),
                            )
                            if (dist != null) {
                                Text(
                                    text = dist,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                        val meta = listOfNotNull(nextStop.dayLabel, nextStop.note).joinToString(" · ")
                        if (meta.isNotEmpty()) {
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DialogButton(
                                label = stringResource(R.string.trip_plan_navigate),
                                onClick = {
                                    onDismiss()
                                    navigateToTripStop(context, nextStop, onNavigate)
                                },
                            )
                            DialogButton(
                                label = stringResource(R.string.trip_plan_mark_visited),
                                onClick = { TripPlanStore.updateStop(nextStop.id, visited = true) },
                            )
                            DialogButton(
                                label = stringResource(R.string.trip_plan_skip),
                                onClick = { TripPlanStore.updateStop(nextStop.id, skipped = true) },
                            )
                        }
                    }
                } else if (totalCount > 0) {
                    Text(
                        text = stringResource(R.string.trip_plan_all_visited),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                plan.tonightCamp?.let { camp ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.camp_tonight), style = MaterialTheme.typography.titleMedium)
                        Text(camp.name, style = MaterialTheme.typography.titleLarge)
                        val details = listOfNotNull(camp.dayLabel, camp.arrival, camp.campInfo, camp.note)
                            .filter { it.isNotBlank() }
                            .distinct()
                            .joinToString(" · ")
                        if (details.isNotBlank()) Text(details, style = MaterialTheme.typography.bodyLarge)
                        camp.feeBaht?.let { fee ->
                            Text(
                                java.text.NumberFormat
                                    .getCurrencyInstance(Locale.US)
                                    .apply {
                                        currency = java.util.Currency.getInstance("THB")
                                    }.format(fee),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                        if (onCamp != null) {
                            DialogButton(
                                onClick = {
                                    TripPlanStore.updateStop(camp.id, visited = true)
                                    onCamp()
                                },
                                label = stringResource(R.string.nav_camp),
                            )
                        }
                    }
                }
                if (upcoming.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.trip_plan_upcoming),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    upcoming.forEach { stop ->
                        val stopNum = indexById[stop.id] ?: 1
                        val dist = formatStopDistance(stop, hereLat, hereLon, speedUnit)
                        val meta = listOfNotNull(stop.dayLabel, dist, stop.note).joinToString(" · ")
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = FemtoDimens.MinTouchTarget)
                                    .clip(MaterialTheme.shapes.small)
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = false,
                                    onCheckedChange = { TripPlanStore.updateStop(stop.id, visited = true) },
                                )
                                Column {
                                    Text(
                                        text = "#$stopNum ${stop.name}",
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    if (meta.isNotEmpty()) {
                                        Text(
                                            text = meta,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            DialogButton(
                                label = stringResource(R.string.trip_plan_navigate),
                                onClick = {
                                    onDismiss()
                                    navigateToTripStop(context, stop, onNavigate)
                                },
                            )
                        }
                    }
                }

                if (plan.packing.isNotEmpty()) {
                    Text(stringResource(R.string.camp_checklist), style = MaterialTheme.typography.titleMedium)
                    plan.packing.distinct().forEach { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = FemtoDimens.MinTouchTarget)
                                .clickable { TripPlanStore.togglePacked(item) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = item in plan.packed, onCheckedChange = null)
                            Text(item, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                if (visited.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.trip_plan_visited_section),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    visited.forEach { stop ->
                        val stopNum = indexById[stop.id] ?: 1
                        val timeStr =
                            stop.visitedAtMs?.let { ms ->
                                Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(timeFmt)
                            }
                        val gpsLabel = if (stop.visitedByGps) stringResource(R.string.trip_plan_gps_badge) else null
                        val meta = listOfNotNull(stop.dayLabel, timeStr, gpsLabel).joinToString(" · ")
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = FemtoDimens.MinTouchTarget)
                                    .clickable { TripPlanStore.updateStop(stop.id, visited = false) }
                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = true,
                                onCheckedChange = { TripPlanStore.updateStop(stop.id, visited = false) },
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "#$stopNum ${stop.name}",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (meta.isNotEmpty()) {
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            if (visited.isNotEmpty() || plan.stops.any { it.skipped }) {
                DialogButton(
                    label = stringResource(R.string.trip_plan_reset),
                    onClick = { TripPlanStore.resetProgress() },
                )
            }
        },
        confirmButton = {
            DialogButton(label = stringResource(R.string.edit_done), onClick = onDismiss)
        },
    )
}
