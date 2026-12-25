package io.github.seijikohara.femto.ui.settings.components

import androidx.compose.material3.ListItemShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.ui.common.ChoiceDialog
import io.github.seijikohara.femto.ui.locale.bidiIsolated
import io.github.seijikohara.femto.ui.settings.NavigationSettingsUi

@Composable
internal fun NavigationAppPickerRow(
    navigation: NavigationSettingsUi,
    onSelect: (String?) -> Unit,
    shapes: ListItemShapes,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    val title = stringResource(R.string.settings_navigation_preferred_app)
    val selected = navigation.settings.preferredAppPackage?.takeIf { preferred ->
        navigation.apps.any { it.packageName == preferred }
    }
    val options = listOf(null to stringResource(R.string.settings_navigation_app_system_default)) +
        navigation.apps.map { it.packageName to it.label.bidiIsolated() }
    DrillInRow(
        title = title,
        summary = if (navigation.settings.preferredAppPackage != null && selected == null) {
            stringResource(R.string.settings_navigation_app_unavailable)
        } else {
            options.first { it.first == selected }.second
        },
        onClick = { open = true },
        shapes = shapes,
        modifier = modifier,
    )
    if (open) {
        ChoiceDialog(
            title = title,
            options = options,
            selected = selected,
            onSelect = {
                onSelect(it)
                open = false
            },
            onDismiss = { open = false },
        )
    }
}
