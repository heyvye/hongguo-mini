package com.heyvye.hgmini

import android.os.Build
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.heyvye.hgmini.account.AccountViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal fun DramaDetail.episodeCountLabel(fullPrefix: String = "共"): String =
    if (serializing == true) {
        val latest = episodes.lastOrNull()?.index?.takeIf { it > 0 } ?: episodes.size
        "更新至 $latest 集"
    } else "$fullPrefix ${episodes.size} 集"

/** Shared by the detail page and both player pickers. Finished shows can still be unfollowed. */
@Composable
internal fun FollowSeriesButton(
    detail: DramaDetail,
    following: Boolean,
    onToggle: () -> Unit,
) {
    var confirming by remember(detail.id, following) { mutableStateOf(false) }
    val ink = if (following) Ink else AccentInk
    Surface(
        onClick = { if (following) confirming = true else onToggle() },
        shape = CircleShape,
        color = if (following) Cream else SoftOrange,
        modifier = Modifier.testTag("follow_toggle").semantics {
            contentDescription = if (following) "取消追更" else "追更"
        },
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(if (following) AppIcons.Check else AppIcons.Add, null, Modifier.size(16.dp), tint = ink)
            Text(if (following) "已追更" else "追更", color = ink, fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("取消追更《${detail.title}》？") },
            text = { Text("收藏和观看历史会保留。") },
            confirmButton = {
                TextButton(onClick = { confirming = false; onToggle() }, modifier = Modifier.testTag("unfollow_confirm")) {
                    Text("取消追更")
                }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("保留追更") } },
        )
    }
}

@Composable
internal fun DetailScreen(state: HongguoUiState, model: HongguoViewModel, accountModel: AccountViewModel) {
    CinemaDetailScreen(state = state, model = model, accountModel = accountModel, rootTag = "detail_screen")
}

/** Keep the subtitle together only when the two parts fit on separate lines. */
@Composable
internal fun DetailTitle(title: String) {
    val style = with(LocalDensity.current) {
        LocalTextStyle.current.copy(
            color = Color.White, fontSize = 19.sp, lineHeight = 25.sp, fontWeight = FontWeight.Black,
            shadow = Shadow(Color.Black.copy(alpha = .30f), Offset(0f, 1.dp.toPx()), 3.dp.toPx()),
            lineBreak = LineBreak.Heading,
        )
    }
    BoxWithConstraints {
        val split = title.indexOf('：') + 1
        val text = if (split in 2 until title.length && '\n' !in title) {
            val measurer = rememberTextMeasurer()
            fun fits(part: String) = measurer.measure(part, style, softWrap = false).size.width <= constraints.maxWidth
            if (!fits(title) && fits(title.take(split)) && fits(title.drop(split))) {
                // A paragraph boundary keeps the original title intact for accessibility.
                buildAnnotatedString {
                    append(title)
                    addStyle(ParagraphStyle(), 0, split)
                }
            } else AnnotatedString(title)
        } else AnnotatedString(title)
        Text(text, style = style, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Start the fade below the progress line, even for a two-line title or larger system fonts. */
private fun detailBackdrop(canvas: Color, fadeStart: Float): Brush {
    // Keep the coral progress label legible even over an all-white cover.
    val shade = Color.Black.copy(alpha = .67f)
    val fade = 1f - fadeStart
    return Brush.verticalGradient(
        0f to Color.Black.copy(alpha = .48f),
        fadeStart * .58f to shade,
        fadeStart to shade,
        fadeStart + fade * .45f to lerp(shade, canvas, .35f),
        fadeStart + fade * .83f to lerp(shade, canvas, .91f),
        1f to canvas,
    )
}

/** All phone themes share the full-height poster and the title over its blurred backdrop. */
@Composable
internal fun CinemaDetailScreen(
    state: HongguoUiState,
    model: HongguoViewModel,
    accountModel: AccountViewModel,
    rootTag: String = "detail_screen",
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // During rotation the new window bounds can arrive before the orientation changes.
        // A portrait-height measurement would clamp both landscape scroll positions.
        val wide = isWideLayout() && maxWidth >= maxHeight
        val tablet = isTabletLayout()
        val posterWidth = if (wide) (maxHeight * .26f).coerceIn(92.dp, 124.dp) else 120.dp
        CinemaDetailContent(state, model, accountModel, rootTag, wide, tablet, posterWidth, maxWidth)
    }
}

@Composable
private fun CinemaDetailContent(
    state: HongguoUiState,
    model: HongguoViewModel,
    accountModel: AccountViewModel,
    rootTag: String,
    wide: Boolean,
    tablet: Boolean,
    posterWidth: Dp,
    pageWidth: Dp,
) {
    val card = state.selectedCard ?: return
    val detail = state.detail
    val palette = LocalHongguoPalette.current
    val pageActive = LocalPageActive.current
    LaunchedEffect(card.id, detail?.id, pageActive) {
        if (pageActive && detail?.id == card.id) model.preloadReviewSummary(card.id)
    }
    val coverUrl = detail?.cover?.takeIf { it.isNotBlank() } ?: card.cover
    val title = detail?.title?.takeIf { it.isNotBlank() } ?: card.title
    val totalEpisodes = detail?.episodes?.size ?: card.episodeCount
    val favorite = state.chaseFavorites.any { it.entry.card.id == card.id }
    val following = state.following.firstOrNull { it.card.id == card.id }

    var range by rememberSaveable(card.id) { mutableIntStateOf(-1) }
    var reverseOrder by rememberSaveable(card.id) { mutableStateOf(false) }
    var summaryExpanded by rememberSaveable(card.id) { mutableStateOf(false) }
    var posterPreviewOpen by rememberSaveable(card.id) { mutableStateOf(false) }
    var reviewsOpen by rememberSaveable(card.id) { mutableStateOf(false) }
    var downloadPickerOpen by rememberSaveable(card.id) { mutableStateOf(false) }
    // Adaptive portrait ratio matching the poster's intrinsic ratio (defaults to 3:4 = 0.75f).
    var posterRatio by remember(coverUrl) { mutableFloatStateOf(0.75f) }
    var expandedCreatorId by rememberSaveable(card.id) { mutableStateOf<String?>(null) }
    var producerWorks by remember(card.id) { mutableStateOf<Map<String, List<DramaCard>>>(emptyMap()) }
    var producerLoadingId by remember(card.id) { mutableStateOf<String?>(null) }
    var producerErrorId by remember(card.id) { mutableStateOf<String?>(null) }
    var producerReload by remember(card.id) { mutableIntStateOf(0) }
    val detailCast = detail?.cast
    LaunchedEffect(detail?.id, expandedCreatorId, producerReload) {
        val member = detailCast?.firstOrNull { it.id == expandedCreatorId && it.isProducer } ?: return@LaunchedEffect
        if (!member.hasRedId) return@LaunchedEffect
        val userId = member.userId.trim()
        if (producerWorks.containsKey(userId) && producerErrorId != userId) return@LaunchedEffect
        producerLoadingId = userId
        producerErrorId = null
        try {
            val works = model.loadCreatorWorks(userId)
            producerWorks = producerWorks + (userId to works)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            producerErrorId = userId
        } finally {
            if (producerLoadingId == userId) producerLoadingId = null
        }
    }

    val portraitList = rememberLazyListState()
    val wideInfoList = rememberLazyListState()
    val wideEpisodeList = rememberLazyListState()
    val infoList = if (wide) wideInfoList else portraitList
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // Landscape detail pages sit one status-bar height higher than portrait.
    val effectiveTop = if (wide) 0.dp else statusTop
    val posterTop = effectiveTop + 52.dp
    val posterHeight = posterWidth / posterRatio
    val density = LocalDensity.current
    var titleBlockHeight by remember(card.id) { mutableStateOf(76.dp) }
    val backdropHeight = posterTop + maxOf(posterHeight, titleBlockHeight + 60.dp) + 24.dp
    val fadeStart = (posterTop + titleBlockHeight + 5.dp) / backdropHeight
    val episodeLabel = detail?.episodes?.getOrNull(state.episodePosition)?.index
        ?: detail?.episodes?.firstOrNull()?.index

    val allDownloads by model.downloadManager.downloads.collectAsStateWithLifecycle()
    val downloadedEpisodeIds = remember(card.id, allDownloads) {
        allDownloads.filter { it.series.id == card.id && it.state == DownloadState.COMPLETED }
            .mapTo(HashSet()) { it.episode.id }
    }
    val activeDownloadCount = remember(card.id, allDownloads) {
        allDownloads.count { it.series.id == card.id && it.state in setOf(DownloadState.QUEUED, DownloadState.DOWNLOADING) }
    }

    val seasons = rememberSeasonChoices(state)
    LaunchedEffect(wide, detail?.id, seasons.isNotEmpty()) {
        if (wide && seasons.isNotEmpty()) wideEpisodeList.scrollToItem(0)
    }
    val episodes: LazyListScope.() -> Unit = {
        if (detail != null) {
            if (seasons.isNotEmpty()) {
                item(key = "detail_seasons") {
                    Box(Modifier.padding(horizontal = 16.dp)) {
                        SeasonRow(detail.id, seasons, accountModel, dark = false) { model.openSeasonDetail(detail.id, it) }
                    }
                }
            }
            detailEpisodes(
                detail = detail,
                episodePosition = state.episodePosition,
                newAfter = following?.baseline,
                tablet = tablet,
                range = range,
                reverseOrder = reverseOrder,
                downloadedEpisodeIds = downloadedEpisodeIds,
                activeDownloadCount = activeDownloadCount,
                onRange = { range = it },
                onToggleSort = {
                    reverseOrder = !reverseOrder
                    range = -1
                },
                onPlay = model::playEpisode,
                onDownload = { downloadPickerOpen = true },
            )
        }
    }
    val infoPane: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize().background(Canvas)) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (wide) Modifier else Modifier.testTag(rootTag)),
                state = infoList,
                contentPadding = PaddingValues(bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item(key = "hero") {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        // Ambient blurred backdrop running edge-to-edge under the transparent status bar
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(backdropHeight)
                                .clip(RoundedCornerShape(0.dp)),
                        ) {
                            val blurModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = 1.24f
                                        scaleY = 1.24f
                                    }
                                    .blur(28.dp)
                            } else {
                                Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = 1.18f
                                        scaleY = 1.18f
                                        alpha = 0.55f
                                    }
                            }
                            if (coverUrl.isNotBlank()) {
                                AsyncImage(
                                    model = ImageRequest.Builder(LocalContext.current).data(coverUrl).crossfade(true).build(),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = blurModifier,
                                )
                            } else {
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .background(Brush.verticalGradient(listOf(palette.accentSurfaceStart, Canvas))),
                                )
                            }
                            Box(Modifier.fillMaxSize().background(detailBackdrop(Canvas, fadeStart)))
                        }

                        // Foreground A1 Hero: Left uncut vertical poster + Right title, single-line meta & 2+1 stats bento
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = if (wide) 56.dp else 16.dp, top = posterTop, bottom = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            val posterShape = RoundedCornerShape(14.dp)
                            Box(
                                modifier = Modifier
                                    .width(posterWidth)
                                    .aspectRatio(posterRatio)
                                    .shadow(
                                        elevation = 16.dp,
                                        shape = posterShape,
                                        ambientColor = Color.Black.copy(alpha = 0.42f),
                                        spotColor = Color.Black.copy(alpha = 0.42f),
                                    )
                                    .clip(posterShape)
                                    .background(Color(0xFF1C1715))
                                    .border(1.dp, Color.White.copy(alpha = 0.24f), posterShape)
                                    .testTag("detail_poster")
                                    .clickable(enabled = coverUrl.isNotBlank()) { posterPreviewOpen = true },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (coverUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(LocalContext.current).data(coverUrl).crossfade(true).build(),
                                        contentDescription = "$title 完整海报",
                                        contentScale = ContentScale.Fit,
                                        onSuccess = { result ->
                                            val w = result.painter.intrinsicSize.width
                                            val h = result.painter.intrinsicSize.height
                                            if (w > 0f && h > 0f && w.isFinite() && h.isFinite()) {
                                                posterRatio = (w / h).coerceIn(0.62f, 0.85f)
                                            }
                                        },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    Surface(
                                        shape = CircleShape,
                                        color = Color.Black.copy(alpha = 0.54f),
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(6.dp),
                                    ) {
                                        Text(
                                            text = "看原图",
                                            color = Color.White.copy(alpha = 0.92f),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                        )
                                    }
                                } else {
                                    Cover("", title, Modifier.fillMaxSize())
                                }
                            }

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = posterHeight),
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().onSizeChanged {
                                        titleBlockHeight = with(density) { it.height.toDp() }
                                    },
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    DetailTitle(title)
                                    val captionColor = Color.White.copy(alpha = .85f)
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = when {
                                                detail?.serializing == true -> detail.episodeCountLabel()
                                                totalEpisodes > 0 -> "全 $totalEpisodes 集"
                                                state.loadingDetail -> "正在读取剧集"
                                                else -> "短剧详情"
                                            },
                                            color = captionColor,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                        )
                                        if (episodeLabel != null && detail?.serializing != true) {
                                            Text("·", color = captionColor, fontSize = 12.sp)
                                            Text(
                                                text = "看至第 $episodeLabel 集",
                                                color = palette.highlightOnDark,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }

                                if (detail?.id == card.id) {
                                    SeriesReviewStats(
                                        detail = detail,
                                        reviewCount = state.reviewCount,
                                        onReviews = { reviewsOpen = true },
                                        modifier = Modifier.padding(top = 10.dp),
                                    )
                                } else if (state.loadingDetail) {
                                    DetailHeroStatsSkeleton(Modifier.padding(top = 10.dp))
                                }
                            }
                        }

                        // Back and share scroll away with the hero backdrop.
                        IconButton(
                            onClick = model::closeDetail,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .statusBarsPadding()
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .size(40.dp)
                                .then(
                                    if (wide) Modifier else Modifier
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.36f))
                                )
                                .testTag("detail_back"),
                        ) {
                            Icon(AppIcons.ArrowBack, contentDescription = "返回", tint = Color.White)
                        }

                        DetailShareButton(
                            title = title,
                            seriesId = card.id,
                            model = model,
                            modifier = Modifier.align(Alignment.TopEnd),
                        )
                    }
                }

                // 2. Primary Action Row cleanly below the Hero
                item(key = "title_and_actions") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                    ) {
                        DetailActions(card, detail, favorite, episodeLabel, state.loadingDetail, model, accountModel)
                        if (state.followingReady && detail != null && (detail.serializing == true || following != null)) {
                            val status = when (detail.serializing) {
                                true -> listOf("连载中", detail.updateFrequency.ifBlank { detail.statusText })
                                    .filter { it.isNotBlank() }.joinToString(" · ")
                                false -> "已完结"
                                null -> "我的追更"
                            }
                            Row(
                                Modifier.fillMaxWidth().padding(top = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(status, color = Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                FollowSeriesButton(detail, following != null) { model.toggleFollowing(detail) }
                            }
                        }
                    }
                }

                if (detail == null && state.loadingDetail) {
                    if (card.summary.isNotBlank()) {
                        item(key = "summary_preview") {
                            DetailSummary(
                                card.summary, summaryExpanded, { summaryExpanded = !summaryExpanded },
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }
                    item(key = "detail_skeleton") {
                        DetailInfoSkeleton(
                            showEpisodes = !wide,
                            includeSummaryLines = card.summary.isBlank(),
                        )
                    }
                } else if (!wide) {
                    detailLoadState(state, model)
                }

                if (detail != null) {
                    if (detail.summary.isNotBlank()) {
                        item(key = "summary") {
                            DetailSummary(
                                detail.summary, summaryExpanded, { summaryExpanded = !summaryExpanded },
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }

                    if (detail.hasBookHint && (state.relatedError != null || !state.relatedLoaded ||
                            state.related.isNotEmpty() || state.relatedBook != null)) {
                        item(key = "related") {
                            RelatedWorksSection(state, model, accountModel, horizontalPadding = 16)
                        }
                    }

                    if (detail.cast.isNotEmpty()) {
                        item(key = "cast") {
                            CreatorsSection(
                                cast = detail.cast,
                                horizontalPadding = 16,
                                expandedCreatorId = expandedCreatorId,
                                producerWorks = producerWorks,
                                producerLoadingId = producerLoadingId,
                                producerErrorId = producerErrorId,
                                onCreatorClick = { member ->
                                    val expandable = when {
                                        member.isProducer -> member.hasRedId || member.intro.isNotBlank()
                                        else -> member.intro.isNotBlank()
                                    }
                                    if (expandable) {
                                        expandedCreatorId = if (expandedCreatorId == member.id) null else member.id
                                    }
                                },
                                onRetryProducer = { producerReload++ },
                                onOpenWork = { work ->
                                    expandedCreatorId = null
                                    model.openDrama(work)
                                },
                            )
                        }
                    }

                    if (!wide) episodes()
                }
            }

            // Keep light status-bar icons while the blurred backdrop or landscape poster lightbox is behind the bar.
            DetailStatusBar(infoList, backdropHeight - 48.dp, forceUnderBar = wide && posterPreviewOpen)
        }
    }

    if (wide) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Canvas).testTag(rootTag)) {
            val leftWidth = twoPaneDetailLeftWidth(maxWidth)
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.width(leftWidth).fillMaxHeight()) { infoPane() }
                Box(Modifier.width(1.dp).fillMaxHeight().background(Muted.copy(alpha = .16f)))
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    state = wideEpisodeList,
                    contentPadding = PaddingValues(top = statusTop + 10.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    detailLoadState(state, model)
                    if (detail == null && state.loadingDetail) {
                        item(key = "detail_episodes_skeleton") { DetailEpisodesSkeleton() }
                    }
                    episodes()
                }
            }
        }
    } else {
        infoPane()
    }

    if (detail != null && detail.id == card.id) {
        SeriesReviewsOverlay(
            seriesId = detail.id, seriesTitle = title, landscape = wide, visible = reviewsOpen && pageActive,
            initialPage = state.reviewFirstPage, onDismiss = { reviewsOpen = false },
            landscapePanelWidth = if (wide) {
                (pageWidth - twoPaneDetailLeftWidth(pageWidth) - 1.dp).coerceAtLeast(0.dp)
            } else null,
            pageLoader = { offset -> model.loadSeriesReviews(card.id, offset) },
        )
        if (downloadPickerOpen && pageActive && detail.episodes.isNotEmpty()) {
            val downloadDetail = if (detail.cover == coverUrl) detail else detail.copy(cover = coverUrl)
            DownloadEpisodePicker(
                detail = downloadDetail,
                quality = state.playbackQuality,
                manager = model.downloadManager,
                currentEpisodeIndex = state.episodePosition.coerceAtLeast(0),
                onOpenManager = {
                    downloadPickerOpen = false
                    model.closeDetail()
                    model.openDownloadManager()
                },
                onDismiss = { downloadPickerOpen = false },
            )
        }
    }

    if (posterPreviewOpen && coverUrl.isNotBlank()) {
        DetailPosterLightbox(
            url = coverUrl,
            title = title,
            wide = wide,
            onDismiss = { posterPreviewOpen = false },
        )
    }
}

@Composable
private fun DetailShareButton(
    title: String,
    seriesId: String,
    model: HongguoViewModel,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sharing by remember(seriesId) { mutableStateOf(false) }
    IconButton(
        onClick = {
            if (sharing) return@IconButton
            sharing = true
            scope.launch {
                try {
                    shareDrama(context, title, model.shareUrl(seriesId))
                } finally {
                    sharing = false
                }
            }
        },
        modifier = modifier
            .statusBarsPadding()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .size(40.dp)
            .testTag("detail_share"),
    ) {
        Icon(AppIcons.Share, contentDescription = "分享", tint = Color.White)
    }
}

private fun LazyListScope.detailLoadState(state: HongguoUiState, model: HongguoViewModel) {
    state.detailError?.let { error ->
        item(key = "error") {
            Box(Modifier.padding(horizontal = 16.dp)) { FailurePanel(error, model::retryDetails) }
        }
    }
}

@Composable
private fun rememberSkeletonPulse(label: String): Float {
    val transition = rememberInfiniteTransition(label = label)
    val pulse by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(850), RepeatMode.Reverse),
        label = "${label}_alpha",
    )
    return pulse
}

@Composable
private fun DetailHeroStatsSkeleton(modifier: Modifier = Modifier) {
    val pulse = rememberSkeletonPulse("detail_hero_stats")
    val block = Color.White.copy(alpha = 0.16f)
    Column(
        modifier.fillMaxWidth().graphicsLayer { alpha = pulse },
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            repeat(2) {
                Box(Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(12.dp)).background(block))
            }
        }
        Box(Modifier.fillMaxWidth().height(36.dp).clip(RoundedCornerShape(12.dp)).background(block))
    }
}

@Composable
private fun EpisodeGridSkeleton(block: Color, rows: Int, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.width(52.dp).height(17.dp).clip(RoundedCornerShape(6.dp)).background(block))
            Spacer(Modifier.weight(1f))
            Box(Modifier.width(76.dp).height(26.dp).clip(CircleShape).background(block))
        }
        repeat(rows) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(6) {
                    Box(Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(10.dp)).background(block))
                }
            }
        }
    }
}

@Composable
private fun DetailInfoSkeleton(showEpisodes: Boolean, includeSummaryLines: Boolean, modifier: Modifier = Modifier) {
    val pulse = rememberSkeletonPulse("detail_info")
    val block = Muted.copy(alpha = 0.18f)
    Column(
        modifier.fillMaxWidth().graphicsLayer { alpha = pulse },
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (includeSummaryLines) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.width(52.dp).height(16.dp).clip(RoundedCornerShape(6.dp)).background(block))
                Box(Modifier.fillMaxWidth().height(11.dp).clip(RoundedCornerShape(5.dp)).background(block))
                Box(Modifier.fillMaxWidth(.86f).height(11.dp).clip(RoundedCornerShape(5.dp)).background(block))
                Box(Modifier.fillMaxWidth(.58f).height(11.dp).clip(RoundedCornerShape(5.dp)).background(block))
            }
        }
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.width(64.dp).height(16.dp).clip(RoundedCornerShape(6.dp)).background(block))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                repeat(4) {
                    Column(
                        Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(Modifier.size(52.dp).clip(CircleShape).background(block))
                        Box(Modifier.width(42.dp).height(10.dp).clip(RoundedCornerShape(5.dp)).background(block))
                        Box(Modifier.width(28.dp).height(8.dp).clip(RoundedCornerShape(4.dp)).background(block))
                    }
                }
            }
        }
        if (showEpisodes) {
            EpisodeGridSkeleton(block, rows = 3, modifier = Modifier.padding(horizontal = 16.dp))
        }
    }
}

@Composable
private fun DetailEpisodesSkeleton() {
    val pulse = rememberSkeletonPulse("detail_episodes")
    val block = Muted.copy(alpha = 0.18f)
    EpisodeGridSkeleton(
        block = block,
        rows = 4,
        modifier = Modifier.padding(horizontal = 16.dp).graphicsLayer { alpha = pulse },
    )
}

@Composable
private fun DetailActions(
    card: DramaCard,
    detail: DramaDetail?,
    favorite: Boolean,
    episodeLabel: Int?,
    loading: Boolean,
    model: HongguoViewModel,
    accountModel: AccountViewModel,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = model::openPlayer,
            enabled = detail != null && detail.episodes.isNotEmpty(),
            colors = ButtonDefaults.buttonColors(containerColor = Orange, contentColor = OnOrange),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("open_player"),
        ) {
            Icon(AppIcons.PlayFilled, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = when {
                    episodeLabel != null -> "立即播放 第 $episodeLabel 集"
                    detail != null -> "暂无可播放剧集"
                    loading -> "正在读取选集…"
                    else -> "暂时无法播放"
                },
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        val accountState by accountModel.state.collectAsStateWithLifecycle()
        val busy = card.id in accountState.favoriteBusyIds
        val uncertain = card.id in accountState.favoriteUncertainIds
        val favoriteLabel = when {
            busy -> "正在同步收藏"
            uncertain -> "核对收藏状态"
            favorite -> "取消收藏"
            else -> "加入收藏"
        }
        // Single Unified Favorite Button
        Surface(
            onClick = { model.toggleFavorite(card) },
            enabled = !busy,
            shape = RoundedCornerShape(14.dp),
            color = if (favorite) SoftOrange else CardSurface,
            border = BorderStroke(1.dp, if (favorite) AccentBorder else Line),
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("favorite_toggle")
                .semantics { contentDescription = favoriteLabel },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = AccentInk)
                } else {
                    Icon(
                        imageVector = if (favorite) AppIcons.StarFilled else AppIcons.Star,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = if (favorite) AccentInk else Ink,
                    )
                }
                Text(
                    text = if (uncertain) "核对" else if (favorite) "已收藏" else "收藏",
                    color = if (favorite) AccentInk else Ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
    }
}

/** 简介：三行折叠，超过 68 字给「展开 / 收起」。 */
@Composable
private fun DetailSummary(
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("简介", color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            if (summary.length > 68) {
                Text(
                    text = if (expanded) "收起" else "展开",
                    color = AccentInk,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onToggle)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                        .testTag("detail_summary_toggle"),
                )
            }
        }
        Text(
            text = summary,
            color = Muted,
            fontSize = 14.sp,
            lineHeight = 22.sp,
            maxLines = if (expanded) Int.MAX_VALUE else 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 选集：范围 Tab、正序 / 倒序与网格。只按设备判断：手机每段 30 集、每行 6 集；
 * 平板每段 100 集、每行 10 集，不随横竖屏变化。
 */
private fun LazyListScope.detailEpisodes(
    detail: DramaDetail,
    episodePosition: Int,
    newAfter: Int?,
    tablet: Boolean,
    range: Int,
    reverseOrder: Boolean,
    downloadedEpisodeIds: Set<String>,
    activeDownloadCount: Int,
    onRange: (Int) -> Unit,
    onToggleSort: () -> Unit,
    onPlay: (Int) -> Unit,
    onDownload: () -> Unit,
) {
    if (detail.episodes.isEmpty()) return
    val rangeSize = if (tablet) 100 else 30
    val rowSize = if (tablet) 10 else 6
    val orderedIndices = if (reverseOrder) detail.episodes.indices.reversed() else detail.episodes.indices.toList()
    val ranges = orderedIndices.chunked(rangeSize)
    val currentRange = if (range in ranges.indices) range
    else ranges.indexOfFirst { episodePosition in it }.coerceAtLeast(0)

    item(key = "episode_header") {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("选集", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (ranges.size > 1) {
                    ranges.forEachIndexed { i, indices ->
                        val selected = i == currentRange
                        Text(
                            text = "${detail.episodes[indices.first()].index}-${detail.episodes[indices.last()].index}",
                            color = if (selected) AccentInk else Muted,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier
                                .quietSelectable(selected) { onRange(i) }
                                .heightIn(min = 36.dp)
                                .wrapContentHeight()
                                .testTag("episode_range_$i"),
                        )
                    }
                }
            }
            if (detail.episodes.size > 1) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onToggleSort)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("detail_episode_sort"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(AppIcons.SwapVert, null, Modifier.size(14.dp), tint = Muted)
                    Text(if (reverseOrder) "倒序" else "正序", color = Muted, fontSize = 12.sp)
                }
            }
            val downloadLabel = when {
                activeDownloadCount > 0 -> "缓存中"
                downloadedEpisodeIds.isNotEmpty() -> "已下${downloadedEpisodeIds.size}"
                else -> "下载"
            }
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(SoftOrange)
                    .clickable(onClick = onDownload)
                    .padding(horizontal = 10.dp, vertical = 5.dp)
                    .testTag("detail_download"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(AppIcons.Download, null, Modifier.size(14.dp), tint = AccentInk)
                Text(downloadLabel, color = AccentInk, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }

    val activeIndices = ranges.getOrElse(currentRange) { emptyList() }
    items(activeIndices.chunked(rowSize), key = { "ep_row_${it.first()}_$reverseOrder" }) { row ->
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            row.forEach { index ->
                val selected = episodePosition == index
                val cached = detail.episodes[index].id in downloadedEpisodeIds
                val newEpisode = newAfter != null && detail.episodes[index].index > newAfter
                Surface(
                    onClick = { onPlay(index) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) Orange else Cream,
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp).testTag("episode_$index")
                        .semantics { if (newEpisode) stateDescription = if (cached) "新集，已缓存" else "新集" },
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "${detail.episodes[index].index}",
                            color = if (selected) OnOrange else Ink,
                            fontSize = 14.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.padding(vertical = 10.dp),
                        )
                        if (newEpisode) {
                            Box(Modifier.align(Alignment.TopStart).padding(4.dp).size(6.dp)
                                .clip(CircleShape).background(if (selected) OnOrange else Orange))
                        }
                        if (cached) {
                            Box(
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) OnOrange else StatusOk)
                            )
                        }
                    }
                }
            }
            repeat(rowSize - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun DetailPosterLightbox(url: String, title: String, wide: Boolean, onDismiss: () -> Unit) {
    // 旋转时按横竖屏重建 Dialog，否则 window 的 decorFitsSystemWindows 不会跟着变。
    key(wide) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                // 横屏让遮罩铺到状态栏区域；竖屏保持原来的窗口内边距。
                decorFitsSystemWindows = !wide,
            ),
        ) {
            if (wide) {
                // 横屏：不透明原图铺满、0.36 透黑底和状态栏压图一致，点任意位置关闭。
                val view = LocalView.current
                LaunchedEffect(Unit) {
                    (view.parent as? DialogWindowProvider)?.window?.setDimAmount(0f)
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.36f))
                        .clickable(onClick = onDismiss)
                        .testTag("detail_poster_lightbox"),
                    contentAlignment = Alignment.Center,
                ) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current).data(url).crossfade(true).build(),
                        contentDescription = "$title 原图海报",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.92f))
                        .clickable(onClick = onDismiss)
                        .testTag("detail_poster_lightbox"),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current).data(url).crossfade(true).build(),
                            contentDescription = "$title 原图海报",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .clip(RoundedCornerShape(16.dp)),
                        )
                        Text(
                            text = "完整海报 · 点击任意位置关闭",
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 12.sp,
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .statusBarsPadding()
                            .padding(16.dp)
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f)),
                    ) {
                        Icon(AppIcons.Close, contentDescription = "关闭原图", tint = Color.White)
                    }
                }
            }
        }
    }
}
/** 创作者: 出品方排在最前；出品方作品与主演简介互斥展开，作品横条与相关作品保持同样式。 */
@Composable
internal fun CreatorsSection(
    cast: List<CastMember>,
    horizontalPadding: Int,
    expandedCreatorId: String?,
    producerWorks: Map<String, List<DramaCard>>,
    producerLoadingId: String?,
    producerErrorId: String?,
    onCreatorClick: (CastMember) -> Unit,
    onRetryProducer: (CastMember) -> Unit,
    onOpenWork: (DramaCard) -> Unit,
) {
    val ordered = remember(cast) {
        val (producers, others) = cast.partition { it.isProducer }
        producers + others
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "创作者",
            modifier = Modifier.padding(horizontal = horizontalPadding.dp),
            color = Ink,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
        )
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = horizontalPadding.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(ordered, key = { it.id }) { member ->
                val producer = member.isProducer
                val canOpenWorks = producer && member.hasRedId
                val clickable = if (producer) canOpenWorks || member.intro.isNotBlank() else member.intro.isNotBlank()
                val selectedCreator = clickable && expandedCreatorId == member.id
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .width(72.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = clickable) { onCreatorClick(member) }
                        .testTag("creator_${member.id}"),
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(Cream)
                            .border(
                                width = if (selectedCreator) 2.dp else 1.dp,
                                color = if (selectedCreator) AccentInk else Line,
                                shape = CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (member.avatar.isNotBlank()) {
                            AsyncImage(
                                model = ImageRequest.Builder(LocalContext.current).data(member.avatar).crossfade(true).build(),
                                contentDescription = member.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().clip(CircleShape),
                            )
                        } else {
                            Text(member.name.take(1), color = Ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Text(
                        text = member.name,
                        color = Ink,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = member.role.ifBlank { if (producer) "出品方" else "演员" },
                        color = Muted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        val expandedProducer = ordered.firstOrNull { it.isProducer && it.hasRedId && it.id == expandedCreatorId }
        if (expandedProducer != null) {
            val userId = expandedProducer.userId.trim()
            val loading = producerLoadingId == userId
            val failed = producerErrorId == userId
            val works = producerWorks[userId].orEmpty()
            when {
                loading -> Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPadding.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = AccentInk)
                    Text("正在读取作品…", color = Muted, fontSize = 12.sp)
                }
                failed -> Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPadding.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("作品加载失败", color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { onRetryProducer(expandedProducer) }) {
                        Text("重试", color = AccentInk, fontSize = 12.sp)
                    }
                }
                works.isEmpty() -> Text(
                    text = "未找到相关作品",
                    modifier = Modifier.padding(horizontal = horizontalPadding.dp),
                    color = Muted,
                    fontSize = 12.sp,
                )
                else -> LazyRow(
                    modifier = Modifier.fillMaxWidth().testTag("creator_works"),
                    contentPadding = PaddingValues(horizontal = horizontalPadding.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(works, key = { it.id }) { work ->
                        CreatorWorkCard(work) { onOpenWork(work) }
                    }
                }
            }
        }
        val selectedIntro = ordered.firstOrNull {
            it.id == expandedCreatorId && it.intro.isNotBlank() && !(it.isProducer && it.hasRedId)
        }
        if (selectedIntro != null) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = CardSurface,
                border = BorderStroke(1.dp, Line),
                modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPadding.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(selectedIntro.name, color = AccentInk, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text(selectedIntro.intro, color = Muted, fontSize = 12.sp, lineHeight = 19.sp)
                }
            }
        }
    }
}

@Composable
private fun CreatorWorkCard(card: DramaCard, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(104.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .testTag("creator_work_${card.id}"),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(DramaPosterRatio)
                .clip(RoundedCornerShape(12.dp)),
        ) {
            Cover(card.cover, card.title, Modifier.fillMaxSize())
        }
        Text(
            text = card.title,
            color = Ink,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (card.episodeCount > 0) {
            Text(
                text = "全 ${card.episodeCount} 集",
                color = Muted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
