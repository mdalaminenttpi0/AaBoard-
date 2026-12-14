package com.example.ime

import android.content.Context
import android.media.AudioManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardHide
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.data.BanglaMode
import com.example.data.KeyboardBackgroundStorage
import com.example.data.KeyboardThemePalette
import com.example.data.OneHandedMode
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
import kotlin.math.roundToInt

private data class HiddenKeyPopupState(
    val anchorLabel: String,
    val options: List<String>
)

/**
 * Upgraded themed bilingual English + Bangla (Avro, Bijoy & Bijoy Classic) Jetpack Compose keyboard UI
 * with floating key preview, cursor-glide spacebar, hold-to-repeat backspace, 2-page symbols,
 * clipboard drawer, one-handed & height presets, 100-style Font/Text Style drawer,
 * hide-key controls, auto-correct, emoji picker, hidden number popups, and voice typing.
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
    onHideKeyboardClick: (() -> Unit)? = null,
    onOpenStudioThemesClick: (() -> Unit)? = null,
    onCopyTranslatedText: ((String) -> Unit)? = null,
    onDownloadVoiceModelClick: (WordLanguage) -> Unit = {},
    onCancelVoiceDownloadClick: (WordLanguage) -> Unit = {},
    onDismissVoiceStatusClick: () -> Unit = {}
) {
    val context = LocalContext.current
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val keyCorner = palette.cornerRadiusDp.dp
    val ergoCfg = uiState.ergonomicsConfig
    val keyHeight = ergoCfg.heightPreset.keyHeightDp.dp
    val numberRowHeight = ergoCfg.heightPreset.numberRowHeightDp.dp

    val performHaptic = {
        if (uiState.settings.hapticEnabled) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        if (ergoCfg.keyClickSoundEnabled) {
            try {
                audioManager?.playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD, 0.55f)
            } catch (_: Exception) {
            }
        }
    }
    val activeStyle = remember(uiState.activeTextStyleId, TextStyleEngine.allStyles.size) {
        TextStyleEngine.findStyle(uiState.activeTextStyleId)
    }
    val activeKeyFont = activeStyle?.resolveFontFamily()
    var hiddenPopup by remember { mutableStateOf<HiddenKeyPopupState?>(null) }
    var rootCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var activeKeyPreview by remember { mutableStateOf<KeyPreviewInfo?>(null) }
    var showBanglaVowelsStrip by remember(
        uiState.activeLanguage,
        uiState.hideConfig.hideBanglaVowelsKey
    ) {
        mutableStateOf(
            uiState.activeLanguage == WordLanguage.BN && !uiState.hideConfig.hideBanglaVowelsKey
        )
    }
    var showConjunctsStrip by remember { mutableStateOf(false) }

    LaunchedEffect(
        uiState.panelMode,
        uiState.activeLanguage,
        uiState.banglaMode,
        uiState.hideConfig.hideLongPressKeys
    ) {
        hiddenPopup = null
        activeKeyPreview = null
    }

    val openHiddenPopup: (String, List<String>) -> Unit = { anchor, options ->
        if (!uiState.hideConfig.hideLongPressKeys && options.isNotEmpty()) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            activeKeyPreview = null
            hiddenPopup = HiddenKeyPopupState(anchor, options)
        }
    }

    val previewCallback: ((KeyPreviewInfo?) -> Unit)? =
        if (ergoCfg.keyPreviewPopupEnabled) {
            { info -> activeKeyPreview = info }
        } else {
            null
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
    val effectivePalette = if (bgBitmap != null || bgConfig.hasAnimation) {
        palette.copy(keyBgAlpha = bgConfig.keyBgAlpha.coerceIn(0.25f, 1f))
    } else {
        palette
    }
    val is3dEnabled = ergoCfg.tactile3dKeysEnabled
    val chassisBrush = remember(palette, is3dEnabled) {
        if (!is3dEnabled) {
            Brush.verticalGradient(listOf(palette.surfaceColor, palette.surfaceColor))
        } else {
            val top = lerp(palette.surfaceColor, Color.Black, if (palette.isLight) 0.04f else 0.12f)
            val bottom = lerp(palette.surfaceColor, Color.Black, if (palette.isLight) 0.09f else 0.24f)
            Brush.verticalGradient(listOf(top, palette.surfaceColor, bottom))
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned { rootCoordinates = it }
            .background(chassisBrush)
            .then(
                if (is3dEnabled) {
                    Modifier.border(
                        width = 0.75.dp,
                        color = if (palette.isLight) Color.White.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.12f)
                    )
                } else {
                    Modifier
                }
            )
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
                    .background(palette.surfaceColor.copy(alpha = bgConfig.overlayAlpha.coerceIn(0f, 0.88f)))
            )
        }

        if (bgConfig.hasAnimation) {
            KeyboardBackgroundAnimationLayer(
                animationType = bgConfig.animationType,
                intensity = bgConfig.animationIntensity,
                palette = palette,
                modifier = Modifier.matchParentSize()
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (ergoCfg.oneHandedMode == OneHandedMode.RIGHT) {
                OneHandedSideRail(
                    palette = effectivePalette,
                    currentMode = OneHandedMode.RIGHT,
                    tactile3dEnabled = is3dEnabled,
                    onSwapHand = {
                        performHaptic()
                        controller.setOneHandedMode(OneHandedMode.LEFT)
                    },
                    onExpandFull = {
                        performHaptic()
                        controller.setOneHandedMode(OneHandedMode.OFF)
                    }
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp, vertical = 6.dp)
            ) {
                AnimatedVisibility(visible = voiceState !is VoiceTypingState.Idle) {
                    VoiceStatusStrip(
                        voiceState = voiceState,
                        palette = effectivePalette,
                        language = uiState.activeLanguage,
                        onStop = onVoiceTap,
                        onGrantMic = onRequestMicPermissionClick,
                        onDownloadModel = onDownloadVoiceModelClick,
                        onCancelDownload = onCancelVoiceDownloadClick,
                        onDismiss = onDismissVoiceStatusClick
                    )
                }

                if (!uiState.hideConfig.hideSuggestionBar) {
                    SuggestionAndEmojiBar(
                        uiState = uiState,
                        voiceState = voiceState,
                        palette = effectivePalette,
                        activeStyleName = activeStyle?.name,
                        tactile3dEnabled = is3dEnabled,
                        showBanglaVowelsStrip = showBanglaVowelsStrip,
                        onToggleBanglaVowelsStrip = {
                            performHaptic()
                            showBanglaVowelsStrip = !showBanglaVowelsStrip
                        },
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
                        onToggleNumberRow = {
                            performHaptic()
                            controller.toggleNumberRow()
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
                        onOpenClipboardPanel = {
                            performHaptic()
                            val next = if (uiState.panelMode == KeyboardPanelMode.CLIPBOARD) {
                                KeyboardPanelMode.ALPHA
                            } else {
                                KeyboardPanelMode.CLIPBOARD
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
                        onOpenPhrasesPanel = {
                            performHaptic()
                            val next = if (uiState.panelMode == KeyboardPanelMode.PHRASES) {
                                KeyboardPanelMode.ALPHA
                            } else {
                                KeyboardPanelMode.PHRASES
                            }
                            controller.setPanelMode(next)
                        },
                        onOpenTranslatePanel = {
                            performHaptic()
                            controller.toggleTranslatePanel()
                        },
                        onUndoSwipeDelete = {
                            performHaptic()
                            controller.onUndoSwipeDelete()
                        },
                        onQuickPasteTap = {
                            performHaptic()
                            controller.onQuickPasteChipTap()
                        },
                        onDismissQuickPaste = {
                            performHaptic()
                            controller.dismissQuickPasteChip()
                        },
                        onVoiceTap = {
                            performHaptic()
                            onVoiceTap()
                        },
                        onHideKeyboardClick = onHideKeyboardClick
                    )

                    Spacer(modifier = Modifier.height(6.dp))
                }

                AnimatedVisibility(visible = uiState.isTranslateBarOpen) {
                    InKeyboardTranslateBar(
                        uiState = uiState,
                        palette = effectivePalette,
                        tactile3dEnabled = is3dEnabled,
                        onSelectAssistantMode = { mode ->
                            performHaptic()
                            controller.setAssistantBarMode(mode)
                        },
                        onSelectAiWriteMode = { writeMode ->
                            performHaptic()
                            controller.selectAiWriteMode(writeMode)
                        },
                        onSelectSourceLanguage = { lang ->
                            performHaptic()
                            controller.setTranslateSourceLanguage(lang)
                        },
                        onSelectTargetLanguage = { lang ->
                            performHaptic()
                            controller.setTranslateTargetLanguage(lang)
                        },
                        onSwapLanguages = {
                            performHaptic()
                            controller.swapTranslateLanguages()
                        },
                        onGrabFromEditor = {
                            performHaptic()
                            controller.grabEditorTextForTranslate()
                        },
                        onPasteLatestClipboard = {
                            performHaptic()
                            val latest = uiState.clipboardItems
                                .maxByOrNull { it.timestampMillis }
                                ?.text
                                .orEmpty()
                            if (latest.isNotBlank()) {
                                controller.useTextForTranslate(latest)
                            }
                        },
                        onClearTranslate = {
                            performHaptic()
                            controller.clearTranslate()
                        },
                        onRetryTranslate = {
                            performHaptic()
                            controller.runTranslation()
                        },
                        onReplaceWithTranslation = {
                            performHaptic()
                            controller.applyTranslationToTarget(replaceCaptured = true)
                        },
                        onInsertTranslation = {
                            performHaptic()
                            controller.applyTranslationToTarget(replaceCaptured = false)
                        },
                        onCopyTranslation = { translated ->
                            performHaptic()
                            onCopyTranslatedText?.invoke(translated)
                        },
                        onClose = {
                            performHaptic()
                            controller.closeTranslateBar()
                        }
                    )
                }

                when (uiState.panelMode) {
                    KeyboardPanelMode.PHRASES -> {
                        QuickPhrasesDrawerPanel(
                            palette = effectivePalette,
                            tactile3dEnabled = is3dEnabled,
                            customPhrases = uiState.customPhrases,
                            latestClipboardText = uiState.clipboardItems
                                .maxByOrNull { it.timestampMillis }
                                ?.text
                                .orEmpty(),
                            onSaveClipboardPhrase = {
                                performHaptic()
                                controller.saveClipboardAsQuickPhrase()
                            },
                            onDeleteCustomPhrase = { phrase ->
                                performHaptic()
                                controller.deleteCustomPhrase(phrase)
                            },
                            onPhraseSelected = { phrase ->
                                performHaptic()
                                controller.onQuickPhraseTap(phrase)
                                controller.setPanelMode(KeyboardPanelMode.ALPHA)
                            },
                            onBackToAlpha = {
                                performHaptic()
                                controller.setPanelMode(KeyboardPanelMode.ALPHA)
                            }
                        )
                    }

                    KeyboardPanelMode.CLIPBOARD -> {
                        ClipboardDrawerPanel(
                            items = uiState.clipboardItems,
                            palette = effectivePalette,
                            tactile3dEnabled = is3dEnabled,
                            onPasteItem = { clip ->
                                performHaptic()
                                controller.onClipboardItemPaste(clip)
                                controller.setPanelMode(KeyboardPanelMode.ALPHA)
                            },
                            onTogglePin = { id ->
                                performHaptic()
                                controller.toggleClipboardPin(id)
                            },
                            onDeleteItem = { id ->
                                performHaptic()
                                controller.deleteClipboardItem(id)
                            },
                            onClearUnpinned = {
                                performHaptic()
                                controller.clearUnpinnedClipboard()
                            },
                            onBackToAlpha = {
                                performHaptic()
                                controller.setPanelMode(KeyboardPanelMode.ALPHA)
                            }
                        )
                    }

                    KeyboardPanelMode.HIDE_KEYS -> {
                        InKeyboardSettingsPanel(
                            uiState = uiState,
                            palette = effectivePalette,
                            onSelectLanguage = { lang ->
                                performHaptic()
                                controller.setLanguage(lang)
                            },
                            onSelectBanglaMode = { mode ->
                                performHaptic()
                                controller.selectBanglaMode(mode, stayInPanel = true)
                            },
                            onToggleEnabledLanguage = { option ->
                                performHaptic()
                                controller.toggleEnabledLanguage(option)
                            },
                            onUpdateSettings = { transform ->
                                performHaptic()
                                controller.updateSettings(transform)
                            },
                            onApplyTheme = { themeId, cornerDp ->
                                performHaptic()
                                controller.applyTheme(themeId, cornerDp)
                            },
                            onUpdateBackground = { transform ->
                                controller.updateBackgroundConfig(transform)
                            },
                            onRemoveBackground = {
                                performHaptic()
                                controller.removeBackgroundImage()
                            },
                            onUpdateHideConfig = { transform ->
                                performHaptic()
                                controller.updateHideConfig(transform)
                            },
                            onUpdateErgonomics = { transform ->
                                performHaptic()
                                controller.updateErgonomicsConfig(transform)
                            },
                            onResetHideConfig = {
                                performHaptic()
                                controller.resetHideConfig()
                            },
                            onResetAllSettings = {
                                performHaptic()
                                controller.resetAllSettings()
                            },
                            onOpenStudioThemesClick = onOpenStudioThemesClick,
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
                            tactile3dEnabled = is3dEnabled,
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
                            recentEmojis = uiState.recentEmojis,
                            activeQuery = uiState.composingRaw.ifBlank { uiState.composingDisplay },
                            palette = effectivePalette,
                            tactile3dEnabled = is3dEnabled,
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
                            keyHeight = keyHeight,
                            numberRowHeight = numberRowHeight,
                            isBangla = uiState.activeLanguage == WordLanguage.BN,
                            hideConfig = uiState.hideConfig,
                            tactile3dEnabled = is3dEnabled,
                            onSymbolTap = {
                                performHaptic()
                                controller.onBanglaDirectGlyph(it)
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
                            onEmojiPanelTap = {
                                performHaptic()
                                controller.setPanelMode(KeyboardPanelMode.EMOJI)
                            },
                            onHideKeyboardClick = onHideKeyboardClick
                        )
                    }

                    KeyboardPanelMode.ALPHA, KeyboardPanelMode.TRANSLATE -> {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            AnimatedVisibility(
                                visible = uiState.activeLanguage == WordLanguage.BN &&
                                    !uiState.hideConfig.hideBanglaVowelsKey &&
                                    showBanglaVowelsStrip
                            ) {
                                BanglaVowelsQuickStrip(
                                    palette = effectivePalette,
                                    corner = keyCorner,
                                    tactile3dEnabled = is3dEnabled,
                                    showConjuncts = showConjunctsStrip,
                                    onToggleConjuncts = {
                                        performHaptic()
                                        showConjunctsStrip = !showConjunctsStrip
                                    },
                                    onVowelClick = { vowel ->
                                        performHaptic()
                                        controller.onBanglaDirectGlyph(vowel)
                                    }
                                )
                            }
                            AlphaKeyboardPanel(
                                uiState = uiState,
                                palette = effectivePalette,
                                keyCorner = keyCorner,
                                keyHeight = keyHeight,
                                numberRowHeight = numberRowHeight,
                                overrideKeyFont = activeKeyFont,
                                rootCoordinates = rootCoordinates,
                                onPreviewChanged = previewCallback,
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
                                    controller.onBanglaDirectGlyph(sym)
                                },
                                onSymbolTap = { sym ->
                                    performHaptic()
                                    controller.onBanglaDirectGlyph(sym)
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
                                onSwipeDeleteWord = {
                                    controller.onDeleteWordSwipe()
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
                                    controller.cycleLanguageMode()
                                },
                                onSpaceTap = {
                                    performHaptic()
                                    controller.onSpace()
                                },
                                onCursorGlide = { steps ->
                                    controller.onCursorGlide(steps)
                                },
                                onEnterTap = {
                                    performHaptic()
                                    controller.onEnter()
                                },
                                onOpenSettingsPanel = {
                                    performHaptic()
                                    controller.setPanelMode(KeyboardPanelMode.HIDE_KEYS)
                                },
                                onHideKeyboardClick = onHideKeyboardClick
                            )
                        }
                    }
                }
            }

            if (ergoCfg.oneHandedMode == OneHandedMode.LEFT) {
                OneHandedSideRail(
                    palette = effectivePalette,
                    currentMode = OneHandedMode.LEFT,
                    tactile3dEnabled = is3dEnabled,
                    onSwapHand = {
                        performHaptic()
                        controller.setOneHandedMode(OneHandedMode.RIGHT)
                    },
                    onExpandFull = {
                        performHaptic()
                        controller.setOneHandedMode(OneHandedMode.OFF)
                    }
                )
            }
        }

        // Floating key preview bubble rendered inside root Box (safe for IME & Sandbox)
        val preview = activeKeyPreview
        if (preview != null && hiddenPopup == null && ergoCfg.keyPreviewPopupEnabled) {
            val bubbleW = 44.dp
            val bubbleH = 50.dp
            val bubbleWPx = with(density) { bubbleW.toPx() }
            val bubbleHPx = with(density) { bubbleH.toPx() }
            val maxOffsetX = rootCoordinates?.size?.width?.let { w ->
                (w - bubbleWPx.roundToInt() - 4).coerceAtLeast(4)
            } ?: Int.MAX_VALUE
            val offsetX = (preview.centerX - bubbleWPx / 2f).roundToInt().coerceIn(4, maxOffsetX)
            val offsetY = (preview.topY - bubbleHPx - with(density) { 4.dp.toPx() })
                .roundToInt()
                .coerceAtLeast(2)

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = palette.primaryColor,
                shadowElevation = if (is3dEnabled) 10.dp else 6.dp,
                modifier = Modifier
                    .offset { IntOffset(offsetX, offsetY) }
                    .size(width = bubbleW, height = bubbleH)
                    .zIndex(12f)
            ) {
                val bubbleBrush = if (is3dEnabled) {
                    Brush.verticalGradient(
                        listOf(
                            lerp(palette.primaryColor, Color.White, 0.24f),
                            palette.primaryColor,
                            lerp(palette.primaryColor, Color.Black, 0.20f)
                        )
                    )
                } else {
                    Brush.verticalGradient(listOf(palette.primaryColor, palette.primaryColor))
                }
                Box(
                    modifier = Modifier
                        .background(bubbleBrush)
                        .border(
                            1.dp,
                            Color.White.copy(alpha = if (is3dEnabled) 0.40f else 0.15f),
                            RoundedCornerShape(12.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = preview.label,
                        color = Color.White,
                        fontSize = 23.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = activeKeyFont ?: BanglaBodyFontFamily,
                        maxLines = 1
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
                .zIndex(15f)
        ) {
            hiddenPopup?.let { popup ->
                HiddenKeyPopupCard(
                    anchorLabel = popup.anchorLabel,
                    options = popup.options,
                    palette = palette,
                    tactile3dEnabled = is3dEnabled,
                    onSelect = { sym ->
                        performHaptic()
                        controller.onBanglaDirectGlyph(sym)
                        hiddenPopup = null
                    },
                    onDismiss = { hiddenPopup = null }
                )
            }
        }
    }
}

@Composable
private fun OneHandedSideRail(
    palette: KeyboardThemePalette,
    currentMode: OneHandedMode,
    tactile3dEnabled: Boolean,
    onSwapHand: () -> Unit,
    onExpandFull: () -> Unit
) {
    val railBrush = if (tactile3dEnabled) {
        Brush.verticalGradient(
            listOf(
                lerp(palette.specialKeyBgColor, Color.White, if (palette.isLight) 0.25f else 0.10f),
                palette.specialKeyBgColor,
                lerp(palette.specialKeyBgColor, Color.Black, if (palette.isLight) 0.08f else 0.20f)
            )
        )
    } else {
        Brush.verticalGradient(listOf(palette.specialKeyBgColor, palette.specialKeyBgColor))
    }
    Column(
        modifier = Modifier
            .width(46.dp)
            .padding(vertical = 8.dp, horizontal = 4.dp)
            .testTag("one_handed_rail"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(railBrush)
                .border(1.dp, Color.White.copy(alpha = if (palette.isLight) 0.7f else 0.16f), RoundedCornerShape(10.dp))
                .clickable { onExpandFull() }
                .testTag("one_handed_expand_button"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.OpenInFull,
                contentDescription = "Expand to full width",
                tint = palette.keyTextColor,
                modifier = Modifier.size(18.dp)
            )
        }
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(railBrush)
                .border(1.dp, Color.White.copy(alpha = if (palette.isLight) 0.7f else 0.16f), RoundedCornerShape(10.dp))
                .clickable { onSwapHand() }
                .testTag("one_handed_swap_button"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.SwapHoriz,
                contentDescription = if (currentMode == OneHandedMode.LEFT) "Move to right hand" else "Move to left hand",
                tint = palette.accentColor,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun HiddenKeyPopupCard(
    anchorLabel: String,
    options: List<String>,
    palette: KeyboardThemePalette,
    tactile3dEnabled: Boolean,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.surfaceColor,
        shadowElevation = 12.dp,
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

            val columns = if (options.any { it.length >= 3 }) 5 else 6
            options.chunked(columns).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    rowItems.forEach { sym ->
                        val chipFontSp = when {
                            sym.length >= 4 -> 12
                            sym.length == 3 -> 14
                            sym.length == 2 -> 16
                            else -> 19
                        }
                        KeyButton(
                            label = sym,
                            palette = palette,
                            corner = 10.dp,
                            keyHeight = 42.dp,
                            fontSizeSp = chipFontSp,
                            overrideFont = BanglaBodyFontFamily,
                            tactile3dEnabled = tactile3dEnabled,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("hidden_option_$sym"),
                            onClick = { onSelect(sym) }
                        )
                    }
                    repeat(columns - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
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
    tactile3dEnabled: Boolean,
    onSelectStyle: (String) -> Unit,
    onBackToAlpha: () -> Unit
) {
    var selectedCategory by remember(initialCategory) { mutableStateOf(initialCategory) }
    val customCount = TextStyleEngine.getCustomStyles(selectedCategory).size
    val styles = remember(selectedCategory, customCount) { TextStyleEngine.stylesForCategory(selectedCategory) }
    val sampleText = if (selectedCategory == StyleCategory.BANGLA) "বাংলা ফন্ট" else "AA keyboard"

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
                keyHeight = 38.dp,
                tactile3dEnabled = tactile3dEnabled,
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
                            fontFamily = item.resolveFontFamily(),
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
    onGrantMic: () -> Unit,
    onDownloadModel: (WordLanguage) -> Unit,
    onCancelDownload: (WordLanguage) -> Unit,
    onDismiss: () -> Unit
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
                val pulseTransition = rememberInfiniteTransition(label = "voice_dot_pulse")
                val dotScale by pulseTransition.animateFloat(
                    initialValue = 0.85f,
                    targetValue = 1.35f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 550),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "voice_dot_scale"
                )
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .scale(dotScale)
                            .clip(CircleShape)
                            .background(palette.accentColor)
                    )
                    Spacer(Modifier.width(6.dp))
                    // Live RMS audio level bars so user immediately sees mic input detection
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val level = (voiceState.rmsDb / 12f).coerceIn(0.15f, 1f)
                        listOf(0.55f, 1.0f, 0.72f).forEach { factor ->
                            val barHeight = (6f + 12f * level * factor).dp
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(barHeight)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(palette.primaryColor)
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = voiceState.partialText.ifBlank {
                            if (language == WordLanguage.BN) "অফলাইন শুনছি… বাংলায় বলুন" else "Offline listening… Speak now"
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

            is VoiceTypingState.LoadingModel -> {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (voiceState.language == WordLanguage.BN) {
                            "অফলাইন বাংলা ভয়েস মডেল চালু হচ্ছে…"
                        } else {
                            "Starting offline English voice model…"
                        },
                        color = palette.keyTextColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = BanglaBodyFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = palette.primaryColor,
                        trackColor = palette.primaryColor.copy(alpha = 0.2f)
                    )
                }
                IconButton(onClick = onStop, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Cancel loading voice model",
                        tint = palette.keyTextColor.copy(alpha = 0.75f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            is VoiceTypingState.ModelNotDownloaded -> {
                val promptText = if (voiceState.language == WordLanguage.BN) {
                    "অফলাইন বাংলা মডেল ডাউনলোড করুন (${voiceState.sizeLabel})"
                } else {
                    "Download offline English model (${voiceState.sizeLabel})"
                }
                Text(
                    text = promptText,
                    color = palette.keyTextColor,
                    fontSize = 12.sp,
                    fontFamily = BanglaBodyFontFamily,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.primaryColor)
                            .clickable { onDownloadModel(voiceState.language) }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("keyboard_download_voice_model_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = "Download offline voice model",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (voiceState.language == WordLanguage.BN) "ডাউনলোড" else "Download",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = BanglaBodyFontFamily
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Dismiss model download prompt",
                            tint = palette.keyTextColor.copy(alpha = 0.7f),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }

            is VoiceTypingState.DownloadingModel -> {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (voiceState.language == WordLanguage.BN) {
                            "বাংলা মডেল ডাউনলোড হচ্ছে • ${voiceState.detail}"
                        } else {
                            "Downloading English model • ${voiceState.detail}"
                        },
                        color = palette.keyTextColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = BanglaBodyFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    LinearProgressIndicator(
                        progress = { voiceState.progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = palette.primaryColor,
                        trackColor = palette.primaryColor.copy(alpha = 0.22f)
                    )
                }
                Spacer(Modifier.width(6.dp))
                IconButton(
                    onClick = { onCancelDownload(voiceState.language) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Cancel offline model download",
                        tint = palette.keyTextColor.copy(alpha = 0.8f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            VoiceTypingState.PermissionRequired -> {
                Text(
                    text = "ভয়েস টাইপিংয়ের জন্য মাইক্রোফোন অনুমতি দিন",
                    color = palette.keyTextColor,
                    fontSize = 12.sp,
                    fontFamily = BanglaBodyFontFamily,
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
                    fontFamily = BanglaBodyFontFamily,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.primaryColor)
                        .clickable { onStop() }
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "আবার চেষ্টা",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = BanglaBodyFontFamily
                    )
                }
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
    tactile3dEnabled: Boolean,
    showBanglaVowelsStrip: Boolean,
    onToggleBanglaVowelsStrip: () -> Unit,
    onSuggestionClick: (WordSuggestion) -> Unit,
    onSaveWord: () -> Unit,
    onEmojiClick: (String) -> Unit,
    onToggleNumberRow: () -> Unit,
    onOpenStylesPanel: () -> Unit,
    onOpenClipboardPanel: () -> Unit,
    onOpenHidePanel: () -> Unit,
    onOpenPhrasesPanel: () -> Unit,
    onOpenTranslatePanel: () -> Unit,
    onUndoSwipeDelete: () -> Unit,
    onQuickPasteTap: () -> Unit,
    onDismissQuickPaste: () -> Unit,
    onVoiceTap: () -> Unit,
    onHideKeyboardClick: (() -> Unit)?
) {
    val hideCfg = uiState.hideConfig
    val chipRim = if (palette.isLight) Color.White.copy(alpha = 0.78f) else Color.White.copy(alpha = 0.16f)
    val isActivelyTyping = uiState.composingDisplay.isNotEmpty()
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Quick 1-tap Number Row Show/Hide button right on the writing keyboard
            val numberRowVisible = !hideCfg.hideNumberRow
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (numberRowVisible) palette.primaryColor.copy(alpha = 0.24f)
                        else palette.specialKeyBgColor.copy(alpha = 0.72f)
                    )
                    .then(
                        if (tactile3dEnabled) Modifier.border(
                            1.dp,
                            if (numberRowVisible) palette.primaryColor.copy(alpha = 0.55f) else chipRim,
                            RoundedCornerShape(8.dp)
                        ) else Modifier
                    )
                    .clickable { onToggleNumberRow() }
                    .padding(horizontal = 5.dp, vertical = 6.dp)
                    .testTag("ime_toggle_number_row_button")
            ) {
                Text(
                    text = if (uiState.activeLanguage == WordLanguage.BN) "১২৩" else "123",
                    color = if (numberRowVisible) palette.accentColor else palette.keyTextColor.copy(alpha = 0.5f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    textDecoration = if (numberRowVisible) TextDecoration.None else TextDecoration.LineThrough,
                    fontFamily = BanglaBodyFontFamily,
                    maxLines = 1
                )
            }

            Spacer(modifier = Modifier.width(3.dp))

            if (uiState.activeLanguage == WordLanguage.BN && !hideCfg.hideBanglaVowelsKey) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (showBanglaVowelsStrip) palette.accentColor
                            else palette.specialKeyBgColor
                        )
                        .then(
                            if (tactile3dEnabled) Modifier.border(1.dp, chipRim, RoundedCornerShape(8.dp)) else Modifier
                        )
                        .clickable { onToggleBanglaVowelsStrip() }
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                        .testTag("ime_bangla_vowels_toggle")
                ) {
                    Text(
                        text = "অআ",
                        color = if (showBanglaVowelsStrip) Color.White else palette.keyTextColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = BanglaBodyFontFamily,
                        maxLines = 1
                    )
                }

                Spacer(modifier = Modifier.width(3.dp))
            }

            if (!hideCfg.hideStylesKey && !isActivelyTyping) {
                val styleActive = activeStyleName != null || uiState.panelMode == KeyboardPanelMode.STYLES
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (styleActive) palette.accentColor else palette.specialKeyBgColor)
                        .then(
                            if (tactile3dEnabled) Modifier.border(1.dp, chipRim, RoundedCornerShape(8.dp)) else Modifier
                        )
                        .clickable { onOpenStylesPanel() }
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                        .testTag("ime_styles_button")
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = "Text and font styles",
                            tint = if (styleActive) Color.White else palette.keyTextColor,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(Modifier.width(2.dp))
                        Text(
                            text = activeStyleName?.take(5) ?: "Aa",
                            color = if (styleActive) Color.White else palette.keyTextColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = BanglaBodyFontFamily,
                            maxLines = 1
                        )
                    }
                }

                Spacer(modifier = Modifier.width(3.dp))
            }

            if (!hideCfg.hideTranslateKey && !isActivelyTyping) {
                val translateActive = uiState.isTranslateBarOpen || uiState.panelMode == KeyboardPanelMode.TRANSLATE
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (translateActive) palette.primaryColor else palette.specialKeyBgColor)
                        .then(
                            if (tactile3dEnabled) Modifier.border(1.dp, chipRim, RoundedCornerShape(8.dp)) else Modifier
                        )
                        .clickable { onOpenTranslatePanel() }
                        .testTag("ime_translate_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Translate,
                        contentDescription = "Live Translate",
                        tint = if (translateActive) Color.White else palette.accentColor,
                        modifier = Modifier.size(15.dp)
                    )
                }

                Spacer(modifier = Modifier.width(3.dp))
            }

            if (!isActivelyTyping) {
                // Clipboard History Drawer toggle
                val clipboardActive = uiState.panelMode == KeyboardPanelMode.CLIPBOARD
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (clipboardActive) palette.primaryColor else palette.specialKeyBgColor)
                        .then(
                            if (tactile3dEnabled) Modifier.border(1.dp, chipRim, RoundedCornerShape(8.dp)) else Modifier
                        )
                        .clickable { onOpenClipboardPanel() }
                        .testTag("ime_clipboard_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentPaste,
                        contentDescription = "Clipboard history",
                        tint = if (clipboardActive) Color.White else palette.keyTextColor,
                        modifier = Modifier.size(14.dp)
                    )
                }

                Spacer(modifier = Modifier.width(3.dp))
            }

            // Quick Customize & Hide-Keys Drawer toggle (always accessible)
            val hideActive = uiState.panelMode == KeyboardPanelMode.HIDE_KEYS
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (hideActive) palette.primaryColor else palette.specialKeyBgColor)
                    .then(
                        if (tactile3dEnabled) Modifier.border(1.dp, chipRim, RoundedCornerShape(8.dp)) else Modifier
                    )
                    .clickable { onOpenHidePanel() }
                    .testTag("ime_hide_keys_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "All keyboard settings",
                    tint = if (hideActive) Color.White else palette.keyTextColor,
                    modifier = Modifier.size(14.dp)
                )
            }

            if (!isActivelyTyping) {
                Spacer(modifier = Modifier.width(3.dp))

                // Quick Bilingual Phrases & Kaomoji Drawer toggle
                val phrasesActive = uiState.panelMode == KeyboardPanelMode.PHRASES
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (phrasesActive) palette.accentColor else palette.specialKeyBgColor)
                        .then(
                            if (tactile3dEnabled) Modifier.border(1.dp, chipRim, RoundedCornerShape(8.dp)) else Modifier
                        )
                        .clickable { onOpenPhrasesPanel() }
                        .testTag("ime_phrases_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Bolt,
                        contentDescription = "Quick bilingual phrases",
                        tint = if (phrasesActive) Color.White else palette.keyTextColor,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(4.dp))

            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SuggestionChipsGroup(
                    uiState = uiState,
                    palette = palette,
                    chipRim = chipRim,
                    tactile3dEnabled = tactile3dEnabled,
                    onUndoSwipeDelete = onUndoSwipeDelete,
                    onQuickPasteTap = onQuickPasteTap,
                    onDismissQuickPaste = onDismissQuickPaste,
                    onSaveWord = onSaveWord,
                    onSuggestionClick = onSuggestionClick
                )
            }
            if (uiState.settings.voiceTypingEnabled && !hideCfg.hideVoiceKey) {
                val isListening = voiceState is VoiceTypingState.Listening
                val micScale = if (isListening) {
                    val pulse = rememberInfiniteTransition(label = "mic_pulse")
                    pulse.animateFloat(
                        initialValue = 0.94f,
                        targetValue = 1.08f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 520),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "mic_scale"
                    ).value
                } else {
                    1f
                }
                Box(
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .size(34.dp)
                        .scale(micScale)
                        .clip(CircleShape)
                        .background(if (isListening) palette.primaryColor else palette.specialKeyBgColor)
                        .then(
                            if (tactile3dEnabled) {
                                Modifier.border(
                                    width = if (isListening) 1.5.dp else 1.dp,
                                    color = if (isListening) palette.accentColor else chipRim,
                                    shape = CircleShape
                                )
                            } else Modifier
                        )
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
                        .then(
                            if (tactile3dEnabled) Modifier.border(1.dp, chipRim, RoundedCornerShape(8.dp)) else Modifier
                        )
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
private fun SuggestionChipsGroup(
    uiState: KeyboardUiState,
    palette: KeyboardThemePalette,
    chipRim: Color,
    tactile3dEnabled: Boolean,
    onUndoSwipeDelete: () -> Unit,
    onQuickPasteTap: () -> Unit,
    onDismissQuickPaste: () -> Unit,
    onSaveWord: () -> Unit,
    onSuggestionClick: (WordSuggestion) -> Unit
) {
    if (uiState.undoDeletedText != null) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(palette.primaryColor.copy(alpha = 0.24f))
                .then(
                    if (tactile3dEnabled) Modifier.border(1.dp, palette.primaryColor.copy(alpha = 0.6f), RoundedCornerShape(8.dp)) else Modifier
                )
                .clickable { onUndoSwipeDelete() }
                .padding(horizontal = 8.dp, vertical = 5.dp)
                .testTag("ime_undo_delete_button")
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Undo,
                    contentDescription = "Undo deleted word",
                    tint = palette.primaryColor,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(Modifier.width(3.dp))
                Text(
                    text = "Undo",
                    color = palette.keyTextColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }

    val quickPaste = uiState.quickPasteChip
    if (uiState.composingDisplay.isEmpty() && quickPaste != null) {
        val chipBg = if (quickPaste.isOtp) palette.primaryColor else palette.accentColor.copy(alpha = 0.22f)
        val chipTextColor = if (quickPaste.isOtp) Color.White else palette.keyTextColor
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(9.dp))
                .background(chipBg)
                .border(
                    width = 1.dp,
                    color = if (quickPaste.isOtp) palette.accentColor else palette.accentColor.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(9.dp)
                )
                .clickable { onQuickPasteTap() }
                .padding(start = 7.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                .testTag("ime_quick_paste_chip"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (quickPaste.isOtp) "🔑" else "📋",
                fontSize = 11.sp
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = quickPaste.displayLabel,
                color = chipTextColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = BanglaBodyFontFamily,
                maxLines = 1
            )
            Spacer(Modifier.width(3.dp))
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.16f))
                    .clickable { onDismissQuickPaste() }
                    .testTag("ime_quick_paste_dismiss"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Dismiss paste chip",
                    tint = chipTextColor,
                    modifier = Modifier.size(11.dp)
                )
            }
        }
    }

    if (uiState.composingDisplay.length >= 2) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(palette.accentColor.copy(alpha = 0.18f))
                .then(
                    if (tactile3dEnabled) Modifier.border(1.dp, palette.accentColor.copy(alpha = 0.45f), RoundedCornerShape(8.dp)) else Modifier
                )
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
                    else palette.keyBgColor.copy(alpha = 0.78f)
                )
                .then(
                    if (tactile3dEnabled) {
                        Modifier.border(
                            1.dp,
                            if (highlight) palette.primaryColor.copy(alpha = 0.55f) else chipRim,
                            RoundedCornerShape(8.dp)
                        )
                    } else {
                        Modifier
                    }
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

@Composable
private fun AlphaKeyboardPanel(
    uiState: KeyboardUiState,
    palette: KeyboardThemePalette,
    keyCorner: Dp,
    keyHeight: Dp,
    numberRowHeight: Dp,
    overrideKeyFont: FontFamily?,
    rootCoordinates: LayoutCoordinates?,
    onPreviewChanged: ((KeyPreviewInfo?) -> Unit)?,
    onCharTap: (Char) -> Unit,
    onBijoyTap: (String) -> Unit,
    onHiddenSymbolTap: (String) -> Unit,
    onSymbolTap: (String) -> Unit,
    onShowHiddenOptions: (anchorLabel: String, options: List<String>) -> Unit,
    onShiftTap: () -> Unit,
    onBackspace: () -> Unit,
    onSwipeDeleteWord: () -> Unit,
    onSymbolsTap: () -> Unit,
    onEmojiPanelTap: () -> Unit,
    onLanguageTap: () -> Unit,
    onSpaceTap: () -> Unit,
    onCursorGlide: (Int) -> Unit,
    onEnterTap: () -> Unit,
    onOpenSettingsPanel: () -> Unit,
    onHideKeyboardClick: (() -> Unit)?
) {
    val hideCfg = uiState.hideConfig
    val ergoCfg = uiState.ergonomicsConfig
    val is3d = ergoCfg.tactile3dKeysEnabled
    val shifted = uiState.shiftState != ShiftState.OFF
    val isBijoyClassic = uiState.activeLanguage == WordLanguage.BN && uiState.banglaMode == BanglaMode.BIJOY_CLASSIC
    val isBijoyAny = uiState.activeLanguage == WordLanguage.BN &&
        (uiState.banglaMode == BanglaMode.BIJOY || isBijoyClassic)
    val isAvro = uiState.activeLanguage == WordLanguage.BN &&
        (uiState.banglaMode == BanglaMode.AVRO || uiState.banglaMode == BanglaMode.AVRO_EN_BN)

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

    val mainKeyFontSp = (18 + ergoCfg.keyFontSizePreset.deltaSp).coerceIn(14, 22)
    val numKeyFontSp = (14 + (ergoCfg.keyFontSizePreset.deltaSp / 2)).coerceIn(12, 17)

    Column(verticalArrangement = Arrangement.spacedBy(if (is3d) 7.dp else 6.dp)) {
        if (!hideCfg.hideNumberRow) {
            if (isBijoyClassic) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("bijoy_classic_extra_row"),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    BijoyLayoutEngine.classicExtraRow.forEachIndexed { idx, glyph ->
                        val numVariants = NumberHiddenKeys.bijoyRow1HiddenOptions(idx)
                        val hint = if (!hideCfg.hideKeyHints) numVariants.getOrNull(1) else null
                        KeyButton(
                            label = glyph,
                            subLabel = hint,
                            palette = palette,
                            corner = keyCorner,
                            keyHeight = numberRowHeight,
                            fontSizeSp = (numKeyFontSp - 1).coerceAtLeast(11),
                            tactile3dEnabled = is3d,
                            modifier = Modifier.weight(1f),
                            overrideFont = overrideKeyFont ?: BanglaBodyFontFamily,
                            rootCoordinates = rootCoordinates,
                            onPreviewChanged = onPreviewChanged,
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
                            keyHeight = numberRowHeight,
                            fontSizeSp = numKeyFontSp,
                            tactile3dEnabled = is3d,
                            overrideFont = overrideKeyFont ?: if (uiState.activeLanguage == WordLanguage.BN) BanglaBodyFontFamily else null,
                            rootCoordinates = rootCoordinates,
                            onPreviewChanged = onPreviewChanged,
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
                        keyHeight = keyHeight,
                        fontSizeSp = mainKeyFontSp,
                        tactile3dEnabled = is3d,
                        modifier = Modifier.weight(1f),
                        overrideFont = overrideKeyFont ?: BanglaBodyFontFamily,
                        rootCoordinates = rootCoordinates,
                        onPreviewChanged = onPreviewChanged,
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
                    val fallbackSign = when (idx) {
                        0 -> "ৎ"
                        1 -> "ঃ"
                        2 -> "ঁ"
                        3 -> "৳"
                        else -> null
                    }
                    val bijoyHint = NumberHiddenKeys.bijoyHintForGlyph(glyph) ?: fallbackSign
                    val bijoyOpts = NumberHiddenKeys.bijoyHiddenOptionsForGlyph(glyph)
                    KeyButton(
                        label = glyph,
                        subLabel = if (!hideCfg.hideKeyHints) bijoyHint else null,
                        palette = palette,
                        corner = keyCorner,
                        keyHeight = keyHeight,
                        fontSizeSp = mainKeyFontSp,
                        tactile3dEnabled = is3d,
                        modifier = Modifier.weight(1f),
                        overrideFont = overrideKeyFont ?: BanglaBodyFontFamily,
                        rootCoordinates = rootCoordinates,
                        onPreviewChanged = onPreviewChanged,
                        onLongClick = when {
                            hideCfg.hideLongPressKeys -> null
                            bijoyOpts.isNotEmpty() -> { { onShowHiddenOptions(glyph, bijoyOpts) } }
                            fallbackSign != null -> { { onBijoyTap(fallbackSign) } }
                            else -> null
                        },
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
                    keyHeight = keyHeight,
                    isActive = shifted,
                    tactile3dEnabled = is3d,
                    isCapsLock = uiState.shiftState == ShiftState.CAPS,
                    modifier = Modifier.weight(1.4f),
                    onClick = onShiftTap
                )
                row3.forEach { glyph ->
                    val bijoyHint = NumberHiddenKeys.bijoyHintForGlyph(glyph)
                    val bijoyOpts = NumberHiddenKeys.bijoyHiddenOptionsForGlyph(glyph)
                    KeyButton(
                        label = glyph,
                        subLabel = if (!hideCfg.hideKeyHints) bijoyHint else null,
                        palette = palette,
                        corner = keyCorner,
                        keyHeight = keyHeight,
                        fontSizeSp = mainKeyFontSp,
                        tactile3dEnabled = is3d,
                        modifier = Modifier.weight(1f),
                        overrideFont = overrideKeyFont ?: BanglaBodyFontFamily,
                        rootCoordinates = rootCoordinates,
                        onPreviewChanged = onPreviewChanged,
                        onLongClick = if (!hideCfg.hideLongPressKeys && bijoyOpts.isNotEmpty()) {
                            { onShowHiddenOptions(glyph, bijoyOpts) }
                        } else null,
                        onClick = { onBijoyTap(glyph) }
                    )
                }
                RepeatBackspaceKey(
                    palette = palette,
                    corner = keyCorner,
                    keyHeight = keyHeight,
                    tactile3dEnabled = is3d,
                    modifier = Modifier.weight(1.4f),
                    onSwipeDeleteWord = onSwipeDeleteWord,
                    onBackspace = onBackspace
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
                    val hiddenChar = hiddenSecondaryEn[ch]
                    val longPressOpts = if (isAvro) {
                        NumberHiddenKeys.avroHiddenOptionsForChar(ch)
                    } else {
                        NumberHiddenKeys.qwertyHiddenOptions(ch, useBanglaDigit = false)
                    }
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
                        keyHeight = keyHeight,
                        fontSizeSp = mainKeyFontSp,
                        tactile3dEnabled = is3d,
                        overrideFont = overrideKeyFont,
                        rootCoordinates = rootCoordinates,
                        onPreviewChanged = onPreviewChanged,
                        modifier = Modifier.weight(1f),
                        onLongClick = if (!hideCfg.hideLongPressKeys && longPressOpts.isNotEmpty()) {
                            { onShowHiddenOptions(rawLabel, longPressOpts) }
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
                    val hiddenChar = hiddenSecondaryEn[ch]
                    val avroOpts = if (isAvro) NumberHiddenKeys.avroHiddenOptionsForChar(ch) else emptyList()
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
                        keyHeight = keyHeight,
                        fontSizeSp = mainKeyFontSp,
                        tactile3dEnabled = is3d,
                        overrideFont = overrideKeyFont,
                        rootCoordinates = rootCoordinates,
                        onPreviewChanged = onPreviewChanged,
                        modifier = Modifier.weight(1f),
                        onLongClick = when {
                            hideCfg.hideLongPressKeys -> null
                            isAvro && avroOpts.isNotEmpty() -> { { onShowHiddenOptions(rawLabel, avroOpts) } }
                            hiddenChar != null -> { { onHiddenSymbolTap(hiddenChar) } }
                            else -> null
                        },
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
                    keyHeight = keyHeight,
                    isActive = shifted,
                    tactile3dEnabled = is3d,
                    isCapsLock = uiState.shiftState == ShiftState.CAPS,
                    modifier = Modifier.weight(1.45f),
                    onClick = onShiftTap
                )
                r3.forEach { ch ->
                    val rawLabel = if (shifted) ch.uppercaseChar().toString() else ch.toString()
                    val styledLabel = TextStyleEngine.findStyle(uiState.activeTextStyleId)
                        ?.takeIf { !it.isWordWrapper && uiState.activeLanguage == WordLanguage.EN }
                        ?.apply(rawLabel) ?: rawLabel
                    val hiddenChar = hiddenSecondaryEn[ch]
                    val avroOpts = if (isAvro) NumberHiddenKeys.avroHiddenOptionsForChar(ch) else emptyList()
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
                        keyHeight = keyHeight,
                        fontSizeSp = mainKeyFontSp,
                        tactile3dEnabled = is3d,
                        overrideFont = overrideKeyFont,
                        rootCoordinates = rootCoordinates,
                        onPreviewChanged = onPreviewChanged,
                        modifier = Modifier.weight(1f),
                        onLongClick = when {
                            hideCfg.hideLongPressKeys -> null
                            isAvro && avroOpts.isNotEmpty() -> { { onShowHiddenOptions(rawLabel, avroOpts) } }
                            hiddenChar != null -> { { onHiddenSymbolTap(hiddenChar) } }
                            else -> null
                        },
                        onClick = { onCharTap(ch) }
                    )
                }
                RepeatBackspaceKey(
                    palette = palette,
                    corner = keyCorner,
                    keyHeight = keyHeight,
                    tactile3dEnabled = is3d,
                    modifier = Modifier.weight(1.45f),
                    onSwipeDeleteWord = onSwipeDeleteWord,
                    onBackspace = onBackspace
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
                keyHeight = keyHeight,
                tactile3dEnabled = is3d,
                modifier = Modifier.weight(1.15f),
                onClick = onSymbolsTap
            )
            // Comma key placed in the former Emoji slot (left of Language/Spacebar)
            KeyButton(
                label = ",",
                palette = palette,
                corner = keyCorner,
                keyHeight = keyHeight,
                tactile3dEnabled = is3d,
                rootCoordinates = rootCoordinates,
                onPreviewChanged = onPreviewChanged,
                modifier = Modifier
                    .weight(0.78f)
                    .testTag("ime_comma_key"),
                onLongClick = if (!hideCfg.hideLongPressKeys) {
                    { onShowHiddenOptions(",", listOf(";", ":", "?", "!", "—", "৳")) }
                } else null,
                onClick = { onSymbolTap(",") }
            )
            if (!hideCfg.hideLanguageKey) {
                SpecialIconKey(
                    icon = Icons.Default.Language,
                    contentDescription = "Cycle user-selected languages",
                    palette = palette,
                    corner = keyCorner,
                    keyHeight = keyHeight,
                    isActive = uiState.activeLanguage == WordLanguage.BN,
                    tactile3dEnabled = is3d,
                    modifier = Modifier
                        .weight(0.85f)
                        .testTag("ime_language_key"),
                    onClick = onLanguageTap
                )
            }
            SpaceGlideKeyButton(
                label = when {
                    uiState.activeLanguage == WordLanguage.EN -> "English"
                    uiState.banglaMode == BanglaMode.AVRO -> "বাংলা • Avro"
                    uiState.banglaMode == BanglaMode.AVRO_EN_BN -> "বাংলিশ"
                    uiState.banglaMode == BanglaMode.BIJOY -> "বাংলা • বিজয়"
                    else -> "বিজয় Classic"
                },
                palette = palette,
                corner = keyCorner,
                keyHeight = keyHeight,
                overrideFont = overrideKeyFont ?: if (uiState.activeLanguage == WordLanguage.BN) BanglaBodyFontFamily else null,
                glideEnabled = ergoCfg.spacebarCursorGlideEnabled,
                tactile3dEnabled = is3d,
                modifier = Modifier
                    .weight(2.95f)
                    .testTag("ime_space_key"),
                onSpaceTap = onSpaceTap,
                onCursorGlide = onCursorGlide
            )
            // Emoji key beside Dari (।) and Period (.)
            if (!hideCfg.hideEmojiKey) {
                SpecialIconKey(
                    icon = Icons.Default.EmojiEmotions,
                    contentDescription = "Emoji picker",
                    palette = palette,
                    corner = keyCorner,
                    keyHeight = keyHeight,
                    isActive = false,
                    tactile3dEnabled = is3d,
                    modifier = Modifier
                        .weight(0.85f)
                        .testTag("ime_emoji_key"),
                    onClick = onEmojiPanelTap
                )
            }
            if (!hideCfg.hidePeriodKey) {
                KeyButton(
                    label = "।",
                    palette = palette,
                    corner = keyCorner,
                    keyHeight = keyHeight,
                    tactile3dEnabled = is3d,
                    overrideFont = BanglaBodyFontFamily,
                    rootCoordinates = rootCoordinates,
                    onPreviewChanged = onPreviewChanged,
                    modifier = Modifier
                        .weight(0.75f)
                        .testTag("ime_dari_key"),
                    onClick = {
                        if (isBijoyAny) onBijoyTap("।") else onSymbolTap("।")
                    }
                )
                KeyButton(
                    label = ".",
                    palette = palette,
                    corner = keyCorner,
                    keyHeight = keyHeight,
                    tactile3dEnabled = is3d,
                    rootCoordinates = rootCoordinates,
                    onPreviewChanged = onPreviewChanged,
                    modifier = Modifier
                        .weight(0.75f)
                        .testTag("ime_period_key"),
                    onLongClick = if (!hideCfg.hideLongPressKeys) {
                        { onShowHiddenOptions(".", listOf("?", "!", "…", ":", ";", "-")) }
                    } else null,
                    onClick = { onSymbolTap(".") }
                )
            }
            if (hideCfg.hideSuggestionBar) {
                SpecialIconKey(
                    icon = Icons.Default.Settings,
                    contentDescription = "Keyboard settings",
                    palette = palette,
                    corner = keyCorner,
                    keyHeight = keyHeight,
                    isActive = false,
                    tactile3dEnabled = is3d,
                    modifier = Modifier
                        .weight(1.0f)
                        .testTag("ime_bottom_settings_button"),
                    onClick = onOpenSettingsPanel
                )
            }
            if (hideCfg.hideSuggestionBar && !hideCfg.hideKeyboardDismissKey && onHideKeyboardClick != null) {
                SpecialIconKey(
                    icon = Icons.Default.KeyboardHide,
                    contentDescription = "Hide keyboard",
                    palette = palette,
                    corner = keyCorner,
                    keyHeight = keyHeight,
                    isActive = false,
                    tactile3dEnabled = is3d,
                    modifier = Modifier.weight(1.0f),
                    onClick = onHideKeyboardClick
                )
            }
            SpecialIconKey(
                icon = Icons.AutoMirrored.Filled.KeyboardReturn,
                contentDescription = "Enter",
                palette = palette,
                corner = keyCorner,
                keyHeight = keyHeight,
                isActive = true,
                tactile3dEnabled = is3d,
                modifier = Modifier.weight(1.5f),
                onClick = onEnterTap
            )
        }
    }
}

@Composable
private fun EmojiDrawerPanel(
    recentEmojis: List<String>,
    activeQuery: String = "",
    palette: KeyboardThemePalette,
    tactile3dEnabled: Boolean,
    onEmojiSelected: (String) -> Unit,
    onBackToAlpha: () -> Unit,
    onBackspace: () -> Unit
) {
    val recentTabId = "recent"
    var selectedCategoryId by remember {
        mutableStateOf(if (recentEmojis.isNotEmpty()) recentTabId else EmojiSuggestionEngine.categories.first().id)
    }
    var activeMoodId by remember { mutableStateOf<String?>(null) }

    val contextualMatches = remember(activeQuery) {
        EmojiSuggestionEngine.searchEmojis(activeQuery, limit = 16)
    }
    val selectedCategory = EmojiSuggestionEngine.categories.firstOrNull { it.id == selectedCategoryId }
    val activeMood = EmojiSuggestionEngine.moodFilters.firstOrNull { it.id == activeMoodId }
    val isKaomojiGrid = activeMood == null && selectedCategory?.isKaomoji == true
    val emojisToShow = when {
        activeMood != null -> activeMood.emojis
        selectedCategoryId == recentTabId -> recentEmojis
        else -> selectedCategory?.emojis ?: EmojiSuggestionEngine.categories.first().emojis
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        if (contextualMatches.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 5.dp)
                    .testTag("emoji_contextual_matches"),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(palette.primaryColor.copy(alpha = 0.16f))
                        .padding(horizontal = 7.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "\"${activeQuery.trim()}\"",
                        color = palette.primaryColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = BanglaBodyFontFamily,
                        maxLines = 1
                    )
                }
                contextualMatches.forEach { emoji ->
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.keyBgColor.copy(alpha = 0.72f))
                            .clickable { onEmojiSelected(emoji) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = emoji, fontSize = 18.sp)
                    }
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SpecialTextKey(
                label = "ABC",
                palette = palette,
                corner = 8.dp,
                keyHeight = 36.dp,
                tactile3dEnabled = tactile3dEnabled,
                modifier = Modifier.width(52.dp),
                onClick = onBackToAlpha
            )
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (recentEmojis.isNotEmpty()) {
                    val selected = activeMoodId == null && selectedCategoryId == recentTabId
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) palette.primaryColor else palette.specialKeyBgColor)
                            .clickable {
                                activeMoodId = null
                                selectedCategoryId = recentTabId
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .testTag("emoji_cat_recent")
                    ) {
                        Text(text = "🕒", fontSize = 15.sp)
                    }
                }
                EmojiSuggestionEngine.categories.forEach { cat ->
                    val selected = activeMoodId == null && cat.id == selectedCategoryId
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) palette.primaryColor else palette.specialKeyBgColor)
                            .clickable {
                                activeMoodId = null
                                selectedCategoryId = cat.id
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .testTag("emoji_cat_${cat.id}")
                    ) {
                        Text(
                            text = cat.icon,
                            color = if (cat.isKaomoji) {
                                if (selected) Color.White else palette.keyTextColor
                            } else {
                                Color.Unspecified
                            },
                            fontSize = if (cat.isKaomoji) 11.sp else 15.sp,
                            fontWeight = if (cat.isKaomoji) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
            RepeatBackspaceKey(
                palette = palette,
                corner = 8.dp,
                keyHeight = 36.dp,
                tactile3dEnabled = tactile3dEnabled,
                modifier = Modifier.width(50.dp),
                onBackspace = onBackspace
            )
        }

        // Quick Mood Filter Bar for instant Bangla mood emoji lookup
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(bottom = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EmojiSuggestionEngine.moodFilters.forEach { mood ->
                val selected = activeMoodId == mood.id
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (selected) palette.accentColor
                            else palette.keyBgColor.copy(alpha = 0.72f)
                        )
                        .border(
                            width = 1.dp,
                            color = if (selected) palette.accentColor else palette.keyTextColor.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp)
                        )
                        .clickable {
                            activeMoodId = if (selected) null else mood.id
                        }
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                        .testTag("emoji_mood_${mood.id}")
                ) {
                    Text(
                        text = mood.label,
                        color = if (selected) Color.White else palette.keyTextColor.copy(alpha = 0.9f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = BanglaBodyFontFamily
                    )
                }
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(if (isKaomojiGrid) 3 else 8),
            modifier = Modifier
                .fillMaxWidth()
                .height(164.dp),
            horizontalArrangement = Arrangement.spacedBy(if (isKaomojiGrid) 6.dp else 4.dp),
            verticalArrangement = Arrangement.spacedBy(if (isKaomojiGrid) 6.dp else 4.dp)
        ) {
            items(emojisToShow) { emoji ->
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isKaomojiGrid) palette.keyBgColor else Color.Transparent)
                        .clickable { onEmojiSelected(emoji) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = emoji,
                        color = if (isKaomojiGrid) palette.keyTextColor else Color.Unspecified,
                        fontSize = if (isKaomojiGrid) 13.sp else 21.sp,
                        fontWeight = if (isKaomojiGrid) FontWeight.Medium else FontWeight.Normal,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

