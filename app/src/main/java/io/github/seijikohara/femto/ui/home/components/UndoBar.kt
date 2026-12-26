package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import dev.chrisbanes.haze.HazeState
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.common.glassChrome
import io.github.seijikohara.femto.ui.home.UndoableAction
import io.github.seijikohara.femto.ui.theme.FemtoDimens

/** Says which [action] is about to happen, with the button that stops it. */
@Composable
internal fun UndoBar(
    action: UndoableAction,
    onUndo: () -> Unit,
    hazeState: HazeState,
    glassConfig: GlassConfig,
    modifier: Modifier = Modifier,
) = Row(
    modifier =
        modifier
            .glassChrome(MaterialTheme.shapes.large, hazeState, glassConfig)
            .padding(start = FemtoDimens.OverlayPaddingHorizontal),
    horizontalArrangement = Arrangement.spacedBy(FemtoDimens.OverlayPaddingHorizontal),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(
        text =
            stringResource(
                when (action) {
                    UndoableAction.RESET_TRIP -> R.string.undo_reset_trip
                    UndoableAction.CLEAR_ROUTE -> R.string.undo_clear_route
                },
            ),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
    Button(
        onClick = onUndo,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.heightIn(min = FemtoDimens.MinTouchTarget),
    ) {
        Text(text = stringResource(R.string.undo), style = MaterialTheme.typography.titleMedium)
    }
}
