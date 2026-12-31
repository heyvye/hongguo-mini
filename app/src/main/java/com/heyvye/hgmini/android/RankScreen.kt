package com.heyvye.hgmini

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.heyvye.hgmini.account.protocol.RankBoard
import com.heyvye.hgmini.account.protocol.RankEntry
import java.util.Locale

/** Header button that opens the full boards. */
@Composable
internal fun RankEntryButton(model: HongguoViewModel, tag: String) {
    IconButton(onClick = model::openRank, modifier = Modifier.testTag(tag)) {
        Icon(AppIcons.Leaderboard, "榜单", tint = Ink)
    }
}

/** The four drama boards, styled with the shared Scheme-A cinema hero & TOP 3 podium. */
@Composable
internal fun RankScreen(state: HongguoUiState, model: HongguoViewModel) {
    BackHandler(enabled = LocalPageActive.current, onBack = model::closeRank)
    val listState = key(state.rankBoard) { rememberLazyListState() }
    if (isWideLayout()) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Canvas).testTag("rank_screen")) {
            val leftWidth = twoPaneLeftWidth(maxWidth)
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.width(leftWidth).fillMaxHeight()) {
                    RankHeroHeader(state, model, landscapeTopExtra = 8.dp)
                }
                Box(Modifier.width(1.dp).fillMaxHeight().background(Line))
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    RankList(state = state, model = model, listState = listState, modifier = Modifier.fillMaxSize())
                }
            }
        }
    } else {
        Column(Modifier.fillMaxSize().background(Canvas).testTag("rank_screen")) {
            RankHeroHeader(state, model)
            Box(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentAlignment = Alignment.TopCenter,
            ) {
                RankList(
                    state = state,
                    model = model,
                    listState = listState,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun RankHeroHeader(state: HongguoUiState, model: HongguoViewModel, landscapeTopExtra: Dp = 0.dp) {
    val boards = RankBoard.entries
    val ink = LocalHongguoPalette.current.heroInk
    EditorialHeroHeader(
        onBack = model::closeRank,
        backTag = "rank_back",
        landscapeTopExtra = landscapeTopExtra,
        centerContent = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("红果热播榜单", color = ink, fontSize = 17.sp, fontWeight = FontWeight.Black)
                Text("每日实时更新 · 发现当下最火", color = ink.copy(alpha = 0.78f), fontSize = 11.sp)
            }
        },
        bottomContent = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .selectableGroup()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                boards.forEach { board ->
                    RankBoardPill(
                        label = board.label,
                        selected = state.rankBoard == board,
                        tag = "rank_board_${board.route}",
                    ) { model.selectRankBoard(board) }
                }
            }
        },
    )
}

@Composable
private fun RankBoardPill(label: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    val palette = LocalHongguoPalette.current
    val border = if (selected) palette.heroSelectionBorder else null
    val inactiveInk = palette.heroInk.copy(alpha = if (palette.isDark) 0.80f else 0.92f)
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) palette.heroSelection else palette.heroControl)
            .then(if (border != null) Modifier.border(1.dp, border, CircleShape) else Modifier)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected }
            .heightIn(min = 34.dp)
            .padding(horizontal = 15.dp, vertical = 7.dp)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) palette.heroSelectionInk else inactiveInk,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun RankList(state: HongguoUiState, model: HongguoViewModel, listState: LazyListState, modifier: Modifier) {
    // Landscape lets the scrolling list continue under the transparent status bar, like the detail page.
    val topPad = if (isWideLayout()) landscapeTop(extra = 8.dp) else 14.dp
    LazyColumn(
        modifier = modifier.testTag("rank_list"),
        state = listState,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topPad, bottom = 14.dp).plusNavClearance(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val entries = state.rankEntries
        if (entries.size >= 3) {
            item(key = "drama_podium") {
                DramaTopThreePodium(entries.take(3)) { model.openDrama(it.toCard()) }
            }
            items(entries.drop(3), key = { it.series.id }) { entry ->
                RankRow(entry) { model.openDrama(entry.toCard()) }
            }
        } else {
            items(entries, key = { it.series.id }) { entry ->
                RankRow(entry) { model.openDrama(entry.toCard()) }
            }
        }
        when {
            state.rankError != null -> item { FailurePanel(state.rankError, model::retryRank) }
            state.rankLoading -> item {
                Box(Modifier.fillMaxWidth().padding(vertical = 20.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = Orange)
                }
            }
            state.hasMoreRanks -> item {
                LaunchedEffect(state.rankBoard, state.rankPage) {
                    model.loadMoreRank()
                }
            }
        }
    }
}

@Composable
internal fun DramaTopThreePodium(topThree: List<RankEntry>, onOpen: (RankEntry) -> Unit) {
    // Visual podium order: 2nd (left) · 1st (center, elevated) · 3rd (right)
    val podium = listOf(topThree[1] to 2, topThree[0] to 1, topThree[2] to 3)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
    Row(
        modifier = Modifier.widthIn(max = 500.dp).fillMaxWidth().padding(top = 6.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        podium.forEach { (entry, rank) ->
            val isFirst = rank == 1
            val medal = editorialRankMedalColor(rank)
            Column(
                modifier = Modifier
                    .weight(if (isFirst) 1.14f else 1f)
                    .padding(bottom = if (isFirst) 8.dp else 0.dp)
                    .clickable(role = Role.Button) { onOpen(entry) }
                    .testTag("rank_${entry.series.id}"),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(DramaPosterRatio)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Cream)
                        .then(if (isFirst) Modifier.border(2.dp, medal, RoundedCornerShape(14.dp)) else Modifier),
                ) {
                    Cover(entry.series.cover, entry.series.title, Modifier.fillMaxSize())
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .align(Alignment.BottomCenter)
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)))),
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(medal)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text("TOP $rank", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Black)
                    }
                    if (entry.heat.isNotBlank()) {
                        Text(
                            text = entry.heat,
                            color = Color.White.copy(alpha = 0.94f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 7.dp, vertical = 5.dp),
                        )
                    }
                }
                Text(
                    text = entry.series.title,
                    color = Ink,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (entry.episodeCount > 0) "全 ${entry.episodeCount} 集" else "查看剧集",
                    color = Muted,
                    fontSize = 11.sp,
                    maxLines = 1,
                )
            }
        }
    }
    }
}

@Composable
private fun ActorTopThreePodium(topThree: List<ActorRankEntry>, onSearch: (ActorRankEntry) -> Unit) {
    val podium = listOf(topThree[1] to 2, topThree[0] to 1, topThree[2] to 3)
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        podium.forEach { (entry, rank) ->
            val isFirst = rank == 1
            val medal = editorialRankMedalColor(rank)
            Surface(
                onClick = { onSearch(entry) },
                color = CardSurface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, if (isFirst) AccentBorder else Line),
                modifier = Modifier
                    .weight(if (isFirst) 1.12f else 1f)
                    .testTag("rank_actor_${entry.id}"),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = if (isFirst) 14.dp else 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(medal)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text("TOP $rank", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Black)
                    }
                    Box(
                        modifier = Modifier
                            .size(if (isFirst) 56.dp else 46.dp)
                            .clip(CircleShape)
                            .background(Cream)
                            .then(if (isFirst) Modifier.border(2.dp, medal, CircleShape) else Modifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            entry.name.take(1),
                            color = Ink,
                            fontSize = if (isFirst) 20.sp else 17.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clearAndSetSemantics { },
                        )
                        if (entry.avatar.isNotBlank()) {
                            AsyncImage(
                                model = entry.avatar,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    Text(
                        text = entry.name,
                        color = Ink,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                    if (entry.heat.isNotBlank()) {
                        Text(
                            text = entry.heat,
                            color = AccentInk,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActorRankRow(entry: ActorRankEntry, onSearch: () -> Unit) {
    Surface(
        onClick = onSearch,
        color = CardSurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Line),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("rank_actor_${entry.id}"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (entry.rank > 0) entry.rank.toString() else "–",
                modifier = Modifier.widthIn(min = 24.dp),
                color = if (entry.rank in 1..3) editorialRankMedalColor(entry.rank) else Muted,
                fontSize = 16.sp,
                fontWeight = FontWeight.Black,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
            Box(Modifier.size(46.dp).clip(CircleShape).background(Cream), contentAlignment = Alignment.Center) {
                Text(
                    entry.name.take(1),
                    color = Ink,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clearAndSetSemantics { },
                )
                if (entry.avatar.isNotBlank()) {
                    AsyncImage(
                        model = entry.avatar,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(entry.name, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (entry.heat.isNotBlank()) {
                    Text(entry.heat, color = AccentInk, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (entry.description.isNotBlank()) {
                    Text(entry.description, color = Muted, fontSize = 12.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Icon(AppIcons.Search, contentDescription = "搜索${entry.name}的作品", tint = Muted, modifier = Modifier.size(18.dp))
        }
    }
}

internal fun RankEntry.toCard() = DramaCard(series.id, series.title, series.cover, episodeCount, series.description)

@Composable
internal fun RankRow(entry: RankEntry, overlayRank: Boolean = false, onOpen: () -> Unit) {
    val tablet = isTabletLayout()
    val coverWidth = if (tablet) 96.dp else 66.dp
    val summaryLines = if (tablet) 3 else 2
    val rankText = if (entry.rank > 0) entry.rank.toString() else "–"
    Surface(
        onClick = onOpen,
        color = CardSurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Line),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("rank_${entry.series.id}"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!overlayRank) {
                Text(
                    text = rankText,
                    modifier = Modifier.width(26.dp),
                    color = if (entry.rank in 1..3) editorialRankMedalColor(entry.rank) else Muted,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Black,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
            Box(
                modifier = Modifier
                    .width(coverWidth)
                    .aspectRatio(DramaPosterRatio)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Cream),
            ) {
                Cover(entry.series.cover, entry.series.title, Modifier.fillMaxSize())
                if (overlayRank) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .align(Alignment.BottomCenter)
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)))),
                    )
                    Text(
                        text = rankText,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = entry.series.title,
                    color = Ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 20.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (entry.heat.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(SoftOrange)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(AppIcons.Fire, contentDescription = null, tint = AccentText, modifier = Modifier.size(12.dp))
                            Text(entry.heat, color = AccentText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                    if (entry.episodeCount > 0) {
                        Text("全 ${entry.episodeCount} 集", color = Muted, fontSize = 11.sp, maxLines = 1)
                    }
                }
                if (entry.series.description.isNotBlank()) {
                    Text(
                        text = entry.series.description,
                        color = Muted,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        maxLines = summaryLines,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
