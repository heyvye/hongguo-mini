package com.heyvye.hgmini

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.FileDataSource
import androidx.media3.datasource.ContentDataSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import java.io.File

@OptIn(UnstableApi::class)
class VideoSourceHandle internal constructor(
    val mediaSource: MediaSource,
    private val cancelReads: () -> Unit,
    private val hasReadFailure: () -> Boolean = { false },
) {
    fun cancelActiveReads() = cancelReads()
    val failed: Boolean get() = hasReadFailure()
}

/** Core's local media gateway provides a plain HTTP URL; downloads and legacy caches stay local files. */
@OptIn(UnstableApi::class)
fun videoSourceHandleFor(video: PreparedVideo, context: Context? = null): VideoSourceHandle {
    val factory: DataSource.Factory
    val uri: Uri
    if (video.mediaUrl.isNotBlank()) {
        factory = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true)
        uri = Uri.parse(video.mediaUrl)
    } else {
        val contentUri = video.path.startsWith("content://")
        factory = if (contentUri) DataSource.Factory { ContentDataSource(requireNotNull(context)) }
            else FileDataSource.Factory()
        uri = if (contentUri) Uri.parse(video.path) else Uri.fromFile(File(video.path))
    }
    val item = MediaItem.Builder()
        .setMediaId(video.requestId.toString())
        .setUri(uri)
        .setMimeType(MimeTypes.VIDEO_MP4)
        .build()
    return VideoSourceHandle(ProgressiveMediaSource.Factory(factory).createMediaSource(item), {})
}

@OptIn(UnstableApi::class)
fun mediaSourceFor(video: PreparedVideo): MediaSource = videoSourceHandleFor(video).mediaSource
