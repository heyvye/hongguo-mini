package com.heyvye.hgmini

enum class HomeFeed { RECOMMEND, GUESS, COMIC, LIVE_ACTION, ALL, AI_PLAY }

data class DiscoverRankType(val id: String, val label: String)

internal val DiscoverRankTypes = listOf(
    DiscoverRankType("all", "全部"),
    DiscoverRankType("comic_series_rank", "漫剧"),
    DiscoverRankType("ai_playlet", "AI剧"),
    DiscoverRankType("human", "真人剧"),
)

internal val HomeFeed.recommendType: String
    get() = when (this) {
        HomeFeed.COMIC -> "comic_series_rank"
        HomeFeed.AI_PLAY -> "ai_playlet"
        HomeFeed.LIVE_ACTION -> "human"
        else -> "all"
    }

internal val HomeFeed.recommendBoard: String
    get() = when (this) {
        HomeFeed.COMIC -> "comic_series_hot_rank"
        HomeFeed.AI_PLAY -> "ai_playlet_hot_sc"
        HomeFeed.LIVE_ACTION -> "human_hot_sc"
        else -> "ranklist_hot_sc"
    }

enum class BrowseContentMode(val key: String, val label: String) {
    CURATED("curated", "精选题材"),
    DETAILED("detailed", "精细主题/设定/背景");

    companion object {
        fun fromKey(key: String?): BrowseContentMode =
            entries.firstOrNull { it.key == key } ?: CURATED
    }
}

data class BrowseSelection(
    val genre: String = "comic_series",
    val options: Map<String, String> = emptyMap(),
    val contentMode: BrowseContentMode = BrowseContentMode.CURATED,
    val channel: String = "",
)

data class FilterOption(val id: String, val label: String)
data class FilterGroup(val key: String, val label: String, val options: List<FilterOption>)

internal object DiscoveryMapper {
    const val PAGE_SIZE = 18
    const val SEEN_LIMIT = 180

    fun seenTail(ids: List<String>): List<String> = ids.asReversed().asSequence()
        .filter { it.matches(Regex("[0-9]{1,30}")) }.distinct().take(SEEN_LIMIT).toList().asReversed()

    fun options(selection: BrowseSelection): Map<String, String> = selection.options
        .mapValues { it.value.trim() }
        .filterValues { it.isNotEmpty() && !it.equals("all", ignoreCase = true) }
}
