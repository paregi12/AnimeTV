package com.paregi.animetv

import android.content.Context
import com.paregi.animetv.domain.SearchHistoryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Persists the same recent-query list used by the original search screen. */
class AndroidSearchHistoryRepository(context: Context, private val namespace: ProfileNamespace) : SearchHistoryRepository {
    private val preferences = context.applicationContext
        .getSharedPreferences("SERVER", Context.MODE_PRIVATE)
    private val lock = Mutex()

    override suspend fun load(): List<String> {
        val prefix = namespace.prefix
        return withContext(Dispatchers.IO) {
            lock.withLock { loadInternal(prefix) }
        }
    }

    override suspend fun record(query: String): List<String> {
        val prefix = namespace.prefix
        return withContext(Dispatchers.IO) {
            lock.withLock {
                val normalized = query.trim().lowercase()
                val current = loadInternal(prefix)
                if (normalized.isBlank()) return@withLock current
                val updated = (listOf(normalized) + current.filterNot { it.equals(normalized, ignoreCase = true) })
                    .take(MAX_HISTORY)
                save(prefix, updated)
                updated
            }
        }
    }

    override suspend fun remove(query: String): List<String> {
        val prefix = namespace.prefix
        return withContext(Dispatchers.IO) {
            lock.withLock {
                val updated = loadInternal(prefix).filterNot { it.equals(query, ignoreCase = true) }
                save(prefix, updated)
                updated
            }
        }
    }

    override suspend fun clear() {
        val prefix = namespace.prefix
        withContext(Dispatchers.IO) {
            lock.withLock { save(prefix, emptyList()) }
        }
    }

    override suspend fun loadAniListSearchEnabled(): Boolean {
        val prefix = namespace.prefix
        return withContext(Dispatchers.IO) {
            lock.withLock {
                runCatching {
                    JSONObject(preferences.getString(namespace.storeKey(prefix, "search_config"), "{}") ?: "{}")
                        .optBoolean("anilist", false)
                }.getOrDefault(false)
            }
        }
    }

    override suspend fun saveAniListSearchEnabled(enabled: Boolean) {
        val prefix = namespace.prefix
        withContext(Dispatchers.IO) {
            lock.withLock {
                val key = namespace.storeKey(prefix, "search_config")
                val config = runCatching {
                    JSONObject(preferences.getString(key, "{}") ?: "{}")
                }.getOrDefault(JSONObject())
                config.put("anilist", enabled)
                preferences.edit()
                    .putString(key, config.toString())
                    .apply()
            }
        }
    }

    private fun loadInternal(prefix: String): List<String> {
        val data = runCatching {
            JSONArray(preferences.getString(namespace.storeKey(prefix, "search_history"), "[]") ?: "[]")
        }.getOrDefault(JSONArray())
        return (0 until data.length()).mapNotNull { index ->
            data.optString(index).takeIf { it.isNotBlank() }
        }.distinct()
    }

    private fun save(prefix: String, entries: List<String>) {
        preferences.edit().putString(namespace.storeKey(prefix, "search_history"), JSONArray(entries).toString()).apply()
    }

    private companion object {
        const val MAX_HISTORY = 200
    }
}
