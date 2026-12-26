package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.composables.icons.lucide.Ellipsis
import com.composables.icons.lucide.Lucide
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.places.SavedPlace
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.common.glassChrome
import io.github.seijikohara.femto.ui.common.imageVector
import io.github.seijikohara.femto.ui.home.HomeAction
import io.github.seijikohara.femto.ui.locale.contentDirection
import io.github.seijikohara.femto.ui.theme.FemtoDimens

@Composable
internal fun DestinationShortcuts(
    places: List<SavedPlace>,
    onAction: (HomeAction) -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState = rememberHazeState(),
    glassConfig: GlassConfig = GlassConfig(),
    enabled: Boolean = true,
) {
    val gap = with(LocalDensity.current) { FemtoDimens.CardSectionGap.roundToPx() }
    // Every place that fits shows; the rest wait behind one button, so none needs a swipe. An unplaced node takes no
    // touch and leaves the accessibility tree.
    Layout(
        modifier = modifier,
        content = {
            places.forEach { place ->
                key(place.id) {
                    Shortcut(
                        icon = place.displayIcon.imageVector,
                        label = place.title,
                        hazeState = hazeState,
                        glassConfig = glassConfig,
                        enabled = enabled,
                        onClick = { onAction(HomeAction.Navigate(place.target, place.title)) },
                    )
                }
            }
            Shortcut(
                icon = Lucide.Ellipsis,
                label = stringResource(R.string.dashboard_more_places),
                hazeState = hazeState,
                glassConfig = glassConfig,
                enabled = enabled,
                onClick = { onAction(HomeAction.OpenDestinations) },
            )
        },
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val more = placeables.last()
        val count = shortcutsThatFit(placeables.dropLast(1).map { it.width }, more.width, gap, constraints.maxWidth)
        val shown = placeables.take(count) + listOfNotNull(more.takeIf { count < places.size })
        layout(
            width = shown.sumOf { it.width } + gap * (shown.size - 1),
            height = shown.maxOf { it.height },
        ) {
            shown.runningFold(0) { x, placeable -> x + placeable.width + gap }.zip(shown).forEach { (x, placeable) ->
                placeable.placeRelative(x, 0)
            }
        }
    }
}

/** Return how many of [widths] fit [available] with [gap] between them, beside a [more] button unless all of them do. */
internal fun shortcutsThatFit(
    widths: List<Int>,
    more: Int,
    gap: Int,
    available: Int,
): Int =
    if (widths.sumOf { it + gap } - gap <= available) {
        widths.size
    } else {
        widths.runningFold(0) { used, width -> used + width + gap }.drop(1).count { it + more <= available }
    }

@Composable
private fun Shortcut(
    icon: ImageVector,
    label: String,
    hazeState: HazeState,
    glassConfig: GlassConfig,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) = Row(
    modifier =
        modifier
            .height(FemtoDimens.MinTouchTarget)
            .widthIn(min = FemtoDimens.MinTouchTarget, max = FemtoDimens.MinTouchTarget * 4)
            .glassChrome(MaterialTheme.shapes.large, hazeState, glassConfig)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = FemtoDimens.OverlayPaddingHorizontal),
    horizontalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
    verticalAlignment = Alignment.CenterVertically,
) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        modifier = Modifier.size(FemtoDimens.ControlIconSize),
        tint = MaterialTheme.colorScheme.primary,
    )
    Text(
        text = label,
        style = MaterialTheme.typography.titleMedium.contentDirection(),
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
