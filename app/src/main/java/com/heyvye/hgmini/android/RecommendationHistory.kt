package com.heyvye.hgmini

import com.heyvye.hgmini.account.protocol.GuessCheckpoint
import com.heyvye.hgmini.util.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** Bounded recent recommendation IDs and home-card snapshot cache per hashed owner. */
internal class RecommendationHistory(
    private val directory: File,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private data class Record(val ids: List<String>, val updatedAt: Long, val checkpoint: GuessCheckpoint?)
    private data class HomeCacheRecord(val cards: List<DramaCard>, val updatedAt: Long)
    private data class FeedOwnerState(
        val cooldown: MutableMap<String, Long> = linkedMapOf(),
        val recent: MutableMap<String, Long> = linkedMapOf(),
    )
    private val file = File(directory, "recommendations-v1.json")
    private val homeCacheFile = File(directory, "home-cache-v1.json")
    private val feedStateFile = File(directory, "feed-state-v1.json")
    private var records: MutableMap<String, Record>? = null
    private var homeCache: MutableMap<String, HomeCacheRecord>? = null
    private var feedStates: MutableMap<String, FeedOwnerState>? = null
    private var writable = true
    private var homeCacheWritable = true
    private var feedStateWritable = true

    /** Persisted watched/skipped cooldown: id -> expiry epoch ms, newest first. */
    @Synchronized fun feedCooldown(owner: String): Map<String, Long> {
        val state = loadFeedStates()[key(owner)] ?: return emptyMap()
        val time = now()
        return state.cooldown.entries
            .filter { it.value > time }
            .sortedByDescending { it.value }
            .take(FEED_SEEN_MAX)
            .associateTo(linkedMapOf()) { it.key to it.value }
    }

    /** Persisted recent plays: newest first, valid for 2 hours. */
    @Synchronized fun feedRecent(owner: String): List<String> {
        val state = loadFeedStates()[key(owner)] ?: return emptyList()
        val time = now()
        return state.recent.entries
            .filter { it.value > time }
            .sortedByDescending { it.value }
            .take(FEED_RECENT_MAX)
            .map { it.key }
    }

    @Synchronized fun markFeedSeen(owner: String, id: String, skipped: Boolean) {
        if (id.isBlank() || !id.matches(NUMERIC_ID)) return
        val current = loadFeedStates()
        val state = current.getOrPut(key(owner)) { FeedOwnerState() }
        val time = now()
        val expiry = time + if (skipped) FEED_SKIP_MS else FEED_SEEN_MS
        state.cooldown[id] = maxOf(state.cooldown[id] ?: 0L, expiry)
        pruneFeedOwner(state, time)
        saveFeedStates(current)
    }

    @Synchronized fun markFeedRecent(owner: String, id: String) {
        if (id.isBlank() || !id.matches(NUMERIC_ID)) return
        val current = loadFeedStates()
        val state = current.getOrPut(key(owner)) { FeedOwnerState() }
        val time = now()
        state.recent[id] = maxOf(state.recent[id] ?: 0L, time + FEED_RECENT_MS)
        pruneFeedOwner(state, time)
        saveFeedStates(current)
    }

    @Synchronized fun recent(owner: String): List<String> = load()[key(owner)]?.ids.orEmpty()

    @Synchronized fun recentCheckpoint(owner: String): GuessCheckpoint? {
        val record = load()[key(owner)] ?: return null
        val time = now()
        return record.checkpoint?.takeIf { record.updatedAt in 1..time && time - record.updatedAt < CHECKPOINT_TTL_MS }
    }

    @Synchronized fun remember(owner: String, ids: List<String>, checkpoint: GuessCheckpoint? = null) {
        val current = load()
        val ownerKey = key(owner)
        current[ownerKey] = Record(normalized(current[ownerKey]?.ids.orEmpty() + ids), now(), checkpoint?.validated())
        val keep = current.entries.sortedByDescending { it.value.updatedAt }.take(8).map { it.key }.toSet()
        current.keys.retainAll(keep)
        if (!writable) return
        var temporary: File? = null
        try {
            check(directory.isDirectory || directory.mkdirs())
            temporary = File.createTempFile("recommendations-", ".tmp", directory)
            temporary.writeText(Json.stringify(current.mapValues { (_, row) ->
                buildMap {
                    put("ids", row.ids)
                    put("updated_at", row.updatedAt)
                    row.checkpoint?.let { put("checkpoint", it.toJson()) }
                }
            }))
            Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: Exception) { } finally { temporary?.delete() }
    }

    @Synchronized fun recentHomeCards(owner: String): List<DramaCard> {
        val record = loadHomeCache()[key(owner)] ?: return emptyList()
        val time = now()
        return if (record.updatedAt in 1..time && time - record.updatedAt < HOME_CACHE_TTL_MS) record.cards else emptyList()
    }

    @Synchronized fun rememberHomeCards(owner: String, cards: List<DramaCard>) {
        val cleaned = cards.asSequence()
            .filter { it.id.matches(NUMERIC_ID) && it.title.isNotBlank() }
            .distinctBy { it.id }.take(HOME_CACHE_LIMIT).toList()
        if (cleaned.isEmpty()) return
        val current = loadHomeCache()
        val ownerKey = key(owner)
        current[ownerKey] = HomeCacheRecord(cleaned, now())
        val keep = current.entries.sortedByDescending { it.value.updatedAt }.take(8).map { it.key }.toSet()
        current.keys.retainAll(keep)
        if (!homeCacheWritable) return
        var temporary: File? = null
        try {
            check(directory.isDirectory || directory.mkdirs())
            temporary = File.createTempFile("home-cache-", ".tmp", directory)
            temporary.writeText(Json.stringify(current.mapValues { (_, row) ->
                mapOf("updated_at" to row.updatedAt, "cards" to row.cards.map { listOf(it.id, it.title, it.cover, it.episodeCount, it.summary, it.firstEpisodeVid) })
            }))
            Files.move(temporary.toPath(), homeCacheFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: Exception) { } finally { temporary?.delete() }
    }

    private fun loadHomeCache(): MutableMap<String, HomeCacheRecord> {
        homeCache?.let { return it }
        val result = mutableMapOf<String, HomeCacheRecord>()
        try {
            if (homeCacheFile.isFile) {
                val root = Json.parseObject(homeCacheFile.readText())
                for ((ownerKey, value) in root) {
                    val map = Json.optObj(value) ?: continue
                    val cards = Json.optArr(map["cards"]).mapNotNull { raw ->
                        val arr = raw as? List<*> ?: return@mapNotNull null
                        val id = arr.getOrNull(0) as? String ?: return@mapNotNull null
                        val title = arr.getOrNull(1) as? String ?: return@mapNotNull null
                        DramaCard(id, title, arr.getOrNull(2) as? String ?: "", (arr.getOrNull(3) as? Number)?.toInt() ?: 0,
                            arr.getOrNull(4) as? String ?: "", arr.getOrNull(5) as? String ?: "")
                    }
                    result[ownerKey] = HomeCacheRecord(cards, Json.optLong(map["updated_at"], 0))
                }
            }
        } catch (_: Exception) { homeCacheWritable = false }
        return result.also { homeCache = it }
    }

    private fun pruneFeedOwner(state: FeedOwnerState, time: Long) {
        val cooldown = state.cooldown.entries
            .filter { it.value > time }
            .sortedByDescending { it.value }
            .take(FEED_SEEN_MAX)
        state.cooldown.clear()
        for ((id, expiry) in cooldown) state.cooldown[id] = expiry
        val recent = state.recent.entries
            .filter { it.value > time }
            .sortedByDescending { it.value }
            .take(FEED_RECENT_MAX)
        state.recent.clear()
        for ((id, expiry) in recent) state.recent[id] = expiry
    }

    private fun loadFeedStates(): MutableMap<String, FeedOwnerState> {
        feedStates?.let { return it }
        val result = linkedMapOf<String, FeedOwnerState>()
        try {
            if (feedStateFile.isFile) {
                val root = Json.parseObject(feedStateFile.readText())
                val time = now()
                for ((ownerKey, raw) in root) {
                    val map = Json.optObj(raw) ?: continue
                    val state = FeedOwnerState()
                    Json.optObj(map["cooldown"])?.forEach { (id, expiry) ->
                        if (id.isNotEmpty()) state.cooldown[id] = Json.optLong(expiry, 0)
                    }
                    Json.optObj(map["recent"])?.forEach { (id, expiry) ->
                        if (id.isNotEmpty()) state.recent[id] = Json.optLong(expiry, 0)
                    }
                    pruneFeedOwner(state, time)
                    result[ownerKey] = state
                }
            }
        } catch (_: Exception) { feedStateWritable = false }
        return result.also { feedStates = it }
    }

    private fun saveFeedStates(current: MutableMap<String, FeedOwnerState>) {
        if (!feedStateWritable) return
        val keep = current.entries
            .sortedByDescending { entry ->
                maxOf(entry.value.cooldown.values.maxOrNull() ?: 0L, entry.value.recent.values.maxOrNull() ?: 0L)
            }
            .take(8).map { it.key }.toSet()
        current.keys.retainAll(keep)
        var temporary: File? = null
        try {
            check(directory.isDirectory || directory.mkdirs())
            temporary = File.createTempFile("feed-state-", ".tmp", directory)
            temporary.writeText(Json.stringify(current.mapValues { (_, row) ->
                mapOf("cooldown" to row.cooldown, "recent" to row.recent)
            }))
            Files.move(temporary.toPath(), feedStateFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: Exception) { } finally { temporary?.delete() }
    }

    private fun load(): MutableMap<String, Record> {
        records?.let { return it }
        val result = mutableMapOf<String, Record>()
        try {
            if (file.isFile) {
                val root = Json.parseObject(file.readText())
                for ((ownerKey, value) in root) {
                    val map = Json.optObj(value) ?: continue
                    val ids = Json.optArr(map["ids"]).mapNotNull { it as? String }
                    val cp = Json.optObj(map["checkpoint"])?.let {
                        GuessCheckpoint(Json.optStr(it["session"], ""), Json.optInt(it["offset"], 0))
                    }
                    result[ownerKey] = Record(normalized(ids), Json.optLong(map["updated_at"], 0), cp)
                }
            }
        } catch (_: Exception) { writable = false }
        return result.also { records = it }
    }

    private fun key(owner: String) = MessageDigest.getInstance("SHA-256").digest(owner.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    companion object {
        private const val CHECKPOINT_TTL_MS = 10 * 60 * 1000L
        private const val HOME_CACHE_TTL_MS = 30 * 60 * 1000L
        private const val HOME_CACHE_LIMIT = 12
        private const val FEED_SEEN_MS = 24L * 3600_000L
        private const val FEED_SKIP_MS = 7L * 24L * 3600_000L
        private const val FEED_RECENT_MS = 2L * 3600_000L
        private const val FEED_SEEN_MAX = 250
        private const val FEED_RECENT_MAX = 30
        private val NUMERIC_ID = Regex("[0-9]{1,30}")

        fun normalized(ids: List<String>): List<String> = ids.asReversed().asSequence()
            .filter { it.matches(NUMERIC_ID) }.distinct().take(540).toList().asReversed()
    }
}
