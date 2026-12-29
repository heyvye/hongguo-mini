// SPDX-License-Identifier: GPL-3.0-only
package com.heyvye.hgmini

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

private val PLATFORM_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
private val MonthDayCn = Regex("(\\d{1,2})\\s*月\\s*(\\d{1,2})\\s*[日号]?")
private val MonthDaySep = Regex("(?:\\d{4}[-/.])?(\\d{1,2})[-/.](\\d{1,2})")

/**
 * The expected release of an upcoming work, as the official app words it ("预计11月21日上线").
 * The platform's own text wins; otherwise [publishAtMs] is formatted in Beijing time, with the year only when it
 * differs from [nowMs]'s. Empty when neither is known.
 */
internal fun releaseLabel(text: String, publishAtMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    val clean = text.replace(Regex("\\s+"), " ").trim().take(40)
    if (clean.isNotEmpty() && (publishAtMs <= 0 || clean.any { it.isDigit() })) return clean
    if (publishAtMs <= 0) return ""
    val at = Instant.ofEpochMilli(publishAtMs).atZone(PLATFORM_ZONE)
    val year = if (at.year != ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMs), PLATFORM_ZONE).year) "${at.year}年" else ""
    val clock = if (at.hour != 0 || at.minute != 0) " %02d:%02d".format(at.hour, at.minute) else ""
    return "预计$year${at.monthValue}月${at.dayOfMonth}日${clock}上线"
}

/** Compact reservation-card date such as 1月15日, without 预计/上线 wording. */
internal fun releaseDateShort(text: String, publishAtMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    val label = releaseLabel(text, publishAtMs, nowMs).trim()
    if (label.isEmpty()) return "时间待定"
    MonthDayCn.find(label)?.let { match ->
        val month = match.groupValues[1].toIntOrNull()
        val day = match.groupValues[2].toIntOrNull()
        if (month != null && day != null && month in 1..12 && day in 1..31) return "${month}月${day}日"
    }
    MonthDaySep.find(label)?.let { match ->
        val month = match.groupValues[1].toIntOrNull()
        val day = match.groupValues[2].toIntOrNull()
        if (month != null && day != null && month in 1..12 && day in 1..31) return "${month}月${day}日"
    }
    val clean = label.replace("预计", "").replace("上线", "").trim()
    val today = Instant.ofEpochMilli(nowMs).atZone(PLATFORM_ZONE).toLocalDate()
    val relative = when {
        clean.contains("今天") || clean.contains("今日") -> today
        clean.contains("明天") || clean.contains("明日") -> today.plusDays(1)
        clean.contains("后天") -> today.plusDays(2)
        else -> null
    }
    if (relative != null) return "${relative.monthValue}月${relative.dayOfMonth}日"
    return if (clean.isBlank() || clean.contains("待公布") || clean.contains("待定") || clean.contains("排期")) "时间待定"
    else clean
}

/** Human-readable date group heading for upcoming reservation schedules. */
internal fun releaseDateHeading(text: String, publishAtMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    if (publishAtMs > 0) {
        val at = Instant.ofEpochMilli(publishAtMs).atZone(PLATFORM_ZONE)
        val today = Instant.ofEpochMilli(nowMs).atZone(PLATFORM_ZONE).toLocalDate()
        val days = java.time.temporal.ChronoUnit.DAYS.between(today, at.toLocalDate())
        val dateStr = "${at.monthValue}月${at.dayOfMonth}日"
        return when {
            days < 0 -> "$dateStr · 即将上线"
            days == 0L -> "今日上线 · $dateStr"
            days == 1L -> "明日上线 · $dateStr"
            days <= 30L -> "${days}天后 · $dateStr"
            else -> if (at.year != today.year) "${at.year}年$dateStr" else dateStr
        }
    }
    val clean = text.replace(Regex("\\s+"), " ").trim().take(40)
    return if (clean.isNotEmpty()) clean else "上线时间待公布"
}
