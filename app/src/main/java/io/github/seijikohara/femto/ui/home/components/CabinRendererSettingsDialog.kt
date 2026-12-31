package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.music.library.renderer.RendererOptions
import io.github.seijikohara.femto.data.music.library.renderer.RendererSettings
import io.github.seijikohara.femto.ui.common.DialogButton
import io.github.seijikohara.femto.ui.common.DialogFullscreenEffect
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import io.github.seijikohara.femto.ui.theme.PreviewLightDark

@Composable
internal fun CabinRendererSettings(onDismiss: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val settings = remember(context) { RendererSettings(context) }
    val initial = remember(settings) { settings.read() }
    CabinRendererSettingsDialog(
        initial = initial,
        onSave = {
            settings.save(it)
            onDismiss()
        },
        onDismiss = onDismiss,
    )
}

@Composable
private fun CabinRendererSettingsDialog(
    initial: RendererOptions,
    onSave: (RendererOptions) -> Unit,
    onDismiss: () -> Unit,
) {
    var nickname by rememberSaveable { mutableStateOf(initial.nickname) }
    var enabled by rememberSaveable { mutableStateOf(initial.enabled) }
    var allowVolume by rememberSaveable { mutableStateOf(initial.allowVolume) }
    var autoSwitch by rememberSaveable { mutableStateOf(initial.autoSwitch) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.cabin_renderer_title)) },
        text = {
            DialogFullscreenEffect()
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(FemtoDimens.SheetGap),
            ) {
                Text(
                    text = stringResource(R.string.cabin_renderer_network_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = nickname,
                    onValueChange = { nickname = it.take(40) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.cabin_renderer_nickname)) },
                    placeholder = { Text(RendererOptions().nickname) },
                    singleLine = true,
                )
                CabinRendererToggle(
                    label = stringResource(R.string.cabin_renderer_enabled),
                    checked = enabled,
                    onCheckedChange = { enabled = it },
                )
                CabinRendererToggle(
                    label = stringResource(R.string.cabin_renderer_volume),
                    checked = allowVolume,
                    onCheckedChange = { allowVolume = it },
                )
                CabinRendererToggle(
                    label = stringResource(R.string.cabin_renderer_auto_switch),
                    checked = autoSwitch,
                    onCheckedChange = { autoSwitch = it },
                )
            }
        },
        confirmButton = {
            DialogButton(
                label = stringResource(R.string.cabin_renderer_save),
                onClick = {
                    onSave(
                        RendererOptions(
                            nickname = nickname.trim().take(40).ifBlank { RendererOptions().nickname },
                            enabled = enabled,
                            allowVolume = allowVolume,
                            autoSwitch = autoSwitch,
                        ),
                    )
                },
            )
        },
        dismissButton = {
            DialogButton(label = stringResource(R.string.settings_cancel), onClick = onDismiss)
        },
    )
}

@Composable
private fun CabinRendererToggle(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) = Row(
    modifier =
        modifier
            .fillMaxWidth()
            .heightIn(min = FemtoDimens.MinTouchTarget)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(FemtoDimens.SheetGap),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(text = label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    Switch(checked = checked, onCheckedChange = null)
}

@PreviewLightDark
@Composable
private fun CabinRendererSettingsPreview() {
    FemtoTheme {
        CabinRendererSettingsDialog(initial = RendererOptions(), onSave = {}, onDismiss = {})
    }
}
