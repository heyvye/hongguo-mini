// SPDX-License-Identifier: GPL-3.0-only
package com.heyvye.hgmini.danmaku

import com.heyvye.hgmini.core.CoreClient
import org.json.JSONArray
import org.json.JSONObject

/** One official bullet comment, anchored to a playback offset within its episode. */
data class Danmaku(val id: String, val offsetMs: Long, val text: String, val diggCount: Int)

/** Core-backed danmaku source. The full episode timeline is fetched once and windowed locally. */
internal class DanmakuRepository {
    internal data class Window(val comments: List<Danmaku>, val nextStartMs: Long)

    private val cache = object : LinkedHashMap<String, List<Danmaku>>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Danmaku>>?) = size > 12
    }

    fun window(seriesId: String, vid: String, durationMs: Long, startMs: Long): Window {
        val key = "$seriesId:$vid"
        val all = synchronized(cache) { cache[key] } ?: run {
            val data = CoreClient.callBlocking("danmaku", JSONObject()
                .put("id", seriesId).put("vid", vid).put("all", true)
                .put("durationMs", durationMs.coerceAtLeast(0)))
            val items = parse(data.optJSONArray("items"))
            synchronized(cache) { cache[key] = items }
            items
        }
        val end = startMs + WINDOW_MS
        return Window(all.filter { it.offsetMs >= startMs && it.offsetMs < end }, end)
    }

    fun cancelAll() = Unit

    private fun parse(arr: JSONArray?): List<Danmaku> {
        if (arr == null) return emptyList()
        val out = ArrayList<Danmaku>(arr.length())
        for (i in 0 until arr.length()) {
            val row = arr.optJSONObject(i) ?: continue
            val text = row.optString("text")
            if (text.isBlank()) continue
            out += Danmaku(row.optString("id", "$i"), row.optLong("offsetMs", 0L), text, row.optInt("likes", 0))
        }
        return out.sortedBy { it.offsetMs }
    }

    companion object {
        const val WINDOW_MS = 30_000L
    }
}

internal object DanmakuApi {
    val repository: DanmakuRepository by lazy { DanmakuRepository() }
}
