package com.paregi.animetv.source.gotaku

import android.net.Uri
import com.paregi.animetv.AndroidGotakuCrypto
import com.paregi.animetv.AndroidStreamProxy
import com.paregi.animetv.domain.PlaybackChoice
import com.paregi.animetv.domain.PlaybackStreamType
import com.paregi.animetv.domain.SkipRange
import com.paregi.animetv.source.AndroidCatalogApi
import com.paregi.animetv.source.CatalogSource
import com.paregi.animetv.source.shared.SourceRequestText
import kotlinx.coroutines.CancellationException
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject

/** Resolves Gotaku episode embeds, encrypted manifests, and stream playlists. */
internal class GotakuPlaybackResolver(
    private val streamProxy: AndroidStreamProxy,
    private val catalogApi: AndroidCatalogApi,
    private val requestText: SourceRequestText
) {
    suspend fun resolvePlayback(
        episodeId: String,
        preferDub: Boolean,
        hasSub: Boolean,
        source: CatalogSource,
        mirrorIndex: Int = 0,
        subtitleLanguage: String = "",
        requestedStreamType: PlaybackStreamType? = null
    ): PlaybackChoice {
        val defaultApiVersion = AndroidGotakuCrypto.DEFAULT_API_VERSION
        val flagsRoot = try {
            catalogApi.json("${source.root}/api/v1/episodes/$episodeId?k=$defaultApiVersion", source)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        val flags = flagsRoot?.optJSONObject("data") ?: flagsRoot?.takeIf {
            it.has("soft_sub") || it.has("hard_sub") || it.has("dub")
        }
        val modes = resolveModes(flags, preferDub, hasSub, subtitleLanguage, requestedStreamType)

        var lastError: Exception? = null
        for (mode in modes) {
            val embedData = try {
                catalogApi.json(
                    "${source.root}/api/v1/episodes/$episodeId/embed?type=${mode.type}&k=$defaultApiVersion",
                    source
                ).optJSONObject("data")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                lastError = error
                null
            }
            val url = embedData?.takeIf { !it.isNull("url") }
                ?.optString("url")
                ?.takeIf(String::isNotBlank)
            if (embedData == null || url == null) continue

            val absoluteEmbed = resolveUrl(url, source.root)
            val embedHtml = try {
                request(absoluteEmbed, source = source)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                lastError = error
                continue
            }

            val skipRanges = embedData.optJSONObject("skip")?.toSkipRanges().orEmpty()
            val mainAttrs = extractManifestAttrsOrNull(embedHtml, absoluteEmbed)
            val downloadUrl = extractDownloadUrl(embedHtml, absoluteEmbed)
            val baseLabel = if (mode.streamType == PlaybackStreamType.DUB) "Gotaku Dub" else "Gotaku Sub"
            val downloadLabel = "$baseLabel (Download)"

            if (mainAttrs == null && downloadUrl == null) {
                if (lastError == null) {
                    lastError = IllegalStateException("Video page did not include a manifest endpoint")
                }
                continue
            }

            if (downloadUrl != null && (mirrorIndex > 0 || mainAttrs == null)) {
                val dlChoice = tryResolveDownload(
                    episodeId = episodeId,
                    downloadUrl = downloadUrl,
                    embedHtml = embedHtml,
                    absoluteEmbed = absoluteEmbed,
                    mode = mode,
                    skipRanges = skipRanges,
                    source = source,
                    mainAvailable = mainAttrs != null,
                    baseLabel = baseLabel,
                    downloadLabel = downloadLabel,
                    onError = { lastError = it }
                )
                if (dlChoice != null) return dlChoice

                if (mainAttrs != null) {
                    val mainChoice = tryResolveMain(
                        episodeId = episodeId,
                        mainAttrs = mainAttrs,
                        embedHtml = embedHtml,
                        absoluteEmbed = absoluteEmbed,
                        mode = mode,
                        skipRanges = skipRanges,
                        source = source,
                        serverNames = listOf(baseLabel),
                        onError = { lastError = it }
                    )
                    if (mainChoice != null) return mainChoice
                }
            } else {
                if (mainAttrs != null) {
                    val mainChoice = tryResolveMain(
                        episodeId = episodeId,
                        mainAttrs = mainAttrs,
                        embedHtml = embedHtml,
                        absoluteEmbed = absoluteEmbed,
                        mode = mode,
                        skipRanges = skipRanges,
                        source = source,
                        serverNames = if (downloadUrl != null) listOf(baseLabel, downloadLabel) else listOf(baseLabel),
                        onError = { lastError = it }
                    )
                    if (mainChoice != null) return mainChoice
                }

                if (downloadUrl != null) {
                    val dlChoice = tryResolveDownload(
                        episodeId = episodeId,
                        downloadUrl = downloadUrl,
                        embedHtml = embedHtml,
                        absoluteEmbed = absoluteEmbed,
                        mode = mode,
                        skipRanges = skipRanges,
                        source = source,
                        mainAvailable = false,
                        baseLabel = baseLabel,
                        downloadLabel = downloadLabel,
                        onError = { lastError = it }
                    )
                    if (dlChoice != null) return dlChoice
                }
            }
        }
        throw (lastError ?: IllegalStateException("Episode has no playable stream"))
    }

    private suspend fun tryResolveMain(
        episodeId: String,
        mainAttrs: ManifestAttrs,
        embedHtml: String,
        absoluteEmbed: String,
        mode: AudioMode,
        skipRanges: List<SkipRange>,
        source: CatalogSource,
        serverNames: List<String>,
        onError: (Exception) -> Unit
    ): PlaybackChoice? = try {
        resolveFromManifestPage(
            episodeId = episodeId,
            attrs = mainAttrs,
            manifestReferer = absoluteEmbed,
            streamReferer = "${source.root}/",
            pageUrl = absoluteEmbed,
            html = embedHtml,
            fallbackEmbedHtml = null,
            fallbackEmbedUrl = null,
            mode = mode,
            skipRanges = skipRanges,
            serverNames = serverNames,
            selectedServerIndex = 0,
            source = source
        )
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        onError(error)
        null
    }

    private suspend fun tryResolveDownload(
        episodeId: String,
        downloadUrl: String,
        embedHtml: String,
        absoluteEmbed: String,
        mode: AudioMode,
        skipRanges: List<SkipRange>,
        source: CatalogSource,
        mainAvailable: Boolean,
        baseLabel: String,
        downloadLabel: String,
        onError: (Exception) -> Unit
    ): PlaybackChoice? = try {
        val downloadHtml = request(downloadUrl, referer = absoluteEmbed, source = source)
        val sourceTypes = SOURCE_TYPE_REGEX.findAll(downloadHtml)
            .map { it.groupValues[1].trim() }
            .toList()
        if (sourceTypes.isNotEmpty() && sourceTypes.none { it.equals(mode.downloadLabel, ignoreCase = true) }) {
            error("Download mirror does not offer ${mode.downloadLabel}")
        }
        val dlAttrs = extractManifestAttrsOrNull(downloadHtml, downloadUrl)
            ?: error("Download page did not include a manifest endpoint")
        val dlUrl = dlAttrs.base.toHttpUrlOrNull() ?: error("Invalid download manifest URL")
        val downloadReferer = "${dlUrl.scheme}://${dlUrl.host}/"
        val manifestReferer = if (downloadUrl.toHttpUrlOrNull()?.host.equals(dlUrl.host, ignoreCase = true)) {
            downloadUrl
        } else {
            downloadReferer
        }
        val serverNames = if (mainAvailable) listOf(baseLabel, downloadLabel) else listOf(downloadLabel)
        val selectedServerIndex = if (mainAvailable) 1 else 0
        resolveFromManifestPage(
            episodeId = episodeId,
            attrs = dlAttrs,
            manifestReferer = manifestReferer,
            streamReferer = downloadReferer,
            pageUrl = downloadUrl,
            html = downloadHtml,
            fallbackEmbedHtml = embedHtml,
            fallbackEmbedUrl = absoluteEmbed,
            mode = mode,
            skipRanges = skipRanges,
            serverNames = serverNames,
            selectedServerIndex = selectedServerIndex,
            source = source
        )
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        onError(error)
        null
    }

    private suspend fun resolveFromManifestPage(
        episodeId: String,
        attrs: ManifestAttrs,
        manifestReferer: String,
        streamReferer: String,
        pageUrl: String,
        html: String,
        fallbackEmbedHtml: String?,
        fallbackEmbedUrl: String?,
        mode: AudioMode,
        skipRanges: List<SkipRange>,
        serverNames: List<String>,
        selectedServerIndex: Int,
        source: CatalogSource
    ): PlaybackChoice {
        val nonce = AndroidGotakuCrypto.newNonce()
        val manifestPath = AndroidGotakuCrypto.encryptManifest(attrs.stamp, nonce)
            ?: error("Could not prepare manifest request")
        val manifestUrl = "${attrs.base.trimEnd('/')}/$manifestPath"
        val encryptedManifest = request(
            manifestUrl,
            accept = "text/plain",
            referer = manifestReferer,
            source = source
        ).trim()
        val manifest = AndroidGotakuCrypto.decryptManifest(encryptedManifest, nonce)
            ?: error("Could not decrypt video manifest")
        val json = JSONObject(manifest)
        val streamSource = json.takeIf { !it.isNull("source") }
            ?.optString("source")
            ?.takeIf(String::isNotBlank)
            ?: error("Video manifest did not include a source")
        val keySeed = json.takeIf { !it.isNull("keySeed") }
            ?.optString("keySeed")
            ?.takeIf(String::isNotBlank)
        val segmentBytes = json.optJSONObject("obf")?.optInt("segmentBytes", 0) ?: 0

        val numericId = extractStrongEmbedId(html, pageUrl)
            ?: fallbackEmbedHtml?.let { fh -> fallbackEmbedUrl?.let { fu -> extractStrongEmbedId(fh, fu) } }
            ?: extractJsonEmbedId(html)
            ?: fallbackEmbedHtml?.let(::extractJsonEmbedId)
        val capBase = attrs.captionsBase ?: numericId?.let { "${source.root}/embed/$it/captions" }
        val captionsArray = json.optJSONArray("captions")?.takeIf { it.length() > 0 }
            ?: json.optJSONArray("subtitles")
        val sourceHost = source.root.toHttpUrlOrNull()?.host
        val mirrorKey = if (fallbackEmbedUrl != null) "dl" else "main"
        val subtitles = GotakuSource.subtitles(
            items = captionsArray,
            resolveUrl = { raw -> resolveAgainst(raw, pageUrl) },
            generateUrl = { lang -> generateCaptionUrl(capBase, attrs.stamp, nonce, lang) }
        ).mapIndexed { subIndex, track ->
            val captionHost = track.url.toHttpUrlOrNull()?.host
            val captionReferer = if (sourceHost != null && captionHost.equals(sourceHost, ignoreCase = true)) {
                "${source.root}/"
            } else {
                streamReferer
            }
            val stableId = if (track.id.contains("://")) {
                "gotaku:$episodeId:${mode.type}:$mirrorKey:${track.language}:$subIndex"
            } else {
                "gotaku:$episodeId:${mode.type}:$mirrorKey:${track.id}"
            }
            track.copy(
                id = stableId,
                url = streamProxy.createSubtitleUrl(
                    source = track.url,
                    referer = captionReferer,
                    nonce = nonce,
                    formatHint = track.mimeType
                )
            )
        }

        return PlaybackChoice(
            url = streamProxy.createPlaylistUrl(streamSource, keySeed, segmentBytes, referer = streamReferer),
            headers = mapOf("Referer" to streamReferer),
            subtitles = subtitles,
            skipRanges = skipRanges,
            selectedStreamType = mode.streamType,
            streamServerNames = serverNames,
            selectedStreamServerIndex = selectedServerIndex,
            keySeed = keySeed,
            segmentBytes = segmentBytes
        )
    }

    private fun resolveModes(
        flags: JSONObject?,
        preferDub: Boolean,
        hasSub: Boolean,
        subtitleLanguage: String,
        requestedStreamType: PlaybackStreamType?
    ): List<AudioMode> {
        val effectiveType = requestedStreamType ?: when {
            preferDub -> PlaybackStreamType.DUB
            subtitleLanguage.equals("hard", ignoreCase = true) && hasSub -> PlaybackStreamType.SUB
            else -> null
        }
        if (flags != null) {
            val hasDub = flags.optBoolean("dub", false)
            val hasSoft = flags.optBoolean("soft_sub", false)
            val hasHard = flags.optBoolean("hard_sub", false)
            val available = buildList {
                when (effectiveType) {
                    PlaybackStreamType.SUB -> {
                        if (hasHard) add(HARD_SUB_MODE)
                        if (hasSoft) add(SOFT_SUB_MODE)
                        if (hasDub) add(DUB_MODE)
                    }
                    PlaybackStreamType.SOFTSUB -> {
                        if (hasSoft) add(SOFT_SUB_MODE)
                        if (hasHard) add(HARD_SUB_MODE)
                        if (hasDub) add(DUB_MODE)
                    }
                    PlaybackStreamType.DUB -> {
                        if (hasDub) add(DUB_MODE)
                        if (hasSoft) add(SOFT_SUB_MODE)
                        if (hasHard) add(HARD_SUB_MODE)
                    }
                    null -> {
                        if (hasSoft) add(SOFT_SUB_MODE)
                        if (hasHard) add(HARD_SUB_MODE)
                        if (hasDub) add(DUB_MODE)
                    }
                }
            }
            if (available.isNotEmpty()) return available
        }
        return when (effectiveType) {
            PlaybackStreamType.DUB -> listOf(DUB_MODE, HARD_SUB_MODE, SOFT_SUB_MODE)
            PlaybackStreamType.SUB -> listOf(HARD_SUB_MODE, SOFT_SUB_MODE, DUB_MODE)
            PlaybackStreamType.SOFTSUB -> listOf(SOFT_SUB_MODE, HARD_SUB_MODE, DUB_MODE)
            null -> if (hasSub) listOf(SOFT_SUB_MODE, HARD_SUB_MODE)
            else listOf(DUB_MODE, SOFT_SUB_MODE, HARD_SUB_MODE)
        }
    }

    private fun extractManifestAttrsOrNull(html: String, pageUrl: String): ManifestAttrs? {
        val pair = MANIFEST_ATTRS_REGEX.find(html)?.let { match ->
            match.groupValues[1].trim() to match.groupValues[2].trim()
        } ?: MANIFEST_ATTRS_REVERSE_REGEX.find(html)?.let { match ->
            match.groupValues[2].trim() to match.groupValues[1].trim()
        } ?: run {
            val b = MANIFEST_BASE_REGEX.find(html)?.groupValues?.get(1)?.trim().orEmpty()
            val s = MANIFEST_STAMP_REGEX.find(html)?.groupValues?.get(1)?.trim().orEmpty()
            if (b.isNotEmpty() && s.isNotEmpty()) b to s else null
        } ?: return null
        val base = resolveAgainst(pair.first, pageUrl)
            ?.takeIf { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) }
            ?: return null
        val stamp = pair.second.takeIf { it.isNotEmpty() } ?: return null
        val captionsBase = CAPTIONS_BASE_REGEX.find(html)?.groupValues?.get(1)?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { resolveAgainst(it, pageUrl) }
            ?.takeIf { it.startsWith("https://", ignoreCase = true) }
        return ManifestAttrs(base, stamp, captionsBase)
    }

    private fun extractDownloadUrl(html: String, pageUrl: String): String? =
        DOWNLOAD_URL_REGEX.find(html)?.groupValues?.get(1)?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { resolveAgainst(it, pageUrl) }
            ?.takeIf { it.startsWith("https://", ignoreCase = true) }

    private fun extractStrongEmbedId(html: String, pageUrl: String): String? =
        EMBED_PATH_ID_REGEX.find(pageUrl)?.groupValues?.get(1)
            ?: DATA_EMBED_ID_REGEX.find(html)?.groupValues?.get(1)
            ?: DATA_ID_REGEX.find(html)?.groupValues?.get(1)
            ?: EMBED_PATH_ID_REGEX.find(html)?.groupValues?.get(1)

    private fun extractJsonEmbedId(html: String): String? =
        JSON_ID_REGEX.find(html)?.groupValues?.get(1)

    private fun generateCaptionUrl(
        capBase: String?,
        stamp: String,
        nonce: ByteArray,
        lang: String?
    ): String? {
        val base = capBase?.trimEnd('/')?.takeIf { it.isNotBlank() } ?: return null
        val code = lang?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val sealed = AndroidGotakuCrypto.encryptManifest(stamp, nonce) ?: return null
        return "$base/$sealed/${Uri.encode(code)}"
    }

    private fun resolveUrl(rawUrl: String, root: String): String = when {
        rawUrl.startsWith("//") -> "https:$rawUrl"
        rawUrl.startsWith("http://", ignoreCase = true) || rawUrl.startsWith("https://", ignoreCase = true) -> rawUrl
        rawUrl.startsWith("/") -> "$root$rawUrl"
        else -> "$root/$rawUrl"
    }

    private fun resolveAgainst(rawUrl: String, pageUrl: String): String? =
        pageUrl.toHttpUrlOrNull()?.resolve(rawUrl)?.toString()
            ?: rawUrl.takeIf { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }

    private suspend fun request(
        url: String,
        accept: String = "*/*",
        source: CatalogSource,
        referer: String = "${source.root}/"
    ): String = requestText(url, null, null, accept, source, referer, null)

    private fun JSONObject.toSkipRanges(): List<SkipRange> {
        val result = mutableListOf<SkipRange>()
        fun add(name: String, kind: SkipRange.Kind) {
            val pair = optJSONArray(name) ?: return
            if (pair.length() >= 2) {
                val start = pair.optDouble(0, Double.NaN)
                val end = pair.optDouble(1, Double.NaN)
                if (!start.isNaN() && !end.isNaN() && end > start) {
                    result += SkipRange(start, end, kind)
                }
            }
        }
        add("intro", SkipRange.Kind.INTRO)
        add("outro", SkipRange.Kind.OUTRO)
        add("filler", SkipRange.Kind.FILLER)
        return result
    }

    private data class ManifestAttrs(
        val base: String,
        val stamp: String,
        val captionsBase: String?
    )

    private data class AudioMode(
        val type: String,
        val streamType: PlaybackStreamType,
        val downloadLabel: String
    )

    private companion object {
        val SOFT_SUB_MODE = AudioMode("soft_sub", PlaybackStreamType.SOFTSUB, "Soft sub")
        val HARD_SUB_MODE = AudioMode("hard_sub", PlaybackStreamType.SUB, "Hard sub")
        val DUB_MODE = AudioMode("dub", PlaybackStreamType.DUB, "Dub")

        val MANIFEST_ATTRS_REGEX =
            Regex("""data-manifest-base=["']([^"']+)["'][^>]*data-manifest-stamp=["']([^"']+)["']""")
        val MANIFEST_ATTRS_REVERSE_REGEX =
            Regex("""data-manifest-stamp=["']([^"']+)["'][^>]*data-manifest-base=["']([^"']+)["']""")
        val MANIFEST_BASE_REGEX = Regex("""data-manifest-base=["']([^"']+)["']""")
        val MANIFEST_STAMP_REGEX = Regex("""data-manifest-stamp=["']([^"']+)["']""")
        val CAPTIONS_BASE_REGEX = Regex("""data-captions-base=["']([^"']+)["']""")
        val DOWNLOAD_URL_REGEX = Regex("""data-download-url=["']([^"']+)["']""")
        val SOURCE_TYPE_REGEX = Regex(
            """<li\b[^>]*class=["'][^"']*\bsource-type\b[^"']*["'][^>]*>([^<]+)</li>""",
            RegexOption.IGNORE_CASE
        )
        val EMBED_PATH_ID_REGEX = Regex("""/embed/(\d+)""", RegexOption.IGNORE_CASE)
        val DATA_EMBED_ID_REGEX = Regex("""(?:^|[\s"'<])data-embed-id=["']?(\d+)""", RegexOption.IGNORE_CASE)
        val DATA_ID_REGEX = Regex("""(?:^|[\s"'<])data-id=["']?(\d+)""", RegexOption.IGNORE_CASE)
        val JSON_ID_REGEX = Regex(
            """(?:^|[^a-z0-9_-])["']?id["']?\s*:\s*["']?(\d+)""",
            RegexOption.IGNORE_CASE
        )
    }
}
