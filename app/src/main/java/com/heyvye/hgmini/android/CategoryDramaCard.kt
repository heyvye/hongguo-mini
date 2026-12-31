// SPDX-License-Identifier: GPL-3.0-only
package com.heyvye.hgmini

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Wide category-filter card; also used by reservation cards and the calendar lead card. */
@Composable
internal fun CategoryDramaCard(
    card: DramaCard,
    modifier: Modifier = Modifier,
    badge: String? = null,
    rankOverlay: String? = null,
    metaText: String? = null,
    actionLabel: String = "播放",
    actionIcon: ImageVector = AppIcons.PlayFilled,
    actionBackground: Color = Orange,
    actionForeground: Color = OnOrange,
    actionEnabled: Boolean = true,
    tag: String? = null,
    actionTag: String? = null,
    onOpen: (() -> Unit)? = null,
    onAction: () -> Unit,
) {
    val tablet = isTabletLayout()
    val posterWidth = if (tablet) 96.dp else 78.dp
    val posterHeight = posterWidth / DramaPosterRatio
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val titleStyle = TextStyle(color = Ink, fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
    val actionTextStyle = LocalTextStyle.current.merge(TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold))
    val content: @Composable () -> Unit = {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(12.dp)) {
            val contentWidth = (maxWidth - posterWidth - 12.dp).coerceAtLeast(0.dp)
            val titleLayout = remember(card.title, contentWidth, density) {
                textMeasurer.measure(
                    text = AnnotatedString(card.title),
                    style = titleStyle,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 2,
                    constraints = Constraints(maxWidth = with(density) { contentWidth.roundToPx() }),
                )
            }
            val titleHeight = (titleLayout.size.height / density.density).dp
            val sectionGap = 4.dp
            val textGap = 3.dp
            val summaryLineHeight = with(density) { 18.sp.toDp() }
            val metaLineHeight = with(density) { 16.sp.toDp() }
            val rowHeight = (posterHeight - titleHeight - sectionGap).coerceAtLeast(0.dp)
            val summaryAvailable = (rowHeight - metaLineHeight - textGap * 2).coerceAtLeast(0.dp)
            val summaryMaxLines = if (card.summary.isBlank()) 0
                else (summaryAvailable / summaryLineHeight).toInt().coerceIn(1, 3)
            val summaryStyle = TextStyle(color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
            val summaryText = card.summary.trim()
            val actionTextLayout = remember(actionLabel, actionTextStyle, density) {
                textMeasurer.measure(
                    text = AnnotatedString(actionLabel),
                    style = actionTextStyle,
                    maxLines = 1,
                )
            }
            val actionButtonWidth = 24.dp + 13.dp + 3.dp +
                (actionTextLayout.size.width / density.density).dp
            val summaryLastWidth = (contentWidth - actionButtonWidth - 8.dp).coerceAtLeast(0.dp)
            val summaryLines: List<TextLayoutResult> = if (summaryText.isNotBlank() && summaryMaxLines > 0) {
                remember(summaryText, contentWidth, summaryLastWidth, summaryStyle, density, summaryMaxLines) {
                    val fullWidthPx = with(density) { contentWidth.roundToPx() }.coerceAtLeast(1)
                    val lastWidthPx = with(density) { summaryLastWidth.roundToPx() }.coerceAtLeast(1)
                    val fullLayout = textMeasurer.measure(
                        text = AnnotatedString(summaryText),
                        style = summaryStyle,
                        overflow = TextOverflow.Clip,
                        maxLines = summaryMaxLines,
                        constraints = Constraints(maxWidth = fullWidthPx),
                    )
                    val lineCount = fullLayout.lineCount.coerceIn(1, summaryMaxLines)
                    if (lineCount <= 1) {
                        listOf(
                            textMeasurer.measure(
                                text = AnnotatedString(summaryText),
                                style = summaryStyle,
                                overflow = TextOverflow.Ellipsis,
                                maxLines = 1,
                                constraints = Constraints(maxWidth = fullWidthPx),
                            ),
                        )
                    } else {
                        buildList {
                            for (line in 0 until lineCount - 1) {
                                val text = summaryText.substring(
                                    fullLayout.getLineStart(line),
                                    fullLayout.getLineEnd(line, visibleEnd = false),
                                ).trimEnd()
                                add(
                                    textMeasurer.measure(
                                        text = AnnotatedString(text),
                                        style = summaryStyle,
                                        overflow = TextOverflow.Clip,
                                        maxLines = 1,
                                        constraints = Constraints(maxWidth = fullWidthPx),
                                    ),
                                )
                            }
                            val lastText = summaryText.substring(
                                fullLayout.getLineStart(lineCount - 1),
                            ).trimStart()
                            add(
                                textMeasurer.measure(
                                    text = AnnotatedString(lastText),
                                    style = summaryStyle,
                                    overflow = TextOverflow.Ellipsis,
                                    maxLines = 1,
                                    constraints = Constraints(maxWidth = lastWidthPx),
                                ),
                            )
                        }
                    }
                }
            } else emptyList()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .width(posterWidth)
                        .aspectRatio(DramaPosterRatio)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Cream),
                ) {
                    Cover(card.cover, card.title, Modifier.fillMaxSize())
                    if (!badge.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(6.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Orange)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(badge, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (!rankOverlay.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(34.dp)
                                .align(Alignment.BottomCenter)
                                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)))),
                        )
                        Text(
                            text = rankOverlay,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                }
                Column(Modifier.weight(1f).height(posterHeight)) {
                    Text(
                        text = card.title,
                        style = titleStyle,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(sectionGap))
                    if (summaryLines.isNotEmpty()) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(summaryLineHeight * summaryLines.size)
                                .semantics { contentDescription = summaryText },
                        ) {
                            val lineHeightPx = 18.sp.toPx()
                            summaryLines.forEachIndexed { index, layout ->
                                drawText(layout, topLeft = Offset(0f, index * lineHeightPx))
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(textGap),
                        ) {
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = metaText ?: if (card.episodeCount > 0) "全 ${card.episodeCount} 集" else "查看剧集",
                                color = Muted,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(actionBackground)
                                .clickable(enabled = actionEnabled, role = Role.Button, onClick = onAction)
                                .then(if (actionTag != null) Modifier.testTag(actionTag) else Modifier)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Icon(actionIcon, null, tint = actionForeground, modifier = Modifier.size(13.dp))
                                Text(actionLabel, style = actionTextStyle, color = actionForeground)
                            }
                        }
                    }
                }
            }
        }
    }
    val surfaceModifier = modifier.fillMaxWidth().then(if (tag != null) Modifier.testTag(tag) else Modifier)
    if (onOpen != null) {
        Surface(
            onClick = onOpen,
            color = CardSurface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, Line),
            modifier = surfaceModifier,
        ) { content() }
    } else {
        Surface(
            color = CardSurface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, Line),
            modifier = surfaceModifier,
        ) { content() }
    }
}
