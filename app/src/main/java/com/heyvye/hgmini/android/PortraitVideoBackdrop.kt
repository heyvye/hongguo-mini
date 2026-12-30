// SPDX-License-Identifier: GPL-3.0-only
package com.heyvye.hgmini

import android.graphics.Bitmap
import android.view.SurfaceView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.toIntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val AMBIENT_SAMPLE_MS = 3_000L
private const val AMBIENT_FADE_MS = 4_500
private const val AMBIENT_MAX_EDGE = 320
private const val AMBIENT_DIFF_MIN = 18
private const val AMBIENT_BLUR_RADIUS = 30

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
    val density = LocalDensity.current
    Box(Modifier.fillMaxSize().clipToBounds(), contentAlignment = Alignment.TopStart) {
        val view = if (handoff == null) {
            var local by remember { mutableStateOf<PlayerView?>(null) }
            val surfaceModifier = if (framing.customLayout) with(density) {
                Modifier.requiredSize(framing.viewWidth.toDp(), framing.viewHeight.toDp())
                    .offset { IntOffset(framing.offsetX, framing.offsetY) }
            } else Modifier.fillMaxSize()
            VideoSurface(
                playback = playback,
                modifier = surfaceModifier,
                keepContentOnReset = true,
                aspectMode = framing.resizeMode,
                onView = { local = it },
            )
            local
        } else handoff.renderedView(detailId, player)
        if (ambientBackground && framing.ambientEligible && backdropRequestId != null && view != null) {
            val surface = view.videoSurfaceView as? SurfaceView
            if (surface != null) {
                key(player, surface, backdropRequestId, framing.forward, framing.picture) {
                    AmbientVideoBackdrop(view, surface, playback, backdropRequestId, framing)
                }
            }
        }
    }
}

@Composable
private fun AmbientVideoBackdrop(
    view: PlayerView,
    surface: SurfaceView,
    playback: VideoPlaybackUi,
    requestId: Long,
    framing: PlayerFraming,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var previous by remember { mutableStateOf<Bitmap?>(null) }
    var current by remember { mutableStateOf<Bitmap?>(null) }
    val blend = remember { Animatable(1f) }
    DisposableEffect(Unit) {
        onDispose {
            previous?.recycle()
            previous = null
            current?.recycle()
            current = null
        }
    }
    val pausedAt = if (playback.isPlaying) null else playback.positionMs
    LaunchedEffect(lifecycle, requestId, framing.viewportWidth, framing.viewportHeight) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var lastAvg: IntArray? = null
            var failures = 0
            var firstAttempts = 0
            while (view.player === playback.player && playback.matchesRequest(requestId)) {
                val source = surface.holder.surface
                val sample = if (surface.isShown && source.isValid) {
                    copyVideoFrame(source, surface.width, surface.height, maxEdge = AMBIENT_MAX_EDGE)
                } else null
                if (sample == null) {
                    if (++failures >= 3) break
                    delay(if (current == null) 100 else 1_000)
                    continue
                }
                val avg = ambientAverage(sample)
                val dark = avg[0] < 8 && avg[1] < 8 && avg[2] < 8
                if (dark) {
                    sample.recycle()
                    if (current == null) {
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
                if (view.player !== playback.player || !playback.matchesRequest(requestId)) {
                    blurred.recycle()
                    break
                }
                val oldCurrent = current
                if (oldCurrent == null) {
                    current = blurred
                    blend.snapTo(1f)
                } else {
                    previous?.recycle()
                    previous = oldCurrent
                    current = blurred
                    blend.snapTo(0f)
                    blend.animateTo(1f, tween(AMBIENT_FADE_MS))
                    previous?.recycle()
                    previous = null
                }
                failures = 0
                if (pausedAt != null) break
                delay(AMBIENT_SAMPLE_MS)
            }
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val next = current ?: return@Canvas
        val viewportWidth = framing.viewportWidth
        val viewportHeight = framing.viewportHeight
        if (viewportWidth <= 0 || viewportHeight <= 0) return@Canvas
        val scaleX = size.width / viewportWidth.toFloat()
        val scaleY = size.height / viewportHeight.toFloat()
        val pictureRect = framing.picture
        clipRect(
            left = pictureRect.left * scaleX,
            top = pictureRect.top * scaleY,
            right = pictureRect.right * scaleX,
            bottom = pictureRect.bottom * scaleY,
            clipOp = ClipOp.Difference,
        ) {
            previous?.let { drawImage(it.asImageBitmap(), dstSize = size.toIntSize()) }
            drawImage(next.asImageBitmap(), dstSize = size.toIntSize(), alpha = blend.value)
        }
    }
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
    kotlin.math.abs(a[0] - b[0]) + kotlin.math.abs(a[1] - b[1]) + kotlin.math.abs(a[2] - b[2])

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
