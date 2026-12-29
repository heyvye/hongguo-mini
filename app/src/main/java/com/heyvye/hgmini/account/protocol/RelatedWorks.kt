// SPDX-License-Identifier: GPL-3.0-only
package com.heyvye.hgmini.account.protocol

internal data class SeasonChoice(val number: Int, val work: RelatedWork?)

object RelatedWorks {
    private val SEASON_DIGITS = Regex("第(\\d{1,3})[季部]")
    private val SEASON_CHINESE = Regex("第([一二两三四五六七八九十]{1,4})[季部]")
    private val SEASON_LABEL = Regex("""第[0-9零〇一二两三四五六七八九十百千万]+[季部]""")
    private val SAME_IP = Regex("""同\s*IP""", RegexOption.IGNORE_CASE)
    private const val MAX_SEASON = 999

    internal fun parseSeasonNumber(text: String): Int {
        SEASON_DIGITS.find(text)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }?.let { return it }
        val cn = SEASON_CHINESE.find(text)?.groupValues?.get(1) ?: return 0
        return parseChineseNumber(cn)
    }

    private fun parseChineseNumber(text: String): Int {
        fun digit(c: Char): Int = when (c) {
            '一' -> 1; '二', '两' -> 2; '三' -> 3; '四' -> 4; '五' -> 5
            '六' -> 6; '七' -> 7; '八' -> 8; '九' -> 9; else -> -1
        }
        val ten = text.indexOf('十')
        if (ten < 0) return if (text.length == 1) digit(text[0]).coerceAtLeast(0) else 0
        val tens = when (ten) {
            0 -> 1
            1 -> digit(text[0]).takeIf { it > 0 } ?: return 0
            else -> return 0
        }
        val rest = text.substring(ten + 1)
        val ones = when (rest.length) {
            0 -> 0
            1 -> digit(rest[0]).takeIf { it > 0 } ?: return 0
            else -> return 0
        }
        return tens * 10 + ones
    }

    private fun labelledSeason(text: String): Int? {
        var number = 0
        for (label in SEASON_LABEL.findAll(text)) {
            val parsed = parseSeasonNumber(label.value)
            if (parsed == 0 || (number != 0 && number != parsed)) return null
            number = parsed
        }
        return number
    }

    private fun inferredCurrent(numbers: Set<Int>): Int? {
        if (numbers.isEmpty() || numbers.size >= MAX_SEASON) return null
        val range = 1..(numbers.size + 1)
        if (numbers.any { it !in range }) return null
        return range.firstOrNull { it !in numbers }
    }

    internal fun seasonChoices(currentId: String, currentTitle: String, works: List<RelatedWork>): List<SeasonChoice> {
        val byId = mutableMapOf<String, Int>()
        val seasons = mutableMapOf<Int, RelatedWork>()
        for (work in works) {
            val id = work.series.id
            val number = work.seasonNumber
            if (id.isBlank() || id == currentId || number !in 1..MAX_SEASON || SAME_IP.containsMatchIn(work.season)) continue
            for (text in listOf(work.season, work.series.title)) {
                val label = labelledSeason(text) ?: return emptyList()
                if (label != 0 && label != number) return emptyList()
            }
            val previous = byId.put(id, number)
            if (previous != null) {
                if (previous != number) return emptyList()
                continue
            }
            if (seasons.put(number, work) != null) return emptyList()
        }
        if (seasons.isEmpty()) return emptyList()
        val label = labelledSeason(currentTitle) ?: return emptyList()
        val current = if (label > 0) label else inferredCurrent(seasons.keys) ?: return emptyList()
        if (current in seasons) return emptyList()
        return (seasons.keys + current).sorted().map { SeasonChoice(it, seasons[it]) }
    }

    fun isSameIp(work: RelatedWork): Boolean = SAME_IP.containsMatchIn(work.season)

    fun nextSeason(works: List<RelatedWork>): RelatedWork? {
        val seasons = works.filter { it.seasonNumber > 0 }.associateBy { it.seasonNumber }
        val current = inferredCurrent(seasons.keys) ?: return null
        return seasons[current + 1]
    }
}
