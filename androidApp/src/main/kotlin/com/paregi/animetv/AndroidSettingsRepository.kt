package com.paregi.animetv

import android.app.ActivityManager
import android.content.Context
import android.content.SharedPreferences
import com.paregi.animetv.domain.AppSettings
import com.paregi.animetv.domain.DEFAULT_HOME_SECTIONS
import com.paregi.animetv.domain.DEFAULT_MY_LIST_SECTIONS
import com.paregi.animetv.domain.HOME_SECTION_IDS
import com.paregi.animetv.domain.HomeLayout
import com.paregi.animetv.domain.HomeSectionPreference
import com.paregi.animetv.domain.MY_LIST_SECTION_IDS
import com.paregi.animetv.domain.MyListLayout
import com.paregi.animetv.domain.MyListSectionPreference
import com.paregi.animetv.domain.ProfileAppearance
import com.paregi.animetv.domain.SettingsRepository
import com.paregi.animetv.domain.SourceCatalog
import com.paregi.animetv.jvm.JvmNetworkStack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * Keeps the previous preference file and key names in this new app's data space,
 * so the settings schema stays aligned while the UI is being migrated.
 */
class AndroidSettingsRepository(
    context: Context,
    private val networkStack: JvmNetworkStack,
    private val namespace: ProfileNamespace
) : SettingsRepository {
    private val appContext = context.applicationContext
    private val preferences: SharedPreferences =
        appContext.getSharedPreferences("SERVER", Context.MODE_PRIVATE)
    private val lock = Mutex()

    init {
        seedPlatformPlaybackCacheContext(appContext)
    }
    private val isLowRamDevice: Boolean by lazy {
        (appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true
    }

    override suspend fun readSettings(): AppSettings {
        val prefix = namespace.prefix
        return withContext(Dispatchers.IO) {
            lock.withLock {
                val lowRam = isLowRamDevice
                val config = runCatching {
                    JSONObject(preferences.getString(namespace.storeKey(prefix, "pb_cfg"), "{}") ?: "{}")
                }.getOrDefault(JSONObject())
                val performance = config.optJSONArray("performance")?.let { values ->
                    (0 until values.length()).map { values.optBoolean(it) }
                } ?: listOf(true, false, true, true, lowRam)
                val subtitleVariants = mutableMapOf<String, String>()
                config.optJSONObject("subvariants")?.let { values ->
                    val keys = values.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        values.optString(key).takeIf { it.isNotBlank() }?.let { subtitleVariants[key] = it }
                    }
                }
                val wallpaper = config.optJSONObject("bgimg")

                val sourceDomains = mutableMapOf<Int, String>()
                for (source in SourceCatalog.sources) {
                    val key = namespace.storeKey(prefix, "sdomain_${source.index}")
                    val directKey = "sdomain_${source.index}"
                    val domain = if (preferences.contains(key)) {
                        preferences.getString(key, null)
                    } else {
                        preferences.getString(directKey, null)
                    }
                    if (!domain.isNullOrBlank()) {
                        sourceDomains[source.index] = domain
                    }
                }

                val settings = AppSettings(
                    selectedSource = preferences.getInt("source-domain", 9),
                    sourceDomains = sourceDomains,
                    theme = preferences.getString(namespace.storeKey(prefix, "theme"), "theme_dark") ?: "theme_dark",
                    subtitleLanguage = config.optString("lang", ""),
                    subtitleVariant = config.optString("subvariant", ""),
                    subtitleVariants = subtitleVariants,
                    audioLanguage = config.optString("alang", ""),
                    subtitleStyle = config.optInt("ccstyle", 0),
                    autoNext = config.optBoolean("autonext", true),
                    autoSkipIntro = config.optBoolean("autoskip", false),
                    skipFiller = config.optBoolean("skipfiller", false),
                    disableTouchGestures = config.optBoolean("disablegesture", false),
                    preferDub = config.optBoolean("dubaudio", false),
                    preloadNextEpisode = config.optBoolean("preloadep", true),
                    hlsProxy = config.optBoolean("hlsproxy", false),
                    japaneseTitles = config.optBoolean("jptitle", false),
                    progressiveCache = config.optBoolean("progcache", false),
                    autoClearPlaybackCache = config.optBoolean("autoclearplaybackcache", true),
                    useImageCdn = (preferences.getString("viewstorage_imgcdnl", "1") ?: "1") == "1",
                    useDnsOverHttps = config.optBoolean("usedoh", true),
                    includeChineseAnime = config.optBoolean("nonjapan", false),
                    aniListSlideshow = config.optBoolean("alisthomess", true),
                    highResolutionBanners = config.optBoolean("alisthqbanner", false),
                    homeWatchlist = config.optBoolean("homylist", false),
                    navigationSound = config.optBoolean("clksound", true),
                    showClock = config.optBoolean("showclock", true),
                    directPageSwitch = config.optBoolean("directpage", true),
                    directSidebar = config.optBoolean("directsidebar", true),
                    largeUi = config.optBoolean("largeui", false),
                    fontSize = config.optInt("uifontsize", 2).coerceIn(0, 3),
                    playbackQuality = config.optInt("quality", 0).coerceIn(0, 3),
                    videoScale = config.optInt("scale", 0).coerceIn(0, 2),
                    seekSeconds = config.optInt("seekvalue", 10).coerceIn(2, 20),
                    videoBuffer = config.optInt("videobuffer", if (lowRam) 1 else 2).coerceIn(0, 4),
                    httpClient = config.optInt("httpclient", 0).coerceIn(0, 2),
                    mirrorServer = config.optInt("mirrorserver", 0),
                    animation = config.optInt("animation", 0).coerceIn(0, 3),
                    performanceEffects = performance,
                    trailerMode = config.optInt("trailer", if (lowRam) 0 else 1).coerceIn(0, 2),
                    listProgressMode = config.optInt("listprog", 0).coerceIn(0, 4),
                    closeConfirmation = config.optInt("closeconfirm", 0).coerceIn(0, 2),
                    exitMode = (preferences.getString("viewstorage_exitmode", "0") ?: "0")
                        .toIntOrNull()?.coerceIn(0, 4) ?: 0,
                    loginScreenStyle = readLoginScreenStyleInternal(),
                    malTrackingDialog = config.optInt("maltrackdialog", 0).coerceIn(0, 4),
                    cacheSizeMb = preferences.getInt("cache-size", 100).coerceIn(5, 150),
                    wallpaperUrl = wallpaper?.optString("src", "").orEmpty(),
                    wallpaperTitle = wallpaper?.optString("title", "").orEmpty(),
                    mobileNavStyle = config.optInt("mobilenav", 0).coerceIn(0, 1),
                    mobileNavGlow = config.optBoolean("mobilenav_glow", true),
                    cardSize = config.optInt("card_size", 0).coerceIn(0, 2),
                    cardRadius = config.optInt("card_radius", 0).coerceIn(0, 2),
                    badgeStyle = config.optInt("badge_style", 0).coerceIn(0, 1),
                    transparentTabs = config.optBoolean("transparenttabs", false)
                )
                networkStack.configure(settings.httpClient, settings.useDnsOverHttps, settings.cacheSizeMb)
                settings
            }
        }
    }

    override suspend fun updateSettings(settings: AppSettings) {
        val prefix = namespace.prefix
        withContext(Dispatchers.IO) {
            lock.withLock {
                val config = runCatching {
                    JSONObject(preferences.getString(namespace.storeKey(prefix, "pb_cfg"), "{}") ?: "{}")
                }.getOrDefault(JSONObject())
                val wallpaper = config.optJSONObject("bgimg") ?: JSONObject()
                wallpaper.put("src", settings.wallpaperUrl).put("title", settings.wallpaperTitle)
                config
                    .put("lang", settings.subtitleLanguage)
                    .put("subvariant", settings.subtitleVariant)
                    .put("subvariants", JSONObject(settings.subtitleVariants))
                    .put("alang", settings.audioLanguage)
                    .put("ccstyle", settings.subtitleStyle)
                    .put("autonext", settings.autoNext)
                    .put("autoskip", settings.autoSkipIntro)
                    .put("skipfiller", settings.skipFiller)
                    .put("disablegesture", settings.disableTouchGestures)
                    .put("dubaudio", settings.preferDub)
                    .put("preloadep", settings.preloadNextEpisode)
                    .put("hlsproxy", settings.hlsProxy)
                    .put("jptitle", settings.japaneseTitles)
                    .put("progcache", settings.progressiveCache)
                    .put("autoclearplaybackcache", settings.autoClearPlaybackCache)
                    .put("usedoh", settings.useDnsOverHttps)
                    .put("nonjapan", settings.includeChineseAnime)
                    .put("alisthomess", settings.aniListSlideshow)
                    .put("alisthqbanner", settings.highResolutionBanners)
                    .put("homylist", settings.homeWatchlist)
                    .put("clksound", settings.navigationSound)
                    .put("showclock", settings.showClock)
                    .put("directpage", settings.directPageSwitch)
                    .put("directsidebar", settings.directSidebar)
                    .put("largeui", settings.largeUi)
                    .put("uifontsize", settings.fontSize)
                    .put("quality", settings.playbackQuality)
                    .put("scale", settings.videoScale)
                    .put("seekvalue", settings.seekSeconds)
                    .put("videobuffer", settings.videoBuffer)
                    .put("httpclient", settings.httpClient)
                    .put("mirrorserver", settings.mirrorServer)
                    .put("animation", settings.animation)
                    .put("performance", JSONArray(settings.performanceEffects))
                    .put("trailer", settings.trailerMode)
                    .put("listprog", settings.listProgressMode)
                    .put("closeconfirm", settings.closeConfirmation)
                    .put("maltrackdialog", settings.malTrackingDialog)
                    .put("mobilenav", settings.mobileNavStyle)
                    .put("mobilenav_glow", settings.mobileNavGlow)
                    .put("card_size", settings.cardSize)
                    .put("card_radius", settings.cardRadius)
                    .put("badge_style", settings.badgeStyle)
                    .put("transparenttabs", settings.transparentTabs)
                    .put("bgimg", wallpaper)

                val editor = preferences.edit()
                    .putString(namespace.storeKey(prefix, "pb_cfg"), config.toString())
                    .putString(namespace.storeKey(prefix, "theme"), settings.theme)
                    .putInt("source-domain", settings.selectedSource)
                    .putInt("cache-size", settings.cacheSizeMb)
                    .putString("viewstorage_exitmode", settings.exitMode.coerceIn(0, 4).toString())
                    .putString("viewstorage_loginstyle", settings.loginScreenStyle.coerceIn(0, 2).toString())
                    .putString("viewstorage_imgcdnl", if (settings.useImageCdn) "1" else "0")

                for (source in SourceCatalog.sources) {
                    val domain = settings.sourceDomains[source.index]?.trim().orEmpty()
                    val key = namespace.storeKey(prefix, "sdomain_${source.index}")
                    val directKey = "sdomain_${source.index}"
                    if (domain.isNotEmpty()) {
                        editor.putString(key, domain)
                    } else if (preferences.contains(directKey)) {
                        // Explicit empty override prevents fallback to or deletion of another profile's legacy key.
                        editor.putString(key, "")
                    } else {
                        editor.remove(key)
                    }
                }
                editor.apply()
                networkStack.configure(settings.httpClient, settings.useDnsOverHttps, settings.cacheSizeMb)
            }
        }
    }

    override suspend fun readLoginScreenStyle(): Int = withContext(Dispatchers.IO) {
        readLoginScreenStyleInternal()
    }

    private fun readLoginScreenStyleInternal(): Int =
        (preferences.getString("viewstorage_loginstyle", "1") ?: "1")
            .toIntOrNull()?.coerceIn(0, 2) ?: 1

    override suspend fun readProfileAppearance(prefix: String): ProfileAppearance = withContext(Dispatchers.IO) {
        val keyPrefix = "viewstorage_$prefix"
        val theme = preferences.getString("${keyPrefix}theme", "theme_dark") ?: "theme_dark"
        val config = runCatching {
            JSONObject(preferences.getString("${keyPrefix}pb_cfg", "{}") ?: "{}")
        }.getOrDefault(JSONObject())
        val wallpaperUrl = config.optJSONObject("bgimg")?.optString("src").orEmpty()
        ProfileAppearance(theme = theme, wallpaperUrl = wallpaperUrl)
    }

    override suspend fun readMyListLayout(): MyListLayout {
        val prefix = namespace.prefix
        return withContext(Dispatchers.IO) {
            lock.withLock {
                val data = runCatching {
                    JSONArray(preferences.getString(namespace.storeKey(prefix, "_listorder_mylist"), "[]") ?: "[]")
                }.getOrDefault(JSONArray())
                if (data.length() == 0) return@withLock MyListLayout.default()
                val parsed = (0 until data.length()).mapNotNull { index ->
                    val item = data.optJSONArray(index) ?: return@mapNotNull null
                    val savedId = item.optString(0)
                    val id = if (savedId == "watchlist") "fav" else savedId
                    MyListSectionPreference(
                        id = id,
                        enabled = item.optBoolean(1, id in DEFAULT_MY_LIST_SECTIONS)
                    )
                }
                MyListLayout(normalizeMyListSections(parsed))
            }
        }
    }

    override suspend fun saveMyListLayout(layout: MyListLayout) {
        val prefix = namespace.prefix
        withContext(Dispatchers.IO) {
            lock.withLock {
                val sections = normalizeMyListSections(layout.sections)
                val encoded = JSONArray().apply {
                    sections.forEach { put(JSONArray().put(it.id).put(it.enabled)) }
                }
                preferences.edit()
                    .putString(namespace.storeKey(prefix, "_listorder_mylist"), encoded.toString())
                    .apply()
            }
        }
    }

    override suspend fun readHomeLayout(): HomeLayout {
        val prefix = namespace.prefix
        return withContext(Dispatchers.IO) {
            lock.withLock {
                val data = runCatching {
                    JSONArray(preferences.getString(namespace.storeKey(prefix, "_listorder_home"), "[]") ?: "[]")
                }.getOrDefault(JSONArray())
                if (data.length() == 0) return@withLock HomeLayout.default()
                val parsed = (0 until data.length()).mapNotNull { index ->
                    val item = data.optJSONArray(index) ?: return@mapNotNull null
                    val savedId = item.optString(0)
                    val id = if (savedId == "top") "popular" else savedId
                    HomeSectionPreference(
                        id = id,
                        enabled = item.optBoolean(1, id in DEFAULT_HOME_SECTIONS)
                    )
                }
                HomeLayout(normalizeHomeSections(parsed))
            }
        }
    }

    override suspend fun saveHomeLayout(layout: HomeLayout) {
        val prefix = namespace.prefix
        withContext(Dispatchers.IO) {
            lock.withLock {
                val sections = normalizeHomeSections(layout.sections)
                val encoded = JSONArray().apply {
                    sections.forEach { put(JSONArray().put(it.id).put(it.enabled)) }
                }
                preferences.edit()
                    .putString(namespace.storeKey(prefix, "_listorder_home"), encoded.toString())
                    .apply()
            }
        }
    }

    private fun normalizeMyListSections(
        raw: List<MyListSectionPreference>
    ): List<MyListSectionPreference> {
        val disabledByExclusion = mutableSetOf<String>()
        val normalized = mutableListOf<MyListSectionPreference>()
        for (item in raw) {
            val id = if (item.id == "watchlist") "fav" else item.id
            if (id !in MY_LIST_SECTION_IDS) continue
            val existingIndex = normalized.indexOfFirst { it.id == id }
            if (existingIndex < 0) {
                val enabled = item.enabled && id !in disabledByExclusion
                normalized += MyListSectionPreference(id, enabled)
                if (enabled) MY_LIST_MUTUAL_EXCLUSIONS[id]?.let(disabledByExclusion::add)
            } else if (item.enabled && !normalized[existingIndex].enabled && id !in disabledByExclusion) {
                normalized[existingIndex] = normalized[existingIndex].copy(enabled = true)
                MY_LIST_MUTUAL_EXCLUSIONS[id]?.let(disabledByExclusion::add)
            }
        }
        val missing = MY_LIST_SECTION_IDS
            .filterNot { id -> normalized.any { it.id == id } }
            .map { id ->
                val enabled = id in DEFAULT_MY_LIST_SECTIONS && id !in disabledByExclusion
                if (enabled) MY_LIST_MUTUAL_EXCLUSIONS[id]?.let(disabledByExclusion::add)
                MyListSectionPreference(id, enabled)
            }
        return normalized + missing
    }

    private fun normalizeHomeSections(
        raw: List<HomeSectionPreference>
    ): List<HomeSectionPreference> {
        val normalized = mutableListOf<HomeSectionPreference>()
        for (item in raw) {
            val id = if (item.id == "top") "popular" else item.id
            if (id !in HOME_SECTION_IDS) continue
            val existingIndex = normalized.indexOfFirst { it.id == id }
            if (existingIndex < 0) {
                normalized += item.copy(id = id)
            } else if (item.enabled && !normalized[existingIndex].enabled) {
                normalized[existingIndex] = normalized[existingIndex].copy(enabled = true)
            }
        }
        val missing = HOME_SECTION_IDS
            .filterNot { id -> normalized.any { it.id == id } }
            .map { id -> HomeSectionPreference(id = id, enabled = id in DEFAULT_HOME_SECTIONS) }
        return normalized + missing
    }

    override suspend fun clearCache() {
        networkStack.clearCache()
        withContext(Dispatchers.IO) {
            clearPlatformPlaybackCache()
            clearPlatformImageCache()
            val playbackCache = File(appContext.cacheDir, "playback-cache")
            check(!playbackCache.exists() || playbackCache.deleteRecursively() || !playbackCache.exists()) {
                "Could not remove the playback cache"
            }
            val coilCache = File(appContext.cacheDir, "coil_image_cache")
            if (coilCache.exists()) {
                val remaining = coilCache.listFiles().orEmpty()
                val hasActiveJournalOrLock = remaining.any {
                    it.name.startsWith("journal") || it.name.endsWith(".lock") || it.name.endsWith(".tmp")
                }
                if (!hasActiveJournalOrLock) {
                    runCatching { coilCache.deleteRecursively() }
                }
            }
            val translatedSubtitleCache = File(appContext.cacheDir, "translated-subtitles")
            check(!translatedSubtitleCache.exists() || translatedSubtitleCache.deleteRecursively() || !translatedSubtitleCache.exists()) {
                "Could not remove the translated subtitle cache"
            }
        }
    }

    private companion object {
        val MY_LIST_MUTUAL_EXCLUSIONS = mapOf(
            "maltab" to "mal",
            "mal" to "maltab",
            "anilisttab" to "anilist",
            "anilist" to "anilisttab"
        )
    }
}

