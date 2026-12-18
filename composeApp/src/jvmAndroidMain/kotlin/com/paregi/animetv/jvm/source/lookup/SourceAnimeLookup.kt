package com.paregi.animetv.jvm.source.lookup

import com.paregi.animetv.domain.SearchFilters
import com.paregi.animetv.jvm.source.CatalogSource
import com.paregi.animetv.jvm.source.SourceCatalogApi
import com.paregi.animetv.jvm.source.shared.normalizeAnimeTitle
import kotlinx.coroutines.CancellationException
import java.util.Locale
import kotlin.math.abs

/** Resolves AniList/MAL titles to an exact match from the currently selected playable provider. */
class SourceAnimeLookup(private val catalogApi: SourceCatalogApi) {
    suspend fun resolveSourceId(
        aniListId: String,
        title: String,
        malId: String? = null,
        aliases: List<String> = emptyList(),
        year: Int? = null,
        @Suppress("UNUSED_PARAMETER") status: String? = null,
        source: CatalogSource
    ): String {
        val candidateInputs = (listOf(title) + aliases)
            .map(String::trim)
            .filter(String::isNotEmpty)
        require(candidateInputs.isNotEmpty()) { "AniList title could not be resolved to a source title" }

        val reAnime = source.isReAnime
        val externalTitles = candidateInputs
            .map(::normalizeAnimeTitle)
            .filter(String::isNotEmpty)
            .toSet()
        val searchTitles = candidateInputs
            .distinctBy { normalizeAnimeTitle(it).ifEmpty { it.lowercase(Locale.ROOT) } }
            .take(5)

        var lastError: Exception? = null
        var anySearchSucceeded = false
        for (searchTitle in searchTitles) {
            val candidates = try {
                catalogApi.search(
                    SearchFilters(
                        query = searchTitle,
                        sort = if (reAnime) "popularity_desc" else "trending_day"
                    ),
                    page = 1,
                    source = source
                ).results.also { anySearchSucceeded = true }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                lastError = error
                continue
            }

            candidates.firstOrNull {
                (aniListId.isNotBlank() && it.aniListId == aniListId) ||
                    (malId != null && it.malId == malId)
            }?.let { return it.id }

            if (externalTitles.isNotEmpty()) {
                val exactMatches = candidates.filter { candidate ->
                    val matchingNames = listOfNotNull(candidate.title, candidate.originalTitle) + candidate.titleAliases
                    matchingNames
                        .map(::normalizeAnimeTitle)
                        .filter(String::isNotEmpty)
                        .any { it in externalTitles }
                }
                exactMatches.minByOrNull { candidate ->
                    val candidateYear = candidate.year
                    if (year == null || candidateYear == null) Int.MAX_VALUE
                    else abs(candidateYear - year)
                }?.let { return it.id }
            }
        }
        if (!anySearchSucceeded && lastError != null) throw lastError
        error("This title is not available from the selected source")
    }
}
