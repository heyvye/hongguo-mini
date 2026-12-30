package com.heyvye.hgmini.account.protocol

/** Mirrors lvguo-core hosts/android-tv SeasonTitle for grouping multi-season titles. */
internal object SeasonTitle {
    private const val NUM_CHARS = "0-9０-９零〇一二两三四五六七八九十百"
    private const val MAX_EXPLICIT = 999
    private const val MAX_BARE = 99

    private val SEASON_SUFFIX = Regex("""(?:第\s*)?([$NUM_CHARS]+)\s*[季部期]\s*$""")
    private val BRACKET_SEASON = Regex("""[【\[（(]\s*((?:第\s*)?[$NUM_CHARS]+\s*(?:[季部期])?)\s*[】\]）)]""")
    private val TRAILING_NUMBER = Regex("""([0-9０-９]+)\s*$""")
    private val TRAILING_CHINESE_NUMBER = Regex("""([零〇一二两三四五六七八九十百]+)\s*$""")
    private val NUM_RUN = Regex("""[$NUM_CHARS]+""")

    /** Remove a trailing explicit season suffix such as 第二季; keep the original if empty. */
    fun stripSeasonSuffix(title: String?): String {
        val value = title?.trim().orEmpty()
        if (value.isEmpty()) return ""
        val clean = SEASON_SUFFIX.replaceFirst(value, "").trim()
        return clean.ifEmpty { value }
    }

    /** Base series title used to group producer works across seasons. */
    fun groupKey(title: String?): String {
        val value = title?.trim().orEmpty()
        if (value.isEmpty()) return ""
        var text = value

        SEASON_SUFFIX.find(text)?.let { match ->
            val number = parseNumber(match.groupValues[1])
            if (number in 1..MAX_EXPLICIT) text = text.substring(0, match.range.first).trim()
        }

        text = stripBracketSeasons(text)

        TRAILING_NUMBER.find(text)?.let { match ->
            val number = parseDigits(match.groupValues[1])
            if (number in 1..MAX_BARE) text = text.substring(0, match.range.first).trim()
        }
        TRAILING_CHINESE_NUMBER.find(text)?.let { match ->
            val number = parseNumber(match.groupValues[1])
            if (number in 1..MAX_EXPLICIT) text = text.substring(0, match.range.first).trim()
        }
        return text.ifEmpty { value }
    }

    private fun stripBracketSeasons(text: String): String {
        var changed = false
        val out = BRACKET_SEASON.replace(text) { match ->
            val raw = match.groupValues[1]
            val num = NUM_RUN.find(raw)
            if (num == null) {
                match.value
            } else {
                val number = parseNumber(num.value)
                val explicit = raw.indexOf('第') >= 0 || raw.indexOf('季') >= 0 ||
                    raw.indexOf('部') >= 0 || raw.indexOf('期') >= 0
                val max = if (explicit) MAX_EXPLICIT else MAX_BARE
                if (number in 1..max) {
                    changed = true
                    ""
                } else {
                    match.value
                }
            }
        }
        return if (changed) out.trim() else text
    }

    /** Detect the season number from a title; return 0 when no reliable season is found. */
    fun seasonNumber(title: String?): Int {
        val text = title?.trim().orEmpty()
        if (text.isEmpty()) return 0

        SEASON_SUFFIX.find(text)?.let { match ->
            val number = parseNumber(match.groupValues[1])
            if (number in 1..MAX_EXPLICIT) return number
        }

        for (match in BRACKET_SEASON.findAll(text)) {
            val raw = match.groupValues[1]
            val num = NUM_RUN.find(raw) ?: continue
            val number = parseNumber(num.value)
            val explicit = raw.indexOf('第') >= 0 || raw.indexOf('季') >= 0 ||
                raw.indexOf('部') >= 0 || raw.indexOf('期') >= 0
            val max = if (explicit) MAX_EXPLICIT else MAX_BARE
            if (number in 1..max) return number
        }

        TRAILING_NUMBER.find(text)?.let { match ->
            val number = parseDigits(match.groupValues[1])
            if (number in 1..MAX_BARE) return number
        }

        TRAILING_CHINESE_NUMBER.find(text)?.let { match ->
            val number = parseNumber(match.groupValues[1])
            if (number in 1..MAX_EXPLICIT) return number
        }
        return 0
    }

    private fun parseNumber(raw: String?): Int {
        val text = raw?.replace(Regex("\\s+"), "").orEmpty()
        if (text.isEmpty()) return 0
        if (text.all(::isDigitChar)) return parseDigits(text)

        var total = 0
        var current = 0
        for (c in text) {
            val digit = chineseDigit(c)
            if (digit >= 0) {
                current = digit
            } else if (c == '十') {
                if (current == 0) current = 1
                total += current * 10
                current = 0
            } else if (c == '百') {
                if (current == 0) current = 1
                total += current * 100
                current = 0
            } else {
                return 0
            }
        }
        val number = total + current
        return if (number > 0) number else 0
    }

    private fun parseDigits(raw: String?): Int {
        if (raw.isNullOrEmpty()) return 0
        var number = 0L
        for (c in raw) {
            val digit = digitValue(c)
            if (digit < 0) return 0
            number = number * 10 + digit
            if (number > MAX_EXPLICIT) return 0
        }
        return number.toInt()
    }

    private fun isDigitChar(c: Char): Boolean = digitValue(c) >= 0

    private fun digitValue(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in '０'..'９' -> c - '０'
        else -> -1
    }

    private fun chineseDigit(c: Char): Int = when (c) {
        '零', '〇' -> 0
        '一' -> 1
        '二', '两' -> 2
        '三' -> 3
        '四' -> 4
        '五' -> 5
        '六' -> 6
        '七' -> 7
        '八' -> 8
        '九' -> 9
        else -> -1
    }
}
