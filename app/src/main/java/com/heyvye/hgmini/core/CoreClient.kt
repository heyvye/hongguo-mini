package com.heyvye.hgmini.core

import android.content.Context
import ink.pengfei.lvguo.core.CoreBridge
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONObject

class CoreException(message: String) : IOException(message)

/** Single Kotlin boundary over liblvguo_core.so. All callers go through CoreClient. */
object CoreClient {
    fun interface Api {
        fun call(action: String, params: JSONObject): JSONObject
    }

    @Volatile var api: Api = Api { action, params -> CoreBridge.call(action, params) }

    private val ready = CompletableDeferred<Unit>()
    private val started = AtomicBoolean(false)

    @Volatile var initError: String? = null
        private set

    /** Starts core initialization once on a background thread. Never call on the main thread. */
    fun initialize(context: Context) {
        if (!started.compareAndSet(false, true)) return
        val app = context.applicationContext
        Thread({
            try {
                CoreBridge.init(app)
                val version = CoreBridge.version()
                if (version.isBlank()) throw IOException("核心未成功初始化")
                ready.complete(Unit)
            } catch (error: Throwable) {
                initError = error.message ?: "核心初始化失败"
                ready.completeExceptionally(CoreException(initError ?: "核心初始化失败"))
            }
        }, "lvguo-core-init").start()
    }

    suspend fun awaitReady() {
        ready.await()
    }

    suspend fun call(action: String, params: JSONObject = JSONObject()): JSONObject =
        withContext(Dispatchers.IO) {
            ready.await()
            try {
                api.call(action, params)
            } catch (error: CoreException) {
                throw error
            } catch (error: Exception) {
                throw CoreException(error.message ?: "核心调用失败")
            }
        }

    fun callBlocking(action: String, params: JSONObject = JSONObject()): JSONObject =
        runBlocking { call(action, params) }

    /** 关闭 Core 并删除匿名设备身份文件；随后必须重启应用进程。 */
    suspend fun resetDeviceIdentity(context: Context) = withContext(Dispatchers.IO) {
        ready.await()
        CoreBridge.resetDeviceIdentity(context.applicationContext)
    }

    fun version(): String = runCatching { CoreBridge.version() }.getOrDefault("")
    fun mediaBaseUrl(): String = runCatching { CoreBridge.mediaBaseUrl() }.getOrDefault("")
    fun isHotLoaded(): Boolean = runCatching { ink.pengfei.lvguo.core.CoreLoader.isLoadedFromHot() }.getOrDefault(false)
    fun target(): String = runCatching { CoreBridge.target() }.getOrDefault("")

    fun updateStatus(): JSONObject? = runCatching { callBlocking("core.update.status") }.getOrNull()
    fun checkUpdate(autoDownload: Boolean = true): JSONObject? = runCatching {
        callBlocking("core.update.check", JSONObject().put("autoDownload", autoDownload))
    }.getOrNull()
}
