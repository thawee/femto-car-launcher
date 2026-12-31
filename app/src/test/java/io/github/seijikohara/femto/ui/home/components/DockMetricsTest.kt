package io.github.seijikohara.femto.ui.home.components

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.data.display.DockPosition
import io.github.seijikohara.femto.data.display.DockSize
import io.github.seijikohara.femto.data.display.DockWidth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where the Dock size setting's Large draws large, and where it falls back to the standard dock. */
class DockMetricsTest {
    @Test
    fun `large draws large only on a screen with the room`() =
        listOf(
            DpSize(1280.dp, 720.dp) to DockMetrics.Large,
            DpSize(1024.dp, 1365.dp) to DockMetrics.Large,
            // Too low, too narrow, or both.
            DpSize(1024.dp, 600.dp) to DockMetrics.Standard,
            DpSize(800.dp, 1280.dp) to DockMetrics.Standard,
            DpSize(853.dp, 512.dp) to DockMetrics.Standard,
        ).forEach { (viewport, expected) ->
            assertEquals(viewport.toString(), expected, metrics(viewport = viewport))
        }

    @Test
    fun `standard stays standard on a large screen`() =
        assertEquals(DockMetrics.Standard, metrics(size = DockSize.STANDARD))

    @Test
    fun `a rail too short for its named buttons draws the standard dock`() {
        // 9 × 68 = 612 dp of buttons in 720 − 48 − 48 = 624 dp, or in 640 − 96 = 544 dp.
        assertEquals(DockMetrics.Large, metrics(position = DockPosition.LEFT))
        assertEquals(
            DockMetrics.Standard,
            metrics(position = DockPosition.LEFT, viewport = DpSize(1280.dp, 640.dp)),
        )
    }

    @Test
    fun `the mainstream unit fits the large pill with every button and status icon`() {
        // The 1280 dp viewport less the 24 dp margin on each side.
        assertTrue(dockShowsStatus(1232.dp, NAV, STATUS, DockMetrics.Large))
        assertTrue(horizontalDockUsesPill(DockWidth.COMPACT, 1232.dp, NAV, STATUS, DockMetrics.Large))
    }

    @Test
    fun `a hidden battery frees an icon and gap for the dock`() {
        for (metrics in listOf(DockMetrics.Standard, DockMetrics.Large)) {
            val saved = metrics.statusIconSize + metrics.statusGap
            val width = metrics.buttonSize * NAV + metrics.statusReserve + metrics.compactSlack - saved
            assertTrue(dockShowsStatus(width, NAV, STATUS - 1, metrics))
            assertTrue(!dockShowsStatus(width, NAV, STATUS, metrics))
            assertEquals(extendedDockMaxWidth(STATUS, metrics) - saved, extendedDockMaxWidth(STATUS - 1, metrics))
        }
    }

    private fun metrics(
        size: DockSize = DockSize.LARGE,
        position: DockPosition = DockPosition.BOTTOM,
        viewport: DpSize = DpSize(1280.dp, 720.dp),
    ): DockMetrics = dockMetrics(size, position, viewport, dockMargin = 24.dp, navCount = NAV)

    private companion object {
        const val NAV = 9
        const val STATUS = 5
    }
}
