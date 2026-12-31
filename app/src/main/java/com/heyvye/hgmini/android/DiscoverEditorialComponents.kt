// SPDX-License-Identifier: GPL-3.0-only
package com.heyvye.hgmini

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

internal val DiscoverGenres = listOf(
    "comic_series" to "漫剧",
    "ai_series" to "AI剧",
    "short_play" to "真人剧",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DiscoverScreen(state: HongguoUiState, model: HongguoViewModel, layout: AppThemeStyle) {
    var showFilters by rememberSaveable { mutableStateOf(false) }
    val genre = state.browseDraft.genre
    val index = DiscoverGenres.indexOfFirst { it.first == genre }.coerceAtLeast(0)
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1f else -1f
    var drag by remember { mutableFloatStateOf(0f) }
    // Animate the two endpoint labels, so tapping AI directly from short dramas skips the middle label.
    val target = (index + drag).coerceIn(0f, DiscoverGenres.lastIndex.toFloat())
    val emphasis = DiscoverGenres.indices.map { i ->
        animateFloatAsState(
            targetValue = (1f - abs(target - i)).coerceIn(0f, 1f),
            animationSpec = if (drag == 0f) tween(220) else snap(),
            label = "discover_genre_$i",
        )
    }
    val header: @Composable (Boolean, Boolean) -> Unit = { stacked, filterTopOnly ->
        DiscoverSharedHeader(state, model, layout, index, emphasis, stacked, filterTopOnly) { showFilters = true }
    }
    Box(
        Modifier.fillMaxSize().channelSwipe(
            enabled = state.tab == AppTab.CATEGORY_FILTER && state.selectedCard == null && !showFilters,
            onDrag = { drag = it * direction },
            onSwitch = { dx ->
                val next = index + if (dx * direction > 0f) 1 else -1
                DiscoverGenres.getOrNull(next)?.let { model.changeGenre(it.first) }
            },
        ),
    ) {
        // Reset only the results' scroll state on genre changes. Keep the header mounted while it animates.
        when (layout) {
            AppThemeStyle.IMMERSIVE -> ImmersiveTheater(state, model) { stacked -> header(stacked, false) }
            AppThemeStyle.CARDS -> CardsDiscover(state, model, header)
            AppThemeStyle.WARM -> CategoryScreen(state, model) { stacked -> header(stacked, false) }
        }
    }
    if (showFilters) {
        ModalBottomSheet(
            onDismissRequest = { model.discardBrowseDraft(); showFilters = false },
            containerColor = CardSurface,
        ) {
            FilterSheetContent(state, model) { showFilters = false }
        }
    }
}

/** Keep both type styles measured at their final size. Only the layers change during the gesture. */
@Composable
private fun DiscoverGenreLabel(text: String, selected: Boolean, emphasis: State<Float>) {
    val ratio = with(LocalDensity.current) { 16.sp.toPx() / 24.sp.toPx() }
    Box(contentAlignment = Alignment.BottomCenter) {
        for (large in listOf(false, true)) {
            Text(
                text = text,
                color = if (large) Ink else Muted,
                fontSize = if (large) 24.sp else 16.sp,
                fontWeight = if (large) FontWeight.Black else FontWeight.Medium,
                maxLines = 1,
                modifier = (if (large == selected) Modifier else Modifier.clearAndSetSemantics {})
                    .graphicsLayer {
                        val progress = emphasis.value
                        val scale = (ratio + (1f - ratio) * progress) / if (large) 1f else ratio
                        transformOrigin = TransformOrigin(0.5f, 1f)
                        scaleX = scale
                        scaleY = scale
                        alpha = if (large) progress else 1f - progress
                    },
            )
        }
    }
}

/** Gold / silver / bronze medal tones for top-3 rank badges, tuned for light and dark palettes. */
@Composable
internal fun editorialRankMedalColor(rank: Int): Color {
    val dark = LocalHongguoPalette.current.isDark
    return when (rank) {
        1 -> if (dark) Color(0xFFF5B841) else Color(0xFFD98A1A)
        2 -> if (dark) Color(0xFFCBD5E1) else Color(0xFF7B8794)
        3 -> if (dark) Color(0xFFE09266) else Color(0xFFB4653E)
        else -> Muted
    }
}

/**
 * Shared Scheme-A editorial header for the standalone 分类筛选 page:
 * back + title, genre channels, then quick tags + filter sheet button.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun DiscoverSharedHeader(
    state: HongguoUiState,
    model: HongguoViewModel,
    layout: AppThemeStyle,
    genreIndex: Int,
    emphasis: List<State<Float>>,
    stacked: Boolean,
    filterTopOnly: Boolean,
    onOpenFilters: () -> Unit,
) {
    val (_, genreTagPrefix, filterTag) = when (layout) {
        AppThemeStyle.WARM -> Triple("category_", "genre_", "toggle_filters")
        AppThemeStyle.IMMERSIVE -> Triple("theater_", "theater_genre_", "theater_filters")
        AppThemeStyle.CARDS -> Triple("cards_discover_", "cards_genre_", "cards_filters")
    }
    val appliedCount = browseAppliedCount(state.browseApplied)
    val curatedQuick = state.browseApplied.contentMode == BrowseContentMode.CURATED
    var modeMenuOpen by remember { mutableStateOf(false) }
    val quickGroup = state.filterGroups.firstOrNull { it.key == "theme" }
        ?: state.filterGroups.firstOrNull { it.key == "sort" }
        ?: state.filterGroups.firstOrNull()
    val quickSelected = quickGroup?.let { state.browseApplied.options[it.key].orEmpty() }.orEmpty()

    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            IconButton(
                onClick = model::closeCategoryFilter,
                modifier = Modifier.size(40.dp).testTag("category_filter_back"),
            ) {
                Icon(AppIcons.ArrowBack, "返回发现", tint = Ink)
            }
            Text("分类筛选", color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Box {
                IconButton(
                    onClick = { modeMenuOpen = true },
                    modifier = Modifier.size(40.dp).testTag("browse_mode_menu"),
                ) {
                    Icon(AppIcons.Settings, "筛选方式", tint = Ink)
                }
                DropdownMenu(
                    expanded = modeMenuOpen,
                    onDismissRequest = { modeMenuOpen = false },
                    containerColor = CardSurface,
                ) {
                    BrowseContentMode.entries.forEach { mode ->
                        val current = state.browseDraft.contentMode == mode
                        DropdownMenuItem(
                            text = {
                                Text(
                                    mode.label,
                                    color = Ink,
                                    fontSize = 14.sp,
                                    fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                                )
                            },
                            onClick = {
                                modeMenuOpen = false
                                if (!current) model.setBrowseContentMode(mode)
                            },
                            trailingIcon = if (current) {
                                {
                                    Icon(AppIcons.Check, null, tint = Orange, modifier = Modifier.size(18.dp))
                                }
                            } else null,
                            modifier = Modifier.testTag("browse_mode_${mode.key}"),
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp)
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChannelTabs(
                channels = DiscoverGenres,
                selectedIndex = genreIndex,
                position = { emphasis.indices.fold(0f) { p, i -> p + i * emphasis[i].value } },
                label = { it.second },
                labelContent = { i, text, selected -> DiscoverGenreLabel(text, selected, emphasis[i]) },
                tag = { genreTagPrefix + it.first },
                modifier = Modifier.weight(1f),
                onSelect = { model.changeGenre(it.first) },
            )
        }

        // Quick theme/sort pills + Filter drawer trigger
        val filterButton: @Composable () -> Unit = {
            Surface(
                onClick = onOpenFilters,
                shape = CircleShape,
                color = if (appliedCount > 0) Orange else Cream,
                modifier = Modifier.heightIn(min = 34.dp).testTag(filterTag),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        AppIcons.Tune,
                        contentDescription = null,
                        tint = if (appliedCount > 0) OnOrange else Ink,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = if (appliedCount > 0) "筛选 · $appliedCount" else "筛选",
                        color = if (appliedCount > 0) OnOrange else Ink,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
        }

        val quickChips: @Composable () -> Unit = {
            if (curatedQuick) {
                EditorialTagChip(
                    label = "全部",
                    selected = state.browseApplied.channel.isBlank(),
                    tag = "discover_quick_curated_all",
                ) {
                    model.selectCuratedChannel("")
                    model.applyBrowse()
                }
                curatedQuickChannels(state.curatedChannels, state.browseApplied.channel).forEach { channel ->
                    val on = state.browseApplied.channel == channel.id
                    EditorialTagChip(
                        label = channel.label,
                        selected = on,
                        tag = "discover_quick_curated_${channel.id}",
                    ) {
                        model.selectCuratedChannel(if (on) "" else channel.id)
                        model.applyBrowse()
                    }
                }
            } else if (quickGroup != null) {
                EditorialTagChip(
                    label = "全部",
                    selected = quickSelected.isBlank(),
                    tag = "discover_quick_${quickGroup.key}_all",
                ) {
                    model.selectFilter(quickGroup.key, "")
                    model.applyBrowse()
                }
                quickGroup.options.filter { it.id.isNotBlank() }.take(12).forEach { option ->
                    val on = quickSelected == option.id
                    EditorialTagChip(
                        label = option.label,
                        selected = on,
                        tag = "discover_quick_${quickGroup.key}_${option.id}",
                    ) {
                        model.selectFilter(quickGroup.key, if (on) "" else option.id)
                        model.applyBrowse()
                    }
                }
            }
        }

        if (filterTopOnly) {
            // 平板筛选页：标题和类型切换在此结束，完整筛选表单由页面单独摆放，底部按钮才能固定。
        } else if (stacked) {
            // Landscape shows these in wrapped rows; use a tighter vertical rhythm than the default 48dp touch target.
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 38.dp) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    filterButton()
                    quickChips()
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.weight(1f).horizontalScroll(key(state.browseDraft.genre) { rememberScrollState() }),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    quickChips()
                }
                filterButton()
            }
        }
    }
}

/** 平板宽屏分类筛选页左栏：筛选组可滚动，重置/查看结果固定在底部，组名与候选项同一行。 */
@Composable
internal fun EmbeddedFilterPanel(state: HongguoUiState, model: HongguoViewModel, modifier: Modifier = Modifier) {
    val curated = state.browseDraft.contentMode == BrowseContentMode.CURATED
    Column(modifier.fillMaxWidth().testTag("page_filter_panel")) {
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (state.filtersLoading) {
                Row(
                    modifier = Modifier.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Orange)
                    Text("正在读取可选条件…", color = Muted, fontSize = 13.sp)
                }
            }
            state.filtersError?.let { error ->
                FailurePanel(error, model::reloadFilters, "page_filter_retry")
            }
            if (curated) {
                CuratedChannelBlock(
                    channels = state.curatedChannels,
                    selectedChannel = state.browseDraft.channel,
                    tagPrefix = "page",
                    onSelect = model::selectCuratedChannel,
                )
                FilterGroupRows(
                    groups = state.filterGroups.filter { it.key !in CURATED_DETAIL_KEYS },
                    selected = state.browseDraft.options,
                    tagPrefix = "page_filter",
                    onSelect = model::selectFilter,
                )
            } else {
                FilterGroupRows(
                    groups = state.filterGroups,
                    selected = state.browseDraft.options,
                    tagPrefix = "page_filter",
                    onSelect = model::selectFilter,
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 10.dp, bottom = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = { model.resetBrowse() },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).heightIn(min = 44.dp).testTag("page_filter_reset"),
            ) { Text("重置", color = Ink) }
            Button(
                onClick = { model.applyBrowse() },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).heightIn(min = 44.dp).testTag("page_filter_apply"),
            ) { Text("查看结果") }
        }
    }
}

@Composable
internal fun RowScope.DiscoverQuickEntryCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    gradient: List<Color>,
    tint: Color,
    tag: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(gradient))
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(tag)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
                    Text(
                        text = title,
                        color = tint,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = subtitle,
                    color = tint.copy(alpha = 0.78f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                AppIcons.ChevronRight,
                contentDescription = null,
                tint = tint.copy(alpha = 0.72f),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
internal fun EditorialTagChip(
    label: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) SoftOrange else CardSurface,
        border = BorderStroke(1.dp, if (selected) AccentBorder else Line),
        modifier = Modifier
            .heightIn(min = 34.dp)
            .semantics { this.selected = selected }
            .testTag(tag),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                color = if (selected) AccentText else Muted,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

/**
 * Editorial poster tile: rounded cover with soft bottom scrim, crisp episode pill, optional top-left badge,
 * and clean title typography below.
 */
@Composable
internal fun EditorialPosterTile(
    card: DramaCard,
    tag: String,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
    topBadge: String? = null,
    topBadgeColor: Color = Orange,
    bottomCaption: String? = null,
    maxTitleLines: Int = 2,
    onClick: () -> Unit,
) {
    val caption = bottomCaption ?: if (card.episodeCount > 0) "全 ${card.episodeCount} 集" else null
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(tag),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(DramaPosterRatio)
                .clip(RoundedCornerShape(cornerRadius))
                .background(Cream),
        ) {
            Cover(card.cover, card.title, Modifier.fillMaxSize())
            // Soft bottom gradient for legible overlay badges
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.68f)),
                        ),
                    ),
            )
            if (!topBadge.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(topBadgeColor)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = topBadge,
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
            }
            if (!caption.isNullOrBlank()) {
                Text(
                    text = caption,
                    color = Color.White.copy(alpha = 0.94f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 7.dp, vertical = 6.dp),
                )
            }
        }
        Text(
            text = card.title,
            color = Ink,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = maxTitleLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// These three headers share a softer dark treatment without changing the account page.
internal val HongguoPalette.heroInk get() = if (isDark) ink else Color.White
internal val HongguoPalette.heroControl get() = Color.White.copy(alpha = if (isDark) 0.08f else 0.16f)
internal val HongguoPalette.heroSelection get() = if (isDark) accentText.copy(alpha = 0.16f) else Color.White
internal val HongguoPalette.heroSelectionInk get() = accentText
internal val HongguoPalette.heroSelectionBorder get() = if (isDark) accentText.copy(alpha = 0.42f) else null

internal fun Modifier.editorialHeroBackground(palette: HongguoPalette, compact: Boolean = false) = drawWithCache {
    val gradient = Brush.linearGradient(
        if (palette.isDark) listOf(palette.softAccent, palette.canvas)
        else listOf(palette.accountHeroStart, palette.accountHeroEnd),
    )
    val glow = if (palette.isDark) palette.accentText.copy(alpha = 0.10f) else palette.accountHeroGlow
    val center = when {
        palette.isDark -> Offset(size.width, 0f)
        compact -> Offset(size.width * 0.86f, size.height * 0.14f)
        else -> Offset(size.width * 0.85f, size.height * 0.12f)
    }
    val radius = when {
        palette.isDark -> if (compact) 200.dp.toPx() else 220.dp.toPx()
        compact -> size.width * 0.60f
        else -> size.width * 0.65f
    }
    val highlight = Brush.radialGradient(listOf(glow, Color.Transparent), center, radius)
    onDrawBehind {
        drawRect(gradient)
        drawRect(highlight)
    }
}

@Composable
internal fun EditorialBackButton(tag: String, onBack: () -> Unit, size: Dp = 36.dp) {
    val palette = LocalHongguoPalette.current
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(palette.heroControl)
            .clickable(role = Role.Button, onClick = onBack)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Icon(AppIcons.ArrowBack, contentDescription = "返回", tint = palette.heroInk, modifier = Modifier.size(20.dp))
    }
}

@Composable
internal fun EditorialHeroHeader(
    onBack: () -> Unit,
    backTag: String,
    centerContent: @Composable RowScope.() -> Unit,
    trailingAction: (@Composable () -> Unit)? = null,
    landscapeTopExtra: Dp = 0.dp,
    bottomContent: @Composable ColumnScope.() -> Unit,
) {
    val wide = isWideLayout()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .editorialHeroBackground(LocalHongguoPalette.current)
            .then(
                if (wide) Modifier.padding(top = landscapeTop(landscapeTopExtra))
                else Modifier.statusBarsPadding().padding(top = 8.dp)
            )
            .padding(bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            EditorialBackButton(backTag, onBack)
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                content = centerContent,
            )
            if (trailingAction != null) {
                trailingAction()
            } else {
                Spacer(Modifier.size(36.dp))
            }
        }
        bottomContent()
    }
}
