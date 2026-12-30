package com.heyvye.hgmini

import androidx.compose.ui.unit.IntRect
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Visual framing for one player viewport. When [customLayout] is true the video view is larger than or offset
 * inside the viewport and clipped by its parent; otherwise the view fills the viewport and [resizeMode] does the work.
 */
internal data class PlayerFraming(
    val viewportWidth: Int,
    val viewportHeight: Int,
    val viewWidth: Int,
    val viewHeight: Int,
    val offsetX: Int,
    val offsetY: Int,
    val resizeMode: PlayerAspectMode,
    val picture: IntRect,
    val forward: Boolean,
    val letterboxed: Boolean,
    val customLayout: Boolean,
) {
    /** Ambient background only fills the bands of reverse-orientation videos, never forward complete frames. */
    val ambientEligible: Boolean get() = !forward && letterboxed
}

internal fun resolvePlayerFraming(
    viewportWidth: Int,
    viewportHeight: Int,
    videoWidth: Int,
    videoHeight: Int,
    forwardMode: VideoFrameMode,
    reverseMode: VideoFrameMode,
    forceComplete: Boolean = false,
): PlayerFraming {
    val width = viewportWidth.coerceAtLeast(0)
    val height = viewportHeight.coerceAtLeast(0)
    val full = IntRect(0, 0, width, height)
    if (width <= 0 || height <= 0 || videoWidth <= 0 || videoHeight <= 0) {
        return PlayerFraming(width, height, width, height, 0, 0, PlayerAspectMode.FIT,
            full, forward = true, letterboxed = false, customLayout = false)
    }
    val videoLandscape = videoWidth > videoHeight
    val viewportLandscape = width > height
    val forward = videoWidth == videoHeight || viewportLandscape == videoLandscape
    val mode = if (forward) forwardMode else reverseMode
    if (!forceComplete && mode == VideoFrameMode.OPTIMIZED_CROP) {
        if (forward) {
            return PlayerFraming(width, height, width, height, 0, 0, PlayerAspectMode.ZOOM,
                full, forward = true, letterboxed = false, customLayout = false)
        }
        reverseCrop(width, height, videoWidth, videoHeight)?.let { return it }
    }
    return fitFraming(width, height, videoWidth, videoHeight, forward)
}

/**
 * Binge feed framing: forward videos always fill the viewport regardless of the player's forward mode;
 * reverse videos follow the player's reverse mode (complete or optimized crop) and letterbox bands.
 */
internal fun resolveFeedFraming(
    viewportWidth: Int,
    viewportHeight: Int,
    videoWidth: Int,
    videoHeight: Int,
    reverseMode: VideoFrameMode,
    forceComplete: Boolean = false,
): PlayerFraming {
    val width = viewportWidth.coerceAtLeast(0)
    val height = viewportHeight.coerceAtLeast(0)
    val full = IntRect(0, 0, width, height)
    if (width <= 0 || height <= 0 || videoWidth <= 0 || videoHeight <= 0) {
        return PlayerFraming(width, height, width, height, 0, 0, PlayerAspectMode.FIT,
            full, forward = true, letterboxed = false, customLayout = false)
    }
    val videoLandscape = videoWidth > videoHeight
    val viewportLandscape = width > height
    val forward = videoWidth == videoHeight || viewportLandscape == videoLandscape
    if (forward && !forceComplete) {
        return PlayerFraming(width, height, width, height, 0, 0, PlayerAspectMode.ZOOM,
            full, forward = true, letterboxed = false, customLayout = false)
    }
    return resolvePlayerFraming(
        viewportWidth = width,
        viewportHeight = height,
        videoWidth = videoWidth,
        videoHeight = videoHeight,
        forwardMode = VideoFrameMode.COMPLETE,
        reverseMode = reverseMode,
        forceComplete = forceComplete,
    )
}

private fun fitFraming(width: Int, height: Int, videoWidth: Int, videoHeight: Int, forward: Boolean): PlayerFraming {
    val videoRatio = videoWidth.toDouble() / videoHeight
    val viewportRatio = width.toDouble() / height
    val difference = videoRatio / viewportRatio - 1.0
    val picture = when {
        abs(difference) <= 0.01 -> IntRect(0, 0, width, height)
        videoRatio > viewportRatio -> {
            val pictureWidth = width
            val pictureHeight = (width / videoRatio).roundToInt().coerceIn(1, height)
            val top = ((height - pictureHeight) / 2).coerceAtLeast(0)
            IntRect(0, top, pictureWidth, (top + pictureHeight).coerceAtMost(height))
        }
        else -> {
            val pictureHeight = height
            val pictureWidth = (height * videoRatio).roundToInt().coerceIn(1, width)
            val left = ((width - pictureWidth) / 2).coerceAtLeast(0)
            IntRect(left, 0, (left + pictureWidth).coerceAtMost(width), pictureHeight)
        }
    }
    val letterboxed = picture.left > 0 || picture.top > 0 || picture.right < width || picture.bottom < height
    return PlayerFraming(width, height, width, height, 0, 0, PlayerAspectMode.FIT,
        picture, forward, letterboxed, customLayout = false)
}

private fun reverseCrop(width: Int, height: Int, videoWidth: Int, videoHeight: Int): PlayerFraming? {
    val videoRatio = videoWidth.toDouble() / videoHeight
    if (width > height) {
        // Landscape viewport + portrait video: TV portrait zoom, visible width:height = 3:4.
        val target = 3.0 / 4.0
        if (target < videoRatio) return null
        val viewWidth = (height * target).roundToInt().coerceAtLeast(1)
        val viewHeight = (viewWidth / videoRatio).roundToInt().coerceAtLeast(1)
        if (viewHeight <= height) return null
        val offsetX = (width - viewWidth) / 2
        val centeredY = (height - viewHeight) / 2
        val shiftY = ((viewHeight - height).coerceAtLeast(0) / 6.0).roundToInt()
        val offsetY = centeredY + shiftY
        val picture = clipRect(offsetX, offsetY, viewWidth, viewHeight, width, height)
        val letterboxed = picture.left > 0 || picture.top > 0 || picture.right < width || picture.bottom < height
        return PlayerFraming(width, height, viewWidth, viewHeight, offsetX, offsetY, PlayerAspectMode.FIT,
            picture, forward = false, letterboxed = letterboxed, customLayout = true)
    }
    if (height > width) {
        // Portrait viewport + landscape video: mirrored 4:3 visible window, horizontally centered.
        val target = 4.0 / 3.0
        if (videoRatio < target) return null
        val viewHeight = (width * 3.0 / 4.0).roundToInt().coerceAtLeast(1)
        val viewWidth = (viewHeight * videoRatio).roundToInt().coerceAtLeast(1)
        if (viewWidth <= width) return null
        val offsetX = (width - viewWidth) / 2
        val offsetY = (height - viewHeight) / 2
        val picture = clipRect(offsetX, offsetY, viewWidth, viewHeight, width, height)
        val letterboxed = picture.left > 0 || picture.top > 0 || picture.right < width || picture.bottom < height
        return PlayerFraming(width, height, viewWidth, viewHeight, offsetX, offsetY, PlayerAspectMode.FIT,
            picture, forward = false, letterboxed = letterboxed, customLayout = true)
    }
    return null
}

private fun clipRect(left: Int, top: Int, width: Int, height: Int, boundsWidth: Int, boundsHeight: Int): IntRect =
    IntRect(
        left.coerceIn(0, boundsWidth),
        top.coerceIn(0, boundsHeight),
        (left + width).coerceIn(0, boundsWidth),
        (top + height).coerceIn(0, boundsHeight),
    )
