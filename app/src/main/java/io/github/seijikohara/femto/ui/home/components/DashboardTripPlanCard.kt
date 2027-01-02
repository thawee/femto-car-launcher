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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MapPin
import dev.chrisbanes.haze.HazeState
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.copilot.TripPlan
import io.github.seijikohara.femto.data.places.PlaceTarget
import io.github.seijikohara.femto.ui.camp.components.TripPlanDialog
import io.github.seijikohara.femto.ui.camp.components.formatStopDistance
import io.github.seijikohara.femto.ui.camp.components.navigateToTripStop
import io.github.seijikohara.femto.ui.common.DialogButton
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.common.GlassSurface
import io.github.seijikohara.femto.ui.common.expandOnClick
import io.github.seijikohara.femto.ui.locale.SpeedUnit
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoIcon

/**
 * Glanceable 2-line dashboard Road-Trip Plan card: shows trip name, visited stop progress
 * (`2 / 5 visited`), next upcoming stop with live GPS distance, and a 1-tap `Navigate` pill.
 * Tapping the card opens [TripPlanDialog] with the full Visited / Next / Upcoming timeline.
 */
@Composable
internal fun DashboardTripPlanCard(
    plan: TripPlan,
    hereLat: Double?,
    hereLon: Double?,
    speedUnit: SpeedUnit,
    is24Hour: Boolean,
    onNavigate: (PlaceTarget, String) -> Unit,
    hazeState: HazeState,
    glassConfig: GlassConfig,
    modifier: Modifier = Modifier,
    onCamp: (() -> Unit)? = null,
) {
    if (plan.stops.isEmpty()) return
    val context = LocalContext.current
    var showDialog by rememberSaveable { mutableStateOf(false) }
    val next = plan.nextStop
    val dist = next?.let { formatStopDistance(it, hereLat, hereLon, speedUnit) }

    if (showDialog) {
        TripPlanDialog(
            plan = plan,
            hereLat = hereLat,
            hereLon = hereLon,
            speedUnit = speedUnit,
            is24Hour = is24Hour,
            onNavigate = onNavigate,
            onDismiss = { showDialog = false },
            onCamp = onCamp?.let { action ->
                {
                    showDialog = false
                    action()
                }
            },
        )
    }

    GlassSurface(hazeState = hazeState, glassConfig = glassConfig, modifier = modifier) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .expandOnClick(plan.title) { showDialog = true }
                    .heightIn(min = FemtoDimens.MinTouchTarget)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp, alignment = Alignment.CenterVertically),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FemtoIcon(
                        imageVector = Lucide.MapPin,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(FemtoDimens.InlineIconSize),
                    )
                    Text(
                        text = plan.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text =
                        stringResource(
                            R.string.trip_plan_progress,
                            "${plan.visitedStops.size}",
                            "${plan.stops.size}",
                        ),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (next != null) {
                    val subtitle =
                        listOfNotNull(
                            stringResource(R.string.trip_plan_next_stop, next.name),
                            next.dayLabel,
                            dist,
                        ).joinToString(" · ")
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    DialogButton(
                        label = stringResource(R.string.trip_plan_navigate),
                        onClick = { navigateToTripStop(context, next, onNavigate) },
                        modifier = Modifier.heightIn(min = FemtoDimens.MinTouchTarget),
                    )
                } else {
                    Text(
                        text = stringResource(R.string.trip_plan_all_visited),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            plan.tonightCamp?.let { camp ->
                Text(
                    text = "${stringResource(R.string.camp_tonight)} · ${camp.name}",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
