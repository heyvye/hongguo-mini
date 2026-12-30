// SPDX-License-Identifier: GPL-3.0-only
package com.heyvye.hgmini

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.SurfaceView
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.ui.PlayerView
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val AMBIENT_SAMPLE_MS = 3_000L
private const val AMBIENT_FADE_MS = 4_500
private const val AMBIENT_MAX_EDGE = 320
private const val AMBIENT_DIFF_MIN = 18
private const val AMBIENT_BLUR_RADIUS = 30

/** Place the player surface at the exact pixel geometry from [framing], including oversized crop windows. */
@Composable
internal fun FramedVideoSurface(
    framing: PlayerFraming,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    // Always emit one stable Layout node so switching between cropped and full-viewport framing only
    // re-measures the existing PlayerView instead of disposing/recreating its AndroidView and SurfaceView.
    Layout(
        content = content,
        modifier = if (framing.customLayout) modifier.clipToBounds() else modifier,
    ) { measurables, constraints ->
        val measurable = measurables.first()
        if (framing.customLayout) {
            val placeable = measurable.measure(
                Constraints.fixed(framing.viewWidth, framing.viewHeight),
            )
            layout(constraints.maxWidth, constraints.maxHeight) {
                placeable.place(framing.offsetX, framing.offsetY)
            }
        } else {
            val placeable = measurable.measure(constraints)
            layout(constraints.maxWidth, constraints.maxHeight) {
                placeable.place(0, 0)
            }
        }
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun EpisodeVideoSurface(
    playback: VideoPlaybackUi,
    framing: PlayerFraming,
    handoff: ImmersivePlaybackHandoff?,
    detailId: String,
    backdropRequestId: Long?,
    ambientBackground: Boolean,
) {
    val player = playback.player ?: return
    Box(Modifier.fillMaxSize().clipToBounds(), contentAlignment = Alignment.TopStart) {
        val view = if (handoff == null) {
            var local by remember { mutableStateOf<PlayerView?>(null) }
            FramedVideoSurface(framing, Modifier.fillMaxSize()) {
                VideoSurface(
                    playback = playback,
                    modifier = Modifier.fillMaxSize(),
                    keepContentOnReset = true,
                    aspectMode = framing.resizeMode,
                    onView = { local = it },
                )
            }
            local
        } else handoff.renderedView(detailId, player)
        if (ambientBackground && view != null) {
            val surface = view.videoSurfaceView as? SurfaceView
            if (surface != null) {
                // Keep the same overlay across episode changes so the previous blurred frame remains visible
                // until the new episode's first frame has been sampled and can crossfade in.
                key(player, surface) {
                    AmbientVideoBackdrop(view, surface, playback, backdropRequestId, framing)
                }
            }
        }
    }
}

@Composable
internal fun AmbientVideoBackdrop(
    view: PlayerView,
    surface: SurfaceView,
    playback: VideoPlaybackUi,
    requestId: Long?,
    framing: PlayerFraming,
    onReady: (() -> Unit)? = null,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var overlay by remember { mutableStateOf<AmbientOverlayView?>(null) }
    // 0x0 means the next episode's format has not arrived yet: keep the previous background and geometry
    // instead of treating the temporary unknown size as a forward/full-frame video.
    val show: Boolean? = if (playback.videoWidth <= 0 || playback.videoHeight <= 0) null else framing.ambientEligible
    AndroidView(
        factory = { context -> AmbientOverlayView(context, onReady).also { overlay = it } },
        update = { it.updateFrame(framing, show) },
        onRelease = {
            it.release()
            if (overlay === it) overlay = null
        },
        modifier = Modifier.fillMaxSize(),
    )
    LaunchedEffect(requestId) { overlay?.clearPending() }
    val pausedAt = if (playback.isPlaying) null else playback.positionMs
    LaunchedEffect(lifecycle, requestId, framing, pausedAt) {
        val activeRequest = requestId ?: return@LaunchedEffect
        if (!framing.ambientEligible) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var lastAvg: IntArray? = null
            var failures = 0
            var firstAttempts = 0
            // Let the new episode's first frame reach the surface before sampling it; the previous backdrop
            // remains on screen during this short delay.
            var settleDelay = if (overlay?.hasFrame() == true) 120L else 0L
            while (view.player === playback.player && playback.matchesRequest(activeRequest)) {
                val target = overlay
                if (target == null) {
                    delay(100)
                    continue
                }
                if (settleDelay > 0L) {
                    delay(settleDelay)
                    settleDelay = 0L
                }
                val source = surface.holder.surface
                val sourceRect = visibleSourceRect(framing, surface.width, surface.height)
                val sample = if (surface.isShown && source.isValid) {
                    copyVideoFrame(source, surface.width, surface.height, maxEdge = AMBIENT_MAX_EDGE, sourceRect = sourceRect)
                } else null
                if (sample == null) {
                    if (++failures >= 3) break
                    delay(if (target.hasFrame()) 1_000 else 100)
                    continue
                }
                val avg = ambientAverage(sample)
                val dark = avg[0] < 8 && avg[1] < 8 && avg[2] < 8
                if (dark) {
                    sample.recycle()
                    if (!target.hasFrame()) {
                        firstAttempts++
                        delay(if (firstAttempts <= 6) 100 else AMBIENT_SAMPLE_MS)
                    } else {
                        delay(AMBIENT_SAMPLE_MS)
                    }
                    continue
                }
                val previousAvg = lastAvg
                if (previousAvg != null && ambientDiff(avg, previousAvg) < AMBIENT_DIFF_MIN) {
                    sample.recycle()
                    if (pausedAt != null) break
                    delay(AMBIENT_SAMPLE_MS)
                    continue
                }
                lastAvg = avg
                val blurred = withContext(Dispatchers.Default) {
                    try {
                        ambientBlur(sample, AMBIENT_BLUR_RADIUS)
                    } finally {
                        sample.recycle()
                    }
                }
                if (view.player !== playback.player || !playback.matchesRequest(activeRequest)) {
                    blurred.recycle()
                    break
                }
                if (target.hasFrame()) target.transitionTo(blurred) else target.showFirst(blurred)
                failures = 0
                if (pausedAt != null) break
                delay(AMBIENT_SAMPLE_MS)
            }
        }
    }
}

/** Hardware-accelerated ambient bands; crossfade stays native and avoids per-frame Compose redraws. */
private class AmbientOverlayView(
    context: Context,
    private val onReady: (() -> Unit)? = null,
) : View(context) {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG).apply { isAntiAlias = true }
    private var framing: PlayerFraming? = null
    private var current: Bitmap? = null
    private var previous: Bitmap? = null
    private var pending: Bitmap? = null
    private var blend = 1f
    private var animator: ValueAnimator? = null
    private var released = false
    private var readyNotified = false

    init {
        setWillNotDraw(false)
    }

    /** [show] null means the episode's video size is temporarily unknown: keep the previous frame and clip. */
    fun updateFrame(value: PlayerFraming, show: Boolean?) {
        when (show) {
            true -> if (framing != value) {
                framing = value
                invalidate()
            }
            false -> {
                val hadContent = framing != null || current != null || previous != null || pending != null || animator != null
                framing = null
                if (hadContent) clearFrames()
            }
            null -> Unit
        }
    }

    fun hasFrame(): Boolean = current != null

    fun clearPending() {
        pending?.recycle()
        pending = null
    }

    private fun clearFrames() {
        animator?.cancel()
        animator = null
        previous?.recycle()
        previous = null
        pending?.recycle()
        pending = null
        current?.recycle()
        current = null
        blend = 1f
        invalidate()
    }

    fun showFirst(bitmap: Bitmap) {
        if (released) {
            bitmap.recycle()
            return
        }
        pending?.recycle()
        pending = null
        animator?.cancel()
        animator = null
        previous?.recycle()
        previous = null
        current?.recycle()
        current = bitmap
        blend = 1f
        invalidate()
        if (!readyNotified) {
            readyNotified = true
            onReady?.invoke()
        }
    }

    fun transitionTo(bitmap: Bitmap) {
        if (released) {
            bitmap.recycle()
            return
        }
        if (current == null) {
            showFirst(bitmap)
            return
        }
        if (animator != null || pending != null) {
            pending?.recycle()
            pending = bitmap
            return
        }
        startTransition(bitmap)
    }

    private fun startTransition(next: Bitmap) {
        val old = current
        previous?.recycle()
        previous = old
        current = next
        blend = 0f
        val animation = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = AMBIENT_FADE_MS.toLong()
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { valueAnimator ->
                blend = valueAnimator.animatedValue as Float
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (animator !== animation) return
                    animator = null
                    blend = 1f
                    previous?.recycle()
                    previous = null
                    invalidate()
                    val queued = pending
                    pending = null
                    if (queued != null && !released) startTransition(queued)
                }
            })
        }
        animator = animation
        animation.start()
    }

    fun release() {
        if (released) return
        released = true
        animator?.cancel()
        animator = null
        current?.recycle()
        current = null
        previous?.recycle()
        previous = null
        pending?.recycle()
        pending = null
    }

    override fun onDraw(canvas: Canvas) {
        val next = current ?: return
        val frame = framing ?: return
        if (width <= 0 || height <= 0 || frame.viewportWidth <= 0 || frame.viewportHeight <= 0) return
        val scaleX = width.toFloat() / frame.viewportWidth
        val scaleY = height.toFloat() / frame.viewportHeight
        val picture = frame.picture
        val clip = RectF(picture.left * scaleX, picture.top * scaleY, picture.right * scaleX, picture.bottom * scaleY)
        val destination = RectF(0f, 0f, width.toFloat(), height.toFloat())
        canvas.save()
        canvas.clipOutRect(clip)
        previous?.takeIf { !it.isRecycled }?.let {
            paint.alpha = 255
            canvas.drawBitmap(it, null, destination, paint)
        }
        if (!next.isRecycled) {
            paint.alpha = (blend.coerceIn(0f, 1f) * 255f).roundToInt()
            canvas.drawBitmap(next, null, destination, paint)
        }
        paint.alpha = 255
        canvas.restore()
    }
}

/** Crop the visible portion of an oversized cropped Surface so ambient/cached frames follow the picture, not the full frame. */
internal fun visibleSourceRect(framing: PlayerFraming, surfaceWidth: Int, surfaceHeight: Int): Rect? {
    if (!framing.customLayout || surfaceWidth <= 0 || surfaceHeight <= 0 ||
        framing.viewWidth <= 0 || framing.viewHeight <= 0) return null
    val picture = framing.picture
    val left = (picture.left - framing.offsetX).coerceIn(0, framing.viewWidth)
    val top = (picture.top - framing.offsetY).coerceIn(0, framing.viewHeight)
    val right = (picture.right - framing.offsetX).coerceIn(0, framing.viewWidth)
    val bottom = (picture.bottom - framing.offsetY).coerceIn(0, framing.viewHeight)
    if (right <= left || bottom <= top) return null
    val scaleX = surfaceWidth.toFloat() / framing.viewWidth
    val scaleY = surfaceHeight.toFloat() / framing.viewHeight
    val sourceLeft = floor(left * scaleX).toInt().coerceIn(0, surfaceWidth - 1)
    val sourceTop = floor(top * scaleY).toInt().coerceIn(0, surfaceHeight - 1)
    val sourceRight = ceil(right * scaleX).toInt().coerceIn(sourceLeft + 1, surfaceWidth)
    val sourceBottom = ceil(bottom * scaleY).toInt().coerceIn(sourceTop + 1, surfaceHeight)
    return Rect(sourceLeft, sourceTop, sourceRight, sourceBottom)
}

private fun ambientAverage(bitmap: Bitmap): IntArray {
    var red = 0L
    var green = 0L
    var blue = 0L
    var count = 0
    var y = 0
    while (y < bitmap.height) {
        var x = 0
        while (x < bitmap.width) {
            val color = bitmap.getPixel(x, y)
            red += (color shr 16) and 0xFF
            green += (color shr 8) and 0xFF
            blue += color and 0xFF
            count++
            x += 3
        }
        y += 3
    }
    if (count == 0) count = 1
    return intArrayOf((red / count).toInt(), (green / count).toInt(), (blue / count).toInt())
}

private fun ambientDiff(a: IntArray, b: IntArray): Int =
    abs(a[0] - b[0]) + abs(a[1] - b[1]) + abs(a[2] - b[2])

/** Three horizontal/vertical box passes approximating the TV host's 30px Gaussian blur. */
private fun ambientBlur(source: Bitmap, radius: Int): Bitmap {
    val width = source.width
    val height = source.height
    val pixels = IntArray(width * height)
    val temp = IntArray(width * height)
    source.getPixels(pixels, 0, width, 0, 0, width, height)
    val r = radius.coerceAtLeast(1)
    repeat(3) {
        ambientBoxH(pixels, temp, width, height, r)
        ambientBoxV(pixels, temp, width, height, r)
    }
    val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    output.setPixels(pixels, 0, width, 0, 0, width, height)
    return output
}

private fun ambientBoxH(pixels: IntArray, temp: IntArray, width: Int, height: Int, radius: Int) {
    val inverse = 1f / (2 * radius + 1)
    for (y in 0 until height) {
        val offset = y * width
        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        for (k in -radius..radius) {
            val color = pixels[offset + k.coerceIn(0, width - 1)]
            sumR += (color shr 16) and 0xFF
            sumG += (color shr 8) and 0xFF
            sumB += color and 0xFF
        }
        for (x in 0 until width) {
            temp[offset + x] = (0xFF shl 24) or
                ((sumR * inverse).toInt() shl 16) or
                ((sumG * inverse).toInt() shl 8) or
                (sumB * inverse).toInt()
            val outgoing = pixels[offset + (x - radius).coerceAtLeast(0)]
            val incoming = pixels[offset + (x + radius + 1).coerceAtMost(width - 1)]
            sumR += ((incoming shr 16) and 0xFF) - ((outgoing shr 16) and 0xFF)
            sumG += ((incoming shr 8) and 0xFF) - ((outgoing shr 8) and 0xFF)
            sumB += (incoming and 0xFF) - (outgoing and 0xFF)
        }
    }
    System.arraycopy(temp, 0, pixels, 0, pixels.size)
}

private fun ambientBoxV(pixels: IntArray, temp: IntArray, width: Int, height: Int, radius: Int) {
    val inverse = 1f / (2 * radius + 1)
    for (x in 0 until width) {
        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        for (k in -radius..radius) {
            val color = pixels[k.coerceIn(0, height - 1) * width + x]
            sumR += (color shr 16) and 0xFF
            sumG += (color shr 8) and 0xFF
            sumB += color and 0xFF
        }
        for (y in 0 until height) {
            temp[y * width + x] = (0xFF shl 24) or
                ((sumR * inverse).toInt() shl 16) or
                ((sumG * inverse).toInt() shl 8) or
                (sumB * inverse).toInt()
            val outgoing = pixels[(y - radius).coerceAtLeast(0) * width + x]
            val incoming = pixels[(y + radius + 1).coerceAtMost(height - 1) * width + x]
            sumR += ((incoming shr 16) and 0xFF) - ((outgoing shr 16) and 0xFF)
            sumG += ((incoming shr 8) and 0xFF) - ((outgoing shr 8) and 0xFF)
            sumB += (incoming and 0xFF) - (outgoing and 0xFF)
        }
    }
    System.arraycopy(temp, 0, pixels, 0, pixels.size)
}
