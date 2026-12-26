package io.github.seijikohara.femto.ui.drawer

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.seijikohara.femto.data.apps.DrawerIconSize
import io.github.seijikohara.femto.testfixtures.fakeAppEntry
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class AppPagesTest {
    private val apps = ('A'..'J').map { fakeAppEntry(packageName = "com.app$it", label = "$it app") }

    private fun pages(
        favorites: Int = 0,
        recent: Int = 0,
        appsPerPage: Int = 4,
    ) = appPages(
        favorites = apps.take(favorites),
        recent = apps.take(recent),
        sorted = apps,
        favoritesPerPage = 8,
        appsPerPage = appsPerPage,
        alphabet = DrawerAlphabet(Locale.ENGLISH),
    )

    @Test
    fun `the favorites come first, then the recent apps, then every app once`() {
        val pages = pages(favorites = 2, recent = 3)
        assertIs<AppPage.Favorites>(pages[0])
        assertIs<AppPage.Recent>(pages[1])
        assertEquals(apps, pages.filterIsInstance<AppPage.Letters>().flatMap { it.apps })
    }

    @Test
    fun `without pins or recent apps the letters come first`() {
        assertIs<AppPage.Letters>(pages().first())
    }

    @Test
    fun `a letter label names its page's first and last section`() {
        assertEquals(
            listOf("A–D", "E–H", "I–J"),
            appPageTabs(pages(), maxTabs = 8).map { assertIs<AppPageTabKind.Letters>(it.kind).range },
        )
    }

    @Test
    fun `letter pages share labels where there is no room for one each`() {
        val tabs = appPageTabs(pages(favorites = 1, appsPerPage = 1), maxTabs = 5)
        assertTrue(tabs.size <= 5)
        assertEquals((0..10).toList(), tabs.flatMap { it.pages })
    }

    @Test
    fun `moving an item past either end changes nothing`() {
        assertEquals(listOf(1, 2), movedBy(listOf(1, 2), index = 1, step = 1))
        assertEquals(listOf(2, 1), movedBy(listOf(1, 2), index = 0, step = 1))
    }

    @Test
    fun `a wide head unit shows eight favorites in two rows`() {
        val grid = favoritePageGrid(DpSize(1000.dp, 430.dp), labelHeight = 26.dp)
        assertEquals(4 to 2, grid.columns to grid.rows)
    }

    @Test
    fun `the app grid counts whole tiles only`() {
        val grid = appPageGrid(DpSize(1000.dp, 430.dp), DrawerIconSize.MEDIUM.dimensions(), labelHeight = 26.dp)
        assertEquals(7 to 3, grid.columns to grid.rows)
    }
}
