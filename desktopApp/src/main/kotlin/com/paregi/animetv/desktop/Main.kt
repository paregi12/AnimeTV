package com.paregi.animetv.desktop

import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.paregi.animetv.AnimeTvApp
import java.awt.Dimension

fun main() = application {
    val windowState = rememberWindowState(width = 1280.dp, height = 720.dp)
    Window(
        onCloseRequest = ::exitApplication,
        state = windowState,
        title = "AnimeTV"
    ) {
        window.minimumSize = Dimension(960, 540)
        val repositories = remember { DesktopRepositories() }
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
            onExitApplication = ::exitApplication
        )
    }
}

private class DesktopRepositories {
    private val namespace = DesktopProfileNamespace()
    private val store = DesktopPreferencesStore("settings.properties")
    val libraryRepository = DesktopLibraryRepository(namespace)
    val profileRepository = DesktopProfileRepository(store, namespace, libraryRepository::clearProfile)
    val settingsRepository = DesktopSettingsRepository(store, namespace)
    val animeRepository = DesktopAnimeRepository()
    val searchHistoryRepository = DesktopSearchHistoryRepository(store, namespace)
    val accountRepository = DesktopAccountRepository()
    val tvIntegrationRepository = DesktopTvIntegrationRepository()
    val translationRepository = DesktopTranslationRepository()
    val debugLogRepository = DesktopDebugLogRepository(store)
    val appUpdateRepository = DesktopAppUpdateRepository()
}
