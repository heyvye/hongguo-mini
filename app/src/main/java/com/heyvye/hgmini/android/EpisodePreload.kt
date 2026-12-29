package com.heyvye.hgmini

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/** One next-episode source. The player can take ownership as soon as resolution finishes. */
internal class EpisodePreload(val episodeId: String, private val release: (PreparedVideo) -> Unit) {
    private val source = Channel<PreparedVideo>(1, onUndeliveredElement = release)
    private var job: Job? = null

    fun start(
        scope: CoroutineScope,
        prepare: suspend () -> PreparedVideo,
        warm: suspend (PreparedVideo, (Nothing?) -> Unit) -> Unit = { _, _ -> },
    ) = start(scope, prepare, onReady = { false }, warm = warm)

    fun start(
        scope: CoroutineScope,
        prepare: suspend () -> PreparedVideo,
        onReady: (PreparedVideo) -> Boolean,
        onUnavailable: () -> Unit = {},
        warm: suspend (PreparedVideo, (Nothing?) -> Unit) -> Unit = { _, _ -> },
    ) {
        job = scope.launch {
            try {
                val prepared = prepare()
                if (onReady(prepared)) return@launch
                if (source.trySend(prepared).isFailure) {
                    release(prepared)
                    return@launch
                }
            } catch (failure: Exception) {
                source.cancel()
                onUnavailable()
                if (failure is CancellationException) throw failure
            } finally {
                source.close()
            }
        }
    }

    fun takeReady(): PreparedVideo? = source.tryReceive().getOrNull()?.also { discard() }

    suspend fun awaitVideo(): PreparedVideo? {
        try {
            return source.receiveCatching().getOrNull()
        } finally {
            discard()
        }
    }

    fun discard() {
        job?.cancel()
        source.cancel()
    }
}
