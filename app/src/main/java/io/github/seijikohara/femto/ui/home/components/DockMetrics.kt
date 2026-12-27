package io.github.seijikohara.femto.ui.home.components

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.data.display.DockPosition
import io.github.seijikohara.femto.data.display.DockSize
import io.github.seijikohara.femto.ui.theme.FemtoDimens

/**
 * Every size the dock draws and measures itself by, for one [DockSize]. The layout,
 * the fit tests and the space the dashboard keeps clear all read the same instance
 * ([DashboardLayout.dock]), so they cannot disagree.
 */
@Immutable
internal data class DockMetrics(
    /** The bar's height, or the rail's width. */
    val thickness: Dp,
    /** A nav button's width in the pill, and what the fit tests count per button. */
    val buttonSize: Dp,
    /** The margin on each side of a nav button in the pill. */
    val buttonMargin: Dp,
    /** The pill's own margin before its first and after its last item. */
    val edgePadding: Dp,
    val glyphSize: Dp,
    /** The widest (rail: tallest) the weight-shared nav buttons spread. */
    val navClusterMax: Dp,
    val statusIconSize: Dp,
    val statusGap: Dp,
    /** The room the status icons and their divider need beside the buttons, rounded up. */
    val statusReserve: Dp,
    /** The dock's padding and dividers, and its headroom, before the status icons yield to the buttons. */
    val compactSlack: Dp,
    /** Names under the nav icons, larger status numbers and full-contrast glyphs. */
    val prominent: Boolean,
) {
    companion object {
        val Standard =
            DockMetrics(
                thickness = FemtoDimens.DockThickness,
                buttonSize = FemtoDimens.MinTouchTarget,
                buttonMargin = FemtoDimens.DockButtonMargin,
                edgePadding = 0.dp,
                glyphSize = 26.dp,
                navClusterMax = FemtoDimens.DockNavClusterMaxWidth,
                statusIconSize = 20.dp,
                statusGap = 18.dp,
                // Five 20 dp icons, 18 dp apart (about 180 dp), the cluster's padding and the divider (about 40 dp).
                statusReserve = 240.dp,
                compactSlack = 12.dp,
                prominent = false,
            )

        val Large =
            DockMetrics(
                thickness = 88.dp,
                // Wide enough for "Navigation" or "Einstellungen" under the icon, and nine of them leave the status
                // icons their room on a 1280 dp dashboard.
                buttonSize = 100.dp,
                buttonMargin = 0.dp,
                edgePadding = 12.dp,
                glyphSize = 40.dp,
                navClusterMax = 960.dp,
                statusIconSize = 28.dp,
                statusGap = 20.dp,
                // Five 28 dp icons, two with a wider number, 20 dp apart (about 250 dp), the padding and the divider.
                statusReserve = 300.dp,
                compactSlack = 24.dp,
                prominent = true,
            )
    }
}

// The smallest dashboard the large dock may take its room from. Below it the map and
// the cards need the height more, and the names under the icons would not fit.
private val LargeDockMinViewport = DpSize(1000.dp, 640.dp)

// The least height a rail's button needs for its icon and its name.
private val LargeRailButtonMinHeight: Dp = 68.dp

/** Whether a [viewport] has the room for [DockSize.LARGE] at all: Settings offers the choice only there. */
internal fun largeDockHasRoom(viewport: DpSize): Boolean =
    viewport.width >= LargeDockMinViewport.width && viewport.height >= LargeDockMinViewport.height

/**
 * The metrics a dock of [size] draws with. [DockSize.LARGE] means "large where it fits", as
 * `DockWidth.COMPACT` means "pill where it fits": a small [viewport], or a rail too short for
 * [navCount] named buttons, draws the standard dock.
 */
internal fun dockMetrics(
    size: DockSize,
    position: DockPosition,
    viewport: DpSize,
    dockMargin: Dp,
    navCount: Int,
): DockMetrics {
    val buttonsFit =
        if (position.hostsHorizontalBar) {
            // The names need their full width only in the pill; the weight-shared bar shrinks them a little.
            FemtoDimens.MinTouchTarget * navCount <= viewport.width - dockMargin * 2 - DockInnerPadding * 2
        } else {
            LargeRailButtonMinHeight * navCount <= viewport.height - dockMargin * 2 - DockInnerPadding * 2
        }
    return if (size == DockSize.LARGE && largeDockHasRoom(viewport) &&
        buttonsFit
    ) {
        DockMetrics.Large
    } else {
        DockMetrics.Standard
    }
}

/** The weight-shared dock's padding along its run, which keeps the end buttons off the glass's rounded corners. */
internal val DockInnerPadding: Dp = 24.dp
