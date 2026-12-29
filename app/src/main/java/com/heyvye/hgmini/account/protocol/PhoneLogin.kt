package com.heyvye.hgmini.account.protocol

/** Phone formatting helpers only; login transport is provided by lvguo-core. */
object PhoneLogin {
    internal val internationalLengths = mapOf(
        "852" to 8..8, "853" to 8..8, "886" to 9..10,
        "1" to 10..10, "81" to 9..11, "82" to 8..11, "65" to 8..8, "60" to 9..10,
        "62" to 10..13, "95" to 9..10, "63" to 7..10, "84" to 9..10, "855" to 8..9,
        "971" to 9..9, "44" to 9..11, "61" to 9..10, "49" to 10..12,
    )

    internal fun internationalLength(countryCode: String): IntRange =
        internationalLengths[countryCode] ?: 5..(15 - countryCode.length)

    fun format(countryCode: String, number: String): String {
        val country = countryCode.trim().removePrefix("+")
        val digits = number.filterNot { it.isWhitespace() || it == '-' }
        require(country.matches(Regex("[1-9][0-9]{0,3}"))) { "请输入有效区号" }
        if (country == "86") {
            require(digits.matches(Regex("1[3-9][0-9]{9}"))) { "请输入有效手机号" }
        } else {
            require(digits.length in internationalLength(country) && digits.all { it in '0'..'9' }) { "请输入有效手机号" }
        }
        return "+$country $digits"
    }

    fun parse(raw: String): String {
        val value = raw.trim().replace(Regex("[()\\-]"), "")
        if (value.startsWith("+")) {
            val parts = value.split(Regex("\\s+"), limit = 2)
            require(parts.size == 2) { "国际手机号请使用 +区号 手机号 格式" }
            return format(parts[0], parts[1])
        }
        return format("86", value)
    }

    fun mask(formatted: String): String {
        val parts = formatted.trim().split(Regex("\\s+"), limit = 2)
        val country = if (parts.size == 2 && parts[0].startsWith("+")) parts[0] else "+86"
        val digits = parts.last()
        val body = when {
            digits.length >= 8 -> digits.take(3) + "****" + digits.takeLast(4)
            digits.length >= 5 -> digits.take(2) + "****" + digits.takeLast(2)
            else -> return "你的手机"
        }
        return if (country == "+86") body else "$country $body"
    }
}
