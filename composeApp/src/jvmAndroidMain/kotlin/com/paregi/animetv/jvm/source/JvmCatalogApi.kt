package com.paregi.animetv.jvm.source

import com.paregi.animetv.domain.Anime
import com.paregi.animetv.domain.Episode
import com.paregi.animetv.domain.SearchFilters
import com.paregi.animetv.domain.SearchPage
import com.paregi.animetv.jvm.GotakuCredProvider
import com.paregi.animetv.jvm.source.gotaku.GotakuCatalogApi
import com.paregi.animetv.jvm.source.reanime.ReAnimeCatalogApi
import org.json.JSONObject

/** Routes catalog operations to the API implementation for the captured source. */
class JvmCatalogApi(
    requestBytes: SourceRequestBytes,
    gotakuCredProvider: GotakuCredProvider? = null,
    cacheGeneration: () -> Long = { 0L }
) : SourceCatalogApi {
    private val gotaku = GotakuCatalogApi(requestBytes, gotakuCredProvider)
    private val reAnime = ReAnimeCatalogApi(requestBytes, cacheGeneration)

    override suspend fun search(filters: SearchFilters, page: Int, source: CatalogSource): SearchPage =
        source.apiFor(gotaku, reAnime).search(filters, page, source)

    override suspend fun fetchTitles(sort: String, page: Int, source: CatalogSource): List<Anime> =
        source.apiFor(gotaku, reAnime).fetchTitles(sort, page, source)

    override suspend fun loadAnime(sourceId: String, source: CatalogSource): Anime? =
        source.apiFor(gotaku, reAnime).loadAnime(sourceId, source)

    override suspend fun loadEpisodes(animeId: String, source: CatalogSource): List<Episode> =
        source.apiFor(gotaku, reAnime).loadEpisodes(animeId, source)

    override suspend fun json(url: String, source: CatalogSource): JSONObject =
        source.apiFor(gotaku, reAnime).json(url, source)

    private fun CatalogSource.apiFor(
        gotaku: SourceCatalogApi,
        reAnime: SourceCatalogApi
    ): SourceCatalogApi = if (isReAnime) reAnime else gotaku
}
