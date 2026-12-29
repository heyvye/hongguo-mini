package com.heyvye.hgmini.account.protocol

/** Lightweight feed pagination models kept for UI compatibility; networking lives in lvguo-core. */
enum class GuessTab { RECOMMEND, LIVE_ACTION, COMIC }

data class GuessImpression(val groupId: String, val recommendInfo: String = "", val contentType: Int = 1, val showType: Int = 407)

data class GuessCard(
    val series: Series,
    val episodeCount: Int,
    val impression: GuessImpression? = null,
    val firstEpisodeVid: String = "",
    val filterInfo: String? = null,
)

data class GuessBatch(
    val cards: List<GuessCard>,
    val session: String = "",
    val restarted: Boolean = false,
    val more: Boolean = true,
    val exhausted: Boolean = false,
    val source: String = "",
)

class GuessCursor(val tab: GuessTab = GuessTab.RECOMMEND) {
    var session: String = ""
    var offset: Int = 0
    var filterIds: List<String> = emptyList()
    var cooledIds: List<String> = emptyList()
    var avoidIds: List<String> = emptyList()
    var pullRefresh: Boolean = false
    val pendingRecFilterInfo: MutableSet<String> = linkedSetOf()
    var recentImprGids: List<String> = emptyList()
    var continueSessionOnly: Boolean = false
    val hasProgress: Boolean get() = session.isNotEmpty() || offset > 0
    fun restartServer() { session = ""; offset = 0 }
}

data class GuessCheckpoint(val session: String = "", val offset: Int = 0) {
    fun toJson(): Map<String, Any?> = mapOf("session" to session, "offset" to offset)
    fun validated(): GuessCheckpoint? = this
}

data class GuessFlow(val cellId: String = "", val planId: String = "", val versionTag: String = "")

object GuessFeedClient {
    const val MAX_OFFSET = 1000
    fun checkpoint(cursor: GuessCursor): GuessCheckpoint? =
        if (cursor.session.isEmpty()) null else GuessCheckpoint(cursor.session, cursor.offset)
}
