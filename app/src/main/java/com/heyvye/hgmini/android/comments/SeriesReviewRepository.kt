// SPDX-License-Identifier: GPL-3.0-only
package com.heyvye.hgmini.comments

import com.heyvye.hgmini.core.CoreClient
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

/** Core-backed series review loader; the first page is cached briefly with the detail panel. */
internal class SeriesReviewRepository(
    private val fetch: suspend (String, Int) -> JSONObject = ::fetchReviews,
    private val elapsed: () -> Long = { TimeUnit.NANOSECONDS.toMillis(System.nanoTime()) },
) {
    private data class Cached(val time: Long, val page: SeriesReviewPage)
    private val firstPages = LinkedHashMap<String, Cached>(16, .75f, true)
    private val firstPageMutex = Mutex()

    suspend fun page(seriesId: String, offset: Int): SeriesReviewPage {
        if (offset != 0) return load(seriesId, offset)
        return firstPageMutex.withLock {
            val cached = firstPages[seriesId]
            if (cached != null && elapsed() - cached.time < 120_000L) return@withLock cached.page
            val result = load(seriesId, offset)
            firstPages[seriesId] = Cached(elapsed(), result)
            if (firstPages.size > 16) firstPages.remove(firstPages.keys.first())
            result
        }
    }

    private suspend fun load(seriesId: String, offset: Int): SeriesReviewPage {
        val data = fetch(seriesId, offset)
        val items = mutableListOf<SeriesReview>()
        val arr = data.optJSONArray("items") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val row = arr.optJSONObject(i) ?: continue
            val id = row.optString("id")
            val text = row.optString("text").trim()
            if (id.isEmpty() || text.isEmpty()) continue
            val scoreRaw = row.optString("score").toDoubleOrNull() ?: row.optInt("rating", 0).toDouble()
            val avatar = row.optString("avatar").ifBlank { row.optString("avatar_url") }.takeIf { it.isNotBlank() }
            items += SeriesReview(
                id = id,
                author = row.optString("user").ifBlank { "红果用户" },
                avatarUrl = avatar,
                text = text,
                createdAt = row.optLong("created", 0L),
                likes = row.optLong("likes", 0L).coerceAtLeast(0L),
                score = scoreRaw,
            )
        }
        val total = data.optLong("total", -1L).takeIf { it >= 0 }?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt()
        val next = data.optInt("next_offset", offset + items.size)
        val hasMore = data.optBoolean("has_more", false) && data.optBoolean("has_more", false)
        return SeriesReviewPage(items, total, 0.0, "", next, hasMore)
    }
}

private suspend fun fetchReviews(seriesId: String, offset: Int): JSONObject =
    CoreClient.call("comments", JSONObject()
        .put("id", seriesId).put("vid", "").put("offset", offset).put("count", 20))

internal object SeriesReviewApi {
    val repository = SeriesReviewRepository()
}
