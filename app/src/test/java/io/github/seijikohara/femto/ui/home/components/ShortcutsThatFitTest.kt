package io.github.seijikohara.femto.ui.home.components

import org.junit.Test
import kotlin.test.assertEquals

class ShortcutsThatFitTest {
    @Test
    fun `all of them show without the more button when they fit exactly`() {
        assertEquals(3, shortcutsThatFit(listOf(100, 100, 100), more = 80, gap = 10, available = 320))
    }

    @Test
    fun `the more button takes its room from the places`() {
        assertEquals(2, shortcutsThatFit(listOf(100, 100, 100), more = 80, gap = 10, available = 319))
    }

    @Test
    fun `none shows where only the more button fits`() {
        assertEquals(0, shortcutsThatFit(listOf(100, 100), more = 80, gap = 10, available = 120))
    }
}
