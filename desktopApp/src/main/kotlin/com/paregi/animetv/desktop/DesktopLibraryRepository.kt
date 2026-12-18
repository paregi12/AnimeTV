package com.paregi.animetv.desktop

import com.paregi.animetv.domain.Anime
import com.paregi.animetv.domain.LibraryRepository
import com.paregi.animetv.domain.SourceCatalog
import com.paregi.animetv.domain.WatchProgress
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class DesktopLibraryRepository(
    private val namespace: DesktopProfileNamespace
) : LibraryRepository {
    private val store = DesktopPreferencesStore("library.properties")
    private val lock = Any()
    private val watchlistByProfile = HashMap<String, List<Anime>>()
    private val historyByProfile = HashMap<String, List<StoredHistoryRecord>>()

    private data class StoredHistoryRecord(
        val progress: WatchProgress,
        val sourceIndex: Int
    )

    override suspend fun loadWatchlist(sourceIndex: Int?): List<Anime> {
        val prefix = namespace.prefix
        return withContext(Dispatchers.IO) {
            synchronized(lock) {
                val items = loadWatchlistLocked(prefix)
                if (sourceIndex == null) items else items.filter { it.sourceIndex == sourceIndex }
            }
        }
    }

    override suspend fun addToWatchlist(anime: Anime) {
        val prefix = namespace.prefix
        withContext(Dispatchers.IO) {
            synchronized(lock) {
                val existing = loadWatchlistLocked(prefix)
                val updated = buildList(existing.size + 1) {
                    add(anime)
                    existing.forEach { if (it.id != anime.id || it.sourceIndex != anime.sourceIndex) add(it) }
                }
                saveWatchlistLocked(prefix, updated)
            }
        }
    }

    override suspend fun removeFromWatchlist(animeId: String, sourceIndex: Int) {
        val prefix = namespace.prefix
        withContext(Dispatchers.IO) {
            synchronized(lock) {
                val existing = loadWatchlistLocked(prefix)
                val updated = existing.filterNot { it.id == animeId && it.sourceIndex == sourceIndex }
                if (updated.size != existing.size) {
                    saveWatchlistLocked(prefix, updated)
                }
            }
        }
    }

    override suspend fun loadHistory(sourceIndex: Int?): List<WatchProgress> {
        val prefix = namespace.prefix
        return withContext(Dispatchers.IO) {
            synchronized(lock) {
                val records = loadHistoryLocked(prefix)
                val filtered = if (sourceIndex == null) records else records.filter { it.sourceIndex == sourceIndex }
                filtered.map { it.progress }
            }
        }
    }

    override suspend fun saveProgress(progress: WatchProgress) {
        val prefix = namespace.prefix
        withContext(Dispatchers.IO) {
            synchronized(lock) {
                val existing = loadHistoryLocked(prefix)
                val targetSource = progress.anime?.sourceIndex ?: SourceCatalog.GOTAKU_INDEX
                val preserveTimestamp = progress.updatedAtEpochMs > 0L
                val previous = existing.firstOrNull {
                    it.progress.animeId == progress.animeId &&
                        it.progress.episodeId == progress.episodeId &&
                        it.sourceIndex == targetSource
                }
                val updated = progress.copy(
                    updatedAtEpochMs = if (preserveTimestamp) progress.updatedAtEpochMs else System.currentTimeMillis(),
                    episodeNumber = progress.episodeNumber?.takeIf { it.isNotBlank() }
                        ?: previous?.progress?.episodeNumber?.takeIf { it.isNotBlank() }
                )
                val remaining = existing.filterNot {
                    it.progress.animeId == updated.animeId &&
                        it.progress.episodeId == updated.episodeId &&
                        it.sourceIndex == targetSource
                }
                val record = StoredHistoryRecord(updated, targetSource)
                val next = (if (preserveTimestamp) {
                    remaining + record
                } else {
                    listOf(record) + remaining
                }).sortedByDescending { it.progress.updatedAtEpochMs }
                    .take(MAX_HISTORY_ENTRIES)
                saveHistoryLocked(prefix, next)
            }
        }
    }

    override suspend fun removeAnimeHistory(animeId: String, sourceIndex: Int) {
        val prefix = namespace.prefix
        withContext(Dispatchers.IO) {
            synchronized(lock) {
                val existing = loadHistoryLocked(prefix)
                val updated = existing.filterNot {
                    it.progress.animeId == animeId && it.sourceIndex == sourceIndex
                }
                if (updated.size != existing.size) {
                    saveHistoryLocked(prefix, updated)
                }
            }
        }
    }

    override suspend fun clearHistory(sourceIndex: Int?) {
        val prefix = namespace.prefix
        withContext(Dispatchers.IO) {
            synchronized(lock) {
                if (sourceIndex == null) {
                    saveHistoryLocked(prefix, emptyList())
                } else {
                    val existing = loadHistoryLocked(prefix)
                    val updated = existing.filterNot { it.sourceIndex == sourceIndex }
                    if (updated.size != existing.size) {
                        saveHistoryLocked(prefix, updated)
                    }
                }
            }
        }
    }

    fun clearProfile(prefix: String) = synchronized(lock) {
        watchlistByProfile.remove(prefix)
        historyByProfile.remove(prefix)
        store.removePrefix(listOf(profileKeyPrefix(prefix)))
    }

    private fun loadWatchlistLocked(prefix: String): List<Anime> {
        watchlistByProfile[prefix]?.let { return it }
        val raw = store.getString(profileKeyPrefix(prefix) + KEY_WATCHLIST)
        val loaded = if (raw.isEmpty()) {
            emptyList()
        } else {
            raw.split(RECORD_SEP).mapNotNull { decodeAnime(it, SourceCatalog.GOTAKU_INDEX) }
        }
        watchlistByProfile[prefix] = loaded
        return loaded
    }

    private fun saveWatchlistLocked(prefix: String, items: List<Anime>) {
        val key = profileKeyPrefix(prefix) + KEY_WATCHLIST
        val serialized = items.joinToString(RECORD_SEP.toString()) { encodeAnime(it) }
        store.edit {
            if (serialized.isEmpty()) remove(key) else putString(key, serialized)
        }
        watchlistByProfile[prefix] = items
    }

    private fun loadHistoryLocked(prefix: String): List<StoredHistoryRecord> {
        historyByProfile[prefix]?.let { return it }
        val raw = store.getString(profileKeyPrefix(prefix) + KEY_HISTORY)
        val loaded = if (raw.isEmpty()) {
            emptyList()
        } else {
            raw.split(RECORD_SEP).mapNotNull { decodeHistoryRecord(it) }
                .sortedByDescending { it.progress.updatedAtEpochMs }
        }
        historyByProfile[prefix] = loaded
        return loaded
    }

    private fun saveHistoryLocked(prefix: String, records: List<StoredHistoryRecord>) {
        val key = profileKeyPrefix(prefix) + KEY_HISTORY
        val serialized = records.joinToString(RECORD_SEP.toString()) { encodeHistoryRecord(it) }
        store.edit {
            if (serialized.isEmpty()) remove(key) else putString(key, serialized)
        }
        historyByProfile[prefix] = records
    }

    // Wrap profile prefixes with a trailing dot so empty or shared-prefix names never collide.
    private fun profileKeyPrefix(prefix: String): String =
        if (prefix.isEmpty()) "profile.default." else "profile.u.${encodeReq(prefix)}."

    private fun encodeHistoryRecord(record: StoredHistoryRecord): String {
        val item = record.progress
        val animePayload = item.anime?.let { encodeAnime(it) }.orEmpty()
        return listOf(
            HISTORY_VERSION,
            encodeReq(item.animeId),
            encodeReq(item.episodeId),
            item.positionMs.toString(),
            item.durationMs.toString(),
            item.updatedAtEpochMs.toString(),
            encodeOpt(item.episodeNumber),
            record.sourceIndex.toString(),
            animePayload
        ).joinToString(HISTORY_FIELD_SEP.toString())
    }

    private fun decodeHistoryRecord(encoded: String): StoredHistoryRecord? {
        if (encoded.isEmpty()) return null
        val parts = encoded.split(HISTORY_FIELD_SEP)
        if (parts.size < 9 || parts[0] != HISTORY_VERSION) return null
        val animeId = decodeReqOrNull(parts[1]) ?: return null
        val episodeId = decodeReqOrNull(parts[2]) ?: return null
        val positionMs = parts[3].toLongOrNull() ?: 0L
        val durationMs = parts[4].toLongOrNull() ?: 0L
        val updatedAtEpochMs = parts[5].toLongOrNull() ?: 0L
        val episodeNumber = decodeOpt(parts[6])
        val topSource = parts[7].toIntOrNull() ?: SourceCatalog.GOTAKU_INDEX
        val anime = parts[8].takeIf { it.isNotEmpty() }?.let { decodeAnime(it, topSource) }
        return StoredHistoryRecord(
            progress = WatchProgress(
                animeId = animeId,
                episodeId = episodeId,
                positionMs = positionMs,
                durationMs = durationMs,
                updatedAtEpochMs = updatedAtEpochMs,
                anime = anime,
                episodeNumber = episodeNumber
            ),
            sourceIndex = anime?.sourceIndex ?: topSource
        )
    }

    private fun encodeAnime(anime: Anime): String = listOf(
        ANIME_VERSION,
        encodeReq(anime.id),
        encodeReq(anime.title),
        encodeOpt(anime.originalTitle),
        encodeList(anime.titleAliases),
        encodeOpt(anime.posterUrl),
        encodeOpt(anime.bannerUrl),
        encodeOpt(anime.trailerId),
        encodeOpt(anime.synopsis),
        encodeList(anime.genres),
        anime.year?.toString().orEmpty(),
        anime.startMonth?.toString().orEmpty(),
        anime.score?.takeIf { it.isFinite() }?.toString().orEmpty(),
        encodeOpt(anime.status),
        encodeOpt(anime.duration),
        encodeOpt(anime.rating),
        anime.episodeCount?.toString().orEmpty(),
        encodeOpt(anime.format),
        if (anime.adult) "1" else "0",
        anime.latestSubEpisode.toString(),
        anime.latestDubEpisode.toString(),
        encodeOpt(anime.malId),
        encodeOpt(anime.aniListId),
        anime.sourceIndex.toString(),
        anime.nextAiringEpisode?.toString().orEmpty()
    ).joinToString(ANIME_FIELD_SEP.toString())

    private fun decodeAnime(encoded: String, defaultSourceIndex: Int): Anime? {
        if (encoded.isEmpty()) return null
        val parts = encoded.split(ANIME_FIELD_SEP)
        if (parts.size < 25 || parts[0] != ANIME_VERSION) return null
        val id = decodeReqOrNull(parts[1]) ?: return null
        val title = decodeReqOrNull(parts[2]) ?: return null
        return Anime(
            id = id,
            title = title,
            originalTitle = decodeOpt(parts[3]),
            titleAliases = decodeList(parts[4]),
            posterUrl = decodeOpt(parts[5]),
            bannerUrl = decodeOpt(parts[6]),
            trailerId = decodeOpt(parts[7]),
            synopsis = decodeOpt(parts[8]),
            genres = decodeList(parts[9]),
            year = parts[10].toIntOrNull(),
            startMonth = parts[11].toIntOrNull(),
            score = parts[12].toFloatOrNull()?.takeIf { it.isFinite() },
            status = decodeOpt(parts[13]),
            duration = decodeOpt(parts[14]),
            rating = decodeOpt(parts[15]),
            episodeCount = parts[16].toIntOrNull(),
            format = decodeOpt(parts[17]),
            adult = parts[18] == "1",
            latestSubEpisode = parts[19].toIntOrNull() ?: 0,
            latestDubEpisode = parts[20].toIntOrNull() ?: 0,
            malId = decodeOpt(parts[21]),
            aniListId = decodeOpt(parts[22]),
            sourceIndex = parts[23].toIntOrNull() ?: defaultSourceIndex,
            nextAiringEpisode = parts[24].toIntOrNull()
        )
    }

    private fun encodeReq(value: String): String =
        encoder.encodeToString(value.toByteArray(Charsets.UTF_8))

    private fun decodeReqOrNull(encoded: String): String? =
        runCatching { String(decoder.decode(encoded), Charsets.UTF_8) }.getOrNull()

    private fun encodeOpt(value: String?): String =
        if (value == null) "" else "s:${encodeReq(value)}"

    private fun decodeOpt(encoded: String): String? =
        if (encoded.startsWith("s:")) decodeReqOrNull(encoded.substring(2)) else null

    private fun encodeList(values: List<String>): String =
        if (values.isEmpty()) "0" else "${values.size}:${values.joinToString(",") { encodeReq(it) }}"

    private fun decodeList(encoded: String): List<String> {
        if (encoded.isEmpty() || encoded == "0") return emptyList()
        val colon = encoded.indexOf(':')
        if (colon <= 0) return emptyList()
        val count = encoded.substring(0, colon).toIntOrNull() ?: return emptyList()
        if (count <= 0) return emptyList()
        val items = encoded.substring(colon + 1).split(',')
        if (items.size != count) return emptyList()
        return items.mapNotNull(::decodeReqOrNull)
    }

    private companion object {
        const val KEY_WATCHLIST = "watchlist"
        const val KEY_HISTORY = "history"
        const val ANIME_VERSION = "a1"
        const val HISTORY_VERSION = "h1"
        const val RECORD_SEP = ';'
        const val HISTORY_FIELD_SEP = '|'
        const val ANIME_FIELD_SEP = '~'
        const val MAX_HISTORY_ENTRIES = 500
        val encoder: Base64.Encoder = Base64.getUrlEncoder().withoutPadding()
        val decoder: Base64.Decoder = Base64.getUrlDecoder()
    }
}
