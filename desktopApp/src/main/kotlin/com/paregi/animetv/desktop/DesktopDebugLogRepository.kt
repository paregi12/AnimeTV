package com.paregi.animetv.desktop

import com.paregi.animetv.domain.DebugLogRepository
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class DesktopDebugLogRepository(
    private val store: DesktopPreferencesStore
) : DebugLogRepository {
    private val file = File(DesktopAppPaths.dataDir, LOG_FILE_NAME)
    private val backupFile = File(DesktopAppPaths.dataDir, "$LOG_FILE_NAME.1")
    private val fileLock = Any()

    override fun isEnabled(): Boolean = store.getBoolean(KEY_ENABLED, false)

    override fun setEnabled(enabled: Boolean) {
        store.edit { putBoolean(KEY_ENABLED, enabled) }
    }

    override fun logPath(): String = file.absolutePath

    fun append(level: String, tag: String, message: String) {
        if (!isEnabled()) return
        val timestamp = TIMESTAMP_FORMAT.format(Instant.now())
        val safeLevel = level.trim().ifEmpty { "I" }
        val safeTag = tag.trim().ifEmpty { "AnimeTV" }
        val body = message.trimEnd('\r', '\n')
        val bytes = "$timestamp $safeLevel/$safeTag: $body\n".toByteArray(Charsets.UTF_8)
        synchronized(fileLock) {
            runCatching {
                file.parentFile?.mkdirs()
                if (file.exists() && file.length() > 0L && file.length() + bytes.size > MAX_LOG_BYTES) {
                    Files.move(file.toPath(), backupFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
                FileOutputStream(file, true).use { out -> out.write(bytes) }
            }
        }
    }

    override suspend fun recentLogs(lines: Int): String = withContext(Dispatchers.IO) {
        val limit = lines.takeIf { it > 0 } ?: DEFAULT_LOG_LINES
        synchronized(fileLock) {
            val buffer = ArrayDeque<String>(minOf(limit, 4096))
            if (backupFile.exists()) appendTailLines(backupFile, buffer, limit)
            if (file.exists()) appendTailLines(file, buffer, limit)
            if (buffer.isEmpty()) "" else buffer.joinToString("\n") + "\n"
        }
    }

    override suspend fun clearLogs() = withContext(Dispatchers.IO) {
        synchronized(fileLock) {
            runCatching { backupFile.delete() }
            runCatching { file.delete() }
        }
        Unit
    }

    override fun copyToClipboard(logs: String): Boolean = runCatching {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(logs), null)
        true
    }.getOrDefault(false)

    private fun appendTailLines(source: File, target: ArrayDeque<String>, limit: Int) {
        runCatching {
            BufferedReader(InputStreamReader(source.inputStream(), Charsets.UTF_8)).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    if (target.size >= limit) target.removeFirst()
                    target.addLast(line)
                }
            }
        }
    }

    private companion object {
        const val KEY_ENABLED = "debugLog.enabled"
        const val LOG_FILE_NAME = "animetv-desktop.log"
        const val MAX_LOG_BYTES = 2L * 1024L * 1024L
        const val DEFAULT_LOG_LINES = 1500
        val TIMESTAMP_FORMAT: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS").withZone(ZoneId.systemDefault())
    }
}
