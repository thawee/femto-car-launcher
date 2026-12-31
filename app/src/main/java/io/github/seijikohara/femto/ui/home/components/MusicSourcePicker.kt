package io.github.seijikohara.femto.ui.home.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.music.ExternalMusicControls
import io.github.seijikohara.femto.data.music.MusicApp
import io.github.seijikohara.femto.data.music.MusicCardState
import io.github.seijikohara.femto.data.music.MusicSources
import io.github.seijikohara.femto.data.music.library.LibraryPlayer
import io.github.seijikohara.femto.data.music.rememberExternalMusicControls
import io.github.seijikohara.femto.ui.home.HomeAction
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal class MusicPicker(
    val apps: List<MusicApp>,
    val external: MusicApp?,
    val moving: Boolean = false,
    val controls: ExternalMusicControls? = null,
    val onMore: () -> Unit = {},
    val choose: (MusicApp?) -> Unit,
)

@Composable
internal fun rememberMusicPicker(
    panels: DashboardPanelsState,
    moving: Boolean,
    state: MusicCardState,
    onMore: () -> Unit,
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
    val controls = rememberExternalMusicControls(external?.packageName)
    return MusicPicker(apps, external, moving, controls, onMore) { app ->
        val player = LibraryPlayer.shared.get(context)
        if (external != app) controls?.pause()
        if (app != null) player.pauseForExternalPlayer()
        scope.launch { sources.save(app) }
        when {
            app != null -> {
                onAction(HomeAction.LaunchMusicSource(app.packageName))
            }

            external != null && state is MusicCardState.Playing -> {
                player.resumeCurrent()
            }

            external != null && state is MusicCardState.LastPlayed -> {
                onAction(HomeAction.ResumeLastPlayed(context.packageName))
            }

            state is MusicCardState.Playing -> {
                panels.open(DashboardPanel.NOW_PLAYING)
            }

            !moving -> {
                panels.open(DashboardPanel.MUSIC_LIBRARY)
            }
        }
    }
}

@Composable
internal fun MusicSourcePicker(picker: MusicPicker) {
    val youtube = picker.apps.firstOrNull { it.packageName == "com.google.android.apps.youtube.music" }
    val alternate = picker.external ?: youtube
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SourceButton("MusicMate", picker.external == null, { picker.choose(null) }, Modifier.weight(1f))
        if (alternate != null) {
            SourceButton(
                if (alternate == youtube) "YT Music" else alternate.label,
                picker.external == alternate,
                { picker.choose(alternate) },
                Modifier.weight(1f),
            )
        }
        if (!picker.moving) {
            Box(
                Modifier
                    .size(FemtoDimens.MinTouchTarget)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = stringResource(R.string.nav_music),
                        onClick = picker.onMore,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text("•••", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun SourceButton(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.heightIn(min = FemtoDimens.MinTouchTarget).semantics { selected = active },
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = if (active) colors.primary else colors.surfaceContainer,
        contentColor = if (active) colors.onPrimary else colors.onSurface,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun MusicSourceMenu(
    picker: MusicPicker,
    dismiss: () -> Unit,
) {
    var cabinSettings by remember { mutableStateOf(false) }
    if (cabinSettings) {
        CabinRendererSettings(onDismiss = dismiss)
        return
    }
    Dialog(onDismissRequest = dismiss) {
        Surface(shape = MaterialTheme.shapes.large) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                (listOf(null) + picker.apps).forEach { app ->
                    val current = app == picker.external
                    DropdownMenuItem(
                        text = { Text((if (current) "✓ " else "") + (app?.label ?: "MusicMate")) },
                        modifier = Modifier.heightIn(min = FemtoDimens.MinTouchTarget).semantics { selected = current },
                        onClick = {
                            dismiss()
                            picker.choose(app)
                        },
                    )
                }
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.cabin_renderer_title)) },
                    modifier = Modifier.heightIn(min = FemtoDimens.MinTouchTarget),
                    onClick = {
                        cabinSettings = true
                    },
                )
            }
        }
    }
}
