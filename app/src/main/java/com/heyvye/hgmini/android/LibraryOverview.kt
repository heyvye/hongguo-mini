package com.heyvye.hgmini

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal data class OverviewItems(
    val watching: List<LibraryEntry>,
    val updates: List<FollowingEntry>,
    val favorites: List<LibraryEntry>,
)

/** Deduplicate only the previews. An unfinished episode keeps its place in the recent row. */
internal fun overviewItems(
    history: List<LibraryEntry>,
    following: List<FollowingEntry>,
    favorites: List<ChaseFavorite>,
    columns: Int = 3,
): OverviewItems {
    val follows = following.associateBy { it.card.id }
    val used = mutableSetOf<String>()
    val watching = history.asSequence().filter { entry ->
        val followed = follows[entry.card.id]
        when {
            !entry.completed -> true
            followed != null -> followed.newEpisodeCount == 0 && !followed.isCaughtUp(entry)
            else -> !entry.seriesCompleted && entry.episodeIndex < entry.card.episodeCount
        }
    }.filter { used.add(it.card.id) }.take(columns).toList()
    val updates = following.asSequence().filter { it.newEpisodeCount > 0 && used.add(it.card.id) }.take(2).toList()
    val saved = favorites.asSequence().map { it.entry }.filter { used.add(it.card.id) }.take(columns).toList()
    return OverviewItems(watching, updates, saved)
}

@Composable
internal fun LibraryOverview(
    state: HongguoUiState,
    model: HongguoViewModel,
    header: (@Composable () -> Unit)? = null,
) {
    val listState = rememberLazyListState()
    val history = remember(state.history) { state.history.associateBy { it.card.id } }
    val following = remember(state.following) { state.following.associateBy { it.card.id } }
    val error = state.libraryError ?: state.historyError ?: state.chaseFavoritesError
    AdaptiveGridWidth(
        modifier = Modifier.fillMaxSize(),
        horizontalPadding = 32.dp,
        spacing = 10.dp,
        minColumns = 3,
        maxCellWidth = 170.dp,
    ) { columns ->
        val items = remember(state.history, state.following, state.chaseFavorites, columns) {
            overviewItems(state.history, state.following, state.chaseFavorites, columns)
        }
        val visibleUpdateCount = remember(state.following, items.watching) {
            val shown = items.watching.mapTo(HashSet()) { it.card.id }
            state.following.count { it.newEpisodeCount > 0 && it.card.id !in shown }
        }
        val allUpdateCount = remember(state.following) { state.following.count { it.newEpisodeCount > 0 } }
        LazyColumn(
            Modifier.fillMaxSize().testTag("overview_list"),
            state = listState,
            contentPadding = PaddingValues(bottom = 18.dp).plusNavClearance(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
        if (header != null) item(key = "library_tabs_header") { header() }
        if (error != null) item {
            Box(Modifier.padding(horizontal = 16.dp)) { FailurePanel(error, model::reloadLibrary, "overview_retry") }
        }
        if (items.watching.isNotEmpty()) item(key = "recent") {
            Column(Modifier.padding(horizontal = 16.dp)) {
                OverviewTitle("继续观看", AppTab.HISTORY, model)
                OverviewPosters(items.watching, columns, following, true, model::playFromLibrary)
            }
        }
        if (state.following.isNotEmpty()) item(key = "following") {
            Column(Modifier.padding(horizontal = 16.dp)) {
                val count = visibleUpdateCount
                val hint = when {
                    count > 0 -> "$count 部有更新"
                    allUpdateCount > 0 -> "已在继续观看"
                    state.following.all { it.isCaughtUp(history[it.card.id]) } -> "已全部追平"
                    else -> "暂无更新"
                }
                OverviewTitle("追更动态", AppTab.FOLLOWING, model, hint, count > 0)
                if (items.updates.isNotEmpty()) {
                    Surface(shape = RoundedCornerShape(19.dp), color = CardSurface, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 2.dp)) {
                            items.updates.forEachIndexed { index, show ->
                                if (index > 0) HorizontalDivider(Modifier.padding(start = 57.dp), color = Line)
                                OverviewUpdateRow(
                                    show = show, action = show.resumeLabel(history[show.card.id]),
                                    onOpen = { model.playFromLibrary(show.card) },
                                )
                            }
                        }
                    }
                }
            }
        }
        if (items.favorites.isNotEmpty()) item(key = "favorites") {
            Column(Modifier.padding(horizontal = 16.dp)) {
                OverviewTitle("最近收藏", AppTab.FAVORITES, model)
                OverviewPosters(items.favorites, columns, following, false, model::openDrama)
            }
        }
        if (items.watching.isEmpty() && items.favorites.isEmpty() && state.following.isEmpty() && error == null) {
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    if (history.isNotEmpty()) OverviewTitle("观看历史", AppTab.HISTORY, model)
                    EmptyPrompt(
                        if (history.isEmpty()) "片单还是空的" else "最近看的剧都看完了",
                        "看过的剧、收藏和追更会在这里汇总。",
                    )
                }
            }
        }
    }
    }
}

@Composable
private fun OverviewTitle(title: String, tab: AppTab, model: HongguoViewModel, note: String = "", highlight: Boolean = false) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { model.selectTab(tab) }
        .heightIn(min = 44.dp).testTag("overview_all_${tab.name.lowercase()}"),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ink)
        if (note.isNotEmpty()) Text(note, modifier = Modifier.padding(start = 8.dp),
            color = if (highlight) AccentInk else Muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.weight(1f))
        Text("全部${tab.channelLabel}", fontSize = 12.sp, color = Muted)
        Icon(AppIcons.ChevronRight, null, Modifier.size(16.dp), tint = Muted)
    }
}

@Composable
private fun OverviewPosters(
    entries: List<LibraryEntry>, columns: Int, following: Map<String, FollowingEntry>,
    watching: Boolean, onClick: (DramaCard) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        entries.forEach { entry ->
            val show = following[entry.card.id]
            val card = show?.card ?: entry.card
            Column(Modifier.weight(1f).clickable(role = Role.Button) { onClick(card) }
                .testTag(if (watching) "chase_resume_${card.id}" else "overview_favorite_${card.id}")) {
                Box(Modifier.fillMaxWidth().aspectRatio(.82f).clip(RoundedCornerShape(11.dp)).background(Cream)) {
                    Cover(card.cover, card.title, Modifier.fillMaxSize())
                    if (watching) {
                        val next = if (entry.completed) entry.episodeIndex + 1 else entry.episodeIndex.coerceAtLeast(1)
                        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .8f))))
                            .padding(start = 6.dp, end = 3.dp, top = 22.dp, bottom = 9.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(AppIcons.PlayFilled, null, Modifier.size(15.dp), tint = Color.White)
                            Text("第 $next 集", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        WatchProgress(entry.copy(card = card), Modifier.align(Alignment.BottomCenter), Color.White.copy(alpha = .3f))
                        if (show != null && show.newEpisodeCount > 0) {
                            Text("新增 ${show.newEpisodeCount} 集", color = Color.White, fontSize = 11.sp,
                                modifier = Modifier.background(Orange, RoundedCornerShape(bottomEnd = 8.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
                        }
                    }
                }
                Text(card.title, modifier = Modifier.padding(top = 6.dp), fontSize = 14.sp, color = Ink,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        repeat(columns - entries.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun OverviewUpdateRow(show: FollowingEntry, action: String, onOpen: () -> Unit) {
    val card = show.card
    Row(Modifier.testTag("overview_update_${card.id}").fillMaxWidth()
        .clickable(role = Role.Button, onClick = onOpen).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Cover(card.cover, card.title, Modifier.size(64.dp, 84.dp).clip(RoundedCornerShape(9.dp)).background(Cream))
        Column(
            modifier = Modifier.weight(1f).height(84.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(card.title, fontSize = 15.sp, lineHeight = 20.sp, color = Ink, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(buildAnnotatedString {
                    pushStyle(SpanStyle(color = AccentInk))
                    append("更新至 ${card.episodeCount} 集")
                    pop()
                    append(" · 新增 ${show.newEpisodeCount} 集")
                }, fontSize = 12.sp, lineHeight = 16.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = SoftOrange,
                modifier = Modifier.align(Alignment.End),
            ) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Icon(AppIcons.PlayFilled, null, Modifier.size(14.dp), tint = AccentInk)
                    Text(action, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AccentInk)
                }
            }
        }
    }
}
