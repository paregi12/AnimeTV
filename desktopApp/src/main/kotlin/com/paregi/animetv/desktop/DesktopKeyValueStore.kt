package com.paregi.animetv.desktop

import com.paregi.animetv.jvm.KeyValueStore

internal class DesktopKeyValueStore(
    private val store: DesktopPreferencesStore
) : KeyValueStore {
    override fun getString(key: String, default: String?): String? =
        store.getStringOrNull(key) ?: default

    override fun putString(key: String, value: String?) {
        store.edit { putString(key, value) }
    }

    override fun getInt(key: String, default: Int): Int =
        store.getInt(key, default)

    override fun putInt(key: String, value: Int) {
        store.edit { putInt(key, value) }
    }

    override fun getBoolean(key: String, default: Boolean): Boolean =
        store.getBoolean(key, default)

    override fun putBoolean(key: String, value: Boolean) {
        store.edit { putBoolean(key, value) }
    }

    override fun remove(key: String) {
        store.edit { remove(key) }
    }

    override fun allKeys(): Set<String> = store.allKeys()
}
