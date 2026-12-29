// SPDX-License-Identifier: GPL-3.0-only
package com.heyvye.hgmini

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Checks a pending local reservation against the core-backed episode catalogue. */
internal class ReservationLookup(
    private val details: suspend (List<DramaCard>) -> Map<String, DramaDetail>,
) {
    constructor(repository: DramaRepository) : this(repository::freshDetailsBatch)

    suspend fun check(item: LocalReservation): LocalReservation {
        if (item.online || !ID.matches(item.card.id)) return item
        val catalogue = details(listOf(item.card))
        currentCoroutineContext().ensureActive()
        val detail = catalogue[item.card.id]?.takeIf { it.id == item.card.id } ?: return item
        val episodes = detail.episodes.filter {
            it.index > 0 && ID.matches(it.id) && it.title.trim() !in PREVIEW_LABELS
        }
        val first = episodes.minByOrNull { it.index } ?: return item
        return item.copy(
            online = true,
            card = item.card.copy(
                title = detail.title.takeUnless { it.isBlank() || it == item.card.id } ?: item.card.title,
                cover = detail.cover.ifBlank { item.card.cover },
                summary = detail.summary.ifBlank { item.card.summary },
                episodeCount = episodes.maxOf { it.index },
                firstEpisodeVid = first.id,
            ),
        )
    }

    private companion object {
        val ID = Regex("[1-9][0-9]{0,29}")
        val PREVIEW_LABELS = setOf("预告", "预告片")
    }
}
