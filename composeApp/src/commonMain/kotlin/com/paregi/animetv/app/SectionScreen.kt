package com.paregi.animetv.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.Dp
import com.paregi.animetv.core.navigation.Section
import com.paregi.animetv.domain.*
import com.paregi.animetv.features.home.HomeScreen
import com.paregi.animetv.features.mylist.AccountListsScreen
import com.paregi.animetv.features.mylist.OriginalStyleMyListScreen
import com.paregi.animetv.features.schedule.ScheduleScreen
import com.paregi.animetv.features.search.SearchScreen
import com.paregi.animetv.features.settings.SettingsScreen

@Composable
internal fun SectionScreen(
    section: Section,
    tvLayout: Boolean,
    settings: AppSettings,
    profileRating: Int,
    profileActivation: Int,
    myListLayout: MyListLayout,
    onMyListLayoutChange: (MyListLayout) -> Unit,
    homeLayout: HomeLayout = HomeLayout.default(),
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onBackToHome: () -> Unit,
    onVoiceSearchResult: (String) -> Unit,
    onSettingsChange: (AppSettings) -> Unit,
    homeFeed: HomeFeed,
    homeLoading: Boolean,
    watchlist: List<Anime>,
    watchHistory: List<WatchProgress>,
    schedule: List<AiringEntry>,
    scheduleLoading: Boolean,
    onRemoveFromWatchlist: (Anime) -> Unit,
    onClearWatchHistory: () -> Unit,
    accountRepository: AccountRepository,
    settingsRepository: SettingsRepository,
    settingsReady: Boolean,
    debugLogRepository: DebugLogRepository,
    searchHistoryRepository: SearchHistoryRepository,
    accountState: AccountState,
    onAccountStateChange: (AccountState) -> Unit,
    repository: AnimeRepository,
    onAnimeSelected: (Anime) -> Unit,
    onHistorySelected: (WatchProgress) -> Unit,
    onContinueWatching: (Anime) -> Unit,
    onScrollOffsetChange: (Dp) -> Unit = {},
    onRefreshHome: () -> Unit = {},
    onAboutFooterClick: (() -> Unit)? = null,
    isAdminProfile: Boolean = true,
    onReloadNeeded: () -> Unit = {},
    currentVersionName: String = "",
    onCheckForUpdate: () -> Unit = {},
    isActiveSection: Boolean = true,
    homeHeroFocusRequester: FocusRequester = remember { FocusRequester() },
    homeFirstShelfFocusRequester: FocusRequester = remember { FocusRequester() },
    homeHeaderDownRequestNonce: Int = 0,
    onNavigateUpFromHomeToHeader: (() -> Unit)? = null,
    myListFirstShelfFocusRequester: FocusRequester = remember { FocusRequester() },
    myListHeaderDownRequestNonce: Int = 0,
    scheduleFirstShelfFocusRequester: FocusRequester = remember { FocusRequester() },
    scheduleHeaderDownRequestNonce: Int = 0,
    onNavigateUpToHeader: (() -> Unit)? = onNavigateUpFromHomeToHeader,
    homeLoadingMoreSections: Set<String> = emptySet(),
    homeExhaustedSections: Set<String> = emptySet(),
    onLoadMoreHomeSection: (String) -> Unit = {}
) {
    when (section) {
        Section.Home -> {
            if (settings.homeWatchlist) {
                AccountListsScreen(
                    watchlist = watchlist,
                    watchHistory = watchHistory,
                    accountRepository = accountRepository,
                    accountState = accountState,
                    profileRating = profileRating,
                    myListLayout = myListLayout,
                    onMyListLayoutChange = onMyListLayoutChange,
                    onOpenAnime = onAnimeSelected,
                    onRemoveFromWatchlist = onRemoveFromWatchlist,
                    onHistorySelected = onHistorySelected,
                    onClearWatchHistory = onClearWatchHistory,
                    onScrollOffsetChange = onScrollOffsetChange,
                    selectedSource = settings.selectedSource,
                    isActiveSection = isActiveSection,
                    firstShelfFocusRequester = homeFirstShelfFocusRequester,
                    headerDownRequestNonce = homeHeaderDownRequestNonce,
                    onNavigateUpToHeader = onNavigateUpToHeader
                )
            } else {
                HomeScreen(
                    homeFeed,
                    homeLoading,
                    settings.largeUi,
                    settings.trailerMode,
                    onAnimeSelected,
                    onContinueWatching,
                    watchHistory = watchHistory,
                    homeLayout = homeLayout,
                    onScrollOffsetChange = onScrollOffsetChange,
                    onRefreshRequested = onRefreshHome,
                    onAboutFooterClick = onAboutFooterClick,
                    wallpaperUrl = settings.wallpaperUrl,
                    sourceName = SourceCatalog.find(settings.selectedSource)?.displayName ?: "Gotaku",
                    isActiveSection = isActiveSection,
                    heroFocusRequester = homeHeroFocusRequester,
                    firstShelfFocusRequester = homeFirstShelfFocusRequester,
                    headerDownRequestNonce = homeHeaderDownRequestNonce,
                    onNavigateUpToHeader = onNavigateUpToHeader,
                    loadingMoreSections = homeLoadingMoreSections,
                    exhaustedSections = homeExhaustedSections,
                    onLoadMoreSection = onLoadMoreHomeSection
                )
            }
        }
        Section.Search -> SearchScreen(
            repository,
            tvLayout,
            settings.selectedSource,
            searchHistoryRepository,
            searchQuery,
            onSearchQueryChange,
            onBackToHome,
            onVoiceSearchResult,
            profileRating,
            profileActivation,
            onAnimeSelected,
            largeUi = settings.largeUi
        )
        Section.MyList -> OriginalStyleMyListScreen(
            watchlist = watchlist,
            watchHistory = watchHistory,
            accountRepository = accountRepository,
            accountState = accountState,
            profileRating = profileRating,
            myListLayout = myListLayout,
            onMyListLayoutChange = onMyListLayoutChange,
            onOpenAnime = remember(onAnimeSelected, settings.selectedSource) {
                { anime -> onAnimeSelected(anime.copy(sourceIndex = settings.selectedSource)) }
            },
            onRemoveFromWatchlist = onRemoveFromWatchlist,
            onHistorySelected = onHistorySelected,
            onClearWatchHistory = onClearWatchHistory,
            onScrollOffsetChange = onScrollOffsetChange,
            selectedSource = settings.selectedSource,
            isActiveSection = isActiveSection,
            firstShelfFocusRequester = myListFirstShelfFocusRequester,
            headerDownRequestNonce = myListHeaderDownRequestNonce,
            onNavigateUpToHeader = onNavigateUpToHeader
        )
        Section.Schedule -> ScheduleScreen(
            schedule,
            scheduleLoading,
            settings.largeUi,
            onAnimeSelected,
            onScrollOffsetChange = onScrollOffsetChange,
            isActiveSection = isActiveSection,
            firstShelfFocusRequester = scheduleFirstShelfFocusRequester,
            headerDownRequestNonce = scheduleHeaderDownRequestNonce,
            onNavigateUpToHeader = onNavigateUpToHeader
        )
        Section.Settings -> SettingsScreen(
            settings,
            onSettingsChange,
            accountRepository,
            accountState,
            onAccountStateChange,
            homeFeed,
            settingsRepository,
            settingsReady,
            debugLogRepository,
            repository,
            tvLayout = tvLayout,
            isAdminProfile = isAdminProfile,
            onReloadNeeded = onReloadNeeded,
            currentVersionName = currentVersionName,
            onCheckForUpdate = onCheckForUpdate
        )
    }
}
