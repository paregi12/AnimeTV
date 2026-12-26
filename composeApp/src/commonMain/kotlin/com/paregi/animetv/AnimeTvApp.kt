package com.paregi.animetv

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.compose.setSingletonImageLoaderFactory
import coil3.request.ImageRequest
import coil3.size.Precision
import com.paregi.animetv.app.ApplicationExitConfirmationDialog
import com.paregi.animetv.app.PlaybackCloseConfirmationDialog
import com.paregi.animetv.app.SectionScreen
import com.paregi.animetv.app.TrackingPromptDialog
import com.paregi.animetv.app.TrackingPromptState
import com.paregi.animetv.app.animeStateSaver
import com.paregi.animetv.app.episodePositionSaver
import com.paregi.animetv.app.episodeStateSaver
import com.paregi.animetv.core.navigation.AppHeader
import com.paregi.animetv.core.navigation.NavFloatingMenu
import com.paregi.animetv.core.navigation.Section
import com.paregi.animetv.core.navigation.SidebarDialog
import com.paregi.animetv.core.theme.IconGlyphs
import com.paregi.animetv.core.theme.LocalAnimeTvColors
import com.paregi.animetv.core.theme.LocalAppToast
import com.paregi.animetv.core.theme.LocalAnimeTvTokens
import com.paregi.animetv.core.theme.LocalIconFont
import com.paregi.animetv.core.theme.LocalImageCdn
import com.paregi.animetv.core.theme.LocalJapaneseTitles
import com.paregi.animetv.core.theme.LocalPerformanceEffects
import com.paregi.animetv.core.theme.LocalGlassGlow
import com.paregi.animetv.core.theme.LocalTransparentTabs
import com.paregi.animetv.core.theme.animeTvThemeColorsFor
import com.paregi.animetv.core.theme.appTypography
import com.paregi.animetv.core.theme.badgeThemeColorsFor
import com.paregi.animetv.core.theme.colorSchemeForTheme
import com.paregi.animetv.core.theme.rememberAnimeTvTokens
import com.paregi.animetv.core.ui.AppToastOverlay
import com.paregi.animetv.core.ui.AppUpdateDialog
import com.paregi.animetv.core.ui.CardStylePreferences
import com.paregi.animetv.core.ui.ConfirmDialog
import com.paregi.animetv.core.ui.ListOrderDialog
import com.paregi.animetv.core.ui.ListOrderItem
import com.paregi.animetv.core.ui.ListOrderMode
import com.paregi.animetv.core.ui.LocalCardStyle
import com.paregi.animetv.core.ui.displayAnimeTitle
import com.paregi.animetv.core.ui.imageCdnUrl
import com.paregi.animetv.domain.AccountProvider
import com.paregi.animetv.domain.AccountRepository
import com.paregi.animetv.domain.AccountState
import com.paregi.animetv.domain.AiringEntry
import com.paregi.animetv.domain.AniListAnimeInfo
import com.paregi.animetv.domain.Anime
import com.paregi.animetv.domain.AnimeDetails
import com.paregi.animetv.domain.AnimeRepository
import com.paregi.animetv.domain.AnimeTrackingState
import com.paregi.animetv.domain.AppSettings
import com.paregi.animetv.domain.AppUpdateCheckResult
import com.paregi.animetv.domain.AppUpdateDownloadProgress
import com.paregi.animetv.domain.AppUpdateDownloadResult
import com.paregi.animetv.domain.AppUpdateInfo
import com.paregi.animetv.domain.AppUpdateRepository
import com.paregi.animetv.domain.DebugLogRepository
import com.paregi.animetv.domain.Episode
import com.paregi.animetv.domain.HomeFeed
import com.paregi.animetv.domain.HomeLayout
import com.paregi.animetv.domain.LibraryRepository
import com.paregi.animetv.domain.LiveSubtitleCue
import com.paregi.animetv.domain.MyListLayout
import com.paregi.animetv.domain.PlaybackChoice
import com.paregi.animetv.domain.PlaybackStreamType
import com.paregi.animetv.domain.ProfileAppearance
import com.paregi.animetv.domain.ProfileDirectory
import com.paregi.animetv.domain.ProfileRepository
import com.paregi.animetv.domain.SearchHistoryRepository
import com.paregi.animetv.domain.SettingsRepository
import com.paregi.animetv.domain.SourceCatalog
import com.paregi.animetv.domain.SubtitleLanguageCatalog
import com.paregi.animetv.domain.SubtitleTrack
import com.paregi.animetv.domain.isAdultAgeRating
import com.paregi.animetv.domain.isAllowedForParentalRating
import com.paregi.animetv.domain.TranslationRateLimitedException
import com.paregi.animetv.domain.TranslationRepository
import com.paregi.animetv.domain.selectTranslatableSubtitleTrack
import com.paregi.animetv.domain.subtitleTrackMatchesLanguage
import com.paregi.animetv.domain.TvIntegrationRepository
import com.paregi.animetv.domain.TvLaunchRequest
import com.paregi.animetv.domain.UserProfile
import com.paregi.animetv.domain.WatchProgress
import com.paregi.animetv.domain.allowedForRating
import com.paregi.animetv.domain.filteredForRating
import com.paregi.animetv.features.details.DetailsScreen
import com.paregi.animetv.features.home.HomeLayoutDialog
import com.paregi.animetv.features.home.firstFocusableShelfIndex
import com.paregi.animetv.features.mylist.MyListLayoutDialog
import com.paregi.animetv.features.player.PlaybackErrorScreen
import com.paregi.animetv.features.player.PlaybackLoadingScreen
import com.paregi.animetv.features.player.PlaybackScreen
import com.paregi.animetv.features.profile.ProfileChooserScreen
import com.paregi.animetv.features.profile.ProfileLoadingScreen
import com.paregi.animetv.features.profile.ProfileOptionsFlowDialog
import com.paregi.animetv.features.profile.curatedWallpapers
import com.paregi.animetv.features.search.SearchScreen
import com.paregi.animetv.features.settings.SettingsScreen
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import com.paregi.animetv.features.settings.SourceMirrorBenchmarkDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

@Composable
fun AnimeTvApp(
    profileRepository: ProfileRepository,
    settingsRepository: SettingsRepository,
    animeRepository: AnimeRepository,
    libraryRepository: LibraryRepository,
    searchHistoryRepository: SearchHistoryRepository,
    accountRepository: AccountRepository,
    tvIntegrationRepository: TvIntegrationRepository,
    translationRepository: TranslationRepository,
    debugLogRepository: DebugLogRepository,
    appUpdateRepository: AppUpdateRepository = object : AppUpdateRepository {},
    onExitApplication: () -> Unit
) {
    setSingletonImageLoaderFactory { context -> buildPlatformImageLoader(context) }

    var profileDirectory by remember { mutableStateOf(ProfileDirectory(emptyList())) }
    var activeProfile by remember { mutableStateOf<UserProfile?>(null) }
    var savedActiveProfilePrefix by rememberSaveable { mutableStateOf<String?>(null) }
    var profileLoading by remember { mutableStateOf(true) }
    var loginScreenStyle by remember { mutableStateOf(1) }
    var profileAppearances by remember { mutableStateOf<Map<String, ProfileAppearance>>(emptyMap()) }
    var loginPreviewProfilePrefix by remember { mutableStateOf<String?>(null) }
    var profileActivation by remember { mutableStateOf(0) }
    var profileChooserOpen by remember { mutableStateOf(false) }
    var profileOptionsOpen by remember { mutableStateOf(false) }
    var profileOptionsStartManage by remember { mutableStateOf(false) }

    var section by rememberSaveable { mutableStateOf(Section.Home) }
    var mainSection by rememberSaveable { mutableStateOf(Section.Home) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var settingsReloadPending by remember { mutableStateOf(false) }
    val scrolledSections = remember { mutableStateMapOf<Section, Boolean>() }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var pendingSearchFilter by remember { mutableStateOf<Pair<Int, String>?>(null) }
    var pendingSearchFilterNonce by remember { mutableIntStateOf(0) }
    var selectedAnime by rememberSaveable(stateSaver = animeStateSaver) { mutableStateOf<Anime?>(null) }
    var retainedDetailAnime by remember { mutableStateOf<Anime?>(null) }
    var retainedAnimeDetails by remember { mutableStateOf<AnimeDetails?>(null) }
    var retainedSynopsis by remember { mutableStateOf<String?>(null) }
    var detailsLoading by remember { mutableStateOf(false) }
    var selectedEpisode by rememberSaveable(stateSaver = episodeStateSaver) { mutableStateOf<Episode?>(null) }
    var resumeEpisodeId by rememberSaveable { mutableStateOf<String?>(null) }
    var animeDetails by remember { mutableStateOf<AnimeDetails?>(null) }
    var directAniListInfoAnimeId by remember { mutableStateOf<String?>(null) }
    var aniListInfoAnimeId by remember { mutableStateOf<String?>(null) }
    var aniListInfo by remember { mutableStateOf<AniListAnimeInfo?>(null) }
    var aniListInfoLoading by remember { mutableStateOf(false) }
    var aniListInfoLoaded by remember { mutableStateOf(false) }
    var aniListInfoError by remember { mutableStateOf<String?>(null) }
    var translatedSynopsis by remember { mutableStateOf<String?>(null) }
    val synopsisTranslationCache = remember { mutableStateMapOf<Pair<String, String>, String>() }
    val translatedSubtitleCache = remember { mutableStateMapOf<Pair<String, String>, SubtitleTrack>() }
    var translationCacheGeneration by remember { mutableIntStateOf(0) }
    var notifiedNoSoftSubKey by remember { mutableStateOf<Pair<String, String>?>(null) }
    var liveTranslatedCues by remember { mutableStateOf<List<LiveSubtitleCue>>(emptyList()) }
    var liveTranslatedCuesChoiceUrl by remember { mutableStateOf<String?>(null) }
    fun clearLiveTranslatedCues() {
        liveTranslatedCues = emptyList()
        liveTranslatedCuesChoiceUrl = null
    }
    fun invalidateTranslationCaches() {
        translatedSubtitleCache.clear()
        synopsisTranslationCache.clear()
        clearLiveTranslatedCues()
        translationCacheGeneration += 1
    }
    val settingsScreenRepository = remember(settingsRepository) {
        object : SettingsRepository by settingsRepository {
            override suspend fun clearCache() {
                try {
                    settingsRepository.clearCache()
                } finally {
                    invalidateTranslationCaches()
                }
            }
        }
    }

    var playerPreviewAnime by remember { mutableStateOf<Anime?>(null) }
    var playerPreviewDetails by remember { mutableStateOf<AnimeDetails?>(null) }
    var playerPreviewLoading by remember { mutableStateOf(false) }
    var playerPreviewSynopsis by remember { mutableStateOf<String?>(null) }
    var playerPreviewTracking by remember { mutableStateOf(AnimeTrackingState()) }
    var playerPreviewTrackingLoading by remember { mutableStateOf(false) }
    var playerPreviewTrackingBusy by remember { mutableStateOf(false) }
    var playerPreviewTrackingMessage by remember { mutableStateOf<String?>(null) }
    var playerPreviewAniListInfoAnimeId by remember { mutableStateOf<String?>(null) }
    var playerPreviewAniListInfo by remember { mutableStateOf<AniListAnimeInfo?>(null) }
    var playerPreviewAniListInfoLoading by remember { mutableStateOf(false) }
    var playerPreviewAniListInfoLoaded by remember { mutableStateOf(false) }
    var playerPreviewAniListInfoError by remember { mutableStateOf<String?>(null) }

    var appSettings by remember { mutableStateOf(AppSettings()) }
    val settingsUpdateMutex = remember { Mutex() }
    var settingsUpdateGeneration by remember { mutableIntStateOf(0) }
    var myListLayout by remember { mutableStateOf(MyListLayout.default()) }
    var homeLayout by remember { mutableStateOf(HomeLayout.default()) }
    var navActionMenuSection by remember { mutableStateOf<Section?>(null) }
    var homeLayoutDialogOpen by remember { mutableStateOf(false) }
    var myListLayoutDialogOpen by remember { mutableStateOf(false) }
    var clearHistoryStage by remember { mutableIntStateOf(0) }
    var settingsReady by remember { mutableStateOf(false) }
    var pendingTvWatchNextSource by remember { mutableStateOf<Int?>(null) }
    var homeFeed by remember { mutableStateOf(HomeFeed()) }
    var homeFeedGeneration by remember { mutableIntStateOf(0) }
    var homeSectionPages by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var homeLoadingMoreSections by remember { mutableStateOf<Set<String>>(emptySet()) }
    var homeExhaustedSections by remember { mutableStateOf<Set<String>>(emptySet()) }
    var watchlist by remember { mutableStateOf(emptyList<Anime>()) }
    var watchHistory by remember { mutableStateOf(emptyList<WatchProgress>()) }
    var accountState by remember { mutableStateOf(AccountState()) }
    var animeTracking by remember { mutableStateOf(AnimeTrackingState()) }
    var trackingLoading by remember { mutableStateOf(false) }
    var trackingBusy by remember { mutableStateOf(false) }
    var trackingMessage by remember { mutableStateOf<String?>(null) }
    var trackingPrompt by remember { mutableStateOf<TrackingPromptState?>(null) }
    var playerTrackingDialogOpen by remember { mutableStateOf(false) }
    var removeTrackingConfirm by remember { mutableStateOf<AccountProvider?>(null) }
    var skippedTrackingPromptIds by remember { mutableStateOf(emptySet<String>()) }
    var schedule by remember { mutableStateOf(emptyList<AiringEntry>()) }
    var scheduleCacheKey by remember { mutableStateOf<Pair<Int, Boolean>?>(null) }
    var scheduleGeneration by remember { mutableIntStateOf(0) }
    var homeLoading by remember { mutableStateOf(true) }
    var scheduleLoading by remember { mutableStateOf(false) }
    var aniListInfoGeneration by remember { mutableIntStateOf(0) }
    var playerPreviewAniListGeneration by remember { mutableIntStateOf(0) }
    var beginEpisodeGeneration by remember { mutableIntStateOf(0) }
    var playbackChoice by remember { mutableStateOf<PlaybackChoice?>(null) }
    var playbackSpeed by remember { mutableStateOf(1f) }
    var playbackStreamOverride by remember { mutableStateOf<PlaybackStreamType?>(null) }
    var playbackMirrorOverride by remember { mutableStateOf<Int?>(null) }
    val livePlaybackPosition = rememberSaveable(selectedEpisode?.id) { LongArray(2) { -1L } }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var tvResumePosition by rememberSaveable(stateSaver = episodePositionSaver) {
        mutableStateOf<Pair<String, Long>?>(null)
    }
    var closePlaybackConfirmation by remember { mutableStateOf(false) }
    var exitConfirmation by remember { mutableStateOf(false) }
    var showPlaybackBackHint by remember { mutableStateOf(false) }
    var sidebarOpen by remember { mutableStateOf(false) }
    var sidebarExitArmed by remember { mutableStateOf(false) }
    var benchmarkSourceIndex by remember { mutableStateOf<Int?>(null) }
    var playbackStartOverride by rememberSaveable(stateSaver = episodePositionSaver) {
        mutableStateOf<Pair<String, Long>?>(null)
    }
    var preloadedPlaybackChoice by remember { mutableStateOf<Pair<String, PlaybackChoice>?>(null) }
    var preloadedAppliedEpisodeId by remember { mutableStateOf<String?>(null) }
    var inFlightPreloadEpisodeId by remember { mutableStateOf<String?>(null) }
    var preloadGeneration by remember { mutableIntStateOf(0) }

    var appToastMessage by remember { mutableStateOf<String?>(null) }
    var appToastVersion by remember { mutableIntStateOf(0) }
    val showToast: (String) -> Unit = remember {
        { message ->
            if (message.isNotBlank()) {
                appToastMessage = message
                appToastVersion += 1
            }
        }
    }
    LaunchedEffect(appToastVersion) {
        if (appToastVersion > 0 && !appToastMessage.isNullOrBlank()) {
            delay(2_000)
            appToastMessage = null
        }
    }

    val coroutineScope = rememberCoroutineScope()
    var pendingAppUpdate by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var appUpdateDialogVisible by remember { mutableStateOf(false) }
    var appUpdateDownloading by remember { mutableStateOf(false) }
    var appUpdateDownloadProgress by remember { mutableStateOf<AppUpdateDownloadProgress?>(null) }
    var appUpdateDownloadError by remember { mutableStateOf<String?>(null) }
    var appUpdateDownloadJob by remember { mutableStateOf<Job?>(null) }
    var appUpdateDownloadGeneration by remember { mutableIntStateOf(0) }
    val showAppUpdateDialog = pendingAppUpdate != null && appUpdateDialogVisible
    var checkingForUpdate by remember { mutableStateOf(false) }
    var startupUpdateChecked by remember(appUpdateRepository) { mutableStateOf(false) }
    var didStartupPlaybackCacheSweep by remember { mutableStateOf(false) }

    LaunchedEffect(settingsReady) {
        if (settingsReady && !didStartupPlaybackCacheSweep) {
            didStartupPlaybackCacheSweep = true
            if (selectedEpisode == null && (!appSettings.progressiveCache || appSettings.autoClearPlaybackCache)) {
                clearPlatformPlaybackCacheAsync()
            }
        }
    }

    LaunchedEffect(appUpdateRepository, profileLoading, settingsReady) {
        if (startupUpdateChecked || profileLoading) return@LaunchedEffect
        if (activeProfile != null && !settingsReady) return@LaunchedEffect
        startupUpdateChecked = true
        when (val result = appUpdateRepository.checkForUpdate(cleanDownloadedApk = true)) {
            is AppUpdateCheckResult.Available -> {
                if (result.autoRemindDisabled) {
                    showToast("Update version ${result.update.versionName} is available...")
                } else if (!appUpdateDownloading) {
                    appUpdateDownloadError = null
                    pendingAppUpdate = result.update
                    appUpdateDialogVisible = true
                }
            }
            else -> Unit
        }
    }

    fun checkForAppUpdates() {
        if (appUpdateDownloading || appUpdateDownloadJob?.isActive == true) {
            appUpdateDownloadError = null
            appUpdateDialogVisible = true
            return
        }
        if (checkingForUpdate) return
        checkingForUpdate = true
        showToast("Checking for updates...")
        coroutineScope.launch {
            try {
                when (val result = appUpdateRepository.checkForUpdate(cleanDownloadedApk = true)) {
                    is AppUpdateCheckResult.Available -> {
                        if (!appUpdateDownloading) {
                            appUpdateDownloadError = null
                            pendingAppUpdate = result.update
                            appUpdateDialogVisible = true
                        }
                    }
                    AppUpdateCheckResult.UpToDate -> showToast("AnimeTV already up to date...")
                    is AppUpdateCheckResult.Error -> showToast(result.message)
                }
            } finally {
                checkingForUpdate = false
            }
        }
    }

    fun downloadAppUpdate(update: AppUpdateInfo) {
        if (appUpdateDownloadJob?.isActive == true || appUpdateDownloading) {
            pendingAppUpdate = pendingAppUpdate ?: update
            appUpdateDialogVisible = true
            return
        }
        val gen = appUpdateDownloadGeneration + 1
        appUpdateDownloadGeneration = gen
        pendingAppUpdate = update
        appUpdateDownloading = true
        appUpdateDownloadProgress = null
        appUpdateDownloadError = null
        appUpdateDialogVisible = true
        val job = coroutineScope.launch {
            try {
                when (
                    val result = appUpdateRepository.downloadAndInstall(update) { progress ->
                        if (appUpdateDownloadGeneration == gen && appUpdateDownloading) {
                            appUpdateDownloadProgress = progress
                        }
                    }
                ) {
                    is AppUpdateDownloadResult.Downloaded -> {
                        if (appUpdateDownloadGeneration == gen) {
                            appUpdateDownloading = false
                            appUpdateDownloadProgress = null
                            appUpdateDownloadError = null
                            appUpdateDialogVisible = false
                            pendingAppUpdate = null
                            showToast("Update has been downloaded (${result.sizeLabel})")
                        }
                    }
                    AppUpdateDownloadResult.AlreadyInProgress -> {
                        if (appUpdateDownloadGeneration == gen) {
                            appUpdateDownloading = false
                            appUpdateDownloadError = null
                            if (!appUpdateDialogVisible) {
                                pendingAppUpdate = null
                            }
                            showToast("Update already in progress")
                        }
                    }
                    is AppUpdateDownloadResult.Error -> {
                        if (appUpdateDownloadGeneration == gen) {
                            appUpdateDownloading = false
                            appUpdateDownloadProgress = null
                            if (appUpdateDialogVisible) {
                                appUpdateDownloadError = result.message
                            } else {
                                appUpdateDownloadError = null
                                pendingAppUpdate = null
                            }
                            showToast("Download Update Failed: ${result.message}")
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } finally {
                if (appUpdateDownloadGeneration == gen) {
                    appUpdateDownloadJob = null
                    appUpdateDownloading = false
                    appUpdateDownloadProgress = null
                }
            }
        }
        if (appUpdateDownloadGeneration == gen && job.isActive) {
            appUpdateDownloadJob = job
        }
    }

    fun hideAppUpdateDialog() {
        appUpdateDownloadError = null
        if (appUpdateDownloading) {
            appUpdateDialogVisible = false
            showToast("Downloading update in background...")
        } else {
            pendingAppUpdate = null
            appUpdateDialogVisible = false
        }
    }

    fun cancelAppUpdateDownload() {
        appUpdateDownloadGeneration += 1
        appUpdateDownloadJob?.cancel()
        appUpdateDownloadJob = null
        appUpdateDownloading = false
        appUpdateDownloadProgress = null
        appUpdateDownloadError = null
        appUpdateDialogVisible = false
        pendingAppUpdate = null
        showToast("Update download cancelled")
    }

    fun selectMainSection(next: Section) {
        if (next == Section.Home || next == Section.MyList || next == Section.Schedule) {
            if (mainSection != next) {
                scrolledSections[next] = false
            }
            mainSection = next
        }
        section = next
    }

    fun refreshHome(clearCache: Boolean = false) {
        val gen = homeFeedGeneration + 1
        homeFeedGeneration = gen
        homeSectionPages = emptyMap()
        homeLoadingMoreSections = emptySet()
        homeExhaustedSections = emptySet()
        homeLoading = true
        coroutineScope.launch {
            if (clearCache) {
                try {
                    settingsRepository.clearCache()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                } finally {
                    invalidateTranslationCaches()
                }
            }
            val currentDomain = appSettings.sourceDomains[appSettings.selectedSource].orEmpty()
            animeRepository.selectSource(appSettings.selectedSource, currentDomain)
            val rating = activeProfile?.parentalRating ?: 6
            val loaded = try {
                animeRepository.loadHome(
                    useAniListTrending = appSettings.aniListSlideshow,
                    highResolutionImages = appSettings.highResolutionBanners
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                HomeFeed()
            }.filteredForRating(rating)
            if (homeFeedGeneration == gen) {
                homeFeed = loaded
                homeLoading = false
            }
        }
    }

    fun loadMoreHomeSection(sectionId: String) {
        if (homeLoading ||
            sectionId in homeLoadingMoreSections ||
            sectionId in homeExhaustedSections ||
            homeFeed.sections.none { it.id == sectionId }
        ) {
            return
        }
        val gen = homeFeedGeneration
        val nextPage = (homeSectionPages[sectionId] ?: 1) + 1
        val rating = activeProfile?.parentalRating ?: 6
        val highResolution = appSettings.highResolutionBanners
        homeLoadingMoreSections = homeLoadingMoreSections + sectionId
        coroutineScope.launch {
            try {
                val pageResult = animeRepository.loadHomeSectionPage(
                    sectionId = sectionId,
                    page = nextPage,
                    highResolutionImages = highResolution
                )
                if (homeFeedGeneration == gen) {
                    val existingSection = homeFeed.sections.firstOrNull { it.id == sectionId }
                    if (existingSection != null) {
                        val existingIds = existingSection.items.mapTo(HashSet(existingSection.items.size)) { it.id }
                        val appended = pageResult.results
                            .asSequence()
                            .filter { it.allowedForRating(rating) }
                            .filter { existingIds.add(it.id) }
                            .toList()
                        if (appended.isNotEmpty()) {
                            homeFeed = homeFeed.copy(
                                sections = homeFeed.sections.map { item ->
                                    if (item.id == sectionId) {
                                        item.copy(items = (item.items + appended).distinctBy { it.id })
                                    } else {
                                        item
                                    }
                                }
                            )
                        }
                        homeSectionPages = homeSectionPages + (sectionId to pageResult.page.coerceAtLeast(nextPage))
                        if (!pageResult.hasNextPage || appended.isEmpty()) {
                            homeExhaustedSections = homeExhaustedSections + sectionId
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
            } finally {
                if (homeFeedGeneration == gen) {
                    homeLoadingMoreSections = homeLoadingMoreSections - sectionId
                }
            }
        }
    }

    fun refreshSchedule(force: Boolean = true) {
        if (!force) return
        val targetProfilePrefix = activeProfile?.prefix
        val targetActivation = profileActivation
        val rating = activeProfile?.parentalRating ?: 6
        val requestedKey = appSettings.selectedSource to appSettings.includeChineseAnime
        val domain = appSettings.sourceDomains[requestedKey.first].orEmpty()
        val gen = scheduleGeneration + 1
        scheduleGeneration = gen
        coroutineScope.launch {
            scheduleLoading = true
            try {
                val loaded = runCatchingCancellable {
                    animeRepository.selectSource(requestedKey.first, domain)
                    animeRepository.loadSchedule(includeNonJapan = requestedKey.second)
                }.getOrDefault(emptyList()).filter { it.anime.allowedForRating(rating) }
                if (scheduleGeneration == gen &&
                    activeProfile?.prefix == targetProfilePrefix &&
                    profileActivation == targetActivation &&
                    (appSettings.selectedSource to appSettings.includeChineseAnime) == requestedKey
                ) {
                    schedule = loaded
                    scheduleCacheKey = requestedKey
                }
            } finally {
                if (scheduleGeneration == gen &&
                    activeProfile?.prefix == targetProfilePrefix &&
                    profileActivation == targetActivation
                ) {
                    scheduleLoading = false
                }
            }
        }
    }

    fun closeSettings() {
        settingsOpen = false
        if (settingsReloadPending) {
            settingsReloadPending = false
            refreshHome()
            if (section == Section.Schedule || scheduleCacheKey != null) {
                scheduleCacheKey = null
                if (section == Section.Schedule) refreshSchedule()
            }
        }
    }

    fun startPlayback(episode: Episode) {
        val currentSource = appSettings.selectedSource
        val savedAnime = (animeDetails?.anime ?: retainedAnimeDetails?.anime ?: selectedAnime)
            ?.copy(sourceIndex = currentSource)
        if (savedAnime != null) {
            val targetProfilePrefix = activeProfile?.prefix
            val targetActivation = profileActivation
            coroutineScope.launch {
                val existing = runCatchingCancellable { libraryRepository.loadHistory(currentSource) }
                    .getOrDefault(watchHistory)
                    .filter {
                        it.animeId == savedAnime.id &&
                            (it.anime?.sourceIndex ?: SourceCatalog.GOTAKU_INDEX) == currentSource &&
                            it.episodeId == episode.id
                    }
                    .maxByOrNull { it.updatedAtEpochMs }
                if (activeProfile?.prefix != targetProfilePrefix || profileActivation != targetActivation) {
                    return@launch
                }
                runCatchingCancellable {
                    libraryRepository.saveProgress(
                        WatchProgress(
                            animeId = savedAnime.id,
                            episodeId = episode.id,
                            positionMs = existing?.positionMs ?: 0L,
                            durationMs = existing?.durationMs ?: 0L,
                            updatedAtEpochMs = 0L,
                            anime = savedAnime,
                            episodeNumber = episode.number
                        )
                    )
                }
                val reloaded = runCatchingCancellable { libraryRepository.loadHistory() }.getOrNull()
                if (activeProfile?.prefix == targetProfilePrefix &&
                    profileActivation == targetActivation
                ) {
                    if (reloaded != null) {
                        watchHistory = reloaded
                    }
                    val topContinue = homeFeed.continueWatching.firstOrNull()
                    if (topContinue?.id != savedAnime.id || topContinue.sourceIndex != savedAnime.sourceIndex) {
                        homeFeed = homeFeed.copy(
                            continueWatching = (listOf(savedAnime) +
                                homeFeed.continueWatching).distinctBy { it.id to it.sourceIndex }
                        )
                    }
                }
            }
        }
        inFlightPreloadEpisodeId = null
        preloadGeneration += 1
        if (preloadedPlaybackChoice?.first == episode.id) {
            preloadedAppliedEpisodeId = episode.id
            playbackChoice = preloadedPlaybackChoice?.second
            preloadedPlaybackChoice = null
            playbackError = null
            selectedEpisode = episode
            return
        }
        preloadedAppliedEpisodeId = null
        playbackChoice = null
        playbackError = null
        selectedEpisode = episode
    }

    fun activateProfile(profile: UserProfile, preserveNavigation: Boolean = false) {
        profileActivation += 1
        profileRepository.activate(profile)
        activeProfile = profile
        savedActiveProfilePrefix = profile.prefix
        profileChooserOpen = false
        profileOptionsOpen = false
        if (!preserveNavigation) {
            section = Section.Home
            mainSection = Section.Home
            scrolledSections.clear()
            selectedAnime = null
            selectedEpisode = null
            searchQuery = ""
        }
        retainedDetailAnime = null
        retainedAnimeDetails = null
        retainedSynopsis = null
        detailsLoading = false
        animeDetails = null
        directAniListInfoAnimeId = null
        aniListInfoAnimeId = null
        aniListInfo = null
        aniListInfoLoading = false
        aniListInfoLoaded = false
        aniListInfoError = null
        translatedSynopsis = null
        appSettings = AppSettings()
        settingsUpdateGeneration += 1
        myListLayout = MyListLayout.default()
        homeLayout = HomeLayout.default()
        homeFeedGeneration += 1
        homeFeed = HomeFeed()
        homeSectionPages = emptyMap()
        homeLoadingMoreSections = emptySet()
        homeExhaustedSections = emptySet()
        homeLoading = true
        schedule = emptyList()
        scheduleCacheKey = null
        scheduleGeneration += 1
        scheduleLoading = false
        aniListInfoGeneration += 1
        playerPreviewAniListGeneration += 1
        beginEpisodeGeneration += 1
        playbackChoice = null
        playbackStreamOverride = null
        playbackMirrorOverride = null
        playbackError = null
        preloadedPlaybackChoice = null
        preloadedAppliedEpisodeId = null
        inFlightPreloadEpisodeId = null
        preloadGeneration += 1
        tvResumePosition = null
        playbackStartOverride = null
        closePlaybackConfirmation = false
        exitConfirmation = false
        showPlaybackBackHint = false
        sidebarOpen = false
        sidebarExitArmed = false
        benchmarkSourceIndex = null
        navActionMenuSection = null
        homeLayoutDialogOpen = false
        myListLayoutDialogOpen = false
        clearHistoryStage = 0
        settingsReady = false
        pendingTvWatchNextSource = null
        settingsOpen = false
        settingsReloadPending = false
        pendingSearchFilter = null
        invalidateTranslationCaches()
        notifiedNoSoftSubKey = null
        playerPreviewAnime = null
        playerPreviewDetails = null
        playerPreviewLoading = false
        playerPreviewSynopsis = null
        playerPreviewTracking = AnimeTrackingState()
        playerPreviewTrackingLoading = false
        playerPreviewTrackingBusy = false
        playerPreviewTrackingMessage = null
        playerPreviewAniListInfoAnimeId = null
        playerPreviewAniListInfo = null
        playerPreviewAniListInfoLoading = false
        playerPreviewAniListInfoLoaded = false
        playerPreviewAniListInfoError = null
        watchlist = emptyList()
        watchHistory = emptyList()
        accountState = AccountState()
        animeTracking = AnimeTrackingState()
        trackingLoading = false
        trackingBusy = false
        trackingMessage = null
        trackingPrompt = null
        playerTrackingDialogOpen = false
        removeTrackingConfirm = null
        skippedTrackingPromptIds = emptySet()
    }

    fun saveProfileDirectory(directory: ProfileDirectory) {
        profileDirectory = directory
        coroutineScope.launch { profileRepository.saveProfiles(directory) }
    }

    fun saveMyListLayout(layout: MyListLayout) {
        myListLayout = layout
        coroutineScope.launch { settingsRepository.saveMyListLayout(layout) }
    }

    fun saveHomeLayout(layout: HomeLayout) {
        homeLayout = layout
        coroutineScope.launch { settingsRepository.saveHomeLayout(layout) }
    }

    fun closePlayerPreview() {
        playerPreviewAniListGeneration += 1
        playerPreviewAnime = null
        playerPreviewDetails = null
        playerPreviewLoading = false
        playerPreviewSynopsis = null
        playerPreviewTracking = AnimeTrackingState()
        playerPreviewTrackingLoading = false
        playerPreviewTrackingBusy = false
        playerPreviewTrackingMessage = null
        playerPreviewAniListInfoAnimeId = null
        playerPreviewAniListInfo = null
        playerPreviewAniListInfoLoading = false
        playerPreviewAniListInfoLoaded = false
        playerPreviewAniListInfoError = null
    }

    fun isAnimeRestricted(anime: Anime): Boolean =
        !anime.isAllowedForParentalRating(activeProfile?.parentalRating ?: 6)

    suspend fun translateSynopsisCached(synopsis: String?, language: String): String? {
        if (synopsis.isNullOrBlank() || language.isBlank() ||
            language in setOf("hard", "nosub", "dub", "en")
        ) return null
        val key = synopsis to language
        synopsisTranslationCache[key]?.let { return it }
        val translated = try {
            translationRepository.translateText(synopsis, language)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        if (!translated.isNullOrBlank()) {
            synopsisTranslationCache[key] = translated
        }
        return translated
    }

    fun requestPreviewAniListInfo(anime: Anime, queryAnime: Anime = anime, retry: Boolean = false) {
        if (!retry && playerPreviewAniListInfoAnimeId == anime.id &&
            (playerPreviewAniListInfoLoading || playerPreviewAniListInfoLoaded)
        ) return
        val targetProfilePrefix = activeProfile?.prefix
        val targetActivation = profileActivation
        val gen = playerPreviewAniListGeneration + 1
        playerPreviewAniListGeneration = gen
        playerPreviewAniListInfoAnimeId = anime.id
        playerPreviewAniListInfo = null
        playerPreviewAniListInfoError = null
        playerPreviewAniListInfoLoading = true
        playerPreviewAniListInfoLoaded = false
        coroutineScope.launch {
            val result = runCatchingCancellable { animeRepository.loadAniListInfo(queryAnime) }
            if (playerPreviewAniListGeneration == gen &&
                activeProfile?.prefix == targetProfilePrefix &&
                profileActivation == targetActivation &&
                playerPreviewAnime?.id == anime.id
            ) {
                playerPreviewAniListInfo = result.getOrNull()
                playerPreviewAniListInfoError = result.exceptionOrNull()?.message
                playerPreviewAniListInfoLoading = false
                playerPreviewAniListInfoLoaded = true
            }
        }
    }

    fun requestAniListInfo(anime: Anime, queryAnime: Anime = anime, retry: Boolean = false) {
        if (!retry && aniListInfoAnimeId == anime.id && (aniListInfoLoading || aniListInfoLoaded)) return
        val targetProfilePrefix = activeProfile?.prefix
        val targetActivation = profileActivation
        val gen = aniListInfoGeneration + 1
        aniListInfoGeneration = gen
        aniListInfoAnimeId = anime.id
        aniListInfo = null
        aniListInfoError = null
        aniListInfoLoading = true
        aniListInfoLoaded = false
        coroutineScope.launch {
            val result = runCatchingCancellable { animeRepository.loadAniListInfo(queryAnime) }
            if (aniListInfoGeneration == gen &&
                activeProfile?.prefix == targetProfilePrefix &&
                profileActivation == targetActivation &&
                selectedAnime?.id == anime.id
            ) {
                aniListInfo = result.getOrNull()
                aniListInfoError = result.exceptionOrNull()?.message
                aniListInfoLoading = false
                aniListInfoLoaded = true
            }
        }
    }

    LaunchedEffect(profileRepository) {
        val directory = runCatchingCancellable { profileRepository.loadProfiles() }
            .getOrElse {
                ProfileDirectory(listOf(UserProfile("", "Default User")), "")
            }
        profileDirectory = directory
        profileLoading = false
        val restoredProfile = directory.profiles.firstOrNull {
            it.prefix == savedActiveProfilePrefix
        }
        val singleProfile = directory.profiles.singleOrNull()
        val defaultProfile = directory.defaultPrefix
            ?.takeIf { it.isNotBlank() }
            ?.let { prefix -> directory.profiles.firstOrNull { it.prefix == prefix } }
        when {
            restoredProfile != null && restoredProfile.pin.isBlank() -> {
                activateProfile(restoredProfile, preserveNavigation = true)
            }
            restoredProfile != null -> {
                loginPreviewProfilePrefix = restoredProfile.prefix
                profileChooserOpen = true
            }
            savedActiveProfilePrefix != null -> {
                savedActiveProfilePrefix = null
                if (singleProfile != null && singleProfile.pin.isBlank()) activateProfile(singleProfile)
                else if (defaultProfile != null && defaultProfile.pin.isBlank()) activateProfile(defaultProfile)
                else profileChooserOpen = true
            }
            singleProfile != null && singleProfile.pin.isBlank() -> activateProfile(singleProfile)
            defaultProfile != null && defaultProfile.pin.isBlank() -> activateProfile(defaultProfile)
            else -> profileChooserOpen = true
        }
    }

    LaunchedEffect(settingsRepository, profileDirectory.profiles, activeProfile?.prefix, profileChooserOpen) {
        if (activeProfile != null && !profileChooserOpen) return@LaunchedEffect
        loginScreenStyle = runCatchingCancellable { settingsRepository.readLoginScreenStyle() }.getOrDefault(1)
        val appearances = mutableMapOf<String, ProfileAppearance>()
        profileDirectory.profiles.forEach { profile ->
            appearances[profile.prefix] = runCatchingCancellable {
                settingsRepository.readProfileAppearance(profile.prefix)
            }.getOrDefault(ProfileAppearance())
        }
        profileAppearances = appearances
        loginPreviewProfilePrefix = loginPreviewProfilePrefix
            ?.takeIf { prefix -> profileDirectory.profiles.any { it.prefix == prefix } }
            ?: profileDirectory.defaultPrefix
            ?.takeIf { prefix -> profileDirectory.profiles.any { it.prefix == prefix } }
            ?: profileDirectory.profiles.firstOrNull()?.prefix
    }

    LaunchedEffect(settingsRepository, activeProfile?.prefix, profileActivation) {
        if (activeProfile == null) {
            settingsReady = false
            return@LaunchedEffect
        }
        val targetProfilePrefix = activeProfile?.prefix
        val targetActivation = profileActivation
        settingsReady = false
        val stored = runCatchingCancellable { settingsRepository.readSettings() }.getOrDefault(AppSettings())
        if (activeProfile?.prefix != targetProfilePrefix || profileActivation != targetActivation) return@LaunchedEffect
        val watchNextSource = pendingTvWatchNextSource?.also { pendingTvWatchNextSource = null }
        val desiredSource = watchNextSource ?: stored.selectedSource
        val availableSource = animeRepository.selectSource(desiredSource, stored.sourceDomains[desiredSource].orEmpty())
        val resolvedSettings = stored.copy(selectedSource = availableSource)
        if (watchNextSource != null && resolvedSettings.selectedSource != stored.selectedSource) {
            runCatchingCancellable { settingsRepository.updateSettings(resolvedSettings) }
        }
        val loadedMyListLayout = runCatchingCancellable { settingsRepository.readMyListLayout() }
            .getOrDefault(MyListLayout.default())
        val loadedHomeLayout = runCatchingCancellable { settingsRepository.readHomeLayout() }
            .getOrDefault(HomeLayout.default())
        if (activeProfile?.prefix == targetProfilePrefix && profileActivation == targetActivation) {
            appSettings = resolvedSettings
            myListLayout = loadedMyListLayout
            homeLayout = loadedHomeLayout
            settingsReady = true
        }
    }

    LaunchedEffect(
        animeRepository,
        settingsReady,
        appSettings.selectedSource,
        appSettings.sourceDomains[appSettings.selectedSource],
        appSettings.aniListSlideshow,
        appSettings.highResolutionBanners,
        activeProfile?.parentalRating,
        profileActivation
    ) {
        if (!settingsReady) return@LaunchedEffect
        val gen = homeFeedGeneration + 1
        homeFeedGeneration = gen
        homeSectionPages = emptyMap()
        homeLoadingMoreSections = emptySet()
        homeExhaustedSections = emptySet()
        val currentDomain = appSettings.sourceDomains[appSettings.selectedSource].orEmpty()
        animeRepository.selectSource(appSettings.selectedSource, currentDomain)
        homeLoading = true
        val rating = activeProfile?.parentalRating ?: 6
        val loaded = try {
            animeRepository.loadHome(
                useAniListTrending = appSettings.aniListSlideshow,
                highResolutionImages = appSettings.highResolutionBanners
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            HomeFeed()
        }.filteredForRating(rating)
        if (homeFeedGeneration == gen) {
            homeFeed = loaded
            homeLoading = false
        }
    }

    LaunchedEffect(libraryRepository, activeProfile?.prefix, profileActivation) {
        if (activeProfile == null) {
            watchlist = emptyList()
            watchHistory = emptyList()
            return@LaunchedEffect
        }
        val targetProfilePrefix = activeProfile?.prefix
        val targetActivation = profileActivation
        val loadedWatchlist = runCatchingCancellable { libraryRepository.loadWatchlist() }.getOrDefault(emptyList())
        val loadedHistory = runCatchingCancellable { libraryRepository.loadHistory() }.getOrDefault(emptyList())
        if (activeProfile?.prefix == targetProfilePrefix && profileActivation == targetActivation) {
            watchlist = loadedWatchlist
            watchHistory = loadedHistory
        }
    }

    LaunchedEffect(showPlaybackBackHint) {
        if (showPlaybackBackHint) {
            delay(2_500)
            showPlaybackBackHint = false
        }
    }

    LaunchedEffect(accountRepository, settingsReady, activeProfile?.prefix, profileActivation) {
        if (!settingsReady || activeProfile == null) return@LaunchedEffect
        val targetProfilePrefix = activeProfile?.prefix
        val targetActivation = profileActivation
        val loadedAccount = runCatchingCancellable { accountRepository.readAccounts() }.getOrDefault(AccountState())
        if (activeProfile?.prefix == targetProfilePrefix && profileActivation == targetActivation) {
            accountState = loadedAccount
        }
    }

    LaunchedEffect(
        selectedAnime?.id,
        selectedAnime?.aniListId,
        selectedAnime?.malId,
        accountState.aniListUsername,
        accountState.malUsername,
        accountRepository,
        settingsReady,
        activeProfile?.prefix,
        profileActivation
    ) {
        if (!settingsReady || activeProfile == null) return@LaunchedEffect
        val anime = selectedAnime
        trackingMessage = null
        if (anime == null) {
            animeTracking = AnimeTrackingState()
            trackingLoading = false
        } else {
            val targetProfilePrefix = activeProfile?.prefix
            val targetActivation = profileActivation
            trackingLoading = true
            try {
                val loaded = runCatchingCancellable { accountRepository.loadTracking(anime) }
                    .getOrDefault(AnimeTrackingState())
                if (activeProfile?.prefix == targetProfilePrefix &&
                    profileActivation == targetActivation &&
                    selectedAnime?.id == anime.id
                ) {
                    animeTracking = loaded
                }
            } finally {
                if (activeProfile?.prefix == targetProfilePrefix &&
                    profileActivation == targetActivation &&
                    selectedAnime?.id == anime.id
                ) {
                    trackingLoading = false
                }
            }
        }
    }

    LaunchedEffect(section, animeRepository, settingsReady, appSettings.selectedSource, appSettings.includeChineseAnime, profileActivation) {
        if (!settingsReady || activeProfile == null) return@LaunchedEffect
        val targetProfilePrefix = activeProfile?.prefix
        val targetActivation = profileActivation
        val requestedScheduleKey = appSettings.selectedSource to appSettings.includeChineseAnime
        if (section == Section.Schedule && scheduleCacheKey != requestedScheduleKey) {
            val gen = scheduleGeneration + 1
            scheduleGeneration = gen
            scheduleLoading = true
            val rating = activeProfile?.parentalRating ?: 6
            val domain = appSettings.sourceDomains[requestedScheduleKey.first].orEmpty()
            try {
                val loaded = runCatchingCancellable {
                    animeRepository.selectSource(requestedScheduleKey.first, domain)
                    animeRepository.loadSchedule(includeNonJapan = requestedScheduleKey.second)
                }.getOrDefault(emptyList()).filter { it.anime.allowedForRating(rating) }
                if (scheduleGeneration == gen &&
                    activeProfile?.prefix == targetProfilePrefix &&
                    profileActivation == targetActivation &&
                    (appSettings.selectedSource to appSettings.includeChineseAnime) == requestedScheduleKey
                ) {
                    schedule = loaded
                    scheduleCacheKey = requestedScheduleKey
                }
            } finally {
                if (scheduleGeneration == gen &&
                    activeProfile?.prefix == targetProfilePrefix &&
                    profileActivation == targetActivation
                ) {
                    scheduleLoading = false
                }
            }
        }
    }

    LaunchedEffect(
        selectedAnime?.id,
        animeRepository,
        appSettings.selectedSource,
        settingsReady,
        activeProfile?.prefix,
        profileActivation
    ) {
        if (!settingsReady || activeProfile == null) return@LaunchedEffect
        val anime = selectedAnime
        if (anime == null) {
            animeDetails = null
            detailsLoading = false
        } else {
            val targetProfilePrefix = activeProfile?.prefix
            val targetActivation = profileActivation
            val requestedSource = appSettings.selectedSource
            animeDetails = null
            detailsLoading = true
            val detailResult = try {
                runCatchingCancellable {
                    animeRepository.selectSource(
                        requestedSource,
                        appSettings.sourceDomains[requestedSource].orEmpty()
                    )
                    animeRepository.loadDetails(anime.id)
                }
            } finally {
                if (activeProfile?.prefix == targetProfilePrefix &&
                    profileActivation == targetActivation &&
                    selectedAnime?.id == anime.id
                ) {
                    detailsLoading = false
                }
            }
            val loadedDetails = detailResult.getOrNull()
            if (activeProfile?.prefix != targetProfilePrefix ||
                profileActivation != targetActivation ||
                selectedAnime?.id != anime.id ||
                appSettings.selectedSource != requestedSource
            ) return@LaunchedEffect
            val detailErrorMessage = detailResult.exceptionOrNull()?.message
            if (loadedDetails == null &&
                (detailErrorMessage == "This title is not available from the selected source" ||
                    detailErrorMessage == "AniList title could not be resolved to a source title")
            ) {
                if (anime.id.startsWith("anilist:") || !anime.aniListId.isNullOrBlank()) {
                    directAniListInfoAnimeId = anime.id
                    requestAniListInfo(anime, anime, retry = false)
                } else {
                    searchQuery = anime.title
                    selectedAnime = null
                    retainedDetailAnime = null
                    retainedAnimeDetails = null
                    retainedSynopsis = null
                    resumeEpisodeId = null
                    section = Section.Search
                }
                return@LaunchedEffect
            }
            if (loadedDetails != null) {
                directAniListInfoAnimeId = null
            }
            animeDetails = loadedDetails
            if (loadedDetails != null &&
                !loadedDetails.anime.allowedForRating(activeProfile?.parentalRating ?: 6)
            ) {
                selectedAnime = null
                retainedDetailAnime = null
                retainedAnimeDetails = null
                retainedSynopsis = null
                resumeEpisodeId = null
                animeDetails = null
                showToast("PARENTAL: Opening anime is not allowed...")
                return@LaunchedEffect
            }
            retainedAnimeDetails = loadedDetails?.copy(
                related = loadedDetails.related.filter { it.allowedForRating(activeProfile?.parentalRating ?: 6) },
                recommendations = loadedDetails.recommendations.filter {
                    it.allowedForRating(activeProfile?.parentalRating ?: 6)
                }
            )
            retainedSynopsis = loadedDetails?.anime?.synopsis ?: anime.synopsis
            val resumeId = resumeEpisodeId
            val startedEpisodeId = if (resumeId != null) {
                loadedDetails?.episodes?.firstOrNull { it.id == resumeId }
                    ?.also(::startPlayback)
                    ?.id
                    .also { resumeEpisodeId = null }
            } else null
            if (loadedDetails != null) {
                val resolvedAnime = loadedDetails.anime.copy(sourceIndex = requestedSource)
                coroutineScope.launch {
                    val currentHistory = runCatchingCancellable {
                        libraryRepository.loadHistory(requestedSource)
                    }.getOrDefault(watchHistory)
                    if (activeProfile?.prefix != targetProfilePrefix ||
                        profileActivation != targetActivation
                    ) return@launch
                    val staleEntries = currentHistory.filter { entry ->
                        entry.animeId == resolvedAnime.id &&
                            entry.episodeId != startedEpisodeId &&
                            selectedEpisode?.id != entry.episodeId &&
                            (entry.anime?.sourceIndex ?: SourceCatalog.GOTAKU_INDEX) == requestedSource &&
                            (entry.episodeNumber.isNullOrBlank() ||
                                (entry.anime?.format.isNullOrBlank() && !resolvedAnime.format.isNullOrBlank()))
                    }
                    var updatedAny = false
                    staleEntries.forEach { entry ->
                        if (activeProfile?.prefix != targetProfilePrefix ||
                            profileActivation != targetActivation
                        ) return@launch
                        if (selectedEpisode?.id == entry.episodeId) return@forEach
                        val epNum = loadedDetails.episodes
                            .firstOrNull { it.id == entry.episodeId }
                            ?.number
                            ?: entry.episodeNumber
                        val needsEpisodeNumber = entry.episodeNumber.isNullOrBlank() && !epNum.isNullOrBlank()
                        val needsFormat = entry.anime?.format.isNullOrBlank() && !resolvedAnime.format.isNullOrBlank()
                        if (needsEpisodeNumber || needsFormat) {
                            val mergedAnime = if (needsFormat) {
                                resolvedAnime
                            } else {
                                entry.anime?.copy(sourceIndex = requestedSource) ?: resolvedAnime
                            }
                            val saved = runCatchingCancellable {
                                libraryRepository.saveProgress(
                                    entry.copy(
                                        anime = mergedAnime,
                                        episodeNumber = epNum
                                    )
                                )
                            }.isSuccess
                            if (saved) updatedAny = true
                        }
                    }
                    if (updatedAny &&
                        activeProfile?.prefix == targetProfilePrefix &&
                        profileActivation == targetActivation
                    ) {
                        val reloaded = runCatchingCancellable { libraryRepository.loadHistory() }.getOrNull()
                        if (reloaded != null &&
                            activeProfile?.prefix == targetProfilePrefix &&
                            profileActivation == targetActivation &&
                            selectedAnime?.id == anime.id
                        ) {
                            watchHistory = reloaded
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(
        selectedAnime?.id,
        animeDetails?.anime?.synopsis,
        appSettings.subtitleLanguage,
        translationRepository
    ) {
        val animeId = selectedAnime?.id
        val synopsis = animeDetails?.anime?.synopsis ?: selectedAnime?.synopsis
        val language = appSettings.subtitleLanguage
        val translated = translateSynopsisCached(synopsis, language)
        translatedSynopsis = translated
        if (animeId != null && selectedAnime?.id == animeId) {
            retainedSynopsis = translated ?: synopsis ?: retainedDetailAnime?.synopsis
        }
    }

    LaunchedEffect(
        playerPreviewAnime?.id,
        animeRepository,
        appSettings.selectedSource,
        settingsReady,
        activeProfile?.prefix,
        profileActivation
    ) {
        if (!settingsReady || activeProfile == null) return@LaunchedEffect
        val preview = playerPreviewAnime
        if (preview == null) {
            playerPreviewDetails = null
            playerPreviewLoading = false
        } else {
            val targetProfilePrefix = activeProfile?.prefix
            val targetActivation = profileActivation
            val requestedSource = appSettings.selectedSource
            playerPreviewDetails = null
            playerPreviewLoading = true
            val result = try {
                runCatchingCancellable {
                    animeRepository.selectSource(
                        requestedSource,
                        appSettings.sourceDomains[requestedSource].orEmpty()
                    )
                    animeRepository.loadDetails(preview.id)
                }
            } finally {
                if (activeProfile?.prefix == targetProfilePrefix &&
                    profileActivation == targetActivation &&
                    playerPreviewAnime?.id == preview.id
                ) {
                    playerPreviewLoading = false
                }
            }
            val loaded = result.getOrNull()
            if (activeProfile?.prefix != targetProfilePrefix ||
                profileActivation != targetActivation ||
                playerPreviewAnime?.id != preview.id ||
                appSettings.selectedSource != requestedSource
            ) return@LaunchedEffect
            if (loaded != null && !loaded.anime.allowedForRating(activeProfile?.parentalRating ?: 6)) {
                closePlayerPreview()
                showToast("PARENTAL: Opening anime is not allowed...")
                return@LaunchedEffect
            }
            if (loaded == null &&
                result.exceptionOrNull()?.message == "This title is not available from the selected source"
            ) {
                showToast("This title is not available from the selected source")
            }
            playerPreviewDetails = loaded
            playerPreviewSynopsis = loaded?.anime?.synopsis ?: preview.synopsis
        }
    }

    LaunchedEffect(
        playerPreviewAnime?.id,
        playerPreviewDetails?.anime?.synopsis,
        appSettings.subtitleLanguage,
        translationRepository
    ) {
        val preview = playerPreviewAnime ?: return@LaunchedEffect
        val synopsis = playerPreviewDetails?.anime?.synopsis ?: preview.synopsis
        val translated = translateSynopsisCached(synopsis, appSettings.subtitleLanguage)
        if (playerPreviewAnime?.id == preview.id) {
            playerPreviewSynopsis = translated ?: synopsis
        }
    }

    LaunchedEffect(
        playerPreviewAnime?.id,
        playerPreviewAnime?.aniListId,
        playerPreviewAnime?.malId,
        playerPreviewDetails?.anime?.aniListId,
        playerPreviewDetails?.anime?.malId,
        accountState.aniListUsername,
        accountState.malUsername,
        accountRepository,
        settingsReady,
        activeProfile?.prefix,
        profileActivation
    ) {
        if (!settingsReady || activeProfile == null) return@LaunchedEffect
        val target = playerPreviewDetails?.anime ?: playerPreviewAnime
        playerPreviewTrackingMessage = null
        if (target == null) {
            playerPreviewTracking = AnimeTrackingState()
            playerPreviewTrackingLoading = false
        } else {
            val targetProfilePrefix = activeProfile?.prefix
            val targetActivation = profileActivation
            playerPreviewTrackingLoading = true
            try {
                val loaded = runCatchingCancellable { accountRepository.loadTracking(target) }
                    .getOrDefault(AnimeTrackingState())
                if (activeProfile?.prefix == targetProfilePrefix &&
                    profileActivation == targetActivation &&
                    (playerPreviewDetails?.anime ?: playerPreviewAnime)?.id == target.id
                ) {
                    playerPreviewTracking = loaded
                }
            } finally {
                if (activeProfile?.prefix == targetProfilePrefix &&
                    profileActivation == targetActivation &&
                    (playerPreviewDetails?.anime ?: playerPreviewAnime)?.id == target.id
                ) {
                    playerPreviewTrackingLoading = false
                }
            }
        }
    }

    val hardSubOnlyPreference = !appSettings.preferDub &&
        playbackStreamOverride == null &&
        prefersHardSub(appSettings.subtitleLanguage)

    LaunchedEffect(
        appSettings.preferDub,
        playbackStreamOverride,
        playbackMirrorOverride,
        appSettings.mirrorServer,
        appSettings.selectedSource,
        hardSubOnlyPreference
    ) {
        preloadedPlaybackChoice = null
        preloadedAppliedEpisodeId = null
        inFlightPreloadEpisodeId = null
        preloadGeneration += 1
    }

    LaunchedEffect(
        selectedEpisode?.id,
        appSettings.preferDub,
        playbackStreamOverride,
        playbackMirrorOverride,
        appSettings.mirrorServer,
        appSettings.selectedSource,
        hardSubOnlyPreference,
        settingsReady,
        activeProfile?.prefix
    ) {
        if (!settingsReady || activeProfile == null) return@LaunchedEffect
        val episode = selectedEpisode ?: return@LaunchedEffect
        if (preloadedAppliedEpisodeId == episode.id && playbackChoice != null) {
            preloadedAppliedEpisodeId = null
            return@LaunchedEffect
        }
        preloadedAppliedEpisodeId = null
        val requestedSource = appSettings.selectedSource
        val requestedMirror = playbackMirrorOverride ?: appSettings.mirrorServer
        val requestedSubtitleLanguage = appSettings.subtitleLanguage
        val requestedPreferDub = appSettings.preferDub
        val requestedStreamOverride = playbackStreamOverride
        val requestedHardSub = hardSubOnlyPreference
        val requestedStreamType = playbackStreamOverride ?: when {
            appSettings.preferDub && episode.hasDub -> PlaybackStreamType.DUB
            requestedHardSub && episode.hasSub -> PlaybackStreamType.SUB
            else -> null
        }
        val preferDub = episode.hasDub &&
            (requestedStreamType == PlaybackStreamType.DUB ||
                (!episode.hasSub && requestedStreamType == null))
        fun requestIsCurrent(): Boolean {
            val currentHardSub = !appSettings.preferDub &&
                playbackStreamOverride == null &&
                prefersHardSub(appSettings.subtitleLanguage)
            val currentMirror = playbackMirrorOverride ?: appSettings.mirrorServer
            return selectedEpisode?.id == episode.id &&
                appSettings.selectedSource == requestedSource &&
                currentMirror == requestedMirror &&
                appSettings.preferDub == requestedPreferDub &&
                playbackStreamOverride == requestedStreamOverride &&
                currentHardSub == requestedHardSub
        }
        playbackChoice = null
        playbackError = null
        try {
            animeRepository.selectSource(
                requestedSource,
                appSettings.sourceDomains[requestedSource].orEmpty()
            )
            val resolvedChoice = animeRepository.resolvePlayback(
                episodeId = episode.id,
                preferDub = preferDub,
                mirrorIndex = requestedMirror,
                subtitleLanguage = requestedSubtitleLanguage,
                hasSub = episode.hasSub,
                requestedStreamType = requestedStreamType
            )
            if (!requestIsCurrent()) return@LaunchedEffect
            playbackChoice = resolvedChoice
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (!requestIsCurrent()) return@LaunchedEffect
            val errMsg = error.message ?: "Could not resolve this episode"
            playbackError = errMsg
            showToast(errMsg)
        }
    }

    LaunchedEffect(
        selectedEpisode?.id,
        playbackChoice?.url,
        appSettings.subtitleLanguage,
        settingsReady,
        activeProfile?.prefix,
        translationCacheGeneration
    ) {
        if (!settingsReady || activeProfile == null) {
            clearLiveTranslatedCues()
            return@LaunchedEffect
        }
        val choice = playbackChoice ?: run {
            clearLiveTranslatedCues()
            return@LaunchedEffect
        }
        val targetLanguage = appSettings.subtitleLanguage
        if (targetLanguage.isBlank() || targetLanguage in setOf("hard", "nosub", "dub", "en")) {
            clearLiveTranslatedCues()
            return@LaunchedEffect
        }
        if (choice.subtitles.any { subtitleTrackMatchesLanguage(it, targetLanguage) }) {
            if (liveTranslatedCuesChoiceUrl != choice.url) clearLiveTranslatedCues()
            return@LaunchedEffect
        }
        val label = SubtitleLanguageCatalog.all.firstOrNull { it.code == targetLanguage }?.label
            ?: targetLanguage
        val sourceTrack = selectTranslatableSubtitleTrack(choice.subtitles)
        if (sourceTrack == null) {
            clearLiveTranslatedCues()
            val noSubKey = choice.url to targetLanguage
            if (notifiedNoSoftSubKey != noSubKey) {
                notifiedNoSoftSubKey = noSubKey
                showToast("No soft subtitles available to translate ($label)")
            }
            return@LaunchedEffect
        }
        val cacheKey = stableSubtitleCacheKey(sourceTrack) to targetLanguage
        val cached = translatedSubtitleCache[cacheKey]
        var rateLimited = false
        clearLiveTranslatedCues()
        val translated = if (cached != null) {
            cached
        } else {
            try {
                animeRepository.translatePlaybackSubtitle(choice, targetLanguage) { cues ->
                    withContext(Dispatchers.Main) {
                        if (playbackChoice?.url == choice.url && appSettings.subtitleLanguage == targetLanguage) {
                            liveTranslatedCuesChoiceUrl = choice.url
                            liveTranslatedCues = cues
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: TranslationRateLimitedException) {
                rateLimited = true
                null
            } catch (_: Exception) {
                null
            }?.also { translatedSubtitleCache[cacheKey] = it }
        }
        if (translated == null) {
            val message = if (rateLimited) {
                "Subtitle translation rate limited ($label) — try again later"
            } else {
                "Subtitle translation failed ($label)"
            }
            showToast(message)
            return@LaunchedEffect
        }
        playbackChoice = playbackChoice?.let { current ->
            val alreadyHasTranslated = current.subtitles.any {
                it.id == translated.id ||
                    (it.id.contains(":translated:") && subtitleTrackMatchesLanguage(it, targetLanguage))
            }
            if (current.url == choice.url && !alreadyHasTranslated) {
                current.copy(subtitles = current.subtitles + translated)
            } else {
                current
            }
        }
    }

    val onSettingsChange: (AppSettings) -> Unit = remember(animeRepository, settingsRepository) {
        { newSettings ->
            val targetProfilePrefix = activeProfile?.prefix
            val targetActivation = profileActivation
            val gen = settingsUpdateGeneration + 1
            settingsUpdateGeneration = gen
            appSettings = newSettings
            loginScreenStyle = newSettings.loginScreenStyle.coerceIn(0, 2)
            coroutineScope.launch {
                settingsUpdateMutex.withLock {
                    if (activeProfile?.prefix != targetProfilePrefix || profileActivation != targetActivation) {
                        return@withLock
                    }
                    val domain = newSettings.sourceDomains[newSettings.selectedSource].orEmpty()
                    val availableSource = animeRepository.selectSource(newSettings.selectedSource, domain)
                    val adjusted = newSettings.copy(selectedSource = availableSource)
                    if (activeProfile?.prefix != targetProfilePrefix || profileActivation != targetActivation) {
                        return@withLock
                    }
                    settingsRepository.updateSettings(adjusted)
                    if (settingsUpdateGeneration == gen &&
                        activeProfile?.prefix == targetProfilePrefix &&
                        profileActivation == targetActivation
                    ) {
                        appSettings = adjusted
                    }
                }
            }
        }
    }

    fun openVoiceSearchResult(value: String) {
        val term = value.trim()
        if (term.isBlank()) return
        searchQuery = term
        section = Section.Search
        coroutineScope.launch { runCatchingCancellable { searchHistoryRepository.record(term) } }
    }

    fun openAnime(anime: Anime, resumeId: String?, allowSourceSwitch: Boolean = false) {
        if (isAnimeRestricted(anime)) {
            showToast("PARENTAL: Opening anime is not allowed...")
        } else {
            closePlayerPreview()
            selectedEpisode = null
            playbackChoice = null
            playbackStreamOverride = null
            playbackMirrorOverride = null
            preloadedPlaybackChoice = null
            preloadedAppliedEpisodeId = null
            inFlightPreloadEpisodeId = null
            preloadGeneration += 1
            aniListInfoGeneration += 1
            beginEpisodeGeneration += 1
            trackingPrompt = null
            playbackError = null
            tvResumePosition = null
            playbackStartOverride = null
            directAniListInfoAnimeId = null
            aniListInfoAnimeId = null
            aniListInfo = null
            aniListInfoLoading = false
            aniListInfoLoaded = false
            aniListInfoError = null
            animeDetails = null
            detailsLoading = true
            translatedSynopsis = null
            val targetSource = if (allowSourceSwitch) {
                SourceCatalog.find(anime.sourceIndex)?.index
            } else null
            if (targetSource != null) {
                if (!settingsReady) {
                    pendingTvWatchNextSource = targetSource
                } else if (targetSource != appSettings.selectedSource) {
                    val updated = appSettings.copy(selectedSource = targetSource)
                    appSettings = updated
                    onSettingsChange(updated)
                }
            }
            val effectiveAnime = when {
                targetSource != null -> anime.copy(sourceIndex = targetSource)
                settingsReady -> anime.copy(sourceIndex = appSettings.selectedSource)
                else -> anime
            }
            retainedDetailAnime = effectiveAnime
            retainedAnimeDetails = null
            retainedSynopsis = effectiveAnime.synopsis
            resumeEpisodeId = resumeId
            selectedAnime = effectiveAnime
        }
    }

    fun openPlayerPreview(anime: Anime) {
        if (isAnimeRestricted(anime)) {
            showToast("PARENTAL: Opening anime is not allowed...")
            return
        }
        closePlayerPreview()
        val effectiveAnime = if (settingsReady) anime.copy(sourceIndex = appSettings.selectedSource) else anime
        playerPreviewSynopsis = effectiveAnime.synopsis
        playerPreviewLoading = true
        playerPreviewAnime = effectiveAnime
    }

    fun saveActiveContinueWatching() {
        val anime = selectedAnime
        val episode = selectedEpisode
        val position = livePlaybackPosition[0].takeIf { it >= 0L }
        val duration = livePlaybackPosition[1].takeIf { it >= 0L }
        if (anime != null && episode != null && position != null && duration != null) {
            coroutineScope.launch {
                tvIntegrationRepository.updateContinueWatching(
                    anime = anime,
                    episode = episode,
                    positionMs = position,
                    durationMs = duration,
                    force = true
                )
            }
        }
    }

    fun leavePlayback() {
        saveActiveContinueWatching()
        val animeToFlush = selectedAnime
        val detailsAnimeToFlush = animeDetails?.anime ?: retainedAnimeDetails?.anime
        val episodeToFlush = selectedEpisode
        val positionToFlush = livePlaybackPosition[0].takeIf { it >= 0L }
        val durationToFlush = livePlaybackPosition[1].takeIf { it >= 0L }
        val currentSource = appSettings.selectedSource
        val shouldFlushProgress = animeToFlush != null && episodeToFlush != null &&
            positionToFlush != null && durationToFlush != null &&
            (positionToFlush > 0L || durationToFlush > 0L)
        closePlayerPreview()
        livePlaybackPosition[0] = -1L
        livePlaybackPosition[1] = -1L
        selectedEpisode = null
        playbackChoice = null
        playbackStreamOverride = null
        playbackMirrorOverride = null
        preloadedPlaybackChoice = null
        preloadedAppliedEpisodeId = null
        inFlightPreloadEpisodeId = null
        preloadGeneration += 1
        beginEpisodeGeneration += 1
        playbackError = null
        tvResumePosition = null
        playbackStartOverride = null
        closePlaybackConfirmation = false
        showPlaybackBackHint = false
        notifiedNoSoftSubKey = null
        clearLiveTranslatedCues()
        playerTrackingDialogOpen = false
        removeTrackingConfirm = null
        val targetProfilePrefix = activeProfile?.prefix
        val targetActivation = profileActivation
        coroutineScope.launch {
            if (shouldFlushProgress && animeToFlush != null && episodeToFlush != null &&
                positionToFlush != null && durationToFlush != null &&
                activeProfile?.prefix == targetProfilePrefix &&
                profileActivation == targetActivation
            ) {
                val savedAnime = (detailsAnimeToFlush ?: animeToFlush).copy(sourceIndex = currentSource)
                runCatchingCancellable {
                    libraryRepository.saveProgress(
                        WatchProgress(
                            animeId = savedAnime.id,
                            episodeId = episodeToFlush.id,
                            positionMs = positionToFlush,
                            durationMs = durationToFlush,
                            updatedAtEpochMs = 0L,
                            anime = savedAnime,
                            episodeNumber = episodeToFlush.number
                        )
                    )
                }
            }
            if (activeProfile?.prefix == targetProfilePrefix &&
                profileActivation == targetActivation
            ) {
                val reloaded = runCatchingCancellable { libraryRepository.loadHistory() }.getOrNull()
                if (reloaded != null &&
                    activeProfile?.prefix == targetProfilePrefix &&
                    profileActivation == targetActivation
                ) {
                    watchHistory = reloaded
                }
            }
        }
    }

    fun requestPlaybackClose(fromSystemBack: Boolean) {
        when {
            appSettings.closeConfirmation == 1 -> closePlaybackConfirmation = true
            appSettings.closeConfirmation == 2 -> leavePlayback()
            fromSystemBack && showPlaybackBackHint -> leavePlayback()
            fromSystemBack -> {
                showPlaybackBackHint = true
                showToast("Press back again to close playback...")
            }
            else -> leavePlayback()
        }
    }

    fun returnToProfileChooserOrExit() {
        val onlyProfile = profileDirectory.profiles.singleOrNull()
        if (onlyProfile != null && onlyProfile.pin.isBlank()) {
            onExitApplication()
            return
        }
        loginPreviewProfilePrefix = activeProfile?.prefix
        savedActiveProfilePrefix = null
        activeProfile = null
        profileChooserOpen = false
        profileOptionsOpen = false
        section = Section.Home
        mainSection = Section.Home
        selectedAnime = null
        selectedEpisode = null
        playbackChoice = null
        playbackError = null
        playerPreviewAnime = null
        settingsOpen = false
        benchmarkSourceIndex = null
        navActionMenuSection = null
        homeLayoutDialogOpen = false
        myListLayoutDialogOpen = false
        clearHistoryStage = 0
        trackingPrompt = null
        playerTrackingDialogOpen = false
        removeTrackingConfirm = null
        closePlaybackConfirmation = false
        exitConfirmation = false
        sidebarOpen = false
        sidebarExitArmed = false
        settingsReady = false
        schedule = emptyList()
        scheduleCacheKey = null
        scheduleGeneration += 1
        scheduleLoading = false
        aniListInfoGeneration += 1
        playerPreviewAniListGeneration += 1
        beginEpisodeGeneration += 1
        invalidateTranslationCaches()
        notifiedNoSoftSubKey = null
    }

    fun handleApplicationBack() {
        when {
            showAppUpdateDialog -> hideAppUpdateDialog()
            removeTrackingConfirm != null -> removeTrackingConfirm = null
            playerTrackingDialogOpen -> playerTrackingDialogOpen = false
            trackingPrompt != null -> trackingPrompt = null
            closePlaybackConfirmation -> closePlaybackConfirmation = false
            exitConfirmation -> exitConfirmation = false
            clearHistoryStage > 0 -> clearHistoryStage = 0
            homeLayoutDialogOpen -> homeLayoutDialogOpen = false
            myListLayoutDialogOpen -> myListLayoutDialogOpen = false
            benchmarkSourceIndex != null -> benchmarkSourceIndex = null
            profileOptionsOpen -> profileOptionsOpen = false
            navActionMenuSection != null -> navActionMenuSection = null
            settingsOpen -> closeSettings()
            playerPreviewAnime != null -> closePlayerPreview()
            selectedEpisode != null && playbackChoice == null && playbackError == null -> leavePlayback()
            selectedEpisode != null -> requestPlaybackClose(fromSystemBack = true)
            selectedAnime != null -> selectedAnime = null
            profileChooserOpen -> profileChooserOpen = false
            sidebarOpen && sidebarExitArmed -> {
                sidebarExitArmed = false
                sidebarOpen = false
                if (appSettings.exitMode == 4) returnToProfileChooserOrExit()
                else onExitApplication()
            }
            sidebarOpen -> sidebarOpen = false
            section == Section.Search -> section = mainSection
            section != Section.Home -> selectMainSection(Section.Home)
            else -> when (appSettings.exitMode) {
                1 -> exitConfirmation = true
                2 -> returnToProfileChooserOrExit()
                3, 4 -> {
                    sidebarExitArmed = true
                    sidebarOpen = true
                }
                else -> onExitApplication()
            }
        }
    }

    val currentTvLaunchHandler = rememberUpdatedState<(TvLaunchRequest) -> Unit> { request ->
        playbackStartOverride = null
        openAnime(
            request.anime,
            request.episodeId,
            allowSourceSwitch = !request.episodeId.isNullOrBlank()
        )
        tvResumePosition = request.episodeId?.let { it to request.positionMs }
    }
    DisposableEffect(tvIntegrationRepository, activeProfile?.prefix) {
        if (activeProfile != null) {
            tvIntegrationRepository.setLaunchHandler { request -> currentTvLaunchHandler.value(request) }
        }
        onDispose { tvIntegrationRepository.setLaunchHandler(null) }
    }

    fun trackAndPlay(anime: Anime, episode: Episode, providers: List<AccountProvider>) {
        val targetProfilePrefix = activeProfile?.prefix
        val targetActivation = profileActivation
        val targetAnimeId = selectedAnime?.id
        val gen = beginEpisodeGeneration
        coroutineScope.launch {
            trackingBusy = true
            trackingMessage = null
            try {
                var failure: String? = null
                providers.forEach { provider ->
                    if (activeProfile?.prefix != targetProfilePrefix ||
                        profileActivation != targetActivation ||
                        selectedAnime?.id != targetAnimeId ||
                        beginEpisodeGeneration != gen
                    ) return@launch
                    runCatchingCancellable { accountRepository.setTracking(anime, provider, true) }
                        .onFailure { failure = it.message ?: "Could not update tracking" }
                }
                val loadedTracking = if (activeProfile?.prefix == targetProfilePrefix &&
                    profileActivation == targetActivation &&
                    selectedAnime?.id == targetAnimeId &&
                    beginEpisodeGeneration == gen
                ) {
                    runCatchingCancellable { accountRepository.loadTracking(anime) }.getOrNull()
                } else null
                if (activeProfile?.prefix == targetProfilePrefix &&
                    profileActivation == targetActivation &&
                    selectedAnime?.id == targetAnimeId &&
                    beginEpisodeGeneration == gen
                ) {
                    if (loadedTracking != null) {
                        animeTracking = loadedTracking
                    }
                    trackingMessage = failure
                    if (failure != null) showToast(failure)
                    startPlayback(episode)
                }
            } finally {
                if (activeProfile?.prefix == targetProfilePrefix &&
                    profileActivation == targetActivation
                ) {
                    trackingBusy = false
                }
            }
        }
    }

    fun beginEpisode(anime: Anime, episode: Episode, startPositionMs: Long? = null) {
        val gen = beginEpisodeGeneration + 1
        beginEpisodeGeneration = gen
        val episodes = animeDetails?.episodes.orEmpty()
        val index = episodes.indexOfFirst { it.id == episode.id }
        val playableEpisode = if (appSettings.skipFiller && episode.filler) {
            episodes.drop(index + 1).firstOrNull { !it.filler }
        } else episode
        playbackStartOverride = playableEpisode?.let { playable ->
            startPositionMs?.let { playable.id to if (playable.id == episode.id) it else 0L }
        }
        if (playableEpisode == null) {
            showToast("No non-filler episodes remaining to play")
            return
        }
        if (appSettings.malTrackingDialog == 0) {
            startPlayback(playableEpisode)
            return
        }
        val targetProfilePrefix = activeProfile?.prefix
        val targetActivation = profileActivation
        val targetAnimeId = selectedAnime?.id
        val trackingAnime = animeDetails?.anime?.takeIf { it.id == anime.id } ?: anime
        coroutineScope.launch {
            val state = runCatchingCancellable { accountRepository.loadTracking(trackingAnime) }
                .getOrDefault(AnimeTrackingState())
            if (activeProfile?.prefix != targetProfilePrefix ||
                profileActivation != targetActivation ||
                selectedAnime?.id != targetAnimeId ||
                beginEpisodeGeneration != gen
            ) return@launch
            animeTracking = state
            val providers = listOf(
                AccountProvider.ANILIST to state.aniList,
                AccountProvider.MAL to state.mal
            )
            val untracked = providers.filter { (_, entry) -> entry.canTrack && !entry.isTracked }
                .map { it.first }
            when (appSettings.malTrackingDialog) {
                1 -> if (untracked.isNotEmpty() && trackingAnime.id !in skippedTrackingPromptIds) {
                    trackingPrompt = TrackingPromptState(trackingAnime, playableEpisode, untracked)
                } else startPlayback(playableEpisode)
                2, 3, 4 -> {
                    val desired = when (appSettings.malTrackingDialog) {
                        2 -> listOf(AccountProvider.ANILIST)
                        3 -> listOf(AccountProvider.MAL)
                        else -> listOf(AccountProvider.ANILIST, AccountProvider.MAL)
                    }
                    val toAdd = desired.filter { it in untracked }
                    if (toAdd.isEmpty()) startPlayback(playableEpisode)
                    else trackAndPlay(trackingAnime, playableEpisode, toAdd)
                }
                else -> startPlayback(playableEpisode)
            }
        }
    }

    val appBackEnabled = selectedEpisode != null || selectedAnime != null || playerPreviewAnime != null ||
        profileChooserOpen || profileOptionsOpen || sidebarOpen || sidebarExitArmed ||
        settingsOpen || section != Section.Home || navActionMenuSection != null ||
        homeLayoutDialogOpen || myListLayoutDialogOpen || benchmarkSourceIndex != null ||
        clearHistoryStage > 0 || trackingPrompt != null || playerTrackingDialogOpen ||
        removeTrackingConfirm != null || showAppUpdateDialog ||
        closePlaybackConfirmation || exitConfirmation ||
        (activeProfile != null && appSettings.exitMode != 0)

    PlatformBackHandler(
        enabled = appBackEnabled,
        onBack = ::handleApplicationBack
    )
    PlatformPlaybackOrientation(landscape = selectedEpisode != null && activeProfile != null)

    val chooserVisible = activeProfile == null || profileChooserOpen
    val loginAppearance = profileAppearances[loginPreviewProfilePrefix] ?: ProfileAppearance()
    val visibleTheme = if (chooserVisible) {
        if (loginScreenStyle == 0) "theme_purple" else loginAppearance.theme
    } else appSettings.theme
    val themeColors = remember(visibleTheme) { animeTvThemeColorsFor(visibleTheme) }

    val appFont = platformFontFamily(icon = false)
    val iconFont = platformFontFamily(icon = true)
    val colorScheme = remember(visibleTheme, chooserVisible) {
        colorSchemeForTheme(visibleTheme, loginScreen = chooserVisible)
    }
    val typography = remember(appFont) { appTypography(appFont) }
    val baseTextStyle = LocalTextStyle.current
    val appTextStyle = remember(baseTextStyle, appFont) {
        baseTextStyle.copy(fontFamily = appFont)
    }
    val clickSound = rememberPlatformClickSound(appSettings.navigationSound)
    val cardStyle = remember(
        visibleTheme,
        chooserVisible,
        appSettings.cardSize,
        appSettings.cardRadius,
        appSettings.badgeStyle
    ) {
        CardStylePreferences(
            cardSize = if (chooserVisible) 0 else appSettings.cardSize,
            cardRadius = if (chooserVisible) 0 else appSettings.cardRadius,
            badgeStyle = if (chooserVisible) 0 else appSettings.badgeStyle,
            badgeColors = badgeThemeColorsFor(visibleTheme)
        )
    }

    val navHazeState = rememberHazeState()
    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography
    ) {
        CompositionLocalProvider(
            LocalAnimeTvColors provides themeColors,
            LocalAppToast provides showToast,
            LocalTextStyle provides appTextStyle,
            LocalIconFont provides iconFont,
            LocalPerformanceEffects provides appSettings.performanceEffects,
            LocalJapaneseTitles provides appSettings.japaneseTitles,
            LocalImageCdn provides appSettings.useImageCdn,
            LocalTransparentTabs provides appSettings.transparentTabs,
            LocalGlassGlow provides appSettings.mobileNavGlow,
            LocalNavHazeState provides navHazeState.takeIf {
                activeProfile != null && appSettings.transparentTabs && selectedEpisode == null
            },
            LocalNavigationSound provides clickSound,
            LocalCardStyle provides cardStyle
        ) {
            Surface(Modifier.fillMaxSize(), color = Color.Black) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val portraitLayout = maxHeight > maxWidth
                    val density = LocalDensity.current
                    val statusInsets = WindowInsets.statusBars
                    val navInsets = WindowInsets.navigationBars
                    val sysStatHeight = if (portraitLayout) {
                        with(density) { statusInsets.getTop(this).toDp() }
                    } else 0.dp
                    val sysNavHeight = if (portraitLayout) {
                        with(density) { navInsets.getBottom(this).toDp() }
                    } else 0.dp
                    val isTouchDevice = platformIsTouchDevice()
                    val tokens = rememberAnimeTvTokens(
                        maxWidth = maxWidth,
                        maxHeight = maxHeight,
                        sysStatHeight = sysStatHeight,
                        sysNavHeight = sysNavHeight,
                        fontSizeTier = if (chooserVisible) 0 else appSettings.fontSize,
                        largeUi = if (chooserVisible) false else appSettings.largeUi,
                        animationTier = appSettings.animation,
                        isTouch = isTouchDevice
                    )

                    CompositionLocalProvider(LocalAnimeTvTokens provides tokens) {
                        val escapeBackRegistry = remember { EscapeBackRegistry() }
                        ProvideEscapeBackRegistry(escapeBackRegistry) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .onKeyEvent { event ->
                                    if (event.type == KeyEventType.KeyDown &&
                                        (event.key == Key.Escape ||
                                            (event.key == Key.Back &&
                                                (event.isRepeatKeyDown() || appBackEnabled || escapeBackRegistry.hasActive()))) &&
                                        activeProfile != null &&
                                        !profileChooserOpen &&
                                        !profileOptionsOpen &&
                                        !showAppUpdateDialog &&
                                        benchmarkSourceIndex == null &&
                                        navActionMenuSection == null &&
                                        !homeLayoutDialogOpen &&
                                        !myListLayoutDialogOpen &&
                                        trackingPrompt == null &&
                                        !playerTrackingDialogOpen &&
                                        removeTrackingConfirm == null &&
                                        !closePlaybackConfirmation &&
                                        !exitConfirmation &&
                                        clearHistoryStage == 0
                                    ) {
                                        if (!event.isRepeatKeyDown() && !escapeBackRegistry.dispatch()) {
                                            handleApplicationBack()
                                        }
                                        true
                                    } else false
                                }
                        ) {
                            if (activeProfile == null) {
                                if (profileLoading) {
                                    ProfileLoadingScreen()
                                } else {
                                    ProfileChooserScreen(
                                        profiles = profileDirectory.profiles,
                                        defaultPrefix = profileDirectory.defaultPrefix,
                                        preferredPrefix = loginPreviewProfilePrefix,
                                        allowCancel = false,
                                        loginScreenStyle = loginScreenStyle,
                                        appearance = loginAppearance,
                                        backdropColor = themeColors.loginBg,
                                        onSelected = ::activateProfile,
                                        onCancel = {},
                                        onPreviewProfile = { loginPreviewProfilePrefix = it.prefix },
                                        onExitApplication = onExitApplication
                                    )
                                }
                            } else {
                                val platformContext = LocalPlatformContext.current
                                val capW = if (portraitLayout) 1080 else 1920
                                val capH = if (portraitLayout) 1920 else 1080
                                val viewportW = with(density) { tokens.screenWidth.roundToPx().coerceIn(1, capW) }
                                val viewportH = with(density) { tokens.screenHeight.roundToPx().coerceIn(1, capH) }
                                val localWallpaper = remember(appSettings.wallpaperUrl) {
                                    curatedWallpapers.firstOrNull { it.source == appSettings.wallpaperUrl }
                                }
                                val wallpaperUrl = remember(appSettings.wallpaperUrl, localWallpaper) {
                                    appSettings.wallpaperUrl.takeIf {
                                        localWallpaper == null && it.isNotBlank()
                                    }
                                }
                                val useNavHaze = appSettings.transparentTabs && selectedEpisode == null
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .then(if (useNavHaze) Modifier.hazeSource(state = navHazeState) else Modifier)
                                ) {
                                if (localWallpaper != null) {
                                    Image(
                                        painter = platformImagePainter(localWallpaper.drawable!!),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else if (wallpaperUrl != null) {
                                    val wallpaperRequest = remember(platformContext, wallpaperUrl, viewportW, viewportH) {
                                        ImageRequest.Builder(platformContext)
                                            .data(wallpaperUrl)
                                            .size(viewportW, viewportH)
                                            .precision(Precision.INEXACT)
                                            .build()
                                    }
                                    AsyncImage(
                                        model = wallpaperRequest,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                if (localWallpaper != null || wallpaperUrl != null) {
                                    Box(
                                        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f))
                                    )
                                }
                                if (portraitLayout && selectedEpisode == null) {
                                    val p1 = themeColors.primary1
                                    val bottomTint = Color(
                                        red = p1.red * (0.30f / 0.65f),
                                        green = p1.green * (0.30f / 0.65f),
                                        blue = p1.blue * (0.30f / 0.65f),
                                        alpha = 0.65f
                                    )
                                    Box(
                                        Modifier.fillMaxSize().background(
                                            Brush.verticalGradient(
                                                0.70f to Color.Transparent,
                                                1.00f to bottomTint
                                            )
                                        )
                                    )
                                }
                                }

                                val tvLayout = platformIsTelevision()
                                val headerFocusRequester = remember { FocusRequester() }
                                val homeHeroFocusRequester = remember { FocusRequester() }
                                val homeFirstShelfFocusRequester = remember { FocusRequester() }
                                var homeHeaderDownNonce by remember { mutableIntStateOf(0) }
                                val myListFirstShelfFocusRequester = remember { FocusRequester() }
                                var myListHeaderDownNonce by remember { mutableIntStateOf(0) }
                                val scheduleFirstShelfFocusRequester = remember { FocusRequester() }
                                var scheduleHeaderDownNonce by remember { mutableIntStateOf(0) }
                                var headerFocusNonce by remember { mutableIntStateOf(0) }
                                var lastHeaderSection by remember(activeProfile?.prefix, profileActivation) {
                                    mutableStateOf<Section?>(null)
                                }
                                var headerHasFocus by remember { mutableStateOf(false) }
                                var contentHasFocus by remember { mutableStateOf(false) }
                                val currentShellHasFocus by rememberUpdatedState(headerHasFocus || contentHasFocus)
                                var wasSidebarOpen by remember { mutableStateOf(false) }
                                var pendingSidebarReturnFocus by remember { mutableStateOf(false) }
                                var wasInWindowOverlay by remember { mutableStateOf(false) }
                                var wasHeaderDialog by remember { mutableStateOf(false) }
                                var wasAnyOverlay by remember { mutableStateOf(false) }

                                val modalBlockingBackground = selectedAnime != null ||
                                    settingsOpen ||
                                    sidebarOpen ||
                                    selectedEpisode != null ||
                                    profileChooserOpen ||
                                    profileOptionsOpen ||
                                    navActionMenuSection != null ||
                                    homeLayoutDialogOpen ||
                                    myListLayoutDialogOpen ||
                                    benchmarkSourceIndex != null ||
                                    clearHistoryStage > 0 ||
                                    trackingPrompt != null ||
                                    playerTrackingDialogOpen ||
                                    removeTrackingConfirm != null ||
                                    showAppUpdateDialog ||
                                    closePlaybackConfirmation ||
                                    exitConfirmation
                                val inWindowOverlayActive = settingsOpen ||
                                    sidebarOpen ||
                                    selectedAnime != null ||
                                    selectedEpisode != null ||
                                    section == Section.Search
                                val headerDialogActive = profileChooserOpen ||
                                    navActionMenuSection != null ||
                                    homeLayoutDialogOpen ||
                                    myListLayoutDialogOpen
                                val anyOverlayActive = modalBlockingBackground || section == Section.Search

                                fun requestHeaderFocus() {
                                    if (scrolledSections[mainSection] != true &&
                                        !modalBlockingBackground &&
                                        section != Section.Search &&
                                        runCatching { headerFocusRequester.requestFocus() }.getOrDefault(false)
                                    ) {
                                        return
                                    }
                                    scrolledSections[mainSection] = false
                                    headerFocusNonce += 1
                                }

                                LaunchedEffect(headerFocusNonce) {
                                    if (headerFocusNonce > 0 && !portraitLayout && !modalBlockingBackground && section != Section.Search) {
                                        scrolledSections[mainSection] = false
                                        yield()
                                        withFrameNanos {}
                                        runCatching { headerFocusRequester.requestFocus() }
                                    }
                                }

                                LaunchedEffect(
                                    anyOverlayActive,
                                    sidebarOpen,
                                    profileOptionsOpen,
                                    benchmarkSourceIndex,
                                    activeProfile?.prefix,
                                    profileActivation,
                                    portraitLayout,
                                    tokens.isTouch
                                ) {
                                    if (wasSidebarOpen && !sidebarOpen && (profileOptionsOpen || benchmarkSourceIndex != null)) {
                                        pendingSidebarReturnFocus = true
                                    }
                                    val shouldRestoreImmediate = wasInWindowOverlay || wasHeaderDialog || pendingSidebarReturnFocus
                                    val shouldRestoreOnFallback = wasAnyOverlay && !shouldRestoreImmediate

                                    wasSidebarOpen = sidebarOpen
                                    wasInWindowOverlay = inWindowOverlayActive
                                    wasHeaderDialog = headerDialogActive
                                    wasAnyOverlay = anyOverlayActive

                                    if (!portraitLayout && !tokens.isTouch && !anyOverlayActive) {
                                        if (shouldRestoreImmediate) {
                                            pendingSidebarReturnFocus = false
                                            yield()
                                            withFrameNanos {}
                                            if (!modalBlockingBackground && section != Section.Search && !currentShellHasFocus) {
                                                requestHeaderFocus()
                                            }
                                        } else if (shouldRestoreOnFallback) {
                                            delay(150)
                                            if (!modalBlockingBackground && section != Section.Search && !currentShellHasFocus) {
                                                requestHeaderFocus()
                                            }
                                        } else if (!currentShellHasFocus) {
                                            yield()
                                            withFrameNanos {}
                                            if (!modalBlockingBackground && section != Section.Search && !currentShellHasFocus) {
                                                requestHeaderFocus()
                                            }
                                        }
                                    }
                                }
                                val scrollThreshold = tokens.u * 5f
                                val currentScrollThreshold by rememberUpdatedState(scrollThreshold)
                                val currentSaveMyListLayout by rememberUpdatedState { layout: MyListLayout ->
                                    saveMyListLayout(layout)
                                }
                                val currentCheckForAppUpdates by rememberUpdatedState { checkForAppUpdates() }
                                val currentRequestHeaderFocus by rememberUpdatedState { requestHeaderFocus() }
                                val currentLoadMoreHomeSection by rememberUpdatedState { sectionId: String ->
                                    loadMoreHomeSection(sectionId)
                                }
                                val onMyListLayoutChangeRemembered = remember {
                                    { layout: MyListLayout -> currentSaveMyListLayout(layout) }
                                }
                                val onCheckForUpdateRemembered = remember {
                                    { currentCheckForAppUpdates() }
                                }
                                val onRequestHeaderFocusRemembered = remember {
                                    { currentRequestHeaderFocus() }
                                }
                                val onLoadMoreHomeSectionRemembered = remember {
                                    { sectionId: String -> currentLoadMoreHomeSection(sectionId) }
                                }
                                val sectionSaveableStateHolder = key(activeProfile?.prefix, profileActivation) {
                                    rememberSaveableStateHolder()
                                }
                                val activeEpisode = selectedEpisode
                                val activeAnime = selectedAnime
                                val profileRating = activeProfile?.parentalRating ?: 6
                                val selectedSource = appSettings.selectedSource
                                val sourceWatchlist = remember(watchlist, selectedSource) {
                                    watchlist.filter { it.sourceIndex == selectedSource }
                                }
                                val sourceHistory = remember(watchHistory, selectedSource) {
                                    watchHistory.filter {
                                        (it.anime?.sourceIndex ?: SourceCatalog.GOTAKU_INDEX) == selectedSource
                                    }
                                }
                                val homeWithHistory = remember(homeFeed, sourceHistory, selectedSource, profileRating) {
                                    homeFeed.copy(
                                        continueWatching = (sourceHistory.sortedByDescending { it.updatedAtEpochMs }
                                            .mapNotNull { it.anime } +
                                            homeFeed.continueWatching.filter { it.sourceIndex == selectedSource })
                                            .distinctBy { it.id to it.sourceIndex }
                                    ).filteredForRating(profileRating)
                                }
                                val visibleWatchlist = remember(sourceWatchlist, profileRating) {
                                    sourceWatchlist.filter { it.allowedForRating(profileRating) }
                                }
                                val visibleHistory = remember(sourceHistory, profileRating) {
                                    sourceHistory.sortedByDescending { it.updatedAtEpochMs }
                                        .filter { it.anime?.allowedForRating(profileRating) == true }
                                        .distinctBy { it.animeId }
                                }
                                val visibleSchedule = remember(schedule, profileRating) {
                                    schedule.filter { it.anime.allowedForRating(profileRating) }
                                }
                                val visibleAnimeDetails = remember(animeDetails, profileRating) {
                                    animeDetails?.copy(
                                        related = animeDetails?.related.orEmpty().filter {
                                            it.allowedForRating(profileRating)
                                        },
                                        recommendations = animeDetails?.recommendations.orEmpty().filter {
                                            it.allowedForRating(profileRating)
                                        }
                                    )
                                }
                                val retainedVisibleAnimeDetails = remember(retainedAnimeDetails, profileRating) {
                                    retainedAnimeDetails?.copy(
                                        related = retainedAnimeDetails?.related.orEmpty().filter {
                                            it.allowedForRating(profileRating)
                                        },
                                        recommendations = retainedAnimeDetails?.recommendations.orEmpty().filter {
                                            it.allowedForRating(profileRating)
                                        }
                                    )
                                }

                                val playbackOverlayBlocking = settingsOpen ||
                                    playerPreviewAnime != null ||
                                    sidebarOpen ||
                                    profileChooserOpen ||
                                    profileOptionsOpen ||
                                    navActionMenuSection != null ||
                                    homeLayoutDialogOpen ||
                                    myListLayoutDialogOpen ||
                                    benchmarkSourceIndex != null ||
                                    clearHistoryStage > 0 ||
                                    trackingPrompt != null ||
                                    playerTrackingDialogOpen ||
                                    removeTrackingConfirm != null ||
                                    showAppUpdateDialog ||
                                    closePlaybackConfirmation ||
                                    exitConfirmation

                                Column(
                                    Modifier
                                        .fillMaxSize()
                                        .then(
                                            if (useNavHaze) {
                                                Modifier.hazeSource(state = navHazeState, zIndex = 1f)
                                            } else Modifier
                                        )
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth()
                                    ) {
                                        if (activeEpisode != null) {
                                            val choice = playbackChoice
                                            val episodes = visibleAnimeDetails?.episodes ?: animeDetails?.episodes.orEmpty()
                                            val (previousEpisode, nextEpisode) = remember(
                                                episodes,
                                                activeEpisode.id,
                                                appSettings.skipFiller
                                            ) {
                                                val currentIndex = episodes.indexOfFirst { it.id == activeEpisode.id }
                                                val prev = if (currentIndex > 0) {
                                                    episodes.take(currentIndex).lastOrNull {
                                                        !appSettings.skipFiller || !it.filler
                                                    }
                                                } else null
                                                val next = if (currentIndex >= 0) {
                                                    episodes.drop(currentIndex + 1).firstOrNull {
                                                        !appSettings.skipFiller || !it.filler
                                                    }
                                                } else null
                                                prev to next
                                            }
                                            val playerDetailsAnime = visibleAnimeDetails?.anime ?: activeAnime
                                            val playerBackdropUrl = playerDetailsAnime?.bannerUrl?.takeIf { it.isNotBlank() }
                                                ?: activeAnime?.bannerUrl?.takeIf { it.isNotBlank() }
                                                ?: playerDetailsAnime?.posterUrl?.takeIf { it.isNotBlank() }
                                                ?: activeAnime?.posterUrl
                                            val formattedEpisodeLabel = remember(activeEpisode.id, activeEpisode.number, activeEpisode.title) {
                                                formatPlaybackEpisodeLabel(activeEpisode)
                                            }
                                            val playerDescription = translatedSynopsis
                                                ?: playerDetailsAnime?.synopsis.orEmpty()
                                            val playerGenres = playerDetailsAnime?.genres?.ifEmpty {
                                                activeAnime?.genres.orEmpty()
                                            } ?: activeAnime?.genres.orEmpty()
                                            val playerFormat = playerDetailsAnime?.format ?: activeAnime?.format
                                            val playerQuality = playerDetailsAnime?.status ?: activeAnime?.status
                                            val playerRating = if (
                                                playerDetailsAnime?.adult == true ||
                                                activeAnime?.adult == true ||
                                                isAdultAgeRating(playerDetailsAnime?.rating) ||
                                                isAdultAgeRating(activeAnime?.rating)
                                            ) {
                                                "R+"
                                            } else null
                                            val inWatchlistNow = remember(activeAnime?.id, sourceWatchlist) {
                                                activeAnime != null && sourceWatchlist.any { it.id == activeAnime.id }
                                            }
                                            val isTrackedNow =
                                                animeTracking.aniList.isTracked || animeTracking.mal.isTracked
                                            val playerSubLabel = if (activeAnime?.sourceIndex == SourceCatalog.REANIME_INDEX) {
                                                playbackChoice?.subStreamLabel ?: "Sub"
                                            } else "Hardsub"
                                            val onPlayerToggleWatchlist: () -> Unit = remember(activeAnime, selectedSource, sourceWatchlist) {
                                                {
                                                    activeAnime?.let { anime ->
                                                        val targetAnime = anime.copy(sourceIndex = selectedSource)
                                                        val currentlySaved = sourceWatchlist.any { it.id == targetAnime.id }
                                                        val targetProfilePrefix = activeProfile?.prefix
                                                        val targetActivation = profileActivation
                                                        coroutineScope.launch {
                                                            if (activeProfile?.prefix != targetProfilePrefix ||
                                                                profileActivation != targetActivation
                                                            ) return@launch
                                                            runCatchingCancellable {
                                                                if (currentlySaved) {
                                                                    libraryRepository.removeFromWatchlist(targetAnime.id, selectedSource)
                                                                } else {
                                                                    libraryRepository.addToWatchlist(targetAnime)
                                                                }
                                                            }
                                                            if (activeProfile?.prefix != targetProfilePrefix ||
                                                                profileActivation != targetActivation
                                                            ) return@launch
                                                            val reloaded = runCatchingCancellable {
                                                                libraryRepository.loadWatchlist()
                                                            }.getOrNull()
                                                            if (reloaded != null &&
                                                                activeProfile?.prefix == targetProfilePrefix &&
                                                                profileActivation == targetActivation
                                                            ) {
                                                                watchlist = reloaded
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                            val onPlayerTrackingClick: () -> Unit = remember(activeAnime, accountState, animeTracking) {
                                                {
                                                    val anime = activeAnime
                                                    if (anime != null) {
                                                        val connected =
                                                            accountState.aniListUsername != null ||
                                                                accountState.malUsername != null
                                                        val canAnyTrack =
                                                            animeTracking.aniList.canTrack ||
                                                                animeTracking.mal.canTrack
                                                        when {
                                                            !connected -> showToast(
                                                                "Please login to AniList or MAL first..."
                                                            )
                                                            !canAnyTrack -> showToast("Anime Untrackable...")
                                                            else -> playerTrackingDialogOpen = true
                                                        }
                                                    }
                                                }
                                            }
                                            val onPlayerSearchGenre: (String) -> Unit = remember {
                                                { genre ->
                                                    closePlayerPreview()
                                                    leavePlayback()
                                                    selectedAnime = null
                                                    searchQuery = ""
                                                    pendingSearchFilterNonce += 1
                                                    pendingSearchFilter = pendingSearchFilterNonce to genre
                                                    section = Section.Search
                                                }
                                            }
                                            val onPlayerOpenSettings: () -> Unit = remember {
                                                {
                                                    settingsReloadPending = false
                                                    settingsOpen = true
                                                }
                                            }

                                            if (choice != null) {
                                                val subtitleVariantLanguage = appSettings.subtitleLanguage
                                                    .takeIf { it.isNotBlank() && it != "hard" } ?: "en"
                                                val selectedSubtitleVariant =
                                                    appSettings.subtitleVariants[subtitleVariantLanguage]
                                                        ?: appSettings.subtitleVariant

                                                PlaybackScreen(
                                                    title = activeAnime?.let {
                                                        displayAnimeTitle(it, appSettings.japaneseTitles)
                                                    } ?: "AnimeTV",
                                                    description = playerDescription,
                                                    genres = playerGenres,
                                                    episodes = episodes,
                                                    selectedEpisodeId = activeEpisode.id,
                                                    related = visibleAnimeDetails?.related.orEmpty(),
                                                    recommendations = visibleAnimeDetails?.recommendations.orEmpty(),
                                                    onEpisodeSelected = { episode ->
                                                        playbackStartOverride = null
                                                        activeAnime?.let { beginEpisode(it, episode) }
                                                    },
                                                    onAnimeSelected = ::openPlayerPreview,
                                                    episodeLabel = formattedEpisodeLabel,
                                                    posterUrl = playerBackdropUrl,
                                                    canPrevious = previousEpisode != null,
                                                    canNext = nextEpisode != null,
                                                    choice = choice,
                                                    hasSubStream = activeEpisode.hasSub,
                                                    hasDubStream = activeEpisode.hasDub,
                                                    subStreamLabel = playerSubLabel,
                                                    onStreamTypeChange = { type ->
                                                        playbackStreamOverride = type
                                                        playbackMirrorOverride = 0
                                                    },
                                                    streamServerNames = choice.streamServerNames,
                                                    selectedStreamServerIndex = choice.selectedStreamServerIndex,
                                                    onStreamServerChange = { index ->
                                                        playbackMirrorOverride = null
                                                        onSettingsChange(appSettings.copy(mirrorServer = index))
                                                    },
                                                    playbackSpeed = playbackSpeed,
                                                    onPlaybackSpeedChange = { playbackSpeed = it },
                                                    subtitleLanguage = appSettings.subtitleLanguage,
                                                    subtitleVariant = selectedSubtitleVariant,
                                                    onSubtitleVariantSelected = { variant ->
                                                        onSettingsChange(
                                                            appSettings.copy(
                                                                subtitleVariant = variant,
                                                                subtitleVariants = appSettings.subtitleVariants +
                                                                    (subtitleVariantLanguage to variant)
                                                            )
                                                        )
                                                    },
                                                    audioLanguage = appSettings.audioLanguage,
                                                    onAudioLanguageChange = { language ->
                                                        onSettingsChange(appSettings.copy(audioLanguage = language))
                                                    },
                                                    subtitleStyle = appSettings.subtitleStyle,
                                                    playbackQuality = appSettings.playbackQuality,
                                                    onPlaybackQualityChange = { quality ->
                                                        onSettingsChange(appSettings.copy(playbackQuality = quality))
                                                    },
                                                    autoSkipIntro = appSettings.autoSkipIntro,
                                                    skipFiller = appSettings.skipFiller,
                                                    startPositionMs = remember(
                                                        activeEpisode.id,
                                                        playbackStartOverride,
                                                        tvResumePosition,
                                                        choice.url
                                                    ) {
                                                        livePlaybackPosition[0].takeIf { it >= 0L }
                                                            ?: playbackStartOverride?.takeIf { it.first == activeEpisode.id }?.second
                                                            ?: tvResumePosition?.takeIf { it.first == activeEpisode.id }?.second
                                                            ?: sourceHistory.sortedByDescending { it.updatedAtEpochMs }
                                                                .firstOrNull {
                                                                    it.episodeId == activeEpisode.id &&
                                                                        (activeAnime == null ||
                                                                            it.animeId == activeAnime.id ||
                                                                            it.animeId == visibleAnimeDetails?.anime?.id)
                                                                }?.positionMs
                                                            ?: 0L
                                                    },
                                                    seekSeconds = appSettings.seekSeconds,
                                                    videoScale = appSettings.videoScale,
                                                    videoBuffer = appSettings.videoBuffer,
                                                    progressiveCache = appSettings.progressiveCache,
                                                    cacheSizeMb = appSettings.cacheSizeMb,
                                                    autoClearPlaybackCache = appSettings.autoClearPlaybackCache,
                                                    disableTouchGestures = appSettings.disableTouchGestures,
                                                    liveTranslatedCues = if (liveTranslatedCuesChoiceUrl == choice.url) {
                                                        liveTranslatedCues
                                                    } else {
                                                        emptyList()
                                                    },
                                                    onProgress = { position, duration ->
                                                        livePlaybackPosition[0] = position
                                                        livePlaybackPosition[1] = duration
                                                        activeAnime?.let { anime ->
                                                            val savedAnime = (visibleAnimeDetails?.anime ?: anime)
                                                                .copy(sourceIndex = selectedSource)
                                                            val episodeNumber = activeEpisode.number.toIntOrNull()
                                                                ?: activeEpisode.number.toDoubleOrNull()?.toInt()
                                                            val progressPercent = if (duration > 0) {
                                                                position.toDouble() * 100.0 / duration
                                                            } else 0.0
                                                            val trackingThreshold = appSettings.listProgressMode * 24 + 1
                                                            val targetProfilePrefix = activeProfile?.prefix
                                                            val targetActivation = profileActivation
                                                            if (episodeNumber != null && progressPercent >= trackingThreshold) {
                                                                coroutineScope.launch {
                                                                    if (activeProfile?.prefix == targetProfilePrefix &&
                                                                        profileActivation == targetActivation
                                                                    ) {
                                                                        runCatchingCancellable {
                                                                            accountRepository.updateTrackedProgress(
                                                                                savedAnime,
                                                                                episodeNumber
                                                                            )
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                            coroutineScope.launch {
                                                                runCatchingCancellable {
                                                                    tvIntegrationRepository.updateContinueWatching(
                                                                        savedAnime,
                                                                        activeEpisode,
                                                                        position,
                                                                        duration
                                                                    )
                                                                }
                                                            }
                                                            if (appSettings.preloadNextEpisode && nextEpisode != null &&
                                                                preloadedPlaybackChoice?.first != nextEpisode.id &&
                                                                inFlightPreloadEpisodeId != nextEpisode.id
                                                            ) {
                                                                if (progressPercent >= 80.0) {
                                                                    val targetNext = nextEpisode
                                                                    val expectedGen = preloadGeneration
                                                                    val requestedStreamType = playbackStreamOverride ?: when {
                                                                        appSettings.preferDub && targetNext.hasDub -> PlaybackStreamType.DUB
                                                                        !appSettings.preferDub &&
                                                                            prefersHardSub(appSettings.subtitleLanguage) &&
                                                                            targetNext.hasSub -> PlaybackStreamType.SUB
                                                                        else -> null
                                                                    }
                                                                    val prefDub = targetNext.hasDub &&
                                                                        (requestedStreamType == PlaybackStreamType.DUB ||
                                                                            (!targetNext.hasSub && requestedStreamType == null))
                                                                    val mirrorIdx = playbackMirrorOverride ?: appSettings.mirrorServer
                                                                    val subLang = appSettings.subtitleLanguage
                                                                    inFlightPreloadEpisodeId = targetNext.id
                                                                    coroutineScope.launch {
                                                                        try {
                                                                            val preloaded = animeRepository.resolvePlayback(
                                                                                episodeId = targetNext.id,
                                                                                preferDub = prefDub,
                                                                                mirrorIndex = mirrorIdx,
                                                                                subtitleLanguage = subLang,
                                                                                hasSub = targetNext.hasSub,
                                                                                requestedStreamType = requestedStreamType
                                                                            )
                                                                            if (preloadGeneration == expectedGen) {
                                                                                preloadedPlaybackChoice =
                                                                                    targetNext.id to preloaded
                                                                            }
                                                                        } catch (cancelled: CancellationException) {
                                                                            throw cancelled
                                                                        } catch (_: Throwable) {
                                                                        } finally {
                                                                            if (inFlightPreloadEpisodeId == targetNext.id) {
                                                                                inFlightPreloadEpisodeId = null
                                                                            }
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                            coroutineScope.launch {
                                                                if (activeProfile?.prefix != targetProfilePrefix ||
                                                                    profileActivation != targetActivation
                                                                ) return@launch
                                                                runCatchingCancellable {
                                                                    libraryRepository.saveProgress(
                                                                        WatchProgress(
                                                                            animeId = savedAnime.id,
                                                                            episodeId = activeEpisode.id,
                                                                            positionMs = position,
                                                                            durationMs = duration,
                                                                            updatedAtEpochMs = 0,
                                                                            anime = savedAnime,
                                                                            episodeNumber = activeEpisode.number
                                                                        )
                                                                    )
                                                                }
                                                                if (activeProfile?.prefix != targetProfilePrefix ||
                                                                    profileActivation != targetActivation
                                                                ) return@launch
                                                                val topContinue = homeFeed.continueWatching.firstOrNull()
                                                                val latestEntry = watchHistory
                                                                    .filter {
                                                                        it.animeId == savedAnime.id &&
                                                                            (it.anime?.sourceIndex ?: SourceCatalog.GOTAKU_INDEX) == selectedSource
                                                                    }
                                                                    .maxByOrNull { it.updatedAtEpochMs }
                                                                if (topContinue?.id != savedAnime.id ||
                                                                    topContinue.sourceIndex != savedAnime.sourceIndex ||
                                                                    latestEntry?.episodeId != activeEpisode.id ||
                                                                    latestEntry.episodeNumber != activeEpisode.number ||
                                                                    latestEntry.anime?.format != savedAnime.format
                                                                ) {
                                                                    val reloaded = runCatchingCancellable {
                                                                        libraryRepository.loadHistory()
                                                                    }.getOrNull()
                                                                    if (activeProfile?.prefix == targetProfilePrefix &&
                                                                        profileActivation == targetActivation
                                                                    ) {
                                                                        if (reloaded != null) {
                                                                            watchHistory = reloaded
                                                                        }
                                                                        homeFeed = homeFeed.copy(
                                                                            continueWatching = (listOf(savedAnime) +
                                                                                homeFeed.continueWatching).distinctBy { it.id to it.sourceIndex }
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    },
                                                    onEnded = {
                                                        coroutineScope.launch {
                                                            tvIntegrationRepository.clearContinueWatching()
                                                        }
                                                        if (appSettings.autoNext) {
                                                            nextEpisode?.let {
                                                                playbackStartOverride = null
                                                                startPlayback(it)
                                                            }
                                                        }
                                                    },
                                                    onPrevious = {
                                                        playbackStartOverride = null
                                                        previousEpisode?.let(::startPlayback)
                                                    },
                                                    onNext = {
                                                        playbackStartOverride = null
                                                        nextEpisode?.let(::startPlayback)
                                                    },
                                                    onBack = {
                                                        requestPlaybackClose(fromSystemBack = false)
                                                    },
                                                    showBackHint = showPlaybackBackHint,
                                                    seasons = visibleAnimeDetails?.seasons.orEmpty(),
                                                    onOpenSettings = onPlayerOpenSettings,
                                                    inWatchlist = inWatchlistNow,
                                                    onToggleWatchlist = onPlayerToggleWatchlist,
                                                    isTracked = isTrackedNow,
                                                    onTrackingClick = onPlayerTrackingClick,
                                                    onSearchGenre = onPlayerSearchGenre,
                                                    currentAnimeId = activeAnime?.id.orEmpty(),
                                                    animeFormat = playerFormat,
                                                    animeQuality = playerQuality,
                                                    animeRating = playerRating,
                                                    settingsOverlayOpen = playbackOverlayBlocking
                                                )
                                            } else if (playbackError == null) {
                                                val loadingFocusRequester = remember { FocusRequester() }
                                                LaunchedEffect(activeEpisode.id, playbackOverlayBlocking) {
                                                    if (!playbackOverlayBlocking) {
                                                        yield()
                                                        withFrameNanos {}
                                                        runCatching { loadingFocusRequester.requestFocus() }
                                                    }
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .background(Color.Black)
                                                        .focusProperties { canFocus = !playbackOverlayBlocking }
                                                        .focusRequester(loadingFocusRequester)
                                                        .focusable()
                                                        .onPreviewKeyEvent { event ->
                                                            if (!playbackOverlayBlocking &&
                                                                event.type == KeyEventType.KeyDown &&
                                                                (event.key == Key.Back || event.key == Key.Escape)
                                                            ) {
                                                                leavePlayback()
                                                                true
                                                            } else false
                                                        },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    val backdropModel = imageCdnUrl(playerBackdropUrl, LocalImageCdn.current)
                                                    if (!backdropModel.isNullOrBlank()) {
                                                        val backdropRequest = remember(
                                                            platformContext,
                                                            backdropModel,
                                                            viewportW,
                                                            viewportH
                                                        ) {
                                                            ImageRequest.Builder(platformContext)
                                                                .data(backdropModel)
                                                                .size(viewportW, viewportH)
                                                                .precision(Precision.INEXACT)
                                                                .build()
                                                        }
                                                        AsyncImage(
                                                            model = backdropRequest,
                                                            contentDescription = activeAnime?.let {
                                                                displayAnimeTitle(it, appSettings.japaneseTitles)
                                                            },
                                                            contentScale = ContentScale.Fit,
                                                            modifier = Modifier.fillMaxSize()
                                                        )
                                                    }
                                                }
                                            } else {
                                                val errorStreamType = playbackStreamOverride
                                                    ?: when {
                                                        appSettings.preferDub && activeEpisode.hasDub -> PlaybackStreamType.DUB
                                                        prefersHardSub(appSettings.subtitleLanguage) && activeEpisode.hasSub -> PlaybackStreamType.SUB
                                                        else -> PlaybackStreamType.SOFTSUB
                                                    }
                                                val errorStreamServers = when (activeAnime?.sourceIndex) {
                                                    SourceCatalog.GOTAKU_INDEX -> listOf("Server 1", "Download")
                                                    SourceCatalog.REANIME_INDEX -> listOf("HD-1", "HD-2")
                                                    else -> listOf("Main", "Mirror")
                                                }
                                                PlaybackErrorScreen(
                                                    title = activeAnime?.let {
                                                        displayAnimeTitle(it, appSettings.japaneseTitles)
                                                    } ?: "AnimeTV",
                                                    episodeLabel = formattedEpisodeLabel,
                                                    message = playbackError ?: "This episode stream could not be opened",
                                                    onBack = { requestPlaybackClose(fromSystemBack = false) },
                                                    description = playerDescription,
                                                    genres = playerGenres,
                                                    artworkUrl = playerBackdropUrl,
                                                    canPrevious = previousEpisode != null,
                                                    canNext = nextEpisode != null,
                                                    hasSubStream = activeEpisode.hasSub,
                                                    hasDubStream = activeEpisode.hasDub,
                                                    subStreamLabel = playerSubLabel,
                                                    currentStreamType = errorStreamType,
                                                    streamServerNames = errorStreamServers,
                                                    selectedStreamServerIndex = (playbackMirrorOverride ?: appSettings.mirrorServer)
                                                        .coerceIn(0, errorStreamServers.lastIndex),
                                                    onStreamServerChange = { index ->
                                                        playbackMirrorOverride = null
                                                        onSettingsChange(appSettings.copy(mirrorServer = index))
                                                    },
                                                    onStreamTypeChange = { type ->
                                                        playbackStreamOverride = type
                                                        playbackMirrorOverride = 0
                                                    },
                                                    playbackSpeed = playbackSpeed,
                                                    onPlaybackSpeedChange = { playbackSpeed = it },
                                                    playbackQuality = appSettings.playbackQuality,
                                                    onPlaybackQualityChange = { quality ->
                                                        onSettingsChange(appSettings.copy(playbackQuality = quality))
                                                    },
                                                    audioLanguage = appSettings.audioLanguage,
                                                    onAudioLanguageChange = { language ->
                                                        onSettingsChange(appSettings.copy(audioLanguage = language))
                                                    },
                                                    episodes = episodes,
                                                    selectedEpisodeId = activeEpisode.id,
                                                    currentAnimeId = activeAnime?.id.orEmpty(),
                                                    metadataFormat = playerFormat,
                                                    metadataQuality = playerQuality,
                                                    metadataRating = playerRating,
                                                    seasons = visibleAnimeDetails?.seasons.orEmpty(),
                                                    related = visibleAnimeDetails?.related.orEmpty(),
                                                    recommendations = visibleAnimeDetails?.recommendations.orEmpty(),
                                                    inWatchlist = inWatchlistNow,
                                                    isTracked = isTrackedNow,
                                                    settingsOverlayOpen = playbackOverlayBlocking,
                                                    onPrevious = {
                                                        playbackStartOverride = null
                                                        previousEpisode?.let(::startPlayback)
                                                    },
                                                    onNext = {
                                                        playbackStartOverride = null
                                                        nextEpisode?.let(::startPlayback)
                                                    },
                                                    onEpisodeSelected = { episode ->
                                                        playbackStartOverride = null
                                                        activeAnime?.let { beginEpisode(it, episode) }
                                                    },
                                                    onAnimeSelected = ::openPlayerPreview,
                                                    onOpenSettings = onPlayerOpenSettings,
                                                    onToggleWatchlist = onPlayerToggleWatchlist,
                                                    onTrackingClick = onPlayerTrackingClick,
                                                    onSearchGenre = onPlayerSearchGenre
                                                )
                                            }

                                            androidx.compose.animation.AnimatedVisibility(
                                                visible = choice == null && playbackError == null,
                                                enter = if (tokens.tim5s == 0) EnterTransition.None else fadeIn(
                                                    tween(durationMillis = tokens.tim5s, easing = tokens.easing)
                                                ),
                                                exit = if (tokens.tim5s == 0) ExitTransition.None else fadeOut(
                                                    tween(durationMillis = tokens.tim5s, easing = tokens.easing)
                                                ),
                                                label = "playback-loading-transition"
                                            ) {
                                                PlaybackLoadingScreen()
                                            }
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .focusProperties {
                                                        canFocus = !modalBlockingBackground && section != Section.Search
                                                    }
                                                    .onFocusChanged { contentHasFocus = it.hasFocus }
                                            ) {
                                                AnimatedContent(
                                                    targetState = mainSection,
                                                    transitionSpec = {
                                                        if (tokens.tim3s == 0) {
                                                            EnterTransition.None togetherWith ExitTransition.None
                                                        } else if (tokens.portrait) {
                                                            val enter = fadeIn(
                                                                tween(durationMillis = tokens.tim3s, easing = tokens.easing)
                                                            ) + scaleIn(
                                                                initialScale = 0.7f,
                                                                animationSpec = tween(
                                                                    durationMillis = tokens.tim3s,
                                                                    easing = tokens.easing
                                                                )
                                                            ) + slideInVertically(
                                                                tween(durationMillis = tokens.tim3s, easing = tokens.easing)
                                                            ) { fullHeight -> (fullHeight * 0.02f).toInt() }
                                                            val exit = fadeOut(
                                                                tween(durationMillis = tokens.tim3s, easing = tokens.easing)
                                                            ) + scaleOut(
                                                                targetScale = 0.7f,
                                                                animationSpec = tween(
                                                                    durationMillis = tokens.tim3s,
                                                                    easing = tokens.easing
                                                                )
                                                            ) + slideOutVertically(
                                                                tween(durationMillis = tokens.tim3s, easing = tokens.easing)
                                                            ) { fullHeight -> (fullHeight * 0.02f).toInt() }
                                                            enter togetherWith exit
                                                        } else {
                                                            val enter = fadeIn(
                                                                tween(durationMillis = tokens.tim3s, easing = tokens.easing)
                                                            ) + slideInHorizontally(
                                                                tween(durationMillis = tokens.tim3s, easing = tokens.easing)
                                                            ) { fullWidth ->
                                                                if (targetState == Section.MyList) {
                                                                    (fullWidth * 0.05f).toInt()
                                                                } else {
                                                                    (-fullWidth * 0.10f).toInt()
                                                                }
                                                            }
                                                            val exit = fadeOut(
                                                                tween(durationMillis = tokens.tim3s, easing = tokens.easing)
                                                            ) + slideOutHorizontally(
                                                                tween(durationMillis = tokens.tim3s, easing = tokens.easing)
                                                            ) { fullWidth ->
                                                                if (initialState == Section.MyList) {
                                                                    (fullWidth * 0.05f).toInt()
                                                                } else {
                                                                    (-fullWidth * 0.10f).toInt()
                                                                }
                                                            }
                                                            enter togetherWith exit
                                                        }
                                                    },
                                                    label = "section-transition"
                                                ) { targetSection ->
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .focusProperties { canFocus = targetSection == mainSection }
                                                    ) {
                                                        sectionSaveableStateHolder.SaveableStateProvider(targetSection) {
                                                            SectionScreen(
                                                                section = targetSection,
                                                                tvLayout = tvLayout,
                                                                settings = appSettings,
                                                                profileRating = profileRating,
                                                                profileActivation = profileActivation,
                                                                myListLayout = myListLayout,
                                                                onMyListLayoutChange = onMyListLayoutChangeRemembered,
                                                                homeLayout = homeLayout,
                                                                searchQuery = searchQuery,
                                                                onSearchQueryChange = remember { { searchQuery = it } },
                                                                onBackToHome = remember { { section = mainSection } },
                                                                onVoiceSearchResult = remember { { openVoiceSearchResult(it) } },
                                                                onSettingsChange = onSettingsChange,
                                                                homeFeed = homeWithHistory,
                                                                homeLoading = homeLoading,
                                                                watchlist = visibleWatchlist,
                                                                watchHistory = visibleHistory,
                                                                schedule = visibleSchedule,
                                                                scheduleLoading = scheduleLoading,
                                                                onRemoveFromWatchlist = remember {
                                                                    { anime ->
                                                                        val targetProfilePrefix = activeProfile?.prefix
                                                                        val targetActivation = profileActivation
                                                                        coroutineScope.launch {
                                                                            if (activeProfile?.prefix != targetProfilePrefix ||
                                                                                profileActivation != targetActivation
                                                                            ) return@launch
                                                                            runCatchingCancellable {
                                                                                libraryRepository.removeFromWatchlist(anime.id, anime.sourceIndex)
                                                                            }
                                                                            if (activeProfile?.prefix != targetProfilePrefix ||
                                                                                profileActivation != targetActivation
                                                                            ) return@launch
                                                                            val reloaded = runCatchingCancellable {
                                                                                libraryRepository.loadWatchlist()
                                                                            }.getOrNull()
                                                                            if (reloaded != null &&
                                                                                activeProfile?.prefix == targetProfilePrefix &&
                                                                                profileActivation == targetActivation
                                                                            ) {
                                                                                watchlist = reloaded
                                                                            }
                                                                        }
                                                                    }
                                                                },
                                                                onClearWatchHistory = remember { { clearHistoryStage = 1 } },
                                                                accountRepository = accountRepository,
                                                                settingsRepository = settingsScreenRepository,
                                                                settingsReady = settingsReady,
                                                                debugLogRepository = debugLogRepository,
                                                                searchHistoryRepository = searchHistoryRepository,
                                                                accountState = accountState,
                                                                onAccountStateChange = remember { { accountState = it } },
                                                                repository = animeRepository,
                                                                onAnimeSelected = remember { { openAnime(it, null) } },
                                                                onHistorySelected = remember {
                                                                    { progress ->
                                                                        progress.anime?.let { openAnime(it, null) }
                                                                    }
                                                                },
                                                                onContinueWatching = remember {
                                                                    { anime -> openAnime(anime, null) }
                                                                },
                                                                onScrollOffsetChange = remember(targetSection) {
                                                                    { offset ->
                                                                        val isScrolled = offset > currentScrollThreshold
                                                                        if (scrolledSections[targetSection] != isScrolled) {
                                                                            scrolledSections[targetSection] = isScrolled
                                                                        }
                                                                    }
                                                                },
                                                                onRefreshHome = remember { { refreshHome() } },
                                                                onAboutFooterClick = remember {
                                                                    {
                                                                        settingsReloadPending = false
                                                                        settingsOpen = true
                                                                    }
                                                                },
                                                                isAdminProfile = activeProfile?.prefix.isNullOrEmpty(),
                                                                onReloadNeeded = remember { { settingsReloadPending = true } },
                                                                currentVersionName = remember(appUpdateRepository) {
                                                                    appUpdateRepository.currentVersionName()
                                                                },
                                                                onCheckForUpdate = onCheckForUpdateRemembered,
                                                                isActiveSection = targetSection == mainSection,
                                                                homeHeroFocusRequester = homeHeroFocusRequester,
                                                                homeFirstShelfFocusRequester = homeFirstShelfFocusRequester,
                                                                homeHeaderDownRequestNonce = homeHeaderDownNonce,
                                                                onNavigateUpFromHomeToHeader = onRequestHeaderFocusRemembered,
                                                                myListFirstShelfFocusRequester = myListFirstShelfFocusRequester,
                                                                myListHeaderDownRequestNonce = myListHeaderDownNonce,
                                                                scheduleFirstShelfFocusRequester = scheduleFirstShelfFocusRequester,
                                                                scheduleHeaderDownRequestNonce = scheduleHeaderDownNonce,
                                                                onNavigateUpToHeader = onRequestHeaderFocusRemembered,
                                                                homeLoadingMoreSections = homeLoadingMoreSections,
                                                                homeExhaustedSections = homeExhaustedSections,
                                                                onLoadMoreHomeSection = onLoadMoreHomeSectionRemembered
                                                            )
                                                        }
                                                    }
                                                }
                                            }

                                            androidx.compose.animation.AnimatedVisibility(
                                                visible = section == Section.Search,
                                                enter = if (tokens.tim3s == 0) EnterTransition.None else fadeIn(
                                                    tween(durationMillis = tokens.tim3s, easing = tokens.easing)
                                                ),
                                                exit = if (tokens.tim3s == 0) ExitTransition.None else fadeOut(
                                                    tween(durationMillis = tokens.tim3s, easing = tokens.easing)
                                                ),
                                                label = "search-overlay"
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .focusProperties { canFocus = !modalBlockingBackground }
                                                ) {
                                                    SearchScreen(
                                                        repository = animeRepository,
                                                        tvLayout = tvLayout,
                                                        selectedSource = appSettings.selectedSource,
                                                        searchHistoryRepository = searchHistoryRepository,
                                                        query = searchQuery,
                                                        onQueryChange = { searchQuery = it },
                                                        onBack = { section = mainSection },
                                                        onVoiceSearchResult = { openVoiceSearchResult(it) },
                                                        profileRating = profileRating,
                                                        profileActivation = profileActivation,
                                                        onAnimeSelected = { openAnime(it, null) },
                                                        largeUi = appSettings.largeUi,
                                                        pendingFilterRequest = pendingSearchFilter,
                                                        onPendingFilterConsumed = { pendingSearchFilter = null },
                                                        isActiveOverlay = !modalBlockingBackground && section == Section.Search
                                                    )
                                                }
                                            }
                                        }

                                        androidx.compose.animation.AnimatedVisibility(
                                            visible = activeAnime != null && activeEpisode == null,
                                            enter = if (tokens.tim3s == 0) EnterTransition.None else
                                                fadeIn(tween(durationMillis = tokens.tim3s, easing = tokens.easing)) +
                                                    scaleIn(
                                                        initialScale = 0.5f,
                                                        animationSpec = tween(
                                                            durationMillis = tokens.tim3s,
                                                            easing = tokens.easing
                                                        )
                                                    ),
                                            exit = if (tokens.tim3s == 0) ExitTransition.None else
                                                fadeOut(tween(durationMillis = tokens.tim3s, easing = tokens.easing)) +
                                                    scaleOut(
                                                        targetScale = 0.5f,
                                                        animationSpec = tween(
                                                            durationMillis = tokens.tim3s,
                                                            easing = tokens.easing
                                                        )
                                                    ),
                                            modifier = Modifier.focusProperties {
                                                canFocus = activeAnime != null && activeEpisode == null
                                            },
                                            label = "details-transition"
                                        ) {
                                            val detailAnime = activeAnime ?: retainedDetailAnime
                                            if (detailAnime != null) {
                                                val activeDetails = if (activeAnime?.id == detailAnime.id) {
                                                    visibleAnimeDetails
                                                } else {
                                                    retainedVisibleAnimeDetails
                                                }
                                                val detailTarget = activeDetails?.anime ?: detailAnime
                                                DetailsScreen(
                                                    anime = detailAnime,
                                                    tvLayout = tvLayout,
                                                    details = activeDetails,
                                                    synopsis = (if (activeAnime?.id == detailAnime.id) {
                                                        translatedSynopsis ?: animeDetails?.anime?.synopsis
                                                    } else {
                                                        retainedSynopsis
                                                    }) ?: detailAnime.synopsis,
                                                    aniListInfo = aniListInfo.takeIf {
                                                        aniListInfoAnimeId == detailAnime.id
                                                    },
                                                    aniListInfoLoading = aniListInfoAnimeId == detailAnime.id &&
                                                        aniListInfoLoading,
                                                    aniListInfoLoaded = aniListInfoAnimeId == detailAnime.id &&
                                                        aniListInfoLoaded,
                                                    aniListInfoError = aniListInfoError.takeIf {
                                                        aniListInfoAnimeId == detailAnime.id
                                                    },
                                                    onRequestAniListInfo = { retry ->
                                                        requestAniListInfo(
                                                            detailAnime,
                                                            animeDetails?.anime ?: detailAnime,
                                                            retry
                                                        )
                                                    },
                                                    watchProgress = sourceHistory.filter {
                                                        it.animeId == detailTarget.id || it.animeId == detailAnime.id
                                                    }.maxByOrNull { it.updatedAtEpochMs },
                                                    inHistory = sourceHistory.any {
                                                        it.animeId == detailTarget.id || it.animeId == detailAnime.id
                                                    },
                                                    skipFiller = appSettings.skipFiller,
                                                    inWatchlist = sourceWatchlist.any { it.id == detailAnime.id },
                                                    tracking = animeTracking,
                                                    trackingLoading = trackingLoading,
                                                    trackingBusy = trackingBusy,
                                                    trackingMessage = trackingMessage,
                                                    onTrackingStatusChange = { provider, status ->
                                                        val targetProfilePrefix = activeProfile?.prefix
                                                        val targetActivation = profileActivation
                                                        val targetAnimeId = detailAnime.id
                                                        coroutineScope.launch {
                                                            trackingBusy = true
                                                            trackingMessage = null
                                                            try {
                                                                val result = runCatchingCancellable {
                                                                    accountRepository.setTrackingStatus(
                                                                        detailAnime,
                                                                        provider,
                                                                        status
                                                                    )
                                                                    accountRepository.loadTracking(detailAnime)
                                                                }
                                                                if (activeProfile?.prefix == targetProfilePrefix &&
                                                                    profileActivation == targetActivation &&
                                                                    selectedAnime?.id == targetAnimeId
                                                                ) {
                                                                    result.onSuccess { animeTracking = it }
                                                                        .onFailure { error ->
                                                                            val msg = error.message ?: "Could not update tracking"
                                                                            trackingMessage = msg
                                                                            showToast(msg)
                                                                        }
                                                                }
                                                            } finally {
                                                                if (activeProfile?.prefix == targetProfilePrefix &&
                                                                    profileActivation == targetActivation
                                                                ) {
                                                                    trackingBusy = false
                                                                }
                                                            }
                                                        }
                                                    },
                                                    onConnectAccounts = {
                                                        selectedAnime = null
                                                        settingsReloadPending = false
                                                        settingsOpen = true
                                                    },
                                                    onWatchlistChange = { shouldSave ->
                                                        val targetAnime = detailAnime.copy(sourceIndex = selectedSource)
                                                        val targetProfilePrefix = activeProfile?.prefix
                                                        val targetActivation = profileActivation
                                                        coroutineScope.launch {
                                                            if (activeProfile?.prefix != targetProfilePrefix ||
                                                                profileActivation != targetActivation
                                                            ) return@launch
                                                            runCatchingCancellable {
                                                                if (shouldSave) {
                                                                    libraryRepository.addToWatchlist(targetAnime)
                                                                } else {
                                                                    libraryRepository.removeFromWatchlist(targetAnime.id, selectedSource)
                                                                }
                                                            }
                                                            if (activeProfile?.prefix != targetProfilePrefix ||
                                                                profileActivation != targetActivation
                                                            ) return@launch
                                                            val reloaded = runCatchingCancellable {
                                                                libraryRepository.loadWatchlist()
                                                            }.getOrNull()
                                                            if (reloaded != null &&
                                                                activeProfile?.prefix == targetProfilePrefix &&
                                                                profileActivation == targetActivation
                                                            ) {
                                                                watchlist = reloaded
                                                            }
                                                        }
                                                    },
                                                    onHistoryChange = { shouldKeep ->
                                                        if (!shouldKeep) {
                                                            val targetProfilePrefix = activeProfile?.prefix
                                                            val targetActivation = profileActivation
                                                            coroutineScope.launch {
                                                                if (activeProfile?.prefix != targetProfilePrefix ||
                                                                    profileActivation != targetActivation
                                                                ) return@launch
                                                                runCatchingCancellable {
                                                                    libraryRepository.removeAnimeHistory(detailTarget.id, selectedSource)
                                                                    if (detailAnime.id != detailTarget.id) {
                                                                        libraryRepository.removeAnimeHistory(detailAnime.id, selectedSource)
                                                                    }
                                                                }
                                                                if (activeProfile?.prefix != targetProfilePrefix ||
                                                                    profileActivation != targetActivation
                                                                ) return@launch
                                                                val reloaded = runCatchingCancellable {
                                                                    libraryRepository.loadHistory()
                                                                }.getOrNull()
                                                                if (activeProfile?.prefix == targetProfilePrefix &&
                                                                    profileActivation == targetActivation
                                                                ) {
                                                                    if (reloaded != null) {
                                                                        watchHistory = reloaded
                                                                    }
                                                                    homeFeed = homeFeed.copy(
                                                                        continueWatching = homeFeed.continueWatching.filterNot {
                                                                            (it.id == detailTarget.id || it.id == detailAnime.id) &&
                                                                                it.sourceIndex == selectedSource
                                                                        }
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    },
                                                    onEpisodeSelected = { episode, startPositionMs ->
                                                        beginEpisode(detailAnime, episode, startPositionMs)
                                                    },
                                                    onDismiss = { selectedAnime = null },
                                                    loading = activeAnime?.id == detailAnime.id && detailsLoading,
                                                    openedFromCard = true,
                                                    directAniListInfoOnly = directAniListInfoAnimeId == detailAnime.id
                                                )
                                            }
                                        }

                                        androidx.compose.animation.AnimatedVisibility(
                                            visible = playerPreviewAnime != null && activeEpisode != null,
                                            enter = if (tokens.tim3s == 0) EnterTransition.None else
                                                fadeIn(tween(durationMillis = tokens.tim3s, easing = tokens.easing)) +
                                                    scaleIn(
                                                        initialScale = 0.5f,
                                                        animationSpec = tween(
                                                            durationMillis = tokens.tim3s,
                                                            easing = tokens.easing
                                                        )
                                                    ),
                                            exit = if (tokens.tim3s == 0) ExitTransition.None else
                                                fadeOut(tween(durationMillis = tokens.tim3s, easing = tokens.easing)) +
                                                    scaleOut(
                                                        targetScale = 0.5f,
                                                        animationSpec = tween(
                                                            durationMillis = tokens.tim3s,
                                                            easing = tokens.easing
                                                        )
                                                    ),
                                            label = "player-preview-details"
                                        ) {
                                            val previewAnime = playerPreviewAnime
                                            if (previewAnime != null) {
                                                val resolvedDetails = remember(playerPreviewDetails, profileRating) {
                                                    playerPreviewDetails?.copy(
                                                        related = playerPreviewDetails?.related.orEmpty().filter {
                                                            it.allowedForRating(profileRating)
                                                        },
                                                        recommendations = playerPreviewDetails?.recommendations.orEmpty().filter {
                                                            it.allowedForRating(profileRating)
                                                        }
                                                    )
                                                }
                                                val detailTarget = resolvedDetails?.anime ?: previewAnime
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .background(Color.Black.copy(alpha = 0.45f))
                                                ) {
                                                    DetailsScreen(
                                                        anime = previewAnime,
                                                        tvLayout = tvLayout,
                                                        details = resolvedDetails,
                                                        synopsis = playerPreviewSynopsis ?: previewAnime.synopsis,
                                                        aniListInfo = playerPreviewAniListInfo.takeIf {
                                                            playerPreviewAniListInfoAnimeId == previewAnime.id
                                                        },
                                                        aniListInfoLoading = playerPreviewAniListInfoAnimeId == previewAnime.id &&
                                                            playerPreviewAniListInfoLoading,
                                                        aniListInfoLoaded = playerPreviewAniListInfoAnimeId == previewAnime.id &&
                                                            playerPreviewAniListInfoLoaded,
                                                        aniListInfoError = playerPreviewAniListInfoError.takeIf {
                                                            playerPreviewAniListInfoAnimeId == previewAnime.id
                                                        },
                                                        onRequestAniListInfo = { retry ->
                                                            requestPreviewAniListInfo(
                                                                previewAnime,
                                                                resolvedDetails?.anime ?: previewAnime,
                                                                retry
                                                            )
                                                        },
                                                        watchProgress = sourceHistory.filter {
                                                            it.animeId == detailTarget.id || it.animeId == previewAnime.id
                                                        }.maxByOrNull { it.updatedAtEpochMs },
                                                        inHistory = sourceHistory.any {
                                                            it.animeId == detailTarget.id || it.animeId == previewAnime.id
                                                        },
                                                        skipFiller = appSettings.skipFiller,
                                                        inWatchlist = sourceWatchlist.any {
                                                            it.id == detailTarget.id || it.id == previewAnime.id
                                                        },
                                                        tracking = playerPreviewTracking,
                                                        trackingLoading = playerPreviewTrackingLoading,
                                                        trackingBusy = playerPreviewTrackingBusy,
                                                        trackingMessage = playerPreviewTrackingMessage,
                                                        onTrackingStatusChange = { provider, status ->
                                                            val targetProfilePrefix = activeProfile?.prefix
                                                            val targetActivation = profileActivation
                                                            val targetPreviewId = previewAnime.id
                                                            coroutineScope.launch {
                                                                playerPreviewTrackingBusy = true
                                                                playerPreviewTrackingMessage = null
                                                                try {
                                                                    val result = runCatchingCancellable {
                                                                        accountRepository.setTrackingStatus(
                                                                            detailTarget,
                                                                            provider,
                                                                            status
                                                                        )
                                                                        accountRepository.loadTracking(detailTarget)
                                                                    }
                                                                    if (activeProfile?.prefix == targetProfilePrefix &&
                                                                        profileActivation == targetActivation &&
                                                                        playerPreviewAnime?.id == targetPreviewId
                                                                    ) {
                                                                        result.onSuccess { loaded ->
                                                                            playerPreviewTracking = loaded
                                                                            if (selectedAnime?.id == detailTarget.id) {
                                                                                animeTracking = loaded
                                                                            }
                                                                        }.onFailure { error ->
                                                                            val msg = error.message ?: "Could not update tracking"
                                                                            playerPreviewTrackingMessage = msg
                                                                            showToast(msg)
                                                                        }
                                                                    }
                                                                } finally {
                                                                    if (activeProfile?.prefix == targetProfilePrefix &&
                                                                        profileActivation == targetActivation
                                                                    ) {
                                                                        playerPreviewTrackingBusy = false
                                                                    }
                                                                }
                                                            }
                                                        },
                                                        onConnectAccounts = {
                                                            closePlayerPreview()
                                                            settingsReloadPending = false
                                                            settingsOpen = true
                                                        },
                                                        onWatchlistChange = { shouldSave ->
                                                            val targetAnime = detailTarget.copy(sourceIndex = selectedSource)
                                                            val targetProfilePrefix = activeProfile?.prefix
                                                            val targetActivation = profileActivation
                                                            coroutineScope.launch {
                                                                if (activeProfile?.prefix != targetProfilePrefix ||
                                                                    profileActivation != targetActivation
                                                                ) return@launch
                                                                runCatchingCancellable {
                                                                    if (shouldSave) {
                                                                        libraryRepository.addToWatchlist(targetAnime)
                                                                    } else {
                                                                        libraryRepository.removeFromWatchlist(detailTarget.id, selectedSource)
                                                                        if (previewAnime.id != detailTarget.id) {
                                                                            libraryRepository.removeFromWatchlist(previewAnime.id, selectedSource)
                                                                        }
                                                                    }
                                                                }
                                                                if (activeProfile?.prefix != targetProfilePrefix ||
                                                                    profileActivation != targetActivation
                                                                ) return@launch
                                                                val reloaded = runCatchingCancellable {
                                                                    libraryRepository.loadWatchlist()
                                                                }.getOrNull()
                                                                if (reloaded != null &&
                                                                    activeProfile?.prefix == targetProfilePrefix &&
                                                                    profileActivation == targetActivation
                                                                ) {
                                                                    watchlist = reloaded
                                                                }
                                                            }
                                                        },
                                                        onHistoryChange = { shouldKeep ->
                                                            if (!shouldKeep) {
                                                                val targetProfilePrefix = activeProfile?.prefix
                                                                val targetActivation = profileActivation
                                                                coroutineScope.launch {
                                                                    if (activeProfile?.prefix != targetProfilePrefix ||
                                                                        profileActivation != targetActivation
                                                                    ) return@launch
                                                                    runCatchingCancellable {
                                                                        libraryRepository.removeAnimeHistory(detailTarget.id, selectedSource)
                                                                        if (previewAnime.id != detailTarget.id) {
                                                                            libraryRepository.removeAnimeHistory(previewAnime.id, selectedSource)
                                                                        }
                                                                    }
                                                                    if (activeProfile?.prefix != targetProfilePrefix ||
                                                                        profileActivation != targetActivation
                                                                    ) return@launch
                                                                    val reloaded = runCatchingCancellable {
                                                                        libraryRepository.loadHistory()
                                                                    }.getOrNull()
                                                                    if (activeProfile?.prefix == targetProfilePrefix &&
                                                                        profileActivation == targetActivation
                                                                    ) {
                                                                        if (reloaded != null) {
                                                                            watchHistory = reloaded
                                                                        }
                                                                        homeFeed = homeFeed.copy(
                                                                            continueWatching = homeFeed.continueWatching.filterNot {
                                                                                (it.id == detailTarget.id || it.id == previewAnime.id) &&
                                                                                    it.sourceIndex == selectedSource
                                                                            }
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        },
                                                        onEpisodeSelected = { episode, startPositionMs ->
                                                            saveActiveContinueWatching()
                                                            closePlayerPreview()
                                                            if (selectedAnime?.id == detailTarget.id) {
                                                                beginEpisode(detailTarget, episode, startPositionMs)
                                                            } else {
                                                                openAnime(detailTarget, episode.id)
                                                                playbackStartOverride = startPositionMs?.let { episode.id to it }
                                                            }
                                                        },
                                                        onDismiss = ::closePlayerPreview,
                                                        loading = playerPreviewLoading,
                                                        openedFromCard = true
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                if (selectedEpisode == null && section != Section.Search) {
                                    Box(
                                        Modifier
                                            .align(
                                                if (portraitLayout) Alignment.BottomCenter else Alignment.TopCenter
                                            )
                                            .fillMaxWidth()
                                            .focusProperties { canFocus = !modalBlockingBackground }
                                            .onFocusChanged { headerHasFocus = it.hasFocus },
                                        contentAlignment = if (portraitLayout) {
                                            Alignment.BottomCenter
                                        } else {
                                            Alignment.TopCenter
                                        }
                                    ) {
                                        val headerScrolled by remember(mainSection) {
                                            derivedStateOf { scrolledSections[mainSection] == true }
                                        }
                                        val hasFocusableHomeTarget = homeWithHistory.featured.isNotEmpty() ||
                                            homeWithHistory.firstFocusableShelfIndex(homeLayout) >= 0
                                        val hasFocusableMyListTarget = remember(
                                            myListLayout.sections,
                                            accountState.malUsername,
                                            accountState.aniListUsername,
                                            visibleWatchlist,
                                            visibleHistory
                                        ) {
                                            myListLayout.sections.any { sec ->
                                                if (!sec.enabled) return@any false
                                                val normId = if (sec.id == "watchlist") "fav" else sec.id
                                                when (normId) {
                                                    "maltab", "mal", "malplan" -> accountState.malUsername != null
                                                    "anilisttab", "anilist", "anilistplan" -> accountState.aniListUsername != null
                                                    "fav" -> visibleWatchlist.isNotEmpty()
                                                    "history" -> visibleHistory.isNotEmpty()
                                                    else -> false
                                                }
                                            }
                                        }
                                        val hasFocusableScheduleTarget = visibleSchedule.isNotEmpty()
                                        val canNavigateDown = !modalBlockingBackground && when (section) {
                                            Section.Home -> if (appSettings.homeWatchlist) {
                                                hasFocusableMyListTarget
                                            } else {
                                                hasFocusableHomeTarget
                                            }
                                            Section.MyList -> hasFocusableMyListTarget
                                            Section.Schedule -> hasFocusableScheduleTarget
                                            else -> false
                                        }
                                        AppHeader(
                                            selected = if (settingsOpen) Section.Settings else section,
                                            tvLayout = tvLayout,
                                            portraitLayout = portraitLayout,
                                            headerScrolled = headerScrolled,
                                            showClock = appSettings.showClock,
                                            directPageSwitch = appSettings.directPageSwitch,
                                            directSidebar = appSettings.directSidebar,
                                            sidebarOpen = sidebarOpen,
                                            showVoiceSearch = selectedAnime == null,
                                            onOpenSidebar = {
                                                sidebarExitArmed = false
                                                sidebarOpen = true
                                            },
                                            onVoiceSearchResult = { openVoiceSearchResult(it) },
                                            onSelect = {
                                                if (it == Section.Settings) {
                                                    settingsReloadPending = false
                                                    settingsOpen = true
                                                } else {
                                                    closeSettings()
                                                    selectMainSection(it)
                                                }
                                            },
                                            onSectionActionRequest = { navActionMenuSection = it },
                                            onRefreshSchedule = { refreshSchedule(force = true) },
                                            headerFocusRequester = headerFocusRequester,
                                            lastFocusedSection = lastHeaderSection,
                                            onHeaderSectionFocused = { lastHeaderSection = it },
                                            onNavigateDown = if (canNavigateDown) {
                                                {
                                                    when (section) {
                                                        Section.Home -> {
                                                            if (appSettings.homeWatchlist) {
                                                                val moved = runCatching {
                                                                    homeFirstShelfFocusRequester.requestFocus()
                                                                }.getOrDefault(false)
                                                                if (!moved) {
                                                                    homeHeaderDownNonce += 1
                                                                }
                                                            } else {
                                                                val moved = if (homeWithHistory.featured.isNotEmpty()) {
                                                                    runCatching {
                                                                        homeHeroFocusRequester.requestFocus()
                                                                    }.getOrDefault(false)
                                                                } else {
                                                                    runCatching {
                                                                        homeFirstShelfFocusRequester.requestFocus()
                                                                    }.getOrDefault(false)
                                                                }
                                                                if (!moved) {
                                                                    homeHeaderDownNonce += 1
                                                                }
                                                            }
                                                            true
                                                        }
                                                        Section.MyList -> {
                                                            val moved = runCatching {
                                                                myListFirstShelfFocusRequester.requestFocus()
                                                            }.getOrDefault(false)
                                                            if (!moved) {
                                                                myListHeaderDownNonce += 1
                                                            }
                                                            true
                                                        }
                                                        Section.Schedule -> {
                                                            val moved = runCatching {
                                                                scheduleFirstShelfFocusRequester.requestFocus()
                                                            }.getOrDefault(false)
                                                            if (!moved) {
                                                                scheduleHeaderDownNonce += 1
                                                            }
                                                            true
                                                        }
                                                        else -> false
                                                    }
                                                }
                                            } else null
                                        )
                                    }
                                }

                                SidebarDialog(
                                    visible = sidebarOpen,
                                    settings = appSettings,
                                    profile = activeProfile!!,
                                    onDismiss = {
                                        sidebarExitArmed = false
                                        sidebarOpen = false
                                    },
                                    onDisarmExit = { sidebarExitArmed = false },
                                    onOpenProfileMenu = {
                                        sidebarExitArmed = false
                                        sidebarOpen = false
                                        profileOptionsStartManage = false
                                        profileOptionsOpen = true
                                    },
                                    onSourceSelected = { sourceIndex ->
                                        sidebarExitArmed = false
                                        sidebarOpen = false
                                        onSettingsChange(appSettings.copy(selectedSource = sourceIndex))
                                    },
                                    onConfigureSource = { sourceIndex ->
                                        sidebarExitArmed = false
                                        sidebarOpen = false
                                        benchmarkSourceIndex = sourceIndex
                                    }
                                )

                                AnimatedVisibility(
                                    visible = settingsOpen,
                                    enter = if (tokens.tim3s == 0) EnterTransition.None else fadeIn(
                                        tween(durationMillis = tokens.tim3s, easing = tokens.easing)
                                    ),
                                    exit = if (tokens.tim3s == 0) ExitTransition.None else fadeOut(
                                        tween(durationMillis = tokens.tim3s, easing = tokens.easing)
                                    ),
                                    label = "settings-scrim"
                                ) {
                                    Box(
                                        Modifier
                                            .fillMaxSize()
                                            .pointerInput(Unit) {
                                                detectTapGestures { closeSettings() }
                                            }
                                    )
                                }

                                AnimatedVisibility(
                                    visible = settingsOpen,
                                    enter = if (tokens.tim3s == 0) EnterTransition.None else
                                        slideInHorizontally(
                                            tween(durationMillis = tokens.tim3s, easing = tokens.easing)
                                        ) { it / 2 } + fadeIn(
                                            tween(durationMillis = tokens.tim3s, easing = tokens.easing)
                                        ),
                                    exit = if (tokens.tim3s == 0) ExitTransition.None else
                                        slideOutHorizontally(
                                            tween(durationMillis = tokens.tim3s, easing = tokens.easing)
                                        ) { it / 2 } + fadeOut(
                                            tween(durationMillis = tokens.tim3s, easing = tokens.easing)
                                        ),
                                    modifier = Modifier.align(Alignment.CenterEnd),
                                    label = "settings-panel"
                                ) {
                                    val shadowsDisabled = LocalPerformanceEffects.current.getOrElse(2) { true }
                                    val settingsPanelWidth = if (portraitLayout) tokens.screenWidth else tokens.vw * 34f
                                    val settingsActive = settingsOpen &&
                                        !showAppUpdateDialog &&
                                        !profileChooserOpen &&
                                        !profileOptionsOpen &&
                                        benchmarkSourceIndex == null &&
                                        !exitConfirmation
                                    Surface(
                                        modifier = Modifier
                                            .width(settingsPanelWidth)
                                            .fillMaxHeight()
                                            .focusProperties {
                                                canFocus = settingsActive
                                            }
                                            .then(
                                                if (!shadowsDisabled) {
                                                    Modifier.shadow(tokens.vw * 0.56f, clip = false)
                                                } else Modifier
                                            ),
                                        color = Color.Black
                                    ) {
                                        SettingsScreen(
                                            settings = appSettings,
                                            onChange = onSettingsChange,
                                            accountRepository = accountRepository,
                                            accountState = accountState,
                                            onAccountStateChange = { accountState = it },
                                            homeFeed = homeFeed,
                                            settingsRepository = settingsScreenRepository,
                                            settingsReady = settingsReady,
                                            debugLogRepository = debugLogRepository,
                                            animeRepository = animeRepository,
                                            tvLayout = tvLayout,
                                            forceLinearLayout = true,
                                            onClose = ::closeSettings,
                                            active = settingsActive,
                                            isAdminProfile = activeProfile?.prefix.isNullOrEmpty(),
                                            onReloadNeeded = { settingsReloadPending = true },
                                            currentVersionName = remember(appUpdateRepository) {
                                                appUpdateRepository.currentVersionName()
                                            },
                                            onCheckForUpdate = ::checkForAppUpdates
                                        )
                                    }
                                }

                                benchmarkSourceIndex?.let { srcIndex ->
                                    SourceMirrorBenchmarkDialog(
                                        sourceIndex = srcIndex,
                                        settings = appSettings,
                                        animeRepository = animeRepository,
                                        onDismiss = { benchmarkSourceIndex = null },
                                        onSelectDomain = { domain ->
                                            benchmarkSourceIndex = null
                                            val updatedDomains = appSettings.sourceDomains + (srcIndex to domain)
                                            onSettingsChange(appSettings.copy(sourceDomains = updatedDomains))
                                        }
                                    )
                                }

                                trackingPrompt?.let { prompt ->
                                    TrackingPromptDialog(
                                        prompt = prompt,
                                        onDismiss = { trackingPrompt = null },
                                        onTrackProvider = { provider ->
                                            trackingPrompt = null
                                            skippedTrackingPromptIds = skippedTrackingPromptIds - prompt.anime.id
                                            trackAndPlay(prompt.anime, prompt.episode, listOf(provider))
                                        },
                                        onTrackBoth = {
                                            trackingPrompt = null
                                            skippedTrackingPromptIds = skippedTrackingPromptIds - prompt.anime.id
                                            trackAndPlay(prompt.anime, prompt.episode, prompt.providers)
                                        },
                                        onPlayWithoutTracking = {
                                            trackingPrompt = null
                                            skippedTrackingPromptIds = skippedTrackingPromptIds + prompt.anime.id
                                            startPlayback(prompt.episode)
                                        }
                                    )
                                }

                                if (playerTrackingDialogOpen && activeAnime != null) {
                                    val canAniList = animeTracking.aniList.canTrack
                                    val canMal = animeTracking.mal.canTrack
                                    val hasAniList = animeTracking.aniList.isTracked
                                    val hasMal = animeTracking.mal.isTracked
                                    val items = remember(canAniList, canMal, hasAniList, hasMal) {
                                        buildList {
                                            if (canAniList && canMal && !hasAniList && !hasMal) {
                                                add(
                                                    ListOrderItem(
                                                        id = "trackall",
                                                        title = "Track on AniList and MAL",
                                                        icon = IconGlyphs.Done
                                                    )
                                                )
                                            }
                                            if (canAniList && !hasAniList) {
                                                add(
                                                    ListOrderItem(
                                                        id = "anilist",
                                                        title = "Track on AniList",
                                                        icon = IconGlyphs.PlaylistAddCheckCircle
                                                    )
                                                )
                                            }
                                            if (canMal && !hasMal) {
                                                add(
                                                    ListOrderItem(
                                                        id = "mal",
                                                        title = "Track on MAL",
                                                        icon = IconGlyphs.PlaylistAddCheckCircle
                                                    )
                                                )
                                            }
                                            if (canAniList && hasAniList) {
                                                add(
                                                    ListOrderItem(
                                                        id = "delanilist",
                                                        title = "Remove from AniList",
                                                        icon = IconGlyphs.Cancel
                                                    )
                                                )
                                            }
                                            if (canMal && hasMal) {
                                                add(
                                                    ListOrderItem(
                                                        id = "delmal",
                                                        title = "Remove from MAL",
                                                        icon = IconGlyphs.Cancel
                                                    )
                                                )
                                            }
                                        }
                                    }
                                    ListOrderDialog(
                                        title = "Tracking Anime",
                                        items = items,
                                        mode = ListOrderMode.MENU,
                                        onDismiss = { playerTrackingDialogOpen = false },
                                        onSelect = { _, item ->
                                            playerTrackingDialogOpen = false
                                            when (item.id) {
                                                "trackall", "anilist", "mal" -> {
                                                    val targets = when (item.id) {
                                                        "trackall" -> listOf(AccountProvider.ANILIST, AccountProvider.MAL)
                                                        "anilist" -> listOf(AccountProvider.ANILIST)
                                                        else -> listOf(AccountProvider.MAL)
                                                    }
                                                    val targetProfilePrefix = activeProfile?.prefix
                                                    val targetActivation = profileActivation
                                                    val targetAnime = activeAnime
                                                    coroutineScope.launch {
                                                        var failed = false
                                                        targets.forEach { p ->
                                                            if (activeProfile?.prefix != targetProfilePrefix ||
                                                                profileActivation != targetActivation ||
                                                                selectedAnime?.id != targetAnime.id
                                                            ) return@launch
                                                            runCatchingCancellable {
                                                                accountRepository.setTracking(targetAnime, p, true)
                                                            }.onFailure {
                                                                failed = true
                                                                showToast("Track on ${accountProviderName(p)} failed...")
                                                            }
                                                        }
                                                        val loadedTracking = if (activeProfile?.prefix == targetProfilePrefix &&
                                                            profileActivation == targetActivation &&
                                                            selectedAnime?.id == targetAnime.id
                                                        ) {
                                                            runCatchingCancellable {
                                                                accountRepository.loadTracking(targetAnime)
                                                            }.getOrNull()
                                                        } else null
                                                        if (activeProfile?.prefix == targetProfilePrefix &&
                                                            profileActivation == targetActivation &&
                                                            selectedAnime?.id == targetAnime.id
                                                        ) {
                                                            if (loadedTracking != null) {
                                                                animeTracking = loadedTracking
                                                            }
                                                            if (!failed) {
                                                                val okMsg = when (item.id) {
                                                                    "trackall" -> "Saved to AniList and MAL"
                                                                    "anilist" -> "Saved to AniList"
                                                                    else -> "Saved to MAL"
                                                                }
                                                                showToast(okMsg)
                                                            }
                                                        }
                                                    }
                                                }
                                                "delanilist" -> removeTrackingConfirm = AccountProvider.ANILIST
                                                "delmal" -> removeTrackingConfirm = AccountProvider.MAL
                                            }
                                        }
                                    )
                                }

                                removeTrackingConfirm?.let { provider ->
                                    val label = if (provider == AccountProvider.ANILIST) "AniList" else "MAL"
                                    ConfirmDialog(
                                        title = "Remove $label",
                                        message = "Remove this anime from your $label?",
                                        yesLabel = "YES",
                                        noLabel = "NO",
                                        onConfirm = {
                                            removeTrackingConfirm = null
                                            val anime = activeAnime ?: return@ConfirmDialog
                                            val targetProfilePrefix = activeProfile?.prefix
                                            val targetActivation = profileActivation
                                            coroutineScope.launch {
                                                if (activeProfile?.prefix != targetProfilePrefix ||
                                                    profileActivation != targetActivation ||
                                                    selectedAnime?.id != anime.id
                                                ) return@launch
                                                runCatchingCancellable {
                                                    accountRepository.setTracking(anime, provider, false)
                                                    accountRepository.loadTracking(anime)
                                                }.onSuccess { loadedTracking ->
                                                    if (activeProfile?.prefix == targetProfilePrefix &&
                                                        profileActivation == targetActivation &&
                                                        selectedAnime?.id == anime.id
                                                    ) {
                                                        animeTracking = loadedTracking
                                                    }
                                                    showToast("Removed from $label")
                                                }.onFailure {
                                                    showToast("Remove from $label failed...")
                                                }
                                            }
                                        },
                                        onDismiss = { removeTrackingConfirm = null }
                                    )
                                }

                                PlaybackCloseConfirmationDialog(
                                    visible = closePlaybackConfirmation,
                                    onKeepWatching = { closePlaybackConfirmation = false },
                                    onClosePlayback = ::leavePlayback
                                )

                                ApplicationExitConfirmationDialog(
                                    visible = exitConfirmation,
                                    onCancel = { exitConfirmation = false },
                                    onExit = {
                                        exitConfirmation = false
                                        onExitApplication()
                                    }
                                )

                                if (profileChooserOpen) {
                                    ProfileChooserScreen(
                                        profiles = profileDirectory.profiles,
                                        defaultPrefix = profileDirectory.defaultPrefix,
                                        preferredPrefix = loginPreviewProfilePrefix,
                                        allowCancel = true,
                                        loginScreenStyle = loginScreenStyle,
                                        appearance = loginAppearance,
                                        backdropColor = themeColors.loginBg,
                                        onSelected = ::activateProfile,
                                        onCancel = { profileChooserOpen = false },
                                        onPreviewProfile = { loginPreviewProfilePrefix = it.prefix }
                                    )
                                }

                                if (profileOptionsOpen && activeProfile != null) {
                                    ProfileOptionsFlowDialog(
                                        directory = profileDirectory,
                                        activeProfile = activeProfile!!,
                                        accountRepository = accountRepository,
                                        startInManageUsers = profileOptionsStartManage,
                                        onDismiss = { profileOptionsOpen = false },
                                        onSwitchUser = {
                                            profileOptionsOpen = false
                                            profileChooserOpen = true
                                        },
                                        onCreateUser = { name ->
                                            if (profileDirectory.profiles.size < 5) {
                                                coroutineScope.launch {
                                                    val profile = profileRepository.createProfile(name)
                                                    saveProfileDirectory(
                                                        profileDirectory.copy(
                                                            profiles = profileDirectory.profiles + profile
                                                        )
                                                    )
                                                }
                                            }
                                        },
                                        onSetDefaultUser = { prefix ->
                                            saveProfileDirectory(profileDirectory.copy(defaultPrefix = prefix))
                                        },
                                        onSaveUser = { updated ->
                                            val profiles = profileDirectory.profiles.map {
                                                if (it.prefix == updated.prefix) updated else it
                                            }
                                            saveProfileDirectory(profileDirectory.copy(profiles = profiles))
                                            if (activeProfile?.prefix == updated.prefix) {
                                                activeProfile = updated
                                            }
                                        },
                                        onDeleteUser = { prefix ->
                                            coroutineScope.launch {
                                                profileRepository.deleteProfileData(prefix)
                                                val remaining = profileDirectory.profiles.filterNot {
                                                    it.prefix == prefix
                                                }
                                                saveProfileDirectory(
                                                    profileDirectory.copy(
                                                        profiles = remaining,
                                                        defaultPrefix = profileDirectory.defaultPrefix
                                                            ?.takeIf { it != prefix }
                                                            ?: ""
                                                    )
                                                )
                                            }
                                        }
                                    )
                                }

                                navActionMenuSection?.let { sec ->
                                    NavFloatingMenu(
                                        section = sec,
                                        onDismiss = { navActionMenuSection = null },
                                        onRefreshHome = { refreshHome() },
                                        onCustomizeHome = { homeLayoutDialogOpen = true },
                                        onReloadAnimeTv = { refreshHome(clearCache = true) },
                                        onRefreshMyList = {
                                            val targetProfilePrefix = activeProfile?.prefix
                                            val targetActivation = profileActivation
                                            coroutineScope.launch {
                                                if (activeProfile != null &&
                                                    activeProfile?.prefix == targetProfilePrefix &&
                                                    profileActivation == targetActivation
                                                ) {
                                                    val loadedWatchlist = runCatchingCancellable {
                                                        libraryRepository.loadWatchlist()
                                                    }.getOrDefault(emptyList())
                                                    val loadedHistory = runCatchingCancellable {
                                                        libraryRepository.loadHistory()
                                                    }.getOrDefault(emptyList())
                                                    if (activeProfile?.prefix == targetProfilePrefix &&
                                                        profileActivation == targetActivation
                                                    ) {
                                                        watchlist = loadedWatchlist
                                                        watchHistory = loadedHistory
                                                    }
                                                }
                                            }
                                        },
                                        onCustomizeMyList = { myListLayoutDialogOpen = true },
                                        onClearWatchHistory = { clearHistoryStage = 1 },
                                        onRefreshSchedule = { refreshSchedule(force = true) }
                                    )
                                }

                                if (homeLayoutDialogOpen) {
                                    HomeLayoutDialog(
                                        layout = homeLayout,
                                        onDismiss = { homeLayoutDialogOpen = false },
                                        onSave = {
                                            homeLayoutDialogOpen = false
                                            saveHomeLayout(it)
                                        },
                                        sourceName = SourceCatalog.find(appSettings.selectedSource)?.displayName
                                            ?: "Gotaku"
                                    )
                                }

                                if (myListLayoutDialogOpen) {
                                    MyListLayoutDialog(
                                        layout = myListLayout,
                                        onDismiss = { myListLayoutDialogOpen = false },
                                        onSave = {
                                            myListLayoutDialogOpen = false
                                            saveMyListLayout(it)
                                        }
                                    )
                                }

                                if (clearHistoryStage == 1) {
                                    ConfirmDialog(
                                        title = "Clear Watch History",
                                        titleIcon = IconGlyphs.Warning,
                                        message = "<h6>WARNING!!!</h6>This action will clear your watch history, and <b>can't be restored</b>.<br><b>You want to continue?</b>",
                                        yesLabel = "YES",
                                        noLabel = "NO",
                                        onConfirm = { clearHistoryStage = 2 },
                                        onDismiss = { clearHistoryStage = 0 }
                                    )
                                } else if (clearHistoryStage == 2) {
                                    ConfirmDialog(
                                        title = "Confirm Watch History",
                                        titleIcon = IconGlyphs.Warning,
                                        message = "<h6>WARNING!!!</h6>You Have <b>${visibleHistory.size}</b> anime in your watch history.<br><b>Clear it now?</b>",
                                        yesLabel = "YES",
                                        noLabel = "NO",
                                        onConfirm = {
                                            clearHistoryStage = 0
                                            val targetProfilePrefix = activeProfile?.prefix
                                            val targetActivation = profileActivation
                                            coroutineScope.launch {
                                                if (activeProfile?.prefix != targetProfilePrefix ||
                                                    profileActivation != targetActivation
                                                ) return@launch
                                                runCatchingCancellable {
                                                    libraryRepository.clearHistory(selectedSource)
                                                }
                                                if (activeProfile?.prefix != targetProfilePrefix ||
                                                    profileActivation != targetActivation
                                                ) return@launch
                                                val reloaded = runCatchingCancellable {
                                                    libraryRepository.loadHistory()
                                                }.getOrNull()
                                                if (activeProfile?.prefix == targetProfilePrefix &&
                                                    profileActivation == targetActivation
                                                ) {
                                                    if (reloaded != null) {
                                                        watchHistory = reloaded
                                                    }
                                                    homeFeed = homeFeed.copy(
                                                        continueWatching = homeFeed.continueWatching.filterNot {
                                                            it.sourceIndex == selectedSource
                                                        }
                                                    )
                                                }
                                                tvIntegrationRepository.clearContinueWatching()
                                            }
                                        },
                                        onDismiss = { clearHistoryStage = 0 }
                                    )
                                }
                            }

                            if (showAppUpdateDialog) {
                                pendingAppUpdate?.let { update ->
                                    AppUpdateDialog(
                                        update = update,
                                        isDownloading = appUpdateDownloading,
                                        downloadProgress = appUpdateDownloadProgress,
                                        downloadError = appUpdateDownloadError,
                                        onUpdateNow = {
                                            appUpdateRepository.setAutoUpdateDisabled(false)
                                            downloadAppUpdate(update)
                                        },
                                        onLater = {
                                            appUpdateRepository.setAutoUpdateDisabled(false)
                                            appUpdateDownloadError = null
                                            pendingAppUpdate = null
                                            appUpdateDialogVisible = false
                                        },
                                        onDontRemind = {
                                            appUpdateRepository.setAutoUpdateDisabled(true)
                                            appUpdateDownloadError = null
                                            pendingAppUpdate = null
                                            appUpdateDialogVisible = false
                                        },
                                        onCancelDownload = ::cancelAppUpdateDownload,
                                        onDismiss = ::hideAppUpdateDialog
                                    )
                                }
                            }

                            AppToastOverlay(appToastMessage)
                        }
                        }
                    }
                }
            }
        }
    }
}

private fun prefersHardSub(subtitleLanguage: String): Boolean =
    subtitleLanguage.isBlank() || subtitleLanguage.equals("hard", ignoreCase = true)

private fun stableSubtitleCacheKey(track: SubtitleTrack): String {
    val rawUrl = track.url
    val schemeSep = rawUrl.indexOf("://")
    if (schemeSep < 0) return track.id.ifBlank { rawUrl }
    val afterScheme = rawUrl.substring(schemeSep + 3)
    val authority = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
    val host = authority.substringBefore(':').lowercase()
    val pathAndQuery = afterScheme.substring(authority.length)
    val path = pathAndQuery.substringBefore('?').substringBefore('#')
    if (host != "127.0.0.1" || !path.startsWith("/proxy/")) return rawUrl
    val query = pathAndQuery.substringAfter('?', "").substringBefore('#')
    val upstream = query.split('&')
        .firstOrNull { it.startsWith("url=") }
        ?.removePrefix("url=")
        ?.takeIf { it.isNotBlank() }
        ?.let(::percentDecodeQueryComponent)
    val upstreamHostAndPath = upstream?.let { decoded ->
        val decodedSchemeSep = decoded.indexOf("://")
        val stripped = if (decodedSchemeSep >= 0) decoded.substring(decodedSchemeSep + 3) else decoded
        stripped.substringBefore('?').substringBefore('#')
    }
    return when {
        track.id.isNotBlank() && !upstreamHostAndPath.isNullOrBlank() -> "${track.id}|$upstreamHostAndPath"
        !upstreamHostAndPath.isNullOrBlank() -> upstreamHostAndPath
        track.id.isNotBlank() -> track.id
        else -> path
    }
}

private fun percentDecodeQueryComponent(value: String): String {
    if ('%' !in value) return value
    val out = ArrayList<Byte>(value.length)
    var i = 0
    while (i < value.length) {
        val c = value[i]
        if (c == '%' && i + 2 < value.length) {
            val hi = value[i + 1].digitToIntOrNull(16)
            val lo = value[i + 2].digitToIntOrNull(16)
            if (hi != null && lo != null) {
                out.add(((hi shl 4) or lo).toByte())
                i += 3
                continue
            }
        }
        c.toString().encodeToByteArray().forEach { out.add(it) }
        i += 1
    }
    return out.toByteArray().decodeToString()
}

private fun formatPlaybackEpisodeLabel(episode: Episode): String {
    val defaultTitle = "Episode ${episode.number}"
    val titleSuffix = episode.title
        ?.trim()
        ?.takeIf { it.isNotEmpty() && !it.equals(defaultTitle, ignoreCase = true) }
        ?.let { ". ${it.uppercase()}" }
        .orEmpty()
    return "EPISODE ${episode.number}$titleSuffix"
}

internal fun accountProviderName(provider: AccountProvider): String = when (provider) {
    AccountProvider.ANILIST -> "AniList"
    AccountProvider.MAL -> "MyAnimeList"
}

private inline fun <T> runCatchingCancellable(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (throwable: Throwable) {
    Result.failure(throwable)
}
