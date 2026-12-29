// SPDX-License-Identifier: GPL-3.0-only
package com.heyvye.hgmini.cast

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.net.toUri
import com.heyvye.hgmini.PreparedVideo
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer

/** One sequential response. A new HTTP range gets an independent reader. */
internal fun interface CastMediaReader : Closeable {
    fun read(position: Long, buffer: ByteArray, count: Int): Int
    override fun close() = Unit
}

internal class CastMediaDocumentReader(private val input: InputStream) : CastMediaReader {
    private var offset = 0L

    override fun read(position: Long, buffer: ByteArray, count: Int): Int {
        if (position > offset) {
            val skipped = try { input.skip(position - offset) } catch (_: IOException) { 0L }
            if (skipped > 0) offset += skipped
            while (offset < position) {
                if (Thread.currentThread().isInterrupted) return -1
                val n = input.read(buffer, 0, minOf(position - offset, buffer.size.toLong()).toInt())
                if (n <= 0) return -1
                offset += n
            }
        }
        if (position != offset) throw IOException("无法定位至所选视频位置。")
        val n = input.read(buffer, 0, count)
        if (n > 0) offset += n
        return n
    }

    override fun close() = input.close()
}

/** DLNA read source backed by the core media gateway or a downloaded local file. */
internal class CastMediaSource(
    val length: Long,
    val mimeType: String,
    private val release: () -> Unit,
    val newReader: () -> CastMediaReader,
) : Closeable {
    override fun close() = release()

    companion object {
        const val MP4 = "video/mp4"

        fun acquire(context: Context, video: PreparedVideo): CastMediaSource {
            if (video.mediaUrl.isNotBlank()) return remote(video.mediaUrl)
            if (video.path.startsWith("content://")) {
                return document(context.contentResolver, video.path.toUri())
            }
            return localFile(File(video.path))
        }

        private fun remote(url: String): CastMediaSource {
            val length = probeLength(url)
            return CastMediaSource(length, MP4, {}) {
                object : CastMediaReader {
                    override fun read(position: Long, buffer: ByteArray, count: Int): Int {
                        if (count <= 0) return 0
                        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                            connectTimeout = 10_000
                            readTimeout = 20_000
                            setRequestProperty("Range", "bytes=$position-${position + count - 1}")
                        }
                        try {
                            val code = connection.responseCode
                            if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) return -1
                            val input = connection.inputStream
                            try {
                                if (code == HttpURLConnection.HTTP_OK && position > 0) {
                                    var skipped = 0L
                                    while (skipped < position) {
                                        val n = input.skip(position - skipped)
                                        if (n <= 0) break
                                        skipped += n
                                    }
                                }
                                return input.read(buffer, 0, count)
                            } finally {
                                input.close()
                            }
                        } catch (_: IOException) {
                            return -1
                        } finally {
                            connection.disconnect()
                        }
                    }
                }
            }
        }

        private fun probeLength(url: String): Long {
            runCatching {
                val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    setRequestProperty("Range", "bytes=0-0")
                }
                try {
                    connection.responseCode
                    val range = connection.getHeaderField("Content-Range")
                    range?.substringAfterLast('/')?.toLongOrNull()?.let { return it }
                    connection.contentLengthLong.takeIf { it > 0 }?.let { return it }
                } finally {
                    connection.disconnect()
                }
            }
            return 0L
        }

        internal fun localFile(file: File): CastMediaSource {
            if (!file.isAbsolute || !file.isFile) throw IOException("无法读取本集的本地视频。")
            val stream = FileInputStream(file)
            try {
                val channel = stream.channel
                return CastMediaSource(channel.size(), MP4, { stream.close() }) {
                    CastMediaReader { position, buffer, count ->
                        channel.read(ByteBuffer.wrap(buffer, 0, count), position)
                    }
                }
            } catch (failure: Throwable) {
                stream.close()
                throw failure
            }
        }

        private fun document(resolver: ContentResolver, uri: Uri): CastMediaSource {
            val type = MP4
            val length = resolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
                ?.takeIf { it >= 0 } ?: resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
                ?.use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null }
                ?: throw IOException("无法确定下载文件的大小，暂时无法投屏。")
            return CastMediaSource(length, type, {}) {
                val descriptor = resolver.openAssetFileDescriptor(uri, "r")
                    ?: throw IOException("无法读取下载文件。")
                val input = try { descriptor.createInputStream() } catch (failure: Throwable) {
                    descriptor.close()
                    throw failure
                }
                CastMediaDocumentReader(input)
            }
        }
    }
}
