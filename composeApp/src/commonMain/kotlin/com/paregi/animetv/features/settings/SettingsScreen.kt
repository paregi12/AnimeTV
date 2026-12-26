package com.paregi.animetv.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.paregi.animetv.LocalNavigationSound
import com.paregi.animetv.PlatformBackHandler
import com.paregi.animetv.PlatformQrCode
import com.paregi.animetv.isRepeatKeyDown
import com.paregi.animetv.core.theme.ANIME_TV_THEME_IDS
import com.paregi.animetv.core.theme.IconGlyphs
import com.paregi.animetv.core.theme.LocalAnimeTvColors
import com.paregi.animetv.core.theme.LocalAnimeTvTokens
import com.paregi.animetv.core.theme.LocalAppToast
import com.paregi.animetv.core.theme.LocalIconFont
import com.paregi.animetv.core.theme.DEFAULT_PERFORMANCE_EFFECTS
import com.paregi.animetv.core.theme.LocalPerformanceEffects
import com.paregi.animetv.core.theme.performanceEffectDisabled
import com.paregi.animetv.core.theme.animeTvThemeColorsFor
import com.paregi.animetv.core.theme.fsSp
import com.paregi.animetv.core.ui.AboutPopupDialog
import com.paregi.animetv.core.ui.ConfirmDialog
import com.paregi.animetv.core.ui.ListOrderDialog
import com.paregi.animetv.core.ui.ListOrderItem
import com.paregi.animetv.core.ui.ListOrderMode
import com.paregi.animetv.core.ui.ModalBorderColor
import com.paregi.animetv.core.ui.ModalButtonBg
import com.paregi.animetv.core.ui.ModalCardBg
import com.paregi.animetv.core.ui.ModalWindowBg
import com.paregi.animetv.core.ui.SettingsGroupTitle
import com.paregi.animetv.domain.AccountProvider
import com.paregi.animetv.domain.AccountRepository
import com.paregi.animetv.domain.AccountState
import com.paregi.animetv.domain.AnimeRepository
import com.paregi.animetv.domain.AppSettings
import com.paregi.animetv.domain.AudioLanguageCatalog
import com.paregi.animetv.domain.DebugLogRepository
import com.paregi.animetv.domain.HomeFeed
import com.paregi.animetv.domain.LoginPollResult
import com.paregi.animetv.domain.SettingsRepository
import com.paregi.animetv.domain.SubtitleLanguageCatalog
import com.paregi.animetv.domain.SubtitleStyleCatalog
import com.paregi.animetv.features.player.SubtitleStylePickerDialog
import com.paregi.animetv.navigationClickable
import com.paregi.animetv.navigationFocusable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

private const val ICON_SUBTITLES = "\uE048"

private val VIDEO_SCALING_OPTIONS = listOf("Normal", "Cover", "Stretch")
private val VIDEO_QUALITY_OPTIONS = listOf("Auto", "High", "Medium", "Low")
private val VIDEO_BUFFER_OPTIONS = listOf(
    "30 Seconds (Low RAM)",
    "1 Minute",
    "2 Minutes (Recommended)",
    "5 Minutes",
    "10 Minutes (High RAM)"
)
private val CLOSE_CONFIRM_OPTIONS = listOf("Double Back", "Close Confirmation", "Close Directly")
private val FONT_SIZE_OPTIONS = listOf("Small", "Medium", "Large", "Larger")
private val LOGIN_STYLE_OPTIONS = listOf("Static Style", "Follow User Theme", "Follow User Theme and Wallpaper")
private val ANIMATION_OPTIONS = listOf("Normal", "Fast", "Faster", "No Transition")
private val EXIT_MODE_OPTIONS = listOf(
    "Exit directly",
    "Confirm to exit",
    "Back to login screen",
    "Open sidebar before exit",
    "Sidebar to login screen"
)
private val TRAILER_OPTIONS = listOf("No trailer", "Trailer without sound", "Trailer with sound")
private val HTTP_CLIENT_OPTIONS = listOf(
    "OkHttp with DoH Support",
    "Generic HttpClient",
    "Cronet - Chromium Networking"
)
private val PROGRESS_MODE_OPTIONS = listOf(
    "Start playing",
    "Watched 25%",
    "Watched 50%",
    "Watched 75%",
    "Finish watching"
)
private val AUTO_TRACKING_OPTIONS = listOf(
    "Do nothing",
    "Show tracking dialog",
    "Auto add to AniList",
    "Auto add to MAL",
    "Auto add to AniList and MAL"
)
private val PERFORMANCE_FULL_NAMES = listOf("Blur Effect", "Scale Effect", "Drop Shadow", "Mask Effect", "Text Shadow")
private val PERFORMANCE_SHORT_NAMES = listOf("Blur", "Scale", "Shadow", "Mask", "Text")
private val PERFORMANCE_ICONS = listOf(
    IconGlyphs.BlurOn,
    IconGlyphs.Resize,
    IconGlyphs.ShadowIcon,
    IconGlyphs.Gradient,
    IconGlyphs.TextFormat
)
private val CACHE_SIZES_MB = listOf(5, 10, 20, 30, 50, 80, 100, 120, 150)

private enum class ValuePickerType {
    VIDEO_SCALING,
    VIDEO_QUALITY,
    VIDEO_BUFFER,
    CLOSE_CONFIRMATION,
    FONT_SIZE,
    LOGIN_STYLE,
    TRANSITION_ANIMATION,
    EXIT_MODE,
    PLAY_TRAILER,
    HTTP_CLIENT,
    WATCH_PROGRESS,
    AUTO_TRACKING,
    INTERFACE_COLOR,
    SEEK_VALUE,
    CACHE_SIZE
}

@OptIn(ExperimentalComposeUiApi::class)
@Suppress("UNUSED_PARAMETER")
@Composable
internal fun SettingsScreen(
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    accountRepository: AccountRepository,
    accountState: AccountState,
    onAccountStateChange: (AccountState) -> Unit,
    homeFeed: HomeFeed,
    settingsRepository: SettingsRepository,
    settingsReady: Boolean,
    debugLogRepository: DebugLogRepository,
    animeRepository: AnimeRepository? = null,
    tvLayout: Boolean = false,
    forceLinearLayout: Boolean = false,
    onClose: (() -> Unit)? = null,
    active: Boolean = true,
    isAdminProfile: Boolean = true,
    onReloadNeeded: () -> Unit = {},
    currentVersionName: String = "",
    onCheckForUpdate: () -> Unit = {}
) {
    val tokens = LocalAnimeTvTokens.current
    val showToast = LocalAppToast.current
    val accountScope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    val inputModeManager = LocalInputModeManager.current
    val firstItemRequester = remember { FocusRequester() }
    val panelFallbackRequester = remember { FocusRequester() }
    val groupRequesters = remember { List(8) { if (it == 0) firstItemRequester else FocusRequester() } }
    var focusedGroupIndex by remember { mutableIntStateOf(0) }
    var panelHasFocus by remember { mutableStateOf(false) }
    var panelFallbackFocused by remember { mutableStateOf(false) }
    var lastFocusedRequester by remember { mutableStateOf<FocusRequester?>(null) }

    val playClickSound = LocalNavigationSound.current
    val currentOnReloadNeeded by rememberUpdatedState(onReloadNeeded)
    val currentOnClose by rememberUpdatedState(onClose)

    var activeValuePicker by remember { mutableStateOf<ValuePickerType?>(null) }
    var performanceDialog by remember { mutableStateOf(false) }
    var subtitleLanguageDialog by remember { mutableStateOf(false) }
    var subtitleStyleDialog by remember { mutableStateOf(false) }
    var audioLanguageDialog by remember { mutableStateOf(false) }
    var wallpaperDialog by remember { mutableStateOf(false) }
    var clearCacheConfirmation by remember { mutableStateOf(false) }
    var clearingCache by remember { mutableStateOf(false) }
    var debugLogging by remember(debugLogRepository) { mutableStateOf(debugLogRepository.isEnabled()) }
    var diagnosticLogsOpen by remember { mutableStateOf(false) }
    var diagnosticLogsLoading by remember { mutableStateOf(false) }
    var diagnosticLogs by remember { mutableStateOf("") }
    var aboutUri by remember { mutableStateOf<String?>(null) }

    var malLoginTypeDialog by remember { mutableStateOf(false) }
    var malPasswordDialog by remember { mutableStateOf(false) }
    var malPasswordSubmitting by remember { mutableStateOf(false) }
    var malPasswordError by remember { mutableStateOf<String?>(null) }
    var loginDialog by remember { mutableStateOf<LoginDialogState?>(null) }
    var logoutConfirmation by remember { mutableStateOf<AccountProvider?>(null) }
    var qrLoginJob by remember { mutableStateOf<Job?>(null) }
    var loginGeneration by remember { mutableIntStateOf(0) }

    val anyDialogOpen = activeValuePicker != null ||
        performanceDialog ||
        subtitleLanguageDialog ||
        subtitleStyleDialog ||
        audioLanguageDialog ||
        wallpaperDialog ||
        clearCacheConfirmation ||
        diagnosticLogsOpen ||
        aboutUri != null ||
        malLoginTypeDialog ||
        malPasswordDialog ||
        malPasswordSubmitting ||
        loginDialog != null ||
        logoutConfirmation != null

    if (onClose != null) {
        PlatformBackHandler(enabled = active && !anyDialogOpen) {
            playClickSound()
            currentOnClose?.invoke()
        }
    }

    LaunchedEffect(tokens.isTouch, tvLayout, inputModeManager.inputMode, active, anyDialogOpen) {
        if (!active || anyDialogOpen) return@LaunchedEffect
        val shouldFocusItem = !tokens.isTouch || tvLayout || inputModeManager.inputMode == InputMode.Keyboard
        if (!panelHasFocus || (shouldFocusItem && panelFallbackFocused)) {
            yield()
            val acquired = if (shouldFocusItem) {
                val targetRequester = lastFocusedRequester ?: firstItemRequester
                val restored = runCatching { targetRequester.requestFocus() }.getOrDefault(false)
                if (restored) {
                    true
                } else {
                    withFrameNanos {}
                    runCatching { targetRequester.requestFocus() }.getOrDefault(false) ||
                        (targetRequester !== firstItemRequester && (
                            runCatching { groupRequesters[focusedGroupIndex].requestFocus() }.getOrDefault(false) ||
                                runCatching { firstItemRequester.requestFocus() }.getOrDefault(false)
                            ))
                }
            } else {
                false
            }
            if (!acquired && !panelHasFocus) {
                withFrameNanos {}
                if (!panelHasFocus) {
                    runCatching { panelFallbackRequester.requestFocus() }
                }
            }
        }
    }

    LaunchedEffect(accountRepository, settingsReady) {
        if (!settingsReady) return@LaunchedEffect
        onAccountStateChange(runCatchingCancellable { accountRepository.readAccounts() }.getOrDefault(AccountState()))
    }

    LaunchedEffect(loginDialog?.session?.id) {
        val session = loginDialog?.session ?: return@LaunchedEffect
        while (true) {
            delay(2_000)
            val result = runCatchingCancellable { accountRepository.pollLogin(session) }
                .getOrElse { LoginPollResult.Waiting }
            when (result) {
                LoginPollResult.Waiting -> {
                    loginDialog = loginDialog?.copy(authorizing = false)
                }
                LoginPollResult.Authorizing -> {
                    loginDialog = loginDialog?.copy(authorizing = true)
                }
                is LoginPollResult.Complete -> {
                    runCatchingCancellable { accountRepository.readAccounts() }.onSuccess(onAccountStateChange)
                    loginDialog = null
                    showToast(
                        if (session.provider == AccountProvider.ANILIST) "AniList login successful"
                        else "MyAnimeList login successful"
                    )
                    break
                }
                is LoginPollResult.Failed -> {
                    loginDialog = null
                    showToast(result.message)
                    break
                }
            }
        }
    }

    fun startQrLogin(provider: AccountProvider) {
        val requestId = loginGeneration + 1
        loginGeneration = requestId
        qrLoginJob?.cancel()
        loginDialog = LoginDialogState(provider = provider, session = null)
        qrLoginJob = accountScope.launch {
            try {
                val result = runCatchingCancellable { accountRepository.startLogin(provider) }
                if (loginGeneration == requestId) {
                    result.fold(
                        onSuccess = { session ->
                            loginDialog = LoginDialogState(provider = provider, session = session)
                        },
                        onFailure = { error ->
                            loginDialog = null
                            showToast(error.message ?: "Could not start login")
                        }
                    )
                } else {
                    result.getOrNull()?.let { runCatchingCancellable { accountRepository.cancelLogin(it) } }
                }
            } finally {
                if (loginGeneration == requestId) {
                    qrLoginJob = null
                }
            }
        }
    }

    fun dismissLogin() {
        loginGeneration += 1
        qrLoginJob?.cancel()
        qrLoginJob = null
        val session = loginDialog?.session
        loginDialog = null
        if (session != null) {
            accountScope.launch { runCatchingCancellable { accountRepository.cancelLogin(session) } }
        }
    }

    fun disconnect(provider: AccountProvider) {
        accountScope.launch {
            runCatchingCancellable { accountRepository.disconnect(provider) }
            onAccountStateChange(runCatchingCancellable { accountRepository.readAccounts() }.getOrDefault(AccountState()))
            logoutConfirmation = null
            showToast(
                if (provider == AccountProvider.MAL) "MyAnimeList logout successful..."
                else "AniList logout successful..."
            )
        }
    }

    fun loadDiagnosticLogs() {
        diagnosticLogsOpen = true
        diagnosticLogsLoading = true
        accountScope.launch {
            val result = runCatchingCancellable { debugLogRepository.recentLogs(1500) }
            diagnosticLogs = result.getOrElse { "Error retrieving logs: ${it.message ?: "unknown error"}" }
                .ifBlank { "(empty logs)" }
            diagnosticLogsLoading = false
        }
    }

    val performanceFlags = remember(settings.performanceEffects) {
        List(PERFORMANCE_FULL_NAMES.size) { index ->
            settings.performanceEffects.getOrElse(index) { DEFAULT_PERFORMANCE_EFFECTS[index] }
        }
    }
    val performanceSummary = remember(performanceFlags) {
        val activeVisualEffects = performanceFlags.indices.filter { !performanceFlags[it] }
        when (activeVisualEffects.size) {
            0 -> "Full performance"
            PERFORMANCE_SHORT_NAMES.size -> "Full effects"
            else -> activeVisualEffects.joinToString(", ") { PERFORMANCE_SHORT_NAMES[it] }
        }
    }

    val selectedSubtitleLanguage = remember(settings.subtitleLanguage) {
        SubtitleLanguageCatalog.all.firstOrNull {
            it.code == settings.subtitleLanguage
        } ?: SubtitleLanguageCatalog.all.first()
    }
    val subtitleLangCode = selectedSubtitleLanguage.code
    val subtitleValueIcon = if (subtitleLangCode.isNotBlank() && subtitleLangCode != "hard" && subtitleLangCode != "nosub") {
        IconGlyphs.ClosedCaption
    } else ICON_SUBTITLES
    val subtitleValueBadge = subtitleLangCode.takeIf {
        it.isNotBlank() && it != "hard" && it != "nosub"
    }?.uppercase()

    val selectedAudioLanguage = remember(settings.audioLanguage) {
        AudioLanguageCatalog.all.firstOrNull {
            it.code == settings.audioLanguage
        } ?: AudioLanguageCatalog.all.first()
    }

    val currentSettings by rememberUpdatedState(settings)
    val currentOnChange by rememberUpdatedState(onChange)

    val playbackToggles = remember(settings.autoNext, settings.autoSkipIntro, settings.skipFiller) {
        listOf(
            SettingToggle("Auto Next", settings.autoNext) { currentOnChange(currentSettings.copy(autoNext = it)) },
            SettingToggle("Auto Skip Intro", settings.autoSkipIntro) { currentOnChange(currentSettings.copy(autoSkipIntro = it)) },
            SettingToggle("Skip Filler", settings.skipFiller) { currentOnChange(currentSettings.copy(skipFiller = it)) }
        )
    }
    val preferDubToggle = remember(settings.preferDub) {
        SettingToggle("Prefer DUB Stream", settings.preferDub) {
            currentOnChange(currentSettings.copy(preferDub = it))
        }
    }
    val disableTouchToggle = remember(settings.disableTouchGestures) {
        SettingToggle("Disable Touch Gesture", settings.disableTouchGestures) {
            currentOnChange(currentSettings.copy(disableTouchGestures = it))
        }
    }
    val preloadNextToggle = remember(settings.preloadNextEpisode) {
        SettingToggle("Preload Next Episode", settings.preloadNextEpisode) {
            currentOnChange(currentSettings.copy(preloadNextEpisode = it))
        }
    }

    val uiToggles = remember(
        settings.homeWatchlist,
        settings.showClock,
        settings.directPageSwitch,
        settings.directSidebar
    ) {
        listOf(
            SettingToggle("MyList Main Page", settings.homeWatchlist) { currentOnChange(currentSettings.copy(homeWatchlist = it)) },
            SettingToggle("Show Clock", settings.showClock) { currentOnChange(currentSettings.copy(showClock = it)) },
            SettingToggle("Switch page on select", settings.directPageSwitch) { currentOnChange(currentSettings.copy(directPageSwitch = it)) },
            SettingToggle("Show sidebar directly", settings.directSidebar) { currentOnChange(currentSettings.copy(directSidebar = it)) }
        )
    }

    val listState = rememberLazyListState()
    val groupHeaderIndices = remember { listOf(0, 2, 4, 6, 8, 10, 12, 14) }
    val sectionSpacing = tokens.u * 1.0f

    @Composable
    fun groupRowModifier(groupIndex: Int, requester: FocusRequester? = null): Modifier {
        val rowRequester = requester ?: remember { FocusRequester() }
        return Modifier
            .focusRequester(rowRequester)
            .onFocusChanged {
                if (it.hasFocus) {
                    focusedGroupIndex = groupIndex
                    lastFocusedRequester = rowRequester
                }
            }
    }

    var groupJumpJob by remember { mutableStateOf<Job?>(null) }
    fun jumpToSettingsGroup(delta: Int) {
        val nextGroup = (focusedGroupIndex + delta + groupHeaderIndices.size) % groupHeaderIndices.size
        focusedGroupIndex = nextGroup
        playClickSound()
        groupJumpJob?.cancel()
        groupJumpJob = accountScope.launch {
            listState.scrollToItem(groupHeaderIndices[nextGroup])
            yield()
            runCatching { groupRequesters[nextGroup].requestFocus() }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .onFocusChanged { panelHasFocus = it.hasFocus }
            .focusProperties { onExit = { cancelFocusChange() } }
            .focusGroup()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionLeft, Key.PageUp -> {
                        jumpToSettingsGroup(-1)
                        true
                    }
                    Key.DirectionRight, Key.PageDown -> {
                        jumpToSettingsGroup(1)
                        true
                    }
                    Key.Back, Key.Escape -> if (active && currentOnClose != null) {
                        if (!event.isRepeatKeyDown()) {
                            playClickSound()
                            currentOnClose?.invoke()
                        }
                        true
                    } else false
                    else -> false
                }
            }
            .background(SettingsScreenBg)
    ) {
        Spacer(
            modifier = Modifier
                .size(0.dp)
                .focusRequester(panelFallbackRequester)
                .onFocusChanged { panelFallbackFocused = it.isFocused }
                .focusProperties { canFocus = panelFallbackFocused || !panelHasFocus }
                .focusable()
        )
        SettingsPanelHeader(
            onBack = if (tokens.portrait && onClose != null) {
                {
                    onClose()
                }
            } else null
        )

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(
                start = tokens.u * 1.4f,
                end = tokens.u * 1.4f,
                bottom = tokens.sysNavHeight + tokens.u * 2f
            )
        ) {
            item(key = "header_subtitles", contentType = "header") { SettingsGroupTitle("Subtitle & Languages") }
            item(key = "card_subtitles", contentType = "group_card") {
                SettingsGroupCard(
                    items = listOf(
                        SettingsCardItem.Value(
                            item = SettingValue(
                                label = "Subtitle Language",
                                value = selectedSubtitleLanguage.label,
                                valueIcon = subtitleValueIcon,
                                valueBadge = subtitleValueBadge
                            ) { subtitleLanguageDialog = true },
                            modifier = groupRowModifier(0, groupRequesters[0])
                        ),
                        SettingsCardItem.Value(
                            item = SettingValue("Subtitle Style", SubtitleStyleCatalog.summary(settings.subtitleStyle)) {
                                subtitleStyleDialog = true
                            },
                            modifier = groupRowModifier(0)
                        ),
                        SettingsCardItem.SubCluster(
                            parent = SettingsCardItem.Toggle(
                                item = preferDubToggle,
                                modifier = groupRowModifier(0)
                            ),
                            children = listOf(
                                SettingsCardItem.Value(
                                    item = SettingValue("Audio Language", selectedAudioLanguage.label) {
                                        audioLanguageDialog = true
                                    },
                                    modifier = groupRowModifier(0)
                                )
                            ),
                            expanded = settings.preferDub
                        )
                    ),
                    modifier = Modifier.padding(bottom = sectionSpacing)
                )
            }

            item(key = "header_playback", contentType = "header") { SettingsGroupTitle("Playback") }
            item(key = "card_playback", contentType = "group_card") {
                SettingsGroupCard(
                    items = buildList {
                        playbackToggles.forEachIndexed { idx, toggle ->
                            add(
                                SettingsCardItem.Toggle(
                                    item = toggle,
                                    modifier = groupRowModifier(1, if (idx == 0) groupRequesters[1] else null)
                                )
                            )
                        }
                        add(
                            SettingsCardItem.Value(
                                item = SettingValue("Video Scaling", VIDEO_SCALING_OPTIONS[settings.videoScale.coerceIn(0, 2)]) {
                                    activeValuePicker = ValuePickerType.VIDEO_SCALING
                                },
                                modifier = groupRowModifier(1)
                            )
                        )
                        add(
                            SettingsCardItem.Value(
                                item = SettingValue("Video Quality", VIDEO_QUALITY_OPTIONS[settings.playbackQuality.coerceIn(0, 3)]) {
                                    activeValuePicker = ValuePickerType.VIDEO_QUALITY
                                },
                                modifier = groupRowModifier(1)
                            )
                        )
                        add(
                            SettingsCardItem.Value(
                                item = SettingValue("Seek Value", "${settings.seekSeconds} seconds") {
                                    activeValuePicker = ValuePickerType.SEEK_VALUE
                                },
                                modifier = groupRowModifier(1)
                            )
                        )
                        add(
                            SettingsCardItem.Value(
                                item = SettingValue("Video Buffer", VIDEO_BUFFER_OPTIONS[settings.videoBuffer.coerceIn(0, 4)]) {
                                    activeValuePicker = ValuePickerType.VIDEO_BUFFER
                                },
                                modifier = groupRowModifier(1)
                            )
                        )
                        add(
                            SettingsCardItem.Value(
                                item = SettingValue("Close Confirmation", CLOSE_CONFIRM_OPTIONS[settings.closeConfirmation.coerceIn(0, 2)]) {
                                    activeValuePicker = ValuePickerType.CLOSE_CONFIRMATION
                                },
                                modifier = groupRowModifier(1)
                            )
                        )
                        if (tokens.isTouch) {
                            add(
                                SettingsCardItem.Toggle(
                                    item = disableTouchToggle,
                                    modifier = groupRowModifier(1)
                                )
                            )
                        }
                        add(
                            SettingsCardItem.Toggle(
                                item = preloadNextToggle,
                                modifier = groupRowModifier(1)
                            )
                        )
                    },
                    modifier = Modifier.padding(bottom = sectionSpacing)
                )
            }

            item(key = "header_styling", contentType = "header") { SettingsGroupTitle("Styling") }
            item(key = "card_styling", contentType = "group_card") {
                SettingsGroupCard(
                    items = buildList {
                        add(
                            SettingsCardItem.Value(
                                item = SettingValue("Font Size", FONT_SIZE_OPTIONS[settings.fontSize.coerceIn(0, 3)]) {
                                    activeValuePicker = ValuePickerType.FONT_SIZE
                                },
                                modifier = groupRowModifier(2, groupRequesters[2])
                            )
                        )
                        add(
                            SettingsCardItem.Value(
                                item = SettingValue("Interface Color", formatThemeName(settings.theme)) {
                                    activeValuePicker = ValuePickerType.INTERFACE_COLOR
                                },
                                modifier = groupRowModifier(2)
                            )
                        )
                        add(
                            SettingsCardItem.Value(
                                item = SettingValue("Wallpaper", settings.wallpaperTitle.ifBlank { "No Wallpaper" }) {
                                    wallpaperDialog = true
                                },
                                modifier = groupRowModifier(2)
                            )
                        )
                        add(
                            SettingsCardItem.Toggle(
                                item = SettingToggle("Large UI", settings.largeUi) { onChange(settings.copy(largeUi = it)) },
                                modifier = groupRowModifier(2)
                            )
                        )
                        add(
                            SettingsCardItem.Toggle(
                                item = SettingToggle("Transparent Tabs", settings.transparentTabs) { onChange(settings.copy(transparentTabs = it)) },
                                modifier = groupRowModifier(2)
                            )
                        )
                        if (settings.transparentTabs) {
                            add(
                                SettingsCardItem.Toggle(
                                    item = SettingToggle("Glass Glow", settings.mobileNavGlow) { onChange(settings.copy(mobileNavGlow = it)) },
                                    modifier = groupRowModifier(2)
                                )
                            )
                        }
                        if (isAdminProfile) {
                            add(
                                SettingsCardItem.Value(
                                    item = SettingValue("Login Style", LOGIN_STYLE_OPTIONS[settings.loginScreenStyle.coerceIn(0, 2)]) {
                                        activeValuePicker = ValuePickerType.LOGIN_STYLE
                                    },
                                    modifier = groupRowModifier(2)
                                )
                            )
                        }
                    },
                    modifier = Modifier.padding(bottom = sectionSpacing)
                )
            }

            item(key = "header_ui_perf", contentType = "header") { SettingsGroupTitle("UI & Performance") }
            item(key = "card_ui_perf", contentType = "group_card") {
                SettingsGroupCard(
                    items = buildList {
                        add(
                            SettingsCardItem.Value(
                                item = SettingValue("Transition Animation", ANIMATION_OPTIONS[settings.animation.coerceIn(0, 3)]) {
                                    activeValuePicker = ValuePickerType.TRANSITION_ANIMATION
                                },
                                modifier = groupRowModifier(3, groupRequesters[3])
                            )
                        )
                        add(
                            SettingsCardItem.Value(
                                item = SettingValue("Performance UI", performanceSummary) {
                                    performanceDialog = true
                                },
                                modifier = groupRowModifier(3)
                            )
                        )
                        add(
                            SettingsCardItem.Toggle(
                                item = SettingToggle("Navigation Sound", settings.navigationSound) {
                                    onChange(settings.copy(navigationSound = it))
                                },
                                modifier = groupRowModifier(3)
                            )
                        )
                        uiToggles.forEach { toggle ->
                            add(
                                SettingsCardItem.Toggle(
                                    item = toggle,
                                    modifier = groupRowModifier(3)
                                )
                            )
                        }
                        if (isAdminProfile) {
                            add(
                                SettingsCardItem.Value(
                                    item = SettingValue("Exit Mode", EXIT_MODE_OPTIONS[settings.exitMode.coerceIn(0, 4)]) {
                                        activeValuePicker = ValuePickerType.EXIT_MODE
                                    },
                                    modifier = groupRowModifier(3)
                                )
                            )
                        }
                    },
                    modifier = Modifier.padding(bottom = sectionSpacing)
                )
            }

            item(key = "header_others", contentType = "header") { SettingsGroupTitle("Others") }
            item(key = "card_others", contentType = "group_card") {
                SettingsGroupCard(
                    items = listOf(
                        SettingsCardItem.Toggle(
                            item = SettingToggle("AniList Slideshow", settings.aniListSlideshow) {
                                onChange(settings.copy(aniListSlideshow = it))
                                currentOnReloadNeeded()
                            },
                            modifier = groupRowModifier(4, groupRequesters[4])
                        ),
                        SettingsCardItem.Toggle(
                            item = SettingToggle("HiRes AniList Banner", settings.highResolutionBanners) {
                                onChange(settings.copy(highResolutionBanners = it))
                                currentOnReloadNeeded()
                            },
                            modifier = groupRowModifier(4)
                        ),
                        SettingsCardItem.Value(
                            item = SettingValue("Play Trailer", TRAILER_OPTIONS[settings.trailerMode.coerceIn(0, 2)]) {
                                activeValuePicker = ValuePickerType.PLAY_TRAILER
                            },
                            modifier = groupRowModifier(4)
                        ),
                        SettingsCardItem.Toggle(
                            item = SettingToggle("Chinese Anime", settings.includeChineseAnime) {
                                onChange(settings.copy(includeChineseAnime = it))
                                currentOnReloadNeeded()
                            },
                            modifier = groupRowModifier(4)
                        ),
                        SettingsCardItem.Toggle(
                            item = SettingToggle("Japanese Titles", settings.japaneseTitles) {
                                onChange(settings.copy(japaneseTitles = it))
                            },
                            modifier = groupRowModifier(4)
                        )
                    ),
                    modifier = Modifier.padding(bottom = sectionSpacing)
                )
            }

            item(key = "header_networks", contentType = "header") { SettingsGroupTitle("Networks") }
            item(key = "card_networks", contentType = "group_card") {
                SettingsGroupCard(
                    items = buildList {
                        add(
                            SettingsCardItem.SubCluster(
                                parent = SettingsCardItem.Value(
                                    item = SettingValue("HTTP Client", HTTP_CLIENT_OPTIONS[settings.httpClient.coerceIn(0, 2)]) {
                                        activeValuePicker = ValuePickerType.HTTP_CLIENT
                                    },
                                    modifier = groupRowModifier(5, groupRequesters[5])
                                ),
                                children = listOf(
                                    SettingsCardItem.Toggle(
                                        item = SettingToggle(
                                            label = "Use DoH",
                                            checked = settings.useDnsOverHttps,
                                            enabled = settings.httpClient == 0
                                        ) {
                                            onChange(settings.copy(useDnsOverHttps = it))
                                        },
                                        modifier = groupRowModifier(5)
                                    )
                                ),
                                expanded = settings.httpClient == 0
                            )
                        )
                        if (isAdminProfile) {
                            add(
                                SettingsCardItem.Value(
                                    item = SettingValue("Cache Size", "${settings.cacheSizeMb} MB") {
                                        activeValuePicker = ValuePickerType.CACHE_SIZE
                                    },
                                    modifier = groupRowModifier(5)
                                )
                            )
                        }
                        add(
                            SettingsCardItem.SubCluster(
                                parent = SettingsCardItem.Toggle(
                                    item = SettingToggle("Progressive Cache", settings.progressiveCache) {
                                        onChange(settings.copy(progressiveCache = it))
                                    },
                                    modifier = groupRowModifier(5)
                                ),
                                children = listOf(
                                    SettingsCardItem.Toggle(
                                        item = SettingToggle("Auto-Clear Playback Cache", settings.autoClearPlaybackCache) {
                                            onChange(settings.copy(autoClearPlaybackCache = it))
                                        },
                                        modifier = groupRowModifier(5)
                                    )
                                ),
                                expanded = settings.progressiveCache
                            )
                        )
                        if (isAdminProfile) {
                            add(
                                SettingsCardItem.Toggle(
                                    item = SettingToggle("Use Image CDN", settings.useImageCdn) {
                                        onChange(settings.copy(useImageCdn = it))
                                    },
                                    modifier = groupRowModifier(5)
                                )
                            )
                        }
                        add(
                            SettingsCardItem.Toggle(
                                item = SettingToggle("HLS Stream Proxy", settings.hlsProxy) {
                                    onChange(settings.copy(hlsProxy = it))
                                },
                                modifier = groupRowModifier(5)
                            )
                        )
                        add(
                            SettingsCardItem.SubCluster(
                                parent = SettingsCardItem.Toggle(
                                    item = SettingToggle("Debug Logging", debugLogging) { enabled ->
                                        debugLogRepository.setEnabled(enabled)
                                        debugLogging = debugLogRepository.isEnabled()
                                    },
                                    modifier = groupRowModifier(5)
                                ),
                                children = listOf(
                                    SettingsCardItem.Value(
                                        item = SettingValue("View Logs", "") { loadDiagnosticLogs() },
                                        modifier = groupRowModifier(5)
                                    )
                                ),
                                expanded = debugLogging
                            )
                        )
                    },
                    modifier = Modifier.padding(bottom = sectionSpacing)
                )
            }

            item(key = "header_integration", contentType = "header") { SettingsGroupTitle("Integration") }
            item(key = "card_integration", contentType = "group_card") {
                AccountIntegrationRows(
                    accountState = accountState,
                    progressSetting = SettingValue(
                        "Update watch progress",
                        PROGRESS_MODE_OPTIONS[settings.listProgressMode.coerceIn(0, 4)]
                    ) { activeValuePicker = ValuePickerType.WATCH_PROGRESS },
                    trackingSetting = SettingValue(
                        "Auto Tracking",
                        AUTO_TRACKING_OPTIONS[settings.malTrackingDialog.coerceIn(0, 4)]
                    ) { activeValuePicker = ValuePickerType.AUTO_TRACKING },
                    onConnect = { provider ->
                        if (provider == AccountProvider.MAL) {
                            malLoginTypeDialog = true
                        } else {
                            startQrLogin(AccountProvider.ANILIST)
                        }
                    },
                    onLogoutRequest = { logoutConfirmation = it },
                    rowModifier = { isFirst ->
                        groupRowModifier(6, if (isFirst) groupRequesters[6] else null)
                    },
                    showTitle = false,
                    modifier = Modifier.padding(bottom = sectionSpacing)
                )
            }

            item(key = "header_about", contentType = "header") { SettingsGroupTitle("About") }
            item(key = "card_about", contentType = "group_card") {
                SettingsGroupCard(
                    items = buildList {
                        add(
                            SettingsCardItem.Value(
                                item = SettingValue("Donation", "") { aboutUri = "https://ko-fi.com/paregi" },
                                modifier = groupRowModifier(7, groupRequesters[7])
                            )
                        )
                        add(
                            SettingsCardItem.Value(
                                item = SettingValue("Discord Server", "") { aboutUri = "https://discord.gg/T2nQkd3rQV" },
                                modifier = groupRowModifier(7)
                            )
                        )
                        if (isAdminProfile) {
                            add(
                                SettingsCardItem.Value(
                                    item = SettingValue(
                                        label = "Check for Update",
                                        value = currentVersionName.takeIf { it.isNotBlank() }?.let { "v$it" }.orEmpty(),
                                        onClick = onCheckForUpdate
                                    ),
                                    modifier = groupRowModifier(7)
                                )
                            )
                        }
                    }
                )
            }
        }
    }

    activeValuePicker?.let { picker ->
        when (picker) {
            ValuePickerType.INTERFACE_COLOR -> {
                val selectedThemeId = normalizeThemeId(settings.theme)
                val themeItems = remember(selectedThemeId) {
                    ANIME_TV_THEME_IDS.map { (id, name) ->
                        val themeColors = animeTvThemeColorsFor(id)
                        ListOrderItem(
                            id = id,
                            title = name,
                            selected = id == selectedThemeId,
                            swatches = listOf(
                                themeColors.primary1,
                                themeColors.primary2,
                                themeColors.primary3,
                                themeColors.accent1
                            )
                        )
                    }
                }
                ListOrderDialog(
                    title = "Interface Color",
                    items = themeItems,
                    mode = ListOrderMode.THEME,
                    initialSelectedIndex = ANIME_TV_THEME_IDS.indexOfFirst { it.first == selectedThemeId }.coerceAtLeast(0),
                    onDismiss = { activeValuePicker = null },
                    onSelect = { _, item ->
                        onChange(settings.copy(theme = item.id))
                        activeValuePicker = null
                    }
                )
            }
            ValuePickerType.CACHE_SIZE -> {
                val currentIdx = CACHE_SIZES_MB.indexOf(settings.cacheSizeMb)
                val items = remember(settings.cacheSizeMb) {
                    buildList {
                        add(
                            ListOrderItem(
                                id = "clear",
                                title = "Clear Cache",
                                icon = IconGlyphs.DeleteForever
                            )
                        )
                        CACHE_SIZES_MB.forEach { size ->
                            add(
                                ListOrderItem(
                                    id = size.toString(),
                                    title = "$size MB",
                                    selected = settings.cacheSizeMb == size
                                )
                            )
                        }
                    }
                }
                ListOrderDialog(
                    title = "Cache Size",
                    items = items,
                    mode = ListOrderMode.LIST,
                    initialSelectedIndex = if (currentIdx >= 0) currentIdx + 1 else 7,
                    onDismiss = { activeValuePicker = null },
                    onSelect = { index, item ->
                        activeValuePicker = null
                        if (index == 0) {
                            clearCacheConfirmation = true
                        } else {
                            item.id.toIntOrNull()?.let { mb ->
                                onChange(settings.copy(cacheSizeMb = mb))
                            }
                        }
                    }
                )
            }
            else -> {
                val (title, options, selectedIndex) = when (picker) {
                    ValuePickerType.VIDEO_SCALING ->
                        Triple("Video Scaling", VIDEO_SCALING_OPTIONS, settings.videoScale.coerceIn(0, 2))
                    ValuePickerType.VIDEO_QUALITY ->
                        Triple("Video Quality", VIDEO_QUALITY_OPTIONS, settings.playbackQuality.coerceIn(0, 3))
                    ValuePickerType.VIDEO_BUFFER ->
                        Triple("Video Buffer", VIDEO_BUFFER_OPTIONS, settings.videoBuffer.coerceIn(0, 4))
                    ValuePickerType.CLOSE_CONFIRMATION ->
                        Triple("Close Confirmation", CLOSE_CONFIRM_OPTIONS, settings.closeConfirmation.coerceIn(0, 2))
                    ValuePickerType.FONT_SIZE ->
                        Triple("Font Size", FONT_SIZE_OPTIONS, settings.fontSize.coerceIn(0, 3))
                    ValuePickerType.LOGIN_STYLE ->
                        Triple("Login Screen Style", LOGIN_STYLE_OPTIONS, settings.loginScreenStyle.coerceIn(0, 2))
                    ValuePickerType.TRANSITION_ANIMATION ->
                        Triple("Transition Animation", ANIMATION_OPTIONS, settings.animation.coerceIn(0, 3))
                    ValuePickerType.EXIT_MODE ->
                        Triple("Exit Mode", EXIT_MODE_OPTIONS, settings.exitMode.coerceIn(0, 4))
                    ValuePickerType.PLAY_TRAILER ->
                        Triple("Play Trailer", TRAILER_OPTIONS, settings.trailerMode.coerceIn(0, 2))
                    ValuePickerType.HTTP_CLIENT ->
                        Triple("HTTP Client", HTTP_CLIENT_OPTIONS, settings.httpClient.coerceIn(0, 2))
                    ValuePickerType.WATCH_PROGRESS ->
                        Triple("Update watch progress", PROGRESS_MODE_OPTIONS, settings.listProgressMode.coerceIn(0, 4))
                    ValuePickerType.AUTO_TRACKING ->
                        Triple("Auto Tracking", AUTO_TRACKING_OPTIONS, settings.malTrackingDialog.coerceIn(0, 4))
                    ValuePickerType.SEEK_VALUE ->
                        Triple("Seek Value", (2..20).map { "$it seconds" }, (settings.seekSeconds - 2).coerceIn(0, 18))
                    ValuePickerType.INTERFACE_COLOR, ValuePickerType.CACHE_SIZE -> error("Handled above")
                }
                val items = remember(options, selectedIndex) {
                    options.mapIndexed { idx, label ->
                        ListOrderItem(
                            id = idx.toString(),
                            title = label,
                            selected = idx == selectedIndex
                        )
                    }
                }
                ListOrderDialog(
                    title = title,
                    items = items,
                    mode = ListOrderMode.LIST,
                    initialSelectedIndex = selectedIndex,
                    onDismiss = { activeValuePicker = null },
                    onSelect = { idx, _ ->
                        val updated = when (picker) {
                            ValuePickerType.VIDEO_SCALING -> settings.copy(videoScale = idx)
                            ValuePickerType.VIDEO_QUALITY -> settings.copy(playbackQuality = idx)
                            ValuePickerType.VIDEO_BUFFER -> settings.copy(videoBuffer = idx)
                            ValuePickerType.CLOSE_CONFIRMATION -> settings.copy(closeConfirmation = idx)
                            ValuePickerType.FONT_SIZE -> settings.copy(fontSize = idx)
                            ValuePickerType.LOGIN_STYLE -> settings.copy(loginScreenStyle = idx)
                            ValuePickerType.TRANSITION_ANIMATION -> settings.copy(animation = idx)
                            ValuePickerType.EXIT_MODE -> settings.copy(exitMode = idx)
                            ValuePickerType.PLAY_TRAILER -> settings.copy(trailerMode = idx)
                            ValuePickerType.HTTP_CLIENT -> settings.copy(httpClient = idx)
                            ValuePickerType.WATCH_PROGRESS -> settings.copy(listProgressMode = idx)
                            ValuePickerType.AUTO_TRACKING -> settings.copy(malTrackingDialog = idx)
                            ValuePickerType.SEEK_VALUE -> settings.copy(seekSeconds = 2 + idx)
                            ValuePickerType.INTERFACE_COLOR, ValuePickerType.CACHE_SIZE -> settings
                        }
                        onChange(updated)
                        activeValuePicker = null
                    }
                )
            }
        }
    }

    if (performanceDialog) {
        // Inverted parity with AnimeTV's rev=true: checked row = visual effect active (performanceFlags[i] == false).
        val items = remember(performanceFlags) {
            PERFORMANCE_FULL_NAMES.mapIndexed { index, name ->
                ListOrderItem(
                    id = "perf_$index",
                    title = name,
                    icon = PERFORMANCE_ICONS[index],
                    selected = !performanceFlags[index]
                )
            }
        }
        ListOrderDialog(
            title = "Performance UI",
            items = items,
            mode = ListOrderMode.MULTI,
            onDismiss = { performanceDialog = false },
            onSelect = { index, item ->
                val updatedFlags = performanceFlags.toMutableList().apply {
                    this[index] = !item.selected
                }
                onChange(settings.copy(performanceEffects = updatedFlags))
            }
        )
    }

    if (subtitleLanguageDialog) {
        SubtitleLanguageDialog(
            selectedLanguageCode = settings.subtitleLanguage,
            onSelect = { code ->
                onChange(settings.copy(subtitleLanguage = code))
                subtitleLanguageDialog = false
            },
            onDismiss = { subtitleLanguageDialog = false }
        )
    }

    if (audioLanguageDialog) {
        AudioLanguageDialog(
            selectedLanguageCode = settings.audioLanguage,
            onSelect = { code ->
                onChange(settings.copy(audioLanguage = code))
                audioLanguageDialog = false
            },
            onDismiss = { audioLanguageDialog = false }
        )
    }

    if (subtitleStyleDialog) {
        SubtitleStylePickerDialog(
            style = settings.subtitleStyle,
            onChange = { style -> onChange(settings.copy(subtitleStyle = style)) },
            onDismiss = { subtitleStyleDialog = false }
        )
    }

    if (wallpaperDialog) {
        WallpaperPickerDialog(
            homeFeed = homeFeed,
            selectedWallpaperUrl = settings.wallpaperUrl,
            onSelect = { url, title ->
                onChange(settings.copy(wallpaperUrl = url, wallpaperTitle = title))
                wallpaperDialog = false
            },
            onDismiss = { wallpaperDialog = false }
        )
    }

    if (clearCacheConfirmation) {
        ConfirmDialog(
            title = "Clear Cache",
            message = "Clear AnimeTV Cache?",
            yesLabel = "YES",
            noLabel = "NO",
            onConfirm = {
                if (!clearingCache) {
                    clearingCache = true
                    accountScope.launch {
                        val result = try {
                            runCatchingCancellable { settingsRepository.clearCache() }
                        } finally {
                            clearingCache = false
                        }
                        clearCacheConfirmation = false
                        result.fold(
                            onSuccess = { showToast("Cache cleared") },
                            onFailure = { error -> showToast(error.message ?: "Could not clear cached data") }
                        )
                    }
                }
            },
            onDismiss = { if (!clearingCache) clearCacheConfirmation = false }
        )
    }

    aboutUri?.let { uri ->
        val caption = if (uri.contains("discord.gg")) {
            "Join Discord Server\n$uri"
        } else {
            "Donate Project\n$uri"
        }
        AboutPopupDialog(
            visible = true,
            qrContent = {
                Box(
                    modifier = Modifier.size(tokens.u * 20f),
                    contentAlignment = Alignment.Center
                ) {
                    PlatformQrCode(uri)
                }
            },
            caption = caption,
            onClick = {
                runCatching { uriHandler.openUri(uri) }
                aboutUri = null
            },
            onDismiss = { aboutUri = null }
        )
    }

    if (diagnosticLogsOpen) {
        DiagnosticLogsDialog(
            logPath = debugLogRepository.logPath(),
            loading = diagnosticLogsLoading,
            logs = diagnosticLogs,
            onCopy = {
                accountScope.launch {
                    val result = runCatchingCancellable { debugLogRepository.recentLogs(2000) }
                    val copied = result.getOrNull()?.let(debugLogRepository::copyToClipboard) == true
                    showToast(if (copied) "Logs copied to clipboard" else "Failed to copy logs")
                }
            },
            onClear = {
                diagnosticLogsLoading = true
                accountScope.launch {
                    val result = try {
                        runCatchingCancellable { debugLogRepository.clearLogs() }
                    } finally {
                        diagnosticLogsLoading = false
                    }
                    diagnosticLogs = if (result.isSuccess) "(logs cleared)"
                    else "Could not clear logs: ${result.exceptionOrNull()?.message ?: "unknown error"}"
                    showToast(if (result.isSuccess) "Logs cleared" else "Could not clear logs")
                }
            },
            onDismiss = { diagnosticLogsOpen = false }
        )
    }

    AccountIntegrationDialogs(
        malLoginTypeDialog = malLoginTypeDialog,
        malPasswordDialog = malPasswordDialog,
        malPasswordSubmitting = malPasswordSubmitting,
        malPasswordError = malPasswordError,
        loginDialog = loginDialog,
        logoutConfirmation = logoutConfirmation,
        onDismissMalLoginType = { malLoginTypeDialog = false },
        onSelectMalLoginType = { usePassword ->
            malLoginTypeDialog = false
            if (usePassword) {
                malPasswordError = null
                malPasswordDialog = true
            } else {
                startQrLogin(AccountProvider.MAL)
            }
        },
        onSubmitMalPassword = { username, password ->
            if (!malPasswordSubmitting) {
                malPasswordSubmitting = true
                malPasswordError = null
                accountScope.launch {
                    val result = try {
                        runCatchingCancellable {
                            accountRepository.loginMalWithPassword(username, password)
                        }
                    } finally {
                        malPasswordSubmitting = false
                    }
                    result.fold(
                        onSuccess = {
                            onAccountStateChange(
                                runCatchingCancellable { accountRepository.readAccounts() }.getOrDefault(AccountState())
                            )
                            malPasswordDialog = false
                            showToast("MyAnimeList login successful")
                        },
                        onFailure = { error ->
                            malPasswordError = error.message ?: "MyAnimeList login failed"
                        }
                    )
                }
            }
        },
        onDismissMalPassword = {
            if (!malPasswordSubmitting) {
                malPasswordDialog = false
                malPasswordError = null
            }
        },
        onDismissLogin = ::dismissLogin,
        onDismissLogout = { logoutConfirmation = null },
        onDisconnect = ::disconnect
    )
}

@Composable
private fun SettingsPanelHeader(onBack: (() -> Unit)?) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    var backFocused by remember { mutableStateOf(false) }

    val backHighlight = when {
        pressed || backFocused -> colors.primary1
        hovered -> Color(0xFF2C2C32)
        else -> SettingsCardBg
    }
    val titleSize = if (tokens.portrait) tokens.fs22 else tokens.fs20

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(SettingsScreenBg)
            .padding(
                top = if (tokens.portrait) tokens.sysStatHeight else 0.dp,
                start = tokens.u * 1.4f,
                end = tokens.u * 1.4f,
                bottom = tokens.u * 0.4f
            )
            .heightIn(min = tokens.u * 6.4f),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            Box(
                modifier = Modifier
                    .padding(end = tokens.u * 1.1f)
                    .size((tokens.u * 4f).coerceAtLeast(36.dp))
                    .clip(CircleShape)
                    .background(backHighlight)
                    .hoverable(interactionSource = interactionSource)
                    .onFocusChanged { backFocused = it.hasFocus }
                    .navigationClickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = IconGlyphs.Back,
                    fontFamily = LocalIconFont.current,
                    color = Color.White,
                    fontSize = fsSp(tokens.fs17),
                    lineHeight = fsSp(tokens.fs17)
                )
            }
        }
        Text(
            text = "Settings",
            color = Color.White,
            fontSize = fsSp(titleSize),
            lineHeight = fsSp(titleSize) * 1.15f,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DiagnosticLogsDialog(
    logPath: String,
    loading: Boolean,
    logs: String,
    onCopy: () -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    val playClickSound = LocalNavigationSound.current
    val shadowsDisabled = LocalPerformanceEffects.current.performanceEffectDisabled(2)
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val closeFocusRequester = remember { FocusRequester() }
    val fallbackFocusRequester = remember { FocusRequester() }
    var dialogHasFocus by remember { mutableStateOf(false) }
    var fallbackFocused by remember { mutableStateOf(false) }
    var logsFocused by remember { mutableStateOf(false) }
    val logLines = remember(logs, loading) {
        if (loading) emptyList() else logs.lines()
    }

    LaunchedEffect(loading, logLines.size) {
        if (!loading && logLines.isNotEmpty()) {
            yield()
            listState.scrollToItem(logLines.lastIndex)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val isWindowFocused = LocalWindowInfo.current.isWindowFocused
        LaunchedEffect(isWindowFocused, dialogHasFocus) {
            if (isWindowFocused && !dialogHasFocus) {
                yield()
                val acquired = runCatching { closeFocusRequester.requestFocus() }.getOrDefault(false)
                if (!acquired && !dialogHasFocus) {
                    withFrameNanos {}
                    if (!dialogHasFocus &&
                        !runCatching { closeFocusRequester.requestFocus() }.getOrDefault(false) &&
                        !dialogHasFocus
                    ) {
                        runCatching { fallbackFocusRequester.requestFocus() }
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onFocusChanged { dialogHasFocus = it.hasFocus }
                .background(Color.Black.copy(alpha = 0.85f))
                .pointerInput(onDismiss) {
                    detectTapGestures { onDismiss() }
                }
                .onKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown &&
                        (event.key == Key.Back || event.key == Key.Escape)
                    ) {
                        if (!event.isRepeatKeyDown()) {
                            playClickSound()
                            onDismiss()
                        }
                        true
                    } else false
                },
            contentAlignment = Alignment.Center
        ) {
            Spacer(
                modifier = Modifier
                    .size(0.dp)
                    .focusRequester(fallbackFocusRequester)
                    .onFocusChanged { fallbackFocused = it.isFocused }
                    .focusProperties { canFocus = fallbackFocused || !dialogHasFocus }
                    .focusable()
            )
            val windowWidth = (tokens.vw * if (tokens.portrait) 92f else 82f).coerceAtMost(960.dp)
            val cornerRadius = (tokens.u * 2.2f).coerceIn(18.dp, 26.dp)
            val windowShape = RoundedCornerShape(cornerRadius)
            val cardShape = RoundedCornerShape((tokens.u * 1.6f).coerceIn(14.dp, 20.dp))
            val logSurfaceShape = RoundedCornerShape((tokens.u * 1.2f).coerceIn(10.dp, 16.dp))

            Column(
                modifier = Modifier
                    .width(windowWidth)
                    .heightIn(max = tokens.vh * 85f)
                    .then(
                        if (!shadowsDisabled) {
                            Modifier.shadow(tokens.u * 2f, windowShape, clip = false)
                        } else Modifier
                    )
                    .clip(windowShape)
                    .background(ModalWindowBg)
                    .border(1.dp, ModalBorderColor, windowShape)
                    .pointerInput(Unit) { detectTapGestures {} }
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.Back, Key.Escape -> {
                                if (!event.isRepeatKeyDown()) {
                                    playClickSound()
                                    onDismiss()
                                }
                                true
                            }
                            Key.PageUp -> {
                                scope.launch { listState.scrollBy(-600f) }
                                true
                            }
                            Key.PageDown -> {
                                scope.launch { listState.scrollBy(600f) }
                                true
                            }
                            else -> false
                        }
                    }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = tokens.u * 1.6f,
                            end = tokens.u * 1.6f,
                            top = tokens.u * 1.3f,
                            bottom = tokens.u * 0.9f
                        )
                ) {
                    Text(
                        text = "Diagnostic Logs",
                        color = Color.White,
                        fontSize = fsSp(tokens.fs15),
                        lineHeight = fsSp(tokens.fs15) * 1.2f,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "File: $logPath",
                        color = Color(0xFF9E9EA6),
                        fontSize = fsSp(tokens.u * 0.9f),
                        lineHeight = fsSp(tokens.u * 0.9f) * 1.25f,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = tokens.u * 0.3f)
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .padding(horizontal = tokens.u * 1.0f)
                        .clip(cardShape)
                        .background(ModalCardBg)
                        .padding(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(logSurfaceShape)
                            .background(Color(0xFF141418))
                            .border(
                                if (logsFocused) 1.5.dp else 1.dp,
                                if (logsFocused) colors.accent1 else ModalBorderColor,
                                logSurfaceShape
                            )
                            .focusProperties { canFocus = !loading }
                            .onFocusChanged { logsFocused = it.hasFocus }
                            .navigationFocusable(enabled = !loading)
                            .onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown || loading) return@onPreviewKeyEvent false
                                when (event.key) {
                                    Key.DirectionUp -> if (listState.canScrollBackward) {
                                        scope.launch { listState.scrollBy(-180f) }
                                        true
                                    } else false
                                    Key.DirectionDown -> if (listState.canScrollForward) {
                                        scope.launch { listState.scrollBy(180f) }
                                        true
                                    } else false
                                    else -> false
                                }
                            }
                    ) {
                        if (loading) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = tokens.vh * 52f)
                                    .padding(horizontal = tokens.u * 1.4f, vertical = tokens.u * 1.6f)
                            ) {
                                Text(
                                    text = "Loading logs...",
                                    color = Color(0xFFD1D5DB),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = fsSp(tokens.fs10),
                                    lineHeight = fsSp(tokens.fs10) * 1.4f
                                )
                            }
                        } else {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = tokens.vh * 52f),
                                contentPadding = PaddingValues(horizontal = tokens.u * 1.4f, vertical = tokens.u * 1.0f)
                            ) {
                                itemsIndexed(
                                    logLines,
                                    key = { idx, line -> "${idx}_${line.hashCode()}" },
                                    contentType = { _, _ -> "log_line" }
                                ) { _, line ->
                                    Text(
                                        text = line,
                                        color = Color(0xFFD1D5DB),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = fsSp(tokens.fs10),
                                        lineHeight = fsSp(tokens.fs10) * 1.4f
                                    )
                                }
                            }
                        }
                    }
                }

                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = tokens.u * 1.4f, vertical = tokens.u * 1.0f),
                    horizontalArrangement = Arrangement.spacedBy(tokens.u * 0.8f, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(tokens.u * 0.6f),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    LogcatButton(
                        label = "Copy to Clipboard",
                        onClick = onCopy
                    )
                    LogcatButton(
                        label = "Clear Logs",
                        onClick = onClear
                    )
                    LogcatButton(
                        label = "Close",
                        icon = IconGlyphs.Close,
                        focusRequester = closeFocusRequester,
                        onClick = onDismiss
                    )
                }
            }
        }
    }
}

@Composable
private fun LogcatButton(
    label: String,
    icon: String? = null,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    var focused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val active = focused || hovered

    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (active) colors.primary1 else ModalButtonBg)
            .then(
                if (active) Modifier.border(1.5.dp, colors.accent1, CircleShape)
                else Modifier
            )
            .hoverable(interactionSource = interactionSource)
            .onFocusChanged { focused = it.hasFocus }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .navigationClickable(onClick = onClick)
            .padding(horizontal = tokens.u * 1.2f, vertical = tokens.u * 0.65f),
        horizontalArrangement = Arrangement.spacedBy(tokens.u * 0.4f),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!icon.isNullOrBlank()) {
            Text(
                text = icon,
                fontFamily = LocalIconFont.current,
                color = Color.White,
                fontSize = fsSp(tokens.fs11),
                lineHeight = fsSp(tokens.fs11) * 1.2f
            )
        }
        Text(
            text = label,
            color = Color.White,
            fontSize = fsSp(tokens.fs11),
            lineHeight = fsSp(tokens.fs11) * 1.2f,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private inline fun <T> runCatchingCancellable(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Throwable) {
    Result.failure(error)
}
