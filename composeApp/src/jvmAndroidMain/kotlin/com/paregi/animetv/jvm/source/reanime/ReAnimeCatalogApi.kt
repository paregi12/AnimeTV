package com.paregi.animetv.jvm.source.reanime

import com.paregi.animetv.domain.Anime
import com.paregi.animetv.domain.Episode
import com.paregi.animetv.domain.SearchFilters
import com.paregi.animetv.domain.SearchPage
import com.paregi.animetv.jvm.JvmClock
import com.paregi.animetv.jvm.JvmLruCache
import com.paregi.animetv.jvm.JvmUrlUtils
import com.paregi.animetv.jvm.source.CatalogSource
import com.paregi.animetv.jvm.source.SourceCatalogApi
import com.paregi.animetv.jvm.source.SourceRequestBytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.util.Locale

/** ReAnime catalog endpoints, filters, response decoding, and offset pagination. */
class ReAnimeCatalogApi(
    private val requestBytes: SourceRequestBytes,
    private val cacheGeneration: () -> Long = { 0L }
) : SourceCatalogApi {
    private data class DetailCacheKey(val cacheGen: Long, val root: String, val sourceId: String)
    private data class CachedDetail(val root: JSONObject, val timestampMs: Long)
    private data class LatestCursorKey(val cacheGen: Long, val root: String, val page: Int)
    private data class LatestCursorValue(val cursor: String, val timestampMs: Long)

    private val animeDetailCache = JvmLruCache<DetailCacheKey, CachedDetail>(32)
    private val latestCursorCache = JvmLruCache<LatestCursorKey, LatestCursorValue>(16)

    override suspend fun search(filters: SearchFilters, page: Int, source: CatalogSource): SearchPage {
        val safePage = page.coerceAtLeast(1)
        val offset = (safePage - 1) * PAGE_SIZE
        val builder = (source.root + "/api/v1/search").toHttpUrl().newBuilder()
            .addQueryParameter("limit", PAGE_SIZE.toString())
            .addQueryParameter("offset", offset.toString())
            .addQueryParameter(
                "sort",
                when (filters.sort.lowercase(Locale.ROOT)) {
                    "year", "year_desc" -> "year_desc"
                    "score", "score_desc" -> "score_desc"
                    else -> "popularity_desc"
                }
            )
        if (filters.query.isNotBlank()) builder.addQueryParameter("q", filters.query.trim())
        filters.year?.let { builder.addQueryParameter("year", it.toString()) }
        filters.season?.let { builder.addQueryParameter("season", it.uppercase(Locale.ROOT)) }
        filters.types.forEach { builder.addQueryParameter("format", it) }
        filters.status.mapNotNull(::mapStatus).forEach { builder.addQueryParameter("status", it) }
        val genres = filters.genres.mapNotNull(ReAnimeSource::genreName)
        if (genres.isNotEmpty()) builder.addQueryParameter("genre", genres.joinToString(","))

        val root = json(builder.build().toString(), source)
        val items = root.optJSONArray("results") ?: root.optJSONArray("data") ?: JSONArray()
        val respOffset = root.optInt("offset", offset)
        val respLimit = root.optInt("limit", PAGE_SIZE).takeIf { it > 0 } ?: PAGE_SIZE
        val total = root.optInt("total", -1)
        val hasNextPage = if (total >= 0) {
            (respOffset + respLimit) < total
        } else {
            if (!root.isNull("has_more")) root.optBoolean("has_more") else items.length() >= PAGE_SIZE
        }
        return SearchPage(
            results = items.toAnimeList(),
            page = safePage,
            hasNextPage = hasNextPage
        )
    }

    override suspend fun fetchTitles(sort: String, page: Int, source: CatalogSource): List<Anime> {
        val safePage = page.coerceAtLeast(1)
        val offset = (safePage - 1) * HOME_PAGE_SIZE
        if (sort == "latest_aired" || sort == "latest") {
            val cacheGen = cacheGeneration()
            val cursor = if (safePage > 1) {
                latestCursorCache.get(LatestCursorKey(cacheGen, source.root, safePage))
                    ?.takeIf { JvmClock.monotonicMillis() - it.timestampMs < DETAIL_CACHE_TTL_MS }
                    ?.cursor
            } else {
                null
            }
            if (safePage == 1 || !cursor.isNullOrBlank()) {
                val latest = try {
                    val builder = (source.root + "/api/v1/home/latest-aired").toHttpUrl().newBuilder()
                        .addQueryParameter("limit", HOME_PAGE_SIZE.toString())
                        .addQueryParameter("lang", "sub")
                    if (!cursor.isNullOrBlank()) {
                        builder.addQueryParameter("cursor", cursor)
                    }
                    val root = json(builder.build().toString(), source)
                    val hasMore = !root.isNull("has_more") && root.optBoolean("has_more", false)
                    val nextCursor = root.takeIf { !it.isNull("next_cursor") }
                        ?.optString("next_cursor")
                        ?.takeIf { it.isNotBlank() }
                    val nextKey = LatestCursorKey(cacheGen, source.root, safePage + 1)
                    if (hasMore && nextCursor != null) {
                        latestCursorCache.put(nextKey, LatestCursorValue(nextCursor, JvmClock.monotonicMillis()))
                    } else {
                        latestCursorCache.remove(nextKey)
                    }
                    (root.optJSONArray("data") ?: root.optJSONArray("results")).toAnimeList()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    emptyList()
                }
                if (latest.isNotEmpty()) return latest
            }
        }
        if (sort == "trending_day" || sort == "trending_today") {
            val trending = try {
                val url = (source.root + "/api/v1/top/anime").toHttpUrl().newBuilder()
                    .addQueryParameter("period", "today")
                    .addQueryParameter("limit", HOME_PAGE_SIZE.toString())
                    .addQueryParameter("offset", offset.toString())
                    .build().toString()
                val root = json(url, source)
                (root.optJSONArray("data") ?: root.optJSONArray("results")).toAnimeList()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyList()
            }
            if (trending.isNotEmpty()) return trending
        }
        val effectiveSort = when (sort) {
            "latest_aired", "latest", "trending_day", "trending_today", "trending_week", "popular" -> "popularity_desc"
            "top" -> "score_desc"
            else -> sort
        }
        val url = (source.root + "/api/v1/search").toHttpUrl().newBuilder()
            .addQueryParameter("limit", HOME_PAGE_SIZE.toString())
            .addQueryParameter("offset", ((safePage - 1) * HOME_PAGE_SIZE).toString())
            .addQueryParameter("sort", effectiveSort)
            .build().toString()
        val root = json(url, source)
        return (root.optJSONArray("results") ?: root.optJSONArray("data")).toAnimeList()
    }

    override suspend fun loadAnime(sourceId: String, source: CatalogSource): Anime? {
        val root = fetchAnimeDetailRoot(sourceId, source)
        val data = root.optJSONObject("data") ?: root
        return ReAnimeSource.anime(data, sourceId)
    }

    override suspend fun loadEpisodes(animeId: String, source: CatalogSource): List<Episode> = coroutineScope {
        val encodedId = JvmUrlUtils.encodeComponent(animeId)
        val detailsDeferred = async {
            try {
                val root = fetchAnimeDetailRoot(animeId, source)
                root.optJSONObject("data") ?: root
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }
        val thumbnailsDeferred = async {
            val detail = detailsDeferred.await() ?: return@async null
            val anilistId = detail.optPositiveInt("anilist_id")
            val malId = detail.optPositiveInt("mal_id")
            if (anilistId <= 0 && malId <= 0) return@async null
            fetchThumbnails(anilistId, malId, source)
        }
        val episodesRoot = json(source.root + "/api/v1/anime/$encodedId/episodes?limit=2000", source)
        val detail = detailsDeferred.await() ?: episodesRoot
        val thumbnails = thumbnailsDeferred.await()
        ReAnimeSource.episodes(episodesRoot.optJSONArray("data"), animeId, detail, thumbnails)
    }

    override suspend fun json(url: String, source: CatalogSource): JSONObject {
        val detailPrefix = "${source.root}/api/v1/anime/"
        if (url.startsWith(detailPrefix)) {
            val rest = url.removePrefix(detailPrefix)
            if (rest.isNotBlank() && '/' !in rest && '?' !in rest) {
                return fetchAnimeDetailRoot(JvmUrlUtils.decodeComponent(rest), source)
            }
        }
        return fetchJsonUncached(url, source)
    }

    private suspend fun fetchAnimeDetailRoot(sourceId: String, source: CatalogSource): JSONObject {
        val cacheKey = DetailCacheKey(cacheGeneration(), source.root, sourceId)
        val now = JvmClock.monotonicMillis()
        animeDetailCache.get(cacheKey)?.takeIf { now - it.timestampMs < DETAIL_CACHE_TTL_MS }?.let {
            return it.root
        }
        val root = fetchJsonUncached(source.root + "/api/v1/anime/" + JvmUrlUtils.encodeComponent(sourceId), source)
        animeDetailCache.put(cacheKey, CachedDetail(root, JvmClock.monotonicMillis()))
        return root
    }

    private suspend fun fetchJsonUncached(url: String, source: CatalogSource): JSONObject {
        val bytes = requestBytes(
            url,
            null,
            null,
            mapOf(
                "Accept" to "application/json, text/plain, */*",
                "Referer" to "${source.root}/home"
            ),
            source
        )
        return JSONObject(bytes.toString(StandardCharsets.UTF_8))
    }

    private suspend fun fetchThumbnails(
        anilistId: Int,
        malId: Int,
        source: CatalogSource
    ): Map<String, String>? {
        val pathId = if (anilistId > 0) anilistId.toString() else "0"
        val url = (source.root + "/api/thumbnails/" + pathId).toHttpUrl().newBuilder().apply {
            if (malId > 0) addQueryParameter("mal", malId.toString())
        }.build().toString()
        return try {
            val root = json(url, source)
            val thumbs = root.optJSONObject("thumbnails") ?: return null
            buildMap {
                val keys = thumbs.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (!thumbs.isNull(key)) {
                        thumbs.optString(key).takeIf(String::isNotBlank)?.let { put(key, it) }
                    }
                }
            }.takeIf { it.isNotEmpty() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    private fun mapStatus(status: String): String? = when (status.trim().uppercase(Locale.ROOT)) {
        "FINISHED" -> "Finished"
        "RELEASING" -> "Releasing"
        "NOT_YET_RELEASED" -> "Not Yet Released"
        "CANCELLED" -> "Cancelled"
        else -> status.trim().takeIf(String::isNotBlank)
    }

    private fun JSONObject.optPositiveInt(key: String): Int =
        if (isNull(key)) 0 else opt(key)?.toString()?.trim()?.toIntOrNull()?.takeIf { it > 0 } ?: 0

    private fun JSONArray?.toAnimeList(): List<Anime> {
        val array = this ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            array.optJSONObject(index)?.let { ReAnimeSource.anime(it) }
        }
    }

    private companion object {
        const val PAGE_SIZE = 36
        const val HOME_PAGE_SIZE = 28
        const val DETAIL_CACHE_TTL_MS = 3 * 60_000L
    }
}
