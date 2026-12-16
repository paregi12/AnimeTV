package com.paregi.animetv.source.reanime

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.LruCache
import com.paregi.animetv.AndroidNetworkStack
import com.paregi.animetv.AndroidStreamProxy
import com.paregi.animetv.domain.PlaybackChoice
import com.paregi.animetv.domain.PlaybackStreamType
import com.paregi.animetv.domain.SkipRange
import com.paregi.animetv.source.AndroidCatalogApi
import com.paregi.animetv.source.CatalogSource
import com.paregi.animetv.source.shared.SourceRequestJson
import com.paregi.animetv.source.shared.SourceRequestText
import com.paregi.animetv.source.shared.optSourceFlag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL

/** Resolves ReAnime's FlixCloud servers, embed data, tokens, and stream playlists. */
internal class ReAnimePlaybackResolver(
    private val streamProxy: AndroidStreamProxy,
    private val catalogApi: AndroidCatalogApi,
    private val requestText: SourceRequestText,
    private val requestJsonCall: SourceRequestJson,
    private val cacheGeneration: () -> Long = { 0L },
    private val context: Context? = null,
    private val networkStack: AndroidNetworkStack? = null
) {
    private data class MetaCacheKey(val cacheGen: Long, val root: String, val animeId: String)
    private data class CachedMeta(val meta: AnimeMeta, val timestampMs: Long)
    private data class MaskCacheKey(val cacheGen: Long, val scriptUrl: String)
    private data class CachedMask(val mask: ByteArray, val timestampMs: Long)

    private data class AnimeMeta(
        val anilistId: Int,
        val malId: Int,
        val tmdbId: Int,
        val seasonNumber: Int,
        val subbed: Int,
        val dubbed: Int
    )

    private val metaCache = LruCache<MetaCacheKey, CachedMeta>(64)
    private val maskCache = LruCache<MaskCacheKey, CachedMask>(16)

    suspend fun resolvePlayback(
        episodeId: String,
        preferDub: Boolean,
        mirrorIndex: Int,
        subtitleLanguage: String = "",
        requestedStreamType: PlaybackStreamType? = null,
        source: CatalogSource
    ): PlaybackChoice = coroutineScope {
        val splitIndex = episodeId.lastIndexOf('|')
        val animeId = if (splitIndex > 0) episodeId.substring(0, splitIndex) else ""
        val episodeNumber = if (splitIndex > 0 && splitIndex < episodeId.lastIndex) {
            episodeId.substring(splitIndex + 1)
        } else ""
        require(animeId.isNotBlank() && episodeNumber.isNotBlank()) { "Invalid ReAnime episode id" }

        val meta = resolveAnimeMeta(animeId, episodeNumber, source)
        val pathId = if (meta.anilistId > 0) meta.anilistId.toString() else "0"
        val flixUrl = Uri.parse(
            "${source.root}/api/flix/${Uri.encode(pathId)}/${Uri.encode(episodeNumber)}"
        ).buildUpon().apply {
            if (meta.malId > 0) appendQueryParameter("mal", meta.malId.toString())
            if (meta.anilistId <= 0 && meta.tmdbId > 0) {
                appendQueryParameter("tmdb", meta.tmdbId.toString())
                appendQueryParameter("season", meta.seasonNumber.toString())
            }
        }.build().toString()
        val flixReferer = "${source.root}/watch/${Uri.encode(animeId)}?ep=${Uri.encode(episodeNumber)}"
        val flixRoot = requestJson(flixUrl, referer = flixReferer, source = source)
        val flixData = flixRoot.optJSONObject("data") ?: flixRoot
        check(flixData.optBoolean("success", flixRoot.optBoolean("success", false))) {
            "ReAnime did not return any stream servers"
        }
        val serversArray = flixData.optJSONArray("servers") ?: flixRoot.optJSONArray("servers") ?: JSONArray()
        val allServers = (0 until serversArray.length()).mapNotNull { serversArray.optJSONObject(it) }
            .filter { !it.isNull("dataLink") && it.optString("dataLink").isNotBlank() }
        val subServers = allServers.filter { !it.optString("dataType").equals("dub", ignoreCase = true) }
        val dubServers = allServers.filter { it.optString("dataType").equals("dub", ignoreCase = true) }
        val hardSubServers = subServers.filter { it.optSourceFlag("hardsub") }
        val softSubServers = subServers.filter { !it.optSourceFlag("hardsub") }
        val hasHardSub = hardSubServers.isNotEmpty()
        val hasSoftSub = softSubServers.isNotEmpty()
        val hasExplicitSoftSub = softSubServers.any { it.optSourceFlag("softsub") }
        val hasDub = dubServers.isNotEmpty()
        val subStreamLabel = if (hasHardSub) "Hardsub" else "Sub"
        val baseAvailableStreamTypes = buildList {
            if (hasSoftSub) {
                if (hasExplicitSoftSub || hasHardSub) add(PlaybackStreamType.SOFTSUB)
                else add(PlaybackStreamType.SUB)
            }
            if (hasHardSub) add(PlaybackStreamType.SUB)
            if (hasDub) add(PlaybackStreamType.DUB)
        }.distinct()

        val effectiveRequestedType = requestedStreamType ?: when {
            preferDub -> PlaybackStreamType.DUB
            subtitleLanguage.isBlank() || subtitleLanguage.equals("hard", ignoreCase = true) -> PlaybackStreamType.SUB
            else -> null
        }
        val wantDub = when (effectiveRequestedType) {
            PlaybackStreamType.DUB -> true
            PlaybackStreamType.SUB, PlaybackStreamType.SOFTSUB -> false
            null -> preferDub
        }
        val audioServers = if (wantDub) dubServers else subServers
        val preferredServers = when {
            wantDub -> dubServers
            effectiveRequestedType == PlaybackStreamType.SUB && hasHardSub -> hardSubServers
            else -> softSubServers.sortedByDescending { it.optSourceFlag("softsub") }
                .ifEmpty { hardSubServers }
        }
        val hlsCandidates = preferredServers.ifEmpty { audioServers }.ifEmpty { allServers }
        check(hlsCandidates.isNotEmpty()) { "ReAnime did not return any stream servers" }
        val hlsLabels = formatServerLabels(hlsCandidates)
        val ddlPairs = if (networkStack != null) {
            hlsCandidates.indices
                .filter { idx -> FlixCloudDdl.EMBED_AID_REGEX.containsMatchIn(hlsCandidates[idx].optString("dataLink")) }
                .map { idx -> hlsCandidates[idx] to "${hlsLabels[idx]} Download" }
        } else {
            emptyList()
        }
        val ddlCandidates = ddlPairs.map { it.first }
        val serverNames = hlsLabels + ddlPairs.map { it.second }

        val preferDdl = mirrorIndex >= hlsCandidates.size && ddlCandidates.isNotEmpty()
        val orderedAttempts = buildList {
            if (preferDdl) {
                val requestedDdl = (mirrorIndex - hlsCandidates.size).coerceIn(0, ddlCandidates.lastIndex)
                add(true to requestedDdl)
                ddlCandidates.indices.filter { it != requestedDdl }.forEach { add(true to it) }
                hlsCandidates.indices.forEach { add(false to it) }
            } else {
                val requestedHls = mirrorIndex.coerceIn(0, hlsCandidates.lastIndex)
                add(false to requestedHls)
                hlsCandidates.indices.filter { it != requestedHls }.forEach { add(false to it) }
                ddlCandidates.indices.forEach { add(true to it) }
            }
        }

        var lastError: Exception? = null
        for ((isDdl, candidateIdx) in orderedAttempts) {
            try {
                if (isDdl) {
                    return@coroutineScope resolveDdlCandidate(
                        selected = ddlCandidates[candidateIdx],
                        source = source,
                        serverNames = serverNames,
                        selectedServerIndex = hlsCandidates.size + candidateIdx,
                        baseAvailableStreamTypes = baseAvailableStreamTypes,
                        subStreamLabel = subStreamLabel,
                        hasHardSub = hasHardSub,
                        hasExplicitSoftSub = hasExplicitSoftSub
                    )
                } else {
                    return@coroutineScope resolveHlsCandidate(
                        selected = hlsCandidates[candidateIdx],
                        source = source,
                        serverNames = serverNames,
                        selectedServerIndex = candidateIdx,
                        baseAvailableStreamTypes = baseAvailableStreamTypes,
                        subStreamLabel = subStreamLabel,
                        hasHardSub = hasHardSub,
                        hasExplicitSoftSub = hasExplicitSoftSub
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                lastError = error
            }
        }
        throw (lastError ?: IllegalStateException("ReAnime did not return a playable stream"))
    }

    private suspend fun resolveHlsCandidate(
        selected: JSONObject,
        source: CatalogSource,
        serverNames: List<String>,
        selectedServerIndex: Int,
        baseAvailableStreamTypes: List<PlaybackStreamType>,
        subStreamLabel: String,
        hasHardSub: Boolean,
        hasExplicitSoftSub: Boolean
    ): PlaybackChoice = coroutineScope {
        val embedUrl = selected.optString("dataLink").takeIf { it.isNotBlank() }
            ?: error("ReAnime stream server did not include an embed URL")

        val html = request(
            embedUrl,
            accept = "text/html,application/xhtml+xml,*/*",
            referer = FLIXCLOUD_REFERER,
            origin = FLIXCLOUD_ORIGIN,
            source = source
        )
        val maskDeferred = async { resolveXorMask(html, embedUrl, source) }

        val rawEmbed = EMBED_DATA_REGEX.find(html)?.groupValues?.get(1)
            ?: error("FlixCloud embed data was not found")
        val embedData = JSONObject(normalizeJsObjectToJson(rawEmbed))
        val subtitles = ReAnimeSource.subtitles(embedData.optJSONArray("subtitles"))
        val skipRanges = mutableListOf<SkipRange>()
        embedData.optJSONObject("intro_chapter")?.let {
            val start = it.optDouble("start", Double.NaN)
            val end = it.optDouble("end", Double.NaN)
            if (!start.isNaN() && !end.isNaN() && end > start) {
                skipRanges += SkipRange(start, end, SkipRange.Kind.INTRO)
            }
        }
        embedData.optJSONObject("outro_chapter")?.let {
            val start = it.optDouble("start", Double.NaN)
            val end = it.optDouble("end", Double.NaN)
            if (!start.isNaN() && !end.isNaN() && end > start) {
                skipRanges += SkipRange(start, end, SkipRange.Kind.OUTRO)
            }
        }
        embedData.remove("subtitles")
        embedData.remove("intro_chapter")
        embedData.remove("outro_chapter")
        embedData.remove("chapters")

        val tokenJson = requestJson(
            "https://enc-dec.app/api/dec-flixcloud?type=token",
            body = JSONObject().put("data", embedData).toString(),
            referer = "https://enc-dec.app/"
        )
        check(tokenJson.optInt("status") == 200) { "FlixCloud token request failed" }
        val tokenResult = tokenJson.optJSONObject("result") ?: error("FlixCloud token response was empty")
        val token = tokenResult.optString("token").takeIf { it.isNotBlank() }
            ?: error("FlixCloud token was missing")
        val context = tokenResult.optJSONObject("context") ?: error("FlixCloud stream context was missing")
        val streamResponse = requestJson(
            "$FLIXCLOUD_ORIGIN/api/m3u8/" + Uri.encode(token),
            referer = FLIXCLOUD_REFERER,
            origin = FLIXCLOUD_ORIGIN
        )
        val decodedStream = requestJson(
            "https://enc-dec.app/api/dec-flixcloud?type=stream",
            body = JSONObject().put(
                "data",
                JSONObject().put("context", context).put("stream_response", streamResponse)
            ).toString(),
            referer = "https://enc-dec.app/"
        )
        check(decodedStream.optInt("status") == 200) { "FlixCloud stream decoding failed" }
        val streamResult = decodedStream.optJSONObject("result") ?: error("FlixCloud stream response was empty")
        val streamUrl = streamResult.optString("stream").takeIf { it.isNotBlank() }
            ?: error("FlixCloud did not return a stream URL")
        val wPayload = streamResult.optJSONObject("context")?.optString("w_payload").orEmpty()
        val resolvedMask = maskDeferred.await()
        val selectedStreamType = resolveSelectedStreamType(
            selected = selected,
            hasSubtitles = subtitles.isNotEmpty(),
            hasHardSub = hasHardSub,
            hasExplicitSoftSub = hasExplicitSoftSub
        )
        val availableStreamTypes = finalizeAvailableStreamTypes(
            baseAvailableStreamTypes = baseAvailableStreamTypes,
            selectedStreamType = selectedStreamType,
            hasHardSub = hasHardSub
        )
        PlaybackChoice(
            url = streamProxy.createReAnimePlaylistUrl(streamUrl, wPayload, resolvedMask),
            headers = mapOf("Referer" to FLIXCLOUD_REFERER),
            subtitles = subtitles,
            skipRanges = skipRanges,
            selectedStreamType = selectedStreamType,
            availableStreamTypes = availableStreamTypes,
            subStreamLabel = subStreamLabel,
            streamServerNames = serverNames,
            selectedStreamServerIndex = selectedServerIndex
        )
    }

    private suspend fun resolveDdlCandidate(
        selected: JSONObject,
        source: CatalogSource,
        serverNames: List<String>,
        selectedServerIndex: Int,
        baseAvailableStreamTypes: List<PlaybackStreamType>,
        subStreamLabel: String,
        hasHardSub: Boolean,
        hasExplicitSoftSub: Boolean
    ): PlaybackChoice {
        val dataLink = selected.optString("dataLink").takeIf { it.isNotBlank() }
            ?: error("ReAnime download server did not include an embed URL")
        val aid = FlixCloudDdl.EMBED_AID_REGEX.find(dataLink)?.groupValues?.get(1)
            ?: error("ReAnime download server did not include an asset id")
        val ddlData = FlixCloudDdl.fetchMetadata(requestText, aid, dataLink, source)
            ?: error("FlixCloud download metadata unavailable")
        val fileUrl = FlixCloudDdl.resolveUrl(networkStack, ddlData)
            ?: error("FlixCloud download was not ready")
        val selectedStreamType = resolveSelectedStreamType(
            selected = selected,
            hasSubtitles = selected.optSourceFlag("softsub"),
            hasHardSub = hasHardSub,
            hasExplicitSoftSub = hasExplicitSoftSub
        )
        val availableStreamTypes = finalizeAvailableStreamTypes(
            baseAvailableStreamTypes = baseAvailableStreamTypes,
            selectedStreamType = selectedStreamType,
            hasHardSub = hasHardSub
        )
        return PlaybackChoice(
            url = fileUrl,
            headers = mapOf("Referer" to FLIXCLOUD_REFERER),
            subtitles = emptyList(),
            skipRanges = emptyList(),
            selectedStreamType = selectedStreamType,
            availableStreamTypes = availableStreamTypes,
            subStreamLabel = subStreamLabel,
            streamServerNames = serverNames,
            selectedStreamServerIndex = selectedServerIndex
        )
    }

    private fun resolveSelectedStreamType(
        selected: JSONObject,
        hasSubtitles: Boolean,
        hasHardSub: Boolean,
        hasExplicitSoftSub: Boolean
    ): PlaybackStreamType = when {
        selected.optString("dataType").equals("dub", ignoreCase = true) -> PlaybackStreamType.DUB
        selected.optSourceFlag("hardsub") -> PlaybackStreamType.SUB
        hasHardSub || hasExplicitSoftSub || hasSubtitles -> PlaybackStreamType.SOFTSUB
        else -> PlaybackStreamType.SUB
    }

    private fun finalizeAvailableStreamTypes(
        baseAvailableStreamTypes: List<PlaybackStreamType>,
        selectedStreamType: PlaybackStreamType,
        hasHardSub: Boolean
    ): List<PlaybackStreamType> {
        val replaced = if (!hasHardSub && selectedStreamType == PlaybackStreamType.SOFTSUB) {
            baseAvailableStreamTypes.map { if (it == PlaybackStreamType.SUB) PlaybackStreamType.SOFTSUB else it }
        } else {
            baseAvailableStreamTypes
        }
        return buildList {
            addAll(replaced)
            if (selectedStreamType !in this) add(0, selectedStreamType)
        }.distinct()
    }

    private suspend fun resolveAnimeMeta(
        animeId: String,
        episodeNumber: String,
        source: CatalogSource
    ): AnimeMeta {
        val cacheKey = MetaCacheKey(cacheGeneration(), source.root, animeId)
        val now = SystemClock.elapsedRealtime()
        metaCache.get(cacheKey)?.takeIf { now - it.timestampMs < META_CACHE_TTL_MS }?.let { return it.meta }

        val encodedId = Uri.encode(animeId)
        val detail = try {
            val root = catalogApi.json("${source.root}/api/v1/anime/$encodedId", source)
            root.optJSONObject("data") ?: root
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        val apiAnilistId = detail?.optPositiveInt("anilist_id") ?: 0
        val apiMalId = detail?.optPositiveInt("mal_id") ?: 0
        val apiTmdbId = detail?.optPositiveInt("themoviedb_id") ?: 0
        if (detail != null && (apiAnilistId > 0 || apiMalId > 0 || apiTmdbId > 0)) {
            val isMovie = detail.optString("format").equals("MOVIE", ignoreCase = true)
            val seasonNum = if (isMovie) {
                0
            } else {
                detail.optJSONObject("external_seasons")?.optPositiveInt("tmdb")?.takeIf { it > 0 } ?: 1
            }
            val meta = AnimeMeta(
                anilistId = apiAnilistId,
                malId = apiMalId,
                tmdbId = apiTmdbId,
                seasonNumber = seasonNum,
                subbed = detail.optPositiveInt("subbed"),
                dubbed = detail.optPositiveInt("dubbed")
            )
            metaCache.put(cacheKey, CachedMeta(meta, SystemClock.elapsedRealtime()))
            return meta
        }

        val html = try {
            request(
                "${source.root}/anime/$encodedId?_ep=${Uri.encode(episodeNumber)}",
                accept = "text/html,application/xhtml+xml,*/*",
                source = source
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            ""
        }
        val anilistId = ANILIST_ID_REGEX.find(html)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val malId = MAL_ID_REGEX.find(html)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val tmdbId = TMDB_ID_REGEX.find(html)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val isMovie = isMovieRecord(html, animeId)
        val seasonNum = if (isMovie) {
            0
        } else {
            TMDB_SEASON_REGEX.find(html)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }
                ?: SEASON_REGEX.find(html)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }
                ?: 1
        }
        val subbed = SUBBED_REGEX.find(html)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val dubbed = DUBBED_REGEX.find(html)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val meta = AnimeMeta(anilistId, malId, tmdbId, seasonNum, subbed, dubbed)
        if (anilistId > 0 || malId > 0 || tmdbId > 0) {
            metaCache.put(cacheKey, CachedMeta(meta, SystemClock.elapsedRealtime()))
        }
        return meta
    }

    private fun isMovieRecord(html: String, slug: String): Boolean {
        val index = html.indexOf("\"$slug\"").takeIf { it >= 0 }
            ?: html.indexOf("'$slug'").takeIf { it >= 0 }
            ?: html.indexOf(slug)
        if (index == -1) return false
        val openBrace = html.lastIndexOf('{', index).coerceAtLeast(0)
        val closeBrace = html.indexOf('}', index).let { if (it == -1) html.length else it + 1 }
        val snippet = if (closeBrace - openBrace in 1..2000) {
            html.substring(openBrace, closeBrace)
        } else {
            val start = (index - 250).coerceAtLeast(0)
            val end = (index + 250).coerceAtMost(html.length)
            html.substring(start, end)
        }
        return FORMAT_MOVIE_REGEX.containsMatchIn(snippet)
    }

    private fun formatServerLabels(servers: List<JSONObject>): List<String> {
        var hardSubCount = 0
        return servers.mapIndexed { index, server ->
            if (server.optSourceFlag("hardsub")) {
                hardSubCount += 1
                if (hardSubCount == 1) "H-Sub" else "H-Sub $hardSubCount"
            } else {
                val rawName = if (server.isNull("serverName")) "" else server.optString("serverName").trim()
                rawName.ifBlank { "HD-${index + 1}" }
            }
        }
    }

    private suspend fun resolveXorMask(html: String, embedUrl: String, source: CatalogSource): ByteArray {
        extractXorMask(html, embedUrl, source)?.let { extracted ->
            saveXorMask(extracted)
            return extracted
        }
        return loadSavedXorMask() ?: FALLBACK_MASK.copyOf()
    }

    private fun loadSavedXorMask(): ByteArray? {
        val saved = context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.getString(PREF_XOR_MASK_KEY, null)
            ?: return null
        val bytes = saved.split(',').mapNotNull { token ->
            token.trim().toIntOrNull()?.takeIf { it in 0..255 }?.toByte()
        }
        return bytes.toByteArray().takeIf { it.size == MASK_SIZE }
    }

    private fun saveXorMask(mask: ByteArray) {
        if (mask.size != MASK_SIZE) return
        val encoded = mask.joinToString(",") { (it.toInt() and 0xFF).toString() }
        context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putString(PREF_XOR_MASK_KEY, encoded)
            ?.apply()
    }

    private suspend fun extractXorMask(html: String, embedUrl: String, source: CatalogSource): ByteArray? {
        val now = SystemClock.elapsedRealtime()
        val cacheGen = cacheGeneration()
        HLS_SCRIPT_REGEX.find(html)?.groupValues?.get(1)?.let { scriptPath ->
            val scriptUrl = runCatching { URL(URL(embedUrl), scriptPath).toString() }.getOrNull()
            if (scriptUrl != null) {
                val maskKey = MaskCacheKey(cacheGen, scriptUrl)
                maskCache.get(maskKey)?.takeIf { now - it.timestampMs < MASK_CACHE_TTL_MS }?.let { return it.mask }
                val script = fetchScript(scriptUrl, source)
                if (script != null) {
                    val parsed = XOR_MASK_REGEX.find(script)?.groupValues?.get(1)?.split(',')
                        ?.mapNotNull { it.trim().toIntOrNull()?.toByte() }
                        ?.toByteArray()
                        ?.takeIf { it.size == MASK_SIZE }
                        ?: parseLegacyMask(script)
                    if (parsed != null) {
                        maskCache.put(maskKey, CachedMask(parsed, SystemClock.elapsedRealtime()))
                        return parsed
                    }
                }
            }
        }
        LEGACY_PLAYER_SCRIPT_REGEX.find(html)?.value?.let { scriptPath ->
            val scriptUrl = runCatching { URL(URL(embedUrl), scriptPath).toString() }.getOrNull()
            if (scriptUrl != null) {
                val maskKey = MaskCacheKey(cacheGen, scriptUrl)
                maskCache.get(maskKey)?.takeIf { now - it.timestampMs < MASK_CACHE_TTL_MS }?.let { return it.mask }
                val script = fetchScript(scriptUrl, source)
                if (script != null) {
                    parseLegacyMask(script)?.let {
                        maskCache.put(maskKey, CachedMask(it, SystemClock.elapsedRealtime()))
                        return it
                    }
                }
            }
        }
        return null
    }

    private suspend fun fetchScript(scriptUrl: String, source: CatalogSource): String? =
        try {
            request(scriptUrl, referer = FLIXCLOUD_REFERER, origin = FLIXCLOUD_ORIGIN, source = source)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }

    private fun parseLegacyMask(script: String): ByteArray? =
        LEGACY_MASK_REGEX.find(script)?.groupValues?.get(1)?.split(',')
            ?.mapNotNull { value ->
                val number = value.trim()
                val parsed = if (number.startsWith("0x", ignoreCase = true)) {
                    number.substring(2).toIntOrNull(16)
                } else {
                    number.toIntOrNull()
                }
                parsed?.toByte()
            }
            ?.toByteArray()
            ?.takeIf { it.size == MASK_SIZE }

    private fun normalizeJsObjectToJson(raw: String): String {
        val out = StringBuilder(raw.length + 32)
        var i = 0
        val n = raw.length
        while (i < n) {
            val c = raw[i]
            when {
                c == '"' || c == '\'' -> {
                    val quote = c
                    out.append('"')
                    i++
                    while (i < n) {
                        val sc = raw[i]
                        if (sc == '\\' && i + 1 < n) {
                            val next = raw[i + 1]
                            if (quote == '\'' && next == '\'') {
                                out.append('\'')
                            } else {
                                out.append('\\').append(next)
                            }
                            i += 2
                        } else if (sc == quote) {
                            i++
                            break
                        } else if (sc == '"' && quote == '\'') {
                            out.append("\\\"")
                            i++
                        } else {
                            out.append(sc)
                            i++
                        }
                    }
                    out.append('"')
                }
                c == ',' -> {
                    var j = i + 1
                    while (j < n && raw[j].isWhitespace()) j++
                    if (j < n && (raw[j] == '}' || raw[j] == ']')) {
                        i++
                    } else {
                        out.append(c)
                        i++
                    }
                }
                c.isLetterOrDigit() || c == '_' || c == '$' -> {
                    val isIdentStart = c.isLetter() || c == '_' || c == '$'
                    if (!isIdentStart) {
                        out.append(c)
                        i++
                    } else {
                        val start = i
                        i++
                        while (i < n && (raw[i].isLetterOrDigit() || raw[i] == '_' || raw[i] == '$')) i++
                        val token = raw.substring(start, i)
                        var j = i
                        while (j < n && raw[j].isWhitespace()) j++
                        val prev = out.lastOrNull { !it.isWhitespace() }
                        if (j < n && raw[j] == ':' && (prev == '{' || prev == ',')) {
                            out.append('"').append(token).append('"')
                        } else if (token == "undefined" && (prev == ':' || prev == '[' || prev == ',')) {
                            out.append("null")
                        } else {
                            out.append(token)
                        }
                    }
                }
                else -> {
                    out.append(c)
                    i++
                }
            }
        }
        return out.toString()
    }

    private fun JSONObject.optPositiveInt(key: String): Int =
        if (isNull(key)) 0 else opt(key)?.toString()?.trim()?.toIntOrNull()?.takeIf { it > 0 } ?: 0

    private suspend fun requestJson(
        url: String,
        body: String? = null,
        referer: String,
        origin: String? = null,
        source: CatalogSource? = null
    ): JSONObject = requestJsonCall(url, body, referer, origin, source)

    private suspend fun request(
        url: String,
        accept: String = "*/*",
        source: CatalogSource,
        referer: String = if (source.isReAnime) source.root + "/home" else source.root + "/",
        origin: String? = null
    ): String = requestText(url, null, null, accept, source, referer, origin)

    private companion object {
        const val MASK_SIZE = 16
        const val META_CACHE_TTL_MS = 5 * 60_000L
        const val MASK_CACHE_TTL_MS = 10 * 60_000L
        const val PREFS_NAME = "reanime_prefs"
        const val PREF_XOR_MASK_KEY = "flixcloud_xor_mask"
        const val FLIXCLOUD_ORIGIN = "https://flixcloud.cc"
        const val FLIXCLOUD_REFERER = "https://flixcloud.cc/"

        val FALLBACK_MASK = byteArrayOf(
            157.toByte(), 42, 241.toByte(), 71, 179.toByte(), 142.toByte(), 92, 112,
            166.toByte(), 25, 228.toByte(), 59, 216.toByte(), 98, 15, 197.toByte()
        )

        val ANILIST_ID_REGEX = Regex("""(?<!\w)"?anilist_id"?\s*:\s*(\d+)""")
        val MAL_ID_REGEX = Regex("""(?<!\w)"?mal_id"?\s*:\s*(\d+)""")
        val TMDB_ID_REGEX = Regex("""(?<!\w)"?themoviedb_id"?\s*:\s*(\d+)""")
        val TMDB_SEASON_REGEX = Regex("""(?<!\w)"?tmdb"?\s*:\s*(\d+)""")
        val SEASON_REGEX = Regex("""(?<!\w)"?season"?\s*:\s*(\d+)""")
        val FORMAT_MOVIE_REGEX = Regex("""(?<!\w)"?format"?\s*:\s*["']MOVIE["']""", RegexOption.IGNORE_CASE)
        val SUBBED_REGEX = Regex(""",\s*subbed:\s*(\d+)""")
        val DUBBED_REGEX = Regex(""",\s*dubbed:\s*(\d+)""")

        val EMBED_DATA_REGEX = Regex("""type:\s*"data",\s*data:\s*(\{.*?\})\s*,\s*uses:""", RegexOption.DOT_MATCHES_ALL)

        val HLS_SCRIPT_REGEX = Regex("""href="([^"]*hls\.js[^"]*)""")
        val XOR_MASK_REGEX = Regex("""for\(var f=\[(\d{1,3}(?:,\d{1,3}){15})]""")
        val LEGACY_PLAYER_SCRIPT_REGEX = Regex("""/(?:js/)?player/v\d+/e\d+-player\.min\.js""")
        val LEGACY_MASK_REGEX = Regex("""\[(\s*(?:0x[0-9a-fA-F]+|\d+)\s*(?:,\s*(?:0x[0-9a-fA-F]+|\d+)\s*)*)\]""")
    }
}
