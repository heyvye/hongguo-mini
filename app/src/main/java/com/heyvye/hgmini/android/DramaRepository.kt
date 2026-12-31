package com.heyvye.hgmini

import com.heyvye.hgmini.account.protocol.RankBoard
import com.heyvye.hgmini.account.protocol.RankEntry
import com.heyvye.hgmini.account.protocol.RankPage
import com.heyvye.hgmini.account.protocol.RelatedWork
import com.heyvye.hgmini.account.protocol.RelatedWorks
import com.heyvye.hgmini.account.protocol.Series
import com.heyvye.hgmini.account.protocol.UpcomingRankEntry
import com.heyvye.hgmini.account.protocol.UpcomingRankPage
import com.heyvye.hgmini.core.CoreClient
import com.heyvye.hgmini.core.CoreException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class DramaCard(
    val id: String,
    val title: String,
    val cover: String,
    val episodeCount: Int,
    val summary: String,
    val firstEpisodeVid: String = "",
    val commentCount: Long = 0,
)

data class Episode(val id: String, val index: Int, val title: String, val commentCount: Long = 0)

/** Whole-number compact count for play counts: 1.2万 -> 1万, 1.23亿 -> 1亿. */
internal fun formatCompactInteger(count: Long): String {
    if (count <= 0L) return ""
    return when {
        count >= 100_000_000L -> "${(count + 50_000_000L) / 100_000_000L}亿"
        count >= 10_000L -> "${(count + 5_000L) / 10_000L}万"
        else -> count.toString()
    }
}

/** Core heat is a subtitle string such as 717万; keep it whole-numbered and drop label prefixes. */
internal fun formatHeatValue(raw: String): String {
    val text = raw.trim()
        .removePrefix("红果热度值")
        .removeSuffix("热度")
        .trimStart(':', '：', ' ')
        .replace(",", "")
        .replace("，", "")
        .trim()
    if (text.isEmpty()) return ""
    val match = Regex("""^(\d+(?:\.\d+)?)\s*(亿|万)?$""").matchEntire(text) ?: return text
    val value = match.groupValues[1].toDoubleOrNull() ?: return text
    val unit = match.groupValues[2]
    val whole = kotlin.math.round(value).toLong()
    return when (unit) {
        "亿", "万" -> "$whole$unit"
        else -> whole.toString()
    }
}

internal fun formatRailCount(count: Long, fallback: String): String {
    if (count <= 0L) return fallback
    return when {
        count >= 100_000_000L -> {
            val tenths = (count + 5_000_000L) / 10_000_000L
            if (tenths % 10L == 0L) "${tenths / 10L}亿" else "${tenths / 10L}.${tenths % 10L}亿"
        }
        count >= 10_000L -> {
            val tenths = (count + 500L) / 1_000L
            if (tenths % 10L == 0L) "${tenths / 10L}万" else "${tenths / 10L}.${tenths % 10L}万"
        }
        else -> count.toString()
    }
}

data class CastMember(
    val id: String, val name: String, val role: String, val avatar: String, val intro: String,
    val userId: String = "", val encryptedId: String = "",
) {
    val isProducer: Boolean get() = role.contains("出品")
    val hasRedId: Boolean get() = userId.isNotBlank() && userId.all(Char::isDigit)
}

data class DramaDetail(
    val id: String,
    val title: String,
    val cover: String,
    val summary: String,
    val episodes: List<Episode>,
    val cast: List<CastMember> = emptyList(),
    val heatText: String = "",
    val favorites: Long = 0,
    val serializing: Boolean? = null,
    val statusText: String = "",
    val updateFrequency: String = "",
    val author: String = "",
    val authorId: String = "",
    val originalBook: String = "",
    val bookId: String = "",
    val multiSeason: Boolean = false,
    val seasonIndex: Int = 0,
    val relatedAlbumId: String = "",
) {
    val hasOfficialBook: Boolean get() = bookId.isNotBlank() && bookId.all(Char::isDigit)
    val hasBookHint: Boolean get() = hasOfficialBook || originalBook.isNotBlank()
}

data class BookInfo(
    val id: String = "",
    val name: String = "",
    val shortName: String = "",
    val author: String = "",
    val cover: String = "",
    val intro: String = "",
    val tags: List<String> = emptyList(),
    val readCount: Long = 0,
    val wordCount: Int = 0,
    val chapterCount: Int = 0,
    val score: String = "",
    val statusText: String = "",
) {
    val displayName: String get() = shortName.ifBlank { name }.trim()
}

internal fun bookNameFromOriginal(raw: String): String {
    val text = raw.trim()
    if (text.isEmpty()) return ""
    Regex("《([^》]+)》").find(text)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
    return text.replace(Regex("^改编自.*?《?"), "").removeSuffix("》").trim()
}

data class DramaPage(
    val items: List<DramaCard>,
    val hasMore: Boolean,
    val nextOffset: Int,
    val retryNeeded: Boolean = false,
)

data class BoardPage(
    val items: List<DramaCard>,
    val nextOffset: Int,
    val more: Boolean,
    val session: String,
)

data class RankBoardOption(val id: String, val label: String)

data class UpcomingBoardOption(val key: String, val label: String, val type: String, val board: String)

internal val UpcomingBoards = listOf(
    UpcomingBoardOption("all", "全部", "all", "ranklist_subscribe"),
    UpcomingBoardOption("comic_series_rank", "漫剧", "comic_series_rank", "comic_series_subscribe"),
    UpcomingBoardOption("ai_playlet", "AI剧", "ai_playlet", "ai_playlet_subscribe"),
    UpcomingBoardOption("human", "真人剧", "human", "human_subscribe"),
)

data class RankBoardPage(
    val entries: List<RankEntry>,
    val nextOffset: Int,
    val more: Boolean,
    val session: String,
)

data class PreparedVideo(
    val episodeId: String,
    val path: String,
    val requestId: Long = 0,
    val qualityLabel: String = "",
    val mediaUrl: String = "",
)

class DramaRepository {
    private val feedSessions = mutableMapOf<HomeFeed, Pair<String, String>>()
    private val filtersCache = mutableMapOf<String, List<FilterGroup>>()
    private val browsePagers = mutableMapOf<BrowseSelection, BrowsePager>()
    private val rankSessions = mutableMapOf<RankBoard, Pair<Int, String>>()
    private val upcomingSessions = mutableMapOf<String, Pair<Int, String>>()
    private val calendarSessions = mutableMapOf<String, String>()
    private val searchPages = mutableMapOf<String, Int>()

    suspend fun discover(
        feed: HomeFeed, offset: Int, seenIds: List<String>, historyIds: List<String> = emptyList(),
    ): DramaPage = runInterruptible(Dispatchers.IO) {
        val start = offset.coerceAtLeast(0)
        val type = when (feed) {
            HomeFeed.COMIC -> "comic_series_rank"
            HomeFeed.AI_PLAY -> "ai_playlet"
            HomeFeed.LIVE_ACTION -> "human"
            HomeFeed.ALL, HomeFeed.RECOMMEND, HomeFeed.GUESS -> "all"
        }
        val previous = if (start == 0) null else feedSessions[feed]
        val params = JSONObject()
            .put("type", type)
            .put("playlist", "recommend")
            .put("session", previous?.first.orEmpty())
            .put("limit", DiscoveryMapper.PAGE_SIZE)
            .put("filterIds", DiscoveryMapper.seenTail(seenIds).joinToString(","))
            .put("cooledIds", JSONArray(DiscoveryMapper.seenTail(historyIds.takeLast(60))))
            .put("avoidIds", JSONArray(historyIds.takeLast(60)))
        val data = CoreClient.callBlocking("feed.page", params)
        val session = data.optString("session", "")
        val items = parseCards(data.optJSONArray("items"))
        feedSessions[feed] = session to type
        val next = start + items.size
        val more = data.optBoolean("more", false) && items.isNotEmpty()
        DramaPage(items, more, next)
    }

    suspend fun filters(genre: String): List<FilterGroup> = runInterruptible(Dispatchers.IO) {
        val data = CoreClient.callBlocking("landpage.options", JSONObject().put("genre", normalizeGenre(genre)))
        val groups = mutableListOf<FilterGroup>()
        val arr = data.optJSONArray("groups") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val group = arr.optJSONObject(i) ?: continue
            val key = group.optString("key")
            val label = group.optString("label").replace("上架时间", "上架")
            val options = mutableListOf<FilterOption>()
            val opts = group.optJSONArray("options") ?: JSONArray()
            for (j in 0 until opts.length()) {
                val opt = opts.optJSONObject(j) ?: continue
                val id = opt.optString("id")
                val name = opt.optString("label").replace("上架时间", "上架")
                if (name.isBlank()) continue
                options += FilterOption(id, name)
            }
            if (options.isNotEmpty()) groups += FilterGroup(key, label.ifBlank { key }.replace("上架时间", "上架"), options)
        }
        filtersCache[normalizeGenre(genre)] = groups
        groups
    }

    /**
     * 分类筛选取数。精细模式与无栏目精选题材走单查询；“精选题材”的一个栏目可能对应多个
     * 条件查询，由宿主端合并分页器统一去重并按页返回。
     */
    suspend fun browse(selection: BrowseSelection, offset: Int, seenIds: List<String>): DramaPage = coroutineScope {
        val start = offset.coerceAtLeast(0)
        val genre = normalizeGenre(selection.genre)
        val normalized = selection.copy(genre = genre)
        val rawGroups = filtersCache[genre] ?: filters(genre)
        val queries = buildBrowseQueries(normalized, rawGroups)
        val pager = if (start == 0) {
            browsePagers.clear()
            BrowsePager(queries, seenIds).also { browsePagers[normalized] = it }
        } else {
            browsePagers[normalized] ?: BrowsePager(queries, seenIds).also { browsePagers[normalized] = it }
        }
        val items = pager.loadPage(DiscoveryMapper.PAGE_SIZE, 4)
        DramaPage(items, pager.hasMore(), start + items.size)
    }

    private class BrowseStream(
        val genre: String,
        val selected: Map<String, String>,
        var cursor: Int = 0,
        var session: String = "",
        var more: Boolean = true,
        val queue: ArrayDeque<DramaCard> = ArrayDeque(),
    )

    private inner class BrowsePager(queries: List<BrowseQuery>, initialSeen: List<String>) {
        private val streams = queries.map { BrowseStream(normalizeGenre(it.genre), it.selected) }
        private val seen = LinkedHashSet<String>(initialSeen)

        fun hasMore(): Boolean = streams.any { it.more || it.queue.isNotEmpty() }

        private fun drain(out: MutableList<DramaCard>, want: Int) {
            var progressed = true
            while (out.size < want && progressed) {
                progressed = false
                for (stream in streams) {
                    if (out.size >= want) break
                    val next = stream.queue.removeFirstOrNull() ?: continue
                    out += next
                    progressed = true
                }
            }
        }

        suspend fun loadPage(want: Int, maxRounds: Int): List<DramaCard> {
            val out = mutableListOf<DramaCard>()
            if (streams.isEmpty()) return out
            drain(out, want)
            var rounds = 0
            var lastError: Throwable? = null
            while (out.size < want && rounds < maxRounds && hasMore()) {
                val failedThisCall = HashSet<BrowseStream>()
                val active = streams.filter { it.more && it.queue.isEmpty() && it !in failedThisCall }
                if (active.isEmpty()) break
                val remaining = want - out.size
                val per = maxOf(4, minOf(18, (remaining + active.size - 1) / active.size + 2))
                val filterIds = JSONArray(DiscoveryMapper.seenTail(seen.toList()))
                val results = coroutineScope {
                    active.map { stream ->
                        async(Dispatchers.IO) {
                            runCatching {
                                val selected = JSONObject()
                                stream.selected.forEach { (key, value) -> selected.put(key, value) }
                                val params = JSONObject()
                                    .put("genre", stream.genre)
                                    .put("selected", selected)
                                    .put("offset", stream.cursor)
                                    .put("limit", per)
                                    .put("session", if (stream.cursor == 0) "" else stream.session)
                                    .put("filterIds", filterIds)
                                CoreClient.callBlocking("landpage.list", params)
                            }
                        }
                    }.awaitAll()
                }
                var anySuccess = false
                results.forEachIndexed { index, result ->
                    val stream = active[index]
                    val data = result.getOrNull()
                    if (data == null) {
                        failedThisCall += stream
                        lastError = result.exceptionOrNull()
                        return@forEachIndexed
                    }
                    anySuccess = true
                    val parsed = parseCards(data.optJSONArray("items"))
                    val next = data.optInt("next", stream.cursor + parsed.size).coerceAtLeast(stream.cursor + parsed.size)
                    stream.cursor = next
                    stream.session = data.optString("session", stream.session)
                    stream.more = data.optBoolean("more", false) && parsed.isNotEmpty()
                    parsed.forEach { card -> if (seen.add(card.id)) stream.queue.addLast(card) }
                }
                drain(out, want)
                rounds++
                if (out.size >= want) break
                if (!anySuccess) {
                    if (out.isEmpty() && lastError != null) throw lastError!!
                    break
                }
            }
            return out
        }
    }

    suspend fun calendarPage(
        genre: String, recent14: Boolean, offset: Int, seenIds: List<String>,
    ): DramaPage = runInterruptible(Dispatchers.IO) {
        val start = offset.coerceAtLeast(0)
        val normalized = normalizeGenre(genre)
        val key = "$normalized|${if (recent14) "14" else "7"}"
        val selected = JSONObject().put("sort", "online_time").put("days", if (recent14) "days_14" else "days_7")
        val params = JSONObject()
            .put("genre", normalized)
            .put("selected", selected)
            .put("offset", start)
            .put("limit", 18)
            .put("session", if (start == 0) "" else calendarSessions[key].orEmpty())
            .put("filterIds", JSONArray(DiscoveryMapper.seenTail(seenIds)))
        val data = CoreClient.callBlocking("landpage.list", params)
        calendarSessions[key] = data.optString("session", "")
        val items = parseCards(data.optJSONArray("items"))
        val next = data.optInt("next", start + items.size).coerceAtLeast(start + items.size)
        DramaPage(items, data.optBoolean("more", false) && items.isNotEmpty(), next)
    }

    suspend fun search(query: String, offset: Int): DramaPage = runInterruptible(Dispatchers.IO) {
        val clean = query.trim()
        val start = offset.coerceAtLeast(0)
        val page = if (start == 0) 1 else (searchPages[clean] ?: 1) + 1
        val result = runCatching {
            CoreClient.callBlocking("search", JSONObject().put("q", clean).put("page", page))
        }
        val data = result.getOrNull()
        val direct = data?.let { parseCards(it.optJSONArray("items")) }.orEmpty()
        if (data != null && (direct.isNotEmpty() || page > 1)) {
            searchPages[clean] = page
            val more = data.optBoolean("more", false) && direct.isNotEmpty()
            return@runInterruptible DramaPage(direct, more, start + direct.size)
        }
        // Some upstream keyword searches fail or come back empty (e.g. actor-name queries);
        // fall back to suggest's direct series cards so search still returns matches.
        if (page == 1) {
            val fallback = runCatching {
                CoreClient.callBlocking("suggest", JSONObject().put("q", clean).put("limit", 30))
            }.getOrNull()
            val fallbackItems = parseCards(fallback?.optJSONArray("series")).distinctBy { it.id }
            if (fallbackItems.isNotEmpty()) {
                return@runInterruptible DramaPage(fallbackItems, false, fallbackItems.size)
            }
        }
        if (data != null) return@runInterruptible DramaPage(emptyList(), false, 0)
        throw result.exceptionOrNull() ?: IOException("搜索服务暂不可用，请重试")
    }

    /** 首页四类 core 推荐榜（全部 / 漫剧 / AI剧 / 真人剧）。 */
    suspend fun recommendBoard(feed: HomeFeed, offset: Int, session: String): BoardPage =
        runInterruptible(Dispatchers.IO) {
            val start = offset.coerceAtLeast(0)
            val params = JSONObject()
                .put("type", feed.recommendType)
                .put("board", feed.recommendBoard)
                .put("offset", start)
                .put("session", session)
            val data = CoreClient.callBlocking("category.list", params)
            val items = parseCards(data.optJSONArray("items"))
            val next = data.optInt("next", start + items.size).coerceAtLeast(start + items.size)
            BoardPage(
                items = items,
                nextOffset = next,
                more = data.optBoolean("more", false) && items.isNotEmpty(),
                session = data.optString("session", session),
            )
        }

    suspend fun categoryBoards(type: String): List<RankBoardOption> = runInterruptible(Dispatchers.IO) {
        val data = CoreClient.callBlocking("category.options", JSONObject().put("type", type.ifBlank { "all" }))
        val arr = data.optJSONArray("boards") ?: JSONArray()
        buildList {
            for (i in 0 until arr.length()) {
                val row = arr.optJSONObject(i) ?: continue
                val id = row.optString("id").trim()
                val label = row.optString("label").trim()
                if (id.isEmpty() || label.isEmpty()) continue
                add(RankBoardOption(id, label))
            }
        }.distinctBy { it.id }
    }

    suspend fun rankBoardPage(type: String, board: String, offset: Int, session: String): RankBoardPage =
        runInterruptible(Dispatchers.IO) {
            val start = offset.coerceAtLeast(0)
            val params = JSONObject()
                .put("type", type.ifBlank { "all" })
                .put("board", board)
                .put("offset", start)
                .put("session", session)
            val data = CoreClient.callBlocking("category.list", params)
            val arr = data.optJSONArray("items")
            val items = parseCards(arr)
            val next = data.optInt("next", start + items.size).coerceAtLeast(start + items.size)
            val entries = items.mapIndexed { index, card ->
                val raw = arr?.optJSONObject(index)
                val plays = raw?.optLong("plays", 0L) ?: 0L
                val heat = if (plays > 0) "${formatCompactInteger(plays)}播放" else ""
                RankEntry(
                    Series(card.id, card.title, card.cover, card.summary,
                        if (card.episodeCount > 0) "全 ${card.episodeCount} 集" else "", ""),
                    start + index + 1,
                    heat,
                    card.episodeCount,
                )
            }
            RankBoardPage(
                entries = entries,
                nextOffset = next,
                more = data.optBoolean("more", false) && items.isNotEmpty(),
                session = data.optString("session", session),
            )
        }

    suspend fun rank(board: RankBoard, page: Int): RankPage = runInterruptible(Dispatchers.IO) {
        val previous = if (page <= 1) null else rankSessions[board]
        val offset = if (page <= 1) 0 else previous?.first ?: ((page - 1) * 20)
        val session = if (page <= 1) "" else previous?.second.orEmpty()
        val data = if (board == RankBoard.ALL) {
            val params = JSONObject()
                .put("board", board.board)
                .put("offset", offset)
                .put("session", session)
            CoreClient.callBlocking("rank", params)
        } else {
            // rank() always queries the "all" type; typed boards need category.list with the board's type.
            val params = JSONObject()
                .put("type", board.type)
                .put("board", board.board)
                .put("offset", offset)
                .put("session", session)
            CoreClient.callBlocking("category.list", params)
        }
        val items = parseCards(data.optJSONArray("items"))
        val next = data.optInt("next", offset + items.size)
        rankSessions[board] = next to data.optString("session", "")
        val more = data.optBoolean("more", false) && items.isNotEmpty()
        val entries = items.mapIndexed { index, card ->
            val raw = data.optJSONArray("items")?.optJSONObject(index)
            val plays = raw?.optLong("plays", 0L) ?: 0L
            val heat = if (plays > 0) "${formatCompactInteger(plays)}播放" else ""
            RankEntry(Series(card.id, card.title, card.cover, card.summary,
                if (card.episodeCount > 0) "全 ${card.episodeCount} 集" else "", ""),
                offset + index + 1, heat, card.episodeCount)
        }
        RankPage(entries, page, if (more) page + 1 else page)
    }

    internal suspend fun calendarUpcoming(type: String, board: String, page: Int): UpcomingRankPage =
        runInterruptible(Dispatchers.IO) {
            val safePage = page.coerceAtLeast(1)
            val previous = if (safePage <= 1) null else upcomingSessions[board]
            val offset = if (safePage <= 1) 0 else previous?.first ?: ((safePage - 1) * 20)
            val session = if (safePage <= 1) "" else previous?.second.orEmpty()
            val data = CoreClient.callBlocking("category.list", JSONObject()
                .put("type", type.ifBlank { "all" })
                .put("board", board)
                .put("offset", offset)
                .put("session", session))
            val arr = data.optJSONArray("items")
            val items = parseCards(arr)
            val next = data.optInt("next", offset + items.size).coerceAtLeast(offset + items.size)
            val more = data.optBoolean("more", false) && items.isNotEmpty()
            upcomingSessions[board] = next to data.optString("session", session)
            val rawById = buildMap {
                if (arr != null) for (i in 0 until arr.length()) {
                    val row = arr.optJSONObject(i) ?: continue
                    val id = row.optString("id").ifBlank { row.optString("seriesId") }
                    if (id.isNotEmpty()) put(id, row)
                }
            }
            val entries = items.mapIndexed { index, card ->
                val tags = rawById[card.id]?.optString("category").orEmpty().trim()
                UpcomingRankEntry(
                    series = Series(card.id, card.title, card.cover, card.summary, "", tags),
                    rank = offset + index + 1,
                    expectedPublishText = "",
                    subscribeText = "",
                )
            }
            UpcomingRankPage(entries, safePage, if (more) safePage + 1 else safePage)
        }

    suspend fun actorRank(board: ActorRankBoard, cursor: ActorRankCursor?): ActorRankPage =
        runInterruptible(Dispatchers.IO) {
            val offset = cursor?.offset ?: 0
            val data = CoreClient.callBlocking("celebrity.list", JSONObject()
                .put("listType", "hot").put("offset", offset).put("count", 20))
            val arr = data.optJSONArray("items") ?: JSONArray()
            val entries = mutableListOf<ActorRankEntry>()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val name = item.optString("name").trim()
                if (name.isEmpty()) continue
                val id = item.optString("actorId").ifBlank { item.optString("userId") }.ifBlank { name }
                entries += ActorRankEntry(id, name, item.optString("avatar"), offset + i + 1,
                    item.optString("fansCount"), item.optString("description"))
            }
            val hasMore = data.optBoolean("hasMore", false) && entries.isNotEmpty()
            ActorRankPage(entries, if (hasMore) ActorRankCursor(offset + entries.size, "") else null)
        }

    suspend fun suggestions(query: String): List<String> = runInterruptible(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty() || clean.length > 80) return@runInterruptible emptyList()
        val data = CoreClient.callBlocking("suggest", JSONObject().put("q", clean))
        val arr = data.optJSONArray("items") ?: JSONArray()
        (0 until arr.length()).mapNotNull { arr.optString(it).trim().takeIf(String::isNotEmpty) }
            .distinct().take(8)
    }

    suspend fun related(id: String): List<RelatedWork> = runInterruptible(Dispatchers.IO) {
        val data = CoreClient.callBlocking("related.works", JSONObject().put("id", id))
        val arr = data.optJSONArray("series") ?: JSONArray()
        val works = mutableListOf<RelatedWork>()
        for (i in 0 until arr.length()) {
            val row = arr.optJSONObject(i) ?: continue
            val sid = row.optString("id")
            val title = row.optString("title")
            if (sid.isBlank() || title.isBlank()) continue
            val episodes = row.optInt("episodes", 0)
            val upcoming = row.optBoolean("upcoming", false)
            val tag = row.optString("tag").trim()
            val seasonLabel = row.optString("seasonLabel").trim()
            val rawIndex = row.optInt("seasonIndex", 0)
            val seasonNumber = if (Regex("同\\s*IP", RegexOption.IGNORE_CASE).containsMatchIn(tag)) 0
                else RelatedWorks.parseSeasonNumber(tag).takeIf { it > 0 }
                    ?: rawIndex.takeIf { it > 0 }
                    ?: RelatedWorks.parseSeasonNumber(seasonLabel).takeIf { it > 0 }
                    ?: RelatedWorks.parseSeasonNumber(title).takeIf { it > 0 } ?: 0
            val season = tag.ifBlank { seasonLabel }.ifBlank { if (seasonNumber > 0) "第${seasonNumber}季" else "" }
            works += RelatedWork(
                Series(sid, title, row.optString("cover"),
                    "", if (upcoming) "待上线" else if (episodes > 0) "全 $episodes 集" else ""),
                season, upcoming, seasonNumber, episodes,
                albumId = row.optString("albumId").trim())
        }
        works.distinctBy { it.series.id }.take(30)
    }

    suspend fun upcomingRelease(work: RelatedWork): String = ""

    /** Same-album season list; separate from related.works so the related strip stays lazy. */
    suspend fun seasons(seriesId: String): List<RelatedWork> = runInterruptible(Dispatchers.IO) {
        val data = CoreClient.callBlocking("seasons", JSONObject().put("id", seriesId).put("quick", true))
        val arr = data.optJSONArray("items") ?: data.optJSONArray("seasons") ?: JSONArray()
        val works = mutableListOf<RelatedWork>()
        for (i in 0 until arr.length()) {
            val row = arr.optJSONObject(i) ?: continue
            val sid = row.optString("id")
            val title = row.optString("title")
            val number = row.optInt("number", 0)
            if (sid.isBlank() || title.isBlank() || number <= 0) continue
            val episodes = row.optInt("episodes", 0)
            works += RelatedWork(
                Series(sid, title, row.optString("cover"), "",
                    if (episodes > 0) "全 $episodes 集" else "待上线"),
                season = "第${number}季",
                upcoming = episodes <= 0,
                seasonNumber = number,
                episodeCount = episodes,
            )
        }
        works.distinctBy { it.series.id }
    }

    suspend fun bookInfo(seriesId: String): BookInfo? = runInterruptible(Dispatchers.IO) {
        val data = CoreClient.callBlocking("book.info", JSONObject().put("series", seriesId))
        val id = data.optString("id").trim()
        val name = data.optString("name").trim()
        val shortName = data.optString("shortName").trim()
        if (id.isBlank() || !Regex("[0-9]{1,30}").matches(id) || (name.isBlank() && shortName.isBlank())) {
            return@runInterruptible null
        }
        val tags = mutableListOf<String>()
        data.optJSONArray("tags")?.let { arr ->
            for (i in 0 until arr.length()) {
                val tag = arr.optString(i).trim()
                if (tag.isNotEmpty()) tags += tag
            }
        }
        BookInfo(
            id = id,
            name = name,
            shortName = shortName,
            author = data.optString("author").trim(),
            cover = data.optString("cover"),
            intro = data.optString("intro").trim(),
            tags = tags,
            readCount = data.optLong("readCount", 0),
            wordCount = data.optInt("wordCount", 0),
            chapterCount = data.optInt("chapterCount", 0),
            score = data.optString("score").trim(),
            statusText = data.optString("statusText").trim(),
        )
    }

    /** 红果号主页的短剧作品列表。 */
    suspend fun userWorks(userId: String): List<DramaCard> = runInterruptible(Dispatchers.IO) {
        val data = CoreClient.callBlocking("user.works", JSONObject().put("userId", userId.trim()))
        parseCards(data.optJSONArray("items"))
    }

    suspend fun details(card: DramaCard): DramaDetail = runInterruptible(Dispatchers.IO) {
        // The app reads favorite/history/reservations from its own account layer; lite avoids those extra cloud calls.
        val data = CoreClient.callBlocking("detail", JSONObject().put("id", card.id).put("lite", true))
        parseDetail(card, data)
    }

    /** Official detail page URL so chat apps can build a rich link card with title and cover. */
    suspend fun shareUrl(seriesId: String): String = officialDetailUrl(seriesId)

    private fun parseDetail(card: DramaCard, data: JSONObject): DramaDetail {
        val d = data.optJSONObject("detail") ?: throw IOException("详情数据为空")
        val episodes = mutableListOf<Episode>()
        val eps = d.optJSONArray("episodes") ?: JSONArray()
        for (i in 0 until eps.length()) {
            val e = eps.optJSONObject(i) ?: continue
            val vid = e.optString("vid")
            if (vid.isBlank()) continue
            episodes += Episode(vid, e.optInt("index", i + 1), e.optString("title"))
        }
        episodes.sortBy { it.index }
        val cast = mutableListOf<CastMember>()
        val castArr = d.optJSONArray("cast") ?: JSONArray()
        for (i in 0 until castArr.length()) {
            val c = castArr.optJSONObject(i) ?: continue
            val name = c.optString("name").trim().ifBlank { c.optString("nickname").trim() }
            if (name.isEmpty()) continue
            cast += CastMember(c.optString("id", name), name, c.optString("role").trim(),
                c.optString("avatar"), c.optString("intro").replace(Regex("<[^>]+>"), "").trim(),
                userId = c.optString("userId").trim(), encryptedId = c.optString("encryptedId").trim())
        }
        return DramaDetail(
            id = card.id,
            title = d.optString("title", card.title),
            cover = d.optString("cover", card.cover),
            summary = d.optString("intro", card.summary),
            episodes = episodes,
            cast = cast,
            heatText = d.optString("heat", "").trim(),
            favorites = d.optLong("collectCount", 0),
            serializing = when (d.optString("serialStatus", "")) {
                "ongoing" -> true
                "finished" -> false
                else -> null
            },
            statusText = d.optString("statusText", "").trim(),
            updateFrequency = d.optString("updateFrequency", "").trim(),
            author = d.optString("author").trim(),
            authorId = d.optString("authorId").trim(),
            originalBook = d.optString("originalBook").trim(),
            bookId = d.optString("bookId").trim(),
            multiSeason = d.optBoolean("multiSeason", false),
            seasonIndex = d.optInt("seasonIndex", 0),
            relatedAlbumId = d.optString("relatedAlbumId").trim(),
        )
    }

    internal suspend fun freshDetailsBatch(cards: List<DramaCard>): Map<String, DramaDetail> {
        val context = currentCoroutineContext()
        return runInterruptible(Dispatchers.IO) {
            val out = linkedMapOf<String, DramaDetail>()
            for (card in cards) {
                if (!context.isActive) break
                try {
                    val data = CoreClient.callBlocking("detail", JSONObject().put("id", card.id).put("lite", true).put("fresh", true))
                    out[card.id] = parseDetail(card, data)
                } catch (_: CoreException) { }
            }
            out
        }
    }

    suspend fun refreshedDetails(cards: List<DramaCard>): Map<String, DramaDetail> {
        val valid = cards.filter { Regex("[0-9]{1,30}").matches(it.id) }.distinctBy { it.id }
        val updated = linkedMapOf<String, DramaDetail>()
        for (batch in valid.chunked(8)) {
            currentCoroutineContext().ensureActive()
            try { updated.putAll(freshDetailsBatch(batch)) } catch (_: IOException) { }
        }
        return updated
    }

    suspend fun prepare(episode: Episode, seriesId: String, allowFallback: Boolean = true, quality: String = "",
                        progress: (String, Long, Long) -> Unit): PreparedVideo {
        progress("resolving", 0, -1)
        return runInterruptible(Dispatchers.IO) {
            val params = JSONObject().put("vid", episode.id)
            if (quality.isNotBlank()) params.put("q", quality)
            val data = CoreClient.callBlocking("play", params)
            val url = data.optString("mediaUrl", "")
            val local = data.optString("localFile", "")
            if (url.isBlank() && local.isBlank()) throw IOException("该集片源暂时不可用，请稍后重试")
            PreparedVideo(episode.id, local, qualityLabel = data.optString("definition", quality), mediaUrl = url)
        }
    }

    suspend fun warmNext(video: PreparedVideo, onReader: (Nothing?) -> Unit = {}) { }

    internal suspend fun warmRecommendation(video: PreparedVideo, positionMs: Long, onReader: (Nothing?) -> Unit) { }

    private fun normalizeGenre(genre: String) = when (genre) {
        "comic_series", "ai_series", "short_play" -> genre
        else -> "short_play"
    }

    private fun parseCards(arr: JSONArray?): List<DramaCard> {
        if (arr == null) return emptyList()
        val out = mutableListOf<DramaCard>()
        for (i in 0 until arr.length()) {
            val row = arr.optJSONObject(i) ?: continue
            val id = row.optString("id").ifBlank { row.optString("seriesId") }
            if (!Regex("[0-9]{1,30}").matches(id)) continue
            val title = row.optString("title").ifBlank { "未命名短剧" }
            val episodes = row.optInt("episodes", row.optInt("episodeCount", 0))
            out += DramaCard(id, title, row.optString("cover"), episodes,
                row.optString("intro"), row.optString("firstVid"))
        }
        return out.distinctBy { it.id }
    }
}

internal fun officialDetailUrl(seriesId: String): String =
    "https://hongguoduanju.com/detail?series_id=${seriesId.trim()}"

/** Never expose provider response bodies, signed URLs or device identifiers in UI. */
fun readableFailure(error: Throwable, action: String): String {
    val chain = generateSequence(error) { it.cause }.take(8).toList()
    val message = chain.mapNotNull { it.message }.firstOrNull { it.isNotBlank() }.orEmpty()
    val hint = chain.joinToString(" ") { it.message.orEmpty() }.lowercase()
    chain.firstNotNullOfOrNull { it as? NoNewRecommendationsException }?.let {
        return "推荐接口暂未返回新作品（最近已去重 ${it.remembered} 部），可稍后刷新，或切换其他分类继续发现。"
    }
    return when {
        chain.any { it is UnknownHostException } || hint.contains("network") || hint.contains("dns") -> "网络连接不可用，请检查网络后重试。"
        chain.any { it is SocketTimeoutException } || hint.contains("timeout") || hint.contains("超时") -> "连接超时，请稍后重试。"
        chain.any { it is SSLException } -> "安全连接失败，请检查网络和设备时间。"
        hint.contains("no space") || hint.contains("enospc") -> "设备存储空间不足，请清理空间后重试。"
        hint.contains("请先登录") || hint.contains("登录") -> message.ifBlank { "请先登录红果账号" }
        hint.contains("风控") || hint.contains("risk") || hint.contains("429") -> "片源服务暂时限制访问，请稍后重试。"
        hint.contains("片源") || hint.contains("无直链") || hint.contains("播放") -> message.ifBlank { "该集片源暂时不可用，可重试或选择其他集。" }
        message.isNotBlank() -> message
        else -> "${action}失败，请检查网络后重试。"
    }
}
