// SPDX-License-Identifier: GPL-3.0-only
package com.heyvye.hgmini

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

internal val ChannelScrollSpec = spring<Float>(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)

/** Library supplies the live pager position. Discover animates the same position between genres. */
@Composable
internal fun <T : Any> ChannelTabs(
    channels: List<T>,
    selectedIndex: Int,
    position: () -> Float,
    label: (T) -> String,
    tag: (T) -> String,
    modifier: Modifier = Modifier,
    updatedChannel: T? = null,
    labelContent: @Composable (index: Int, text: String, selected: Boolean) -> Unit = { index, text, _ ->
        val emphasis = (1f - abs(position() - index)).coerceIn(0f, 1f)
        Text(
            text = text,
            color = lerp(Muted, Ink, emphasis),
            fontSize = (16f + 8f * emphasis).sp,
            fontWeight = if (emphasis >= 0.5f) FontWeight.Black else FontWeight.Medium,
            maxLines = 1,
        )
    },
    onSelect: (T) -> Unit,
) {
    val tabs = rememberTabIndicator()
    val scrollState = rememberScrollState()
    val selectedChannel = channels.getOrNull(selectedIndex)
    val selectedBounds = selectedChannel?.let { tabs.bounds[it] }
    BoxWithConstraints(modifier) {
        val viewportPx = with(LocalDensity.current) { maxWidth.toPx() }
        // Keep the selected tab visible using only this row's horizontal scroll. bringIntoView would also
        // scroll the enclosing LazyColumn and pull a scrolling page header under the status bar.
        LaunchedEffect(selectedIndex, channels, selectedBounds, scrollState.maxValue, viewportPx) {
            val bounds = selectedBounds ?: return@LaunchedEffect
            if (scrollState.maxValue <= 0) return@LaunchedEffect
            val center = bounds.first + bounds.second / 2f
            val target = (center - viewportPx / 2f).roundToInt().coerceIn(0, scrollState.maxValue)
            if (target != scrollState.value) scrollState.animateScrollTo(target)
        }
        val spacing = if (maxWidth < 212.dp) 15.dp else 20.dp
        Row(
            modifier = Modifier
                .horizontalScroll(scrollState)
                .padding(end = 6.dp)
                .pagerSlidingIndicator(tabs, channels, position, Orange, width = 20.dp, height = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalAlignment = Alignment.Bottom,
        ) {
            channels.forEachIndexed { index, channel ->
                val selected = index == selectedIndex
                Box(
                    Modifier.tabAnchor(tabs, channel)
                        .testTag(tag(channel))
                        .quietSelectable(selected) { onSelect(channel) }
                        .heightIn(min = 44.dp)
                        .padding(bottom = 12.dp)
                        .wrapContentHeight(Alignment.Bottom),
                ) {
                    labelContent(index, label(channel), selected)
                    if (channel == updatedChannel && !selected) {
                        Box(Modifier.align(Alignment.TopEnd).offset(x = 5.dp).size(6.dp)
                            .background(Orange, CircleShape).semantics { contentDescription = "有更新" })
                    }
                }
            }
        }
    }
}
