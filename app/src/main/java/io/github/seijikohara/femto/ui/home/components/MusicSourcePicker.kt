package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.music.MusicApp
import io.github.seijikohara.femto.data.music.MusicSources
import io.github.seijikohara.femto.data.music.library.LibraryPlayer
import io.github.seijikohara.femto.ui.home.HomeAction
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal class MusicPicker(
    val apps: List<MusicApp>,
    val external: MusicApp?,
    val choose: (MusicApp?) -> Unit,
)

@Composable
internal fun rememberMusicPicker(
    panels: DashboardPanelsState,
    onAction: (HomeAction) -> Unit,
): MusicPicker {
    val context = LocalContext.current.applicationContext
    val sources = remember(context) { MusicSources(context) }
    val scope = rememberCoroutineScope()
    var apps by remember { mutableStateOf(emptyList<MusicApp>()) }
    val saved by sources.selection.collectAsStateWithLifecycle(initialValue = null)
    val external = apps.firstOrNull { it.packageName == saved }
    LifecycleResumeEffect(sources) {
        val refresh = scope.launch {
            val installed = sources.installed()
            val selection = sources.selection.first()
            apps = installed
            if (selection != null && installed.none { it.packageName == selection }) sources.save(null)
        }
        onPauseOrDispose { refresh.cancel() }
    }
    return remember(apps, external, panels, onAction) {
        MusicPicker(apps, external) { app ->
            scope.launch { sources.save(app) }
            if (app == null) {
                panels.open(DashboardPanel.MUSIC_LIBRARY)
            } else {
                LibraryPlayer.shared.get(context).pauseForExternalPlayer()
                onAction(HomeAction.LaunchMusicSource(app.packageName))
            }
        }
    }
}

@Composable
internal fun MusicSourcePicker(
    picker: MusicPicker,
    compact: Boolean = false,
) {
    var expanded by remember { mutableStateOf(false) }
    var cabinSettings by remember { mutableStateOf(false) }
    Box {
        Text(
            text = (picker.external?.label ?: "MusicMate") + " ▾",
            style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clickable { expanded = true }.then(
                if (compact) Modifier else Modifier.padding(vertical = 10.dp),
            ),
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            (listOf(null) + picker.apps).forEach { app ->
                val current = app == picker.external
                DropdownMenuItem(
                    text = { Text((if (current) "✓ " else "") + (app?.label ?: "MusicMate")) },
                    modifier = Modifier.heightIn(min = FemtoDimens.MinTouchTarget).semantics { selected = current },
                    onClick = {
                        expanded = false
                        picker.choose(app)
                    },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.cabin_renderer_title)) },
                modifier = Modifier.heightIn(min = FemtoDimens.MinTouchTarget),
                onClick = {
                    expanded = false
                    cabinSettings = true
                },
            )
        }
    }
    if (cabinSettings) CabinRendererSettings(onDismiss = { cabinSettings = false })
}
