package com.heyvye.hgmini

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Environment
import com.heyvye.hgmini.core.CoreClient
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

internal enum class DownloadState { QUEUED, DOWNLOADING, PAUSED, COMPLETED, FAILED, CANCELLED }

internal data class DownloadSettings(
    val directoryUri: String? = null,
    val directoryName: String = DEFAULT_DOWNLOAD_FOLDER,
    val format: DownloadFormat = DownloadFormat.MP4,
    val wifiOnly: Boolean = true,
    val maxConcurrent: Int = DEFAULT_MAX_CONCURRENT,
    val defaultQuality: String = "",
)

internal data class DownloadSummary(
    val activeCount: Int = 0,
    val queuedCount: Int = 0,
    val pausedCount: Int = 0,
    val failedCount: Int = 0,
    val completedCount: Int = 0,
    val totalSpeedBytesPerSec: Long = 0,
    val totalCompletedBytes: Long = 0,
    val waitingForWifi: Boolean = false,
) {
    val inProgressCount: Int get() = activeCount + queuedCount
}

internal data class OfflineDownload(
    val id: String,
    val series: DramaDetail,
    val episode: Episode,
    val state: DownloadState,
    val progress: Float? = null,
    val path: String? = null,
    val fileName: String,
    val bytes: Long = 0,
    val error: String? = null,
    val format: DownloadFormat,
    val quality: String = "",
    val directoryUri: String? = null,
    val pendingPaths: List<String> = emptyList(),
    val sharedDownloads: Boolean = false,
    val subDirectory: String = "",
    val createdAt: Long = 0,
    val downloadedBytes: Long = 0,
    val totalBytes: Long = 0,
    val speedBytesPerSec: Long = 0,
    val stage: String = "",
)

internal const val MIN_CONCURRENT_DOWNLOADS = 1
internal const val DEFAULT_MAX_CONCURRENT = 2
internal const val MAX_CONCURRENT_DOWNLOADS = 3

/** Core-backed offline downloads. Keeps the existing UI model while lvguo-core owns the tasks and files. */
internal class OfflineDownloadManager private constructor(private val context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutableSettings = MutableStateFlow(DownloadSettings(directoryName = defaultDirectoryName()))
    val settings: StateFlow<DownloadSettings> = mutableSettings.asStateFlow()
    private val mutableDownloads = MutableStateFlow<List<OfflineDownload>>(emptyList())
    val downloads: StateFlow<List<OfflineDownload>> = mutableDownloads.asStateFlow()
    private val mutableSummary = MutableStateFlow(DownloadSummary())
    val summary: StateFlow<DownloadSummary> = mutableSummary.asStateFlow()
    private val mutableErrorNotice = MutableStateFlow<String?>(null)
    val errorNotice: StateFlow<String?> = mutableErrorNotice.asStateFlow()

    private var playbackId: String? = null
    private var allowCellularOnce = false
    private var waitingForWifi = false
    private var initialized = false
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private val pollJob: Job = scope.launch {
        CoreClient.awaitReady()
        initializeCoreSettings()
        registerNetwork()
        while (isActive) {
            runCatching { refreshFromCore() }
            delay(1_000)
        }
    }

    private fun defaultDirectoryName(): String = "应用专属目录"

    private fun defaultDirectoryPath(): String =
        (appContext.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: File(appContext.filesDir, "downloads")).absolutePath

    private fun initializeCoreSettings() {
        if (initialized) return
        initialized = true
        try {
            val current = CoreClient.callBlocking("download.settings.get")
            // The JSON fields are camelCase already; ensure our app-owned directory and defaults.
            val path = defaultDirectoryPath()
            if (current.optString("downloadDir").isBlank() || !current.optString("downloadDir").startsWith(appContext.filesDir.absolutePath) &&
                !current.optString("downloadDir").startsWith(appContext.getExternalFilesDir(null)?.absolutePath.orEmpty())) {
                current.put("downloadDir", path)
            }
            current.put("maxConcurrent", mutableSettings.value.maxConcurrent)
            if (current.optString("preferredQuality").isBlank()) current.put("preferredQuality", "1080p")
            CoreClient.callBlocking("download.settings.set", current)
            mutableSettings.value = mutableSettings.value.copy(
                maxConcurrent = current.optInt("maxConcurrent", DEFAULT_MAX_CONCURRENT).coerceIn(1, 3),
                defaultQuality = normalizeQuality(current.optString("preferredQuality", "1080p")),
            )
        } catch (_: Exception) { }
    }

    private fun normalizeQuality(value: String): String = when (value.trim().lowercase()) {
        "480p", "720p", "1080p" -> value.trim().lowercase()
        else -> "1080p"
    }

    private fun updateCoreSettings(patch: JSONObject) {
        val current = CoreClient.callBlocking("download.settings.get")
        for (key in patch.keys()) current.put(key, patch.get(key))
        CoreClient.callBlocking("download.settings.set", current)
    }

    private fun registerNetwork() {
        if (networkCallback != null) return
        val cm = appContext.getSystemService(ConnectivityManager::class.java) ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { scope.launch { runCatching { refreshFromCore() } } }
            override fun onLost(network: Network) { scope.launch { runCatching { refreshFromCore() } } }
        }
        runCatching { cm.registerDefaultNetworkCallback(callback) }.onSuccess { networkCallback = callback }
    }

    private fun refreshFromCore() {
        val data = CoreClient.callBlocking("download.list")
        val arr = data.optJSONArray("items") ?: JSONArray()
        val rows = mutableListOf<OfflineDownload>()
        for (i in 0 until arr.length()) {
            val row = arr.optJSONObject(i) ?: continue
            rows += mapTask(row)
        }
        val active = rows.count { it.state == DownloadState.DOWNLOADING }
        val queued = rows.count { it.state == DownloadState.QUEUED }
        val paused = rows.count { it.state == DownloadState.PAUSED }
        val failed = rows.count { it.state == DownloadState.FAILED }
        val completed = rows.filter { it.state == DownloadState.COMPLETED }
        val cellular = isDeviceOnCellularOnly(appContext)
        // Frontend Wi-Fi gate: core's downloader has no network policy of its own.
        if (mutableSettings.value.wifiOnly && cellular && !allowCellularOnce && (active > 0 || queued > 0)) {
            runCatching { CoreClient.callBlocking("download.action", JSONObject().put("action", "pause_all")) }
            waitingForWifi = true
        } else if (waitingForWifi && (!mutableSettings.value.wifiOnly || !cellular || allowCellularOnce)) {
            waitingForWifi = false
            runCatching { CoreClient.callBlocking("download.action", JSONObject().put("action", "resume_all")) }
        }
        mutableDownloads.value = rows
        mutableSummary.value = DownloadSummary(
            activeCount = active,
            queuedCount = queued,
            pausedCount = paused,
            failedCount = failed,
            completedCount = completed.size,
            totalSpeedBytesPerSec = rows.filter { it.state == DownloadState.DOWNLOADING }.sumOf { it.speedBytesPerSec },
            totalCompletedBytes = completed.sumOf { it.bytes },
            waitingForWifi = waitingForWifi,
        )
        syncForegroundService(rows, active, queued)
    }

    private fun syncForegroundService(rows: List<OfflineDownload>, active: Int, queued: Int) {
        val downloading = rows.filter { it.state == DownloadState.DOWNLOADING }
        if (downloading.isEmpty() && queued == 0) {
            OfflineDownloadService.stop()
            return
        }
        val state = if (downloading.isNotEmpty()) {
            runCatching {
                OfflineDownloadService.buildState(downloading, queued, downloading.sumOf { it.speedBytesPerSec })
            }.getOrNull()
        } else null
        if (state != null) OfflineDownloadService.sync(appContext, state)
    }

    private fun mapTask(row: JSONObject): OfflineDownload {
        val seriesId = row.optString("seriesId")
        val title = row.optString("seriesTitle").ifBlank { "未命名短剧" }
        val cover = row.optString("cover")
        val vid = row.optString("vid")
        val index = row.optInt("episodeIndex", 1).let { if (it <= 0) 1 else it }
        val episode = Episode(vid, index, "第${index}集")
        val detail = DramaDetail(seriesId, title, cover, "", listOf(episode))
        val state = when (row.optString("status").lowercase()) {
            "queued" -> DownloadState.QUEUED
            "downloading" -> DownloadState.DOWNLOADING
            "paused" -> DownloadState.PAUSED
            "completed" -> DownloadState.COMPLETED
            "failed" -> DownloadState.FAILED
            "canceled" -> DownloadState.CANCELLED
            else -> DownloadState.QUEUED
        }
        val total = row.optLong("totalBytes", 0L)
        val downloaded = row.optLong("downloadedBytes", 0L)
        val savePath = row.optString("savePath")
        return OfflineDownload(
            id = row.optString("id"),
            series = detail,
            episode = episode,
            state = state,
            progress = if (total > 0) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null,
            path = savePath.takeIf { it.isNotBlank() },
            fileName = savePath.substringAfterLast('/').ifBlank { "第${index}集.mp4" },
            bytes = downloaded,
            error = row.optString("error").takeIf { it.isNotBlank() },
            format = DownloadFormat.MP4,
            quality = row.optString("definition"),
            subDirectory = title,
            downloadedBytes = downloaded,
            totalBytes = total,
            speedBytesPerSec = row.optLong("speedBytesPerSec", 0L),
        )
    }

    private fun action(id: String, action: String, removeFile: Boolean = false) {
        scope.launch {
            runCatching {
                val params = JSONObject().put("id", id).put("action", action)
                if (removeFile) params.put("removeFile", true)
                CoreClient.callBlocking("download.action", params)
                refreshFromCore()
            }.onFailure { mutableErrorNotice.value = it.message ?: "下载操作失败" }
        }
    }

    suspend fun enqueue(detail: DramaDetail, episodes: List<Episode>, quality: String = settings.value.defaultQuality): Int {
        if (episodes.isEmpty()) return 0
        CoreClient.awaitReady()
        val items = JSONArray()
        val chosen = quality.trim().ifBlank { mutableSettings.value.defaultQuality }
        for (episode in episodes) {
            items.put(JSONObject()
                .put("seriesId", detail.id)
                .put("seriesTitle", detail.title)
                .put("cover", detail.cover)
                .put("vid", episode.id)
                .put("episodeIndex", episode.index.coerceAtLeast(1))
                .put("episodeTitle", episode.title)
                .put("definition", chosen))
        }
        val data = CoreClient.call("download.add_batch", JSONObject().put("items", items))
        runCatching { refreshFromCore() }
        return data.optInt("count", episodes.size)
    }

    fun pause(id: String) = action(id, "pause")
    fun pauseAll() { scope.launch { runCatching { CoreClient.callBlocking("download.action", JSONObject().put("action", "pause_all")); refreshFromCore() } } }
    fun pauseSeries(seriesId: String) { downloads.value.filter { it.series.id == seriesId && it.state in setOf(DownloadState.QUEUED, DownloadState.DOWNLOADING) }.forEach { pause(it.id) } }
    fun resume(id: String) = action(id, "resume")
    fun resumeAll() { scope.launch { runCatching { CoreClient.callBlocking("download.action", JSONObject().put("action", "resume_all")); refreshFromCore() } } }
    fun resumeSeries(seriesId: String) { downloads.value.filter { it.series.id == seriesId && it.state == DownloadState.PAUSED }.forEach { resume(it.id) } }
    fun retry(id: String) = action(id, "resume")
    fun retryAllFailed(seriesId: String? = null) {
        downloads.value.filter { it.state == DownloadState.FAILED && (seriesId == null || it.series.id == seriesId) }.forEach { retry(it.id) }
    }
    fun cancel(id: String) = action(id, "cancel")
    fun cancelAll(seriesId: String? = null) {
        downloads.value.filter { seriesId == null || it.series.id == seriesId }.forEach { cancel(it.id) }
    }
    fun allowCellularOnce() { allowCellularOnce = true; waitingForWifi = false; resumeAll() }

    fun setPlaybackInUse(id: String?): Boolean {
        playbackId = id
        return true
    }

    fun delete(id: String) = action(id, "delete", removeFile = true)
    fun deleteSeries(seriesId: String) {
        val ids = downloads.value.filter { it.series.id == seriesId }.map { it.id }
        deleteMany(ids)
    }
    fun deleteMany(ids: Collection<String>) {
        if (ids.isEmpty()) return
        scope.launch {
            runCatching {
                val arr = JSONArray()
                ids.forEach { arr.put(it) }
                CoreClient.callBlocking("download.delete_batch", JSONObject().put("ids", arr).put("removeFile", true))
                refreshFromCore()
            }.onFailure { mutableErrorNotice.value = it.message ?: "删除下载失败" }
        }
    }

    suspend fun setFormat(format: DownloadFormat) {
        if (format != DownloadFormat.MP4) throw IllegalArgumentException("仅支持 MP4 格式")
        mutableSettings.value = mutableSettings.value.copy(format = DownloadFormat.MP4)
    }

    suspend fun setWifiOnly(wifiOnly: Boolean) {
        mutableSettings.value = mutableSettings.value.copy(wifiOnly = wifiOnly)
    }

    suspend fun setMaxConcurrent(count: Int) {
        val value = count.coerceIn(MIN_CONCURRENT_DOWNLOADS, MAX_CONCURRENT_DOWNLOADS)
        runCatching { updateCoreSettings(JSONObject().put("maxConcurrent", value)) }
        mutableSettings.value = mutableSettings.value.copy(maxConcurrent = value)
    }

    suspend fun setDefaultQuality(quality: String) {
        val normalized = when (quality.trim().lowercase()) {
            "480p", "720p", "1080p" -> quality.trim().lowercase()
            else -> "1080p"
        }
        runCatching { updateCoreSettings(JSONObject().put("preferredQuality", normalized)) }
        mutableSettings.value = mutableSettings.value.copy(defaultQuality = normalized)
    }

    fun clearErrorNotice() { mutableErrorNotice.value = null }

    suspend fun setDirectory(uri: Uri?) {
        // lvguo-core downloads into an app-owned directory path; SAF trees are not supported.
        mutableSettings.value = mutableSettings.value.copy(directoryUri = null, directoryName = defaultDirectoryName())
    }

    suspend fun verifiedVideo(record: OfflineDownload): PreparedVideo? {
        if (record.state != DownloadState.COMPLETED) return null
        val path = record.path ?: return null
        if (path.startsWith("content://")) return PreparedVideo(record.episode.id, path, qualityLabel = record.quality)
        return if (File(path).isFile && File(path).length() > 0) PreparedVideo(record.episode.id, path, qualityLabel = record.quality) else null
    }

    companion object {
        private val UNSAFE_NAME = Regex("[\\p{Cc}/\\\\:*?\"<>|]")
        @Volatile private var instance: OfflineDownloadManager? = null

        fun get(context: Context): OfflineDownloadManager = instance ?: synchronized(this) {
            instance ?: OfflineDownloadManager(context.applicationContext).also { instance = it }
        }

        internal fun seriesSubDirectory(title: String): String =
            title.replace(UNSAFE_NAME, "_").trim(' ', '.').take(40).ifBlank { "短剧" }

        internal fun episodeFileName(episodeIndex: Int, totalEpisodes: Int, format: DownloadFormat): String {
            val width = if (totalEpisodes >= 100) 3 else 2
            val padded = episodeIndex.toString().padStart(width, '0')
            return "第${padded}集.${format.extension}"
        }

        internal fun isDeviceOnCellularOnly(context: Context): Boolean {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            val hasCellular = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
            val hasUnmeteredTransport = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            return hasCellular && !hasUnmeteredTransport
        }
    }
}
