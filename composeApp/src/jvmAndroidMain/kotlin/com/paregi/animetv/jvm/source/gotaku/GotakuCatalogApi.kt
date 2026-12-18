package com.paregi.animetv.jvm.source.gotaku

import com.paregi.animetv.domain.Anime
import com.paregi.animetv.domain.Episode
import com.paregi.animetv.domain.SearchFilters
import com.paregi.animetv.domain.SearchPage
import com.paregi.animetv.jvm.GotakuCredProvider
import com.paregi.animetv.jvm.GotakuCredentials
import com.paregi.animetv.jvm.GotakuCrypto
import com.paregi.animetv.jvm.JvmUrlUtils
import com.paregi.animetv.jvm.source.CatalogSource
import com.paregi.animetv.jvm.source.SourceCatalogApi
import com.paregi.animetv.jvm.source.SourceRequestBytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.util.Locale

/** Gotaku catalog endpoints, filters, encrypted responses, and pagination. */
class GotakuCatalogApi(
    private val requestBytes: SourceRequestBytes,
    private val credProvider: GotakuCredProvider? = null
) : SourceCatalogApi {
    override suspend fun search(filters: SearchFilters, page: Int, source: CatalogSource): SearchPage {
        val safePage = page.coerceAtLeast(1)
        val builder = (source.root + "/api/v1/titles").toHttpUrl().newBuilder()
            .addQueryParameter("limit", PAGE_SIZE.toString())
            .addQueryParameter("page", safePage.toString())
            .addQueryParameter("sort", filters.sort)
        val refererBuilder = (source.root + "/browse").toHttpUrl().newBuilder()
            .addQueryParameter("sort", filters.sort)
        if (filters.query.isNotBlank()) {
            val trimmed = filters.query.trim()
            builder.addQueryParameter("q", trimmed)
            refererBuilder.addQueryParameter("q", trimmed)
        }
        filters.year?.let {
            builder.addQueryParameter("year", it.toString())
            refererBuilder.addQueryParameter("year", it.toString())
        }
        filters.season?.let {
            val upper = it.uppercase(Locale.ROOT)
            builder.addQueryParameter("season", upper)
            refererBuilder.addQueryParameter("season", upper)
        }
        filters.types.forEach {
            builder.addQueryParameter("type", it)
            refererBuilder.addQueryParameter("type", it)
        }
        filters.genres.mapNotNull(GotakuSource::genreId).forEach {
            builder.addQueryParameter("genre[]", it)
            refererBuilder.addQueryParameter("genre", it)
        }
        filters.status.forEach {
            builder.addQueryParameter("status", it)
            refererBuilder.addQueryParameter("status", it)
        }
        if (safePage > 1) refererBuilder.addQueryParameter("page", safePage.toString())

        val root = requestPlainOrDecrypt(builder.build().toString(), refererBuilder.build().toString(), source)
        val items = root.optJSONArray("data") ?: JSONArray()
        val meta = root.optJSONObject("meta")
        val hasNextPage = when {
            meta != null && meta.has("has_more") && !meta.isNull("has_more") -> meta.optBoolean("has_more")
            else -> root.optJSONObject("pagination")
                ?.takeIf { !it.isNull("last_page") }
                ?.optInt("last_page", safePage + 1)
                ?.let { safePage < it }
                ?: (items.length() >= PAGE_SIZE)
        }
        return SearchPage(
            results = items.toAnimeList(),
            page = safePage,
            hasNextPage = hasNextPage
        )
    }

    override suspend fun fetchTitles(sort: String, page: Int, source: CatalogSource): List<Anime> {
        val safePage = page.coerceAtLeast(1)
        val url = (source.root + "/api/v1/titles").toHttpUrl().newBuilder()
            .addQueryParameter("limit", PAGE_SIZE.toString())
            .addQueryParameter("page", safePage.toString())
            .addQueryParameter("sort", sort)
            .build().toString()
        val referer = (source.root + "/browse").toHttpUrl().newBuilder()
            .addQueryParameter("sort", sort)
            .apply { if (safePage > 1) addQueryParameter("page", safePage.toString()) }
            .build().toString()
        return requestPlainOrDecrypt(url, referer, source).optJSONArray("data").toAnimeList()
    }

    override suspend fun loadAnime(sourceId: String, source: CatalogSource): Anime? {
        val encodedId = JvmUrlUtils.encodeComponent(sourceId)
        val url = source.root + "/api/v1/titles/" + encodedId
        val referer = source.root + "/title/" + encodedId
        val root = requestPlainOrDecrypt(url, referer, source)
        val data = root.optJSONObject("data") ?: root
        return GotakuSource.anime(data.optJSONObject("title") ?: data, sourceId)
    }

    override suspend fun loadEpisodes(animeId: String, source: CatalogSource): List<Episode> {
        val encodedId = JvmUrlUtils.encodeComponent(animeId)
        val url = source.root + "/api/v1/titles/" + encodedId + "/episodes"
        val referer = source.root + "/title/" + encodedId
        val root = decryptCall(url, source, referer)
        return GotakuSource.episodes(root.optJSONArray("data"), animeId)
    }

    override suspend fun json(url: String, source: CatalogSource): JSONObject {
        val referer = refererFor(url, source)
        return if (isEncryptedUrl(url)) {
            decryptCall(url, source, referer)
        } else {
            requestPlainOrDecrypt(url, referer, source)
        }
    }

    suspend fun decryptCall(
        url: String,
        source: CatalogSource,
        referer: String = source.root + "/"
    ): JSONObject = decryptCallInternal(url, source, referer, isRetry = false, overrideCreds = null)

    private suspend fun decryptCallInternal(
        url: String,
        source: CatalogSource,
        referer: String,
        isRetry: Boolean,
        overrideCreds: GotakuCredentials?
    ): JSONObject {
        val creds = overrideCreds ?: credProvider?.getCredentials(source.root) ?: GotakuCredentials(
            version = url.toHttpUrlOrNull()?.queryParameter("k")?.takeIf(String::isNotBlank)
                ?: GotakuCrypto.DEFAULT_API_VERSION,
            seed = GotakuCrypto.DEFAULT_API_SEED,
            info = GotakuCrypto.DEFAULT_HKDF_INFO
        )
        val finalUrl = withApiVersion(url, creds.version)
        val bytes = try {
            requestBytes(finalUrl, null, null, apiHeaders(referer), source)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val is426 = error.message?.contains("HTTP 426") == true
            if (!isRetry && is426) {
                val refreshed = withContext(Dispatchers.IO) {
                    credProvider?.getCredentials(source.root, force = true, replaceStored = true)
                }
                if (refreshed != null && !isSameCredentials(refreshed, creds)) {
                    return decryptCallInternal(url, source, referer, isRetry = true, overrideCreds = refreshed)
                }
            }
            throw error
        }
        val plain = GotakuCrypto.decryptApi(bytes, creds.version, creds.seed, creds.info)
            ?: bytes.toString(StandardCharsets.UTF_8).takeIf { it.trimStart().startsWith("{") }
        if (plain != null) return JSONObject(plain)
        if (!isRetry) {
            val refreshed = withContext(Dispatchers.IO) {
                credProvider?.getCredentials(source.root, force = true, replaceStored = true)
            }
            if (refreshed != null && !isSameCredentials(refreshed, creds)) {
                return decryptCallInternal(url, source, referer, isRetry = true, overrideCreds = refreshed)
            }
        }
        error("Could not decrypt source response")
    }

    private suspend fun requestPlainOrDecrypt(url: String, referer: String, source: CatalogSource): JSONObject {
        val bytes = requestBytes(url, null, null, apiHeaders(referer), source)
        val key = url.toHttpUrlOrNull()?.queryParameter("k") ?: GotakuCrypto.DEFAULT_API_VERSION
        val plain = bytes.toString(StandardCharsets.UTF_8).takeIf { it.trimStart().startsWith("{") }
            ?: GotakuCrypto.decryptApi(bytes, key)
            ?: credProvider?.getCredentials(source.root)?.let { creds ->
                GotakuCrypto.decryptApi(bytes, creds.version, creds.seed, creds.info)
            }
            ?: error("Could not decrypt source response")
        return JSONObject(plain)
    }

    private fun isSameCredentials(a: GotakuCredentials, b: GotakuCredentials): Boolean =
        a.version == b.version && a.info == b.info && a.seed.contentEquals(b.seed)

    private fun apiHeaders(referer: String): Map<String, String> = mapOf(
        "Accept" to "application/json",
        "Accept-Language" to "en-US,en;q=0.9",
        "Referer" to referer,
        "Sec-Fetch-Dest" to "empty",
        "Sec-Fetch-Mode" to "cors",
        "Sec-Fetch-Site" to "same-origin"
    )

    private fun withApiVersion(url: String, version: String): String {
        val parsed = url.toHttpUrlOrNull() ?: return url
        val builder = parsed.newBuilder().query(null)
        var replaced = false
        for (name in parsed.queryParameterNames) {
            if (name == "k") {
                if (!replaced) {
                    builder.addQueryParameter("k", version)
                    replaced = true
                }
            } else {
                parsed.queryParameterValues(name).forEach { value ->
                    builder.addQueryParameter(name, value)
                }
            }
        }
        if (!replaced) builder.addQueryParameter("k", version)
        return builder.build().toString()
    }

    private fun isEncryptedUrl(url: String): Boolean =
        url.contains("/episodes/") || url.toHttpUrlOrNull()?.queryParameter("k") != null

    private fun refererFor(url: String, source: CatalogSource): String {
        val segments = url.toHttpUrlOrNull()?.pathSegments ?: return "${source.root}/"
        if (segments.size >= 4 && segments[0] == "api" && segments[1] == "v1" && segments[2] == "titles") {
            val slug = segments[3]
            if (slug.isNotBlank()) return "${source.root}/title/${JvmUrlUtils.encodeComponent(slug)}"
        }
        if (segments == listOf("api", "v1", "titles")) return "${source.root}/browse"
        return "${source.root}/"
    }

    private fun JSONArray?.toAnimeList(): List<Anime> {
        val array = this ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            array.optJSONObject(index)?.let { GotakuSource.anime(it) }
        }
    }

    private companion object {
        const val PAGE_SIZE = 28
    }
}
