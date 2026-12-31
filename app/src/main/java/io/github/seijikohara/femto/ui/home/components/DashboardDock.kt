package io.github.seijikohara.femto.ui.home.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.graphics.drawable.toBitmap
import com.composables.icons.lucide.Bluetooth
import com.composables.icons.lucide.Globe
import com.composables.icons.lucide.LayoutGrid
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Mic
import com.composables.icons.lucide.Music
import com.composables.icons.lucide.Navigation
import com.composables.icons.lucide.Phone
import com.composables.icons.lucide.RotateCcw
import com.composables.icons.lucide.Settings
import com.composables.icons.lucide.Tent
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.DockPosition
import io.github.seijikohara.femto.data.display.DockWidth
import io.github.seijikohara.femto.data.dock.DockNavId
import io.github.seijikohara.femto.data.dock.DockStatusId
import io.github.seijikohara.femto.data.dock.mergeVisibleOrder
import io.github.seijikohara.femto.data.music.MusicApp
import io.github.seijikohara.femto.data.system.SystemStatus
import io.github.seijikohara.femto.data.volume.MediaVolume
import io.github.seijikohara.femto.ui.common.EditChip
import io.github.seijikohara.femto.ui.common.EditDoneButton
import io.github.seijikohara.femto.ui.common.EditIconChipWidth
import io.github.seijikohara.femto.ui.common.FemtoDividerLength
import io.github.seijikohara.femto.ui.common.FemtoHorizontalDivider
import io.github.seijikohara.femto.ui.common.FemtoVerticalDivider
import io.github.seijikohara.femto.ui.common.GlassConfig
import io.github.seijikohara.femto.ui.common.PanelIconButtonShape
import io.github.seijikohara.femto.ui.common.RemoveBadge
import io.github.seijikohara.femto.ui.common.ReorderDragState
import io.github.seijikohara.femto.ui.common.ReorderGrid
import io.github.seijikohara.femto.ui.common.ReorderInputs
import io.github.seijikohara.femto.ui.common.UpdateBadge
import io.github.seijikohara.femto.ui.common.glassChrome
import io.github.seijikohara.femto.ui.common.rememberEditChipWidth
import io.github.seijikohara.femto.ui.common.rememberReorderInputs
import io.github.seijikohara.femto.ui.common.reorderDrag
import io.github.seijikohara.femto.ui.home.HomeAction
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoIcon
import io.github.seijikohara.femto.ui.theme.FemtoTheme
import io.github.seijikohara.femto.ui.theme.MirroredIcons
import io.github.seijikohara.femto.ui.theme.Motion
import io.github.seijikohara.femto.ui.theme.PreviewLightDark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The dock's data-driven layout: which nav buttons and status indicators show,
 * and in what order. Sourced from `DockPreferences`
 * [io.github.seijikohara.femto.data.dock.DockPreferences] and threaded down
 * like [io.github.seijikohara.femto.ui.home.components.MapConfig] /
 * [PanelVisibility]. The defaults reproduce today's fixed dock exactly — every
 * id in its enum's declared order, nothing hidden — so a caller that omits
 * this parameter renders byte-identical to before this type existed.
 */
internal data class DockConfig(
    val navOrder: List<DockNavId> = DockNavId.entries,
    val navHidden: Set<DockNavId> = emptySet(),
    val statusOrder: List<DockStatusId> = DockStatusId.entries,
    val statusHidden: Set<DockStatusId> = emptySet(),
) {
    /** [navOrder] with [navHidden] filtered out — the buttons the dock actually renders. */
    val visibleNav: List<DockNavId> get() = navOrder.filterNot { it in navHidden }

    /** [statusOrder] with [statusHidden] filtered out — the indicators the cluster actually renders. */
    val visibleStatus: List<DockStatusId> get() = statusOrder.filterNot { it in statusHidden }
}

// Keep the divider and margins, releasing one icon and gap per hidden indicator.
private fun DockMetrics.reserveFor(statusCount: Int): Dp {
    if (statusCount == 0) return 0.dp
    return statusReserve - (statusIconSize + statusGap) * (DockStatusId.entries.size - statusCount)
}

// Below this dock extent (width for the horizontal bar, height for the
// vertical rail) the read-only status cluster is dropped so the actionable
// nav — the visible buttons — keeps room to render at >=
// FemtoDimens.MinTouchTarget without clipping on portrait / narrow head
// units. Derived from the layout, not tuned to a device: the buttons, the status
// side and a little slack. Each button hidden needs one button less width before
// the cluster must yield.
private fun compactDockExtent(
    visibleNavCount: Int,
    statusCount: Int,
    metrics: DockMetrics,
): Dp = metrics.buttonSize * visibleNavCount + metrics.reserveFor(statusCount) + metrics.compactSlack

/**
 * Width past which [DockWidth.EXTENDED]'s glass stops growing and centres.
 *
 * The bar's content stops growing first: the nav cluster caps at
 * [DockMetrics.navClusterMax] and the status flank never needs more
 * than [DockMetrics.statusReserve], so any glass beyond their sum plus the inner
 * margins is empty — on an ultrawide panel the full-bleed bar read as a slab
 * of dead glass around a huddled cluster. Derived from the content, not tuned
 * to a device: re-derive by growing a constituent, never by editing a literal
 * here.
 */
internal fun extendedDockMaxWidth(
    statusCount: Int,
    metrics: DockMetrics = DockMetrics.Standard,
): Dp =
    metrics.navClusterMax +
        metrics.reserveFor(statusCount) +
        FemtoDimens.DockButtonMargin * 2

// Whether the dock renders the read-only status cluster along [extent] (the
// horizontal bar's width, the vertical rail's height): it needs an indicator left
// to show, and room to spare once the actionable nav has its own (see
// compactDockExtent). The user can hide every indicator, which drops the cluster
// and its divider at any extent — and, on the horizontal bar, releases the width
// the fit test below reserves for it.
internal fun dockShowsStatus(
    extent: Dp,
    navCount: Int,
    statusCount: Int,
    metrics: DockMetrics = DockMetrics.Standard,
): Boolean = statusCount > 0 && extent >= compactDockExtent(navCount, statusCount, metrics)

// Whether the fixed-margin (pill) horizontal dock fits [availableWidth]: each nav
// button takes its size and its two margins, plus the pill's edges, plus the status
// side when the status cluster shows.
private fun horizontalDockPillFits(
    availableWidth: Dp,
    navCount: Int,
    statusCount: Int,
    metrics: DockMetrics,
): Boolean {
    val pillButtonWidth = metrics.buttonSize + metrics.buttonMargin * 2
    val statusReserve =
        if (dockShowsStatus(availableWidth, navCount, statusCount, metrics)) metrics.reserveFor(statusCount) else 0.dp
    return pillButtonWidth * navCount + metrics.edgePadding * 2 + statusReserve <= availableWidth
}

// Whether the horizontal bar draws as the centred pill: the user's [dockWidth]
// choice first, then the fit test. Only [DockWidth.COMPACT] can reach the pill, and
// even then only where it fits — the pill is a fixed footprint, so forcing it onto
// a narrow bar clips the leading / trailing buttons below FemtoDimens.MinTouchTarget
// (AGENTS.md#automotive-overrides), while [DockWidth.EXTENDED]'s weight-shared bar
// shrinks toward that floor and never clips. So the preference can turn the pill
// OFF anywhere, but never on where the geometry says no.
//
// Called from two places: HorizontalDock picks its layout from it, and
// DashboardScaffold asks it again (through mapCreditClearsDock) to decide whether
// the freed bottom-left corner lets the map attribution sit flush there instead of
// clearing the dock. [availableWidth] is the BAR's width, never the viewport's —
// the bar floats inset by dockFloatPadding, and the scaffold subtracts that before
// calling. Feeding the two calls different widths is what drops the credit under a
// full-width bar, so both must stay on this one signature.
internal fun horizontalDockUsesPill(
    dockWidth: DockWidth,
    availableWidth: Dp,
    navCount: Int,
    statusCount: Int,
    metrics: DockMetrics = DockMetrics.Standard,
): Boolean = dockWidth == DockWidth.COMPACT && horizontalDockPillFits(availableWidth, navCount, statusCount, metrics)

// One dock nav button's icon / label / action. Shared by the horizontal bar and
// the vertical rail so the set and order stay identical; [navSpecFor] is the
// exhaustive DockNavId -> NavSpec mapping (a `when` so the compiler catches a
// destination the mapping forgets). Internal (not private) so NavSpecForTest
// can assert the mapping directly.
internal data class NavSpec(
    val icon: ImageVector,
    val labelRes: Int,
    /** Null for the button that opens its own panel beside it, the volume's. */
    val action: HomeAction?,
)

internal fun navSpecFor(id: DockNavId): NavSpec =
    when (id) {
        DockNavId.PHONE -> NavSpec(Lucide.Phone, R.string.nav_phone, HomeAction.Shortcut(AppsBarShortcut.Phone))
        DockNavId.APPS -> NavSpec(Lucide.LayoutGrid, R.string.nav_apps, HomeAction.OpenAppDrawer)
        DockNavId.MUSIC -> NavSpec(Lucide.Music, R.string.nav_music, HomeAction.Shortcut(AppsBarShortcut.Music))
        DockNavId.VOLUME -> NavSpec(MirroredIcons.SoundOn, R.string.nav_volume, action = null)
        DockNavId.NAVIGATION -> NavSpec(Lucide.Navigation, R.string.nav_navigation, HomeAction.OpenDestinations)
        DockNavId.CAMP -> NavSpec(Lucide.Tent, R.string.nav_camp, HomeAction.OpenCamp)
        DockNavId.BROWSER -> NavSpec(Lucide.Globe, R.string.nav_browser, HomeAction.OpenBrowser)
        DockNavId.ASSISTANT -> NavSpec(Lucide.Mic, R.string.nav_assistant, HomeAction.OpenAssistant)
        DockNavId.SETTINGS -> NavSpec(Lucide.Settings, R.string.nav_settings, HomeAction.OpenSettings)
    }

/** Whether the dock is being edited: entered by a long press on it, or from the apps panel. */
internal class DockEditState {
    var editing: Boolean by mutableStateOf(false)
}

/**
 * Dashboard dock. Originally derived from the `.footer` of the retired
 * dashboard-v2 design mockup, since evolved from on-device feedback (shorter
 * height, no Home button, added cellular indicator); this composable is the
 * authoritative dock spec.
 *
 * [position] picks the hosting edge: [DockPosition.BOTTOM] / [DockPosition.TOP]
 * render the horizontal bar, [DockPosition.LEFT] / [DockPosition.RIGHT] render the
 * same content as a vertical rail of [DockMetrics.thickness] width — both as a
 * floating, rounded glass panel over the map (the host insets the dashboard
 * overlays to clear it).
 *
 *  - Equal-weight nav buttons — [DockConfig.visibleNav] (today's factory order:
 *    Phone / Apps / Music / Volume / Navigation / Camp / Browser / Assistant / Settings,
 *    nothing hidden).
 *  - A 1 dp divider separates the actionable nav from a read-only status
 *    cluster — [DockConfig.visibleStatus] (today's factory order: cellular,
 *    hidden on telephony-less units; Wi-Fi; Bluetooth; GPS reception; and an optional device
 *    battery indicator with icon over percent, charging read from the bolt
 *    glyph and accent tint).
 *  - [updateBadge] puts a dot on the Settings button, where the Updates
 *    section offers the update (the caller has already applied the parked
 *    gate, see `HomeUiState.updateBadge`).
 *
 * [metrics] sizes the whole dock ([dockMetrics] picks them from the Dock size setting).
 *
 * Iconography is the Lucide set; its stroke is lightened app-wide via FemtoIcon.
 */
@Composable
internal fun DashboardDock(
    systemStatus: SystemStatus,
    onAction: (HomeAction) -> Unit,
    modifier: Modifier = Modifier,
    position: DockPosition = DockPosition.BOTTOM,
    dockWidth: DockWidth = DockWidth.COMPACT,
    hazeState: HazeState = rememberHazeState(),
    glassConfig: GlassConfig = GlassConfig(),
    dockConfig: DockConfig = DockConfig(),
    updateBadge: Boolean = false,
    volume: MediaVolume? = null,
    edit: DockEditState = remember { DockEditState() },
    metrics: DockMetrics = DockMetrics.Standard,
    musicApp: MusicApp? = null,
    isParked: Boolean = true,
    onChooseMusicSource: (() -> Unit)? = null,
) = when (position) {
    DockPosition.BOTTOM, DockPosition.TOP -> {
        HorizontalDock(
            systemStatus = systemStatus,
            onAction = onAction,
            hazeState = hazeState,
            glassConfig = glassConfig,
            position = position,
            modifier = modifier,
            dockWidth = dockWidth,
            dockConfig = dockConfig,
            updateBadge = updateBadge,
            volume = volume,
            edit = edit,
            metrics = metrics,
            musicApp = musicApp,
            isParked = isParked,
            onChooseMusicSource = onChooseMusicSource,
        )
    }

    DockPosition.LEFT, DockPosition.RIGHT -> {
        VerticalDock(
            systemStatus = systemStatus,
            onAction = onAction,
            hazeState = hazeState,
            glassConfig = glassConfig,
            position = position,
            modifier = modifier,
            dockConfig = dockConfig,
            updateBadge = updateBadge,
            volume = volume,
            edit = edit,
            metrics = metrics,
            musicApp = musicApp,
            isParked = isParked,
            onChooseMusicSource = onChooseMusicSource,
        )
    }
}

@Composable
private fun HorizontalDock(
    systemStatus: SystemStatus,
    onAction: (HomeAction) -> Unit,
    hazeState: HazeState,
    glassConfig: GlassConfig,
    dockWidth: DockWidth,
    position: DockPosition,
    modifier: Modifier = Modifier,
    dockConfig: DockConfig = DockConfig(),
    updateBadge: Boolean = false,
    volume: MediaVolume? = null,
    edit: DockEditState = remember { DockEditState() },
    metrics: DockMetrics = DockMetrics.Standard,
    musicApp: MusicApp? = null,
    isParked: Boolean = true,
    onChooseMusicSource: (() -> Unit)? = null,
) {
    val visibleNav = dockConfig.visibleNav
    // Read the available width before committing to a layout. The fixed-margin
    // pill is a fixed footprint: on a wide dock it fits and reads as a compact,
    // centred glass pill, but on the reference 853 dp head unit or a portrait
    // phone the nav buttons + status cluster overflow it and the glass clips the
    // leading / trailing items. When the pill would overflow — or the user asked
    // for DockWidth.EXTENDED — take the weight-shared layout that shrinks the nav
    // toward FemtoDimens.MinTouchTarget so every button stays reachable and nothing
    // clips (AGENTS.md#automotive-overrides, AGENTS.md#launcher-behavior); see
    // horizontalDockUsesPill. The same choice sizes the glass: the pill wraps its
    // content (DashboardScaffold centres it), the fallback fills the width so the
    // weight distribution has room.
    BoxWithConstraints(modifier = modifier) {
        // Below the threshold the read-only status cluster yields so the actionable
        // nav keeps room, and an emptied cluster drops at any width — see
        // dockShowsStatus. Applied in both layouts.
        val showStatusCluster = dockShowsStatus(maxWidth, visibleNav.size, dockConfig.visibleStatus.size, metrics)
        val extendedWidth = extendedDockMaxWidth(if (showStatusCluster) dockConfig.visibleStatus.size else 0, metrics)
        val usesPill =
            horizontalDockUsesPill(dockWidth, maxWidth, visibleNav.size, dockConfig.visibleStatus.size, metrics)
        // Long-pressing a nav button other than Music enters edit mode (see
        // HorizontalDockEditor), which keeps everything inside the bar: the tiles
        // take the nav's place and Reset dock / Done the status cluster's. Where
        // one row cannot hold them the bar grows toward the map while editing.
        // Done or the back gesture exits.
        BackHandler(enabled = edit.editing) { edit.editing = false }

        Surface(
            // Floating rounded glass bar: transparent + glassChrome (rounded clip +
            // the frosted backdrop) so it reads as a panel over the full-bleed map
            // like the cards. The pill wraps its content; the fallback fills the
            // width. On the Live backend the blur falls back to the tint.
            modifier =
                Modifier
                    // The bar's height at rest; only edit mode grows it, by whole
                    // rows of tiles (HorizontalDockEditor).
                    .heightIn(min = metrics.thickness)
                    .then(
                        if (usesPill) {
                            Modifier
                        } else {
                            // Fill the inset band up to the content-derived cap; the
                            // scaffold's centre alignment centres a capped bar the same
                            // way it centres the pill (see extendedDockMaxWidth).
                            Modifier.widthIn(max = extendedWidth).fillMaxWidth()
                        },
                    ).glassChrome(MaterialTheme.shapes.large, hazeState, glassConfig),
            color = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            // Entering and leaving edit mode dissolves the bar's content in place.
            // Both layers hold to the hosting edge, the one a grown bar grows from,
            // so the normal row fades where it rests.
            Motion.ContentCrossfade(
                targetState = edit.editing,
                label = "dockEdit",
                contentAlignment = dockAlignment(position),
            ) { editBar ->
                if (editBar) {
                    HorizontalDockEditor(
                        dockConfig = dockConfig,
                        // The bar's content width: all the room there is for a pill,
                        // which wraps, up to the cap for the fallback, which fills.
                        width =
                            (
                                if (usesPill) {
                                    maxWidth
                                } else {
                                    minOf(maxWidth, extendedWidth)
                                }
                            ) -
                                FemtoDimens.DockButtonMargin * 2,
                        fill = !usesPill,
                        thickness = metrics.thickness,
                        onAction = onAction,
                        onDone = { edit.editing = false },
                    )
                } else if (usesPill) {
                    // Fixed-margin pill: each button reserves its margin on both
                    // sides, so adjacent buttons sit two margins apart and the first /
                    // last button sits one margin from the bar edge. The row wraps its
                    // content; DashboardScaffold centres the pill. The bar's thickness
                    // centres the row vertically.
                    Row(
                        modifier = Modifier.height(metrics.thickness).padding(horizontal = metrics.edgePadding),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        visibleNav.forEach { id ->
                            key(id) {
                                EditableNavButton(
                                    id = id,
                                    onAction = onAction,
                                    onEnterEdit = { edit.editing = true },
                                    modifier = Modifier
                                        .padding(
                                            horizontal = metrics.buttonMargin,
                                        ).width(metrics.buttonSize),
                                    updateBadge = updateBadge,
                                    volume = volume,
                                    metrics = metrics,
                                    musicApp = musicApp,
                                    isParked = isParked,
                                    onChooseMusicSource = onChooseMusicSource,
                                )
                            }
                        }
                        if (showStatusCluster) {
                            HorizontalDockDivider()
                            StatusCluster(
                                status = systemStatus,
                                vertical = false,
                                order = dockConfig.visibleStatus,
                                onAction = onAction,
                                modifier = Modifier.padding(horizontal = FemtoDimens.DockButtonMargin),
                                metrics = metrics,
                            )
                        }
                    }
                } else {
                    // Weight-shared fallback: the bar fills the width and the nav buttons
                    // share it equally, shrinking toward MinTouchTarget rather than
                    // clipping. The inner 24 dp padding keeps the end buttons off the
                    // glass's rounded corners.
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(metrics.thickness)
                                .padding(horizontal = DockInnerPadding),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // The slot competing with the status cluster for width; centred so
                        // the capped cluster below sits in the middle of its share instead
                        // of hugging the leading edge on a wide dock.
                        Box(
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(
                                // Fill the slot up to the cap: a normal / narrow dock's slot is
                                // already under the cap (no-op, buttons still fill it via
                                // weight); an ultrawide dock's slot is clamped so the buttons
                                // stay a comfortable cluster instead of spreading edge to edge.
                                modifier =
                                    Modifier
                                        .widthIn(max = metrics.navClusterMax)
                                        .fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                // Each button takes an equal weight so the nav row shares the
                                // width and shrinks toward FemtoDimens.MinTouchTarget instead of
                                // clipping when the row is narrow.
                                visibleNav.forEach { id ->
                                    key(id) {
                                        EditableNavButton(
                                            id = id,
                                            onAction = onAction,
                                            onEnterEdit = { edit.editing = true },
                                            modifier = Modifier.weight(1f),
                                            updateBadge = updateBadge,
                                            volume = volume,
                                            metrics = metrics,
                                            musicApp = musicApp,
                                            isParked = isParked,
                                            onChooseMusicSource = onChooseMusicSource,
                                        )
                                    }
                                }
                            }
                        }
                        if (showStatusCluster) {
                            HorizontalDockDivider()
                            StatusCluster(
                                status = systemStatus,
                                vertical = false,
                                order = dockConfig.visibleStatus,
                                onAction = onAction,
                                modifier = Modifier.padding(start = 20.dp),
                                metrics = metrics,
                            )
                        }
                    }
                }
            }
        }
    }
}

// The same dock content turned 90 degrees: nav buttons share the height, the
// status cluster stacks beneath them, and the divider faces the dashboard.
@Composable
private fun VerticalDock(
    systemStatus: SystemStatus,
    onAction: (HomeAction) -> Unit,
    hazeState: HazeState,
    glassConfig: GlassConfig,
    position: DockPosition,
    modifier: Modifier = Modifier,
    dockConfig: DockConfig = DockConfig(),
    updateBadge: Boolean = false,
    volume: MediaVolume? = null,
    edit: DockEditState = remember { DockEditState() },
    metrics: DockMetrics = DockMetrics.Standard,
    musicApp: MusicApp? = null,
    isParked: Boolean = true,
    onChooseMusicSource: (() -> Unit)? = null,
) {
    val visibleNav = dockConfig.visibleNav
    // Long-pressing a nav button other than Music enters edit mode (see
    // VerticalDockEditor), which keeps everything inside the rail: the tiles take
    // the nav's place and Reset dock / Done the status cluster's. Where one column
    // cannot hold them the rail grows toward the map while editing. Done or the
    // back gesture exits.
    BackHandler(enabled = edit.editing) { edit.editing = false }
    Surface(
        // Floating rounded glass rail, mirroring HorizontalDock on the width; on the
        // Live backend the blur falls back to the tint.
        modifier =
            modifier
                // The rail's width at rest; only edit mode grows it, by whole
                // columns of tiles (VerticalDockEditor).
                .widthIn(min = metrics.thickness)
                .glassChrome(MaterialTheme.shapes.large, hazeState, glassConfig),
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        // Both branches take the cluster gate from this one measured height, so edit
        // mode cannot grow a cluster the rail drops at rest: below compactDockExtent
        // the nav keeps the height either way (see dockShowsStatus). The rail's inner
        // margin sits here rather than on each branch for the same reason — the height
        // measured is the height the content gets.
        BoxWithConstraints(modifier = Modifier.fillMaxHeight().padding(vertical = DockInnerPadding)) {
            val showStatusCluster = dockShowsStatus(maxHeight, visibleNav.size, dockConfig.visibleStatus.size, metrics)
            // Entering and leaving edit mode dissolves the rail's content in place.
            // Both layers hold to the hosting edge, the one a grown rail grows from,
            // so the normal column fades where it rests.
            Motion.ContentCrossfade(
                targetState = edit.editing,
                label = "dockEdit",
                contentAlignment = dockAlignment(position),
            ) { editRail ->
                if (editRail) {
                    VerticalDockEditor(
                        dockConfig = dockConfig,
                        height = maxHeight,
                        onAction = onAction,
                        onDone = { edit.editing = false },
                        // The tiles keep the middle of a rail wider than they are.
                        modifier =
                            Modifier
                                .fillMaxHeight()
                                .padding(horizontal = (metrics.thickness - DockEditTileSize) / 2),
                    )
                } else {
                    Column(
                        modifier = Modifier.width(metrics.thickness).fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        // The slot competing with the status cluster for height; centred so
                        // the capped cluster below sits in the middle of its share instead
                        // of hugging the leading edge on a tall rail — mirrors the
                        // horizontal bar's weight-shared fallback, turned 90 degrees.
                        Box(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                // Fill the slot up to the cap — see the horizontal bar's
                                // matching comment above for the rationale.
                                modifier =
                                    Modifier
                                        .heightIn(max = metrics.navClusterMax)
                                        .fillMaxHeight(),
                                verticalArrangement = Arrangement.SpaceBetween,
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                // The same equal-weight sharing as the horizontal bar's fallback,
                                // on the height instead of the width.
                                visibleNav.forEach { id ->
                                    key(id) {
                                        EditableNavButton(
                                            id = id,
                                            onAction = onAction,
                                            onEnterEdit = { edit.editing = true },
                                            modifier = Modifier.weight(1f),
                                            updateBadge = updateBadge,
                                            volume = volume,
                                            metrics = metrics,
                                            musicApp = musicApp,
                                            isParked = isParked,
                                            onChooseMusicSource = onChooseMusicSource,
                                        )
                                    }
                                }
                            }
                        }
                        if (showStatusCluster) {
                            VerticalDockDivider()
                            StatusCluster(
                                status = systemStatus,
                                vertical = true,
                                order = dockConfig.visibleStatus,
                                onAction = onAction,
                                modifier = Modifier.padding(top = 20.dp),
                                metrics = metrics,
                            )
                        }
                    }
                }
            }
        }
    }
}

// The seam divider between the horizontal bar's actionable nav and the read-only
// status cluster. One thin, low-alpha rule; the color + thickness recipe itself
// lives in FemtoVerticalDivider so it is not re-copied here. Its length is
// [FemtoDividerLength].
@Composable
private fun HorizontalDockDivider(modifier: Modifier = Modifier) =
    FemtoVerticalDivider(
        modifier =
            modifier
                .padding(start = 4.dp)
                .height(FemtoDividerLength),
    )

// [HorizontalDockDivider]'s counterpart for the vertical rail, turned 90 degrees.
@Composable
private fun VerticalDockDivider(modifier: Modifier = Modifier) =
    FemtoHorizontalDivider(
        modifier =
            modifier
                .padding(top = 4.dp)
                .width(FemtoDividerLength),
    )

// The name under a large dock's icon: it shrinks a step or two for a long word
// ("ナビゲーション") rather than losing its end.
private val DockLabelSizes = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 16.sp, stepSize = 1.sp)

@Composable
private fun NavButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    // Accessibility-service description of the long-click action (e.g. "double-tap
    // and hold to Edit dock"); combinedClickable already exposes the action itself,
    // this just names it instead of leaving TalkBack to announce a generic "long click".
    onLongClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    // Whether the update dot (UpdateBadge) shows on the icon; null on a button
    // that never carries it, which then lays out without the badge's slot.
    updateBadge: Boolean? = null,
    // The visible name under the icon; [description] already names the button to
    // accessibility services.
    label: String? = null,
    metrics: DockMetrics = DockMetrics.Standard,
    iconContent: (@Composable () -> Unit)? = null,
    // A popup anchored to this same Box, such as the volume panel.
    menu: @Composable () -> Unit = {},
) = Box(
    // The minimum floor keeps every tap target legal in both orientations; the
    // hosting bar / rail stretches the free axis through the weight.
    modifier =
        modifier
            .defaultMinSize(minWidth = FemtoDimens.MinTouchTarget, minHeight = FemtoDimens.MinTouchTarget)
            .clip(PanelIconButtonShape)
            .combinedClickable(onLongClick = onLongClick, onLongClickLabel = onLongClickLabel, onClick = onClick)
            .semantics { contentDescription = description },
    contentAlignment = Alignment.Center,
) {
    val glyph: @Composable () -> Unit = iconContent ?: {
        FemtoIcon(
            imageVector = icon,
            contentDescription = null,
            tint = with(MaterialTheme.colorScheme) { if (metrics.prominent) onSurface else onSurfaceVariant },
            modifier = Modifier.size(metrics.glyphSize),
        )
    }
    val badgedGlyph: @Composable () -> Unit = {
        // The slot stays while the dot comes and goes, so only the dot fades: the
        // box sizes to the glyph and draws nothing else, and the glyph sits where it
        // sits without it.
        if (updateBadge != null) {
            BadgedBox(badge = { Motion.Presence(visible = updateBadge) { UpdateBadge() } }) { glyph() }
        } else {
            glyph()
        }
    }
    if (label == null) {
        badgedGlyph()
    } else {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            badgedGlyph()
            Text(
                text = label,
                autoSize = DockLabelSizes,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 2.dp).clearAndSetSemantics {},
            )
        }
    }
    menu()
}

/**
 * A dock nav button in normal mode: a tap dispatches [id]'s launch action
 * ([navSpecFor]); Music's parked-only long press opens the source picker,
 * and other buttons enter edit mode ([onEnterEdit]), where drag reorders and a × badge hides — the same edit-mode interaction the
 * drawer's pinned dock uses (see [HorizontalDockEditor] and, on a rail,
 * [VerticalDockEditor]). This replaces the former
 * long-press dropdown. `combinedClickable` (not a second gesture detector
 * layered over the tap) is the reliable tap-vs-long-press split here — see
 * [NavButton] — so the gesture never leaks through to the map behind or fires a
 * spurious launch; it also exposes the long click to accessibility services for
 * free, which [NavButton]'s `onLongClickLabel` then names.
 */
@Composable
private fun EditableNavButton(
    id: DockNavId,
    onAction: (HomeAction) -> Unit,
    onEnterEdit: () -> Unit,
    modifier: Modifier = Modifier,
    updateBadge: Boolean = false,
    volume: MediaVolume? = null,
    metrics: DockMetrics = DockMetrics.Standard,
    musicApp: MusicApp? = null,
    isParked: Boolean = true,
    onChooseMusicSource: (() -> Unit)? = null,
) {
    val spec = navSpecFor(id)
    val name = musicApp?.label?.takeIf { id == DockNavId.MUSIC } ?: stringResource(spec.labelRes)
    val volumePopup = remember { VolumePopupState() }
    NavButton(
        // The button shows a mute without opening the panel.
        icon = if (id == DockNavId.VOLUME && volume?.muted == true) MirroredIcons.SoundOff else spec.icon,
        description = name,
        onClick = { spec.action?.let(onAction) ?: volumePopup.toggle() },
        modifier = modifier,
        onLongClickLabel = stringResource(if (id == DockNavId.MUSIC) R.string.nav_music else R.string.dock_edit),
        onLongClick =
            when {
                id != DockNavId.MUSIC -> onEnterEdit
                isParked -> onChooseMusicSource
                else -> null
            },
        // The update is offered in Settings (its Updates section), so the dot
        // marks the button that leads there.
        updateBadge = updateBadge.takeIf { id == DockNavId.SETTINGS },
        label = name.takeIf { metrics.prominent },
        metrics = metrics,
        iconContent =
            if (id == DockNavId.MUSIC) {
                { MusicDockIcon(app = musicApp, metrics = metrics) }
            } else {
                null
            },
    ) {
        if (id == DockNavId.VOLUME && volume != null) {
            VolumePopup(
                expanded = volumePopup.expanded,
                volume = volume,
                onStep = { onAction(HomeAction.StepVolume(it)) },
                onDismiss = volumePopup::close,
            )
        }
    }
}

@Composable
private fun MusicDockIcon(
    app: MusicApp?,
    metrics: DockMetrics,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val iconSize = with(LocalDensity.current) { metrics.glyphSize.roundToPx() }
    var bitmap by remember(context, app?.packageName, iconSize) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(context, app?.packageName, iconSize) {
        bitmap =
            app?.let {
                withContext(Dispatchers.IO) {
                    runCatching {
                        context.packageManager
                            .getApplicationIcon(it.packageName)
                            .toBitmap(width = iconSize, height = iconSize)
                            .asImageBitmap()
                    }.getOrNull()
                }
            }
    }
    val icon = bitmap
    if (icon != null) {
        Image(bitmap = icon, contentDescription = null, modifier = modifier.size(metrics.glyphSize))
    } else {
        FemtoIcon(
            imageVector = Lucide.Music,
            contentDescription = null,
            tint = with(MaterialTheme.colorScheme) { if (metrics.prominent) onSurface else onSurfaceVariant },
            modifier = modifier.size(metrics.glyphSize),
        )
    }
}

/**
 * The horizontal bar's edit mode, all inside the bar: the nav buttons as
 * reorderable icon tiles with × (hide) badges in the nav's place, and Reset dock
 * and Done in the status cluster's place at the bar's end. Long-pressing a nav
 * button enters it (see [EditableNavButton]); dragging a tile reorders, across
 * rows too (committed as a new full nav order via [HomeAction.SetDockNavOrder],
 * hidden ids kept at their slots); the × hides ([HomeAction.HideDockNav]); Reset
 * dock restores the default order and visibility of the nav AND the status
 * cluster ([HomeAction.ResetDock]); Done ([onDone]) or the back gesture leaves.
 *
 * [dockEditLayout] fits the tiles and the actions into [width], the bar's content
 * width: one row at the bar's own height wherever it holds them, the tiles' gap
 * shrunk toward its minimum and the actions labelled where the labels fit, else
 * icons alone. Where one row cannot hold them, the tiles wrap and the bar grows by
 * whole rows toward the map while editing, the actions at the end of the last row
 * or in a row of their own below the tiles. [fill] spreads a one-row bar over the
 * width and centres the tiles in their share, as the weight-shared bar does;
 * without it the row wraps its content, as the pill does. The drag / × primitives
 * ([reorderDrag] / [RemoveBadge]) are the drawer pinned dock's.
 */
@Composable
private fun HorizontalDockEditor(
    dockConfig: DockConfig,
    width: Dp,
    fill: Boolean,
    thickness: Dp,
    onAction: (HomeAction) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reorder = rememberDockNavReorder(dockConfig, onAction)
    val tileCount = reorder.order.size
    val layout =
        dockEditLayout(
            width = width,
            tileCount = tileCount,
            labelledActions =
                rememberEditChipWidth(stringResource(R.string.settings_reset_dock)) + DockEditActionGap +
                    rememberEditChipWidth(stringResource(R.string.edit_done)),
            iconActions = EditIconChipWidth * 2 + DockEditActionGap,
        )
    // The grid's pitch in whole pixels, as DockEditTileGrid places the tiles, so a
    // drag steps exactly one slot. A single row steps along x only: the held tile
    // stays in its row.
    val pitch = with(LocalDensity.current) { (DockEditTileSize.roundToPx() + layout.gap.roundToPx()).toFloat() }
    val grid =
        ReorderGrid(
            perLine = layout.columns,
            stepX = pitch,
            stepY = if (layout.tileRows(tileCount) > 1) pitch else 0f,
        )
    val tiles: @Composable (Modifier) -> Unit = { tilesModifier ->
        DockEditTileGrid(perLine = layout.columns, gap = layout.gap, modifier = tilesModifier) {
            reorder.order.forEach { id ->
                key(id) { DockNavEditTile(id = id, reorder = reorder, grid = grid, onAction = onAction) }
            }
        }
    }
    val actions: @Composable () -> Unit = {
        DockEditActions(
            labelled = layout.labelled,
            onReset = { onAction(HomeAction.ResetDock) },
            onDone = onDone,
        )
    }
    when {
        layout.oneRow(tileCount) -> {
            Row(
                modifier =
                    modifier
                        .then(if (fill) Modifier.fillMaxWidth() else Modifier)
                        .height(thickness)
                        .padding(horizontal = FemtoDimens.DockButtonMargin),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = (if (fill) Modifier.weight(1f) else Modifier).aboveActionsWhileDragging(reorder),
                    contentAlignment = Alignment.Center,
                ) {
                    tiles(Modifier)
                }
                DockEditSeparator()
                actions()
            }
        }

        layout.actionsOwnRow -> {
            Column(
                modifier = modifier.fillMaxWidth().padding(horizontal = FemtoDimens.DockButtonMargin),
                verticalArrangement = Arrangement.spacedBy(layout.gap),
                horizontalAlignment = Alignment.End,
            ) {
                tiles(Modifier.align(Alignment.Start).aboveActionsWhileDragging(reorder))
                actions()
            }
        }

        else -> {
            // The last row of tiles is short enough for the actions to end it.
            Box(modifier = modifier.fillMaxWidth().padding(horizontal = FemtoDimens.DockButtonMargin)) {
                tiles(Modifier.align(Alignment.TopStart).aboveActionsWhileDragging(reorder))
                Row(
                    modifier = Modifier.align(Alignment.BottomEnd).height(DockEditTileSize),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DockEditSeparator()
                    actions()
                }
            }
        }
    }
}

// The hairline between the edit tiles and the edit actions where the two share a
// row, or a column with [inColumn] (the rail): the normal dock's nav / status
// seam, centred in DockEditSeparatorSpan along the line.
@Composable
private fun DockEditSeparator(
    modifier: Modifier = Modifier,
    inColumn: Boolean = false,
) = Box(
    modifier =
        modifier.then(
            if (inColumn) Modifier.height(DockEditSeparatorSpan) else Modifier.width(DockEditSeparatorSpan),
        ),
    contentAlignment = Alignment.Center,
) {
    if (inColumn) {
        FemtoHorizontalDivider(modifier = Modifier.width(FemtoDividerLength))
    } else {
        FemtoVerticalDivider(modifier = Modifier.height(FemtoDividerLength))
    }
}

// The dock's edit actions: Reset dock, which restores the default dock (nav AND
// status, HomeAction.ResetDock), and Done, which leaves edit mode. [labelled] or
// icons alone, which then name themselves to accessibility services; side by side,
// or one above the other where [stacked] (the foot of a rail's column).
@Composable
private fun DockEditActions(
    labelled: Boolean,
    onReset: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    stacked: Boolean = false,
) {
    val actions: @Composable () -> Unit = {
        EditChip(
            icon = Lucide.RotateCcw,
            label = stringResource(R.string.settings_reset_dock),
            container = MaterialTheme.colorScheme.surfaceContainerHighest,
            content = MaterialTheme.colorScheme.onSurface,
            onClick = onReset,
            labelShown = labelled,
        )
        EditDoneButton(onClick = onDone, labelShown = labelled)
    }
    if (stacked) {
        Column(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(DockEditActionGap),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) { actions() }
    } else {
        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(DockEditActionGap),
            verticalAlignment = Alignment.CenterVertically,
        ) { actions() }
    }
}

/**
 * The edit mode's working nav order and its in-flight drag, shared by the bar's
 * editor and the rail's editor: a drop commits the new full nav order
 * ([HomeAction.SetDockNavOrder]), hidden ids kept at their slots.
 */
private class DockNavReorder(
    val order: SnapshotStateList<DockNavId>,
    val drag: ReorderDragState<DockNavId>,
    val inputs: State<ReorderInputs<DockNavId, DockNavId>>,
)

// The tiles' zIndex orders the held tile above its neighbours only within the
// tile grid. A drag past the last slot keeps the tile under the finger, over the
// edit actions beside or below the grid, so while a tile is held the whole grid
// draws above them.
private fun Modifier.aboveActionsWhileDragging(reorder: DockNavReorder): Modifier =
    zIndex(if (reorder.drag.draggingKey != null) 1f else 0f)

@Composable
private fun rememberDockNavReorder(
    dockConfig: DockConfig,
    onAction: (HomeAction) -> Unit,
): DockNavReorder {
    val visible = remember(dockConfig.navOrder, dockConfig.navHidden) { dockConfig.visibleNav }
    val order = remember(visible) { visible.toMutableStateList() }
    val drag = remember { ReorderDragState<DockNavId>() }
    val inputs =
        rememberReorderInputs(
            order = order,
            keyOf = { it },
            revertTo = visible,
            onCommit = { ids: List<DockNavId> ->
                onAction(
                    HomeAction.SetDockNavOrder(mergeVisibleOrder(dockConfig.navOrder, dockConfig.navHidden, ids)),
                )
            },
        )
    return remember(order, drag, inputs) { DockNavReorder(order, drag, inputs) }
}

/**
 * The side rail's edit mode, all inside the rail: [HorizontalDockEditor] turned
 * 90 degrees. The nav buttons become reorderable icon tiles with × (hide) badges
 * in the nav's place, and Reset dock and Done take the status cluster's place at
 * the rail's bottom end; dragging a tile reorders, across columns too; Done
 * ([onDone]) or the back gesture leaves.
 *
 * [railEditLayout] fits the tiles and the actions into [height], the rail's content
 * height: one column at the rail's own width wherever it holds them, the tiles'
 * gap shrunk toward its minimum and the actions stacked as icons at the column's
 * foot. Where one column cannot hold them, the tiles wrap column by column and the
 * rail grows by whole columns toward the map while editing, the actions at the
 * foot of the last column or in a row across the columns' feet, labelled where the
 * labels fit.
 */
@Composable
private fun VerticalDockEditor(
    dockConfig: DockConfig,
    height: Dp,
    onAction: (HomeAction) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reorder = rememberDockNavReorder(dockConfig, onAction)
    val tileCount = reorder.order.size
    val layout =
        railEditLayout(
            height = height,
            tileCount = tileCount,
            labelledActions =
                rememberEditChipWidth(stringResource(R.string.settings_reset_dock)) + DockEditActionGap +
                    rememberEditChipWidth(stringResource(R.string.edit_done)),
            iconActions = EditIconChipWidth * 2 + DockEditActionGap,
        )
    // The grid's pitch in whole pixels, as DockEditTileGrid places the tiles, so a
    // drag steps exactly one slot. A single column steps along y only: the held
    // tile stays in its column.
    val pitch = with(LocalDensity.current) { (DockEditTileSize.roundToPx() + layout.gap.roundToPx()).toFloat() }
    val grid =
        ReorderGrid(
            perLine = layout.rows,
            stepX = if (layout.tileColumns(tileCount) > 1) pitch else 0f,
            stepY = pitch,
            byColumn = true,
        )
    Box(modifier = modifier) {
        DockEditTileGrid(
            perLine = layout.rows,
            gap = layout.gap,
            byColumn = true,
            modifier = Modifier.align(Alignment.TopStart).aboveActionsWhileDragging(reorder),
        ) {
            reorder.order.forEach { id ->
                key(id) { DockNavEditTile(id = id, reorder = reorder, grid = grid, onAction = onAction) }
            }
        }
        if (layout.actionsOwnRow) {
            DockEditActions(
                labelled = layout.labelled,
                onReset = { onAction(HomeAction.ResetDock) },
                onDone = onDone,
                modifier = Modifier.align(Alignment.BottomEnd),
            )
        } else {
            // The last column's tiles leave its foot the room for the actions.
            Column(
                modifier = Modifier.align(Alignment.BottomEnd).width(DockEditTileSize),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                DockEditSeparator(inColumn = true)
                DockEditActions(
                    labelled = false,
                    onReset = { onAction(HomeAction.ResetDock) },
                    onDone = onDone,
                    stacked = true,
                )
            }
        }
    }
}

/**
 * One edit tile: [id]'s nav icon under a × (hide) badge, sized to the tap-target
 * floor, the badge inside the tile's own square. A plain press-drag moves it
 * through [grid] (no second long-press: the dock is already in edit mode, and
 * nothing scrolls to compete); the held tile rides above its neighbours and
 * follows the finger along the axes [grid] moves on. Callers key each tile on
 * [id], not on its position: without the key a mid-drag reorder rebinds each
 * tile's pointerInput to a new id, restarting the gesture coroutine so the drag
 * ends without onDragEnd — the reorder is never committed and reverts on exit.
 */
@Composable
private fun DockNavEditTile(
    id: DockNavId,
    reorder: DockNavReorder,
    grid: ReorderGrid,
    onAction: (HomeAction) -> Unit,
    modifier: Modifier = Modifier,
) = Box(
    modifier =
        modifier
            .size(DockEditTileSize)
            .testTag(DashboardTags.DOCK_EDIT_TILE)
            .zIndex(if (reorder.drag.draggingKey == id) 1f else 0f)
            .graphicsLayer {
                val offset = if (reorder.drag.draggingKey == id) reorder.drag.dragOffset else Offset.Zero
                translationX = offset.x
                translationY = offset.y
            }.reorderDrag(
                state = reorder.drag,
                key = id,
                inputs = reorder.inputs,
                grid = grid,
                layoutDirection = LocalLayoutDirection.current,
            ),
) {
    val spec = navSpecFor(id)
    Box(
        modifier = Modifier.fillMaxSize().clip(PanelIconButtonShape),
        contentAlignment = Alignment.Center,
    ) {
        FemtoIcon(
            imageVector = spec.icon,
            contentDescription = stringResource(spec.labelRes),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            // The standard size at either dock size: a larger icon would run under the × badge.
            modifier = Modifier.size(DockMetrics.Standard.glyphSize),
        )
    }
    RemoveBadge(
        label = stringResource(R.string.dock_hide),
        onClick = { onAction(HomeAction.HideDockNav(id)) },
        modifier = Modifier.align(Alignment.TopEnd),
    )
}

// Wide dock: the fixed-margin pill fits, so the bar wraps its content to a compact
// centred pill (the host centres it) with the full status cluster.
@PreviewLightDark
@Preview(name = "Dashboard dock", widthDp = 1280, heightDp = 64)
@Composable
private fun DashboardDockPreview() {
    FemtoTheme {
        DashboardDock(
            systemStatus =
                SystemStatus(
                    cellularConnected = true,
                    cellularSignalLevel = 3,
                    wifiConnected = true,
                    wifiSignalLevel = 4,
                    bluetoothEnabled = true,
                    bluetoothConnected = true,
                    batteryPercent = 78,
                    charging = true,
                    gpsFixed = true,
                    gpsSatelliteCount = 9,
                ),
            onAction = {},
        )
    }
}

// The reference 853 dp 5:3 head unit: the fixed pill would overflow (the eight
// buttons + status cluster exceed the width — the regression that clipped the
// battery indicator), so the bar falls back to the weight-shared layout and keeps
// every button and the whole status cluster visible.
@PreviewLightDark
@Preview(name = "Dashboard dock (head unit)", widthDp = 853, heightDp = 64)
@Composable
private fun DashboardDockHeadUnitPreview() {
    FemtoTheme {
        DashboardDock(
            systemStatus =
                SystemStatus(
                    cellularConnected = true,
                    cellularSignalLevel = 3,
                    wifiConnected = true,
                    wifiSignalLevel = 4,
                    bluetoothEnabled = true,
                    bluetoothConnected = true,
                    batteryPercent = 78,
                    charging = true,
                    gpsFixed = true,
                    gpsSatelliteCount = 9,
                ),
            onAction = {},
        )
    }
}

// Narrow portrait head unit: the fixed pill does not fit, so the bar falls back to
// the weight-shared layout; the status cluster also drops (below compactDockExtent)
// and the nav buttons share the width down toward FemtoDimens.MinTouchTarget rather
// than clipping.
@PreviewLightDark
@Preview(name = "Dashboard dock (narrow)", widthDp = 520, heightDp = 64)
@Composable
private fun DashboardDockNarrowPreview() {
    FemtoTheme {
        DashboardDock(
            systemStatus =
                SystemStatus(
                    cellularConnected = null,
                    cellularSignalLevel = null,
                    wifiConnected = true,
                    wifiSignalLevel = 2,
                    bluetoothEnabled = true,
                    bluetoothConnected = false,
                    batteryPercent = null,
                    charging = false,
                    gpsFixed = false,
                    gpsSatelliteCount = 0,
                ),
            onAction = {},
        )
    }
}

// Portrait phone mount (~400 dp): the tightest fallback — the status cluster drops
// and the nine nav buttons share the width, shrinking to keep every button visible
// (they cross below MinTouchTarget here, the sanctioned narrow-width trade-off over
// clipping — AGENTS.md#launcher-behavior).
@PreviewLightDark
@Preview(name = "Dashboard dock (portrait phone)", widthDp = 400, heightDp = 64)
@Composable
private fun DashboardDockCompactPreview() {
    FemtoTheme {
        DashboardDock(
            systemStatus =
                SystemStatus(
                    cellularConnected = true,
                    cellularSignalLevel = 2,
                    wifiConnected = true,
                    wifiSignalLevel = 3,
                    bluetoothEnabled = true,
                    bluetoothConnected = true,
                    batteryPercent = 55,
                    charging = false,
                    gpsFixed = true,
                    gpsSatelliteCount = 7,
                ),
            onAction = {},
        )
    }
}

// The reference head unit with an update on offer while parked: the Settings
// button carries the accent dot.
@PreviewLightDark
@Preview(name = "Dashboard dock (update badge)", widthDp = 853, heightDp = 64)
@Composable
private fun DashboardDockUpdateBadgePreview() {
    FemtoTheme {
        DashboardDock(
            systemStatus =
                SystemStatus(
                    cellularConnected = true,
                    cellularSignalLevel = 3,
                    wifiConnected = true,
                    wifiSignalLevel = 4,
                    bluetoothEnabled = true,
                    bluetoothConnected = true,
                    batteryPercent = 78,
                    charging = true,
                    gpsFixed = true,
                    gpsSatelliteCount = 9,
                ),
            onAction = {},
            updateBadge = true,
        )
    }
}

// Vertical rail on a tall edge: the nav buttons share the height and the status
// cluster stacks beneath them.
@PreviewLightDark
@Preview(name = "Dashboard dock (left rail)", widthDp = 64, heightDp = 800)
@Composable
private fun DashboardDockRailPreview() {
    FemtoTheme {
        DashboardDock(
            systemStatus =
                SystemStatus(
                    cellularConnected = true,
                    cellularSignalLevel = 3,
                    wifiConnected = true,
                    wifiSignalLevel = 4,
                    bluetoothEnabled = true,
                    bluetoothConnected = true,
                    batteryPercent = 78,
                    charging = true,
                    gpsFixed = true,
                    gpsSatelliteCount = 9,
                ),
            onAction = {},
            position = DockPosition.LEFT,
        )
    }
}
