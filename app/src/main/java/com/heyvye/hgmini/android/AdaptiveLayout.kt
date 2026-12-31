// SPDX-License-Identifier: GPL-3.0-only
package com.heyvye.hgmini

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * 自适应网格的公共计算。
 *
 * 平板上的卡片不追求和手机一样小：从最少列数开始，只要当前列数下的卡片宽度还没有超过
 * 该类型的上限，就继续用较少的列数把卡片放大；只有超过上限时才加一列。
 * 字体放大时上限同步放大，优先减少列数，而不是挤压标题。
 */

private const val MaxAdaptiveGridColumns = 12

/** 平板模式按最小宽度判定，手机横屏仍然是手机模式。 */
@Composable
internal fun isTabletLayout(): Boolean =
    LocalConfiguration.current.smallestScreenWidthDp >= 600

/** 设置、关于等单列页面在平板上的最大内容宽度，超出后居中留白。 */
internal val ReadablePageWidth = 720.dp

/** 把单列页面限制在可读宽度内并水平居中，页面自身仍可铺满高度和滚动。 */
@Composable
internal fun ReadableWidthPage(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = ReadablePageWidth).fillMaxWidth().fillMaxHeight()) {
            content()
        }
    }
}

/** 两栏布局的左栏宽度：约占三成，限制在 300–360dp，剩余宽度全部给右栏。 */
internal fun twoPaneLeftWidth(availableWidth: Dp): Dp {
    val desired = (availableWidth * 0.30f).coerceIn(300.dp, 360.dp)
    val usable = (availableWidth - 1.dp).coerceAtLeast(0.dp)
    val half = usable / 2f
    // 整宽撑不起左栏的设定宽度时退回等分，避免窄横屏出现左栏比右栏还宽。
    return if (desired > half) half else desired
}

/**
 * 详情页的左栏是封面、简介和主操作，不能压到 300dp；单独给它一个更宽的上限，
 * 让右侧选集栏拿走多出来的宽度。
 */
internal fun twoPaneDetailLeftWidth(availableWidth: Dp): Dp =
    (availableWidth * 0.55f).coerceIn(360.dp, 560.dp)

/**
 * 根据内容区宽度计算列数（内容区宽度应已扣除左右内边距）。
 *
 * @param minColumns 手机上使用的最少列数
 * @param maxCellWidth 单张卡片允许的最大宽度
 */
internal fun adaptiveColumnCount(
    availableWidth: Dp,
    spacing: Dp,
    minColumns: Int,
    maxCellWidth: Dp,
    fontScale: Float = 1f,
): Int {
    val columns = minColumns.coerceIn(1, MaxAdaptiveGridColumns)
    if (availableWidth <= 0.dp || maxCellWidth <= 0.dp) return columns
    val cap = maxCellWidth * fontScale.coerceAtLeast(1f)
    var count = columns
    while (count < MaxAdaptiveGridColumns) {
        val cellWidth = (availableWidth - spacing * (count - 1)) / count.toFloat()
        if (cellWidth <= cap) break
        count++
    }
    return count
}

/**
 * 在网格自己的容器里测量可用宽度，再把列数交给内容。
 * 这样双栏右栏、竖屏全宽和不同字号都会按实际空间重新计算。
 */
@Composable
internal fun AdaptiveGridWidth(
    modifier: Modifier = Modifier,
    horizontalPadding: Dp,
    spacing: Dp,
    minColumns: Int,
    maxCellWidth: Dp,
    content: @Composable (columns: Int) -> Unit,
) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier) {
        val contentWidth = (maxWidth - horizontalPadding).coerceAtLeast(0.dp)
        val columns = adaptiveColumnCount(
            availableWidth = contentWidth,
            spacing = spacing,
            minColumns = minColumns,
            maxCellWidth = maxCellWidth,
            fontScale = fontScale,
        )
        content(columns)
    }
}
