package io.github.seijikohara.femto.ui.drawer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.composables.icons.lucide.ArrowLeft
import com.composables.icons.lucide.ArrowRight
import com.composables.icons.lucide.Lucide
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.apps.AppEntry
import io.github.seijikohara.femto.data.apps.DrawerLayout
import io.github.seijikohara.femto.data.apps.key
import io.github.seijikohara.femto.ui.drawer.components.AppItemActions
import io.github.seijikohara.femto.ui.drawer.components.AppMenuItem
import io.github.seijikohara.femto.ui.theme.FemtoDimens
import io.github.seijikohara.femto.ui.theme.FemtoIcon
import io.github.seijikohara.femto.ui.theme.MirroredIcons
import io.github.seijikohara.femto.ui.theme.favoriteLabel
import io.github.seijikohara.femto.ui.theme.tileLabel
import kotlinx.coroutines.launch

/**
 * The paged apps layout: it opens on the favorites, and every other app sits on a fixed page that a tap reaches,
 * through the arrow at each side or the labels underneath. No page scrolls and no row is ever cut. A swipe turns the
 * page too, but nothing needs one.
 *
 * While the vehicle is [moving] only the first page shows, above a button that opens the rest for a passenger. The
 * button's choice lasts until the vehicle stops or the panel closes. Without favorites and recent apps there is no
 * short page to hold to, so every page shows.
 */
@Composable
internal fun PagedApps(
    apps: List<AppEntry>,
    favorites: List<AppEntry>,
    recent: List<AppEntry>,
    alphabet: DrawerAlphabet,
    pinnedSet: Set<String>,
    hidden: Set<String>,
    dimensions: DrawerDimensions,
    actions: AppItemActions,
    onReorderPins: (List<String>) -> Unit,
    moving: Boolean,
    modifier: Modifier = Modifier,
) = BoxWithConstraints(modifier = modifier) {
    val pageSize =
        DpSize(
            width = maxWidth - (FemtoDimens.MinTouchTarget + FemtoDimens.GridGutter) * 2,
            height = maxHeight - FemtoDimens.MinTouchTarget - FemtoDimens.GridGutter,
        )
    val labelHeight = with(LocalDensity.current) {
        MaterialTheme.typography
            .tileLabel()
            .lineHeight
            .toDp()
    }
    val appGrid = appPageGrid(pageSize, dimensions, labelHeight)
    val favoriteGrid = favoritePageGrid(pageSize, labelHeight)
    val allPages =
        remember(apps, favorites, recent, alphabet, appGrid, favoriteGrid) {
            appPages(favorites, recent, apps, favoriteGrid.capacity, appGrid.capacity, alphabet)
        }
    var showAll by remember { mutableStateOf(false) }
    LaunchedEffect(moving) { if (!moving) showAll = false }
    val firstPageOnly = moving && !showAll && allPages.first() !is AppPage.Letters
    val pages = if (firstPageOnly) allPages.take(1) else allPages
    val pagerState = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val openPage: (Int) -> Unit = { page -> scope.launch { pagerState.animateScrollToPage(page) } }
    val current = pagerState.currentPage.coerceAtMost(pages.lastIndex)
    // The button promises every app, so its tap lands on the first page of the whole list, past the recent apps.
    LaunchedEffect(showAll) {
        if (showAll) pagerState.animateScrollToPage(pages.indexOfFirst { it is AppPage.Letters })
    }

    Column(verticalArrangement = Arrangement.spacedBy(FemtoDimens.GridGutter)) {
        Row(
            modifier = Modifier.fillMaxWidth().weight(1f),
            horizontalArrangement = Arrangement.spacedBy(FemtoDimens.GridGutter),
        ) {
            PageArrow(
                icon = MirroredIcons.Previous,
                description = stringResource(R.string.drawer_page_previous),
                visible = current > 0,
                onClick = { openPage(current - 1) },
            )
            HorizontalPager(state = pagerState, modifier = Modifier.weight(1f).fillMaxHeight()) { index ->
                pages.getOrNull(index)?.let { page ->
                    AppPageTiles(
                        page = page,
                        grid = if (page is AppPage.Favorites) favoriteGrid else appGrid,
                        dimensions = dimensions,
                        favorites = favorites,
                        pinnedSet = pinnedSet,
                        hidden = hidden,
                        actions = actions,
                        onReorderPins = onReorderPins,
                    )
                }
            }
            PageArrow(
                icon = MirroredIcons.Forward,
                description = stringResource(R.string.drawer_page_next),
                visible = current < pages.lastIndex,
                onClick = { openPage(current + 1) },
            )
        }
        if (firstPageOnly) {
            FilledTonalButton(
                onClick = { showAll = true },
                modifier = Modifier.fillMaxWidth().height(FemtoDimens.MinTouchTarget),
            ) {
                Text(text = stringResource(R.string.drawer_all_apps), style = MaterialTheme.typography.titleMedium)
            }
        } else {
            val maxTabs = (this@BoxWithConstraints.maxWidth / PageTabMinWidth).toInt()
            PageTabs(
                tabs = remember(pages, maxTabs) { appPageTabs(pages, maxTabs) },
                currentPage = current,
                onOpenPage = openPage,
            )
        }
    }
}

/** How many tiles a page holds, and how large their icons are. */
internal data class AppPageGrid(
    val columns: Int,
    val rows: Int,
    val iconSize: Dp,
) {
    val capacity: Int get() = columns * rows
}

/** Return the grid of whole [dimensions] tiles that fits [page]. */
internal fun appPageGrid(
    page: DpSize,
    dimensions: DrawerDimensions,
    labelHeight: Dp,
): AppPageGrid =
    AppPageGrid(
        columns = wholeCells(page.width, dimensions.tileWidth),
        rows = wholeCells(page.height, dimensions.gridIconSize + labelHeight + TileChrome),
        iconSize = dimensions.gridIconSize,
    )

/** Return the favorites grid: eight large tiles, in two rows on a wide page, or fewer where eight would be small. */
internal fun favoritePageGrid(
    page: DpSize,
    labelHeight: Dp,
): AppPageGrid {
    val columns = if (page.width > page.height) FAVORITES_LONG_SIDE else FAVORITES_SHORT_SIDE
    val rows =
        wholeCells(page.height, FavoriteIconMin + labelHeight + TileChrome).coerceAtMost(FAVORITES_PER_PAGE / columns)
    val cellHeight = (page.height - FemtoDimens.GridGutter * (rows - 1)) / rows
    val cellWidth = (page.width - FemtoDimens.GridGutter * (columns - 1)) / columns
    return AppPageGrid(
        columns = columns,
        rows = rows,
        iconSize =
            min(cellHeight - labelHeight - TileChrome, cellWidth - TileChrome)
                .coerceIn(FavoriteIconMin, FavoriteIconMax),
    )
}

private fun wholeCells(
    available: Dp,
    cell: Dp,
): Int = ((available + FemtoDimens.GridGutter) / (cell + FemtoDimens.GridGutter)).toInt().coerceAtLeast(1)

@Composable
private fun AppPageTiles(
    page: AppPage,
    grid: AppPageGrid,
    dimensions: DrawerDimensions,
    favorites: List<AppEntry>,
    pinnedSet: Set<String>,
    hidden: Set<String>,
    actions: AppItemActions,
    onReorderPins: (List<String>) -> Unit,
) = Column(
    modifier = Modifier.fillMaxSize(),
    verticalArrangement = Arrangement.spacedBy(FemtoDimens.GridGutter),
) {
    val tileDimensions = remember(dimensions, grid) { dimensions.copy(gridIconSize = grid.iconSize) }
    repeat(grid.rows) { row ->
        Row(
            modifier = Modifier.fillMaxWidth().weight(1f),
            horizontalArrangement = Arrangement.spacedBy(FemtoDimens.GridGutter),
        ) {
            repeat(grid.columns) { column ->
                page.apps.getOrNull(row * grid.columns + column)?.let { entry ->
                    DrawerAppItem(
                        entry = entry,
                        layout = DrawerLayout.PAGES,
                        dimensions = tileDimensions,
                        isPinned = entry.key in pinnedSet,
                        showPinBadge = page !is AppPage.Favorites,
                        tileLabelStyle =
                            if (page is AppPage.Favorites) {
                                MaterialTheme.typography.favoriteLabel()
                            } else {
                                MaterialTheme.typography.tileLabel()
                            },
                        isHidden = entry.key in hidden,
                        actions = actions,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        leadingItems =
                            if (page is AppPage.Favorites && favorites.size > 1) {
                                { onDismiss -> MoveFavoriteItems(entry, favorites, onReorderPins, onDismiss) }
                            } else {
                                null
                            },
                    )
                } ?: Spacer(Modifier.weight(1f))
            }
        }
    }
}

// The favorites' order, changed by taps: no drag, which a moving finger in a moving vehicle rarely lands.
@Composable
private fun MoveFavoriteItems(
    entry: AppEntry,
    favorites: List<AppEntry>,
    onReorderPins: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) = Column {
    val keys = favorites.map { it.key }
    val index = keys.indexOf(entry.key)
    // Left and right are the screen's, while the order runs from the right in a right-to-left layout.
    val towardsLeft = if (LocalLayoutDirection.current == LayoutDirection.Ltr) -1 else 1
    val moves =
        listOf(
            Triple(towardsLeft, R.string.drawer_move_left, Lucide.ArrowLeft),
            Triple(-towardsLeft, R.string.drawer_move_right, Lucide.ArrowRight),
        ).filter { (step) -> index + step in keys.indices }
    moves.forEachIndexed { position, (step, label, icon) ->
        AppMenuItem(
            label = stringResource(label),
            icon = icon,
            shape = MenuDefaults.itemShape(index = position, count = moves.size).shape,
            onClick = {
                onReorderPins(movedBy(keys, index, step))
                onDismiss()
            },
        )
    }
}

// A full-height strip beside the page, so the hand finds it without aiming. It keeps its room where there is no page
// to turn to, so the tiles never shift between pages.
@Composable
private fun PageArrow(
    icon: ImageVector,
    description: String,
    visible: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) = Box(
    modifier =
        modifier
            .width(FemtoDimens.MinTouchTarget)
            .fillMaxHeight()
            .then(
                if (visible) {
                    Modifier
                        .clip(MaterialTheme.shapes.large)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = PAGE_CONTROL_ALPHA))
                        .clickable(role = Role.Button, onClick = onClick)
                        .semantics { contentDescription = description }
                } else {
                    Modifier
                },
            ),
    contentAlignment = Alignment.Center,
) {
    if (visible) {
        FemtoIcon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(FemtoDimens.HeroIconSize),
        )
    }
}

@Composable
private fun PageTabs(
    tabs: List<AppPageTab>,
    currentPage: Int,
    onOpenPage: (Int) -> Unit,
    modifier: Modifier = Modifier,
) = Row(
    modifier = modifier.fillMaxWidth().height(FemtoDimens.MinTouchTarget),
    horizontalArrangement = Arrangement.spacedBy(FemtoDimens.CardSectionGap),
) {
    tabs.forEach { tab ->
        val selected = currentPage in tab.pages
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(MaterialTheme.shapes.medium)
                    .background(
                        if (selected) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            Color.Transparent
                        },
                    ).selectable(selected = selected, role = Role.Tab) { onOpenPage(tab.pages.first) }
                    .padding(horizontal = FemtoDimens.CardSectionGap),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text =
                    when (val kind = tab.kind) {
                        AppPageTabKind.Favorites -> stringResource(R.string.drawer_favorites)
                        AppPageTabKind.Recent -> stringResource(R.string.drawer_recent_apps)
                        is AppPageTabKind.Letters -> kind.range
                    },
                style = MaterialTheme.typography.titleMedium,
                color =
                    if (selected) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private const val FAVORITES_PER_PAGE = 8
private const val FAVORITES_LONG_SIDE = 4
private const val FAVORITES_SHORT_SIDE = 2
private const val PAGE_CONTROL_ALPHA = 0.08f
private val FavoriteIconMin = 40.dp
private val FavoriteIconMax = 128.dp

// What a tile adds around its icon and label: its padding above and below and the gap between the two.
private val TileChrome = 24.dp
private val PageTabMinWidth = 104.dp
