// SPDX-License-Identifier: GPL-3.0-only
package com.heyvye.hgmini.comments

import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SeriesReview(
    val id: String,
    val author: String,
    /** Real reviewer avatar URL when the core response provides one. */
    val avatarUrl: String? = null,
    val text: String,
    /** Server timestamp in seconds; 0 when the payload carries none. */
    val createdAt: Long,
    val likes: Long,
    /** The reviewer's score, normally 0..10; 0 when absent. */
    val score: Double,
)

data class SeriesReviewPage(
    val items: List<SeriesReview>,
    val total: Int?,
    val averageScore: Double,
    val bookName: String,
    val nextOffset: Int,
    val hasMore: Boolean,
)

/** Solid badge tiers for the score shown in place of an avatar. */
internal enum class ReviewScoreTier { GRAY, YELLOW, ORANGE, RED }

/** Display helpers are pure so they can be checked on the JVM. */
internal object SeriesReviewFormat {
    private val AUTO_NAME = Regex("^用户(\\d+)$")

    /** 1–4 gray, 5–6 yellow, 7–8 orange, 9–10 red. */
    fun scoreTier(score: Double): ReviewScoreTier = when {
        score >= 9.0 -> ReviewScoreTier.RED
        score >= 7.0 -> ReviewScoreTier.ORANGE
        score >= 5.0 -> ReviewScoreTier.YELLOW
        else -> ReviewScoreTier.GRAY
    }

    /** The App endpoint anonymizes names to 用户12345678; show 红果用户 5678 instead. */
    fun displayName(author: String): String {
        val name = author.trim()
        val match = AUTO_NAME.matchEntire(name) ?: return name
        return "红果用户 ${match.groupValues[1].takeLast(4)}"
    }

    fun score(value: Double): String =
        if (!value.isFinite() || value <= 0.0) "" else DecimalFormat("0.#").format(value)

    /** Detail-page counters: 8480 万, 59 万; the caller adds the metric name. */
    fun compactWan(value: Long): String {
        if (value <= 0L) return ""
        return when {
            value >= 100_000_000L -> "${(value + 50_000_000L) / 100_000_000L} 亿"
            value >= 10_000L -> "${(value + 5_000L) / 10_000L} 万"
            else -> value.toString()
        }
    }

    fun time(seconds: Long, nowSeconds: Long = System.currentTimeMillis() / 1000L): String {
        if (seconds <= 0L) return ""
        val diff = (nowSeconds - seconds).coerceAtLeast(0L)
        return when {
            diff < 60L -> "刚刚"
            diff < 3_600L -> "${diff / 60L} 分钟前"
            diff < 86_400L -> "${diff / 3_600L} 小时前"
            diff < 86_400L * 30L -> "${diff / 86_400L} 天前"
            else -> SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date(seconds * 1000L))
        }
    }
}
