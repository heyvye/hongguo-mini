// SPDX-License-Identifier: GPL-3.0-only
package com.heyvye.hgmini

data class ActorRankEntry(
    val id: String,
    val name: String,
    val avatar: String,
    val rank: Int,
    val heat: String,
    val description: String,
)

data class ActorRankCursor(val offset: Int, val sessionId: String)
data class ActorRankPage(val entries: List<ActorRankEntry>, val next: ActorRankCursor?)

enum class ActorRankBoard(val label: String, val selector: String) {
    DRAMA_STARS("剧星榜", "ranklist_series_actor"),
    STARLIGHT("星光榜", "ranklist_actor_fans"),
}
