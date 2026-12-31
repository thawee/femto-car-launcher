package io.github.seijikohara.femto.ui.musiclibrary

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.composables.icons.lucide.Folder
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Music
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.Shuffle
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.music.library.LibraryEntry
import io.github.seijikohara.femto.data.music.library.MusicServer
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.common.MaximizePanel
import io.github.seijikohara.femto.ui.common.PageButtonsFrame
import io.github.seijikohara.femto.ui.common.PanelIconButton
import io.github.seijikohara.femto.ui.locale.contentDirection
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoIcon
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import io.github.seijikohara.femto.ui.theme.MirroredIcons
import io.github.seijikohara.femto.ui.theme.PreviewLightDark
import io.github.seijikohara.femto.ui.theme.cardCtaHint
import io.github.seijikohara.femto.ui.theme.drawerBody

private val RowMinHeight = 72.dp
private val MessageMaxWidth = 480.dp
private const val UNPLAYABLE_ALPHA = 0.45f

/** Binds [MusicLibraryPanel] to its ViewModel, and closes it once something was picked to play. */
@Composable
internal fun MusicLibraryRoute(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState = rememberHazeState(),
    glassConfig: GlassConfig = GlassConfig(),
) {
    val viewModel: MusicLibraryViewModel = viewModel(factory = MusicLibraryViewModelFactory)
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.onAction(MusicLibraryAction.Opened) }
    MusicLibraryPanel(
        uiState = uiState,
        onAction = { action ->
            viewModel.onAction(action)
            // Back to the map, where the music card shows what plays: nothing is left to do here.
            if (action is MusicLibraryAction.Play || action is MusicLibraryAction.PlayAll) onClose()
        },
        onClose = onClose,
        hazeState = hazeState,
        glassConfig = glassConfig,
        modifier = modifier,
    )
}

/**
 * The music library of the phone (or another media server): folders to open and tracks to play, in rows large enough
 * for a moving vehicle. The system back gesture and the button beside the title step out of a folder first, and the
 * gesture then closes the panel.
 */
@Composable
internal fun MusicLibraryPanel(
    uiState: MusicLibraryUiState,
    onAction: (MusicLibraryAction) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState = rememberHazeState(),
    glassConfig: GlassConfig = GlassConfig(),
) = MaximizePanel(
    title = uiState.title ?: stringResource(R.string.nav_music),
    onClose = onClose,
    actions = {
        if (uiState.canGoBack) {
            PanelIconButton(
                icon = MirroredIcons.Back,
                description = stringResource(R.string.settings_back),
                onClick = { onAction(MusicLibraryAction.Back) },
            )
        }
    },
    hazeState = hazeState,
    glassConfig = glassConfig,
    modifier = modifier,
) {
    val scrolls = rememberSaveableStateHolder()
    // Composed after the panel's own handler, so it takes the gesture first.
    BackHandler(enabled = uiState.canGoBack) { onAction(MusicLibraryAction.Back) }
    when (val content = uiState.content) {
        is MusicLibraryContent.Loading -> {
            LibraryMessage(
                text = if (content.searching) stringResource(R.string.music_library_searching) else null,
                busy = true,
            )
        }

        MusicLibraryContent.NoServer -> {
            LibraryMessage(
                text = stringResource(R.string.music_library_none),
                hint = stringResource(R.string.music_library_none_hint),
                onRetry = { onAction(MusicLibraryAction.Retry) },
            )
        }

        MusicLibraryContent.Failed -> {
            LibraryMessage(
                text = stringResource(R.string.music_library_failed),
                onRetry = { onAction(MusicLibraryAction.Retry) },
            )
        }

        is MusicLibraryContent.Servers -> {
            ServerList(content.servers, onAction)
        }

        is MusicLibraryContent.Entries -> {
            if (content.entries.isEmpty()) {
                LibraryMessage(text = stringResource(R.string.music_library_empty))
            } else {
                scrolls.SaveableStateProvider(uiState.folderId.orEmpty()) { EntryList(content.entries, onAction) }
            }
        }
    }
}

@Composable
private fun ServerList(
    servers: List<MusicServer>,
    onAction: (MusicLibraryAction) -> Unit,
) = LazyColumn(modifier = Modifier.fillMaxSize()) {
    items(servers, key = { it.id }) { server ->
        LibraryRow(
            icon = Lucide.Music,
            title = server.name,
            onClick = { onAction(MusicLibraryAction.OpenServer(server)) },
        )
    }
}

@Composable
private fun EntryList(
    entries: List<LibraryEntry>,
    onAction: (MusicLibraryAction) -> Unit,
) {
    val listState = rememberLazyListState()
    PageButtonsFrame(scroll = listState, modifier = Modifier.fillMaxSize()) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            if (entries.any { it is LibraryEntry.Track && it.playable }) {
                item(key = "play-all") { PlayAllRow(onAction) }
            }
            items(entries, key = { it.id }) { entry ->
                when (entry) {
                    is LibraryEntry.Folder -> {
                        LibraryRow(
                            icon = Lucide.Folder,
                            title = entry.title,
                            onClick = { onAction(MusicLibraryAction.OpenFolder(entry)) },
                        )
                    }

                    is LibraryEntry.Track -> {
                        LibraryRow(
                            icon = Lucide.Music,
                            title = entry.title,
                            subtitle =
                                if (entry.playable) entry.artist else stringResource(R.string.music_library_unplayable),
                            enabled = entry.playable,
                            onClick = { onAction(MusicLibraryAction.Play(entry)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayAllRow(onAction: (MusicLibraryAction) -> Unit) =
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = FemtoDimens.CardSectionGap),
        horizontalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
    ) {
        LibraryButton(
            icon = Lucide.Play,
            text = stringResource(R.string.music_library_play_all),
            onClick = { onAction(MusicLibraryAction.PlayAll(shuffle = false)) },
            modifier = Modifier.weight(1f),
        )
        LibraryButton(
            icon = Lucide.Shuffle,
            text = stringResource(R.string.music_shuffle),
            onClick = { onAction(MusicLibraryAction.PlayAll(shuffle = true)) },
            modifier = Modifier.weight(1f),
        )
    }

@Composable
private fun LibraryButton(
    icon: ImageVector,
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) = FilledTonalButton(onClick = onClick, modifier = modifier.heightIn(min = FemtoDimens.MinTouchTarget)) {
    FemtoIcon(imageVector = icon, contentDescription = null, modifier = Modifier.size(FemtoDimens.ControlIconSize))
    Text(
        text = text,
        style = MaterialTheme.typography.drawerBody(),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 10.dp),
    )
}

@Composable
private fun LibraryRow(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
) = Row(
    modifier =
        modifier
            .fillMaxWidth()
            .heightIn(min = RowMinHeight)
            .clip(MaterialTheme.shapes.medium)
            .clickable(enabled = enabled, onClick = onClick)
            .alpha(if (enabled) 1f else UNPLAYABLE_ALPHA)
            .padding(horizontal = FemtoDimens.CardPaddingCompact),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
) {
    FemtoIcon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(FemtoDimens.ControlIconSize),
    )
    Column(modifier = Modifier.weight(1f)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.contentDirection(),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        subtitle?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.drawerBody().contentDirection(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LibraryMessage(
    text: String?,
    modifier: Modifier = Modifier,
    hint: String? = null,
    busy: Boolean = false,
    onRetry: (() -> Unit)? = null,
) = Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    Column(
        modifier = Modifier.widthIn(max = MessageMaxWidth),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
    ) {
        if (busy) CircularProgressIndicator()
        text?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
        }
        hint?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.cardCtaHint(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        onRetry?.let {
            FilledTonalButton(onClick = it, modifier = Modifier.heightIn(min = FemtoDimens.MinTouchTarget)) {
                Text(text = stringResource(R.string.drawer_retry), style = MaterialTheme.typography.drawerBody())
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun MusicLibraryPanelPreview() =
    FemtoTheme {
        MusicLibraryPanel(
            uiState =
                MusicLibraryUiState(
                    title = "Playlists",
                    canGoBack = true,
                    content =
                        MusicLibraryContent.Entries(
                            listOf(
                                LibraryEntry.Folder("1", "Road trip"),
                                LibraryEntry.Track(
                                    "2",
                                    "Midnight Drive",
                                    "The Wayfinders",
                                    null,
                                    "",
                                    null,
                                    "audio/flac",
                                ),
                                LibraryEntry.Track("3", "Studio Tape", "The Wayfinders", null, "", null, "audio/x-dsd"),
                            ),
                        ),
                ),
            onAction = {},
            onClose = {},
        )
    }
