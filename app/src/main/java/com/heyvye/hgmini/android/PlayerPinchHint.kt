// SPDX-License-Identifier: GPL-3.0-only
package com.heyvye.hgmini

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One-time two-finger zoom gesture hint shown over the first playback. */
@Composable
internal fun PlayerPinchHint(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "player_pinch_hint")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1_150, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "player_pinch_hint_progress",
    )
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color.Black.copy(alpha = 0.62f))
            .border(0.75.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(20.dp))
            .padding(horizontal = 26.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.size(width = 108.dp, height = 72.dp)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val spread = 12.dp.toPx() + (30.dp.toPx() - 12.dp.toPx()) * progress
            val fade = when {
                progress < 0.16f -> progress / 0.16f
                progress > 0.82f -> (1f - progress) / 0.18f
                else -> 1f
            }.coerceIn(0f, 1f)
            val dx = spread * 0.72f
            val dy = spread * 0.58f
            val left = center + Offset(-dx, dy)
            val right = center + Offset(dx, -dy)
            val radius = 11.dp.toPx()
            drawCircle(Color.White.copy(alpha = 0.16f * fade), radius * 1.45f, left)
            drawCircle(Color.White.copy(alpha = 0.16f * fade), radius * 1.45f, right)
            drawCircle(Color.White.copy(alpha = 0.94f * fade), radius, left)
            drawCircle(Color.White.copy(alpha = 0.94f * fade), radius, right)
            drawCircle(Color.Black.copy(alpha = 0.16f * fade), radius * 0.42f, left)
            drawCircle(Color.Black.copy(alpha = 0.16f * fade), radius * 0.42f, right)
            drawCircle(
                Color.White.copy(alpha = 0.35f * fade),
                radius + 5.dp.toPx(),
                left,
                style = Stroke(width = 1.2.dp.toPx()),
            )
            drawCircle(
                Color.White.copy(alpha = 0.35f * fade),
                radius + 5.dp.toPx(),
                right,
                style = Stroke(width = 1.2.dp.toPx()),
            )
        }
        Spacer(Modifier.size(8.dp))
        Text("放大画面", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}
