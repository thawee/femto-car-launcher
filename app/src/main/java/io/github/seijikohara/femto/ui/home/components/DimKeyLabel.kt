package io.github.seijikohara.femto.ui.home.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import io.github.seijikohara.femto.ui.theme.eyebrow

/**
 * Return the colour of a dashboard metric key. The theme's `onSurfaceVariant` already supplies secondary emphasis;
 * reducing its opacity again washes out small labels in sunlight and on dark cards. For a key that cannot use
 * [DimKeyLabel] (one drawn on a canvas, or one with its own alignment).
 */
@Composable
internal fun dimKeyColor(): Color = MaterialTheme.colorScheme.onSurfaceVariant

/**
 * Show a dashboard metric key — the small uppercase label over a value in the speed overlay, the trip HUD's stats and
 * the weather panel's tiles: the [eyebrow] style in [dimKeyColor] on one line. [overflow] defaults to `Text`'s own
 * clip; a key in a cell that can narrow passes [TextOverflow.Ellipsis].
 */
@Composable
internal fun DimKeyLabel(
    text: String,
    modifier: Modifier = Modifier,
    overflow: TextOverflow = TextOverflow.Clip,
) = Text(
    text = text,
    style = MaterialTheme.typography.eyebrow(),
    color = dimKeyColor(),
    maxLines = 1,
    overflow = overflow,
    modifier = modifier,
)
