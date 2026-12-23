package com.paregi.animetv.jvm

import com.paregi.animetv.domain.LiveSubtitleCue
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
import org.json.JSONException
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

/** Uses Google Translate for summaries and soft subtitles with disk caching and cooldowns. */
class JvmTranslationRepository(
    private val cacheDir: File,
    private val networkStack: JvmNetworkStack,
    private val cacheSizeMbProvider: () -> Int = { 100 },
    private val logger: JvmLogger = NoOpJvmLogger
) : TranslationRepository {
    private val translatedSubtitleDirectory = cacheDir.resolve("translated-subtitles")
    private val subtitleKeyLocks = mutableMapOf<String, SubtitleKeyLock>()
    private val pruneLock = Any()
    private val paceMutex = Mutex()
    private val nextRequestAllowedNs = AtomicLong(System.nanoTime())
    private val mobileCooldownUntilNs = AtomicLong(System.nanoTime())
    private val gtxCooldownUntilNs = AtomicLong(System.nanoTime())

    private class SubtitleKeyLock(
        val mutex: Mutex,
        var references: Int = 0
    )

    private class MobileFallbackException(
        val reason: String,
        val cooldownMs: Long
    ) : Exception(reason)

    private class MissingResultContainerException(message: String) : IllegalStateException(message)

    private class GtxServiceUnavailableException(
        message: String,
        val cooldownMs: Long
    ) : IllegalStateException(message)

    private data class ProtectedToken(
        val marker: String,
        val regex: Regex,
        val original: String
    )

    private data class ProtectedText(
        val safeText: String,
        val leadingWs: String,
        val trailingWs: String,
        val tokens: List<ProtectedToken>
    )

    private data class CueStats(var fallbackCount: Int = 0)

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
                val now = System.currentTimeMillis()
                translatedSubtitleDirectory.listFiles()?.forEach { file ->
                    if (!file.isFile) return@forEach
                    if (!file.name.endsWith(".tmp") || now - file.lastModified() > STALE_TMP_AGE_MS) {
                        file.delete()
                    }
                }
            }.onFailure { error ->
                logger.warn(TAG, "Failed to clear subtitle cache", error)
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
            for (chunk in splitAtSafeBoundaries(text, TEXT_CHUNK_CHAR_LIMIT, MAX_BATCH_ENCODED_CHARS)) {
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
    ): SubtitleTrack? = translateSubtitle(track, headers, targetLanguage) {}

    override suspend fun translateSubtitle(
        track: SubtitleTrack,
        headers: Map<String, String>,
        targetLanguage: String,
        onProgress: suspend (List<LiveSubtitleCue>) -> Unit
    ): SubtitleTrack? = withContext(Dispatchers.IO) {
        if (targetLanguage.isBlank()) {
            logger.warn(TAG, "Skipped subtitle translation: blank target language")
            return@withContext null
        }
        val initialFormat = resolveSubtitleFormat(track.url, track.mimeType)
        if (initialFormat == null) {
            logger.warn(
                TAG,
                "Skipped subtitle translation: unsupported format (ext=${extractExtension(track.url)}, mime=${track.mimeType})"
            )
            return@withContext null
        }
        if (!translatedSubtitleDirectory.isDirectory &&
            !translatedSubtitleDirectory.mkdirs() &&
            !translatedSubtitleDirectory.isDirectory
        ) {
            logger.warn(TAG, "Skipped subtitle translation: could not create cache directory")
            return@withContext null
        }
        val sourceLanguage = resolveSourceLanguage(track.language)
        val cacheKey = sha256("${resolveSubtitleCacheKey(track)}\n$sourceLanguage\n$targetLanguage")
        val preferredExts = when (initialFormat) {
            "ass" -> listOf("ass", "vtt", "ssa")
            "ssa" -> listOf("ssa", "ass", "vtt")
            else -> listOf("vtt", "ass", "ssa")
        }
        var targetFile = translatedSubtitleDirectory.resolve("$cacheKey.${preferredExts.first()}")
        val keyLock = acquireSubtitleKeyLock(cacheKey)
        try {
            val ready = keyLock.mutex.withLock {
                val cachedFile = preferredExts
                    .asSequence()
                    .map { translatedSubtitleDirectory.resolve("$cacheKey.$it") }
                    .firstOrNull { it.isFile && it.length() > 0L }
                if (cachedFile != null) {
                    targetFile = cachedFile
                    cachedFile.setLastModified(System.currentTimeMillis())
                    logger.info(TAG, "Cache hit ($sourceLanguage->$targetLanguage, ${cachedFile.name}, ${cachedFile.length()}B)")
                    true
                } else {
                    val startedNs = System.nanoTime()
                    logger.info(TAG, "Cache miss ($sourceLanguage->$targetLanguage, fmt=$initialFormat)")
                    val requestHeaders = buildSubtitleRequestHeaders(headers)
                    val rawBytes = networkStack.execute(
                        url = track.url,
                        headers = requestHeaders,
                        connectTimeoutMs = SUBTITLE_CONNECT_TIMEOUT_MS,
                        readTimeoutMs = SUBTITLE_READ_TIMEOUT_MS,
                        bypassDiskCache = true,
                        callTimeoutMs = SUBTITLE_CALL_TIMEOUT_MS
                    ).use { response ->
                        check(response.responseCode in 200..299) { "Subtitle request failed (${response.responseCode})" }
                        response.inputStream?.use {
                            it.readBoundedBytes(MAX_SUBTITLE_BYTES)
                        } ?: error("Subtitle response was empty")
                    }
                    val document = decodeSubtitleBytes(rawBytes)
                    val isAssDocument = detectAssDocument(document, initialFormat)
                    val resolvedExt = if (isAssDocument) {
                        if (initialFormat == "ssa") "ssa" else "ass"
                    } else {
                        "vtt"
                    }
                    logger.info(TAG, "Fetched subtitle (${rawBytes.size}B, detected=$resolvedExt)")
                    val resolvedFile = translatedSubtitleDirectory.resolve("$cacheKey.$resolvedExt")
                    val translatedDocument = translateSubtitleDocument(
                        document = document,
                        extension = resolvedExt,
                        sourceLanguage = sourceLanguage,
                        targetLanguage = targetLanguage,
                        onProgress = onProgress
                    ) ?: return@withLock false
                    val tempFile = translatedSubtitleDirectory.resolve("${resolvedFile.name}.tmp")
                    try {
                        tempFile.writeText(translatedDocument, Charsets.UTF_8)
                        if (!tempFile.renameTo(resolvedFile)) {
                            try {
                                tempFile.copyTo(resolvedFile, overwrite = true)
                            } catch (copyError: Exception) {
                                runCatching { resolvedFile.delete() }
                                throw copyError
                            }
                        }
                    } finally {
                        runCatching { tempFile.delete() }
                    }
                    targetFile = resolvedFile
                    pruneSubtitleCache(protectedFile = resolvedFile)
                    val elapsedMs = (System.nanoTime() - startedNs) / 1_000_000L
                    logger.info(
                        TAG,
                        "Completed translation ($sourceLanguage->$targetLanguage, ${resolvedFile.extension}, ${resolvedFile.length()}B, ${elapsedMs}ms)"
                    )
                    true
                }
            }
            if (!ready) {
                logger.warn(TAG, "Subtitle file had no translatable cues (${redactUrl(track.url)})")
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

    private fun buildSubtitleRequestHeaders(headers: Map<String, String>): Map<String, String> =
        LinkedHashMap<String, String>(headers.size + 2).apply {
            putAll(headers)
            if (keys.none { it.equals("Accept", ignoreCase = true) }) {
                put("Accept", "text/vtt, application/x-subrip, text/plain, */*")
            }
            if (keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                put("User-Agent", TRANSLATE_USER_AGENT)
            }
        }

    private fun extractExtension(url: String): String =
        url.substringBefore('?').substringBefore('#').substringAfterLast('.', "").lowercase(Locale.ROOT)

    private fun resolveSubtitleFormat(url: String, mimeType: String?): String? {
        val ext = extractExtension(url)
        if (ext in SUPPORTED_EXTENSIONS) return ext
        val mime = mimeType?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return when {
            mime.contains("vtt") -> "vtt"
            mime.contains("x-ssa") || mime == "text/ssa" || mime.endsWith("/ssa") -> "ssa"
            mime.contains("x-ass") || mime == "text/ass" || mime.endsWith("/ass") -> "ass"
            mime.contains("subrip") || mime.endsWith("/srt") -> "srt"
            else -> null
        }
    }

    private fun decodeSubtitleBytes(bytes: ByteArray): String = when {
        bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ->
            String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
            String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() ->
            String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        else -> String(bytes, Charsets.UTF_8)
    }

    private fun detectAssDocument(document: String, format: String): Boolean {
        val trimmedDocument = document.trimStart { it.isWhitespace() || it == '\uFEFF' }
        if (trimmedDocument.startsWith("WEBVTT", ignoreCase = true)) return false
        if (format == "ass" || format == "ssa") return true
        val firstHeader = trimmedDocument.lineSequence()
            .map(String::trim)
            .filter { it.isNotEmpty() && !it.startsWith(";") }
            .take(16)
            .firstOrNull()
        return firstHeader != null && (
            firstHeader.equals("[Script Info]", ignoreCase = true) ||
                firstHeader.equals("[Events]", ignoreCase = true) ||
                firstHeader.equals("[V4+ Styles]", ignoreCase = true) ||
                firstHeader.equals("[V4 Styles]", ignoreCase = true)
            )
    }

    private fun resolveSubtitleCacheKey(track: SubtitleTrack): String {
        val parsed = track.url.toHttpUrlOrNull()
        if (parsed != null && parsed.host == "127.0.0.1" && parsed.encodedPath.startsWith("/proxy/")) {
            val upstream = parsed.queryParameter("url")?.takeIf(String::isNotBlank)
            val strippedUpstream = upstream?.let(::stripVolatileQueryParams)
            if (parsed.queryParameter("cn") != null &&
                track.id.isNotBlank() &&
                !track.id.contains("://")
            ) {
                // Scope track.id with upstream host/path to prevent cross-episode collisions on relative IDs.
                val upstreamParsed = strippedUpstream?.toHttpUrlOrNull()
                val upstreamScope = upstreamParsed?.let { "${it.host}${it.encodedPath}" }
                return if (!upstreamScope.isNullOrBlank()) "${track.id}\n$upstreamScope" else track.id
            }
            if (strippedUpstream != null) return strippedUpstream
        }
        return stripVolatileQueryParams(track.url)
    }

    private fun stripVolatileQueryParams(rawUrl: String): String {
        val parsed = rawUrl.toHttpUrlOrNull() ?: return rawUrl.substringBefore('#')
        if (parsed.querySize == 0 && parsed.fragment == null) return rawUrl
        val builder = parsed.newBuilder().fragment(null)
        parsed.queryParameterNames
            .filter { it.lowercase(Locale.ROOT) in VOLATILE_QUERY_PARAMS }
            .forEach { builder.removeAllQueryParameters(it) }
        return builder.build().toString()
    }

    private fun redactUrl(url: String): String =
        url.substringBefore('?').substringBefore('#')

    private suspend fun translateSubtitleDocument(
        document: String,
        extension: String,
        sourceLanguage: String,
        targetLanguage: String,
        onProgress: suspend (List<LiveSubtitleCue>) -> Unit
    ): String? {
        val cleanDocument = document.trimStart('\uFEFF').replace("\r\n", "\n").replace("\r", "\n")
        if (extension == "ass" || extension == "ssa") {
            return translateAssDocument(cleanDocument, sourceLanguage, targetLanguage, onProgress)
        }
        val trimmedDoc = cleanDocument.trimStart { it.isWhitespace() || it == '\uFEFF' }
        val hasWebVttHeader = trimmedDoc.startsWith("WEBVTT", ignoreCase = true)
        val normalizedDoc = if (hasWebVttHeader) trimmedDoc else cleanDocument
        val blocks = normalizedDoc.split(BLANK_LINE_REGEX)
        val cueBlocks = blocks.map { block ->
            val firstLine = block.lineSequence().firstOrNull()?.trimStart().orEmpty()
            if (firstLine == "NOTE" || firstLine.startsWith("NOTE ") || firstLine.startsWith("NOTE\t") ||
                firstLine == "STYLE" || firstLine == "REGION"
            ) {
                return@map CueBlock(block, null)
            }
            val lines = block.split('\n')
            val timestampIndex = lines.indexOfFirst { it.contains("-->") }
            if (timestampIndex < 0 || timestampIndex == lines.lastIndex) return@map CueBlock(block, null)
            val caption = lines.drop(timestampIndex + 1).joinToString("\n")
            if (VTT_INLINE_TAG_REGEX.replace(caption, "").isBlank()) return@map CueBlock(block, null)
            CueBlock(block, CueContent(lines.take(timestampIndex + 1), caption, protectTags(caption, VTT_INLINE_TAG_REGEX)))
        }
        val cueContents = cueBlocks.mapNotNull { it.cue }
        if (cueContents.isEmpty()) return null
        val liveCues = ArrayList<LiveSubtitleCue>(cueContents.size)
        val cueToLiveIndex = IntArray(cueContents.size) { -1 }
        cueContents.forEachIndexed { idx, cue ->
            val range = cue.headerLines.firstOrNull { it.contains("-->") }?.let(::parseVttTimestampRange)
            val text = stripLiveCueMarkup(cue.originalCaption, isAss = false)
            if (range != null && text.isNotBlank()) {
                cueToLiveIndex[idx] = liveCues.size
                liveCues += LiveSubtitleCue(range.first, range.second, text)
            }
        }
        if (liveCues.isNotEmpty()) onProgress(liveCues.toList())
        val translatedCaptions = translateCueCaptions(
            captions = cueContents.map { it.protectedText.safeText },
            sourceLanguage = sourceLanguage,
            targetLanguage = targetLanguage,
            format = extension,
            onBatchDone = { range, parts ->
                var changed = false
                parts.forEachIndexed { offset, rawTranslated ->
                    val cueIdx = range.first + offset
                    val liveIdx = cueToLiveIndex[cueIdx]
                    if (liveIdx >= 0) {
                        val cue = cueContents[cueIdx]
                        val restored = restoreTags(rawTranslated, cue.originalCaption, cue.protectedText)
                        val liveText = stripLiveCueMarkup(restored, isAss = false)
                        if (liveText.isNotBlank()) {
                            val existing = liveCues[liveIdx]
                            liveCues[liveIdx] = existing.copy(text = liveText)
                            changed = true
                        }
                    }
                }
                if (changed) onProgress(liveCues.toList())
            }
        )
        var translatedIndex = 0
        var revertedCount = 0
        val result = cueBlocks.map { cueBlock ->
            val cue = cueBlock.cue ?: return@map cueBlock.raw
            val rawTranslated = translatedCaptions[translatedIndex++]
            val restored = restoreTags(rawTranslated, cue.originalCaption, cue.protectedText)
            if (restored === cue.originalCaption && cue.protectedText.tokens.isNotEmpty()) revertedCount++
            (cue.headerLines.map { line ->
                if (line.contains("-->")) line.replace(',', '.') else line
            } + restored.split('\n')).joinToString("\n")
        }
        if (revertedCount > 0) {
            logger.warn(TAG, "Reverted $revertedCount/${cueContents.size} $extension cues due to lost inline tags")
        }
        val joined = result.joinToString("\n\n").trimEnd() + "\n"
        return when {
            hasWebVttHeader && joined.startsWith("WEBVTT", ignoreCase = true) -> "WEBVTT" + joined.substring(6)
            else -> "WEBVTT\n\n$joined"
        }
    }

    private suspend fun translateAssDocument(
        document: String,
        sourceLanguage: String,
        targetLanguage: String,
        onProgress: suspend (List<LiveSubtitleCue>) -> Unit
    ): String? {
        var inEvents = false
        var format = emptyList<String>()
        val rawLines = document.split('\n')
        val parsedEntries = ArrayList<Any>(rawLines.size)
        val dialogueEntries = ArrayList<AssDialogueEntry>()
        val liveCues = ArrayList<LiveSubtitleCue>()
        val entryToLiveIndex = ArrayList<Int>()
        var skippedDrawings = 0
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
                format = trimmed.substringAfter(':').split(',').map { it.trim().lowercase(Locale.ROOT) }
                parsedEntries += line
                continue
            }
            if (!trimmed.startsWith("Dialogue:", ignoreCase = true)) {
                parsedEntries += line
                continue
            }
            val effectiveFormat = if (format.isNotEmpty()) format else DEFAULT_ASS_FORMAT
            val colonIndex = line.indexOf(':')
            val fields = line.substring(colonIndex + 1).split(',', limit = effectiveFormat.size).toMutableList()
            val textIndex = effectiveFormat.indexOf("text").takeIf { it >= 0 } ?: fields.lastIndex
            if (textIndex !in fields.indices) {
                parsedEntries += line
                continue
            }
            val originalText = fields[textIndex]
            val protectedResult = protectAssText(originalText)
            if (protectedResult == null) {
                parsedEntries += line
                continue
            }
            if (protectedResult.second) {
                skippedDrawings++
                parsedEntries += line
                continue
            }
            val entry = AssDialogueEntry(
                linePrefix = line.substring(0, colonIndex + 1),
                fields = fields,
                textIndex = textIndex,
                originalText = originalText,
                protectedText = protectedResult.first
            )
            val startIdx = effectiveFormat.indexOf("start").takeIf { it >= 0 } ?: 1
            val endIdx = effectiveFormat.indexOf("end").takeIf { it >= 0 } ?: 2
            val startMs = fields.getOrNull(startIdx)?.let(::parseAssTimestampMs)
            val endMs = fields.getOrNull(endIdx)?.let(::parseAssTimestampMs)
            val liveText = stripLiveCueMarkup(originalText, isAss = true)
            if (startMs != null && endMs != null && endMs > startMs && liveText.isNotBlank()) {
                entryToLiveIndex += liveCues.size
                liveCues += LiveSubtitleCue(startMs, endMs, liveText)
            } else {
                entryToLiveIndex += -1
            }
            parsedEntries += entry
            dialogueEntries += entry
        }
        if (skippedDrawings > 0) {
            logger.info(TAG, "Skipped $skippedDrawings ASS vector drawing dialogue lines")
        }
        if (dialogueEntries.isEmpty()) return null
        if (liveCues.isNotEmpty()) onProgress(liveCues.toList())

        val translatedCaptions = translateCueCaptions(
            captions = dialogueEntries.map { it.protectedText.safeText },
            sourceLanguage = sourceLanguage,
            targetLanguage = targetLanguage,
            format = "ass",
            onBatchDone = { range, parts ->
                var changed = false
                parts.forEachIndexed { offset, rawTranslated ->
                    val entryIdx = range.first + offset
                    val liveIdx = entryToLiveIndex[entryIdx]
                    if (liveIdx >= 0) {
                        val entry = dialogueEntries[entryIdx]
                        val restored = restoreTags(rawTranslated, entry.originalText, entry.protectedText)
                        val liveText = stripLiveCueMarkup(restored, isAss = true)
                        if (liveText.isNotBlank()) {
                            val existing = liveCues[liveIdx]
                            liveCues[liveIdx] = existing.copy(text = liveText)
                            changed = true
                        }
                    }
                }
                if (changed) onProgress(liveCues.toList())
            }
        )
        var revertedCount = 0
        dialogueEntries.forEachIndexed { index, entry ->
            val restored = restoreTags(translatedCaptions[index], entry.originalText, entry.protectedText)
            if (restored === entry.originalText && entry.protectedText.tokens.isNotEmpty()) revertedCount++
            entry.fields[entry.textIndex] = restored
        }
        if (revertedCount > 0) {
            logger.warn(TAG, "Reverted $revertedCount/${dialogueEntries.size} ASS cues to original due to lost tag tokens")
        }
        return parsedEntries.joinToString("\n") { item ->
            when (item) {
                is String -> item
                is AssDialogueEntry -> item.linePrefix + item.fields.joinToString(",")
                else -> ""
            }
        }
    }

    private fun protectAssText(text: String): Pair<ProtectedText, Boolean>? {
        val leadingWs = text.takeWhile { it.isWhitespace() }
        val trailingWs = text.takeLastWhile { it.isWhitespace() }
        val core = text.trim()
        val tokens = mutableListOf<ProtectedToken>()
        val safeOut = StringBuilder(core.length)
        var drawingMode = false
        var drawingStart = -1
        var sawDrawing = false
        var hasTranslatableText = false
        var pos = 0

        fun appendToken(original: String) {
            val key = encodeTokenIndex(tokens.size)
            val marker = "ZQ${key}QZ"
            val pattern = "z\\s*q\\s*" + key.toCharArray().joinToString("\\s*") + "\\s*q\\s*z"
            tokens += ProtectedToken(marker, Regex(pattern, RegexOption.IGNORE_CASE), original)
            safeOut.append(marker)
        }

        while (pos < core.length) {
            if (drawingMode) {
                val open = core.indexOf('{', pos)
                if (open < 0) {
                    appendToken(core.substring(drawingStart, core.length))
                    drawingMode = false
                    break
                }
                val close = core.indexOf('}', open + 1)
                if (close < 0) {
                    appendToken(core.substring(drawingStart, core.length))
                    drawingMode = false
                    break
                }
                val block = core.substring(open, close + 1)
                var lastP: MatchResult? = null
                for (m in ASS_DRAWING_MODE_REGEX.findAll(block)) lastP = m
                if (lastP != null && lastP.groupValues[1] == "0") {
                    appendToken(core.substring(drawingStart, close + 1))
                    drawingMode = false
                    drawingStart = -1
                }
                pos = close + 1
                continue
            }
            val ch = core[pos]
            if (ch == '{') {
                val close = core.indexOf('}', pos + 1)
                if (close >= 0) {
                    val block = core.substring(pos, close + 1)
                    var lastP: MatchResult? = null
                    for (m in ASS_DRAWING_MODE_REGEX.findAll(block)) lastP = m
                    if (lastP != null && lastP.groupValues[1] != "0") {
                        drawingMode = true
                        drawingStart = pos
                        sawDrawing = true
                    } else {
                        appendToken(block)
                    }
                    pos = close + 1
                    continue
                }
            }
            if (ch == '\\' && pos + 1 < core.length) {
                val next = core[pos + 1]
                if (next == 'N' || next == 'n' || next == 'H' || next == 'h') {
                    appendToken(core.substring(pos, pos + 2))
                    pos += 2
                    continue
                }
            }
            if (!ch.isWhitespace()) hasTranslatableText = true
            safeOut.append(ch)
            pos++
        }
        if (drawingMode && drawingStart >= 0) {
            appendToken(core.substring(drawingStart, core.length))
        }
        if (!hasTranslatableText) {
            return if (sawDrawing) ProtectedText("", leadingWs, trailingWs, tokens) to true else null
        }
        return ProtectedText(safeOut.toString(), leadingWs, trailingWs, tokens) to false
    }

    private fun protectTags(text: String, regex: Regex): ProtectedText {
        val leadingWs = text.takeWhile { it.isWhitespace() }
        val trailingWs = text.takeLastWhile { it.isWhitespace() }
        val core = text.trim()
        val tokens = mutableListOf<ProtectedToken>()
        val safeText = regex.replace(core) { match ->
            val key = encodeTokenIndex(tokens.size)
            val marker = "ZQ${key}QZ"
            val pattern = "z\\s*q\\s*" + key.toCharArray().joinToString("\\s*") + "\\s*q\\s*z"
            tokens += ProtectedToken(marker, Regex(pattern, RegexOption.IGNORE_CASE), match.value)
            marker
        }
        return ProtectedText(safeText, leadingWs, trailingWs, tokens)
    }

    private fun restoreTags(translated: String, originalText: String, protectedText: ProtectedText): String {
        if (protectedText.tokens.isEmpty()) {
            return protectedText.leadingWs + translated.trim() + protectedText.trailingWs
        }
        if (protectedText.tokens.any { !it.regex.containsMatchIn(translated) }) {
            return originalText
        }
        val restoredCore = protectedText.tokens.fold(translated.trim()) { value, token ->
            token.regex.replace(value) { token.original }
        }
        return protectedText.leadingWs + restoredCore + protectedText.trailingWs
    }

    private fun encodeTokenIndex(index: Int): String {
        var n = index
        val base = TOKEN_LETTERS.length
        val out = StringBuilder()
        do {
            out.append(TOKEN_LETTERS[n % base])
            n /= base
        } while (n > 0)
        return out.reverse().toString()
    }

    private fun parseVttTimestampRange(line: String): Pair<Long, Long>? {
        val parts = line.split("-->", limit = 2)
        if (parts.size != 2) return null
        val startMs = parseTimestampTokenMs(parts[0].trim()) ?: return null
        val endToken = parts[1].trim().substringBefore(' ').substringBefore('\t')
        val endMs = parseTimestampTokenMs(endToken) ?: return null
        return if (endMs > startMs) startMs to endMs else null
    }

    private fun parseAssTimestampMs(raw: String): Long? = parseTimestampTokenMs(raw.trim())

    private fun parseTimestampTokenMs(token: String): Long? {
        val normalized = token.replace(',', '.')
        val secAndFrac = normalized.split('.', limit = 2)
        val hms = secAndFrac[0].split(':')
        if (hms.size !in 2..3) return null
        val hours = if (hms.size == 3) hms[0].toLongOrNull() ?: return null else 0L
        val minutes = hms[hms.size - 2].toLongOrNull() ?: return null
        val seconds = hms[hms.size - 1].toLongOrNull() ?: return null
        val fracRaw = secAndFrac.getOrNull(1).orEmpty().takeWhile { it.isDigit() }
        val millis = when (fracRaw.length) {
            0 -> 0L
            1 -> (fracRaw.toLongOrNull() ?: return null) * 100L
            2 -> (fracRaw.toLongOrNull() ?: return null) * 10L
            else -> fracRaw.substring(0, 3).toLongOrNull() ?: return null
        }
        return ((hours * 3600L + minutes * 60L + seconds) * 1000L) + millis
    }

    private fun stripLiveCueMarkup(text: String, isAss: Boolean): String {
        val cleaned = if (isAss) {
            ASS_OVERRIDE_BLOCK_REGEX.replace(text, "")
                .replace("\\N", "\n")
                .replace("\\n", "\n")
                .replace("\\H", " ")
                .replace("\\h", " ")
        } else {
            VTT_INLINE_TAG_REGEX.replace(text, "")
        }
        return cleaned.lineSequence().map(String::trim).filter(String::isNotEmpty).joinToString("\n")
    }

    private suspend fun translateCueCaptions(
        captions: List<String>,
        sourceLanguage: String,
        targetLanguage: String,
        format: String,
        onBatchDone: suspend (IntRange, List<String>) -> Unit = { _, _ -> }
    ): List<String> {
        val batches = mutableListOf<IntRange>()
        var start = 0
        val sepEncoded = estimateEncodedLength(BATCH_SEPARATOR)
        while (start < captions.size) {
            var end = start
            var combinedLength = 0
            var combinedEncoded = 0
            while (end < captions.size) {
                val caption = captions[end]
                val nextLength = caption.length + if (end > start) BATCH_SEPARATOR.length else 0
                val nextEncoded = estimateEncodedLength(caption) + if (end > start) sepEncoded else 0
                if (end > start &&
                    (end - start >= MAX_BATCH_CUES ||
                        combinedLength + nextLength > MAX_BATCH_CHARS ||
                        combinedEncoded + nextEncoded > MAX_BATCH_ENCODED_CHARS)
                ) {
                    break
                }
                combinedLength += nextLength
                combinedEncoded += nextEncoded
                end++
            }
            batches += start until end
            start = end
        }

        val startedNs = System.nanoTime()
        val stats = CueStats()
        val result = MutableList(captions.size) { "" }
        logger.info(
            TAG,
            "Starting translation ($sourceLanguage->$targetLanguage, fmt=$format, cues=${captions.size}, batches=${batches.size}, mobileCooldown=${remainingCooldownMs(mobileCooldownUntilNs) / 1000L}s, gtxCooldown=${remainingCooldownMs(gtxCooldownUntilNs) / 1000L}s)"
        )
        batches.forEachIndexed { batchIndex, range ->
            val chunk = captions.subList(range.first, range.last + 1)
            val prevFallbacks = stats.fallbackCount
            val translatedParts = translateBatchOrBisect(
                chunk = chunk,
                sourceLanguage = sourceLanguage,
                targetLanguage = targetLanguage,
                startIndex = range.first,
                stats = stats
            )
            translatedParts.forEachIndexed { offset, text ->
                result[range.first + offset] = text
            }
            onBatchDone(range, translatedParts)
            val done = batchIndex + 1
            if (done % 5 == 0 || done == batches.size || stats.fallbackCount > prevFallbacks) {
                val elapsedMs = (System.nanoTime() - startedNs) / 1_000_000L
                logger.info(
                    TAG,
                    "Progress $done/${batches.size} batches (${range.last + 1}/${captions.size} cues, fallbacks=${stats.fallbackCount}, ${elapsedMs}ms)"
                )
            }
        }
        return result
    }

    private suspend fun translateBatchOrBisect(
        chunk: List<String>,
        sourceLanguage: String,
        targetLanguage: String,
        startIndex: Int,
        stats: CueStats
    ): List<String> {
        if (chunk.size == 1) {
            return listOf(translateTextInternal(chunk[0], targetLanguage, sourceLanguage))
        }
        val translated = try {
            translateChunk(chunk.joinToString(BATCH_SEPARATOR), targetLanguage, sourceLanguage)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (rateLimited: TranslationRateLimitedException) {
            throw rateLimited
        } catch (error: Exception) {
            stats.fallbackCount++
            logger.warn(
                TAG,
                "Batch of ${chunk.size} cues at #$startIndex failed (${error.javaClass.simpleName}: ${error.message}); bisecting"
            )
            null
        }
        if (translated != null) {
            val parts = translated.split(BATCH_MARKER_SPLIT_REGEX).map(String::trim)
            if (parts.size == chunk.size && parts.indices.all { i -> parts[i].isNotEmpty() || chunk[i].isBlank() }) {
                return parts
            }
            stats.fallbackCount++
            logger.warn(
                TAG,
                "Batch delimiter mismatch at #$startIndex (got ${parts.size}/${chunk.size} parts); bisecting"
            )
        }
        val mid = chunk.size / 2
        val left = translateBatchOrBisect(chunk.subList(0, mid), sourceLanguage, targetLanguage, startIndex, stats)
        val right = translateBatchOrBisect(chunk.subList(mid, chunk.size), sourceLanguage, targetLanguage, startIndex + mid, stats)
        return left + right
    }

    private suspend fun awaitTranslationSlot() {
        paceMutex.withLock {
            val remainingNs = nextRequestAllowedNs.get() - System.nanoTime()
            if (remainingNs > 0L) {
                delay((remainingNs + 999_999L) / 1_000_000L)
            }
            nextRequestAllowedNs.set(System.nanoTime() + BATCH_DELAY_MS * 1_000_000L)
        }
    }

    private fun remainingCooldownMs(targetNs: AtomicLong): Long {
        val remainingNs = targetNs.get() - System.nanoTime()
        return if (remainingNs > 0L) (remainingNs + 999_999L) / 1_000_000L else 0L
    }

    private fun extendCooldown(targetNs: AtomicLong, durationMs: Long) {
        val candidate = System.nanoTime() + durationMs * 1_000_000L
        while (true) {
            val current = targetNs.get()
            if (current - candidate >= 0L) return
            if (targetNs.compareAndSet(current, candidate)) return
        }
    }

    private fun parseRetryAfterMs(response: NetworkResponse, defaultMs: Long): Long {
        val raw = response.getHeaderField("Retry-After")?.trim()?.toLongOrNull() ?: return defaultMs
        if (raw < 0L) return defaultMs
        val clampedSeconds = raw.coerceAtMost(MAX_RETRY_AFTER_MS / 1000L)
        return (clampedSeconds * 1000L).coerceIn(MIN_RETRY_AFTER_MS, MAX_RETRY_AFTER_MS)
    }

    private fun isSorryUrl(url: String?): Boolean =
        url?.contains("/sorry", ignoreCase = true) == true

    private fun looksLikeCaptchaBody(body: String): Boolean =
        body.contains("/sorry/", ignoreCase = true) || body.contains("unusual traffic", ignoreCase = true)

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
        val norm = trackLanguage.trim().lowercase(Locale.ROOT)
        return if (norm == "en" || norm.startsWith("en-")) "en" else "auto"
    }

    private suspend fun translateChunk(
        text: String,
        targetLanguage: String,
        sourceLanguage: String
    ): String {
        if (remainingCooldownMs(mobileCooldownUntilNs) == 0L) {
            try {
                return translateViaMobileWeb(text, targetLanguage, sourceLanguage)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (fallback: MobileFallbackException) {
                extendCooldown(mobileCooldownUntilNs, fallback.cooldownMs)
                logger.warn(
                    TAG,
                    "Google /m unavailable (${fallback.reason}); cooling down ${fallback.cooldownMs / 1000L}s and falling back to translate_a/single"
                )
            } catch (error: Exception) {
                extendCooldown(mobileCooldownUntilNs, MOBILE_TRANSIENT_COOLDOWN_MS)
                logger.warn(
                    TAG,
                    "Google /m failed (${error.javaClass.simpleName}: ${error.message}); falling back to translate_a/single"
                )
            }
        }
        val gtxRemaining = remainingCooldownMs(gtxCooldownUntilNs)
        if (gtxRemaining > 0L) {
            throw TranslationRateLimitedException("Translation rate limited (gtx cooldown ${(gtxRemaining + 999L) / 1000L}s)")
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
                awaitTranslationSlot()
                val page = networkStack.execute(
                    url = url,
                    headers = mapOf(
                        "Accept" to "text/html,application/xhtml+xml,*/*",
                        "Accept-Language" to TRANSLATE_ACCEPT_LANGUAGE,
                        "User-Agent" to TRANSLATE_USER_AGENT
                    ),
                    connectTimeoutMs = REQUEST_CONNECT_TIMEOUT_MS,
                    readTimeoutMs = REQUEST_READ_TIMEOUT_MS,
                    bypassDiskCache = true,
                    callTimeoutMs = REQUEST_CALL_TIMEOUT_MS
                ).use { response ->
                    val code = response.responseCode
                    if (code == 429) {
                        throw MobileFallbackException("HTTP 429", parseRetryAfterMs(response, MOBILE_COOLDOWN_MS))
                    }
                    if (isSorryUrl(response.finalUrl)) {
                        throw MobileFallbackException("/sorry redirect", MOBILE_COOLDOWN_MS)
                    }
                    if (code == 403 || code == 503) {
                        throw MobileFallbackException("HTTP $code", parseRetryAfterMs(response, MOBILE_COOLDOWN_MS))
                    }
                    check(code in 200..299) { "Translation request failed ($code)" }
                    response.inputStream?.use {
                        it.readBoundedBytes(MAX_TRANSLATION_HTML_BYTES).toString(Charsets.UTF_8)
                    } ?: error("Translation response was empty")
                }
                val resultHtml = RESULT_CONTAINER_REGEX.find(page)?.groupValues?.get(1)
                    ?: run {
                        if (looksLikeCaptchaBody(page)) {
                            throw MobileFallbackException("CAPTCHA body", MOBILE_COOLDOWN_MS)
                        }
                        throw MissingResultContainerException("Translation result was missing")
                    }
                val translated = JvmHtmlDecoder.unescape(resultHtml).trim()
                if (translated.isNotBlank()) return translated
                error("Translation response did not contain translated text")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (fallback: MobileFallbackException) {
                throw fallback
            } catch (error: Exception) {
                lastError = error
                logger.warn(TAG, "Google /m attempt ${attempt + 1}/3 failed: ${error.javaClass.simpleName}: ${error.message}")
                if (attempt < 2) delay(500L * (attempt + 1))
            }
        }
        if (lastError is MissingResultContainerException) {
            throw MobileFallbackException("missing result-container", MOBILE_COOLDOWN_MS)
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
                awaitTranslationSlot()
                val body = networkStack.execute(
                    url = url,
                    headers = mapOf(
                        "Accept" to "application/json,*/*",
                        "Accept-Language" to TRANSLATE_ACCEPT_LANGUAGE,
                        "User-Agent" to TRANSLATE_USER_AGENT
                    ),
                    connectTimeoutMs = REQUEST_CONNECT_TIMEOUT_MS,
                    readTimeoutMs = REQUEST_READ_TIMEOUT_MS,
                    bypassDiskCache = true,
                    callTimeoutMs = REQUEST_CALL_TIMEOUT_MS
                ).use { response ->
                    val code = response.responseCode
                    if (code == 429) {
                        val cooldownMs = parseRetryAfterMs(response, GTX_COOLDOWN_MS)
                        extendCooldown(gtxCooldownUntilNs, cooldownMs)
                        logger.warn(TAG, "Google gtx returned 429; cooling down ${cooldownMs / 1000L}s")
                        throw TranslationRateLimitedException("Translation rate limited (HTTP 429)")
                    }
                    if (isSorryUrl(response.finalUrl)) {
                        extendCooldown(gtxCooldownUntilNs, GTX_COOLDOWN_MS)
                        logger.warn(TAG, "Google gtx redirected to /sorry; cooling down ${GTX_COOLDOWN_MS / 1000L}s")
                        throw TranslationRateLimitedException("Translation CAPTCHA redirect (/sorry)")
                    }
                    if (code == 403) {
                        val cooldownMs = parseRetryAfterMs(response, GTX_COOLDOWN_MS)
                        extendCooldown(gtxCooldownUntilNs, cooldownMs)
                        logger.warn(TAG, "Google gtx returned 403; cooling down ${cooldownMs / 1000L}s")
                        throw TranslationRateLimitedException("Translation blocked (HTTP 403)")
                    }
                    if (code == 503) {
                        throw GtxServiceUnavailableException(
                            "Translation unavailable (HTTP 503)",
                            parseRetryAfterMs(response, GTX_TRANSIENT_COOLDOWN_MS)
                        )
                    }
                    check(code in 200..299) { "Translation request failed ($code)" }
                    val contentType = response.getHeaderField("Content-Type")?.lowercase(Locale.ROOT)
                    val payload = response.inputStream?.use {
                        it.readBoundedBytes(MAX_TRANSLATION_HTML_BYTES).toString(Charsets.UTF_8)
                    } ?: error("Translation response was empty")
                    if (contentType != null && contentType.contains("text/html")) {
                        extendCooldown(gtxCooldownUntilNs, GTX_COOLDOWN_MS)
                        val reason = if (looksLikeCaptchaBody(payload)) "CAPTCHA HTML" else "unexpected HTML ($contentType)"
                        logger.warn(TAG, "Google gtx returned $reason; cooling down ${GTX_COOLDOWN_MS / 1000L}s")
                        throw TranslationRateLimitedException("Translation returned $reason")
                    }
                    payload
                }
                val segments = JSONArray(body).optJSONArray(0)
                    ?: error("Translation response was missing segments")
                val out = StringBuilder()
                for (i in 0 until segments.length()) {
                    val segment = segments.optJSONArray(i) ?: continue
                    if (!segment.isNull(0)) {
                        val part = segment.optString(0)
                        if (part.isNotEmpty()) out.append(part)
                    }
                }
                val translated = out.toString().trim()
                if (translated.isNotBlank()) return translated
                error("Translation response did not contain translated text")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (rateLimited: TranslationRateLimitedException) {
                throw rateLimited
            } catch (jsonError: JSONException) {
                lastError = jsonError
                logger.warn(TAG, "Google gtx invalid JSON on attempt ${attempt + 1}/2: ${jsonError.message}")
            } catch (error: Exception) {
                lastError = error
                logger.warn(TAG, "Google gtx attempt ${attempt + 1}/2 failed: ${error.javaClass.simpleName}: ${error.message}")
            }
        }
        val gtxUnavailable = lastError as? GtxServiceUnavailableException
        if (gtxUnavailable != null) {
            extendCooldown(gtxCooldownUntilNs, gtxUnavailable.cooldownMs)
            logger.warn(TAG, "Google gtx stayed 503 after retries; cooling down ${gtxUnavailable.cooldownMs / 1000L}s")
            throw TranslationRateLimitedException(gtxUnavailable.message ?: "Translation unavailable (HTTP 503)")
        }
        throw lastError ?: error("Translation failed")
    }

    private fun splitAtSafeBoundaries(text: String, charLimit: Int, encodedLimit: Int): List<String> {
        val chunks = mutableListOf<String>()
        var start = 0
        while (start < text.length) {
            var end = start
            var encoded = 0
            while (end < text.length && end - start < charLimit) {
                val cp = Character.codePointAt(text, end)
                val cpLen = Character.charCount(cp)
                val cpEncoded = estimateEncodedLength(text.substring(end, end + cpLen))
                if (end > start && encoded + cpEncoded > encodedLimit) break
                encoded += cpEncoded
                end += cpLen
            }
            if (end < text.length) {
                val wsBoundary = findLastWhitespace(text, start, end)
                if (wsBoundary > start) {
                    end = wsBoundary + 1
                } else {
                    end = avoidSplittingProtectedToken(text, start, end)
                }
            }
            if (end <= start) end = (start + 1).coerceAtMost(text.length)
            chunks += text.substring(start, end)
            start = end
        }
        return chunks
    }

    private fun findLastWhitespace(text: String, start: Int, end: Int): Int {
        for (i in (end - 1) downTo (start + 1)) {
            val ch = text[i]
            if (ch == ' ' || ch == '\n' || ch == '\t') return i
        }
        return -1
    }

    private fun avoidSplittingProtectedToken(text: String, start: Int, end: Int): Int {
        for (match in PROTECTED_TOKEN_REGEX.findAll(text)) {
            if (match.range.first < end && end <= match.range.last) {
                return if (match.range.first > start) match.range.first else match.range.last + 1
            }
            if (match.range.first >= end) break
        }
        return end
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

    private fun pruneSubtitleCache(protectedFile: File? = null) {
        synchronized(pruneLock) {
            runCatching {
                val cacheSizeMb = cacheSizeMbProvider().coerceIn(5, 150)
                val maxBytes = (cacheSizeMb * 5L / 100L).coerceAtLeast(1L) * 1024L * 1024L
                val maxFiles = (cacheSizeMb * 30 / 100).coerceIn(5, 45)
                val now = System.currentTimeMillis()
                val allFiles = translatedSubtitleDirectory.listFiles()?.filter(File::isFile).orEmpty()
                val kept = ArrayList<File>(allFiles.size)
                var totalBytes = 0L
                for (file in allFiles) {
                    if (file.name.endsWith(".tmp")) {
                        if (now - file.lastModified() > STALE_TMP_AGE_MS) file.delete()
                        continue
                    }
                    if (file != protectedFile && now - file.lastModified() > MAX_SUBTITLE_CACHE_AGE_MS) {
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
                    if (file == protectedFile) continue
                    val size = file.length()
                    if (file.delete()) {
                        remainingCount--
                        totalBytes -= size
                    }
                }
            }.onFailure { error ->
                logger.warn(TAG, "Failed to prune subtitle cache", error)
            }
        }
    }

    private data class AssDialogueEntry(
        val linePrefix: String,
        val fields: MutableList<String>,
        val textIndex: Int,
        val originalText: String,
        val protectedText: ProtectedText
    )

    private data class CueBlock(val raw: String, val cue: CueContent?)

    private data class CueContent(
        val headerLines: List<String>,
        val originalCaption: String,
        val protectedText: ProtectedText
    )

    private companion object {
        const val TAG = "Translation"
        const val TRANSLATE_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/136.0.0.0 Safari/537.36"
        const val TRANSLATE_ACCEPT_LANGUAGE = "en-US,en;q=0.9"
        const val MAX_BATCH_CUES = 6
        const val MAX_BATCH_CHARS = 500
        const val MAX_BATCH_ENCODED_CHARS = 900
        const val TEXT_CHUNK_CHAR_LIMIT = 450
        const val BATCH_DELAY_MS = 800L
        const val MOBILE_COOLDOWN_MS = 10L * 60L * 1000L
        const val MOBILE_TRANSIENT_COOLDOWN_MS = 30L * 1000L
        const val GTX_COOLDOWN_MS = 60L * 1000L
        const val GTX_TRANSIENT_COOLDOWN_MS = 30L * 1000L
        const val MIN_RETRY_AFTER_MS = 15L * 1000L
        const val MAX_RETRY_AFTER_MS = 30L * 60L * 1000L
        const val REQUEST_CONNECT_TIMEOUT_MS = 10_000
        const val REQUEST_READ_TIMEOUT_MS = 12_000
        const val REQUEST_CALL_TIMEOUT_MS = 15_000L
        const val SUBTITLE_CONNECT_TIMEOUT_MS = 10_000
        const val SUBTITLE_READ_TIMEOUT_MS = 15_000
        const val SUBTITLE_CALL_TIMEOUT_MS = 20_000L
        const val MAX_SUBTITLE_BYTES = 4 * 1024 * 1024
        const val MAX_TRANSLATION_HTML_BYTES = 2 * 1024 * 1024
        const val MAX_SUBTITLE_CACHE_AGE_MS = 7L * 24 * 60 * 60 * 1000
        const val STALE_TMP_AGE_MS = 60L * 60 * 1000
        const val BATCH_MARKER = "ZQZXZQ"
        const val BATCH_SEPARATOR = "\n$BATCH_MARKER\n"
        const val TOKEN_LETTERS = "ABCDEFGHIJKLMNPQRSTUVWXYZ"
        val BATCH_MARKER_SPLIT_REGEX = Regex("\\s*z\\s*q\\s*z\\s*x\\s*z\\s*q\\s*", RegexOption.IGNORE_CASE)
        val PROTECTED_TOKEN_REGEX = Regex("ZQ[A-NP-Z]+QZ")
        val HEX_DIGITS = "0123456789abcdef".toCharArray()
        val BLANK_LINE_REGEX = Regex("\n[ \t]*\n+")
        val ASS_DRAWING_MODE_REGEX = Regex("\\\\p([1-9]\\d*|0)")
        val ASS_OVERRIDE_BLOCK_REGEX = Regex("\\{[^}]*\\}")
        val VTT_INLINE_TAG_REGEX = Regex("\\{\\\\an[1-9]\\}|</?[a-zA-Z][^>\\n]*>")
        val RESULT_CONTAINER_REGEX = Regex(
            "<div[^>]*class=[\"'][^\"']*result-container[^\"']*[\"'][^>]*>(.*?)</div>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val DEFAULT_ASS_FORMAT = listOf(
            "layer", "start", "end", "style", "name", "marginl", "marginr", "marginv", "effect", "text"
        )
        val VOLATILE_QUERY_PARAMS = setOf(
            "st", "cn", "fh", "token", "expires", "exp", "sig", "signature",
            "x-amz-signature", "x-amz-credential", "x-amz-date", "x-amz-expires", "x-amz-security-token"
        )
        val SUPPORTED_EXTENSIONS = setOf("vtt", "srt", "ass", "ssa")
    }
}
