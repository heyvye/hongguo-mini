// SPDX-License-Identifier: GPL-3.0-only
package com.heyvye.hgmini.comments

internal data class EpisodeComment(
    val id: String,
    val author: String,
    val avatarUrl: String?,
    val text: String,
    val createdAtMillis: Long?,
    val likes: Int,
)

internal data class EpisodeCommentPage(val comments: List<EpisodeComment>, val nextCursor: String?)

internal class EpisodeCommentSendUnconfirmedException :
    IllegalStateException("发送结果尚未确认，请刷新评论核对，避免重复发送。")

internal object EpisodeCommentProtocol {
    const val MAX_TEXT_LENGTH = 200
}
