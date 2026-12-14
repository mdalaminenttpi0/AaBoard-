package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.SettingsInputComponent
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.BanglaMode
import com.example.data.CustomTheme
import com.example.data.KeyboardLanguageOption
import com.example.data.KeyboardSettings
import com.example.data.PresetKeyboardThemes
import com.example.data.WordLanguage
import com.example.engine.FirebaseGeminiTranslator
import com.example.engine.TextStyleEngine
import com.example.ime.BornoKeyboardView
import com.example.ime.KeyboardController
import com.example.ime.KeyboardPanelMode
import com.example.ime.KeyboardTextTarget
import com.example.ime.VoiceTypingManager
import com.example.ime.VoiceTypingState
import com.example.ui.BornoStudioViewModel
import com.example.ui.theme.BanglaBodyFontFamily

private data class ImeSetupStatus(
    val isEnabled: Boolean,
    val isSelected: Boolean
)

private fun readImeSetupStatus(context: Context): ImeSetupStatus {
    return runCatching {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            ?: return@runCatching ImeSetupStatus(isEnabled = false, isSelected = false)
        val enabled = runCatching {
            imm.enabledInputMethodList.any { it.packageName == context.packageName }
        }.getOrDefault(false)
        val defaultIme = runCatching {
            Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.DEFAULT_INPUT_METHOD
            ).orEmpty()
        }.getOrDefault("")
        val selected = defaultIme.startsWith("${context.packageName}/")
        ImeSetupStatus(isEnabled = enabled, isSelected = selected)
    }.getOrDefault(ImeSetupStatus(isEnabled = false, isSelected = false))
}

private fun hasRecordAudioPermission(context: Context): Boolean {
    return runCatching {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)
}

@Composable
fun StudioSandboxScreen(
    viewModel: BornoStudioViewModel,
    settings: KeyboardSettings,
    customThemes: List<CustomTheme>,
    activeTextStyleId: String,
    autoPromptMicPermission: Boolean,
    onMicPromptHandled: () -> Unit,
    onSaveWordClick: (word: String, language: WordLanguage) -> Unit,
    onNavigateToThemes: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var imeStatus by remember { mutableStateOf(readImeSetupStatus(context)) }
    var hasMicPermission by remember {
        mutableStateOf(hasRecordAudioPermission(context))
    }

    var pendingVoiceStartAfterGrant by remember { mutableStateOf(false) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (!granted) {
            pendingVoiceStartAfterGrant = false
        }
    }

    LaunchedEffect(autoPromptMicPermission) {
        if (autoPromptMicPermission) {
            if (!hasMicPermission) {
                runCatching { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }
            }
            onMicPromptHandled()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                imeStatus = readImeSetupStatus(context)
                hasMicPermission = hasRecordAudioPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var committedText by remember { mutableStateOf("") }
    var composingText by remember { mutableStateOf("") }
    var cursorIndex by remember { mutableStateOf(0) }

    val sandboxTarget = remember {
        object : KeyboardTextTarget {
            override fun setComposing(text: String) {
                composingText = text
            }

            override fun commitText(text: String) {
                val safeIdx = cursorIndex.coerceIn(0, committedText.length)
                committedText = committedText.substring(0, safeIdx) + text + committedText.substring(safeIdx)
                cursorIndex = safeIdx + text.length
                composingText = ""
            }

            override fun finishComposing() {
                if (composingText.isNotEmpty()) {
                    val safeIdx = cursorIndex.coerceIn(0, committedText.length)
                    committedText = committedText.substring(0, safeIdx) + composingText + committedText.substring(safeIdx)
                    cursorIndex = safeIdx + composingText.length
                    composingText = ""
                }
            }

            override fun deleteBeforeCursor(count: Int) {
                if (composingText.isNotEmpty()) {
                    val delLen = if (count == 1) {
                        com.example.engine.BackspaceDeletionHelper.computeSingleDeleteLength(composingText)
                    } else {
                        count.coerceAtMost(composingText.length)
                    }
                    composingText = composingText.dropLast(delLen.coerceAtMost(composingText.length))
                } else {
                    val safeIdx = cursorIndex.coerceIn(0, committedText.length)
                    if (safeIdx > 0) {
                        val removeCount = if (count == 1) {
                            com.example.engine.BackspaceDeletionHelper.computeSingleDeleteLength(
                                committedText.substring(0, safeIdx)
                            ).coerceAtLeast(1)
                        } else {
                            count
                        }.coerceAtMost(safeIdx)
                        committedText = committedText.removeRange(safeIdx - removeCount, safeIdx)
                        cursorIndex = safeIdx - removeCount
                    }
                }
            }

            override fun getCharBeforeCursor(): Char? {
                val safeIdx = cursorIndex.coerceIn(0, committedText.length)
                return composingText.lastOrNull() ?: committedText.getOrNull(safeIdx - 1)
            }

            override fun getTextBeforeCursor(count: Int): String {
                val safeIdx = cursorIndex.coerceIn(0, committedText.length)
                val prefix = committedText.substring(0, safeIdx) + composingText
                return if (prefix.length <= count) prefix else prefix.takeLast(count)
            }

            override fun moveCursor(delta: Int) {
                finishComposing()
                var idx = cursorIndex.coerceIn(0, committedText.length)
                val step = if (delta >= 0) 1 else -1
                repeat(kotlin.math.abs(delta)) {
                    val candidate = (idx + step).coerceIn(0, committedText.length)
                    idx = if (step > 0 && candidate < committedText.length && Character.isLowSurrogate(committedText[candidate])) {
                        (candidate + 1).coerceAtMost(committedText.length)
                    } else if (step < 0 && candidate > 0 && Character.isLowSurrogate(committedText[candidate])) {
                        (candidate - 1).coerceAtLeast(0)
                    } else {
                        candidate
                    }
                }
                cursorIndex = idx
            }

            override fun performEnterAction() {
                val safeIdx = cursorIndex.coerceIn(0, committedText.length)
                val inserted = composingText + "\n"
                committedText = committedText.substring(0, safeIdx) + inserted + committedText.substring(safeIdx)
                cursorIndex = safeIdx + inserted.length
                composingText = ""
            }
        }
    }

    val coroutineScope = rememberCoroutineScope()
    val translator = remember { FirebaseGeminiTranslator() }
    val controller = remember(viewModel, coroutineScope) {
        KeyboardController(
            cache = viewModel.cache,
            targetProvider = { sandboxTarget },
            onSaveWordToCloud = { word, language ->
                onSaveWordClick(word, language)
            },
            onSettingsSaved = { updated ->
                viewModel.updateSettings { updated }
            },
            scope = coroutineScope,
            translator = translator
        )
    }

    val voiceManager = remember(context) {
        VoiceTypingManager(context.applicationContext) { recognized ->
            controller.onVoiceResult(recognized)
        }
    }

    DisposableEffect(voiceManager) {
        onDispose { voiceManager.destroy() }
    }

    val dictState by viewModel.dictionaryState.collectAsState()
    val hideConfig by viewModel.hideConfig.collectAsState()
    val backgroundConfig by viewModel.backgroundConfig.collectAsState()
    val ergonomicsConfig by viewModel.ergonomicsConfig.collectAsState()
    val clipboardHistory by viewModel.clipboardHistory.collectAsState()
    val customTextStyles by viewModel.customTextStyles.collectAsState()
    LaunchedEffect(
        settings,
        customThemes,
        dictState,
        activeTextStyleId,
        customTextStyles,
        hideConfig,
        backgroundConfig,
        ergonomicsConfig,
        clipboardHistory
    ) {
        controller.syncFromCache()
    }

    var isKeyboardVisible by remember { mutableStateOf(true) }
    val keyboardState by controller.uiState.collectAsState()
    val voiceState by voiceManager.state.collectAsState()
    LaunchedEffect(hasMicPermission, pendingVoiceStartAfterGrant) {
        if (hasMicPermission) {
            voiceManager.dismissError()
            if (pendingVoiceStartAfterGrant) {
                pendingVoiceStartAfterGrant = false
                voiceManager.startListening(keyboardState.activeLanguage)
            }
        }
    }
    val palette = remember(settings, customThemes) {
        PresetKeyboardThemes.resolvePalette(settings, customThemes)
    }
    val activeStyle = remember(keyboardState.activeTextStyleId, customTextStyles) {
        TextStyleEngine.findStyle(keyboardState.activeTextStyleId)
    }
    val sandboxFontFamily = activeStyle?.resolveFontFamily() ?: BanglaBodyFontFamily

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                ),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Keyboard,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.ime_status_title),
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        val badgeColor = when {
                            imeStatus.isSelected -> MaterialTheme.colorScheme.secondary
                            imeStatus.isEnabled -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.tertiary
                        }
                        val badgeText = when {
                            imeStatus.isSelected -> stringResource(R.string.ime_ready_badge)
                            imeStatus.isEnabled -> stringResource(R.string.ime_enabled_badge)
                            else -> stringResource(R.string.ime_disabled_badge)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(badgeColor.copy(alpha = 0.16f))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = badgeText,
                                color = badgeColor,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                                }
                            },
                            enabled = !imeStatus.isEnabled,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("enable_ime_button")
                        ) {
                            Icon(
                                imageVector = if (imeStatus.isEnabled) Icons.Default.CheckCircle else Icons.Default.SettingsInputComponent,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (imeStatus.isEnabled) "Enabled" else stringResource(R.string.ime_enable_action),
                                maxLines = 1
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                                    imm?.showInputMethodPicker()
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("select_ime_button")
                        ) {
                            Text(
                                text = if (imeStatus.isSelected) "Active" else stringResource(R.string.ime_select_action),
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val enabledLanguages = keyboardState.ergonomicsConfig.enabledLanguages
                    .ifEmpty { KeyboardLanguageOption.entries }
                enabledLanguages.forEach { option ->
                    val tag = when (option) {
                        KeyboardLanguageOption.ENGLISH -> "sandbox_lang_en"
                        KeyboardLanguageOption.AVRO -> "sandbox_lang_avro"
                        KeyboardLanguageOption.BANGLISH -> "sandbox_lang_avro_en_bn"
                        KeyboardLanguageOption.BIJOY -> "sandbox_lang_bijoy"
                        KeyboardLanguageOption.BIJOY_CLASSIC -> "sandbox_lang_bijoy_classic"
                    }
                    val chipText = when (option) {
                        KeyboardLanguageOption.ENGLISH -> "English"
                        KeyboardLanguageOption.AVRO -> "বাংলা Avro"
                        KeyboardLanguageOption.BANGLISH -> "বাংলিশ"
                        KeyboardLanguageOption.BIJOY -> "বিজয় Unicode"
                        KeyboardLanguageOption.BIJOY_CLASSIC -> "বিজয় Classic"
                    }
                    FilterChip(
                        selected = option.matches(keyboardState.activeLanguage, keyboardState.banglaMode),
                        onClick = {
                            if (option.banglaMode != null) {
                                viewModel.setBanglaMode(option.banglaMode)
                            }
                            controller.selectLanguageOption(option)
                        },
                        label = { Text(chipText, fontFamily = BanglaBodyFontFamily) },
                        modifier = Modifier.testTag(tag)
                    )
                }
            }

            if (!hasMicPermission) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.voice_mic_permission_needed),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary
                            ),
                            modifier = Modifier.testTag("grant_mic_permission_button")
                        ) {
                            Text(
                                text = stringResource(R.string.voice_grant_mic),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            }

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                        RoundedCornerShape(20.dp)
                    )
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(R.string.sandbox_title),
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(Modifier.width(8.dp))
                            SuggestionChip(
                                onClick = {
                                    controller.setPanelMode(
                                        if (keyboardState.panelMode == KeyboardPanelMode.STYLES) {
                                            KeyboardPanelMode.ALPHA
                                        } else {
                                            KeyboardPanelMode.STYLES
                                        }
                                    )
                                },
                                icon = {
                                    Icon(
                                        imageVector = Icons.Default.AutoAwesome,
                                        contentDescription = "Choose font style",
                                        modifier = Modifier.size(14.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        text = activeStyle?.name ?: "Style: Normal",
                                        fontFamily = BanglaBodyFontFamily,
                                        maxLines = 1
                                    )
                                }
                            )
                            Spacer(Modifier.width(6.dp))
                            SuggestionChip(
                                onClick = {
                                    isKeyboardVisible = true
                                    controller.toggleTranslatePanel()
                                },
                                icon = {
                                    Icon(
                                        imageVector = Icons.Default.Translate,
                                        contentDescription = "Open live translator",
                                        modifier = Modifier.size(14.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        text = "অনুবাদ",
                                        fontFamily = BanglaBodyFontFamily,
                                        maxLines = 1
                                    )
                                },
                                modifier = Modifier.testTag("sandbox_translate_chip")
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val lastWord = (composingText.ifBlank {
                                committedText.trim().split(Regex("\\s+")).lastOrNull().orEmpty()
                            }).trim()
                            if (lastWord.isNotEmpty()) {
                                SuggestionChip(
                                    onClick = { onSaveWordClick(lastWord, keyboardState.activeLanguage) },
                                    icon = {
                                        Icon(
                                            imageVector = Icons.Default.BookmarkAdd,
                                            contentDescription = "Save word",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = "Save",
                                            fontFamily = BanglaBodyFontFamily,
                                            maxLines = 1
                                        )
                                    }
                                )
                            }
                            if (committedText.isNotEmpty() || composingText.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        val safeIdx = cursorIndex.coerceIn(0, committedText.length)
                                        val full = committedText.substring(0, safeIdx) +
                                            composingText +
                                            committedText.substring(safeIdx)
                                        runCatching {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            cm?.setPrimaryClip(ClipData.newPlainText("AA keyboard", full))
                                        }
                                        viewModel.addClipboardText(full)
                                    },
                                    modifier = Modifier.testTag("sandbox_copy_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = "Copy sandbox text to clipboard"
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        committedText = ""
                                        composingText = ""
                                        cursorIndex = 0
                                        controller.resetSession()
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Clear,
                                        contentDescription = "Clear sandbox text"
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(104.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                            .padding(12.dp)
                            .testTag("sandbox_output_box")
                    ) {
                        if (committedText.isEmpty() && composingText.isEmpty()) {
                            Text(
                                text = stringResource(R.string.sandbox_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            val safeIdx = cursorIndex.coerceIn(0, committedText.length)
                            val beforeCursor = committedText.substring(0, safeIdx)
                            val afterCursor = committedText.substring(safeIdx)
                            val displayAnnotated = buildAnnotatedString {
                                append(beforeCursor)
                                if (composingText.isNotEmpty()) {
                                    withStyle(
                                        SpanStyle(
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold,
                                            textDecoration = TextDecoration.Underline
                                        )
                                    ) {
                                        append(composingText)
                                    }
                                }
                                withStyle(
                                    SpanStyle(
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                ) {
                                    append("|")
                                }
                                append(afterCursor)
                            }
                            var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
                            Text(
                                text = displayAnnotated,
                                style = MaterialTheme.typography.bodyLarge,
                                fontFamily = sandboxFontFamily,
                                color = MaterialTheme.colorScheme.onSurface,
                                onTextLayout = { textLayoutResult = it },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pointerInput(committedText, composingText, cursorIndex) {
                                        detectTapGestures { tapOffset ->
                                            val layout = textLayoutResult ?: return@detectTapGestures
                                            val rawCharIdx = layout.getOffsetForPosition(tapOffset)
                                            // Commit active composing first so cursor placement stays exact
                                            val currentSafe = cursorIndex.coerceIn(0, committedText.length)
                                            val pipeIndex = currentSafe + composingText.length
                                            val adjustedIdx = if (rawCharIdx > pipeIndex) rawCharIdx - 1 else rawCharIdx
                                            if (composingText.isNotEmpty()) {
                                                sandboxTarget.finishComposing()
                                                controller.onExternalSelectionChanged()
                                            }
                                            cursorIndex = adjustedIdx.coerceIn(0, committedText.length)
                                        }
                                    }
                            )
                        }

                        if (keyboardState.composingRaw.isNotEmpty() &&
                            keyboardState.activeLanguage == WordLanguage.BN &&
                            (keyboardState.banglaMode == BanglaMode.AVRO || keyboardState.banglaMode == BanglaMode.AVRO_EN_BN)
                        ) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "${keyboardState.composingRaw} → ${keyboardState.composingDisplay}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontFamily = sandboxFontFamily
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    val safeCountIdx = cursorIndex.coerceIn(0, committedText.length)
                    val totalText = (
                        committedText.substring(0, safeCountIdx) +
                            composingText +
                            committedText.substring(safeCountIdx)
                        ).trim()
                    val wordCount = if (totalText.isEmpty()) 0 else totalText.split(Regex("\\s+")).size
                    val charCount = committedText.length + composingText.length
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "$wordCount words • $charCount chars",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("sandbox_metrics_label")
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf("আসসালামু আলাইকুম", "আমি বাংলায় লিখছি", "AA keyboard!").forEach { sample ->
                                SuggestionChip(
                                    onClick = { controller.onQuickPhraseTap(sample) },
                                    label = {
                                        Text(
                                            text = sample,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = BanglaBodyFontFamily
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (isKeyboardVisible) {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = palette.surfaceColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .border(
                            1.dp,
                            palette.primaryColor.copy(alpha = 0.35f),
                            RoundedCornerShape(20.dp)
                        )
                ) {
                    BornoKeyboardView(
                        uiState = keyboardState,
                        voiceState = voiceState,
                        palette = palette,
                        controller = controller,
                        onVoiceTap = {
                            when (val current = voiceState) {
                                is VoiceTypingState.Listening -> voiceManager.finishListening()
                                is VoiceTypingState.LoadingModel -> voiceManager.stopListening()
                                is VoiceTypingState.DownloadingModel -> voiceManager.cancelActiveDownload(current.language)
                                else -> {
                                    if (!hasMicPermission) {
                                        pendingVoiceStartAfterGrant = true
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    } else {
                                        voiceManager.startListening(keyboardState.activeLanguage)
                                    }
                                }
                            }
                        },
                        onRequestMicPermissionClick = {
                            pendingVoiceStartAfterGrant = true
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        onHideKeyboardClick = {
                            voiceManager.stopListening()
                            controller.resetSession()
                            isKeyboardVisible = false
                        },
                        onOpenStudioThemesClick = onNavigateToThemes,
                        onCopyTranslatedText = { translated ->
                            runCatching {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("AA keyboard Translation", translated))
                            }
                            viewModel.addClipboardText(translated)
                        },
                        onDownloadVoiceModelClick = { lang ->
                            voiceManager.downloadModelAndListen(lang)
                        },
                        onCancelVoiceDownloadClick = { lang ->
                            voiceManager.cancelActiveDownload(lang)
                        },
                        onDismissVoiceStatusClick = {
                            voiceManager.dismissError()
                        }
                    )
                }
            } else {
                OutlinedButton(
                    onClick = {
                        controller.resetSession()
                        isKeyboardVisible = true
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("show_sandbox_keyboard_button")
                ) {
                    Icon(Icons.Default.Keyboard, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Show AA keyboard")
                }
            }
        }
    }
}
