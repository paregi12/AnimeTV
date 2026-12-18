package com.paregi.animetv.jvm.source

import com.paregi.animetv.domain.Anime
import com.paregi.animetv.domain.Episode
import com.paregi.animetv.domain.SearchFilters
import com.paregi.animetv.domain.SearchPage
import org.json.JSONObject

/** Operations implemented by each selectable catalog provider. */
interface SourceCatalogApi {
    suspend fun search(filters: SearchFilters, page: Int, source: CatalogSource): SearchPage
    suspend fun fetchTitles(sort: String, page: Int, source: CatalogSource): List<Anime>
    suspend fun loadAnime(sourceId: String, source: CatalogSource): Anime?
    suspend fun loadEpisodes(animeId: String, source: CatalogSource): List<Episode>
    suspend fun json(url: String, source: CatalogSource): JSONObject
}

typealias SourceRequestBytes = suspend (
    url: String,
    body: String?,
    contentType: String?,
    headers: Map<String, String>,
    source: CatalogSource
) -> ByteArray
