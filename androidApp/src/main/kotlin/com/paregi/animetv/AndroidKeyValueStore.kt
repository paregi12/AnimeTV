package com.paregi.animetv

import android.content.SharedPreferences
import com.paregi.animetv.jvm.KeyValueStore

internal class AndroidKeyValueStore(
    private val preferences: SharedPreferences
) : KeyValueStore {
    override fun getString(key: String, default: String?): String? =
        preferences.getString(key, default)

    override fun putString(key: String, value: String?) {
        preferences.edit().apply {
            if (value == null) remove(key) else putString(key, value)
        }.apply()
    }

    override fun getInt(key: String, default: Int): Int =
        preferences.getInt(key, default)

    override fun putInt(key: String, value: Int) {
        preferences.edit().putInt(key, value).apply()
    }

    override fun getBoolean(key: String, default: Boolean): Boolean =
        preferences.getBoolean(key, default)

    override fun putBoolean(key: String, value: Boolean) {
        preferences.edit().putBoolean(key, value).apply()
    }

    override fun remove(key: String) {
        preferences.edit().remove(key).apply()
    }

    override fun allKeys(): Set<String> = preferences.all.keys.toSet()
}
