package com.heyvye.hgmini

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 精选题材完整筛选行：左侧组名，右侧候选栏目按三行排布；
 * 三行共用一个横向滚动，不是三行各自滚动。
 */
@Composable
internal fun CuratedChannelBlock(
    channels: List<ResolvedChannel>,
    selectedChannel: String,
    tagPrefix: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val entries = listOf(CuratedChoice("", "全部", selectedChannel.isBlank())) +
        channels.map { CuratedChoice(it.id, it.label, it.id == selectedChannel) }
    val perRow = (entries.size + 2) / 3
    val rows = entries.chunked(perRow)
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            "选题",
            color = Muted,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            modifier = Modifier.padding(top = 8.dp),
        )
        // 发现页榜单卡片间距为 10dp；这里同步使用 10dp，并把按钮最小触控高度收紧到实际行高，
        // 避免 Material 默认 48dp 触控占位把三行之间的视觉间距撑大。
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 34.dp) {
            Box(
                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    rows.forEach { rowEntries ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            rowEntries.forEach { entry ->
                                EditorialTagChip(
                                    label = entry.label,
                                    selected = entry.selected,
                                    tag = "${tagPrefix}_curated_${entry.id.ifBlank { "all" }}",
                                ) { onSelect(entry.id) }
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class CuratedChoice(val id: String, val label: String, val selected: Boolean)

/** 精细模式或精选题材的公共筛选组：每行一个组，组名与候选项同一行，候选项横向滑动。 */
@Composable
internal fun FilterGroupRows(
    groups: List<FilterGroup>,
    selected: Map<String, String>,
    tagPrefix: String,
    onSelect: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        groups.forEach { group ->
            key(group.key) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        group.label,
                        color = Muted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        modifier = Modifier.widthIn(max = 72.dp),
                    )
                    val current = selected[group.key].orEmpty()
                    Row(
                        modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        group.options.forEach { option ->
                            val on = if (option.id.isBlank()) current.isBlank() else current == option.id
                            EditorialTagChip(
                                label = option.label,
                                selected = on,
                                tag = "${tagPrefix}_${group.key}_${option.id}",
                            ) { onSelect(group.key, option.id) }
                        }
                    }
                }
            }
        }
    }
}
