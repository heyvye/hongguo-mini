// SPDX-License-Identifier: GPL-3.0-only
package com.heyvye.hgmini.account.protocol

enum class RankBoard(val label: String, val board: String, val type: String) {
    ALL("综合", "ranklist_hot_sc", "all"),
    REAL("真人剧", "human_hot_sc", "human"),
    COMIC("漫剧", "comic_series_hot_rank", "comic_series_rank"),
    AI("AI 剧", "ai_playlet_hot_sc", "ai_playlet");

    val route: String get() = board
}

data class RankEntry(val series: Series, val rank: Int, val heat: String, val episodeCount: Int)

data class RankPage(val entries: List<RankEntry>, val page: Int, val totalPages: Int)

data class UpcomingRankEntry(
    val series: Series,
    val rank: Int,
    val expectedPublishText: String,
    val subscribeText: String,
)

data class UpcomingRankPage(val entries: List<UpcomingRankEntry>, val page: Int, val totalPages: Int)
