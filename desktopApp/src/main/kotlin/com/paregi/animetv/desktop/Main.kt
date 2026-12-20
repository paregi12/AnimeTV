package com.paregi.animetv.desktop

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.paregi.animetv.AnimeTvApp
import com.paregi.animetv.jvm.JvmAccountRepository
import com.paregi.animetv.jvm.JvmAnimeRepository
import com.paregi.animetv.jvm.JvmNetworkStack
import com.paregi.animetv.jvm.JvmTranslationRepository
import com.paregi.animetv.jvm.LocalStreamProxy
import java.awt.Dimension
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.imageio.ImageIO
import kotlinx.coroutines.CancellationException

fun main() = application {
    val windowState = rememberWindowState(width = 1280.dp, height = 720.dp)
    val repositories = remember { DesktopRepositories() }
    val appIcon = remember { loadWindowIcon() }
    val exitApp: () -> Unit = {
        repositories.close()
        exitApplication()
    }
    DisposableEffect(repositories) {
        onDispose { repositories.close() }
    }
    Window(
        onCloseRequest = exitApp,
        state = windowState,
        title = "AnimeTV",
        icon = appIcon
    ) {
        window.minimumSize = Dimension(960, 540)
        AnimeTvApp(
            profileRepository = repositories.profileRepository,
            settingsRepository = repositories.settingsRepository,
            animeRepository = repositories.animeRepository,
            libraryRepository = repositories.libraryRepository,
            searchHistoryRepository = repositories.searchHistoryRepository,
            accountRepository = repositories.accountRepository,
            tvIntegrationRepository = repositories.tvIntegrationRepository,
            translationRepository = repositories.translationRepository,
            debugLogRepository = repositories.debugLogRepository,
            appUpdateRepository = repositories.appUpdateRepository,
            onExitApplication = exitApp
        )
    }
}

private fun loadWindowIcon(): Painter? = runCatching {
    val stream = DesktopRepositories::class.java.classLoader?.getResourceAsStream("icon.png") ?: return null
    stream.use { input ->
        ImageIO.read(input)?.toComposeImageBitmap()?.let(::BitmapPainter)
    }
}.getOrNull()

private class DesktopRepositories : AutoCloseable {
    private val closed = AtomicBoolean(false)
    private val currentCacheSizeMb = AtomicInteger(100)
    private val namespace = DesktopProfileNamespace()
    private val store = DesktopPreferencesStore("settings.properties")
    private val accountsPrefs = DesktopPreferencesStore("accounts.properties")
    private val accountsStore = DesktopKeyValueStore(accountsPrefs)
    private val reanimeStore = DesktopKeyValueStore(DesktopPreferencesStore("reanime.properties"))
    val debugLogRepository = DesktopDebugLogRepository(store)
    private val logger = DesktopJvmLogger(debugLogRepository)
    private val networkStack = JvmNetworkStack(DesktopAppPaths.cacheDir)
    private val streamProxy = LocalStreamProxy(networkStack, logger)
    val appUpdateRepository = DesktopAppUpdateRepository(
        networkStack = networkStack,
        store = store,
        logger = logger
    )
    val libraryRepository = DesktopLibraryRepository(namespace)
    val profileRepository = DesktopProfileRepository(store, namespace) { prefix ->
        accountsPrefs.removePrefix(listOf(prefix))
        libraryRepository.clearProfile(prefix)
    }
    val translationRepository = JvmTranslationRepository(
        cacheDir = DesktopAppPaths.cacheDir,
        networkStack = networkStack,
        cacheSizeMbProvider = { currentCacheSizeMb.get() },
        logger = logger
    )
    val settingsRepository = DesktopSettingsRepository(
        store = store,
        namespace = namespace,
        onClearCache = {
            runCatching { translationRepository.clearCache() }.onFailure { error ->
                if (error is CancellationException) throw error
                logger.warn("DesktopCache", "Failed to clear translation cache", error)
            }
            runCatching { networkStack.clearCache() }.onFailure { error ->
                if (error is CancellationException) throw error
                logger.warn("DesktopCache", "Failed to clear HTTP cache", error)
            }
        },
        onNetworkSettingsChanged = { httpClient, useDnsOverHttps, cacheSizeMb ->
            currentCacheSizeMb.set(cacheSizeMb.coerceIn(5, 150))
            runCatching {
                networkStack.configure(httpClient, useDnsOverHttps, cacheSizeMb)
            }.onFailure { error ->
                if (error is CancellationException) throw error
                logger.warn("DesktopNetwork", "Failed to configure network stack", error)
            }
        }
    )
    val animeRepository = JvmAnimeRepository(
        streamProxy = streamProxy,
        networkStack = networkStack,
        translationRepository = translationRepository,
        gotakuCredProvider = null,
        keyValueStore = reanimeStore,
        logger = logger
    )
    val searchHistoryRepository = DesktopSearchHistoryRepository(store, namespace)
    val accountRepository = JvmAccountRepository(
        store = accountsStore,
        networkStack = networkStack,
        profilePrefixProvider = { namespace.prefix },
        userAgent = "AnimeTV KMP/${appUpdateRepository.currentVersionName()} (Desktop)"
    )
    val tvIntegrationRepository = DesktopTvIntegrationRepository()

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        runCatching { streamProxy.close() }
        runCatching { networkStack.close() }
    }
}
