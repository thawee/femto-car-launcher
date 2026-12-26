package io.github.seijikohara.femto.ui.camp.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.ui.locale.contentDirection
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoIcon

/** A section's heading, with the section's own [action] at its end. */
@Composable
internal fun CampSectionTitle(
    text: String,
    modifier: Modifier = Modifier,
    action: @Composable RowScope.() -> Unit = {},
) = Row(
    modifier = modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f).semantics { heading() },
    )
    action()
}

@Composable
internal fun CampTextButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) = TextButton(onClick = onClick, modifier = modifier.heightIn(min = FemtoDimens.MinTouchTarget)) {
    Text(text = label, style = MaterialTheme.typography.titleMedium)
}

@Composable
internal fun CampButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
) = FilledTonalButton(
    onClick = onClick,
    shape = MaterialTheme.shapes.large,
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    modifier = modifier.heightIn(min = FemtoDimens.MinTouchTarget),
) {
    FemtoIcon(imageVector = icon, contentDescription = null, modifier = Modifier.size(FemtoDimens.ControlIconSize))
    Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium.contentDirection(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        detail?.let { Text(text = it, style = MaterialTheme.typography.bodyMedium, maxLines = 1) }
    }
}
