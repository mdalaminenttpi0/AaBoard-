package com.example.ime

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardHide
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.BanglaMode
import com.example.data.KeyboardBackgroundStorage
import com.example.data.KeyboardHideConfig
import com.example.data.KeyboardThemePalette
import com.example.data.WordLanguage
import com.example.engine.BijoyLayoutEngine
import com.example.engine.EmojiSuggestionEngine
import com.example.engine.NumberHiddenKeys
import com.example.engine.StyleCategory
import com.example.engine.TextStyleEngine
import com.example.engine.WordSuggestion
import com.example.ui.theme.BanglaBodyFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class HiddenKeyPopupState(
    val anchorLabel: String,
    val options: List<String>
)

/**
 * Complete themed bilingual English + Bangla (Avro, Bijoy & Bijoy Classic) Jetpack Compose keyboard UI
 * with built-in 100-style Font/Text Style picker drawer, hide-key controls, auto-correct, emoji picker,
 * hidden superscript/fraction number popups, and voice typing.
 */
@Composable
fun BornoKeyboardView(
    uiState: KeyboardUiState,
    voiceState: VoiceTypingState,
    palette: KeyboardThemePalette,
    controller: KeyboardController,
    onVoiceTap: () -> Unit,
    onRequestMicPermissionClick: () -> Unit,
    modifier: Modifier = Modifier,
    applyNavigationInsets: Boolean = false,
    onHideKeyboardClick: (() -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    val keyCorner = palette.cornerRadiusDp.dp
    val performHaptic = {
        if (uiState.settings.hapticEnabled) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
    val activeStyle = remember(uiState.activeTextStyleId) {
        TextStyleEngine.findStyle(uiState.activeTextStyleId)
    }
    val activeKeyFont = activeStyle?.visualFont?.toFontFamily()
    var hiddenPopup by remember { mutableStateOf<HiddenKeyPopupState?>(null) }

    LaunchedEffect(
        uiState.panelMode,
        uiState.activeLanguage,
        uiState.banglaMode,
        uiState.hideConfig.hideLongPressKeys
    ) {
        hiddenPopup = null
    }

    val openHiddenPopup: (String, List<String>) -> Unit = { anchor, options ->
        if (!uiState.hideConfig.hideLongPressKeys && options.isNotEmpty()) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            hiddenPopup = HiddenKeyPopupState(anchor, options)
        }
    }

    val bgConfig = uiState.backgroundConfig
    val bgBitmap by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = bgConfig.imagePath
    ) {
        value = withContext(Dispatchers.IO) {
            KeyboardBackgroundStorage.loadImageBitmap(bgConfig.imagePath)
        }
    }
    val effectivePalette = if (bgBitmap != null) {
        palette.copy(keyBgAlpha = bgConfig.keyBgAlpha.coerceIn(0.30f, 1f))
    } else {
        palette
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.surfaceColor)
            .then(if (applyNavigationInsets) Modifier.navigationBarsPadding() else Modifier)
    ) {
        if (bgBitmap != null) {
            Image(
                bitmap = bgBitmap!!,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(palette.surfaceColor.copy(alpha = bgConfig.overlayAlpha.coerceIn(0f, 0.85f)))
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp)
        ) {
            AnimatedVisibility(visible = voiceState !is VoiceTypingState.Idle) {
                VoiceStatusStrip(
                    voiceState = voiceState,
                    palette = effectivePalette,
                    language = uiState.activeLanguage,
                    onStop = onVoiceTap,
                    onGrantMic = onRequestMicPermissionClick
                )
            }

            if (!uiState.hideConfig.hideSuggestionBar) {
                SuggestionAndEmojiBar(
                    uiState = uiState,
                    voiceState = voiceState,
                    palette = effectivePalette,
                    activeStyleName = activeStyle?.name,
                    onSuggestionClick = {
                        performHaptic()
                        controller.onSuggestionClicked(it)
                    },
                    onSaveWord = {
                        performHaptic()
                        controller.onSaveComposingWord()
                    },
                    onEmojiClick = {
                        performHaptic()
                        controller.onEmojiClicked(it)
                    },
                    onToggleBanglaMode = {
                        performHaptic()
                        controller.toggleBanglaMode()
                    },
                    onOpenStylesPanel = {
                        performHaptic()
                        val next = if (uiState.panelMode == KeyboardPanelMode.STYLES) {
                            KeyboardPanelMode.ALPHA
                        } else {
                            KeyboardPanelMode.STYLES
                        }
                        controller.setPanelMode(next)
                    },
                    onOpenHidePanel = {
                        performHaptic()
                        val next = if (uiState.panelMode == KeyboardPanelMode.HIDE_KEYS) {
                            KeyboardPanelMode.ALPHA
                        } else {
                            KeyboardPanelMode.HIDE_KEYS
                        }
                        controller.setPanelMode(next)
                    },
                    onVoiceTap = {
                        performHaptic()
                        onVoiceTap()
                    },
                    onHideKeyboardClick = onHideKeyboardClick
                )

                Spacer(modifier = Modifier.height(6.dp))
            }

            when (uiState.panelMode) {
                KeyboardPanelMode.HIDE_KEYS -> {
                    HideKeysDrawerPanel(
                        hideConfig = uiState.hideConfig,
                        palette = effectivePalette,
                        onUpdateHideConfig = { transform ->
                            performHaptic()
                            controller.updateHideConfig(transform)
                        },
                        onResetHideConfig = {
                            performHaptic()
                            controller.resetHideConfig()
                        },
                        onBackToAlpha = {
                            performHaptic()
                            controller.setPanelMode(KeyboardPanelMode.ALPHA)
                        }
                    )
                }

                KeyboardPanelMode.STYLES -> {
                    StylesDrawerPanel(
                        activeStyleId = uiState.activeTextStyleId,
                        initialCategory = if (uiState.activeLanguage == WordLanguage.BN) {
                            StyleCategory.BANGLA
                        } else {
                            StyleCategory.ENGLISH
                        },
                        palette = effectivePalette,
                        onSelectStyle = { styleId ->
                            performHaptic()
                            controller.setActiveTextStyle(styleId)
                            controller.setPanelMode(KeyboardPanelMode.ALPHA)
                        },
                        onBackToAlpha = {
                            performHaptic()
                            controller.setPanelMode(KeyboardPanelMode.ALPHA)
                        }
                    )
                }

                KeyboardPanelMode.EMOJI -> {
                    EmojiDrawerPanel(
                        palette = effectivePalette,
                        onEmojiSelected = {
                            performHaptic()
                            controller.onEmojiClicked(it)
                        },
                        onBackToAlpha = {
                            performHaptic()
                            controller.setPanelMode(KeyboardPanelMode.ALPHA)
                        },
                        onBackspace = {
                            performHaptic()
                            controller.onBackspace()
                        }
                    )
                }

                KeyboardPanelMode.SYMBOLS -> {
                    SymbolsKeyboardPanel(
                        palette = effectivePalette,
                        keyCorner = keyCorner,
                        isBangla = uiState.activeLanguage == WordLanguage.BN,
                        hideConfig = uiState.hideConfig,
                        onSymbolTap = {
                            performHaptic()
                            controller.onSymbolTap(it)
                        },
                        onShowHiddenOptions = openHiddenPopup,
                        onBackspace = {
                            performHaptic()
                            controller.onBackspace()
                        },
                        onSpace = {
                            performHaptic()
                            controller.onSpace()
                        },
                        onEnter = {
                            performHaptic()
                            controller.onEnter()
                        },
                        onSwitchToAlpha = {
                            performHaptic()
                            controller.setPanelMode(KeyboardPanelMode.ALPHA)
                        },
                        onHideKeyboardClick = onHideKeyboardClick
                    )
                }

                KeyboardPanelMode.ALPHA -> {
                    AlphaKeyboardPanel(
                        uiState = uiState,
                        palette = effectivePalette,
                        keyCorner = keyCorner,
                        overrideKeyFont = activeKeyFont,
                        onCharTap = {
                            performHaptic()
                            controller.onKeyChar(it)
                        },
                        onBijoyTap = {
                            performHaptic()
                            controller.onBijoyGlyph(it)
                        },
                        onHiddenSymbolTap = { sym ->
                            performHaptic()
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            controller.onSymbolTap(sym)
                        },
                        onSymbolTap = { sym ->
                            performHaptic()
                            controller.onSymbolTap(sym)
                        },
                        onShowHiddenOptions = openHiddenPopup,
                        onShiftTap = {
                            performHaptic()
                            controller.toggleShift()
                        },
                        onBackspace = {
                            performHaptic()
                            controller.onBackspace()
                        },
                        onSymbolsTap = {
                            performHaptic()
                            controller.setPanelMode(KeyboardPanelMode.SYMBOLS)
                        },
                        onEmojiPanelTap = {
                            performHaptic()
                            controller.setPanelMode(KeyboardPanelMode.EMOJI)
                        },
                        onLanguageTap = {
                            performHaptic()
                            controller.toggleLanguage()
                        },
                        onSpaceTap = {
                            performHaptic()
                            controller.onSpace()
                        },
                        onEnterTap = {
                            performHaptic()
                            controller.onEnter()
                        },
                        onHideKeyboardClick = onHideKeyboardClick
                    )
                }
            }
        }

        if (hiddenPopup != null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(Color.Black.copy(alpha = 0.28f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        hiddenPopup = null
                    }
            )
        }

        AnimatedVisibility(
            visible = hiddenPopup != null,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            hiddenPopup?.let { popup ->
                HiddenKeyPopupCard(
                    anchorLabel = popup.anchorLabel,
                    options = popup.options,
                    palette = palette,
                    onSelect = { sym ->
                        performHaptic()
                        controller.onSymbolTap(sym)
                        hiddenPopup = null
                    },
                    onDismiss = { hiddenPopup = null }
                )
            }
        }
    }
}

@Composable
private fun HiddenKeyPopupCard(
    anchorLabel: String,
    options: List<String>,
    palette: KeyboardThemePalette,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.surfaceColor,
        shadowElevation = 10.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, palette.primaryColor.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
            .testTag("hidden_key_popup")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Key \"$anchorLabel\" hidden symbols",
                    color = palette.keyTextColor.copy(alpha = 0.8f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = BanglaBodyFontFamily
                )
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(palette.specialKeyBgColor)
                        .clickable { onDismiss() }
                        .testTag("hidden_key_popup_close"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close hidden symbols",
                        tint = palette.keyTextColor,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            options.chunked(6).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    rowItems.forEach { sym ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.keyBgColor)
                                .border(
                                    1.dp,
                                    palette.primaryColor.copy(alpha = 0.25f),
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable { onSelect(sym) }
                                .testTag("hidden_option_$sym"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = sym,
                                color = palette.keyTextColor,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = BanglaBodyFontFamily
                            )
                        }
                    }
                    repeat(6 - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun HideKeysDrawerPanel(
    hideConfig: KeyboardHideConfig,
    palette: KeyboardThemePalette,
    onUpdateHideConfig: ((KeyboardHideConfig) -> KeyboardHideConfig) -> Unit,
    onResetHideConfig: () -> Unit,
    onBackToAlpha: () -> Unit
) {
    val toggleItems: List<Triple<String, Boolean, (Boolean) -> KeyboardHideConfig>> = listOf(
        Triple("Hide Quick Emoji Bar", hideConfig.hideQuickEmojiBar) { v -> hideConfig.copy(hideQuickEmojiBar = v) },
        Triple("Hide Close Keyboard Key", hideConfig.hideKeyboardDismissKey) { v -> hideConfig.copy(hideKeyboardDismissKey = v) },
        Triple("Hide Voice Mic Key", hideConfig.hideVoiceKey) { v -> hideConfig.copy(hideVoiceKey = v) },
        Triple("Hide Emoji Picker Key", hideConfig.hideEmojiKey) { v -> hideConfig.copy(hideEmojiKey = v) },
        Triple("Hide Font Styles (Aa) Key", hideConfig.hideStylesKey) { v -> hideConfig.copy(hideStylesKey = v) },
        Triple("Hide Language (🌐) Key", hideConfig.hideLanguageKey) { v -> hideConfig.copy(hideLanguageKey = v) },
        Triple("Hide Bangla Mode Key", hideConfig.hideBanglaModeKey) { v -> hideConfig.copy(hideBanglaModeKey = v) },
        Triple("Hide Period (। / .) Key", hideConfig.hidePeriodKey) { v -> hideConfig.copy(hidePeriodKey = v) },
        Triple("Hide Number / Extra Row", hideConfig.hideNumberRow) { v -> hideConfig.copy(hideNumberRow = v) },
        Triple("Hide Keycap Hints", hideConfig.hideKeyHints) { v -> hideConfig.copy(hideKeyHints = v) },
        Triple("Disable Long-Press Keys", hideConfig.hideLongPressKeys) { v -> hideConfig.copy(hideLongPressKeys = v) },
        Triple("Hide Suggestion Bar", hideConfig.hideSuggestionBar) { v -> hideConfig.copy(hideSuggestionBar = v) }
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SpecialTextKey(
                label = "ABC",
                palette = palette,
                corner = 8.dp,
                modifier = Modifier.width(56.dp),
                onClick = onBackToAlpha
            )
            Text(
                text = "Hide / Show Keys",
                color = palette.keyTextColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.specialKeyBgColor)
                    .clickable { onResetHideConfig() }
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.RestartAlt,
                        contentDescription = "Reset hide keys",
                        tint = palette.accentColor,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Reset",
                        color = palette.keyTextColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .height(172.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            items(toggleItems) { (title, isHidden, updater) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.keyBgColor)
                        .clickable { onUpdateHideConfig { updater(!isHidden) } }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (isHidden) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = null,
                            tint = if (isHidden) palette.primaryColor else palette.keyTextColor.copy(alpha = 0.65f),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = title,
                            color = palette.keyTextColor,
                            fontSize = 13.sp,
                            fontFamily = BanglaBodyFontFamily
                        )
                    }
                    Switch(
                        checked = isHidden,
                        onCheckedChange = { checked -> onUpdateHideConfig { updater(checked) } }
                    )
                }
            }
        }
    }
}

@Composable
private fun StylesDrawerPanel(
    activeStyleId: String,
    initialCategory: StyleCategory,
    palette: KeyboardThemePalette,
    onSelectStyle: (String) -> Unit,
    onBackToAlpha: () -> Unit
) {
    var selectedCategory by remember(initialCategory) { mutableStateOf(initialCategory) }
    val styles = remember(selectedCategory) { TextStyleEngine.stylesForCategory(selectedCategory) }
    val sampleText = if (selectedCategory == StyleCategory.BANGLA) "বাংলা ফন্ট" else "AaBoard"

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SpecialTextKey(
                label = "ABC",
                palette = palette,
                corner = 8.dp,
                modifier = Modifier.width(52.dp),
                onClick = onBackToAlpha
            )

            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val normalSelected = activeStyleId == TextStyleEngine.NORMAL_STYLE_ID
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (normalSelected) palette.accentColor else palette.specialKeyBgColor)
                        .clickable { onSelectStyle(TextStyleEngine.NORMAL_STYLE_ID) }
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = "Normal",
                        color = if (normalSelected) Color.White else palette.keyTextColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                StyleCategory.entries.forEach { category ->
                    val selected = selectedCategory == category
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) palette.primaryColor else palette.specialKeyBgColor)
                            .clickable { selectedCategory = category }
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = category.label,
                            color = if (selected) Color.White else palette.keyTextColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = BanglaBodyFontFamily
                        )
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .height(172.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(styles, key = { it.id }) { item ->
                val isSelected = item.id == activeStyleId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (isSelected) palette.primaryColor.copy(alpha = 0.28f)
                            else palette.keyBgColor
                        )
                        .border(
                            width = if (isSelected) 1.5.dp else 0.dp,
                            color = if (isSelected) palette.primaryColor else Color.Transparent,
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable { onSelectStyle(item.id) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.apply(sampleText),
                            color = palette.keyTextColor,
                            fontSize = 15.sp,
                            fontFamily = item.visualFont.toFontFamily(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = item.name,
                            color = palette.keyTextColor.copy(alpha = 0.65f),
                            fontSize = 10.sp,
                            fontFamily = BanglaBodyFontFamily
                        )
                    }
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Selected style",
                            tint = palette.accentColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceStatusStrip(
    voiceState: VoiceTypingState,
    palette: KeyboardThemePalette,
    language: WordLanguage,
    onStop: () -> Unit,
    onGrantMic: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(palette.primaryColor.copy(alpha = 0.16f))
            .border(1.dp, palette.primaryColor.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        when (voiceState) {
            is VoiceTypingState.Listening -> {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(palette.accentColor)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = voiceState.partialText.ifBlank {
                            if (language == WordLanguage.BN) "শুনছি… বাংলায় বলুন" else "Listening… Speak now"
                        },
                        color = palette.keyTextColor,
                        fontSize = 13.sp,
                        fontFamily = BanglaBodyFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onStop, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Default.Stop,
                        contentDescription = "Stop voice typing",
                        tint = palette.primaryColor
                    )
                }
            }

            VoiceTypingState.PermissionRequired -> {
                Text(
                    text = "Mic permission required for voice typing",
                    color = palette.keyTextColor,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.primaryColor)
                        .clickable { onGrantMic() }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "Allow",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            is VoiceTypingState.Error -> {
                Text(
                    text = voiceState.message,
                    color = palette.keyTextColor.copy(alpha = 0.9f),
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Dismiss",
                    color = palette.primaryColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clickable { onStop() }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }

            VoiceTypingState.Idle -> {}
        }
    }
}

@Composable
private fun SuggestionAndEmojiBar(
    uiState: KeyboardUiState,
    voiceState: VoiceTypingState,
    palette: KeyboardThemePalette,
    activeStyleName: String?,
    onSuggestionClick: (WordSuggestion) -> Unit,
    onSaveWord: () -> Unit,
    onEmojiClick: (String) -> Unit,
    onToggleBanglaMode: () -> Unit,
    onOpenStylesPanel: () -> Unit,
    onOpenHidePanel: () -> Unit,
    onVoiceTap: () -> Unit,
    onHideKeyboardClick: (() -> Unit)?
) {
    val hideCfg = uiState.hideConfig
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!hideCfg.hideBanglaModeKey) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (uiState.activeLanguage == WordLanguage.BN) palette.primaryColor
                            else palette.specialKeyBgColor
                        )
                        .clickable { onToggleBanglaMode() }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                        .testTag("ime_bangla_mode_chip")
                ) {
                    Text(
                        text = when (uiState.banglaMode) {
                            BanglaMode.AVRO -> "AVRO"
                            BanglaMode.BIJOY -> "বিজয়"
                            BanglaMode.BIJOY_CLASSIC -> "বিজয় Classic"
                        },
                        color = if (uiState.activeLanguage == WordLanguage.BN) Color.White else palette.keyTextColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = BanglaBodyFontFamily,
                        maxLines = 1
                    )
                }

                Spacer(modifier = Modifier.width(5.dp))
            }

            if (!hideCfg.hideStylesKey) {
                // Font / Text Style quick button
                val styleActive = activeStyleName != null || uiState.panelMode == KeyboardPanelMode.STYLES
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (styleActive) palette.accentColor else palette.specialKeyBgColor)
                        .clickable { onOpenStylesPanel() }
                        .padding(horizontal = 7.dp, vertical = 6.dp)
                        .testTag("ime_styles_button")
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = "Text and font styles",
                            tint = if (styleActive) Color.White else palette.keyTextColor,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = activeStyleName?.take(7) ?: "Aa",
                            color = if (styleActive) Color.White else palette.keyTextColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = BanglaBodyFontFamily,
                            maxLines = 1
                        )
                    }
                }

                Spacer(modifier = Modifier.width(5.dp))
            }

            // Quick Hide-Keys Drawer toggle
            val hideActive = uiState.panelMode == KeyboardPanelMode.HIDE_KEYS
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (hideActive) palette.primaryColor else palette.specialKeyBgColor)
                    .clickable { onOpenHidePanel() }
                    .testTag("ime_hide_keys_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.VisibilityOff,
                    contentDescription = "Hide or show keyboard keys",
                    tint = if (hideActive) Color.White else palette.keyTextColor,
                    modifier = Modifier.size(16.dp)
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (uiState.composingDisplay.length >= 2) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.accentColor.copy(alpha = 0.18f))
                            .clickable { onSaveWord() }
                            .padding(horizontal = 7.dp, vertical = 5.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "Save word",
                                tint = palette.accentColor,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(Modifier.width(2.dp))
                            Text(
                                text = uiState.composingDisplay,
                                color = palette.keyTextColor,
                                fontSize = 12.sp,
                                fontFamily = BanglaBodyFontFamily,
                                maxLines = 1
                            )
                        }
                    }
                }

                uiState.wordSuggestions.forEach { suggestion ->
                    val highlight = suggestion.isAutoCorrect
                    val previewText = TextStyleEngine.applyStyle(suggestion.text, uiState.activeTextStyleId)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (highlight) palette.primaryColor.copy(alpha = 0.22f)
                                else palette.keyBgColor.copy(alpha = 0.7f)
                            )
                            .clickable { onSuggestionClick(suggestion) }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (suggestion.isFromCloud) {
                                Icon(
                                    imageVector = Icons.Default.CloudDone,
                                    contentDescription = "Dictionary word",
                                    tint = palette.accentColor,
                                    modifier = Modifier
                                        .size(12.dp)
                                        .padding(end = 3.dp)
                                )
                                Spacer(Modifier.width(3.dp))
                            }
                            Text(
                                text = previewText,
                                color = palette.keyTextColor,
                                fontSize = 14.sp,
                                fontWeight = if (highlight) FontWeight.Bold else FontWeight.Medium,
                                fontFamily = BanglaBodyFontFamily,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            if (uiState.settings.voiceTypingEnabled && !hideCfg.hideVoiceKey) {
                val isListening = voiceState is VoiceTypingState.Listening
                Box(
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (isListening) palette.primaryColor else palette.specialKeyBgColor)
                        .clickable { onVoiceTap() }
                        .testTag("ime_voice_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isListening) Icons.Default.Stop else Icons.Default.Mic,
                        contentDescription = "Voice typing",
                        tint = if (isListening) Color.White else palette.keyTextColor,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            if (!hideCfg.hideKeyboardDismissKey && onHideKeyboardClick != null) {
                Box(
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .size(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.specialKeyBgColor)
                        .clickable { onHideKeyboardClick() }
                        .testTag("ime_dismiss_keyboard_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardHide,
                        contentDescription = "Hide keyboard",
                        tint = palette.keyTextColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        if (uiState.settings.emojiSuggestionsEnabled &&
            !hideCfg.hideQuickEmojiBar &&
            uiState.emojiSuggestions.isNotEmpty()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 3.dp, start = 2.dp, end = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Emoji",
                    color = palette.keyTextColor.copy(alpha = 0.5f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium
                )
                uiState.emojiSuggestions.forEach { emoji ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.keyBgColor.copy(alpha = 0.65f))
                            .clickable { onEmojiClick(emoji) }
                            .padding(horizontal = 10.dp, vertical = 3.dp)
                    ) {
                        Text(text = emoji, fontSize = 17.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun AlphaKeyboardPanel(
    uiState: KeyboardUiState,
    palette: KeyboardThemePalette,
    keyCorner: Dp,
    overrideKeyFont: FontFamily?,
    onCharTap: (Char) -> Unit,
    onBijoyTap: (String) -> Unit,
    onHiddenSymbolTap: (String) -> Unit,
    onSymbolTap: (String) -> Unit,
    onShowHiddenOptions: (anchorLabel: String, options: List<String>) -> Unit,
    onShiftTap: () -> Unit,
    onBackspace: () -> Unit,
    onSymbolsTap: () -> Unit,
    onEmojiPanelTap: () -> Unit,
    onLanguageTap: () -> Unit,
    onSpaceTap: () -> Unit,
    onEnterTap: () -> Unit,
    onHideKeyboardClick: (() -> Unit)?
) {
    val hideCfg = uiState.hideConfig
    val shifted = uiState.shiftState != ShiftState.OFF
    val isBijoyClassic = uiState.activeLanguage == WordLanguage.BN && uiState.banglaMode == BanglaMode.BIJOY_CLASSIC
    val isBijoyAny = uiState.activeLanguage == WordLanguage.BN &&
        (uiState.banglaMode == BanglaMode.BIJOY || isBijoyClassic)
    val isAvro = uiState.activeLanguage == WordLanguage.BN && uiState.banglaMode == BanglaMode.AVRO

    val hiddenSecondaryEn = remember {
        mapOf(
            'q' to "1", 'w' to "2", 'e' to "3", 'r' to "4", 't' to "5",
            'y' to "6", 'u' to "7", 'i' to "8", 'o' to "9", 'p' to "0",
            'a' to "@", 's' to "#", 'd' to "$", 'f' to "%", 'g' to "&",
            'h' to "-", 'j' to "+", 'k' to "(", 'l' to ")",
            'z' to "*", 'x' to "\"", 'c' to "'", 'v' to ":", 'b' to ";",
            'n' to "!", 'm' to "?"
        )
    }
    val hiddenSecondaryBn = remember {
        mapOf(
            'q' to "১", 'w' to "২", 'e' to "৩", 'r' to "৪", 't' to "৫",
            'y' to "৬", 'u' to "৭", 'i' to "৮", 'o' to "৯", 'p' to "০",
            'a' to "ৎ", 's' to "ঃ", 'd' to "ঁ", 'f' to "৳"
        )
    }

    val avroHintMap = remember {
        mapOf(
            'q' to "ক", 'w' to "ও", 'e' to "এ", 'r' to "র", 't' to "ত",
            'y' to "য়", 'u' to "উ", 'i' to "ই", 'o' to "অ", 'p' to "প",
            'a' to "আ", 's' to "স", 'd' to "দ", 'f' to "ফ", 'g' to "গ",
            'h' to "হ", 'j' to "জ", 'k' to "ক", 'l' to "ল",
            'z' to "য", 'x' to "ক্স", 'c' to "চ", 'v' to "ভ", 'b' to "ব",
            'n' to "ন", 'm' to "ম"
        )
    }
    val avroShiftHintMap = remember {
        mapOf(
            't' to "ট", 'd' to "ড", 'n' to "ণ", 's' to "শ", 'r' to "ড়",
            'o' to "ও", 'i' to "ঈ", 'u' to "ঊ", 'z' to "্য"
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (!hideCfg.hideNumberRow) {
            if (isBijoyClassic) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("bijoy_classic_extra_row"),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    BijoyLayoutEngine.classicExtraRow.forEach { glyph ->
                        val numVariants = NumberHiddenKeys.variantsForNumberKey(glyph)
                        val hint = if (!hideCfg.hideKeyHints) NumberHiddenKeys.hintForNumberKey(glyph) else null
                        KeyButton(
                            label = glyph,
                            subLabel = hint,
                            palette = palette,
                            corner = keyCorner,
                            keyHeight = 34.dp,
                            fontSizeSp = 13,
                            modifier = Modifier.weight(1f),
                            overrideFont = overrideKeyFont ?: BanglaBodyFontFamily,
                            onLongClick = if (!hideCfg.hideLongPressKeys && numVariants.isNotEmpty()) {
                                { onShowHiddenOptions(glyph, numVariants) }
                            } else null,
                            onClick = { onBijoyTap(glyph) }
                        )
                    }
                }
            } else {
                val numberKeys = if (uiState.activeLanguage == WordLanguage.BN) {
                    listOf("১", "২", "৩", "৪", "৫", "৬", "৭", "৮", "৯", "০")
                } else {
                    listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("alpha_number_row"),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    numberKeys.forEach { digit ->
                        val variants = NumberHiddenKeys.variantsForNumberKey(digit)
                        val hint = if (!hideCfg.hideKeyHints) NumberHiddenKeys.hintForNumberKey(digit) else null
                        KeyButton(
                            label = digit,
                            subLabel = hint,
                            palette = palette,
                            corner = keyCorner,
                            keyHeight = 34.dp,
                            fontSizeSp = 14,
                            overrideFont = overrideKeyFont ?: if (uiState.activeLanguage == WordLanguage.BN) BanglaBodyFontFamily else null,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("num_key_$digit"),
                            onLongClick = if (!hideCfg.hideLongPressKeys && variants.isNotEmpty()) {
                                { onShowHiddenOptions(digit, variants) }
                            } else null,
                            onClick = { onSymbolTap(digit) }
                        )
                    }
                }
            }
        }

        if (isBijoyAny) {
            val row1 = if (shifted) BijoyLayoutEngine.row1Shift else BijoyLayoutEngine.row1Normal
            val row2 = if (shifted) BijoyLayoutEngine.row2Shift else BijoyLayoutEngine.row2Normal
            val row3 = if (shifted) BijoyLayoutEngine.row3Shift else BijoyLayoutEngine.row3Normal
            val bijoyRow1Nums = listOf("১", "২", "৩", "৪", "৫", "৬", "৭", "৮", "৯", "০")

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                row1.forEachIndexed { idx, glyph ->
                    val hiddenDigit = bijoyRow1Nums.getOrNull(idx)
                    val row1Options = NumberHiddenKeys.bijoyRow1HiddenOptions(idx)
                    KeyButton(
                        label = glyph,
                        subLabel = if (!hideCfg.hideKeyHints) hiddenDigit else null,
                        palette = palette,
                        corner = keyCorner,
                        modifier = Modifier.weight(1f),
                        overrideFont = overrideKeyFont ?: BanglaBodyFontFamily,
                        onLongClick = if (!hideCfg.hideLongPressKeys && row1Options.isNotEmpty()) {
                            { onShowHiddenOptions(glyph, row1Options) }
                        } else null,
                        onClick = { onBijoyTap(glyph) }
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                row2.forEachIndexed { idx, glyph ->
                    val hiddenSign = when (idx) {
                        0 -> "ৎ"
                        1 -> "ঃ"
                        2 -> "ঁ"
                        3 -> "৳"
                        else -> null
                    }
                    KeyButton(
                        label = glyph,
                        subLabel = if (!hideCfg.hideKeyHints) hiddenSign else null,
                        palette = palette,
                        corner = keyCorner,
                        modifier = Modifier.weight(1f),
                        overrideFont = overrideKeyFont ?: BanglaBodyFontFamily,
                        onLongClick = if (!hideCfg.hideLongPressKeys && hiddenSign != null) {
                            { onBijoyTap(hiddenSign) }
                        } else null,
                        onClick = { onBijoyTap(glyph) }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SpecialIconKey(
                    icon = Icons.Default.KeyboardArrowUp,
                    contentDescription = "Shift",
                    palette = palette,
                    corner = keyCorner,
                    isActive = shifted,
                    modifier = Modifier.weight(1.4f),
                    onClick = onShiftTap
                )
                row3.forEach { glyph ->
                    KeyButton(
                        label = glyph,
                        palette = palette,
                        corner = keyCorner,
                        modifier = Modifier.weight(1f),
                        overrideFont = overrideKeyFont ?: BanglaBodyFontFamily,
                        onClick = { onBijoyTap(glyph) }
                    )
                }
                SpecialIconKey(
                    icon = Icons.AutoMirrored.Filled.Backspace,
                    contentDescription = "Backspace",
                    palette = palette,
                    corner = keyCorner,
                    isActive = false,
                    modifier = Modifier.weight(1.4f),
                    onClick = onBackspace
                )
            }
        } else {
            val r1 = listOf('q', 'w', 'e', 'r', 't', 'y', 'u', 'i', 'o', 'p')
            val r2 = listOf('a', 's', 'd', 'f', 'g', 'h', 'j', 'k', 'l')
            val r3 = listOf('z', 'x', 'c', 'v', 'b', 'n', 'm')

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                r1.forEach { ch ->
                    val rawLabel = if (shifted) ch.uppercaseChar().toString() else ch.toString()
                    val styledLabel = TextStyleEngine.findStyle(uiState.activeTextStyleId)
                        ?.takeIf { !it.isWordWrapper && uiState.activeLanguage == WordLanguage.EN }
                        ?.apply(rawLabel) ?: rawLabel
                    val hiddenChar = if (isAvro) hiddenSecondaryBn[ch] else hiddenSecondaryEn[ch]
                    val qwertyHiddenList = NumberHiddenKeys.qwertyHiddenOptions(ch, useBanglaDigit = isAvro)
                    val hint = when {
                        hideCfg.hideKeyHints -> null
                        isAvro -> if (shifted) avroShiftHintMap[ch] ?: avroHintMap[ch] else avroHintMap[ch]
                        else -> hiddenChar
                    }
                    KeyButton(
                        label = styledLabel,
                        subLabel = hint,
                        palette = palette,
                        corner = keyCorner,
                        overrideFont = overrideKeyFont,
                        modifier = Modifier.weight(1f),
                        onLongClick = if (!hideCfg.hideLongPressKeys && qwertyHiddenList.isNotEmpty()) {
                            { onShowHiddenOptions(rawLabel, qwertyHiddenList) }
                        } else null,
                        onClick = { onCharTap(ch) }
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                r2.forEach { ch ->
                    val rawLabel = if (shifted) ch.uppercaseChar().toString() else ch.toString()
                    val styledLabel = TextStyleEngine.findStyle(uiState.activeTextStyleId)
                        ?.takeIf { !it.isWordWrapper && uiState.activeLanguage == WordLanguage.EN }
                        ?.apply(rawLabel) ?: rawLabel
                    val hiddenChar = if (isAvro) hiddenSecondaryBn[ch] ?: hiddenSecondaryEn[ch] else hiddenSecondaryEn[ch]
                    val hint = when {
                        hideCfg.hideKeyHints -> null
                        isAvro -> if (shifted) avroShiftHintMap[ch] ?: avroHintMap[ch] else avroHintMap[ch]
                        else -> hiddenChar
                    }
                    KeyButton(
                        label = styledLabel,
                        subLabel = hint,
                        palette = palette,
                        corner = keyCorner,
                        overrideFont = overrideKeyFont,
                        modifier = Modifier.weight(1f),
                        onLongClick = if (!hideCfg.hideLongPressKeys && hiddenChar != null) {
                            { onHiddenSymbolTap(hiddenChar) }
                        } else null,
                        onClick = { onCharTap(ch) }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SpecialIconKey(
                    icon = Icons.Default.KeyboardArrowUp,
                    contentDescription = "Shift",
                    palette = palette,
                    corner = keyCorner,
                    isActive = shifted,
                    modifier = Modifier.weight(1.45f),
                    onClick = onShiftTap
                )
                r3.forEach { ch ->
                    val rawLabel = if (shifted) ch.uppercaseChar().toString() else ch.toString()
                    val styledLabel = TextStyleEngine.findStyle(uiState.activeTextStyleId)
                        ?.takeIf { !it.isWordWrapper && uiState.activeLanguage == WordLanguage.EN }
                        ?.apply(rawLabel) ?: rawLabel
                    val hiddenChar = hiddenSecondaryEn[ch]
                    val hint = when {
                        hideCfg.hideKeyHints -> null
                        isAvro -> if (shifted) avroShiftHintMap[ch] ?: avroHintMap[ch] else avroHintMap[ch]
                        else -> hiddenChar
                    }
                    KeyButton(
                        label = styledLabel,
                        subLabel = hint,
                        palette = palette,
                        corner = keyCorner,
                        overrideFont = overrideKeyFont,
                        modifier = Modifier.weight(1f),
                        onLongClick = if (!hideCfg.hideLongPressKeys && hiddenChar != null) {
                            { onHiddenSymbolTap(hiddenChar) }
                        } else null,
                        onClick = { onCharTap(ch) }
                    )
                }
                SpecialIconKey(
                    icon = Icons.AutoMirrored.Filled.Backspace,
                    contentDescription = "Backspace",
                    palette = palette,
                    corner = keyCorner,
                    isActive = false,
                    modifier = Modifier.weight(1.45f),
                    onClick = onBackspace
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            SpecialTextKey(
                label = "?123",
                palette = palette,
                corner = keyCorner,
                modifier = Modifier.weight(1.3f),
                onClick = onSymbolsTap
            )
            if (!hideCfg.hideEmojiKey) {
                SpecialIconKey(
                    icon = Icons.Default.EmojiEmotions,
                    contentDescription = "Emoji picker",
                    palette = palette,
                    corner = keyCorner,
                    isActive = false,
                    modifier = Modifier.weight(1.0f),
                    onClick = onEmojiPanelTap
                )
            }
            if (!hideCfg.hideLanguageKey) {
                SpecialIconKey(
                    icon = Icons.Default.Language,
                    contentDescription = "Switch English and Bangla",
                    palette = palette,
                    corner = keyCorner,
                    isActive = uiState.activeLanguage == WordLanguage.BN,
                    modifier = Modifier.weight(1.0f),
                    onClick = onLanguageTap
                )
            }
            KeyButton(
                label = when {
                    uiState.activeLanguage == WordLanguage.EN -> "English"
                    uiState.banglaMode == BanglaMode.AVRO -> "বাংলা • Avro"
                    uiState.banglaMode == BanglaMode.BIJOY -> "বাংলা • বিজয়"
                    else -> "বাংলা • বিজয় Classic"
                },
                palette = palette,
                corner = keyCorner,
                overrideFont = overrideKeyFont ?: if (uiState.activeLanguage == WordLanguage.BN) BanglaBodyFontFamily else null,
                fontSizeSp = 12,
                modifier = Modifier
                    .weight(3.8f)
                    .testTag("ime_space_key"),
                onClick = onSpaceTap
            )
            if (!hideCfg.hidePeriodKey) {
                KeyButton(
                    label = if (uiState.activeLanguage == WordLanguage.BN) "।" else ".",
                    palette = palette,
                    corner = keyCorner,
                    overrideFont = BanglaBodyFontFamily,
                    modifier = Modifier.weight(0.9f),
                    onClick = {
                        if (isBijoyAny) onBijoyTap("।") else onCharTap('.')
                    }
                )
            }
            if (hideCfg.hideSuggestionBar && !hideCfg.hideKeyboardDismissKey && onHideKeyboardClick != null) {
                SpecialIconKey(
                    icon = Icons.Default.KeyboardHide,
                    contentDescription = "Hide keyboard",
                    palette = palette,
                    corner = keyCorner,
                    isActive = false,
                    modifier = Modifier.weight(1.0f),
                    onClick = onHideKeyboardClick
                )
            }
            SpecialIconKey(
                icon = Icons.AutoMirrored.Filled.KeyboardReturn,
                contentDescription = "Enter",
                palette = palette,
                corner = keyCorner,
                isActive = true,
                modifier = Modifier.weight(1.5f),
                onClick = onEnterTap
            )
        }
    }
}

@Composable
private fun SymbolsKeyboardPanel(
    palette: KeyboardThemePalette,
    keyCorner: Dp,
    isBangla: Boolean,
    hideConfig: KeyboardHideConfig,
    onSymbolTap: (String) -> Unit,
    onShowHiddenOptions: (anchorLabel: String, options: List<String>) -> Unit,
    onBackspace: () -> Unit,
    onSpace: () -> Unit,
    onEnter: () -> Unit,
    onSwitchToAlpha: () -> Unit,
    onHideKeyboardClick: (() -> Unit)? = null
) {
    val digits = if (isBangla) {
        listOf("১", "২", "৩", "৪", "৫", "৬", "৭", "৮", "৯", "০")
    } else {
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
    }
    val sym1 = listOf("@", "#", "৳", "$", "%", "&", "-", "+", "(", ")")
    val sym2 = listOf("*", "\"", "'", ":", ";", "!", "?", "/", "_")

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            digits.forEach { d ->
                val variants = NumberHiddenKeys.variantsForNumberKey(d)
                val hint = if (!hideConfig.hideKeyHints) NumberHiddenKeys.hintForNumberKey(d) else null
                KeyButton(
                    label = d,
                    subLabel = hint,
                    palette = palette,
                    corner = keyCorner,
                    overrideFont = if (isBangla) BanglaBodyFontFamily else null,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sym_num_key_$d"),
                    onLongClick = if (!hideConfig.hideLongPressKeys && variants.isNotEmpty()) {
                        { onShowHiddenOptions(d, variants) }
                    } else null,
                    onClick = { onSymbolTap(d) }
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            sym1.forEach { s ->
                KeyButton(
                    label = s,
                    palette = palette,
                    corner = keyCorner,
                    modifier = Modifier.weight(1f),
                    onClick = { onSymbolTap(s) }
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            sym2.forEach { s ->
                KeyButton(
                    label = s,
                    palette = palette,
                    corner = keyCorner,
                    modifier = Modifier.weight(1f),
                    onClick = { onSymbolTap(s) }
                )
            }
            SpecialIconKey(
                icon = Icons.AutoMirrored.Filled.Backspace,
                contentDescription = "Backspace",
                palette = palette,
                corner = keyCorner,
                isActive = false,
                modifier = Modifier.weight(1.4f),
                onClick = onBackspace
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            SpecialTextKey(
                label = if (isBangla) "অবক" else "ABC",
                palette = palette,
                corner = keyCorner,
                modifier = Modifier.weight(1.6f),
                onClick = onSwitchToAlpha
            )
            KeyButton(
                label = ",",
                palette = palette,
                corner = keyCorner,
                modifier = Modifier.weight(1f),
                onClick = { onSymbolTap(",") }
            )
            KeyButton(
                label = "Space",
                palette = palette,
                corner = keyCorner,
                fontSizeSp = 13,
                modifier = Modifier.weight(4f),
                onClick = onSpace
            )
            if (!hideConfig.hidePeriodKey) {
                KeyButton(
                    label = if (isBangla) "।" else ".",
                    palette = palette,
                    corner = keyCorner,
                    modifier = Modifier.weight(1f),
                    onClick = { onSymbolTap(if (isBangla) "।" else ".") }
                )
            }
            if (hideConfig.hideSuggestionBar && !hideConfig.hideKeyboardDismissKey && onHideKeyboardClick != null) {
                SpecialIconKey(
                    icon = Icons.Default.KeyboardHide,
                    contentDescription = "Hide keyboard",
                    palette = palette,
                    corner = keyCorner,
                    isActive = false,
                    modifier = Modifier.weight(1.0f),
                    onClick = onHideKeyboardClick
                )
            }
            SpecialIconKey(
                icon = Icons.AutoMirrored.Filled.KeyboardReturn,
                contentDescription = "Enter",
                palette = palette,
                corner = keyCorner,
                isActive = true,
                modifier = Modifier.weight(1.6f),
                onClick = onEnter
            )
        }
    }
}

@Composable
private fun EmojiDrawerPanel(
    palette: KeyboardThemePalette,
    onEmojiSelected: (String) -> Unit,
    onBackToAlpha: () -> Unit,
    onBackspace: () -> Unit
) {
    var selectedCategoryId by remember { mutableStateOf(EmojiSuggestionEngine.categories.first().id) }
    val activeCategory = EmojiSuggestionEngine.categories.first { it.id == selectedCategoryId }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SpecialTextKey(
                label = "ABC",
                palette = palette,
                corner = 8.dp,
                modifier = Modifier.width(60.dp),
                onClick = onBackToAlpha
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                EmojiSuggestionEngine.categories.forEach { cat ->
                    val selected = cat.id == selectedCategoryId
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) palette.primaryColor else palette.specialKeyBgColor)
                            .clickable { selectedCategoryId = cat.id }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(text = cat.icon, fontSize = 16.sp)
                    }
                }
            }
            SpecialIconKey(
                icon = Icons.AutoMirrored.Filled.Backspace,
                contentDescription = "Backspace",
                palette = palette,
                corner = 8.dp,
                isActive = false,
                modifier = Modifier.width(52.dp),
                onClick = onBackspace
            )
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(8),
            modifier = Modifier
                .fillMaxWidth()
                .height(166.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(activeCategory.emojis) { emoji ->
                Box(
                    modifier = Modifier
                        .height(38.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onEmojiSelected(emoji) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = emoji, fontSize = 22.sp)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun KeyButton(
    label: String,
    palette: KeyboardThemePalette,
    corner: Dp,
    modifier: Modifier = Modifier,
    subLabel: String? = null,
    overrideFont: FontFamily? = null,
    fontSizeSp: Int = 18,
    keyHeight: Dp = 46.dp,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    Box(
        modifier = modifier
            .height(keyHeight)
            .scale(if (pressed) 0.95f else 1f)
            .clip(RoundedCornerShape(corner))
            .background(if (pressed) palette.primaryColor.copy(alpha = 0.35f) else palette.keyBgColor)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = palette.primaryColor),
                onClick = onClick,
                onLongClick = onLongClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = palette.keyTextColor,
            fontSize = fontSizeSp.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = overrideFont ?: MaterialTheme.typography.bodyLarge.fontFamily,
            maxLines = 1
        )
        if (!subLabel.isNullOrEmpty()) {
            Text(
                text = subLabel,
                color = palette.accentColor.copy(alpha = 0.8f),
                fontSize = 9.sp,
                fontFamily = BanglaBodyFontFamily,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 2.dp, end = 4.dp)
            )
        }
    }
}

@Composable
private fun SpecialIconKey(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    palette: KeyboardThemePalette,
    corner: Dp,
    isActive: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bg = if (isActive) palette.primaryColor else palette.specialKeyBgColor
    val fg = if (isActive) Color.White else palette.keyTextColor
    Box(
        modifier = modifier
            .height(46.dp)
            .clip(RoundedCornerShape(corner))
            .background(bg)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = fg,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun SpecialTextKey(
    label: String,
    palette: KeyboardThemePalette,
    corner: Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(46.dp)
            .clip(RoundedCornerShape(corner))
            .background(palette.specialKeyBgColor)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = palette.keyTextColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = BanglaBodyFontFamily
        )
    }
}
