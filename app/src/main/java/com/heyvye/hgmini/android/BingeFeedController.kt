// SPDX-License-Identifier: GPL-3.0-only
package com.heyvye.hgmini

import com.heyvye.hgmini.core.CoreClient
import com.heyvye.hgmini.core.CoreException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** 刷剧顶部两个下拉选项：体裁与播放单，默认「全部 + 推荐」。 */
enum class BingeGenre(val key: String, val label: String) {
    ALL("all", "全部"),
    COMIC("comic_series_rank", "漫剧"),
    HUMAN("human", "真人剧"),
    AI_PLAY("ai_playlet", "AI剧");

    companion object {
        fun fromKey(key: String?): BingeGenre = entries.firstOrNull { it.key == key } ?: ALL
    }
}

enum class BingePlaylist(val key: String, val label: String) {
    RECOMMEND("recommend", "推荐"),
    HOT("hot", "热榜"),
    NEW("new", "新剧");

    companion object {
        fun fromKey(key: String?): BingePlaylist = entries.firstOrNull { it.key == key } ?: RECOMMEND
    }
}

data class BingeSelection(
    val genre: BingeGenre = BingeGenre.ALL,
    val playlist: BingePlaylist = BingePlaylist.RECOMMEND,
)

/**
 * 刷剧专属的 lvguo-core feed.page 对接：按「体裁 + 播放单」维护 session 和本轮已返回的队列。
 * 推荐播放单使用推荐冷却与历史避让；热榜/新剧不套用推荐冷却，只传软避让。
 */
internal class BingeFeedController(
    private val history: RecommendationHistory,
) {
    private var activeSelection = BingeSelection()
    private var activeHistoryKey = ""
    private var session = ""
    private var offset = 0
    private var more = true
    private var roundSeen = linkedSetOf<String>()
    private var refreshAvoid = emptyList<String>()

    suspend fun page(selection: BingeSelection, historyKey: String, append: Boolean): DramaPage {
        when {
            selection != activeSelection -> {
                activeSelection = selection
                activeHistoryKey = historyKey
                session = ""
                offset = 0
                more = true
                roundSeen = linkedSetOf()
                refreshAvoid = emptyList()
            }
            !append -> {
                refreshAvoid = if (activeHistoryKey == historyKey) roundSeen.toList() else emptyList()
                activeHistoryKey = historyKey
                session = ""
                offset = 0
                more = true
                roundSeen = linkedSetOf()
            }
            activeHistoryKey != historyKey -> {
                activeHistoryKey = historyKey
                session = ""
                offset = 0
                more = true
                roundSeen = linkedSetOf()
                refreshAvoid = emptyList()
            }
        }
        if (!more) return DramaPage(emptyList(), false, offset)

        val (cooldown, recent) = withContext(Dispatchers.IO) {
            history.feedCooldown(historyKey) to history.feedRecent(historyKey)
        }
        val recommend = selection.playlist == BingePlaylist.RECOMMEND
        val avoid = (recent + refreshAvoid).distinct()
        val filter = if (recommend) (refreshAvoid + roundSeen + cooldown.keys).distinct() else emptyList()
        val params = JSONObject()
            .put("type", selection.genre.key)
            .put("playlist", selection.playlist.key)
            .put("session", session)
            .put("limit", 12)
        if (recommend) {
            params.put("filterIds", filter.joinToString(","))
            if (cooldown.isNotEmpty()) params.put("cooledIds", JSONArray(cooldown.keys.toList()))
        }
        if (avoid.isNotEmpty()) params.put("avoidIds", JSONArray(avoid))

        val data = try {
            CoreClient.call("feed.page", params)
        } catch (error: CoreException) {
            if (session.isNotEmpty() && error.message.orEmpty().contains("会话")) {
                session = ""
                params.put("session", "")
                CoreClient.call("feed.page", params)
            } else throw error
        }
        val returnedSession = data.optString("session", "")
        if (returnedSession.isNotBlank()) session = returnedSession
        val cards = parseFeedCards(data.optJSONArray("items"))
        offset += cards.size
        roundSeen += cards.map { it.id }
        val exhausted = data.optBoolean("exhausted", false)
        more = data.optBoolean("more", false) && cards.isNotEmpty() && !exhausted
        return DramaPage(cards, more, offset)
    }

    private fun parseFeedCards(arr: JSONArray?): List<DramaCard> {
        if (arr == null) return emptyList()
        val cards = mutableListOf<DramaCard>()
        for (i in 0 until arr.length()) {
            val row = arr.optJSONObject(i) ?: continue
            val id = row.optString("id").ifBlank { row.optString("seriesId") }
            if (!Regex("[0-9]{1,30}").matches(id)) continue
            val episodes = row.optInt("episodes", row.optInt("episodeCount", 0))
            cards += DramaCard(
                id = id,
                title = row.optString("title").ifBlank { "未命名短剧" },
                cover = row.optString("cover"),
                episodeCount = episodes,
                summary = row.optString("intro").ifBlank { row.optString("description") },
                firstEpisodeVid = row.optString("firstVid"),
            )
        }
        return cards
    }
}
