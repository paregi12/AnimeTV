package com.paregi.animetv.desktop

import com.paregi.animetv.domain.AiringEntry
import com.paregi.animetv.domain.AnimeDetails
import com.paregi.animetv.domain.AnimeRepository
import com.paregi.animetv.domain.Episode
import com.paregi.animetv.domain.HomeFeed
import com.paregi.animetv.domain.PlaybackChoice
import com.paregi.animetv.domain.PlaybackStreamType
import com.paregi.animetv.domain.SearchFilters
import com.paregi.animetv.domain.SearchPage

internal class DesktopAnimeRepository : AnimeRepository {
    override suspend fun loadHome(useAniListTrending: Boolean, highResolutionImages: Boolean): HomeFeed =
        HomeFeed()

    override suspend fun search(filters: SearchFilters, page: Int): SearchPage =
        SearchPage(results = emptyList(), page = page, hasNextPage = false)

    override suspend fun loadDetails(animeId: String): AnimeDetails {
        error("Desktop catalog source is not yet wired up")
    }

    override suspend fun loadSchedule(day: Int?, includeNonJapan: Boolean): List<AiringEntry> = emptyList()

    override suspend fun loadEpisodes(animeId: String): List<Episode> = emptyList()

    override suspend fun resolvePlayback(
        episodeId: String,
        preferDub: Boolean,
        mirrorIndex: Int,
        subtitleLanguage: String,
        hasSub: Boolean,
        requestedStreamType: PlaybackStreamType?
    ): PlaybackChoice {
        error("Desktop playback resolver is not yet wired up")
    }
}
