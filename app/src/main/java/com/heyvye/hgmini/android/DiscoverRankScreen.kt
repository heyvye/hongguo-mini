// SPDX-License-Identifier: GPL-3.0-only
package com.heyvye.hgmini

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 发现页首屏：类型筛选 + 上新/分类筛选入口 + 具体榜单 + TOP 2/1/3 榜单内容。 */
@Composable
internal fun DiscoverRankScreen(state: HongguoUiState, model: HongguoViewModel) {
    val wide = isWideLayout()
    val topPad = if (wide) landscapeTop(extra = 8.dp) else 8.dp
    val selectedIndex = DiscoverRankTypes.indexOfFirst { it.id == state.discoverRankType }.coerceAtLeast(0)
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1f else -1f
    val swipe = Modifier.channelSwipe(
        enabled = state.selectedCard == null && !state.playerOpen && LocalPageActive.current,
        onSwitch = { dx ->
            val next = selectedIndex + if (dx * direction > 0f) 1 else -1
            DiscoverRankTypes.getOrNull(next)?.let { model.selectDiscoverType(it.id) }
        },
    )
    if (wide) {
        Box(Modifier.fillMaxSize().background(Canvas).testTag("discover_rank_screen").then(swipe)) {
            Row(Modifier.fillMaxSize()) {
                Column(
                    Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                ) {
                    DiscoverRankHeaderContent(state, model, topPad)
                    Spacer(Modifier.height(16.dp))
                }
                Box(Modifier.width(1.dp).fillMaxHeight().background(Line))
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    DiscoverRankList(state, model, Modifier.fillMaxSize(), topPad)
                }
            }
        }
    } else {
        Column(Modifier.fillMaxSize().background(Canvas).testTag("discover_rank_screen").then(swipe)) {
            DiscoverRankHeaderContent(state, model, topPad)
            DiscoverRankList(state, model, Modifier.fillMaxWidth().weight(1f), 10.dp)
        }
    }
}

@Composable
private fun DiscoverRankHeaderContent(state: HongguoUiState, model: HongguoViewModel, topPad: Dp) {
    val selectedIndex = DiscoverRankTypes.indexOfFirst { it.id == state.discoverRankType }.coerceAtLeast(0)
    val appliedCount = state.browseApplied.options.values.count { it.isNotBlank() }
    val palette = LocalHongguoPalette.current
    val filterGradient = if (palette.isDark) {
        listOf(Color(0xFF322719), Color(0xFF44331C))
    } else {
        listOf(Color(0xFFFFF6E6), Color(0xFFFDE5C0))
    }
    val filterTint = if (palette.isDark) Color(0xFFF6B94E) else Color(0xFF9C5B12)
    val calendarGradient = if (palette.isDark) {
        listOf(Color(0xFF33211B), Color(0xFF45271E))
    } else {
        listOf(Color(0xFFFFF1E8), Color(0xFFFFE0CE))
    }
    val calendarTint = if (palette.isDark) Color(0xFFFF9B7A) else Color(0xFFA8381E)

    val wide = isWideLayout()
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = topPad, bottom = if (wide) 4.dp else 6.dp)
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChannelTabs(
                channels = DiscoverRankTypes,
                selectedIndex = selectedIndex,
                position = { selectedIndex.toFloat() },
                label = { it.label },
                tag = { "discover_rank_type_${it.id}" },
                modifier = Modifier.weight(1f),
                onSelect = { model.selectDiscoverType(it.id) },
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            DiscoverQuickEntryCard(
                title = "上新日历",
                subtitle = "今日新剧 · 预约排期",
                icon = AppIcons.CalendarMonth,
                gradient = calendarGradient,
                tint = calendarTint,
                tag = "discover_calendar",
                onClick = model::openNewDramaCalendar,
            )
            DiscoverQuickEntryCard(
                title = "分类筛选",
                subtitle = if (appliedCount > 0) "已选 $appliedCount 项" else "题材 · 设定 · 状态",
                icon = AppIcons.Tune,
                gradient = filterGradient,
                tint = filterTint,
                tag = "discover_filter_entry",
                onClick = model::openCategoryFilter,
            )
        }
        Spacer(Modifier.height(10.dp))
        DiscoverBoardRow(state, model)
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun DiscoverBoardRow(state: HongguoUiState, model: HongguoViewModel) {
    val wide = isWideLayout()
    val chips: @Composable () -> Unit = {
        state.discoverBoards.forEach { board ->
            DiscoverBoardChip(
                label = board.label,
                selected = state.discoverRankBoardId == board.id,
                tag = "discover_board_${board.id}",
            ) { model.selectDiscoverBoard(board.id) }
        }
    }
    when {
        state.discoverBoardsLoading -> Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Orange)
            Text("正在读取榜单…", color = Muted, fontSize = 13.sp)
        }
        state.discoverBoardsError != null -> Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = state.discoverBoardsError,
                color = Muted,
                fontSize = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = model::retryDiscoverBoards, modifier = Modifier.testTag("discover_boards_retry")) {
                Text("重试", color = AccentInk, fontWeight = FontWeight.SemiBold)
            }
        }
        state.discoverBoards.isNotEmpty() -> if (wide) {
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 38.dp) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    chips()
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(key(state.discoverRankType) { rememberScrollState() })
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                chips()
            }
        }
    }
}

@Composable
private fun DiscoverBoardChip(label: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) Orange else CardSurface,
        border = BorderStroke(1.dp, if (selected) Orange else Line),
        modifier = Modifier
            .heightIn(min = 34.dp)
            .semantics { this.selected = selected }
            .testTag(tag),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                color = if (selected) Color.White else Muted,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun DiscoverRankList(
    state: HongguoUiState,
    model: HongguoViewModel,
    modifier: Modifier,
    contentTop: Dp,
) {
    val listState = key(state.discoverRankType, state.discoverRankBoardId) { rememberLazyListState() }
    LazyColumn(
        modifier = modifier.testTag("discover_rank_list"),
        state = listState,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = contentTop, bottom = 14.dp).plusNavClearance(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val entries = state.discoverRankEntries
        if (entries.size >= 3) {
            item(key = "discover_podium") {
                DramaTopThreePodium(entries.take(3)) { model.openDrama(it.toCard()) }
            }
            items(entries.drop(3), key = { it.series.id }) { entry ->
                RankRow(entry, overlayRank = true) { model.openDrama(entry.toCard()) }
            }
        } else {
            items(entries, key = { it.series.id }) { entry ->
                RankRow(entry, overlayRank = true) { model.openDrama(entry.toCard()) }
            }
        }
        when {
            state.discoverRankError != null -> item(key = "discover_rank_error") {
                FailurePanel(state.discoverRankError, model::retryDiscoverRank, "discover_rank_retry")
            }
            state.discoverRankLoading -> item(key = "discover_rank_loading") {
                Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp, color = Orange)
                }
            }
            state.discoverRankLoaded && entries.isEmpty() -> item(key = "discover_rank_empty") {
                EmptyPrompt("这个榜单暂时没有内容", "可以切换其他榜单或稍后重试。")
            }
            state.discoverRankHasMore && entries.isNotEmpty() -> item(key = "discover_rank_more") {
                LaunchedEffect(state.discoverRankBoardId, entries.size, state.discoverRankHasMore) {
                    model.loadMoreDiscoverRank()
                }
                Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Orange)
                }
            }
        }
        if (!state.discoverRankLoading && !state.discoverRankHasMore && entries.isNotEmpty() && state.discoverRankError == null) {
            item(key = "discover_rank_end") {
                Text(
                    "已经到底了",
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    color = Muted,
                    fontSize = 12.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
    }
}
