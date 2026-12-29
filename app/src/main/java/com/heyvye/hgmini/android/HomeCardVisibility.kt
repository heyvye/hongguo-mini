// SPDX-License-Identifier: GPL-3.0-only
package com.heyvye.hgmini

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

internal val HomeFeed.channelLabel: String
    get() = when (this) {
        HomeFeed.ALL -> "全部"
        HomeFeed.AI_PLAY -> "AI剧"
        HomeFeed.LIVE_ACTION -> "真人剧"
        HomeFeed.COMIC -> "漫剧"
        else -> "推荐"
    }

internal val HomeFeed.loadingLabel: String
    get() = "正在查找新${channelLabel}…"

internal fun HongguoUiState.canReportHomeCards(binge: Boolean = false): Boolean {
    val feed = if (binge) bingeFeed else homeFeed
    val source = if (binge) this.binge else home
    return (tab == AppTab.HOME || tab == AppTab.BINGE) && selectedCard == null && !playerOpen && !themeOnboardingPending &&
        source.items.isNotEmpty() &&
        (if (binge) feed in listOf(HomeFeed.GUESS, HomeFeed.LIVE_ACTION, HomeFeed.COMIC) else feed in HomeFeedOrder)
}

/** Lazy grids can retain precomposed or animating entries outside their viewport. */
internal fun MutableMap<String, Int>.addVisibleCard(key: Any, top: Int, height: Int, start: Int, end: Int) {
    if (key is String && height > 0 && end > start && top < end && top + height > start) put(key, top)
}

/** Ignore non-card keys (search, continue watching, headers) and retain feed order across panes. */
internal fun FeedState.visibleCardIds(positions: Map<String, Int>): List<String> =
    items.mapNotNull { it.id.takeIf(positions::containsKey) }

/** Keep positions in the snapshot so a scrolling pane with unchanged card IDs cannot count as stationary. */
@Composable
internal fun HomeCardVisibilityEffect(
    state: HongguoUiState,
    model: HongguoViewModel,
    binge: Boolean = false,
    visiblePositions: (bottomInset: Int) -> Map<String, Int>,
) {
    if (!state.canReportHomeCards(binge) || !LocalPageActive.current || !LocalWindowInfo.current.isWindowFocused) return
    val feed = if (binge) state.bingeFeed else state.homeFeed
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val bottomInset = with(LocalDensity.current) { LocalNavClearance.current.roundToPx() }
    val positions by rememberUpdatedState(visiblePositions)
    LaunchedEffect(model, lifecycle, feed, bottomInset, binge) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            snapshotFlow { positions(bottomInset) }.collectLatest { visible ->
                if (visible.isEmpty()) return@collectLatest
                // Let an incoming page finish sliding in. A new scroll or layout cancels this delay.
                delay(300)
                val current = model.state.value
                val currentFeed = if (binge) current.bingeFeed else current.homeFeed
                val source = if (binge) current.binge else current.home
                if (!current.canReportHomeCards(binge) || currentFeed != feed ||
                    positions(bottomInset) != visible) return@collectLatest
                val ids = source.visibleCardIds(visible)
                if (ids.isNotEmpty()) model.onHomeCardsVisible(feed, ids, binge)
            }
        }
    }
}
