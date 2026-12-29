package com.heyvye.hgmini.core

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ink.pengfei.lvguo.core.CoreLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject

data class CoreUpdateUiState(
    val currentVersion: String = "",
    val hotLoaded: Boolean = false,
    val checking: Boolean = false,
    val latestVersion: String = "",
    val notes: String = "",
    val stagedVersion: String = "",
    val updateAvailable: Boolean = false,
    val restartRequired: Boolean = false,
    val lastError: String? = null,
    val checked: Boolean = false,
)

/** Official upstream lvguo-core update channel, exposed as observable UI state. */
class CoreUpdateViewModel(application: Application) : AndroidViewModel(application) {
    private val mutable = MutableStateFlow(
        CoreUpdateUiState(currentVersion = CoreClient.version(), hotLoaded = CoreClient.isHotLoaded())
    )
    val state: StateFlow<CoreUpdateUiState> = mutable.asStateFlow()

    init {
        refreshStatus()
    }

    fun refreshStatus() {
        viewModelScope.launch {
            runCatching { CoreClient.call("core.update.status") }.onSuccess(::applyStatus)
        }
    }

    fun checkForUpdates() {
        if (mutable.value.checking) return
        mutable.update { it.copy(checking = true, lastError = null) }
        viewModelScope.launch {
            try {
                val status = CoreClient.call("core.update.check", JSONObject().put("autoDownload", true))
                applyStatus(status)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutable.update {
                    it.copy(checking = false, checked = true,
                        lastError = error.message?.takeIf { msg -> msg.isNotBlank() } ?: "网络异常，请稍后重试")
                }
            }
        }
    }

    private fun applyStatus(status: JSONObject) {
        val staged = status.optString("stagedVersion", "")
        if (staged.isNotBlank()) CoreLoader.recordHotVersion(staged)
        val version = status.optString("currentVersion", "").ifBlank { CoreClient.version() }
        mutable.update {
            it.copy(
                currentVersion = version.ifBlank { CoreClient.version() },
                hotLoaded = CoreClient.isHotLoaded(),
                checking = false,
                latestVersion = status.optString("latestVersion", ""),
                notes = status.optString("latestNotes", ""),
                stagedVersion = staged,
                updateAvailable = status.optBoolean("updateAvailable", false),
                restartRequired = status.optBoolean("restartRequired", false),
                lastError = status.optString("lastError", "").takeIf { msg -> msg.isNotBlank() },
                checked = true,
            )
        }
    }
}
