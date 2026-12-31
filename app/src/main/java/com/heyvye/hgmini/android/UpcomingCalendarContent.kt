// SPDX-License-Identifier: GPL-3.0-only
package com.heyvye.hgmini

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.heyvye.hgmini.account.AccountSessionStatus
import com.heyvye.hgmini.account.AccountState
import com.heyvye.hgmini.account.AccountViewModel
import com.heyvye.hgmini.account.protocol.RelatedWork
import com.heyvye.hgmini.account.protocol.ReservationOrigin
import com.heyvye.hgmini.account.protocol.UpcomingRankEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private data class UpcomingBoardState(
    val entries: List<UpcomingRankEntry> = emptyList(),
    val page: Int = 0,
    val totalPages: Int = 0,
    val loading: Boolean = false,
    val error: String? = null,
    val failedPage: Int = 1,
) {
    val hasMore: Boolean get() = page > 0 && page < totalPages
}

private val MonthDayCnRegex = Regex("(\\d{1,2})\\s*月\\s*(\\d{1,2})\\s*[日号]?")
private val MonthDaySepRegex = Regex("(?:\\d{4}[-/.])?(\\d{1,2})[-/.](\\d{1,2})")
private val MonthOnlyRegex = Regex("(\\d{1,2})\\s*月")

/** Extracts a compact two-line tear-off calendar stamp from a schedule string. */
internal fun parseScheduleTearOff(text: String): Pair<String, String> {
    val trimmed = text.trim()
    if (trimmed.contains("明天") || trimmed.contains("明日")) return "即将" to "明日"
    if (trimmed.contains("今天") || trimmed.contains("今日")) return "即将" to "今日"
    if (trimmed.contains("后天")) return "即将" to "后天"
    MonthDayCnRegex.find(trimmed)?.let { m ->
        return "${m.groupValues[1].toIntOrNull() ?: m.groupValues[1]}月" to m.groupValues[2].padStart(2, '0')
    }
    MonthDaySepRegex.find(trimmed)?.let { m ->
        val month = m.groupValues[1].toIntOrNull()
        val day = m.groupValues[2].toIntOrNull()
        if (month != null && month in 1..12 && day != null && day in 1..31) {
            return "${month}月" to day.toString().padStart(2, '0')
        }
    }
    MonthOnlyRegex.find(trimmed)?.let { m ->
        return "${m.groupValues[1].toIntOrNull() ?: m.groupValues[1]}月" to "待定"
    }
    return "排期" to "待定"
}

@Composable
internal fun ScheduleTearOffBadge(
    topLabel: String,
    bottomLabel: String,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .width(46.dp)
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, if (highlighted) AccentBorder else Line, RoundedCornerShape(12.dp))
            .background(CardSurface),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (highlighted) Orange else Cream)
                .padding(vertical = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = topLabel,
                color = if (highlighted) OnOrange else Muted,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
        Box(
            modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = bottomLabel,
                color = if (highlighted) AccentText else Ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.Black,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun UpcomingCalendarContent(
    model: HongguoViewModel,
    accountModel: AccountViewModel,
    filter: String,
    refreshKey: Int,
    modifier: Modifier = Modifier,
) {
    var board by remember(filter) { mutableStateOf(UpcomingBoardState()) }
    var loadJob by remember(filter) { mutableStateOf<Job?>(null) }
    val listState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val account by accountModel.reservationState.collectAsStateWithLifecycle()
    val local by accountModel.localState.collectAsStateWithLifecycle()
    val option = UpcomingBoards.firstOrNull { it.key == filter }

    fun load(page: Int) {
        val target = option ?: return
        if (page > 1 && board.loading) return
        if (page == 1) loadJob?.cancel()
        val previous = board
        board = previous.copy(loading = true, error = null)
        loadJob = scope.launch {
            try {
                val result = model.loadCalendarUpcoming(target.type, target.board, page)
                val entries = if (page == 1) result.entries else previous.entries + result.entries
                board = UpcomingBoardState(entries.distinctBy { it.series.id }, result.page, result.totalPages)
                if (page == 1) listState.scrollToItem(0)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                board = previous.copy(loading = false, error = readableFailure(error, "加载预约榜"), failedPage = page)
            }
        }
    }

    LaunchedEffect(filter) {
        if (option != null) load(1)
    }
    LaunchedEffect(refreshKey) {
        if (refreshKey <= 0) return@LaunchedEffect
        if (option != null) {
            board = UpcomingBoardState()
            load(1)
        } else {
            accountModel.refreshLocalReservations()
            if (account.sessionStatus == AccountSessionStatus.LOGGED_IN && !account.busy) accountModel.refresh()
        }
    }

    if (filter == "mine") {
        ReadableWidthPage {
            UpcomingScheduleList(accountModel, model::openDrama, modifier.fillMaxSize())
        }
        return
    }

    AdaptiveGridWidth(
        modifier = modifier.fillMaxWidth(),
        horizontalPadding = 32.dp,
        spacing = 10.dp,
        minColumns = 1,
        maxCellWidth = 520.dp,
    ) { columns ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = listState,
            modifier = Modifier.fillMaxSize().testTag("calendar_official_upcoming_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            itemsIndexed(board.entries, key = { _, entry -> entry.series.id }) { _, entry ->
                UpcomingReservationCard(entry, account, accountModel, local.ready)
            }
            when {
                board.loading -> item(span = { GridItemSpan(maxLineSpan) }) { LoadAheadFooter("calendar_official_upcoming_loading") }
                board.error != null -> item(key = "retry", span = { GridItemSpan(maxLineSpan) }) {
                    board.error?.let { FailurePanel(it, onRetry = { load(board.failedPage) }) }
                }
                board.hasMore -> item(key = "next_page", span = { GridItemSpan(maxLineSpan) }) {
                    LaunchedEffect(board.page) { load(board.page + 1) }
                    LoadAheadFooter("calendar_official_upcoming_loading_more")
                }
                board.page > 0 && board.entries.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyPrompt("预约榜暂无内容", "可以切换分类或稍后刷新。")
                }
            }
        }
    }
}

@Composable
private fun UpcomingReservationCard(
    entry: UpcomingRankEntry,
    account: AccountState,
    accountModel: AccountViewModel,
    localReady: Boolean,
) {
    val series = entry.series
    val reservedCard = account.reservationCard(series.id)
    val action = account.reservationAction(
        reservedCard?.id ?: series.id,
        reservedCard,
        accountModel.sessionKey,
        accountModel.ownerKey,
        localReady,
    )
    var confirming by remember(series.id, action) { mutableStateOf(false) }
    val work = RelatedWork(
        series = series,
        season = "",
        upcoming = true,
        reservationOrigin = ReservationOrigin.DEFAULT,
    )
    CategoryDramaCard(
        card = DramaCard(series.id, series.title, series.cover, 0, series.description),
        badge = if (entry.rank in 1..3) "TOP${entry.rank}" else null,
        metaText = "待上线",
        actionLabel = action.label,
        actionIcon = if (action.reserved) AppIcons.Check else AppIcons.Bookmark,
        actionBackground = if (action.reserved) SoftOrange else Orange,
        actionForeground = if (action.reserved) AccentInk else OnOrange,
        actionEnabled = action.enabled,
        tag = "calendar_upcoming_${series.id}",
        actionTag = "calendar_reserve_${series.id}",
        onAction = { confirming = true },
    )
    if (confirming) {
        ReservationConfirmation(action, accountModel, series.title, work, "calendar_reserve_confirm") { confirming = false }
    }
}
