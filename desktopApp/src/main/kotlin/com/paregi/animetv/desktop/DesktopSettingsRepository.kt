package com.paregi.animetv.desktop

import com.paregi.animetv.clearPlatformImageCache
import com.paregi.animetv.clearPlatformPlaybackCache
import com.paregi.animetv.domain.AppSettings
import com.paregi.animetv.domain.HOME_SECTION_IDS
import com.paregi.animetv.domain.HomeLayout
import com.paregi.animetv.domain.HomeSectionPreference
import com.paregi.animetv.domain.MY_LIST_SECTION_IDS
import com.paregi.animetv.domain.MyListLayout
import com.paregi.animetv.domain.MyListSectionPreference
import com.paregi.animetv.domain.ProfileAppearance
import com.paregi.animetv.domain.SettingsRepository
import com.paregi.animetv.domain.SourceCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class DesktopSettingsRepository(
    private val store: DesktopPreferencesStore,
    private val namespace: DesktopProfileNamespace,
    private val onClearCache: suspend () -> Unit = {},
    private val onNetworkSettingsChanged: suspend (httpClient: Int, useDnsOverHttps: Boolean, cacheSizeMb: Int) -> Unit = { _, _, _ -> }
) : SettingsRepository {
    override suspend fun readSettings(): AppSettings = withContext(Dispatchers.IO) {
        val defaults = AppSettings()
        val p = namespace.prefix
        val sourceDomains = SourceCatalog.sources.mapNotNull { source ->
            val domain = store.getString("${p}sourceDomain.${source.index}").takeIf { it.isNotBlank() }
            domain?.let { source.index to it }
        }.toMap()
        val subtitleVariants = store.getString("${p}subtitleVariants")
            .split('\n')
            .mapNotNull { line ->
                val idx = line.indexOf('=')
                if (idx <= 0) null else line.substring(0, idx) to line.substring(idx + 1)
            }.toMap()
        val perfRaw = store.getString("${p}performanceEffects")
        val perf = perfRaw.split(',').mapNotNull { it.toBooleanStrictOrNull() }
            .takeIf { it.size == defaults.performanceEffects.size }
            ?: defaults.performanceEffects
        val settings = AppSettings(
            selectedSource = SourceCatalog.normalize(store.getInt("${p}selectedSource", defaults.selectedSource)),
            sourceDomains = sourceDomains,
            theme = store.getString("${p}theme", defaults.theme),
            subtitleLanguage = store.getString("${p}subtitleLanguage", defaults.subtitleLanguage),
            subtitleVariant = store.getString("${p}subtitleVariant", defaults.subtitleVariant),
            subtitleVariants = subtitleVariants,
            audioLanguage = store.getString("${p}audioLanguage", defaults.audioLanguage),
            subtitleStyle = store.getInt("${p}subtitleStyle", defaults.subtitleStyle),
            autoNext = store.getBoolean("${p}autoNext", defaults.autoNext),
            autoSkipIntro = store.getBoolean("${p}autoSkipIntro", defaults.autoSkipIntro),
            skipFiller = store.getBoolean("${p}skipFiller", defaults.skipFiller),
            disableTouchGestures = store.getBoolean("${p}disableTouchGestures", defaults.disableTouchGestures),
            preferDub = store.getBoolean("${p}preferDub", defaults.preferDub),
            preloadNextEpisode = store.getBoolean("${p}preloadNextEpisode", defaults.preloadNextEpisode),
            hlsProxy = store.getBoolean("${p}hlsProxy", defaults.hlsProxy),
            japaneseTitles = store.getBoolean("${p}japaneseTitles", defaults.japaneseTitles),
            progressiveCache = store.getBoolean("${p}progressiveCache", defaults.progressiveCache),
            autoClearPlaybackCache = store.getBoolean("${p}autoClearPlaybackCache", defaults.autoClearPlaybackCache),
            useImageCdn = store.getBoolean("${p}useImageCdn", defaults.useImageCdn),
            useDnsOverHttps = store.getBoolean("${p}useDnsOverHttps", defaults.useDnsOverHttps),
            includeChineseAnime = store.getBoolean("${p}includeChineseAnime", defaults.includeChineseAnime),
            aniListSlideshow = store.getBoolean("${p}aniListSlideshow", defaults.aniListSlideshow),
            highResolutionBanners = store.getBoolean("${p}highResolutionBanners", defaults.highResolutionBanners),
            homeWatchlist = store.getBoolean("${p}homeWatchlist", defaults.homeWatchlist),
            navigationSound = store.getBoolean("${p}navigationSound", defaults.navigationSound),
            showClock = store.getBoolean("${p}showClock", defaults.showClock),
            directPageSwitch = store.getBoolean("${p}directPageSwitch", defaults.directPageSwitch),
            directSidebar = store.getBoolean("${p}directSidebar", defaults.directSidebar),
            largeUi = store.getBoolean("${p}largeUi", defaults.largeUi),
            fontSize = store.getInt("${p}fontSize", defaults.fontSize),
            playbackQuality = store.getInt("${p}playbackQuality", defaults.playbackQuality),
            videoScale = store.getInt("${p}videoScale", defaults.videoScale),
            seekSeconds = store.getInt("${p}seekSeconds", defaults.seekSeconds),
            videoBuffer = store.getInt("${p}videoBuffer", defaults.videoBuffer),
            httpClient = store.getInt("${p}httpClient", defaults.httpClient),
            mirrorServer = store.getInt("${p}mirrorServer", defaults.mirrorServer),
            animation = store.getInt("${p}animation", defaults.animation),
            performanceEffects = perf,
            trailerMode = store.getInt("${p}trailerMode", defaults.trailerMode),
            listProgressMode = store.getInt("${p}listProgressMode", defaults.listProgressMode),
            closeConfirmation = store.getInt("${p}closeConfirmation", defaults.closeConfirmation),
            exitMode = store.getInt("${p}exitMode", defaults.exitMode),
            loginScreenStyle = store.getInt("loginScreenStyle", defaults.loginScreenStyle),
            malTrackingDialog = store.getInt("${p}malTrackingDialog", defaults.malTrackingDialog),
            cacheSizeMb = store.getInt("${p}cacheSizeMb", defaults.cacheSizeMb),
            wallpaperUrl = store.getString("${p}wallpaperUrl", defaults.wallpaperUrl),
            wallpaperTitle = store.getString("${p}wallpaperTitle", defaults.wallpaperTitle),
            mobileNavStyle = store.getInt("${p}mobileNavStyle", defaults.mobileNavStyle),
            mobileNavGlow = store.getBoolean("${p}mobileNavGlow", defaults.mobileNavGlow),
            cardSize = store.getInt("${p}cardSize", defaults.cardSize),
            cardRadius = store.getInt("${p}cardRadius", defaults.cardRadius),
            badgeStyle = store.getInt("${p}badgeStyle", defaults.badgeStyle),
            transparentTabs = store.getBoolean("${p}transparentTabs", defaults.transparentTabs)
        )
        onNetworkSettingsChanged(settings.httpClient, settings.useDnsOverHttps, settings.cacheSizeMb)
        settings
    }

    override suspend fun updateSettings(settings: AppSettings) = withContext(Dispatchers.IO) {
        val p = namespace.prefix
        store.edit {
            putInt("${p}selectedSource", settings.selectedSource)
            SourceCatalog.sources.forEach { source ->
                putString("${p}sourceDomain.${source.index}", settings.sourceDomains[source.index])
            }
            putString("${p}theme", settings.theme)
            putString("${p}subtitleLanguage", settings.subtitleLanguage)
            putString("${p}subtitleVariant", settings.subtitleVariant)
            putString(
                "${p}subtitleVariants",
                settings.subtitleVariants.entries.joinToString("\n") { "${it.key}=${it.value}" }
            )
            putString("${p}audioLanguage", settings.audioLanguage)
            putInt("${p}subtitleStyle", settings.subtitleStyle)
            putBoolean("${p}autoNext", settings.autoNext)
            putBoolean("${p}autoSkipIntro", settings.autoSkipIntro)
            putBoolean("${p}skipFiller", settings.skipFiller)
            putBoolean("${p}disableTouchGestures", settings.disableTouchGestures)
            putBoolean("${p}preferDub", settings.preferDub)
            putBoolean("${p}preloadNextEpisode", settings.preloadNextEpisode)
            putBoolean("${p}hlsProxy", settings.hlsProxy)
            putBoolean("${p}japaneseTitles", settings.japaneseTitles)
            putBoolean("${p}progressiveCache", settings.progressiveCache)
            putBoolean("${p}autoClearPlaybackCache", settings.autoClearPlaybackCache)
            putBoolean("${p}useImageCdn", settings.useImageCdn)
            putBoolean("${p}useDnsOverHttps", settings.useDnsOverHttps)
            putBoolean("${p}includeChineseAnime", settings.includeChineseAnime)
            putBoolean("${p}aniListSlideshow", settings.aniListSlideshow)
            putBoolean("${p}highResolutionBanners", settings.highResolutionBanners)
            putBoolean("${p}homeWatchlist", settings.homeWatchlist)
            putBoolean("${p}navigationSound", settings.navigationSound)
            putBoolean("${p}showClock", settings.showClock)
            putBoolean("${p}directPageSwitch", settings.directPageSwitch)
            putBoolean("${p}directSidebar", settings.directSidebar)
            putBoolean("${p}largeUi", settings.largeUi)
            putInt("${p}fontSize", settings.fontSize)
            putInt("${p}playbackQuality", settings.playbackQuality)
            putInt("${p}videoScale", settings.videoScale)
            putInt("${p}seekSeconds", settings.seekSeconds)
            putInt("${p}videoBuffer", settings.videoBuffer)
            putInt("${p}httpClient", settings.httpClient)
            putInt("${p}mirrorServer", settings.mirrorServer)
            putInt("${p}animation", settings.animation)
            putString("${p}performanceEffects", settings.performanceEffects.joinToString(","))
            putInt("${p}trailerMode", settings.trailerMode)
            putInt("${p}listProgressMode", settings.listProgressMode)
            putInt("${p}closeConfirmation", settings.closeConfirmation)
            putInt("${p}exitMode", settings.exitMode)
            putInt("loginScreenStyle", settings.loginScreenStyle)
            putInt("${p}malTrackingDialog", settings.malTrackingDialog)
            putInt("${p}cacheSizeMb", settings.cacheSizeMb)
            putString("${p}wallpaperUrl", settings.wallpaperUrl)
            putString("${p}wallpaperTitle", settings.wallpaperTitle)
            putInt("${p}mobileNavStyle", settings.mobileNavStyle)
            putBoolean("${p}mobileNavGlow", settings.mobileNavGlow)
            putInt("${p}cardSize", settings.cardSize)
            putInt("${p}cardRadius", settings.cardRadius)
            putInt("${p}badgeStyle", settings.badgeStyle)
            putBoolean("${p}transparentTabs", settings.transparentTabs)
        }
        onNetworkSettingsChanged(settings.httpClient, settings.useDnsOverHttps, settings.cacheSizeMb)
    }

    override suspend fun readLoginScreenStyle(): Int = withContext(Dispatchers.IO) {
        store.getInt("loginScreenStyle", 1)
    }

    override suspend fun readProfileAppearance(prefix: String): ProfileAppearance = withContext(Dispatchers.IO) {
        ProfileAppearance(
            theme = store.getString("${prefix}theme", "theme_dark"),
            wallpaperUrl = store.getString("${prefix}wallpaperUrl", "")
        )
    }

    override suspend fun readMyListLayout(): MyListLayout = withContext(Dispatchers.IO) {
        readSectionLayout("${namespace.prefix}myListLayout", MY_LIST_SECTION_IDS)
            ?.let { sections -> MyListLayout(sections.map { MyListSectionPreference(it.first, it.second) }) }
            ?: MyListLayout.default()
    }

    override suspend fun saveMyListLayout(layout: MyListLayout) = withContext(Dispatchers.IO) {
        val encoded = layout.sections.joinToString(",") { "${it.id}:${if (it.enabled) 1 else 0}" }
        store.edit { putString("${namespace.prefix}myListLayout", encoded) }
    }

    override suspend fun readHomeLayout(): HomeLayout = withContext(Dispatchers.IO) {
        readSectionLayout("${namespace.prefix}homeLayout", HOME_SECTION_IDS)
            ?.let { sections -> HomeLayout(sections.map { HomeSectionPreference(it.first, it.second) }) }
            ?: HomeLayout.default()
    }

    override suspend fun saveHomeLayout(layout: HomeLayout) = withContext(Dispatchers.IO) {
        val encoded = layout.sections.joinToString(",") { "${it.id}:${if (it.enabled) 1 else 0}" }
        store.edit { putString("${namespace.prefix}homeLayout", encoded) }
    }

    override suspend fun clearCache() = withContext(Dispatchers.IO) {
        clearPlatformImageCache()
        clearPlatformPlaybackCache()
        onClearCache()
    }

    private fun readSectionLayout(key: String, allowedIds: List<String>): List<Pair<String, Boolean>>? {
        val raw = store.getString(key).takeIf { it.isNotBlank() } ?: return null
        val allowed = allowedIds.toSet()
        val parsed = raw.split(',').mapNotNull { entry ->
            val parts = entry.split(':')
            val id = parts.getOrNull(0)?.takeIf { it in allowed } ?: return@mapNotNull null
            val enabled = parts.getOrNull(1) != "0"
            id to enabled
        }
        val seen = parsed.mapTo(HashSet()) { it.first }
        val missing = allowedIds.filter { it !in seen }.map { it to false }
        return (parsed + missing).ifEmpty { null }
    }
}
