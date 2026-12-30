package com.heyvye.hgmini.account.protocol

import com.heyvye.hgmini.DramaCard

internal data class RelatedWorkGroup(
    val work: RelatedWork,
    val seasonCount: Int,
)

/** Group related works by official album id; entries without one stay on their own series id. */
internal fun groupRelatedWorks(
    rows: List<RelatedWork>,
    currentSeriesId: String,
    currentAlbumId: String,
): List<RelatedWorkGroup> {
    class Group(var best: RelatedWork, var bestSeason: Int, var count: Int) {
        val ids = mutableSetOf(best.series.id)
    }

    val groups = LinkedHashMap<String, Group>()
    for (row in rows) {
        val id = row.series.id
        if (id.isBlank() || row.series.title.isBlank()) continue
        val key = row.albumId.ifBlank { id }
        if (currentAlbumId.isNotBlank() && key == currentAlbumId) continue
        val season = row.seasonNumber.takeIf { it > 0 } ?: 1
        val group = groups[key]
        if (group == null) {
            groups[key] = Group(row, season, 1)
        } else {
            group.ids += id
            group.count++
            if (season < group.bestSeason) {
                group.best = row
                group.bestSeason = season
            }
        }
    }
    return groups.values
        .filter { currentSeriesId.isBlank() || currentSeriesId !in it.ids }
        .sortedByDescending { it.count }
        .map { group ->
            val source = group.best
            val display = if (group.count > 1) {
                val title = SeasonTitle.stripSeasonSuffix(source.series.title)
                if (title != source.series.title) source.copy(series = source.series.copy(title = title)) else source
            } else source
            RelatedWorkGroup(display, group.count)
        }
}

/** Group producer works across seasons using the same title regex as the TV host. */
internal fun groupProducerWorks(works: List<DramaCard>): List<DramaCard> {
    class Group(var best: DramaCard, var bestSeason: Int, var count: Int)

    val groups = LinkedHashMap<String, Group>()
    for (card in works) {
        if (card.id.isBlank()) continue
        val key = SeasonTitle.groupKey(card.title).ifEmpty { card.title }
        val season = SeasonTitle.seasonNumber(card.title).takeIf { it > 0 } ?: 1
        val group = groups[key]
        if (group == null) {
            groups[key] = Group(card, season, 1)
        } else {
            group.count++
            if (season < group.bestSeason) {
                group.best = card
                group.bestSeason = season
            }
        }
    }
    return groups.map { (key, group) ->
        val source = group.best
        if (group.count > 1 && key.isNotBlank() && key != source.title) source.copy(title = key) else source
    }
}
