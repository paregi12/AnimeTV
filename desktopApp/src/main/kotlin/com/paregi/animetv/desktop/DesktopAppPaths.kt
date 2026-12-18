package com.paregi.animetv.desktop

import java.io.File
import java.util.Locale

internal object DesktopAppPaths {
    private val osName = System.getProperty("os.name").orEmpty().lowercase(Locale.ROOT)
    private val userHome = System.getProperty("user.home").orEmpty()

    val dataDir: File by lazy {
        val base = when {
            osName.contains("win") -> System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
                ?.let(::File) ?: File(userHome, "AppData/Roaming")
            osName.contains("mac") -> File(userHome, "Library/Application Support")
            else -> System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
                ?.let(::File) ?: File(userHome, ".local/share")
        }
        File(base, "AnimeTV").apply { mkdirs() }
    }

    val cacheDir: File by lazy {
        val base = when {
            osName.contains("win") -> System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
                ?.let(::File) ?: File(userHome, "AppData/Local")
            osName.contains("mac") -> File(userHome, "Library/Caches")
            else -> System.getenv("XDG_CACHE_HOME")?.takeIf { it.isNotBlank() }
                ?.let(::File) ?: File(userHome, ".cache")
        }
        File(base, "AnimeTV").apply { mkdirs() }
    }
}
