// SPDX-License-Identifier: GPL-3.0-only
package com.heyvye.hgmini.account.protocol

import java.net.URI

internal object ProfileRules {
    fun safeImageUrl(raw: Any?): String? {
        var value = raw as? String ?: return null
        if (value.isEmpty() || value.length > 2048 || value.any { it.isWhitespace() || it.isISOControl() }) return null
        if (value.startsWith("//")) value = "https:$value"
        else if (value.startsWith("http://", ignoreCase = true)) value = "https://" + value.substring(7)
        val uri = try { URI(value) } catch (_: Exception) { return null }
        if (!uri.scheme.equals("https", ignoreCase = true) || uri.host.isNullOrEmpty() || uri.rawUserInfo != null) return null
        return uri.toString()
    }
}
