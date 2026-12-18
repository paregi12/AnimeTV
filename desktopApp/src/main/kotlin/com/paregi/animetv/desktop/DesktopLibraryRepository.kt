package com.paregi.animetv.desktop

import com.paregi.animetv.domain.Anime
import com.paregi.animetv.domain.LibraryRepository
import com.paregi.animetv.domain.SourceCatalog
import com.paregi.animetv.domain.WatchProgress

internal class DesktopLibraryRepository(
    private val namespace: DesktopProfileNamespace
) : LibraryRepository {
    private val lock = Any()
    private val watchlistByProfile = HashMap<String, MutableList<Anime>>()
    private val historyByProfile = HashMap<String, MutableList<WatchProgress>>()

    override suspend fun loadWatchlist(sourceIndex: Int?): List<Anime> = synchronized(lock) {
        val items = watchlistByProfile[namespace.prefix].orEmpty()
        if (sourceIndex == null) items.toList() else items.filter { it.sourceIndex == sourceIndex }
    }

    override suspend fun addToWatchlist(anime: Anime) = synchronized(lock) {
        val list = watchlistByProfile.getOrPut(namespace.prefix) { mutableListOf() }
        list.removeAll { it.id == anime.id && it.sourceIndex == anime.sourceIndex }
        list.add(0, anime)
    }

    override suspend fun removeFromWatchlist(animeId: String, sourceIndex: Int) = synchronized(lock) {
        watchlistByProfile[namespace.prefix]?.removeAll { it.id == animeId && it.sourceIndex == sourceIndex }
        Unit
    }

    override suspend fun loadHistory(sourceIndex: Int?): List<WatchProgress> = synchronized(lock) {
        val items = historyByProfile[namespace.prefix].orEmpty()
        val filtered = if (sourceIndex == null) {
            items
        } else {
            items.filter { (it.anime?.sourceIndex ?: SourceCatalog.GOTAKU_INDEX) == sourceIndex }
        }
        filtered.sortedByDescending { it.updatedAtEpochMs }
    }

    override suspend fun saveProgress(progress: WatchProgress) = synchronized(lock) {
        val list = historyByProfile.getOrPut(namespace.prefix) { mutableListOf() }
        val source = progress.anime?.sourceIndex ?: SourceCatalog.GOTAKU_INDEX
        val updated = if (progress.updatedAtEpochMs <= 0L) {
            progress.copy(updatedAtEpochMs = System.currentTimeMillis())
        } else {
            progress
        }
        list.removeAll {
            it.animeId == progress.animeId &&
                (it.anime?.sourceIndex ?: SourceCatalog.GOTAKU_INDEX) == source
        }
        list.add(0, updated)
    }

    override suspend fun removeAnimeHistory(animeId: String, sourceIndex: Int) = synchronized(lock) {
        historyByProfile[namespace.prefix]?.removeAll {
            it.animeId == animeId && (it.anime?.sourceIndex ?: SourceCatalog.GOTAKU_INDEX) == sourceIndex
        }
        Unit
    }

    override suspend fun clearHistory(sourceIndex: Int?) = synchronized(lock) {
        if (sourceIndex == null) {
            historyByProfile.remove(namespace.prefix)
        } else {
            historyByProfile[namespace.prefix]?.removeAll {
                (it.anime?.sourceIndex ?: SourceCatalog.GOTAKU_INDEX) == sourceIndex
            }
        }
        Unit
    }

    fun clearProfile(prefix: String) = synchronized(lock) {
        watchlistByProfile.remove(prefix)
        historyByProfile.remove(prefix)
        Unit
    }
}
