package com.heyvye.hgmini

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.heyvye.hgmini.account.AccountViewModel
import com.heyvye.hgmini.account.protocol.RelatedWork
import com.heyvye.hgmini.account.protocol.RelatedWorks
import com.heyvye.hgmini.account.protocol.groupRelatedWorks
import java.util.Locale

internal fun RelatedWork.toCard() = DramaCard(series.id, series.title, series.cover, episodeCount, series.description)

/** 相关作品: collapsed by default, lazy-loads only on expansion, and lists only same-IP works. */
@Composable
internal fun RelatedWorksSection(
    state: HongguoUiState,
    model: HongguoViewModel,
    accountModel: AccountViewModel,
    horizontalPadding: Int = 0,
) {
    val detail = state.detail ?: return
    if (!detail.hasBookHint) return
    val relatedGroups = remember(state.related, detail.id, detail.relatedAlbumId) {
        groupRelatedWorks(
            state.related.filter { RelatedWorks.isSameIp(it) },
            detail.id,
            detail.relatedAlbumId,
        )
    }
    val hasContent = state.relatedError != null || !state.relatedLoaded || relatedGroups.isNotEmpty() || state.relatedBook != null
    if (!hasContent) return

    val cardId = state.selectedCard?.id ?: detail.id
    var expanded by rememberSaveable(cardId) { mutableStateOf(false) }
    var bookDialog by rememberSaveable(cardId) { mutableStateOf(false) }
    val account by accountModel.reservationState.collectAsStateWithLifecycle()
    val local by accountModel.localState.collectAsStateWithLifecycle()
    val owner = accountModel.ownerKey
    val session = accountModel.sessionKey
    val keyboard = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    val posterScrim = remember {
        Brush.verticalGradient(
            0f to Color.Transparent,
            0.45f to Color.Black.copy(alpha = 0.45f),
            1f to Color.Black.copy(alpha = 0.78f),
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(role = Role.Button) {
                    val next = !expanded
                    expanded = next
                    if (next) model.loadDetailRelated(detail.id)
                }
                .heightIn(min = 44.dp)
                .testTag("related_toggle"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "相关作品",
                color = Ink,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Text(if (expanded) "收起" else "展开", color = Muted, fontSize = 12.sp)
            Icon(
                imageVector = if (expanded) AppIcons.ExpandLess else AppIcons.ExpandMore,
                contentDescription = if (expanded) "收起相关作品" else "展开相关作品",
                tint = Muted,
                modifier = Modifier.size(20.dp),
            )
        }

        if (expanded) {
            when {
                state.relatedLoading -> Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPadding.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = AccentInk)
                    Text("正在读取相关作品…", color = Muted, fontSize = 13.sp)
                }
                state.relatedError != null && relatedGroups.isEmpty() && state.relatedBook == null -> Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPadding.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("相关作品加载失败", color = Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { model.loadDetailRelated(detail.id, force = true) }) {
                        Text("重试", color = AccentInk, fontSize = 13.sp)
                    }
                }
                state.relatedBook == null && relatedGroups.isEmpty() -> Text(
                    text = "暂无同IP剧集",
                    modifier = Modifier.padding(horizontal = horizontalPadding.dp),
                    color = Muted,
                    fontSize = 13.sp,
                )
                else -> {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth().testTag("related_works"),
                        contentPadding = PaddingValues(horizontal = horizontalPadding.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        state.relatedBook?.let { book ->
                            item(key = "related_book") {
                                BookRailCard(book) { bookDialog = true }
                            }
                        }
                        items(relatedGroups, key = { it.work.series.id }) { group ->
                            val work = group.work
                            val seasonCount = group.seasonCount
                            val reservedCard = account.reservationCard(work.series.id)
                            val action = account.reservationAction(work.series.id, reservedCard, session, owner, local.ready)
                            val reserved = action.reserved
                            var confirming by remember(state.selectedCard?.id, work.series.id, action) { mutableStateOf(false) }
                            val onReserve = { confirming = true }
                            if (work.upcoming && confirming) {
                                ReservationConfirmation(action, accountModel, work.series.title, work, "related_reserve_confirm") {
                                    confirming = false
                                }
                            }
                            // A D-pad should land only once per upcoming work, on its reservation button.
                            val cardClickable = !work.upcoming || (!keyboard && action.enabled && !reserved)

                            Column(
                                modifier = Modifier
                                    .width(104.dp)
                                    .then(if (work.upcoming) Modifier else Modifier.reservationFocus(RoundedCornerShape(12.dp)))
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        enabled = cardClickable,
                                    ) {
                                        if (work.upcoming) onReserve() else model.openDrama(work.toCard())
                                    }
                                    .testTag("related_${work.series.id}"),
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(DramaPosterRatio)
                                        .clip(RoundedCornerShape(12.dp)),
                                ) {
                                    Cover(work.series.cover, work.series.title, Modifier.fillMaxSize())

                                    // Season / relation badge anchored neatly inside the top-left of the poster.
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = Color(0xB814151A),
                                        border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.14f)),
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(6.dp),
                                    ) {
                                        Text(
                                            text = work.season.ifBlank { "同IP" },
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }

                                    // Integrated reservation capsule on upcoming posters so every card shares one clean baseline.
                                    if (work.upcoming) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .fillMaxWidth()
                                                .height(56.dp)
                                                .background(posterScrim),
                                        )
                                        val pillColor = when {
                                            reserved -> Color(0xCC1B1D24)
                                            !action.enabled -> Orange.copy(alpha = 0.78f)
                                            else -> Orange
                                        }
                                        val pillContentColor = if (reserved) Color.White.copy(alpha = 0.88f) else OnOrange
                                        val pillBorder = if (reserved) BorderStroke(0.75.dp, Color.White.copy(alpha = 0.18f)) else null
                                        Surface(
                                            onClick = onReserve,
                                            enabled = action.enabled,
                                            shape = CircleShape,
                                            color = pillColor,
                                            border = pillBorder,
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .fillMaxWidth()
                                                .padding(6.dp)
                                                .height(28.dp)
                                                .testTag("related_reserve_${work.series.id}")
                                                .reservationFocus(),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp),
                                                horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                if (!action.busy) {
                                                    Icon(
                                                        imageVector = if (reserved) AppIcons.Check else AppIcons.Bookmark,
                                                        contentDescription = null,
                                                        tint = pillContentColor,
                                                        modifier = Modifier.size(12.dp),
                                                    )
                                                }
                                                Text(
                                                    text = action.label,
                                                    color = pillContentColor,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                )
                                            }
                                        }
                                    }
                                }

                                Text(
                                    text = work.series.title,
                                    color = Ink,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (seasonCount > 1) {
                                    Text(
                                        text = "共 $seasonCount 季",
                                        color = Muted,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.testTag("related_seasons_${work.series.id}"),
                                    )
                                } else if (work.upcoming) {
                                    Text(
                                        text = action.sourceLabel?.let { "$it · " }.orEmpty() + work.releaseText.ifEmpty { "待上线" },
                                        color = AccentInk,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.testTag("related_release_${work.series.id}"),
                                    )
                                } else {
                                    Text(
                                        text = work.series.badge,
                                        color = Muted,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                    if (state.relatedError != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPadding.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("部分相关作品加载失败", color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            TextButton(onClick = { model.loadDetailRelated(detail.id, force = true) }) {
                                Text("重试", color = AccentInk, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    if (bookDialog) {
        state.relatedBook?.let { book -> BookInfoDialog(book) { bookDialog = false } }
    }
}

@Composable
private fun BookRailCard(book: BookInfo, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(104.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .testTag("related_book"),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(DramaPosterRatio)
                .clip(RoundedCornerShape(12.dp)),
        ) {
            Cover(book.cover, book.displayName, Modifier.fillMaxSize())
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color(0xB814151A),
                border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.14f)),
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
            ) {
                Text(
                    text = "原著",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        Text(
            text = book.displayName,
            color = Ink,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = book.author.ifBlank { "原著小说" },
            color = Muted,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun BookInfoDialog(book: BookInfo, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭", color = AccentInk) }
        },
        title = { Text("原著信息", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(book.displayName, color = Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                val meta = buildList {
                    if (book.author.isNotBlank()) add(book.author)
                    if (book.statusText.isNotBlank()) add(book.statusText)
                    if (book.chapterCount > 0) add("共 ${book.chapterCount} 章")
                    if (book.wordCount > 0) add(
                        if (book.wordCount >= 10_000) String.format(Locale.US, "%.1f 万字", book.wordCount / 10_000.0)
                        else "${book.wordCount} 字"
                    )
                    if (book.readCount > 0) add(
                        if (book.readCount >= 10_000) String.format(Locale.US, "%.1f 万阅读", book.readCount / 10_000.0)
                        else "${book.readCount} 阅读"
                    )
                    if (book.score.isNotBlank()) add("评分 ${book.score}")
                }.joinToString(" · ")
                if (meta.isNotBlank()) Text(meta, color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
                if (book.tags.isNotEmpty()) {
                    Text(book.tags.take(8).joinToString(" · "), color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
                }
                if (book.intro.isNotBlank()) {
                    Text(book.intro, color = Ink.copy(alpha = 0.84f), fontSize = 13.sp, lineHeight = 20.sp)
                }
            }
        },
    )
}
