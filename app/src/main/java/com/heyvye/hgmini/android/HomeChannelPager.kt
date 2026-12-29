package com.heyvye.hgmini

import com.heyvye.hgmini.account.protocol.GuessBatch
import com.heyvye.hgmini.account.protocol.GuessCursor
import com.heyvye.hgmini.account.protocol.GuessTab

/** Core-backed channel pager for 真人剧/漫剧 using the shared feed cooldown store. */
internal class HomeChannelPager(
    private val history: RecommendationHistory,
    private val fetchFeed: suspend (String?, GuessCursor) -> GuessBatch,
) {
    private val streams = mutableMapOf<HomeFeed, GuessFeedPager>()

    fun supports(feed: HomeFeed) = feed == HomeFeed.LIVE_ACTION || feed == HomeFeed.COMIC
    fun activeSingleColumn(feed: HomeFeed) = feed in streams
    fun onVisible(feed: HomeFeed, ids: List<String>) { streams[feed]?.onVisible(ids) }

    @Suppress("UNUSED_PARAMETER")
    suspend fun page(
        feed: HomeFeed,
        historyKey: String,
        previous: FeedState,
        owner: String? = null,
        isCurrentOwner: () -> Boolean,
    ): DramaPage {
        val last = streams[feed]?.takeIf { it.owner == owner }
        val continuing = previous.items.isNotEmpty() && last != null
        val pager = if (continuing) last!! else {
            GuessFeedPager(
                owner = owner,
                fetch = fetchFeed,
                previous = last,
                history = history,
                historyKey = historyKey,
                tab = if (feed == HomeFeed.LIVE_ACTION) GuessTab.LIVE_ACTION else GuessTab.COMIC,
            ).also { streams[feed] = it }
        }
        return pager.next()
    }
}
