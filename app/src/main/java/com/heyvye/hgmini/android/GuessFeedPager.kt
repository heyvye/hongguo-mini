package com.heyvye.hgmini

import com.heyvye.hgmini.account.protocol.GuessBatch
import com.heyvye.hgmini.account.protocol.GuessCursor
import com.heyvye.hgmini.account.protocol.GuessTab
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Core-backed feed pager using the lvguo-core TV host dedup scheme. */
internal class GuessFeedPager(
    val owner: String?,
    private val fetch: suspend (String?, GuessCursor) -> GuessBatch,
    previous: GuessFeedPager? = null,
    private val history: RecommendationHistory? = null,
    private val historyKey: String = "anonymous",
    private val fallbackOldestOnEmpty: Boolean = false,
    private val tab: GuessTab = GuessTab.RECOMMEND,
) {
    private val cursor = GuessCursor(tab)
    private val queueSeen = linkedSetOf<String>()
    private val refreshAvoidIds: List<String> =
        if (previous != null && previous.owner == owner && previous.tab == tab && previous.historyKey == historyKey) {
            previous.recentQueueIds(FEED_REFRESH_AVOID_MAX)
        } else {
            emptyList()
        }
    var canRetryEmptyPage = false; private set
    var repeatedFirstPage: List<DramaCard> = emptyList(); private set

    fun onVisible(ids: List<String>) { /* core handles ranking */ }

    suspend fun next(autoContinueEmpty: Boolean = false): DramaPage {
        canRetryEmptyPage = false
        val cooldown = history?.let { store ->
            withContext(Dispatchers.IO) { store.feedCooldown(historyKey) }
        }.orEmpty()
        val recent = history?.let { store ->
            withContext(Dispatchers.IO) { store.feedRecent(historyKey) }
        }.orEmpty()
        currentCoroutineContext().ensureActive()
        cursor.filterIds = buildFilterIds(refreshAvoidIds, queueSeen, cooldown)
        cursor.cooledIds = cooldown.keys.toList()
        cursor.avoidIds = (recent + refreshAvoidIds).distinct()
        val batch = try {
            fetch(owner, cursor)
        } catch (failure: Exception) {
            currentCoroutineContext().ensureActive()
            if (!autoContinueEmpty) throw failure
            GuessBatch(emptyList(), cursor.session, more = false)
        }
        if (batch.session.isNotEmpty()) cursor.session = batch.session
        val rawCards = batch.cards.map { card ->
            DramaCard(card.series.id, card.series.title.ifBlank { "未命名短剧" }, card.series.cover,
                card.episodeCount.coerceAtLeast(0), card.series.description, card.firstEpisodeVid)
        }
        // The current queue IDs are sent on the next request; long-term filtering uses the
        // persisted cooldown map only and is written when a drama is actually opened/played.
        rawCards.forEach { queueSeen.add(it.id) }
        repeatedFirstPage = if (rawCards.isEmpty() && fallbackOldestOnEmpty) history?.let { store ->
            withContext(Dispatchers.IO) { store.recentHomeCards(historyKey) }
        }.orEmpty().take(6) else emptyList()
        cursor.offset += rawCards.size
        val more = batch.more
        canRetryEmptyPage = rawCards.isEmpty() && more
        return DramaPage(rawCards.ifEmpty { repeatedFirstPage }, more,
            cursor.offset.let { if (it <= 0) rawCards.size else it })
    }

    private fun recentQueueIds(limit: Int): List<String> =
        queueSeen.toList().asReversed().take(limit)

    private fun buildFilterIds(
        refreshIds: List<String>,
        queue: Collection<String>,
        cooldown: Map<String, Long>,
    ): List<String> {
        val out = linkedSetOf<String>()
        fun push(id: String) {
            if (out.size >= FEED_FILTER_MAX) return
            if (id.isNotEmpty() && id.matches(NUMERIC_ID)) out.add(id)
        }
        refreshIds.forEach(::push)
        queue.toList().asReversed().forEach(::push)
        cooldown.keys.forEach(::push)
        return out.toList()
    }

    private companion object {
        const val FEED_FILTER_MAX = 60
        const val FEED_REFRESH_AVOID_MAX = 30
        val NUMERIC_ID = Regex("[0-9]{1,30}")
    }
}

class NoNewRecommendationsException(val remembered: Int) : IOException("推荐接口未返回新作品")
