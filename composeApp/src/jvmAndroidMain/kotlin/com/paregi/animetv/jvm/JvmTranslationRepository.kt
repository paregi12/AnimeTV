package com.paregi.animetv.jvm

import com.paregi.animetv.domain.SubtitleLanguageCatalog
import com.paregi.animetv.domain.SubtitleTrack
import com.paregi.animetv.domain.TranslationRateLimitedException
import com.paregi.animetv.domain.TranslationRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import java.io.File
import java.security.MessageDigest

/** Uses the same Google Translate service as the original app for summaries and soft subtitles. */
class JvmTranslationRepository(
    private val cacheDir: File,
    private val networkStack: JvmNetworkStack,
    private val cacheSizeMbProvider: () -> Int = { 100 },
    private val logger: JvmLogger = NoOpJvmLogger
) : TranslationRepository {
    private val translatedSubtitleDirectory = cacheDir.resolve("translated-subtitles")
    private val subtitleKeyLocks = mutableMapOf<String, SubtitleKeyLock>()
    private val pruneLock = Any()
    @Volatile
    private var mobileCooldownUntilMs = 0L

    private class SubtitleKeyLock(
        val mutex: Mutex,
        var references: Int = 0
    )

    private fun acquireSubtitleKeyLock(cacheKey: String): SubtitleKeyLock = synchronized(subtitleKeyLocks) {
        val entry = subtitleKeyLocks.getOrPut(cacheKey) { SubtitleKeyLock(Mutex()) }
        entry.references++
        entry
    }

    private fun releaseSubtitleKeyLock(cacheKey: String, entry: SubtitleKeyLock) {
        synchronized(subtitleKeyLocks) {
            if (subtitleKeyLocks[cacheKey] === entry) {
                entry.references--
                if (entry.references == 0) subtitleKeyLocks.remove(cacheKey)
            }
        }
    }

    fun clearCache() {
        synchronized(pruneLock) {
            runCatching {
                translatedSubtitleDirectory.listFiles()?.forEach { file ->
                    if (file.isFile && !file.name.endsWith(".tmp")) file.delete()
                }
            }
        }
    }

    override suspend fun translateText(text: String, targetLanguage: String): String =
        translateTextInternal(text, targetLanguage, sourceLanguage = "auto")

    private suspend fun translateTextInternal(
        text: String,
        targetLanguage: String,
        sourceLanguage: String
    ): String =
        withContext(Dispatchers.IO) {
            if (text.isBlank() || targetLanguage.isBlank()) return@withContext text
            val translations = mutableListOf<String>()
            for (chunk in splitAtWordBoundaries(text, 450)) {
                val leadingWs = chunk.takeWhile { it.isWhitespace() }
                val trailingWs = chunk.takeLastWhile { it.isWhitespace() }
                val core = chunk.trim()
                if (core.isEmpty()) {
                    translations += chunk
                } else {
                    translations += leadingWs + translateChunk(core, targetLanguage, sourceLanguage) + trailingWs
                }
            }
            translations.joinToString("")
        }

    override suspend fun translateSubtitle(
        track: SubtitleTrack,
        headers: Map<String, String>,
        targetLanguage: String
    ): SubtitleTrack? = withContext(Dispatchers.IO) {
        val extension = track.url.substringBefore('?').substringAfterLast('.', "").lowercase()
        if (extension !in setOf("vtt", "srt", "ass", "ssa") || targetLanguage.isBlank()) return@withContext null
        if (!translatedSubtitleDirectory.isDirectory &&
            !translatedSubtitleDirectory.mkdirs() &&
            !translatedSubtitleDirectory.isDirectory
        ) {
            return@withContext null
        }
        val cacheKey = sha256("${resolveSubtitleCacheKey(track)}\n$targetLanguage")
        val outputExtension = if (extension == "srt") "vtt" else extension
        val subtitleFile = translatedSubtitleDirectory.resolve("$cacheKey.$outputExtension")
        val assFallbackFile = if (outputExtension == "vtt") {
            translatedSubtitleDirectory.resolve("$cacheKey.ass")
        } else {
            null
        }
        var targetFile = when {
            subtitleFile.isFile && subtitleFile.length() > 0L -> subtitleFile
            assFallbackFile != null && assFallbackFile.isFile && assFallbackFile.length() > 0L -> assFallbackFile
            else -> subtitleFile
        }
        val keyLock = acquireSubtitleKeyLock(cacheKey)
        try {
            val ready = keyLock.mutex.withLock {
                val cachedFile = when {
                    subtitleFile.isFile && subtitleFile.length() > 0L -> subtitleFile
                    assFallbackFile != null && assFallbackFile.isFile && assFallbackFile.length() > 0L -> assFallbackFile
                    else -> null
                }
                if (cachedFile != null) {
                    targetFile = cachedFile
                    cachedFile.setLastModified(System.currentTimeMillis())
                    true
                } else {
                    val requestHeaders = headers + mapOf(
                        "Accept" to "text/vtt, application/x-subrip, text/plain, */*",
                        "User-Agent" to TRANSLATE_USER_AGENT
                    )
                    val document = networkStack.execute(track.url, headers = requestHeaders).use { response ->
                        check(response.responseCode in 200..299) { "Subtitle request failed (${response.responseCode})" }
                        response.inputStream?.use {
                            it.readBoundedBytes(MAX_SUBTITLE_BYTES).toString(Charsets.UTF_8)
                        } ?: error("Subtitle response was empty")
                    }
                    val trimmedDocument = document.removePrefix("\uFEFF").trimStart()
                    val isAssDocument = extension == "ass" ||
                        extension == "ssa" ||
                        (!trimmedDocument.startsWith("WEBVTT", ignoreCase = true) &&
                            trimmedDocument.lineSequence().take(16).run {
                                val firstHeader = firstOrNull { line ->
                                    val t = line.trim()
                                    t.isNotEmpty() && !t.startsWith(";")
                                }?.trim()
                                firstHeader != null && (
                                    firstHeader.equals("[Script Info]", ignoreCase = true) ||
                                        firstHeader.equals("[Events]", ignoreCase = true)
                                    )
                            })
                    val resolvedFile = if (isAssDocument && assFallbackFile != null) assFallbackFile else subtitleFile
                    val translatedDocument = translateSubtitleDocument(
                        document = document,
                        extension = if (isAssDocument) "ass" else extension,
                        sourceLanguage = resolveSourceLanguage(track.language),
                        targetLanguage = targetLanguage
                    ) ?: return@withLock false
                    val tempFile = translatedSubtitleDirectory.resolve("${resolvedFile.name}.tmp")
                    try {
                        tempFile.writeText(translatedDocument, Charsets.UTF_8)
                        if (!tempFile.renameTo(resolvedFile)) {
                            tempFile.copyTo(resolvedFile, overwrite = true)
                        }
                    } finally {
                        runCatching { tempFile.delete() }
                    }
                    targetFile = resolvedFile
                    pruneSubtitleCache()
                    true
                }
            }
            if (!ready) {
                logger.warn("Translation", "Subtitle file had no translatable cues (${track.url.substringBefore('?')})")
                return@withContext null
            }
            val languageLabel = SubtitleLanguageCatalog.all.firstOrNull { it.code == targetLanguage }?.label
                ?: targetLanguage
            track.copy(
                id = "${track.id}:translated:$targetLanguage",
                language = targetLanguage,
                label = "$languageLabel (translated)",
                url = targetFile.toURI().toString(),
                defaultSelected = true,
                mimeType = if (targetFile.extension.equals("ass", ignoreCase = true) ||
                    targetFile.extension.equals("ssa", ignoreCase = true)
                ) {
                    "text/x-ssa"
                } else {
                    "text/vtt"
                }
            )
        } finally {
            releaseSubtitleKeyLock(cacheKey, keyLock)
        }
    }

    private fun resolveSubtitleCacheKey(track: SubtitleTrack): String {
        val parsed = track.url.toHttpUrlOrNull()
        if (parsed != null && parsed.host == "127.0.0.1" && parsed.encodedPath.startsWith("/proxy/")) {
            if (parsed.queryParameter("cn") != null &&
                track.id.isNotBlank() &&
                !track.id.contains("://")
            ) {
                return track.id
            }
            val upstream = parsed.queryParameter("url")
            if (!upstream.isNullOrBlank()) return upstream
        }
        return track.url
    }

    private suspend fun translateSubtitleDocument(
        document: String,
        extension: String,
        sourceLanguage: String,
        targetLanguage: String
    ): String? {
        val cleanDocument = document.removePrefix("\uFEFF").replace("\r", "")
        if (extension == "ass" || extension == "ssa") {
            return translateAssDocument(cleanDocument, sourceLanguage, targetLanguage)
        }
        val blocks = cleanDocument.split(BLANK_LINE_REGEX)
        val cueBlocks = blocks.map { block ->
            val lines = block.split('\n')
            val timestampIndex = lines.indexOfFirst { it.contains("-->") }
            if (timestampIndex < 0 || timestampIndex == lines.lastIndex) return@map CueBlock(block, null)
            val caption = lines.drop(timestampIndex + 1).joinToString("\n").trim()
            if (caption.isBlank()) return@map CueBlock(block, null)
            CueBlock(block, CueContent(lines.take(timestampIndex + 1), caption))
        }
        val cueContents = cueBlocks.mapNotNull { it.cue }
        if (cueContents.isEmpty()) return null
        val translatedCaptions = translateCueCaptions(cueContents.map { it.caption }, sourceLanguage, targetLanguage)
        var translatedIndex = 0
        val result = cueBlocks.map { cueBlock ->
            val cue = cueBlock.cue ?: return@map cueBlock.raw
            val translated = translatedCaptions[translatedIndex++]
            (cue.headerLines.map { line ->
                if (line.contains("-->")) line.replace(',', '.') else line
            } + translated.split('\n')).joinToString("\n")
        }
        return (if (cleanDocument.trimStart().startsWith("WEBVTT")) "" else "WEBVTT\n\n") +
            result.joinToString("\n\n").trimEnd() + "\n"
    }

    private suspend fun translateAssDocument(
        document: String,
        sourceLanguage: String,
        targetLanguage: String
    ): String? {
        var inEvents = false
        var format = emptyList<String>()
        val rawLines = document.split('\n')
        val parsedEntries = ArrayList<Any>(rawLines.size)
        val dialogueEntries = ArrayList<AssDialogueEntry>()
        for (line in rawLines) {
            val trimmed = line.trim()
            if (trimmed.startsWith("[")) {
                inEvents = trimmed.equals("[Events]", ignoreCase = true)
                parsedEntries += line
                continue
            }
            if (!inEvents) {
                parsedEntries += line
                continue
            }
            if (trimmed.startsWith("Format:", ignoreCase = true)) {
                format = trimmed.substringAfter(':').split(',').map { it.trim().lowercase() }
                parsedEntries += line
                continue
            }
            if (!trimmed.startsWith("Dialogue:", ignoreCase = true)) {
                parsedEntries += line
                continue
            }
            val colonIndex = line.indexOf(':')
            val fields = line.substring(colonIndex + 1).split(',', limit = format.size.coerceAtLeast(1)).toMutableList()
            val textIndex = format.indexOf("text").takeIf { it >= 0 } ?: fields.lastIndex
            if (textIndex !in fields.indices) {
                parsedEntries += line
                continue
            }
            val originalText = fields[textIndex]
            if (ASS_TAG_REGEX.replace(originalText, "").isBlank()) {
                parsedEntries += line
                continue
            }
            val protectedTokens = mutableListOf<Pair<String, String>>()
            val safeText = ASS_TAG_REGEX.replace(originalText) { match ->
                val marker = "ZXQASS${protectedTokens.size}TOKENZXQ"
                protectedTokens += marker to match.value
                marker
            }
            val entry = AssDialogueEntry(
                linePrefix = line.substring(0, colonIndex + 1),
                fields = fields,
                textIndex = textIndex,
                originalText = originalText,
                safeText = safeText,
                protectedTokens = protectedTokens
            )
            parsedEntries += entry
            dialogueEntries += entry
        }
        if (dialogueEntries.isEmpty()) return null

        val translatedCaptions = translateCueCaptions(
            dialogueEntries.map { it.safeText },
            sourceLanguage,
            targetLanguage
        )
        dialogueEntries.forEachIndexed { index, entry ->
            val translated = translatedCaptions[index]
            val restored = if (entry.protectedTokens.any { (marker, _) -> !translated.contains(marker) }) {
                entry.originalText
            } else {
                entry.protectedTokens.fold(translated) { value, (marker, original) -> value.replace(marker, original) }
            }
            entry.fields[entry.textIndex] = restored
        }
        return parsedEntries.joinToString("\n") { item ->
            when (item) {
                is String -> item
                is AssDialogueEntry -> item.linePrefix + item.fields.joinToString(",")
                else -> ""
            }
        }
    }

    private suspend fun translateCueCaptions(
        captions: List<String>,
        sourceLanguage: String,
        targetLanguage: String
    ): List<String> {
        val result = MutableList(captions.size) { "" }
        var start = 0
        while (start < captions.size) {
            if (start > 0) delay(BATCH_DELAY_MS)
            val marker = "ZXQ${System.nanoTime()}CUEZXQ"
            val sep = " $marker "
            val sepEncoded = estimateEncodedLength(sep)
            var end = start
            var combinedLength = 0
            var combinedEncoded = 0
            while (end < captions.size) {
                val caption = captions[end]
                val nextLength = caption.length + if (end > start) sep.length else 0
                val nextEncoded = estimateEncodedLength(caption) + if (end > start) sepEncoded else 0
                if (end > start &&
                    (combinedLength + nextLength > MAX_BATCH_CHARS ||
                        combinedEncoded + nextEncoded > MAX_BATCH_ENCODED_CHARS)
                ) {
                    break
                }
                combinedLength += nextLength
                combinedEncoded += nextEncoded
                end++
            }
            val chunk = captions.subList(start, end)
            if (chunk.size == 1) {
                result[start] = translateTextInternal(chunk.single(), targetLanguage, sourceLanguage)
            } else {
                // Call translateChunk directly so batch delimiters are never split mid-cue.
                val translated = try {
                    translateChunk(chunk.joinToString(sep), targetLanguage, sourceLanguage)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (rateLimited: TranslationRateLimitedException) {
                    throw rateLimited
                } catch (_: Exception) {
                    null
                }
                val parts = translated?.split(marker)?.map(String::trim)
                if (parts?.size == chunk.size) {
                    parts.forEachIndexed { index, text -> result[start + index] = text }
                } else {
                    chunk.forEachIndexed { index, text ->
                        if (index > 0) delay(BATCH_DELAY_MS)
                        result[start + index] = translateTextInternal(text, targetLanguage, sourceLanguage)
                    }
                }
            }
            start = end
        }
        return result
    }

    private fun estimateEncodedLength(text: String): Int {
        var total = 0
        for (byte in text.toByteArray(Charsets.UTF_8)) {
            val c = byte.toInt() and 0xFF
            val unreserved = (c in 'a'.code..'z'.code) ||
                (c in 'A'.code..'Z'.code) ||
                (c in '0'.code..'9'.code) ||
                c == '-'.code || c == '.'.code || c == '_'.code || c == '~'.code
            total += if (unreserved) 1 else 3
        }
        return total
    }

    private fun resolveSourceLanguage(trackLanguage: String): String {
        val norm = trackLanguage.trim().lowercase()
        return if (norm == "en" || norm.startsWith("en-")) "en" else "auto"
    }

    private suspend fun translateChunk(
        text: String,
        targetLanguage: String,
        sourceLanguage: String
    ): String {
        if (System.currentTimeMillis() >= mobileCooldownUntilMs) {
            try {
                return translateViaMobileWeb(text, targetLanguage, sourceLanguage)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: TranslationRateLimitedException) {
                mobileCooldownUntilMs = System.currentTimeMillis() + MOBILE_COOLDOWN_MS
                logger.warn("Translation", "Google /m returned 429; falling back to translate_a/single")
            }
        }
        return translateViaGtx(text, targetLanguage, sourceLanguage)
    }

    private suspend fun translateViaMobileWeb(
        text: String,
        targetLanguage: String,
        sourceLanguage: String
    ): String {
        val url = "https://translate.google.com/m".toHttpUrl().newBuilder()
            .addQueryParameter("tl", targetLanguage)
            .addQueryParameter("sl", sourceLanguage)
            .addQueryParameter("q", text)
            .build()
            .toString()
        var lastError: Exception? = null
        repeat(3) { attempt ->
            try {
                val page = networkStack.execute(
                    url,
                    headers = mapOf(
                        "Accept" to "text/html,application/xhtml+xml,*/*",
                        "Accept-Language" to TRANSLATE_ACCEPT_LANGUAGE,
                        "User-Agent" to TRANSLATE_USER_AGENT
                    )
                ).use { response ->
                    if (response.responseCode == 429) {
                        throw TranslationRateLimitedException("Translation rate limited (HTTP 429)")
                    }
                    check(response.responseCode in 200..299) { "Translation request failed (${response.responseCode})" }
                    response.inputStream?.use {
                        it.readBoundedBytes(MAX_TRANSLATION_HTML_BYTES).toString(Charsets.UTF_8)
                    } ?: error("Translation response was empty")
                }
                val resultHtml = RESULT_CONTAINER_REGEX.find(page)?.groupValues?.get(1)
                    ?: error("Translation result was missing")
                val translated = JvmHtmlDecoder.unescape(resultHtml).trim()
                if (translated.isNotBlank()) return translated
                error("Translation response did not contain translated text")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (rateLimited: TranslationRateLimitedException) {
                throw rateLimited
            } catch (error: Exception) {
                lastError = error
                if (attempt < 2) delay(500L * (attempt + 1))
            }
        }
        throw lastError ?: error("Translation failed")
    }

    private suspend fun translateViaGtx(
        text: String,
        targetLanguage: String,
        sourceLanguage: String
    ): String {
        val url = "https://translate.googleapis.com/translate_a/single".toHttpUrl().newBuilder()
            .addQueryParameter("client", "gtx")
            .addQueryParameter("sl", sourceLanguage)
            .addQueryParameter("tl", targetLanguage)
            .addQueryParameter("dt", "t")
            .addQueryParameter("q", text)
            .build()
            .toString()
        var lastError: Exception? = null
        repeat(2) { attempt ->
            try {
                val body = networkStack.execute(
                    url,
                    headers = mapOf(
                        "Accept" to "application/json,*/*",
                        "Accept-Language" to TRANSLATE_ACCEPT_LANGUAGE,
                        "User-Agent" to TRANSLATE_USER_AGENT
                    )
                ).use { response ->
                    if (response.responseCode == 429) {
                        throw TranslationRateLimitedException("Translation rate limited (HTTP 429)")
                    }
                    check(response.responseCode in 200..299) { "Translation request failed (${response.responseCode})" }
                    response.inputStream?.use {
                        it.readBoundedBytes(MAX_TRANSLATION_HTML_BYTES).toString(Charsets.UTF_8)
                    } ?: error("Translation response was empty")
                }
                val segments = JSONArray(body).optJSONArray(0)
                    ?: error("Translation response was missing segments")
                val out = StringBuilder()
                for (i in 0 until segments.length()) {
                    val part = segments.optJSONArray(i)?.optString(0).orEmpty()
                    if (part.isNotEmpty()) out.append(part)
                }
                val translated = out.toString().trim()
                if (translated.isNotBlank()) return translated
                error("Translation response did not contain translated text")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (rateLimited: TranslationRateLimitedException) {
                throw rateLimited
            } catch (error: Exception) {
                lastError = error
                if (attempt == 0) delay(BATCH_DELAY_MS)
            }
        }
        throw lastError ?: error("Translation failed")
    }

    private fun splitAtWordBoundaries(text: String, limit: Int): List<String> {
        val chunks = mutableListOf<String>()
        var start = 0
        while (start < text.length) {
            var end = (start + limit).coerceAtMost(text.length)
            if (end < text.length) {
                val boundary = text.lastIndexOf(' ', end)
                if (boundary > start) end = boundary + 1
            }
            chunks += text.substring(start, end)
            start = end
        }
        return chunks
    }

    private fun sha256(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        val chars = CharArray(digest.size * 2)
        digest.forEachIndexed { index, byte ->
            val v = byte.toInt() and 0xFF
            chars[index * 2] = HEX_DIGITS[v ushr 4]
            chars[index * 2 + 1] = HEX_DIGITS[v and 0x0F]
        }
        return String(chars)
    }

    private fun pruneSubtitleCache() {
        synchronized(pruneLock) {
            runCatching {
                val cacheSizeMb = cacheSizeMbProvider().coerceIn(5, 150)
                val maxBytes = (cacheSizeMb * 5L / 100L).coerceAtLeast(1L) * 1024L * 1024L
                val maxFiles = (cacheSizeMb * 30 / 100).coerceIn(5, 45)
                val now = System.currentTimeMillis()
                val files = translatedSubtitleDirectory.listFiles()
                    ?.filter { it.isFile && !it.name.endsWith(".tmp") }
                    .orEmpty()
                val kept = ArrayList<File>(files.size)
                var totalBytes = 0L
                for (file in files) {
                    if (now - file.lastModified() > MAX_SUBTITLE_CACHE_AGE_MS) {
                        file.delete()
                    } else {
                        kept += file
                        totalBytes += file.length()
                    }
                }
                if (kept.size <= maxFiles && totalBytes <= maxBytes) return
                kept.sortBy(File::lastModified)
                var remainingCount = kept.size
                for (file in kept) {
                    if (remainingCount <= maxFiles && totalBytes <= maxBytes) break
                    val size = file.length()
                    if (file.delete()) {
                        remainingCount--
                        totalBytes -= size
                    }
                }
            }
        }
    }

    private data class AssDialogueEntry(
        val linePrefix: String,
        val fields: MutableList<String>,
        val textIndex: Int,
        val originalText: String,
        val safeText: String,
        val protectedTokens: List<Pair<String, String>>
    )
    private data class CueBlock(val raw: String, val cue: CueContent?)
    private data class CueContent(val headerLines: List<String>, val caption: String)

    private companion object {
        const val TRANSLATE_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/136.0.0.0 Safari/537.36"
        const val TRANSLATE_ACCEPT_LANGUAGE = "en-US,en;q=0.9"
        const val MAX_BATCH_CHARS = 1200
        const val MAX_BATCH_ENCODED_CHARS = 1800
        const val BATCH_DELAY_MS = 800L
        const val MOBILE_COOLDOWN_MS = 10L * 60L * 1000L
        const val MAX_SUBTITLE_BYTES = 4 * 1024 * 1024
        const val MAX_TRANSLATION_HTML_BYTES = 2 * 1024 * 1024
        const val MAX_SUBTITLE_CACHE_AGE_MS = 7L * 24 * 60 * 60 * 1000
        val HEX_DIGITS = "0123456789abcdef".toCharArray()
        val BLANK_LINE_REGEX = Regex("\n[ \t]*\n+")
        val ASS_TAG_REGEX = Regex("\\{[^}]*\\}|\\\\[Nn]")
        val RESULT_CONTAINER_REGEX = Regex(
            "<div[^>]*class=[\"'][^\"']*result-container[^\"']*[\"'][^>]*>(.*?)</div>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
    }
}
