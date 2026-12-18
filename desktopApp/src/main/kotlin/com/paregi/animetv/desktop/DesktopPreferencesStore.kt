package com.paregi.animetv.desktop

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties

internal class DesktopPreferencesStore(fileName: String) {
    private val file = File(DesktopAppPaths.dataDir, fileName)
    private val lock = Any()
    private val props = Properties()

    init {
        if (file.exists()) {
            runCatching { file.inputStream().use { props.load(it) } }
        }
    }

    fun getString(key: String, default: String = ""): String = synchronized(lock) {
        props.getProperty(key) ?: default
    }

    fun getStringOrNull(key: String): String? = synchronized(lock) {
        props.getProperty(key)
    }

    fun allKeys(): Set<String> = synchronized(lock) {
        props.stringPropertyNames().toSet()
    }

    fun getInt(key: String, default: Int): Int = synchronized(lock) {
        props.getProperty(key)?.toIntOrNull() ?: default
    }

    fun getBoolean(key: String, default: Boolean): Boolean = synchronized(lock) {
        props.getProperty(key)?.toBooleanStrictOrNull() ?: default
    }

    fun edit(block: Editor.() -> Unit) {
        synchronized(lock) {
            Editor(props).block()
            persistLocked()
        }
    }

    fun removePrefix(prefixes: List<String>) {
        synchronized(lock) {
            val matching = props.stringPropertyNames().filter { key ->
                prefixes.any { prefix -> key.startsWith(prefix) }
            }
            if (matching.isEmpty()) return
            matching.forEach { props.remove(it) }
            persistLocked()
        }
    }

    private fun persistLocked() {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.outputStream().use { out -> props.store(out, null) }
        try {
            Files.move(
                tmp.toPath(),
                file.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: Exception) {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    class Editor(private val props: Properties) {
        fun putString(key: String, value: String?) {
            if (value == null) props.remove(key) else props.setProperty(key, value)
        }

        fun putInt(key: String, value: Int) {
            props.setProperty(key, value.toString())
        }

        fun putBoolean(key: String, value: Boolean) {
            props.setProperty(key, value.toString())
        }

        fun remove(key: String) {
            props.remove(key)
        }
    }
}
