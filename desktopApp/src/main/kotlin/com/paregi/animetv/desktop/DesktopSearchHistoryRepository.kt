package com.paregi.animetv.desktop

import com.paregi.animetv.domain.SearchHistoryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class DesktopSearchHistoryRepository(
    private val store: DesktopPreferencesStore,
    private val namespace: DesktopProfileNamespace
) : SearchHistoryRepository {
    override suspend fun load(): List<String> = withContext(Dispatchers.IO) {
        readList()
    }

    override suspend fun record(query: String): List<String> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext readList()
        val updated = (listOf(clean) + readList().filterNot { it.equals(clean, ignoreCase = true) })
            .take(MAX_HISTORY)
        writeList(updated)
        updated
    }

    override suspend fun remove(query: String): List<String> = withContext(Dispatchers.IO) {
        val updated = readList().filterNot { it == query }
        writeList(updated)
        updated
    }

    override suspend fun clear() = withContext(Dispatchers.IO) {
        store.edit { remove(namespace.key(KEY_HISTORY)) }
    }

    override suspend fun loadAniListSearchEnabled(): Boolean = withContext(Dispatchers.IO) {
        store.getBoolean(namespace.key(KEY_ANILIST_SEARCH), false)
    }

    override suspend fun saveAniListSearchEnabled(enabled: Boolean) = withContext(Dispatchers.IO) {
        store.edit { putBoolean(namespace.key(KEY_ANILIST_SEARCH), enabled) }
    }

    private fun readList(): List<String> {
        val raw = store.getString(namespace.key(KEY_HISTORY))
        if (raw.isBlank()) return emptyList()
        return raw.split('\n').filter { it.isNotBlank() }.take(MAX_HISTORY)
    }

    private fun writeList(items: List<String>) {
        store.edit { putString(namespace.key(KEY_HISTORY), items.joinToString("\n")) }
    }

    private companion object {
        const val KEY_HISTORY = "searchHistory"
        const val KEY_ANILIST_SEARCH = "aniListSearch"
        const val MAX_HISTORY = 20
    }
}
