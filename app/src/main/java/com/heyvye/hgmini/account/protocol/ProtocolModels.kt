// SPDX-License-Identifier: GPL-3.0-only
package com.heyvye.hgmini.account.protocol

import java.io.IOException
import org.json.JSONArray
import org.json.JSONObject

data class Series(val id: String, val title: String, val cover: String = "", val description: String = "", val badge: String = "", val tags: String = "")

enum class ReservationOrigin { DEFAULT, DRAMA_CALENDAR }

internal fun dramaCalendarId(value: String): Long? = value.toLongOrNull()?.takeIf { it > 0 && it.toString() == value }

data class RelatedWork(val series: Series, val season: String, val upcoming: Boolean,
    val seasonNumber: Int = 0, val episodeCount: Int = 0,
    val releaseText: String = "", val reservationOrigin: ReservationOrigin = ReservationOrigin.DEFAULT,
    val albumId: String = "")

class AccountProtocolException(message: String, val errorCode: Int? = null, val requiresLogin: Boolean = false,
    val verificationStage: AccountVerificationStage? = null, val diagnostic: String? = null,
    val emptyResponse: Boolean = false, val businessRefusal: Boolean = false,
    val networkFailure: Boolean = false) : IOException(message)

enum class AccountVerificationStage(val label: String) { WEBSITE("官网登录"), CLOUD("云账号"), PROFILE("账号资料") }

internal fun validIdentifier(value: String): Boolean = value.matches(Regex("[0-9]{1,30}")) && value.any { it != '0' }
internal fun JSONArray.objects() = (0 until length()).mapNotNull { optJSONObject(it) }
internal fun JSONObject.str(key: String) = if (isNull(key)) "" else opt(key)?.toString()?.trim().orEmpty()
internal fun cleanUrl(value: String) = value.replace("\\/", "/").replace("\\u002F", "/", ignoreCase = true).replace("\\u0026", "&").replace("&amp;", "&")
