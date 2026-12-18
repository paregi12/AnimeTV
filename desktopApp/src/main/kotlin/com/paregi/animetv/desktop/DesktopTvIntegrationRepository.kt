package com.paregi.animetv.desktop

import com.paregi.animetv.domain.Anime
import com.paregi.animetv.domain.Episode
import com.paregi.animetv.domain.HomeFeed
import com.paregi.animetv.domain.TvIntegrationRepository
import com.paregi.animetv.domain.TvLaunchRequest

internal class DesktopTvIntegrationRepository : TvIntegrationRepository {
    override suspend fun updateHomeChannels(feed: HomeFeed) = Unit

    override suspend fun updateContinueWatching(
        anime: Anime,
        episode: Episode,
        positionMs: Long,
        durationMs: Long,
        force: Boolean
    ) = Unit

    override suspend fun clearContinueWatching() = Unit

    override fun setLaunchHandler(handler: ((TvLaunchRequest) -> Unit)?) = Unit
}
