package com.paregi.animetv.desktop

import com.paregi.animetv.domain.AccountProvider
import com.paregi.animetv.domain.AccountRepository
import com.paregi.animetv.domain.AccountState
import com.paregi.animetv.domain.Anime
import com.paregi.animetv.domain.AnimeTrackingState
import com.paregi.animetv.domain.LoginPollResult
import com.paregi.animetv.domain.LoginSession
import com.paregi.animetv.domain.TrackedAnimePage

internal class DesktopAccountRepository : AccountRepository {
    override suspend fun readAccounts(): AccountState = AccountState()

    override suspend fun startLogin(provider: AccountProvider): LoginSession {
        error("Account login is not yet wired up on desktop")
    }

    override suspend fun pollLogin(session: LoginSession): LoginPollResult =
        LoginPollResult.Failed("Account login is not yet wired up on desktop")

    override suspend fun cancelLogin(session: LoginSession) = Unit

    override suspend fun disconnect(provider: AccountProvider) = Unit

    override suspend fun loadTracking(anime: Anime): AnimeTrackingState = AnimeTrackingState()

    override suspend fun setTracking(anime: Anime, provider: AccountProvider, tracked: Boolean) = Unit

    override suspend fun loadAccountList(
        provider: AccountProvider,
        status: String,
        page: Int
    ): TrackedAnimePage = TrackedAnimePage()

    override suspend fun updateTrackedProgress(anime: Anime, episodeNumber: Int) = Unit
}
