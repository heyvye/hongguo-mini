package com.heyvye.hgmini.account

import android.content.Context
import android.util.Base64
import com.heyvye.hgmini.account.protocol.GuessBatch
import com.heyvye.hgmini.account.protocol.GuessCard
import com.heyvye.hgmini.account.protocol.GuessCursor
import com.heyvye.hgmini.account.protocol.GuessTab
import com.heyvye.hgmini.account.protocol.PhoneLogin
import com.heyvye.hgmini.account.protocol.RelatedWork
import com.heyvye.hgmini.account.protocol.ReservationOrigin
import com.heyvye.hgmini.account.protocol.Series
import com.heyvye.hgmini.DramaCard
import com.heyvye.hgmini.LibraryCodec
import com.heyvye.hgmini.LibraryEntry
import com.heyvye.hgmini.LibrarySnapshot
import com.heyvye.hgmini.comments.EpisodeComment
import com.heyvye.hgmini.comments.EpisodeCommentPage
import com.heyvye.hgmini.core.CoreClient
import com.heyvye.hgmini.core.CoreException
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** Core-backed single-account repository. Credentials, cloud lists and progress all live in lvguo-core. */
class AccountRepository(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val lock = Any()
    private val cachePreferences = context.applicationContext
        .getSharedPreferences(CACHE_PREFERENCES, Context.MODE_PRIVATE)
    private val cachedStartup = loadCachedStartup()
    private val mutableState = MutableStateFlow(initialState())
    val state: StateFlow<AccountState> = mutableState.asStateFlow()

    private var loggedIn = false
    private var profileId: String? = null
    private var accountId: String = "guest"
    private var ownerGeneration = 0L
    private var sessionSerial = 0L
    private var qrToken = ""
    private var smsSessionId = ""
    private var mfaTrigger: Channel<Unit>? = null
    private var loginJob: Job? = null
    private var mfaJob: Job? = null
    private var refreshJob: Job? = null
    private var countdownJob: Job? = null
    private var refreshGeneration = 0L
    private var sessionOperation = 0L
    private var sessionTransition = false
    private val progressLock = Any()
    private val pendingProgress = linkedMapOf<String, LibraryEntry>()
    private var progressJob: Job? = null

    val ownerKey: String? get() = synchronized(lock) {
        if (!loggedIn) null else profileId?.let { "$it:$ownerGeneration" }
    }
    val sessionKey: String get() = synchronized(lock) { "$accountId:$sessionSerial" }

    private data class CachedStartup(val profile: CloudProfile, val history: List<LibraryEntry>)

    private fun initialState(): AccountState {
        val baseline = AccountState(sessionStatus = AccountSessionStatus.RESTORING, busy = true)
        val cached = cachedStartup ?: return baseline
        return baseline.copy(profile = cached.profile, history = cached.history)
    }

    /** Last successful cloud history, per account, so cold start renders before the network refresh. */
    private fun loadCachedStartup(): CachedStartup? = runCatching {
        val rawProfile = cachePreferences.getString(KEY_PROFILE, null) ?: return@runCatching null
        val row = JSONObject(rawProfile)
        val id = row.optString("id")
        if (id.isBlank()) return@runCatching null
        val profile = CloudProfile(id, row.optString("name"), row.optString("avatar"))
        val history = LibraryCodec.decode(cachePreferences.getString(historyKey(id), null)).history
        CachedStartup(profile, history)
    }.getOrNull()

    private fun cacheProfile(profile: CloudProfile) {
        val editor = cachePreferences.edit()
        for (key in cachePreferences.all.keys) {
            if (key.startsWith(HISTORY_KEY_PREFIX) && key != historyKey(profile.id)) editor.remove(key)
        }
        editor.putString(KEY_PROFILE, profileJson(profile)).apply()
    }

    private fun cacheHistory(profile: CloudProfile, history: List<LibraryEntry>) {
        val encoded = runCatching { LibraryCodec.encode(LibrarySnapshot(history = history)) }.getOrNull() ?: return
        val editor = cachePreferences.edit()
        val previousId = cachedProfileId()
        if (previousId != null && previousId != profile.id) editor.remove(historyKey(previousId))
        editor.putString(KEY_PROFILE, profileJson(profile))
            .putString(historyKey(profile.id), encoded)
            .apply()
    }

    private fun clearCachedAccount() {
        val editor = cachePreferences.edit()
        for (key in cachePreferences.all.keys) {
            if (key == KEY_PROFILE || key.startsWith(HISTORY_KEY_PREFIX)) editor.remove(key)
        }
        editor.apply()
    }

    private fun cachedProfileId(): String? = runCatching {
        cachePreferences.getString(KEY_PROFILE, null)?.let { JSONObject(it).optString("id").takeIf { id -> id.isNotBlank() } }
    }.getOrNull()

    private fun profileJson(profile: CloudProfile): String = JSONObject()
        .put("id", profile.id).put("name", profile.nickname).put("avatar", profile.avatarUrl).toString()

    init {
        scope.launch(Dispatchers.IO) {
            try {
                CoreClient.awaitReady()
            } catch (error: Exception) {
                mutableState.update { it.copy(sessionStatus = AccountSessionStatus.SIGNED_OUT, busy = false, message = "核心初始化失败：${error.message}") }
                return@launch
            }
            refresh()
        }
    }

    fun recommendationHistoryKey(expectedOwner: String?): String = expectedOwner ?: "anonymous"

    fun selectSection(section: AccountSection) = mutableState.update { it.copy(selectedSection = section) }
    fun consumeMessage() = mutableState.update { it.copy(message = null) }
    fun consumeReservationResult(result: ReservationResult) = mutableState.update {
        if (it.reservationResult === result) it.copy(reservationResult = null) else it
    }

    fun refresh() {
        val start = synchronized(lock) {
            if (sessionTransition) return
            refreshGeneration++
            refreshGeneration to sessionOperation
        }
        val refreshToken = start.first
        val sessionToken = start.second
        fun isCurrent(): Boolean = synchronized(lock) {
            refreshGeneration == refreshToken && sessionOperation == sessionToken && !sessionTransition
        }
        refreshJob?.cancel()
        refreshJob = scope.launch(Dispatchers.IO) {
            try {
                CoreClient.awaitReady()
                if (!isCurrent()) return@launch
                val accountsData = runCatching { CoreClient.call("accounts.list") }.getOrNull()
                if (!isCurrent()) return@launch
                val savedAccounts = if (accountsData != null) {
                    pruneToSingleAccount(accountsData.optString("activeId"), parseAccounts(accountsData))
                } else mutableState.value.savedAccounts
                if (!isCurrent()) return@launch
                val me = CoreClient.call("me")
                if (!isCurrent()) return@launch
                val isLogged = me.optBoolean("loggedIn", false)
                if (!isLogged) {
                    val applied = synchronized(lock) {
                        if (!isCurrent()) return@synchronized false
                        if (loggedIn) sessionSerial++
                        loggedIn = false
                        profileId = null
                        accountId = "guest"
                        ownerGeneration++
                        true
                    }
                    if (!applied) return@launch
                    clearCachedAccount()
                    mutableState.update { current ->
                        if (!isCurrent()) current else AccountState(
                            sessionStatus = AccountSessionStatus.SIGNED_OUT, busy = false,
                            selectedSection = current.selectedSection, lastSyncAt = current.lastSyncAt,
                            savedAccounts = savedAccounts,
                        )
                    }
                    return@launch
                }
                val p = me.optJSONObject("profile")
                val uid = p?.optString("uid").orEmpty()
                val cloud = CloudProfile(uid, p?.optString("name").orEmpty(), p?.optString("avatar").orEmpty())
                val previousProfileId = mutableState.value.profile?.id
                val changed = synchronized(lock) {
                    if (!isCurrent()) return@synchronized null
                    val changed = !loggedIn || profileId != uid
                    loggedIn = true
                    profileId = uid
                    accountId = me.optString("accountId", "default")
                    if (changed) { ownerGeneration++; sessionSerial++ }
                    changed
                } ?: return@launch
                val switched = previousProfileId != null && previousProfileId != uid
                mutableState.update { current ->
                    if (!isCurrent()) current else current.copy(
                        sessionStatus = AccountSessionStatus.LOGGED_IN, busy = true,
                        profile = cloud, websiteProfile = null, savedAccounts = savedAccounts,
                        localReadFailed = false, localClearFailed = false, sessionExpired = false,
                        history = if (switched) emptyList() else current.history,
                        favorites = if (switched) emptyList() else current.favorites,
                    )
                }
                if (changed) cacheProfile(cloud)

                val history = runCatching {
                    if (!isCurrent()) return@launch
                    CoreClient.call("history.list", JSONObject().put("limit", 100))
                }.mapCatching { mapHistory(it) }
                if (!isCurrent()) return@launch
                history.getOrNull()?.let { cacheHistory(cloud, it) }
                if (!isCurrent()) return@launch
                val favorites = runCatching {
                    if (!isCurrent()) return@launch
                    mapFavorites(CoreClient.call("favorites.list"))
                }
                if (!isCurrent()) return@launch
                val upcoming = runCatching {
                    if (!isCurrent()) return@launch
                    mapReservations(CoreClient.call("reservations.list", JSONObject().put("online", false)))
                }
                if (!isCurrent()) return@launch
                val online = runCatching {
                    if (!isCurrent()) return@launch
                    mapReservations(CoreClient.call("reservations.list", JSONObject().put("online", true)))
                }
                if (!isCurrent()) return@launch
                mutableState.update { current ->
                    if (!isCurrent()) return@update current
                    val upItems = upcoming.getOrNull().orEmpty()
                    val onItems = online.getOrNull().orEmpty()
                    val upEntries = upItems.map { it.entry }
                    val onEntries = onItems.map { it.entry }
                    val allReservations = (upEntries + onEntries).distinctBy { it.card.id }
                    val onlineIds = onEntries.map { it.card.id }.toSet()
                    val releaseTexts = current.reservationReleaseTexts.toMutableMap()
                    val itemIds = current.reservationItemIds.toMutableMap()
                    for (item in upItems + onItems) {
                        val entry = item.entry
                        itemIds[entry.card.id] = item.itemId
                        val pt = entry.card.summary
                        if (pt.isNotBlank()) releaseTexts[entry.card.id] = pt
                    }
                    current.copy(
                        busy = false,
                        history = history.getOrNull() ?: current.history,
                        favorites = favorites.getOrNull() ?: current.favorites,
                        likes = emptyList(),
                        reservations = allReservations,
                        reservationOnlineIds = onlineIds,
                        reservationItemIds = itemIds,
                        reservationReleaseTexts = releaseTexts,
                        historyError = history.exceptionOrNull()?.let { "历史读取失败，已保留上次记录" },
                        favoritesError = favorites.exceptionOrNull()?.let { "收藏读取失败，已保留上次记录" },
                        reservationsError = (upcoming.exceptionOrNull() ?: online.exceptionOrNull())?.let { "预约读取失败，已保留上次记录" },
                        lastSyncAt = System.currentTimeMillis(),
                        message = current.message ?: history.exceptionOrNull()?.message?.takeIf { it.contains("登录") },
                    )
                }
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) {
                mutableState.update { current ->
                    if (!isCurrent()) current else current.copy(
                        busy = false,
                        message = current.message ?: (error.message ?: "账号同步失败，请检查网络"),
                    )
                }
            }
        }
    }

    /** Network restored or app returned to foreground: refresh() also flushes core's dirty history. */
    fun onNetworkAvailable() {
        refresh()
    }

    fun onForeground() {
        if (synchronized(lock) { sessionTransition }) return
        if (mutableState.value.mfaNumber.isNotBlank() && smsSessionId.isNotBlank()) verifyMfaNow()
        if (synchronized(lock) { loggedIn } || mutableState.value.sessionStatus == AccountSessionStatus.RESTORING) refresh()
    }

    fun retryWebsiteAccount() = refresh()

    fun startQrLogin() {
        loginJob?.cancel(); mfaJob?.cancel(); countdownJob?.cancel()
        mfaTrigger?.close(); mfaTrigger = null
        mutableState.update { it.copy(busy = true, qrBytes = null, qrExpiresAt = 0, qrRemainingSeconds = 0, message = null,
            loginDiagnostic = null, phoneStep = PhoneStep.IDLE, mfaNumber = "", mfaContent = "") }
        loginJob = scope.launch(Dispatchers.IO) {
            try {
                CoreClient.awaitReady()
                val data = CoreClient.call("login.qr.start")
                qrToken = data.optString("token")
                val raw = data.optString("qr")
                val comma = raw.indexOf(',')
                val b64 = if (raw.startsWith("data:") && comma > 0) raw.substring(comma + 1) else raw
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                val now = System.currentTimeMillis()
                val expires = data.optLong("expiresAt", now + 120_000L).let { if (it < 10_000_000_000L) it * 1000 else it }
                mutableState.update { it.copy(busy = false, qrBytes = bytes, qrExpiresAt = expires,
                    qrRemainingSeconds = ((expires - now + 999) / 1000).coerceAtLeast(0).toInt()) }
                while (currentCoroutineContext().isActive && System.currentTimeMillis() < expires) {
                    delay(2_000)
                    val left = ((expires - System.currentTimeMillis() + 999) / 1000).coerceAtLeast(0).toInt()
                    mutableState.update { it.copy(qrRemainingSeconds = left) }
                    val res = CoreClient.call("login.qr.poll", JSONObject().put("token", qrToken))
                    when (res.optString("state", "waiting").lowercase()) {
                        "scanned" -> mutableState.update { it.copy(message = "已扫码，请在手机上确认登录") }
                        "confirmed" -> {
                            mutableState.update { it.copy(qrBytes = null, qrRemainingSeconds = 0, busy = false, message = null) }
                            refresh()
                            return@launch
                        }
                        "expired" -> {
                            mutableState.update { it.copy(qrBytes = null, qrRemainingSeconds = 0, message = "二维码已过期，请手动重新获取") }
                            return@launch
                        }
                        "canceled" -> {
                            mutableState.update { it.copy(qrBytes = null, qrRemainingSeconds = 0, message = "二维码已取消") }
                            return@launch
                        }
                    }
                }
                mutableState.update { it.copy(qrBytes = null, qrRemainingSeconds = 0, message = "二维码已过期，请手动重新获取") }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                mutableState.update { it.copy(busy = false, qrBytes = null, qrRemainingSeconds = 0, message = error.message ?: "扫码登录未完成，请重新获取二维码后再试") }
            }
        }
    }

    fun cancelLogin() = synchronized(lock) {
        loginJob?.cancel(); loginJob = null
        mfaJob?.cancel(); mfaJob = null
        mfaTrigger?.close(); mfaTrigger = null
        countdownJob?.cancel(); countdownJob = null
        if (!loggedIn) sessionSerial++
        mutableState.update { state ->
            state.copy(busy = false, qrBytes = null, qrExpiresAt = 0, qrRemainingSeconds = 0,
                phoneStep = PhoneStep.IDLE, phoneRemainingSeconds = 0, phoneMasked = "",
                mfaNumber = "", mfaContent = "",
                message = if (state.mfaNumber.isNotBlank() || state.mfaContent.isNotBlank()) null else state.message)
        }
    }

    fun sendSms(phone: String) {
        val formatted = try { PhoneLogin.parse(phone) } catch (error: Exception) {
            mutableState.update { it.copy(message = error.message ?: "请输入有效手机号") }; return
        }
        if (mutableState.value.busy || mutableState.value.phoneRemainingSeconds > 0) return
        val masked = PhoneLogin.mask(formatted)
        mfaJob?.cancel(); mfaJob = null
        mfaTrigger?.close(); mfaTrigger = null
        mutableState.update { it.copy(busy = true, phoneStep = PhoneStep.IDLE, message = null,
            loginDiagnostic = null, mfaNumber = "", mfaContent = "") }
        loginJob = scope.launch(Dispatchers.IO) {
            try {
                val res = CoreClient.call("login.phone.send", JSONObject().put("phone", formatted))
                smsSessionId = res.optString("sessionId", smsSessionId)
                mutableState.update { it.copy(busy = false, phoneStep = PhoneStep.CODE_SENT, phoneMasked = masked, phoneRemainingSeconds = 60) }
                startCountdown()
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                mutableState.update { it.copy(busy = false, message = error.message ?: "验证码发送失败，请稍后重试") }
            }
        }
    }

    fun verifySms(code: String) {
        val value = code.trim()
        if (!value.matches(Regex("[0-9]{4,8}"))) { mutableState.update { it.copy(message = "请输入短信中的验证码") }; return }
        if (mutableState.value.busy) return
        mutableState.update { it.copy(busy = true, message = null) }
        loginJob = scope.launch(Dispatchers.IO) {
            try {
                val res = CoreClient.call("login.phone.login", JSONObject().put("sessionId", smsSessionId).put("code", value))
                handlePhoneOutcome(res)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                mutableState.update { it.copy(busy = false, phoneStep = PhoneStep.CODE_SENT, message = error.message ?: "验证失败，请检查验证码") }
            }
        }
    }

    private suspend fun handlePhoneOutcome(res: JSONObject) {
        when (res.optString("status", "")) {
            "ok" -> {
                smsSessionId = ""
                mfaTrigger?.close(); mfaTrigger = null
                mutableState.update { it.copy(busy = false, phoneStep = PhoneStep.IDLE, phoneRemainingSeconds = 0,
                    qrBytes = null, message = null, mfaNumber = "", mfaContent = "") }
                refresh()
            }
            "mfa" -> {
                val number = res.optString("number")
                val content = res.optString("content")
                mutableState.update { it.copy(busy = false, phoneStep = PhoneStep.CODE_SENT,
                    mfaNumber = number, mfaContent = content, message = "等待短信确认中…") }
                startMfaPolling()
            }
            "pending" -> {
                mutableState.update { it.copy(busy = false, phoneStep = PhoneStep.CODE_SENT, message = "等待短信确认中…") }
                startMfaPolling()
            }
            else -> mutableState.update { it.copy(busy = false, message = "登录结果未确认，请重试") }
        }
    }

    /** Immediately check a pending SMS challenge, e.g. after returning from the SMS app or tapping 我已发送. */
    fun verifyMfaNow() {
        if (mutableState.value.mfaNumber.isBlank() || smsSessionId.isBlank()) return
        mutableState.update { it.copy(message = "正在确认短信验证…") }
        val trigger = mfaTrigger
        if (trigger != null && mfaJob?.isActive == true) {
            trigger.trySend(Unit)
        } else {
            startMfaPolling()
            mfaTrigger?.trySend(Unit)
        }
    }

    private fun startMfaPolling() {
        mfaJob?.cancel()
        mfaTrigger?.close()
        val trigger = Channel<Unit>(Channel.CONFLATED)
        mfaTrigger = trigger
        mfaJob = scope.launch(Dispatchers.IO) {
            val deadline = System.currentTimeMillis() + 5 * 60_000L
            while (currentCoroutineContext().isActive && System.currentTimeMillis() < deadline) {
                val remaining = (deadline - System.currentTimeMillis()).coerceAtLeast(0L)
                withTimeoutOrNull(minOf(3_000L, remaining)) { trigger.receive() }
                if (!currentCoroutineContext().isActive) return@launch
                if (checkMfaOnce() != MfaCheckResult.PENDING) return@launch
            }
            if (currentCoroutineContext().isActive &&
                mutableState.value.mfaNumber.isNotBlank() && smsSessionId.isNotBlank()) {
                mutableState.update { it.copy(message = "短信验证等待超时，请重新获取验证码或点击「我已发送」重试") }
            }
        }
    }

    private suspend fun checkMfaOnce(): MfaCheckResult {
        val session = smsSessionId
        if (session.isBlank()) return MfaCheckResult.FATAL
        return try {
            val res = CoreClient.call("login.phone.verify", JSONObject().put("sessionId", session))
            when (res.optString("status", "")) {
                "ok" -> {
                    smsSessionId = ""
                    mfaTrigger?.close(); mfaTrigger = null
                    mutableState.update { it.copy(busy = false, phoneStep = PhoneStep.IDLE,
                        phoneRemainingSeconds = 0, message = null, mfaNumber = "", mfaContent = "") }
                    refresh()
                    MfaCheckResult.DONE
                }
                "mfa" -> {
                    val number = res.optString("number")
                    val content = res.optString("content")
                    mutableState.update { it.copy(busy = false, phoneStep = PhoneStep.CODE_SENT,
                        mfaNumber = number, mfaContent = content, message = "等待短信确认中…") }
                    MfaCheckResult.PENDING
                }
                "pending" -> {
                    mutableState.update { it.copy(busy = false, phoneStep = PhoneStep.CODE_SENT,
                        message = "尚未收到短信确认，可点击「我已发送」重试") }
                    MfaCheckResult.PENDING
                }
                else -> {
                    mutableState.update { it.copy(message = "登录结果未确认，请点击「我已发送」重试") }
                    MfaCheckResult.PENDING
                }
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) {
            val msg = error.message?.takeIf { it.isNotBlank() } ?: "短信验证未通过，请确认已发送后再试"
            val fatal = msg.contains("过期") || msg.contains("结束") || msg.contains("失效") ||
                msg.contains("不存在")
            if (fatal) {
                smsSessionId = ""
                mfaTrigger?.close(); mfaTrigger = null
                mutableState.update { it.copy(message = msg, mfaNumber = "", mfaContent = "") }
                MfaCheckResult.FATAL
            } else {
                mutableState.update { it.copy(message = msg) }
                MfaCheckResult.PENDING
            }
        }
    }

    private fun startCountdown() {
        countdownJob?.cancel()
        countdownJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(1_000)
                val next = (mutableState.value.phoneRemainingSeconds - 1).coerceAtLeast(0)
                mutableState.update { it.copy(phoneRemainingSeconds = next) }
                if (next == 0) break
            }
        }
    }

    private fun beginSessionTransition(): Long? = synchronized(lock) {
        if (sessionTransition) return null
        sessionOperation++
        sessionTransition = true
        sessionOperation
    }

    private fun finishSessionTransition(token: Long): Boolean = synchronized(lock) {
        if (sessionOperation != token) return false
        sessionTransition = false
        true
    }

    fun logout() {
        if (mutableState.value.sessionStatus == AccountSessionStatus.SIGNED_OUT) return
        loginJob?.cancel(); mfaJob?.cancel(); countdownJob?.cancel(); refreshJob?.cancel()
        val token = beginSessionTransition() ?: return
        mutableState.update { it.copy(busy = true) }
        scope.launch(Dispatchers.IO) {
            val result = runCatching { CoreClient.call("logout") }.getOrNull()
            val savedAccounts = result?.let { pruneToSingleAccount(null, parseAccounts(it)) }
                ?: mutableState.value.savedAccounts
            val applied = synchronized(lock) {
                if (sessionOperation != token) return@synchronized false
                loggedIn = false; profileId = null; accountId = "guest"; ownerGeneration++; sessionSerial++
                sessionTransition = false
                true
            }
            if (!applied) return@launch
            clearCachedAccount()
            mutableState.value = AccountState(sessionStatus = AccountSessionStatus.SIGNED_OUT, busy = false,
                savedAccounts = savedAccounts, message = "已退出账号，本机游客记录保留")
        }
    }

    /** Switch to the local guest slot without logging out or deleting any saved account. */
    fun switchToGuest() {
        if (mutableState.value.sessionStatus != AccountSessionStatus.LOGGED_IN) return
        loginJob?.cancel(); mfaJob?.cancel(); countdownJob?.cancel(); refreshJob?.cancel()
        val token = beginSessionTransition() ?: return
        mutableState.update { it.copy(busy = true, message = null) }
        scope.launch(Dispatchers.IO) {
            try {
                val result = CoreClient.call("accounts.switch", JSONObject().put("accountId", "guest"))
                val savedAccounts = pruneToSingleAccount("guest", parseAccounts(result))
                val applied = synchronized(lock) {
                    if (sessionOperation != token) return@synchronized false
                    loggedIn = false; profileId = null; accountId = "guest"; ownerGeneration++; sessionSerial++
                    sessionTransition = false
                    true
                }
                if (!applied) return@launch
                clearCachedAccount()
                mutableState.update { current ->
                    AccountState(sessionStatus = AccountSessionStatus.SIGNED_OUT, busy = false,
                        selectedSection = current.selectedSection, lastSyncAt = current.lastSyncAt,
                        savedAccounts = savedAccounts, message = "已切换到游客模式，账号已保留")
                }
            } catch (error: Exception) {
                val applied = finishSessionTransition(token)
                if (applied) mutableState.update {
                    it.copy(busy = false, message = error.message ?: "切换游客失败，请稍后重试")
                }
            }
        }
    }

    /** Switch back to a saved core account slot without asking for credentials again. */
    fun switchAccount(slotId: String) {
        val target = slotId.trim()
        if (target.isBlank() || target == "guest") return
        loginJob?.cancel(); mfaJob?.cancel(); countdownJob?.cancel(); refreshJob?.cancel()
        val token = beginSessionTransition() ?: return
        mutableState.update { it.copy(busy = true, message = null) }
        scope.launch(Dispatchers.IO) {
            try {
                val result = CoreClient.call("accounts.switch", JSONObject().put("accountId", target))
                val activeId = result.optString("activeId", target).ifBlank { target }
                val me = result.optJSONObject("me")
                val profile = me?.optJSONObject("profile")
                val uid = profile?.optString("uid").orEmpty()
                val cloud = CloudProfile(uid, profile?.optString("name").orEmpty(), profile?.optString("avatar").orEmpty())
                val savedAccounts = pruneToSingleAccount(activeId, parseAccounts(result))
                val applied = synchronized(lock) {
                    if (sessionOperation != token) return@synchronized false
                    loggedIn = true
                    profileId = uid.takeIf { it.isNotBlank() }
                    accountId = activeId
                    ownerGeneration++; sessionSerial++
                    sessionTransition = false
                    true
                }
                if (!applied) return@launch
                if (uid.isNotBlank()) cacheProfile(cloud)
                mutableState.update { current ->
                    current.copy(sessionStatus = AccountSessionStatus.LOGGED_IN, busy = true,
                        profile = cloud, websiteProfile = null, savedAccounts = savedAccounts,
                        localReadFailed = false, localClearFailed = false, sessionExpired = false,
                        history = emptyList(), favorites = emptyList(), likes = emptyList(),
                        reservations = emptyList(), reservationOnlineIds = emptySet(),
                        reservationItemIds = emptyMap(), reservationReleaseTexts = emptyMap(),
                        historyError = null, favoritesError = null, reservationsError = null, message = null)
                }
                refresh()
            } catch (error: Exception) {
                val applied = finishSessionTransition(token)
                if (applied) mutableState.update {
                    it.copy(busy = false, message = error.message ?: "切换账号失败，请稍后重试")
                }
            }
        }
    }

    fun setFavorite(card: DramaCard, add: Boolean, expectedOwner: String? = ownerKey) {
        if (expectedOwner == null || expectedOwner != ownerKey) { mutableState.update { it.copy(message = "账号已变化，请重新确认收藏操作") }; return }
        if (!card.id.matches(Regex("[0-9]{1,30}"))) { mutableState.update { it.copy(message = "剧集编号无效") }; return }
        mutableState.update { it.copy(favoriteBusyIds = it.favoriteBusyIds + card.id, message = null) }
        scope.launch(Dispatchers.IO) {
            try {
                CoreClient.call("favorite.set", JSONObject().put("seriesId", card.id).put("add", add))
                mutableState.update { it.copy(favoriteBusyIds = it.favoriteBusyIds - card.id) }
                refresh()
            } catch (error: Exception) {
                mutableState.update { it.copy(favoriteBusyIds = it.favoriteBusyIds - card.id,
                    message = error.message ?: if (add) "收藏失败" else "取消收藏失败") }
            }
        }
    }

    fun resolveFavorite(seriesId: String) = refresh()

    fun reserve(work: RelatedWork, expectedOwner: String? = ownerKey) {
        if (!work.upcoming) return
        if (expectedOwner == null || expectedOwner != ownerKey) { mutableState.update { it.copy(message = "请先登录后再预约") }; return }
        val id = work.series.id
        mutableState.update { it.copy(reservationBusyIds = it.reservationBusyIds + id, message = null) }
        scope.launch(Dispatchers.IO) {
            try {
                CoreClient.call("reservation.set", JSONObject().put("seriesId", id).put("add", true))
                mutableState.update { it.copy(reservationBusyIds = it.reservationBusyIds - id,
                    reservationResult = ReservationResult(id, work.series.title, "预约成功")) }
                refresh()
            } catch (error: Exception) {
                mutableState.update { it.copy(reservationBusyIds = it.reservationBusyIds - id,
                    message = error.message ?: "预约失败，请稍后重试") }
            }
        }
    }

    fun cancelReservation(card: DramaCard, expectedOwner: String? = ownerKey, origin: ReservationOrigin = ReservationOrigin.DEFAULT) {
        if (expectedOwner == null || expectedOwner != ownerKey) return
        val seriesId = card.id.removePrefix("reservation:")
        val snapshot = mutableState.value
        val itemId = snapshot.reservationItemIds[card.id]?.takeIf { validContentId(it) } ?: seriesId
        val online = card.id in snapshot.reservationOnlineIds || seriesId in snapshot.reservationOnlineIds ||
            itemId in snapshot.reservationOnlineIds
        val busyIds = setOf(seriesId, itemId)
        mutableState.update { it.copy(reservationBusyIds = it.reservationBusyIds + busyIds, message = null) }
        scope.launch(Dispatchers.IO) {
            try {
                CoreClient.call("reservation.cancel", JSONObject().put("itemId", itemId).put("online", online))
                mutableState.update { it.copy(reservationBusyIds = it.reservationBusyIds - busyIds) }
                refresh()
            } catch (error: Exception) {
                mutableState.update { it.copy(reservationBusyIds = it.reservationBusyIds - busyIds,
                    message = error.message ?: "取消预约失败，请稍后重试") }
            }
        }
    }

    fun reportProgress(entry: LibraryEntry, durationMs: Long, force: Boolean = false, ownerKey: String? = this.ownerKey) {
        if (ownerKey == null || ownerKey != this.ownerKey) return
        if (!validContentId(entry.card.id) || !validContentId(entry.episodeId) || entry.episodeIndex < 1) return
        val clean = entry.copy(positionMs = entry.positionMs.coerceAtLeast(0), updatedAt = System.currentTimeMillis())
        synchronized(progressLock) { pendingProgress[clean.card.id] = clean }
        mutableState.update { state ->
            state.copy(history = (listOf(clean) + state.history.filterNot { it.card.id == clean.card.id }))
        }
        ensureProgressWorker()
    }

    fun flushProgress(ownerKey: String?) {
        if (ownerKey == null || ownerKey != this.ownerKey) return
        ensureProgressWorker()
    }

    private fun ensureProgressWorker() {
        synchronized(progressLock) {
            if (progressJob?.isActive == true) return
            progressJob = scope.launch(Dispatchers.IO) {
                try {
                    while (currentCoroutineContext().isActive) {
                        val next = synchronized(progressLock) {
                            if (pendingProgress.isEmpty()) null else pendingProgress.entries.first().let { e -> pendingProgress.remove(e.key); e.value }
                        } ?: break
                        try {
                            CoreClient.call("progress.report", JSONObject()
                                .put("seriesId", next.card.id)
                                .put("vid", next.episodeId)
                                .put("index", (next.episodeIndex - 1).coerceAtLeast(0))
                                .put("positionMs", next.positionMs)
                                .put("title", next.card.title)
                                .put("cover", next.card.cover)
                                .put("episodeCount", next.card.episodeCount))
                        } catch (cancelled: CancellationException) { throw cancelled }
                        catch (error: Exception) {
                            synchronized(progressLock) {
                                if (!pendingProgress.containsKey(next.card.id)) pendingProgress[next.card.id] = next
                            }
                            delay(5_000)
                        }
                    }
                } finally {
                    synchronized(progressLock) {
                        progressJob = null
                        if (pendingProgress.isNotEmpty()) ensureProgressWorkerLocked()
                    }
                }
            }
        }
    }

    private fun ensureProgressWorkerLocked() {
        if (progressJob?.isActive == true) return
        progressJob = scope.launch(Dispatchers.IO) {
            try {
                while (currentCoroutineContext().isActive) {
                    val next = synchronized(progressLock) {
                        if (pendingProgress.isEmpty()) null else pendingProgress.entries.first().let { e -> pendingProgress.remove(e.key); e.value }
                    } ?: break
                    try {
                        CoreClient.call("progress.report", JSONObject()
                            .put("seriesId", next.card.id)
                            .put("vid", next.episodeId)
                            .put("index", (next.episodeIndex - 1).coerceAtLeast(0))
                            .put("positionMs", next.positionMs)
                            .put("title", next.card.title)
                            .put("cover", next.card.cover)
                            .put("episodeCount", next.card.episodeCount))
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (error: Exception) {
                        synchronized(progressLock) {
                            if (!pendingProgress.containsKey(next.card.id)) pendingProgress[next.card.id] = next
                        }
                        delay(5_000)
                    }
                }
            } finally {
                synchronized(progressLock) {
                    progressJob = null
                    if (pendingProgress.isNotEmpty()) ensureProgressWorkerLocked()
                }
            }
        }
    }

    suspend fun recommendations(owner: String?, cursor: GuessCursor): GuessBatch {
        if (owner != null && owner != ownerKey) throw CoreException("账号已变化，请重试")
        val type = when (cursor.tab) {
            GuessTab.COMIC -> "comic_series_rank"
            GuessTab.LIVE_ACTION -> "human"
            GuessTab.RECOMMEND -> "all"
        }
        fun idArray(ids: List<String>) = JSONArray().also { array -> ids.forEach { array.put(it) } }
        fun params(session: String): JSONObject = JSONObject()
            .put("type", type)
            .put("playlist", if (cursor.pullRefresh) "new" else "recommend")
            .put("session", session)
            .put("limit", 12)
            .put("filterIds", cursor.filterIds.joinToString(","))
            .apply {
                if (cursor.cooledIds.isNotEmpty()) put("cooledIds", idArray(cursor.cooledIds))
                if (cursor.avoidIds.isNotEmpty()) put("avoidIds", idArray(cursor.avoidIds))
            }
        val data = try {
            CoreClient.call("feed.page", params(cursor.session))
        } catch (error: CoreException) {
            if (cursor.session.isNotEmpty() && error.message.orEmpty().contains("会话")) {
                cursor.session = ""
                CoreClient.call("feed.page", params(""))
            } else throw error
        }
        val arr = data.optJSONArray("items") ?: JSONArray()
        val cards = mutableListOf<GuessCard>()
        for (i in 0 until arr.length()) {
            val row = arr.optJSONObject(i) ?: continue
            val id = row.optString("id").ifBlank { row.optString("seriesId") }
            if (!Regex("[0-9]{1,30}").matches(id)) continue
            val episodes = row.optInt("episodes", row.optInt("episodeCount", 0))
            val series = Series(id, row.optString("title").ifBlank { "未命名短剧" }, row.optString("cover"),
                row.optString("intro"), if (episodes > 0) "全 $episodes 集" else "", row.optString("category"))
            cards += GuessCard(series, episodes, firstEpisodeVid = row.optString("firstVid"))
        }
        return GuessBatch(
            cards,
            data.optString("session", cursor.session),
            more = data.optBoolean("more", true),
            exhausted = data.optBoolean("exhausted", false),
            source = data.optString("source", ""),
        )
    }

    fun reportRecommendationImpressions(owner: String?, impressions: List<com.heyvye.hgmini.account.protocol.GuessImpression>) = Unit

    fun cancelAll() {
        loginJob?.cancel(); mfaJob?.cancel(); countdownJob?.cancel(); refreshJob?.cancel()
    }

    internal suspend fun loadEpisodeComments(seriesId: String, episodeId: String, cursor: String? = null,
                                    expectedOwner: String? = null): EpisodeCommentPage {
        val params = JSONObject().put("id", seriesId).put("vid", episodeId)
        if (!cursor.isNullOrBlank()) params.put("cursor", cursor)
        val data = CoreClient.call("comments", params)
        val arr = data.optJSONArray("items") ?: JSONArray()
        val comments = mutableListOf<EpisodeComment>()
        for (i in 0 until arr.length()) {
            val row = arr.optJSONObject(i) ?: continue
            val id = row.optString("id")
            val text = row.optString("text")
            if (id.isBlank() || text.isBlank()) continue
            val created = row.optLong("created", 0L).let { if (it in 1..9_999_999_999L) it * 1000 else it }.takeIf { it > 0 }
            comments += EpisodeComment(id, row.optString("user").ifBlank { "红果用户" },
                row.optString("avatar").takeIf { it.isNotBlank() }, text, created, row.optInt("likes", 0))
        }
        val next = data.optString("cursor").takeIf { data.optBoolean("has_more", false) && it.isNotBlank() }
        return EpisodeCommentPage(comments, next)
    }

    internal suspend fun sendEpisodeComment(seriesId: String, episodeId: String, text: String,
                                   expectedOwner: String? = null): EpisodeComment? {
        val clean = text.trim()
        if (clean.isEmpty()) return null
        val data = CoreClient.call("comments.send", JSONObject().put("id", seriesId).put("vid", episodeId).put("text", clean))
        val item = data.optJSONObject("item") ?: data
        val created = item.optLong("created", 0L).let { if (it in 1..9_999_999_999L) it * 1000 else it }.takeIf { it > 0 } ?: System.currentTimeMillis()
        return EpisodeComment(item.optString("id").ifBlank { "mine-${System.currentTimeMillis()}" },
            item.optString("user").ifBlank { mutableState.value.profile?.nickname.orEmpty() },
            item.optString("avatar").takeIf { it.isNotBlank() } ?: mutableState.value.profile?.avatarUrl,
            item.optString("text").ifBlank { clean }, created, item.optInt("likes", 0))
    }

    private fun mapHistory(data: JSONObject): List<LibraryEntry> =
        (data.optJSONArray("items") ?: JSONArray()).let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                val row = arr.optJSONObject(i) ?: return@mapNotNull null
                val sid = row.optString("seriesId")
                if (!Regex("[0-9]{1,30}").matches(sid)) return@mapNotNull null
                val card = DramaCard(sid, row.optString("title").ifBlank { "未命名短剧" }, row.optString("cover"),
                    row.optInt("episodeCount", 0), "")
                LibraryEntry(card, row.optString("vid"), row.optInt("episodeIndex", 0) + 1,
                    row.optLong("positionMs", 0).coerceAtLeast(0), row.optLong("time", 0), completed = false)
            }
        }

    private fun mapFavorites(data: JSONObject): List<LibraryEntry> =
        (data.optJSONArray("items") ?: JSONArray()).let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                val row = arr.optJSONObject(i) ?: return@mapNotNull null
                val sid = row.optString("seriesId")
                if (!Regex("[0-9]{1,30}").matches(sid)) return@mapNotNull null
                val card = DramaCard(sid, row.optString("title").ifBlank { "未命名短剧" }, row.optString("cover"),
                    row.optInt("episodeCount", 0), "")
                LibraryEntry(card, updatedAt = row.optLong("time", 0))
            }
        }

    /** App supports one saved account: keep the active slot (or the most recent one in guest mode) and remove extras. */
    private suspend fun pruneToSingleAccount(activeId: String?, accounts: List<SavedAccount>): List<SavedAccount> {
        if (accounts.size <= 1) return accounts
        val keep = accounts.firstOrNull { it.id == activeId } ?: accounts.firstOrNull() ?: return emptyList()
        for (account in accounts) {
            if (account.id != keep.id) {
                runCatching { CoreClient.call("accounts.remove", JSONObject().put("accountId", account.id)) }
            }
        }
        return listOf(keep.copy(active = activeId == keep.id))
    }

    private fun parseAccounts(data: JSONObject): List<SavedAccount> {
        val arr = data.optJSONArray("accounts") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val row = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = row.optString("id").trim()
            if (id.isBlank()) return@mapNotNull null
            SavedAccount(
                id = id,
                uid = row.optString("uid").trim(),
                name = row.optString("name").ifBlank { "红果用户" },
                avatarUrl = row.optString("avatar"),
                vip = row.optBoolean("vip", false),
                daysLeft = row.optInt("daysLeft", 0),
                active = row.optBoolean("active", false),
                lastUsedAt = row.optLong("lastUsedAt", 0L),
            )
        }
    }

    private data class CloudReservation(val entry: LibraryEntry, val itemId: String)

    private fun mapReservations(data: JSONObject): List<CloudReservation> =
        (data.optJSONArray("items") ?: JSONArray()).let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                val row = arr.optJSONObject(i) ?: return@mapNotNull null
                val sid = row.optString("seriesId")
                if (!Regex("[0-9]{1,30}").matches(sid)) return@mapNotNull null
                val card = DramaCard(sid, row.optString("title").ifBlank { "未命名短剧" }, row.optString("cover"),
                    row.optInt("episodeCount", 0), row.optString("publishText"))
                val itemId = row.optString("itemId").trim().takeIf { Regex("[0-9]{1,30}").matches(it) } ?: sid
                CloudReservation(LibraryEntry(card, updatedAt = row.optLong("time", 0)), itemId)
            }
        }

    private companion object {
        const val CACHE_PREFERENCES = "hongguo_account_cache"
        const val KEY_PROFILE = "last_profile"
        const val HISTORY_KEY_PREFIX = "history_"
        fun historyKey(uid: String): String = "$HISTORY_KEY_PREFIX$uid"
    }
}

private enum class MfaCheckResult { DONE, PENDING, FATAL }
