package io.github.seijikohara.femto.ui.drawer

import io.github.seijikohara.femto.data.apps.AppEntry

/** One page of the paged apps layout: the [apps] it shows, all of which fit it whole. */
internal sealed interface AppPage {
    val apps: List<AppEntry>

    /** Pinned apps in pin order, on larger tiles than the other pages. */
    data class Favorites(
        override val apps: List<AppEntry>,
    ) : AppPage

    data class Recent(
        override val apps: List<AppEntry>,
    ) : AppPage

    /** A run of the alphabetical list, from section [first] to section [last]. */
    data class Letters(
        override val apps: List<AppEntry>,
        val first: String,
        val last: String,
    ) : AppPage
}

/**
 * Split the apps into pages: the favorites, then the recent apps on one page, then every app in [sorted] order.
 * A group without apps gets no page, so the first page is the favorites once an app is pinned.
 */
internal fun appPages(
    favorites: List<AppEntry>,
    recent: List<AppEntry>,
    sorted: List<AppEntry>,
    favoritesPerPage: Int,
    appsPerPage: Int,
    alphabet: DrawerAlphabet,
): List<AppPage> =
    favorites.chunked(favoritesPerPage).map(AppPage::Favorites) +
        listOfNotNull(recent.take(appsPerPage).takeIf { it.isNotEmpty() }?.let(AppPage::Recent)) +
        sorted.chunked(appsPerPage).map { apps ->
            AppPage.Letters(
                apps = apps,
                first = alphabet.sectionKeyOf(apps.first().label),
                last = alphabet.sectionKeyOf(apps.last().label),
            )
        }

/** A label under the pages: it opens the first page of [pages] and is marked on each of them. */
internal data class AppPageTab(
    val pages: IntRange,
    val kind: AppPageTabKind,
)

internal sealed interface AppPageTabKind {
    data object Favorites : AppPageTabKind

    data object Recent : AppPageTabKind

    data class Letters(
        val range: String,
    ) : AppPageTabKind
}

/**
 * Return the labels of [pages], at most [maxTabs] of them where the letter pages can share: a long app list on a
 * narrow screen gives each label several pages rather than a target too small to hit.
 */
internal fun appPageTabs(
    pages: List<AppPage>,
    maxTabs: Int,
): List<AppPageTab> {
    val favorites = pages.indices.filter { pages[it] is AppPage.Favorites }
    val recent = pages.indices.filter { pages[it] is AppPage.Recent }
    val letters = pages.withIndex().mapNotNull { (index, page) -> (page as? AppPage.Letters)?.let { index to it } }
    val letterTabs = (maxTabs - listOf(favorites, recent).count { it.isNotEmpty() }).coerceAtLeast(1)
    val pagesPerTab = ((letters.size + letterTabs - 1) / letterTabs).coerceAtLeast(1)
    return listOfNotNull(
        favorites.takeIf { it.isNotEmpty() }?.let { AppPageTab(it.first()..it.last(), AppPageTabKind.Favorites) },
        recent.takeIf { it.isNotEmpty() }?.let { AppPageTab(it.first()..it.last(), AppPageTabKind.Recent) },
    ) +
        letters.chunked(pagesPerTab).map { group ->
            val first = group.first().second.first
            val last = group.last().second.last
            AppPageTab(
                pages = group.first().first..group.last().first,
                kind = AppPageTabKind.Letters(if (first == last) first else "$first–$last"),
            )
        }
}

/** Return [order] with the item at [index] moved by [step] places, or [order] itself where that leaves the list. */
internal fun <T> movedBy(
    order: List<T>,
    index: Int,
    step: Int,
): List<T> =
    if (index in order.indices && index + step in order.indices) {
        order.toMutableList().apply { add(index + step, removeAt(index)) }
    } else {
        order
    }
