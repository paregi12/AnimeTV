package com.paregi.animetv.desktop

import com.paregi.animetv.domain.DebugLogRepository
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class DesktopDebugLogRepository(
    private val store: DesktopPreferencesStore
) : DebugLogRepository {
    private val file = File(DesktopAppPaths.dataDir, "animetv-desktop.log")

    override fun isEnabled(): Boolean = store.getBoolean(KEY_ENABLED, false)

    override fun setEnabled(enabled: Boolean) {
        store.edit { putBoolean(KEY_ENABLED, enabled) }
    }

    override fun logPath(): String = file.absolutePath

    override suspend fun recentLogs(lines: Int): String = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext ""
        val limit = lines.takeIf { it > 0 } ?: 1500
        runCatching {
            file.readLines().takeLast(limit).joinToString("\n").let { text ->
                if (text.isEmpty()) "" else "$text\n"
            }
        }.getOrDefault("")
    }

    override suspend fun clearLogs() = withContext(Dispatchers.IO) {
        runCatching { file.delete() }
        Unit
    }

    override fun copyToClipboard(logs: String): Boolean = runCatching {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(logs), null)
        true
    }.getOrDefault(false)

    private companion object {
        const val KEY_ENABLED = "debugLog.enabled"
    }
}
