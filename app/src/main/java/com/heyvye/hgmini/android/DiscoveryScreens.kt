package com.heyvye.hgmini

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed as staggeredItemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

@Composable
internal fun HomeScreen(state: HongguoUiState, model: HongguoViewModel) {
    val portraitGrid = rememberLazyStaggeredGridState()
    val landscapeGrid = rememberLazyStaggeredGridState()
    val controlsGrid = rememberLazyGridState()
    val wide = isWideLayout()
    val grid = if (wide) landscapeGrid else portraitGrid
    HomeCardVisibilityEffect(state, model) { bottomInset ->
        if (grid.isScrollInProgress || (wide && controlsGrid.isScrollInProgress)) emptyMap()
        else buildMap<String, Int> {
            if (wide) {
                val info = controlsGrid.layoutInfo
                for (item in info.visibleItemsInfo) {
                    addVisibleCard(item.key, item.offset.y, item.size.height, info.viewportStartOffset, info.viewportEndOffset - bottomInset)
                }
            }
            val info = grid.layoutInfo
            for (item in info.visibleItemsInfo) {
                addVisibleCard(item.key, item.offset.y, item.size.height, info.viewportStartOffset, info.viewportEndOffset - bottomInset)
            }
        }
    }
    RecommendationPreloadEffect(state, model) {
        if (grid.isScrollInProgress) null
        else nextRecommendationAfterVisible(state.home.items, grid.layoutInfo.visibleItemsInfo.map { it.key })
    }
    // Keep the continue rail's followed episode counts current when returning to home.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { model.refreshFollowing() }
    LaunchedEffect(state.followingReady, state.historyOwnerId) {
        if (state.followingReady) model.refreshFollowing()
    }
    val headerBlocks = mutableListOf<Pair<String, @Composable () -> Unit>>()
    if (wide) {
        headerBlocks += "home_brand" to { BrandHeader(horizontalPadding = 0.dp) }
    }
    headerBlocks += "home_search" to {
        CatalogSearchEntry("搜索剧名，发现好故事", "home_search") { model.selectTab(AppTab.SEARCH) }
    }
    val continueEntries = remember(state.history, state.following) {
        homeContinueEntries(state.history, state.following)
    }
    val continueLimit = if (wide && isTabletLayout()) 10 else 5
    if (continueEntries.isNotEmpty()) {
        headerBlocks += "home_continue" to {
            WarmContinueRail(continueEntries, onOpen = model::openLibrary, onHistory = model::openPlayHistory, limit = continueLimit)
        }
    }
    Box(
        Modifier.fillMaxSize().homeFeedSwipe(
            current = state.homeFeed,
            onSwitch = model::selectHomeFeed,
        ),
    ) {
        CatalogGrid(
            feed = state.home, grid = grid, controlsGrid = controlsGrid, loadingLabel = state.homeFeed.loadingLabel,
            tagPrefix = "home", emptyTitle = "这一页暂时没有剧集",
            emptyHint = "可以刷新，或切换上方内容类型。", onOpen = model::openDrama,
            onRetry = model::retryHome, onMore = model::loadMoreHome, skipLeading = 0,
            feedTabs = { HomeFeedTabs(state, model) },
            headerBlocks = headerBlocks,
        )
    }
}

@Composable
private fun HomeFeedTabs(state: HongguoUiState, model: HongguoViewModel) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val tabs = rememberTabIndicator()
        // 推荐 is the default and sits last, so the row opens scrolled to its end.
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState(Int.MAX_VALUE))
            .slidingIndicator(tabs, state.homeFeed, Orange, width = 32.dp, height = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            HomeFeedOrder.forEach { feed ->
                val label = feed.channelLabel
                val selected = state.homeFeed == feed
                CatalogTextTab(label, selected, "home_feed_${feed.name.lowercase(Locale.ROOT)}",
                    Modifier.tabAnchor(tabs, feed).revealSelectedHomeFeed(selected)) { model.selectHomeFeed(feed) }
            }
        }
        IconButton(onClick = model::refreshHome, enabled = !state.home.loading,
            modifier = Modifier.size(36.dp).testTag("home_refresh")) {
            Icon(AppIcons.Refresh, "刷新${state.homeFeed.channelLabel}", tint = Muted)
        }
    }
}

/** Home's continue rail mirrors the latest followed episode count and drops fully watched series. */
private fun homeContinueEntries(
    history: List<LibraryEntry>,
    following: List<FollowingEntry>,
): List<LibraryEntry> {
    val followingById = following.associateBy { it.card.id }
    return history.mapNotNull { entry ->
        val current = followingById[entry.card.id]?.let { entry.copy(card = it.card) } ?: entry
        current.takeUnless { it.seriesCompleted }
    }
}

@Composable
private fun WarmContinueRail(entries: List<LibraryEntry>, onOpen: (LibraryEntry) -> Unit, onHistory: () -> Unit, limit: Int) {
    Surface(color = CardSurface, shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().testTag("home_continue")) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onHistory)
                    .heightIn(min = 40.dp)
                    .testTag("home_continue_history"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("继续观看", color = Ink, fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Black,
                    modifier = Modifier.weight(1f))
                Text("全部", color = Muted, fontSize = 13.sp)
                Icon(AppIcons.ChevronRight, "查看观看历史", tint = Muted, modifier = Modifier.size(18.dp))
            }
            entries.take(limit).forEachIndexed { index, entry ->
                val watched = entry.episodeIndex.coerceAtLeast(1)
                val total = entry.card.episodeCount
                val episodeLabel = if (total > 0) "第 $watched 集 · 共 $total 集" else "第 $watched 集"
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clickable(role = Role.Button) { onOpen(entry) }
                        .heightIn(min = 52.dp).padding(vertical = 4.dp)
                        .testTag(if (index == 0) "home_continue_play" else "home_continue_${entry.card.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Cover(entry.card.cover, entry.card.title, Modifier.width(40.dp).aspectRatio(DramaPosterRatio),
                        cornerRadius = 8.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(entry.card.title, color = Ink, fontSize = 14.sp, lineHeight = 20.sp,
                            fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(episodeLabel, color = Muted, fontSize = 12.sp, maxLines = 1)
                        WatchProgress(entry)
                    }
                }
            }
        }
    }
}

/** Thin progress bar: how far into the series the saved episode is. */
@Composable
internal fun WatchProgress(entry: LibraryEntry, modifier: Modifier = Modifier, track: Color = Line, fill: Color = Orange) {
    val total = entry.card.episodeCount
    val fraction = if (total > 0) (entry.episodeIndex.coerceAtLeast(1).toFloat() / total).coerceIn(.03f, 1f) else .05f
    Box(modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(track)) {
        Box(Modifier.fillMaxWidth(fraction).height(3.dp).clip(RoundedCornerShape(2.dp)).background(fill))
    }
}

@Composable
internal fun CategoryScreen(
    state: HongguoUiState,
    model: HongguoViewModel,
    header: @Composable (stacked: Boolean) -> Unit,
) {
    val items = state.category.items
    val wide = isWideLayout()
    val grid = key(state.browseDraft.genre) {
        val portrait = rememberLazyGridState()
        val landscape = rememberLazyGridState()
        if (wide) landscape else portrait
    }
    val canLoadMore = state.browseDraft == state.browseApplied

    @Composable
    fun Results(headerInLeft: Boolean) {
        key(grid) {
            LoadAheadEffect(
                state.category,
                { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 },
                { grid.layoutInfo.totalItemsCount },
                canLoadMore,
                model::loadMoreBrowse,
            )
        }
        AdaptiveGridWidth(
            modifier = Modifier.fillMaxSize(),
            horizontalPadding = 32.dp,
            spacing = 10.dp,
            minColumns = 3,
            maxCellWidth = 170.dp,
        ) { columns ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = grid,
            modifier = Modifier.fillMaxSize().testTag("category_results"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp).plusNavClearance(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (!headerInLeft) {
                item(key = "category_header", span = { GridItemSpan(maxLineSpan) }) {
                    header(false)
                }
            }
            if (state.category.loading && items.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) { CatalogLoading("正在读取剧集…") }
            }
            if (state.category.loaded && !state.category.loading && items.isEmpty() && state.category.error == null) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyPrompt("没有符合条件的剧集", "试试减少筛选条件，或切换内容类型。")
                }
            }
            itemsIndexed(items, key = { _, card -> card.id }) { index, card ->
                EditorialPosterTile(
                    card = card,
                    tag = "category_result_$index",
                    modifier = Modifier.animateItem(),
                ) { model.openDrama(card) }
            }
            state.category.error?.let { error ->
                item(span = { GridItemSpan(maxLineSpan) }) {
                    FailurePanel(
                        error,
                        if (canLoadMore && items.isNotEmpty() && state.category.hasMore) model::loadMoreBrowse else model::applyBrowse,
                        "category_retry",
                    )
                }
            }
            if (state.category.hasMore && items.isNotEmpty() && state.category.error == null) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    if (canLoadMore) LoadAheadFooter("category_load_more")
                    else Text("请先应用新的筛选条件", Modifier.fillMaxWidth().padding(vertical = 8.dp), color = Muted, fontSize = 12.sp)
                }
            }
            if (!state.category.loading && !state.category.hasMore && items.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text("已经到底了", Modifier.fillMaxWidth().padding(vertical = 8.dp), color = Muted, fontSize = 12.sp)
                }
            }
        }
        }
    }

    if (wide) {
        WarmTwoPane(
            left = {
                Column(
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    header(true)
                }
            },
            right = { Results(headerInLeft = true) },
        )
    } else {
        Results(headerInLeft = false)
    }
}

@Composable
internal fun CatalogSearchEntry(placeholder: String, tag: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Cream)
        .clickable(role = Role.Button, onClick = onClick).heightIn(min = 38.dp)
        .testTag(tag).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(AppIcons.Search, null, tint = Muted, modifier = Modifier.size(24.dp))
        Text(placeholder, color = Muted, fontSize = 15.sp, lineHeight = 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
/** Text tab whose underline is drawn by the row ([slidingIndicator]) so it can glide between tabs. */
internal fun CatalogTextTab(label: String, isSelected: Boolean, tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.heightIn(min = 36.dp).quietSelectable(isSelected, onClick = onClick).testTag(tag).padding(top = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val color by animateColorAsState(if (isSelected) AccentInk else Muted, tween(180), label = "catalog_tab_color")
        Text(label, color = color, fontSize = 16.sp, lineHeight = 24.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium)
        Spacer(Modifier.height(2.dp))
    }
}

@Composable
private fun CatalogGrid(
    feed: FeedState, grid: LazyStaggeredGridState, controlsGrid: LazyGridState, loadingLabel: String,
    tagPrefix: String, emptyTitle: String, emptyHint: String,
    onOpen: (DramaCard) -> Unit, onRetry: () -> Unit, onMore: () -> Unit,
    canLoadMore: Boolean = true, skipLeading: Int = 0,
    feedTabs: (@Composable () -> Unit)? = null,
    headerBlocks: List<Pair<String, @Composable () -> Unit>>,
) {
    val wide = isWideLayout()
    val topPad = if (wide) landscapeTop() else 4.dp
    val results: @Composable () -> Unit = {
        AdaptiveGridWidth(
            modifier = Modifier.fillMaxSize(),
            horizontalPadding = 40.dp,
            spacing = 12.dp,
            minColumns = 2,
            maxCellWidth = 200.dp,
        ) { columns ->
        // Staggered columns lay out independently, so the last visible entry is not always the highest index.
        LoadAheadEffect(feed, { grid.layoutInfo.visibleItemsInfo.maxOfOrNull { it.index } ?: -1 },
            { grid.layoutInfo.totalItemsCount }, canLoadMore, onMore)
        LazyVerticalStaggeredGrid(columns = StaggeredGridCells.Fixed(columns), state = grid,
            modifier = Modifier.fillMaxSize().testTag("${tagPrefix}_results"),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = topPad, bottom = 24.dp).plusNavClearance(),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalItemSpacing = 8.dp) {
            if (!wide) headerBlocks.forEach { (key, content) ->
                item(key = key, span = StaggeredGridItemSpan.FullLine) { content() }
            }
            if (feedTabs != null) item(key = "home_feeds", span = StaggeredGridItemSpan.FullLine) { feedTabs() }
            if (feed.loading && feed.items.isEmpty()) item(span = StaggeredGridItemSpan.FullLine) { CatalogLoading(loadingLabel) }
            if (feed.loaded && !feed.loading && feed.items.isEmpty() && feed.error == null) {
                item(span = StaggeredGridItemSpan.FullLine) { EmptyPrompt(emptyTitle, emptyHint) }
            }
            staggeredItemsIndexed(feed.items.drop(skipLeading), key = { _, card -> card.id }) { index, card ->
                CatalogPoster(card, "${tagPrefix}_result_$index", Modifier.animateItem()) { onOpen(card) }
            }
            feed.error?.let { error ->
                item(span = StaggeredGridItemSpan.FullLine) {
                    FailurePanel(error, if (canLoadMore && feed.items.isNotEmpty() && feed.hasMore) onMore else onRetry, "${tagPrefix}_retry")
                }
            }
            if (feed.hasMore && feed.items.isNotEmpty() && feed.error == null) item(span = StaggeredGridItemSpan.FullLine) {
                if (canLoadMore) LoadAheadFooter("${tagPrefix}_load_more")
                else Text("请先应用新的筛选条件", Modifier.fillMaxWidth().padding(vertical = 8.dp), color = Muted, fontSize = 12.sp)
            }
            if (!feed.loading && !feed.hasMore && feed.items.isNotEmpty()) item(span = StaggeredGridItemSpan.FullLine) {
                Text("已经到底了", Modifier.fillMaxWidth().padding(vertical = 8.dp), color = Muted, fontSize = 12.sp)
            }
        }
        }
    }
    if (wide) {
        // Home's left controls start at the top edge; the right grid still pads below the status bar.
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val leftWidth = twoPaneLeftWidth(maxWidth)
            Row(Modifier.fillMaxSize()) {
                LazyVerticalGrid(columns = GridCells.Fixed(1), state = controlsGrid,
                    modifier = Modifier.width(leftWidth).fillMaxHeight(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = landscapeTop(), bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    headerBlocks.forEach { (key, content) ->
                        item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }
                    }
                }
                Box(Modifier.width(1.dp).fillMaxHeight().background(Muted.copy(alpha = .16f)))
                Box(Modifier.weight(1f).fillMaxHeight()) { results() }
            }
        }
    } else {
        results()
    }
}

@Composable
private fun CatalogPoster(card: DramaCard, tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = CardSurface,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.fillMaxWidth().testTag(tag),
    ) {
        Column {
            Box(Modifier.fillMaxWidth().aspectRatio(DramaPosterRatio).background(Cream)) {
                PosterImage(card.cover, Modifier.fillMaxSize(), ContentScale.Crop)
            }
            Column(
                Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    card.title, color = Ink, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (card.episodeCount > 0) {
                    Text("全 ${card.episodeCount} 集", color = Muted, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun CatalogLoading(label: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        Text(label, Modifier.padding(start = 12.dp), color = Muted, fontSize = 14.sp, lineHeight = 22.sp)
    }
}

private fun catalogPosition(positionMs: Long): String {
    val seconds = positionMs.coerceAtLeast(0) / 1000
    return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60)
}
