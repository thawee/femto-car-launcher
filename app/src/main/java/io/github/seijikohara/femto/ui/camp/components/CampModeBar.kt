package io.github.seijikohara.femto.ui.camp.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MoonStar
import com.composables.icons.lucide.Navigation
import com.composables.icons.lucide.Tent
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoIcon
import io.github.seijikohara.femto.ui.theme.FitText

/** Explicit, manual transitions: driving dashboard, camp controls, or the dim sleep clock. */
@Composable
internal fun CampModeBar(
    onDrive: () -> Unit,
    onSleep: () -> Unit,
    modifier: Modifier = Modifier,
) = Surface(
    modifier = modifier,
    color = MaterialTheme.colorScheme.surfaceContainer,
    shape = MaterialTheme.shapes.large,
) {
    Row(modifier = Modifier.fillMaxWidth().padding(4.dp).selectableGroup()) {
        CampMode(
            label = stringResource(R.string.cabin_mode_drive),
            icon = Lucide.Navigation,
            selected = false,
            onClick = onDrive,
            modifier = Modifier.weight(1f),
        )
        CampMode(
            label = stringResource(R.string.nav_camp),
            icon = Lucide.Tent,
            selected = true,
            onClick = {},
            modifier = Modifier.weight(1f),
        )
        CampMode(
            label = stringResource(R.string.cabin_mode_sleep),
            icon = Lucide.MoonStar,
            selected = false,
            onClick = onSleep,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun CampMode(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) = Surface(
    modifier = modifier,
    color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
    contentColor =
        if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
    shape = MaterialTheme.shapes.medium,
) {
    Column(
        modifier =
            Modifier
                .selectable(selected = selected, role = Role.Tab, onClick = onClick)
                .heightIn(min = FemtoDimens.MinTouchTarget)
                .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        FemtoIcon(imageVector = icon, contentDescription = null)
        FitText(text = label, style = MaterialTheme.typography.titleMedium)
    }
}
