package com.paregi.animetv.features.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.paregi.animetv.LocalNavigationSound
import com.paregi.animetv.PlatformQrCode
import com.paregi.animetv.isRepeatKeyDown
import com.paregi.animetv.core.theme.IconGlyphs
import com.paregi.animetv.core.theme.LocalAnimeTvColors
import com.paregi.animetv.core.theme.LocalAnimeTvTokens
import com.paregi.animetv.core.theme.LocalPerformanceEffects
import com.paregi.animetv.core.theme.performanceEffectDisabled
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
import com.paregi.animetv.domain.AccountState
import com.paregi.animetv.domain.LoginSession
import com.paregi.animetv.navigationClickable
import com.paregi.animetv.navigationFocusable
import kotlinx.coroutines.yield

internal data class LoginDialogState(
    val provider: AccountProvider,
    val session: LoginSession?,
    val authorizing: Boolean = false
)

@Composable
internal fun AccountIntegrationRows(
    accountState: AccountState,
    progressSetting: SettingValue,
    trackingSetting: SettingValue,
    onConnect: (AccountProvider) -> Unit,
    onLogoutRequest: (AccountProvider) -> Unit,
    firstRowModifier: Modifier = Modifier,
    rowFocusChanged: (Boolean) -> Unit = {},
    rowModifier: (@Composable (Boolean) -> Modifier)? = null,
    showTitle: Boolean = true,
    modifier: Modifier = Modifier
) {
    val malConnected = accountState.malUsername != null
    val aniListConnected = accountState.aniListUsername != null
    val focusTracker = Modifier.onFocusChanged { rowFocusChanged(it.hasFocus) }
    val items = listOf(
        SettingsCardItem.Value(
            item = SettingValue(
                label = if (malConnected) "MAL Logout" else "MAL Login",
                value = accountState.malUsername.orEmpty(),
                description = if (malConnected) "Disconnect MyAnimeList account" else "Connect to MyAnimeList account",
                icon = if (malConnected) IconGlyphs.LockOpen else IconGlyphs.ListAlt
            ) {
                if (malConnected) onLogoutRequest(AccountProvider.MAL)
                else onConnect(AccountProvider.MAL)
            },
            modifier = rowModifier?.invoke(true) ?: firstRowModifier.then(focusTracker)
        ),
        SettingsCardItem.Value(
            item = SettingValue(
                label = if (aniListConnected) "AniList Logout" else "AniList Login",
                value = accountState.aniListUsername.orEmpty(),
                description = if (aniListConnected) "Disconnect AniList account" else "Connect to AniList account",
                icon = if (aniListConnected) IconGlyphs.LockOpen else IconGlyphs.Hub
            ) {
                if (aniListConnected) onLogoutRequest(AccountProvider.ANILIST)
                else onConnect(AccountProvider.ANILIST)
            },
            modifier = rowModifier?.invoke(false) ?: focusTracker
        ),
        SettingsCardItem.Value(
            item = progressSetting,
            modifier = rowModifier?.invoke(false) ?: focusTracker
        ),
        SettingsCardItem.Value(
            item = trackingSetting,
            modifier = rowModifier?.invoke(false) ?: focusTracker
        )
    )
    if (showTitle) {
        Column(modifier = modifier) {
            SettingsGroupTitle("Integration")
            SettingsGroupCard(items = items)
        }
    } else {
        SettingsGroupCard(items = items, modifier = modifier)
    }
}

@Composable
internal fun AccountIntegrationDialogs(
    malLoginTypeDialog: Boolean,
    malPasswordDialog: Boolean,
    malPasswordSubmitting: Boolean,
    malPasswordError: String?,
    loginDialog: LoginDialogState?,
    logoutConfirmation: AccountProvider?,
    onDismissMalLoginType: () -> Unit,
    onSelectMalLoginType: (usePassword: Boolean) -> Unit,
    onSubmitMalPassword: (username: String, password: String) -> Unit,
    onDismissMalPassword: () -> Unit,
    onDismissLogin: () -> Unit,
    onDismissLogout: () -> Unit,
    onDisconnect: (AccountProvider) -> Unit
) {
    val tokens = LocalAnimeTvTokens.current
    val uriHandler = LocalUriHandler.current

    if (malLoginTypeDialog) {
        ListOrderDialog(
            title = "MyAnimeList Login Type",
            items = listOf(
                ListOrderItem(
                    id = "qr",
                    title = "QRCode Web Authorization",
                    icon = IconGlyphs.ViewModule
                ),
                ListOrderItem(
                    id = "password",
                    title = "Username + Password",
                    icon = IconGlyphs.Encrypted
                )
            ),
            mode = ListOrderMode.LIST,
            onDismiss = onDismissMalLoginType,
            onSelect = { index, _ -> onSelectMalLoginType(index == 1) }
        )
    }

    if (malPasswordDialog) {
        MalPasswordLoginDialog(
            submitting = malPasswordSubmitting,
            errorMessage = malPasswordError,
            onSubmit = onSubmitMalPassword,
            onDismiss = onDismissMalPassword
        )
    }

    if (malPasswordSubmitting) {
        AboutPopupDialog(
            visible = true,
            loadingText = "Please Wait..",
            onDismiss = {}
        )
    }

    loginDialog?.let { state ->
        val isAniList = state.provider == AccountProvider.ANILIST
        val session = state.session
        when {
            session == null -> {
                AboutPopupDialog(
                    visible = true,
                    loadingText = "Please Wait..",
                    onDismiss = onDismissLogin
                )
            }
            state.authorizing -> {
                AboutPopupDialog(
                    visible = true,
                    loadingText = if (isAniList) "Please finish AniList authorization" else "Please finish MAL authorization",
                    onDismiss = onDismissLogin
                )
            }
            else -> {
                AboutPopupDialog(
                    visible = true,
                    qrContent = {
                        Box(modifier = Modifier.size(tokens.u * 20f), contentAlignment = Alignment.Center) {
                            PlatformQrCode(session.loginUrl)
                        }
                    },
                    caption = if (isAniList) {
                        "Scan QR and login to AniList in your phone"
                    } else {
                        "Scan QR and login to MAL in your phone"
                    },
                    onClick = {
                        runCatching { uriHandler.openUri(session.loginUrl) }
                    },
                    onDismiss = onDismissLogin
                )
            }
        }
    }

    logoutConfirmation?.let { provider ->
        val isMal = provider == AccountProvider.MAL
        ConfirmDialog(
            title = if (isMal) "Logout MAL" else "Logout AniList",
            message = if (isMal) {
                "Are you sure you want to logout MyAnimeList integration?"
            } else {
                "Are you sure you want to logout AniList integration?"
            },
            yesLabel = "YES",
            noLabel = "NO",
            onConfirm = { onDisconnect(provider) },
            onDismiss = onDismissLogout
        )
    }
}

@Composable
private fun MalPasswordLoginDialog(
    submitting: Boolean,
    errorMessage: String?,
    onSubmit: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    val playClickSound = LocalNavigationSound.current
    val shadowsDisabled = LocalPerformanceEffects.current.performanceEffectDisabled(2)
    val keyboardControllerHolder = remember { arrayOfNulls<SoftwareKeyboardController?>(1) }
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val dismissDialog = remember {
        {
            keyboardControllerHolder[0]?.hide()
            currentOnDismiss()
        }
    }

    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val animEnabled = tokens.tim3s > 0
    var visible by remember { mutableStateOf(!animEnabled) }
    if (animEnabled) {
        LaunchedEffect(Unit) { visible = true }
    }
    val animProgress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = if (animEnabled) {
            tween(durationMillis = tokens.tim3s, easing = tokens.easing)
        } else {
            snap()
        }
    )

    val usernameRequester = remember { FocusRequester() }
    val passwordRequester = remember { FocusRequester() }
    val loginRequester = remember { FocusRequester() }
    val cancelRequester = remember { FocusRequester() }
    val fallbackRequester = remember { FocusRequester() }
    var dialogHasFocus by remember { mutableStateOf(false) }
    var fallbackFocused by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = dismissDialog,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val dialogKeyboardController = LocalSoftwareKeyboardController.current
        val isWindowFocused = LocalWindowInfo.current.isWindowFocused
        SideEffect { keyboardControllerHolder[0] = dialogKeyboardController }
        LaunchedEffect(isWindowFocused, submitting, dialogHasFocus) {
            if (isWindowFocused && !submitting && !dialogHasFocus) {
                yield()
                val acquired = runCatching { usernameRequester.requestFocus() }.getOrDefault(false)
                if (!acquired && !dialogHasFocus) {
                    withFrameNanos {}
                    if (!dialogHasFocus &&
                        !runCatching { usernameRequester.requestFocus() }.getOrDefault(false) &&
                        !dialogHasFocus
                    ) {
                        runCatching { fallbackRequester.requestFocus() }
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onFocusChanged { dialogHasFocus = it.hasFocus }
                .background(Color.Black.copy(alpha = 0.7f * animProgress))
                .pointerInput(dismissDialog) { detectTapGestures { dismissDialog() } }
                .onKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown &&
                        (event.key == Key.Back || event.key == Key.Escape)
                    ) {
                        if (!event.isRepeatKeyDown()) {
                            playClickSound()
                            dismissDialog()
                        }
                        true
                    } else false
                },
            contentAlignment = Alignment.Center
        ) {
            Spacer(
                modifier = Modifier
                    .size(0.dp)
                    .focusRequester(fallbackRequester)
                    .onFocusChanged { fallbackFocused = it.isFocused }
                    .focusProperties { canFocus = fallbackFocused || !dialogHasFocus }
                    .focusable()
            )
            val baseWidth = if (tokens.portrait) tokens.vh * 36f else tokens.vw * 40f
            val dialogWidth = baseWidth.coerceAtMost(tokens.screenWidth * 0.90f)
            val dialogRadius = (tokens.u * 2.2f).coerceIn(18.dp, 26.dp)
            val dialogShape = RoundedCornerShape(dialogRadius)
            val cardShape = RoundedCornerShape((tokens.u * 1.6f).coerceIn(14.dp, 20.dp))

            Column(
                modifier = Modifier
                    .width(dialogWidth)
                    .graphicsLayer {
                        val s = 0.8f + 0.2f * animProgress
                        scaleX = s
                        scaleY = s
                        alpha = animProgress
                    }
                    .then(
                        if (!shadowsDisabled) {
                            Modifier.shadow(tokens.u * 0.6f, dialogShape, clip = false)
                        } else Modifier
                    )
                    .clip(dialogShape)
                    .background(ModalWindowBg)
                    .border(1.dp, ModalBorderColor, dialogShape)
                    .pointerInput(Unit) { detectTapGestures {} }
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && (event.key == Key.Back || event.key == Key.Escape)) {
                            if (!event.isRepeatKeyDown()) {
                                playClickSound()
                                dismissDialog()
                            }
                            true
                        } else false
                    }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = tokens.u * 1.6f,
                            end = tokens.u * 1.6f,
                            top = tokens.u * 1.3f,
                            bottom = tokens.u * 0.8f
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "MyAnimeList Login",
                        color = Color.White,
                        fontSize = fsSp(tokens.fs15),
                        lineHeight = fsSp(tokens.fs15) * 1.2f,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        color = Color(0xFFFF7A7A),
                        fontSize = fsSp(tokens.fs12),
                        lineHeight = fsSp(tokens.fs12) * 1.3f,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = tokens.u * 1.4f, end = tokens.u * 1.4f, bottom = tokens.u * 0.8f)
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = tokens.u * 1.0f)
                        .clip(cardShape)
                        .background(ModalCardBg)
                        .padding(tokens.u * 1.0f),
                    verticalArrangement = Arrangement.spacedBy(tokens.u * 0.8f)
                ) {
                    MalInputField(
                        value = username,
                        onValueChange = { username = it },
                        placeholder = "Username",
                        isPassword = false,
                        imeAction = ImeAction.Next,
                        focusRequester = usernameRequester,
                        nextFocusRequester = passwordRequester,
                        prevFocusRequester = null,
                        onImeAction = { runCatching { passwordRequester.requestFocus() } },
                        accentColor = colors.accent1
                    )

                    MalInputField(
                        value = password,
                        onValueChange = { password = it },
                        placeholder = "Password",
                        isPassword = true,
                        imeAction = ImeAction.Done,
                        focusRequester = passwordRequester,
                        nextFocusRequester = loginRequester,
                        prevFocusRequester = usernameRequester,
                        onImeAction = {
                            if (!submitting) onSubmit(username, password)
                        },
                        accentColor = colors.accent1
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = tokens.u * 1.0f, vertical = tokens.u * 1.0f),
                    horizontalArrangement = Arrangement.spacedBy(tokens.u * 0.8f, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MalDialogButton(
                        label = "Login",
                        enabled = !submitting,
                        focusRequester = loginRequester,
                        modifier = Modifier.weight(1f),
                        onClick = { onSubmit(username, password) }
                    )
                    MalDialogButton(
                        label = "Cancel",
                        enabled = !submitting,
                        focusRequester = cancelRequester,
                        modifier = Modifier.weight(1f),
                        onClick = dismissDialog
                    )
                }
            }
        }
    }
}

@Composable
private fun MalInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    isPassword: Boolean,
    imeAction: ImeAction,
    focusRequester: FocusRequester,
    nextFocusRequester: FocusRequester?,
    prevFocusRequester: FocusRequester?,
    onImeAction: () -> Unit,
    accentColor: Color
) {
    val tokens = LocalAnimeTvTokens.current
    val isTouch = tokens.isTouch
    val playClickSound = LocalNavigationSound.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    var editing by remember { mutableStateOf(false) }
    var pendingReturnFocus by remember { mutableStateOf(false) }
    var boxFocused by remember { mutableStateOf(false) }
    var inputFocused by remember { mutableStateOf(false) }
    val ownRequester = remember { FocusRequester() }
    val boxRequester = if (isTouch) ownRequester else focusRequester
    val inputRequester = if (isTouch) focusRequester else ownRequester

    var textFieldValue by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val activeFieldValue = if (textFieldValue.text == value) {
        textFieldValue
    } else {
        TextFieldValue(value, TextRange(value.length))
    }

    LaunchedEffect(editing) {
        if (editing) {
            yield()
            runCatching { inputRequester.requestFocus() }
            keyboardController?.show()
        }
    }

    LaunchedEffect(pendingReturnFocus) {
        if (pendingReturnFocus) {
            yield()
            runCatching { boxRequester.requestFocus() }
            pendingReturnFocus = false
        }
    }

    fun moveFocusTo(target: FocusRequester?, fallback: FocusDirection): Boolean {
        if (target != null && runCatching { target.requestFocus() }.getOrDefault(false)) {
            return true
        }
        return focusManager.moveFocus(fallback)
    }

    fun finishAndSubmit() {
        if (!isTouch) {
            keyboardController?.hide()
            editing = false
        }
        onImeAction()
    }

    val fieldActive = boxFocused || inputFocused
    val shape = RoundedCornerShape((tokens.u * 1.2f).coerceIn(10.dp, 16.dp))
    val borderWidth = if (fieldActive) 1.5.dp else 1.dp
    val borderColor = if (fieldActive) accentColor else ModalBorderColor

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xFF101012))
            .border(borderWidth, borderColor, shape),
        contentAlignment = Alignment.Center
    ) {
        BasicTextField(
            value = activeFieldValue,
            onValueChange = { next ->
                textFieldValue = next
                if (next.text != value) {
                    onValueChange(next.text)
                }
            },
            singleLine = true,
            textStyle = TextStyle(
                color = Color.White,
                fontSize = fsSp(tokens.fs15),
                lineHeight = fsSp(tokens.fs15) * 1.2f,
                textAlign = TextAlign.Center
            ),
            cursorBrush = SolidColor(accentColor),
            visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (isPassword) KeyboardType.Password else KeyboardType.Text,
                imeAction = imeAction
            ),
            keyboardActions = KeyboardActions(
                onNext = { finishAndSubmit() },
                onDone = { finishAndSubmit() }
            ),
            decorationBox = { inner ->
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            color = Color(0xFF7A7A82),
                            fontSize = fsSp(tokens.fs15),
                            lineHeight = fsSp(tokens.fs15) * 1.2f,
                            textAlign = TextAlign.Center
                        )
                    }
                    inner()
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = tokens.u * 1.0f, vertical = tokens.u * 0.85f)
                .focusRequester(inputRequester)
                .focusProperties { canFocus = isTouch || editing || pendingReturnFocus }
                .onFocusChanged { state ->
                    val wasFocused = inputFocused
                    inputFocused = state.hasFocus
                    if (isTouch && state.hasFocus) {
                        keyboardController?.show()
                    } else if (wasFocused && !state.hasFocus) {
                        editing = false
                        if (!isTouch) keyboardController?.hide()
                    }
                }
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.Enter, Key.NumPadEnter -> {
                            playClickSound()
                            finishAndSubmit()
                            true
                        }
                        Key.DirectionCenter -> {
                            playClickSound()
                            keyboardController?.show()
                            true
                        }
                        Key.DirectionDown -> {
                            keyboardController?.hide()
                            editing = false
                            moveFocusTo(nextFocusRequester, FocusDirection.Down)
                            true
                        }
                        Key.DirectionUp -> {
                            keyboardController?.hide()
                            editing = false
                            if (prevFocusRequester != null) {
                                moveFocusTo(prevFocusRequester, FocusDirection.Up)
                            } else if (!isTouch) {
                                pendingReturnFocus = true
                            }
                            true
                        }
                        else -> false
                    }
                }
        )

        // Gate TV IME behind OK/tap while avoiding 1-frame focus escape before inputRequester focuses.
        Box(
            modifier = Modifier
                .matchParentSize()
                .focusRequester(boxRequester)
                .focusProperties { canFocus = !isTouch && (!editing || !inputFocused) }
                .onFocusChanged { boxFocused = it.isFocused }
                .navigationFocusable(enabled = !isTouch && (!editing || !inputFocused))
                .then(
                    if (!isTouch && !editing) {
                        Modifier
                            .onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (event.key) {
                                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                        playClickSound()
                                        editing = true
                                        true
                                    }
                                    Key.DirectionDown -> {
                                        moveFocusTo(nextFocusRequester, FocusDirection.Down)
                                        true
                                    }
                                    Key.DirectionUp -> {
                                        if (prevFocusRequester != null) {
                                            moveFocusTo(prevFocusRequester, FocusDirection.Up)
                                            true
                                        } else {
                                            false
                                        }
                                    }
                                    else -> false
                                }
                            }
                            .pointerInput(Unit) {
                                detectTapGestures {
                                    playClickSound()
                                    editing = true
                                }
                            }
                    } else Modifier
                )
        )
    }
}

@Composable
private fun MalDialogButton(
    label: String,
    enabled: Boolean,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val tokens = LocalAnimeTvTokens.current
    val colors = LocalAnimeTvColors.current
    var focused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()

    val bgColor = when {
        focused -> colors.primary1
        hovered -> colors.primary2
        else -> ModalButtonBg
    }

    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(bgColor)
            .then(
                if (focused) Modifier.border(1.5.dp, colors.accent1, CircleShape)
                else Modifier
            )
            .hoverable(interactionSource = interactionSource, enabled = enabled)
            .onFocusChanged { focused = it.hasFocus }
            .focusRequester(focusRequester)
            .navigationClickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = tokens.u * 1.0f, vertical = tokens.u * 0.75f),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = fsSp(tokens.fs15),
            lineHeight = fsSp(tokens.fs15) * 1.2f,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
