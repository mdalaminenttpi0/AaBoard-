package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import com.example.R
import com.example.data.BanglaMode
import com.example.data.DataTransferManager
import com.example.data.KeyboardHeightPreset
import com.example.data.KeyboardLanguageOption
import com.example.data.KeyboardSettings
import com.example.data.OneHandedMode
import com.example.data.SuggestionCorrectionLevel
import com.example.data.WordLanguage
import com.example.engine.StyleCategory
import com.example.ime.OfflineModelDownloadState
import com.example.ime.OfflineVoiceModelManager
import com.example.ui.BornoStudioViewModel
import com.example.ui.theme.BanglaBodyFontFamily
import com.example.ui.auth.onGoogleSignInClicked
import com.example.ui.auth.signOut
import com.google.firebase.auth.FirebaseUser
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    viewModel: BornoStudioViewModel,
    settings: KeyboardSettings,
    currentUser: FirebaseUser?,
    onSignedOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val hideConfig by viewModel.hideConfig.collectAsState()
    val ergonomicsConfig by viewModel.ergonomicsConfig.collectAsState()
    val clipboardHistory by viewModel.clipboardHistory.collectAsState()
    val customTextStyles by viewModel.customTextStyles.collectAsState()
    val transferBusyMessage by viewModel.transferBusyMessage.collectAsState()
    val offlineModelManager = remember(context) { OfflineVoiceModelManager.get(context) }
    val offlineModelStates by offlineModelManager.states.collectAsState()

    var selectedFontTransferCategory by remember { mutableStateOf(StyleCategory.BANGLA) }
    var pendingVoiceTransferLang by remember { mutableStateOf(WordLanguage.BN) }

    val exportClipboardLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) viewModel.exportPinnedClipboard(context, uri)
    }
    val importClipboardLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importPinnedClipboard(context, uri)
    }
    val exportFontStylesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.exportFontStylesByLanguage(context, uri, selectedFontTransferCategory)
        }
    }
    val importFontStylesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importFontStylesByLanguage(context, uri, selectedFontTransferCategory)
        }
    }
    val exportVoiceModelLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            viewModel.exportOfflineVoiceModel(context, uri, pendingVoiceTransferLang)
        }
    }
    val importVoiceModelLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importOfflineVoiceModel(context, uri, pendingVoiceTransferLang)
        }
    }

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // User Language Choice Card
            Text(
                text = "পছন্দের ভাষা নির্বাচন করুন (Choose Languages)",
                style = MaterialTheme.typography.titleMedium,
                fontFamily = BanglaBodyFontFamily
            )
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                ),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                val enabledLangs = ergonomicsConfig.enabledLanguages.ifEmpty { KeyboardLanguageOption.entries }
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "আপনার পছন্দ অনুযায়ী ভাষা চালু বা বন্ধ রাখুন। কীবোর্ডের 🌐 বাটনে শুধু নির্বাচিত ভাষাগুলোই পরিবর্তন হবে (কমপক্ষে ১টি রাখতে হবে)।",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontFamily = BanglaBodyFontFamily
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        KeyboardLanguageOption.entries.forEach { option ->
                            val isSelected = option in enabledLangs
                            FilterChip(
                                selected = isSelected,
                                onClick = { viewModel.toggleEnabledLanguage(option) },
                                leadingIcon = if (isSelected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else null,
                                label = { Text(option.label, fontFamily = BanglaBodyFontFamily) },
                                modifier = Modifier.testTag("settings_enable_lang_${option.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            // Bangla Layout Mode Card
            Text("Bangla Typing Engine", style = MaterialTheme.typography.titleMedium)
            BanglaMode.entries.forEach { mode ->
                val selected = settings.safeBanglaMode() == mode
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = if (selected) 2.dp else 0.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                            shape = RoundedCornerShape(16.dp)
                        )
                        .clickable { viewModel.setBanglaMode(mode) }
                        .testTag("bangla_mode_${mode.name.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = { viewModel.setBanglaMode(mode) }
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(mode.label, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = mode.subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Smart Typing Features
            Text("Intelligence & Feedback", style = MaterialTheme.typography.titleMedium)
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                ),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SettingToggleRow(
                        title = "অটো-কারেকশন (Auto-Correct)",
                        subtitle = if (settings.autoCorrectEnabled) {
                            "চালু আছে — স্পেস চাপলে বানান স্বয়ংক্রিয়ভাবে ঠিক হবে"
                        } else {
                            "বন্ধ আছে — আপনি চালু না করলে কোনো শব্দ স্বয়ংক্রিয়ভাবে পরিবর্তন হবে না"
                        },
                        checked = settings.autoCorrectEnabled,
                        tag = "toggle_auto_correct",
                        onCheckedChange = { checked ->
                            viewModel.updateSettings { it.copy(autoCorrectEnabled = checked) }
                        }
                    )
                    Text(
                        text = "সাজেশন / কারেকশন মাত্রা (Suggestion Level)",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SuggestionCorrectionLevel.entries.forEach { level ->
                            FilterChip(
                                selected = ergonomicsConfig.suggestionLevel == level,
                                onClick = {
                                    viewModel.updateErgonomicsConfig { it.copy(suggestionLevel = level) }
                                },
                                label = { Text("${level.bnLabel} (${level.label})") },
                                modifier = Modifier.testTag("suggestion_level_${level.name.lowercase()}")
                            )
                        }
                    }
                    SettingToggleRow(
                        title = "Quick Emoji Suggestions Bar",
                        subtitle = "Hidden by default — show emoji bar under suggestions",
                        checked = !hideConfig.hideQuickEmojiBar && settings.emojiSuggestionsEnabled,
                        tag = "toggle_emoji_suggestions",
                        onCheckedChange = { checked ->
                            viewModel.updateHideConfig { it.copy(hideQuickEmojiBar = !checked) }
                            if (checked && !settings.emojiSuggestionsEnabled) {
                                viewModel.updateSettings { it.copy(emojiSuggestionsEnabled = true) }
                            }
                        }
                    )
                    SettingToggleRow(
                        title = "Voice Typing Button",
                        subtitle = "Show quick microphone dictation on the suggestion strip",
                        checked = settings.voiceTypingEnabled,
                        tag = "toggle_voice_typing",
                        onCheckedChange = { checked ->
                            viewModel.updateSettings { it.copy(voiceTypingEnabled = checked) }
                        }
                    )
                    SettingToggleRow(
                        title = "Haptic Keypress Feedback",
                        subtitle = "Subtle tactile vibration on every key tap",
                        checked = settings.hapticEnabled,
                        tag = "toggle_haptic",
                        onCheckedChange = { checked ->
                            viewModel.updateSettings { it.copy(hapticEnabled = checked) }
                        }
                    )

                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Keycap Corner Radius: ${settings.keyCornerRadiusDp} dp",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Slider(
                        value = settings.keyCornerRadiusDp.toFloat(),
                        onValueChange = { value ->
                            val dp = value.roundToInt().toLong().coerceIn(2L, 22L)
                            viewModel.updateSettings { it.copy(keyCornerRadiusDp = dp) }
                        },
                        valueRange = 2f..22f
                    )
                }
            }

            // Upgraded Ergonomics & Pro Features
            Text("Keyboard Size & Pro Typing", style = MaterialTheme.typography.titleMedium)
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                ),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Keyboard Height", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        KeyboardHeightPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = ergonomicsConfig.heightPreset == preset,
                                onClick = {
                                    viewModel.updateErgonomicsConfig { it.copy(heightPreset = preset) }
                                },
                                label = { Text(preset.label) },
                                modifier = Modifier.testTag("height_preset_${preset.name.lowercase()}")
                            )
                        }
                    }

                    Text("One-Handed Layout", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OneHandedMode.entries.forEach { mode ->
                            FilterChip(
                                selected = ergonomicsConfig.oneHandedMode == mode,
                                onClick = {
                                    viewModel.updateErgonomicsConfig { it.copy(oneHandedMode = mode) }
                                },
                                label = { Text(mode.label) },
                                modifier = Modifier.testTag("one_handed_${mode.name.lowercase()}")
                            )
                        }
                    }

                    SettingToggleRow(
                        title = "3D Tactile Keycaps",
                        subtitle = "Sculpted 3D keycaps with depth skirt, bevel highlight, and press travel",
                        checked = ergonomicsConfig.tactile3dKeysEnabled,
                        tag = "toggle_3d_keys",
                        onCheckedChange = { checked ->
                            viewModel.updateErgonomicsConfig { it.copy(tactile3dKeysEnabled = checked) }
                        }
                    )
                    SettingToggleRow(
                        title = "Key Press Preview Popup",
                        subtitle = "Show floating magnified character bubble above pressed keys",
                        checked = ergonomicsConfig.keyPreviewPopupEnabled,
                        tag = "toggle_key_preview",
                        onCheckedChange = { checked ->
                            viewModel.updateErgonomicsConfig { it.copy(keyPreviewPopupEnabled = checked) }
                        }
                    )
                    SettingToggleRow(
                        title = "Spacebar Cursor Glide",
                        subtitle = "Swipe left or right across the spacebar to move the cursor",
                        checked = ergonomicsConfig.spacebarCursorGlideEnabled,
                        tag = "toggle_space_glide",
                        onCheckedChange = { checked ->
                            viewModel.updateErgonomicsConfig { it.copy(spacebarCursorGlideEnabled = checked) }
                        }
                    )
                    SettingToggleRow(
                        title = "Double-Space Period / Dari",
                        subtitle = "এক সেকেন্ডের ১/৩ সময়ের (০.৩৩ সে.) মধ্যে ডাবল-স্পেস দিলে । / . হবে, নাহলে সাধারণ স্পেস",
                        checked = ergonomicsConfig.doubleSpacePunctuationEnabled,
                        tag = "toggle_double_space",
                        onCheckedChange = { checked ->
                            viewModel.updateErgonomicsConfig { it.copy(doubleSpacePunctuationEnabled = checked) }
                        }
                    )
                }
            }

            // All Hide-Key Controls
            Text("Hide Keys & Toolbar Controls", style = MaterialTheme.typography.titleMedium)
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                ),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SettingToggleRow(
                        title = "Hide Quick Emoji Bar",
                        subtitle = "Keep the quick emoji strip hidden while typing",
                        checked = hideConfig.hideQuickEmojiBar,
                        tag = "toggle_hide_quick_emoji",
                        onCheckedChange = { v -> viewModel.updateHideConfig { it.copy(hideQuickEmojiBar = v) } }
                    )
                    SettingToggleRow(
                        title = "Hide Bangla Vowels (অআ) Key",
                        subtitle = "Hide the অআ vowel strip toggle from the Bangla toolbar",
                        checked = hideConfig.hideBanglaVowelsKey,
                        tag = "toggle_hide_bangla_vowels",
                        onCheckedChange = { v -> viewModel.updateHideConfig { it.copy(hideBanglaVowelsKey = v) } }
                    )
                    SettingToggleRow(
                        title = "Hide Translate Key",
                        subtitle = "Hide the live Translate & AI Rewrite toolbar button",
                        checked = hideConfig.hideTranslateKey,
                        tag = "toggle_hide_translate_key",
                        onCheckedChange = { v -> viewModel.updateHideConfig { it.copy(hideTranslateKey = v) } }
                    )
                    SettingToggleRow(
                        title = "Hide Suggestion Toolbar",
                        subtitle = "Hide top suggestion & mode bar for compact layout",
                        checked = hideConfig.hideSuggestionBar,
                        tag = "toggle_hide_suggestion_bar",
                        onCheckedChange = { v -> viewModel.updateHideConfig { it.copy(hideSuggestionBar = v) } }
                    )
                    SettingToggleRow(
                        title = "Hide Close Keyboard Key",
                        subtitle = "Hide the keyboard dismiss (▼) button",
                        checked = hideConfig.hideKeyboardDismissKey,
                        tag = "toggle_hide_dismiss_key",
                        onCheckedChange = { v -> viewModel.updateHideConfig { it.copy(hideKeyboardDismissKey = v) } }
                    )
                    SettingToggleRow(
                        title = "Hide Voice Mic Key",
                        subtitle = "Hide the voice typing microphone button",
                        checked = hideConfig.hideVoiceKey,
                        tag = "toggle_hide_voice_key",
                        onCheckedChange = { v -> viewModel.updateHideConfig { it.copy(hideVoiceKey = v) } }
                    )
                    SettingToggleRow(
                        title = "Hide Emoji Picker Key",
                        subtitle = "Hide the smiley emoji panel key beside Space",
                        checked = hideConfig.hideEmojiKey,
                        tag = "toggle_hide_emoji_key",
                        onCheckedChange = { v -> viewModel.updateHideConfig { it.copy(hideEmojiKey = v) } }
                    )
                    SettingToggleRow(
                        title = "Hide Font Styles (Aa) Key",
                        subtitle = "Hide the Aa style drawer button from the bar",
                        checked = hideConfig.hideStylesKey,
                        tag = "toggle_hide_styles_key",
                        onCheckedChange = { v -> viewModel.updateHideConfig { it.copy(hideStylesKey = v) } }
                    )
                    SettingToggleRow(
                        title = "Hide Language Switch (🌐) Key",
                        subtitle = "Hide the English/Bangla globe key beside Space",
                        checked = hideConfig.hideLanguageKey,
                        tag = "toggle_hide_language_key",
                        onCheckedChange = { v -> viewModel.updateHideConfig { it.copy(hideLanguageKey = v) } }
                    )
                    SettingToggleRow(
                        title = "Hide Period (। / .) Key",
                        subtitle = "Hide the punctuation key right of Spacebar",
                        checked = hideConfig.hidePeriodKey,
                        tag = "toggle_hide_period_key",
                        onCheckedChange = { v -> viewModel.updateHideConfig { it.copy(hidePeriodKey = v) } }
                    )
                    SettingToggleRow(
                        title = "Hide Number Row",
                        subtitle = "Hide the top 1–0 / ১–০ number row on the main keyboard",
                        checked = hideConfig.hideNumberRow,
                        tag = "toggle_hide_number_row",
                        onCheckedChange = { v -> viewModel.updateHideConfig { it.copy(hideNumberRow = v) } }
                    )
                    SettingToggleRow(
                        title = "Hide Keycap Secondary Hints",
                        subtitle = "Hide small numbers & phonetic hints on letter keys",
                        checked = hideConfig.hideKeyHints,
                        tag = "toggle_hide_key_hints",
                        onCheckedChange = { v -> viewModel.updateHideConfig { it.copy(hideKeyHints = v) } }
                    )
                    SettingToggleRow(
                        title = "Disable Long-Press Hidden Keys",
                        subtitle = "Disable hidden numbers & symbols on long press",
                        checked = hideConfig.hideLongPressKeys,
                        tag = "toggle_hide_long_press",
                        onCheckedChange = { v -> viewModel.updateHideConfig { it.copy(hideLongPressKeys = v) } }
                    )

                    OutlinedButton(
                        onClick = { viewModel.resetHideConfig() },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reset_hide_keys_button")
                    ) {
                        Text("Restore Default Key Visibility")
                    }
                }
            }

            // Self-Contained Offline Voice Engine & Model Manager Card
            Text(
                text = "অফলাইন ভয়েস ইঞ্জিন (Google ছাড়াই)",
                style = MaterialTheme.typography.titleMedium,
                fontFamily = BanglaBodyFontFamily
            )
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                ),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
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
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "নিজস্ব অফলাইন ভয়েস মডেল (Sherpa-ONNX)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontFamily = BanglaBodyFontFamily
                                )
                                Text(
                                    text = if (hasMicPermission) {
                                        "মাইক্রোফোন অনুমতি চালু আছে • একবার ডাউনলোড করলে ইন্টারনেট ছাড়াই চলবে"
                                    } else {
                                        "ভয়েস টাইপিংয়ের জন্য মাইক্রোফোন অনুমতি প্রয়োজন"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontFamily = BanglaBodyFontFamily
                                )
                            }
                        }
                        if (!hasMicPermission) {
                            Button(onClick = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }) {
                                Text("Allow")
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                    listOf(WordLanguage.BN, WordLanguage.EN).forEach { lang ->
                        val spec = OfflineVoiceModelManager.specFor(lang)
                        val dlState = offlineModelStates[lang] ?: OfflineModelDownloadState.NotDownloaded

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = spec.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontFamily = BanglaBodyFontFamily
                                    )
                                    Text(
                                        text = when (dlState) {
                                            is OfflineModelDownloadState.Ready ->
                                                "অফলাইন প্রস্তুত (${dlState.sizeLabel}) • ইন্টারনেট ছাড়াই কাজ করবে"
                                            is OfflineModelDownloadState.Downloading ->
                                                "ডাউনলোড হচ্ছে: ${dlState.detailLabel}"
                                            is OfflineModelDownloadState.Error -> dlState.message
                                            OfflineModelDownloadState.NotDownloaded ->
                                                "${spec.subtitle} (${spec.sizeLabel})"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (dlState is OfflineModelDownloadState.Error) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        fontFamily = BanglaBodyFontFamily
                                    )
                                }

                                when (dlState) {
                                    is OfflineModelDownloadState.Ready -> {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Default.CheckCircle,
                                                contentDescription = "Offline model ready",
                                                tint = MaterialTheme.colorScheme.secondary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            IconButton(
                                                onClick = { offlineModelManager.deleteModel(lang) },
                                                modifier = Modifier.testTag("delete_offline_voice_${lang.name.lowercase()}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Delete,
                                                    contentDescription = "Delete offline voice model",
                                                    tint = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                    }

                                    is OfflineModelDownloadState.Downloading -> {
                                        OutlinedButton(
                                            onClick = { offlineModelManager.cancelDownload(lang) },
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.testTag("cancel_offline_voice_${lang.name.lowercase()}")
                                        ) {
                                            Text("বাতিল", fontFamily = BanglaBodyFontFamily)
                                        }
                                    }

                                    else -> {
                                        Button(
                                            onClick = { offlineModelManager.downloadModel(lang) },
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.testTag("download_offline_voice_${lang.name.lowercase()}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Download,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(
                                                text = if (lang == WordLanguage.BN) "ডাউনলোড" else "Download",
                                                fontFamily = BanglaBodyFontFamily
                                            )
                                        }
                                    }
                                }
                            }

                            if (dlState is OfflineModelDownloadState.Downloading) {
                                LinearProgressIndicator(
                                    progress = { dlState.progress.coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Import & Export Center (Pinned Clipboard, Language Font Styles, Sherpa-ONNX Offline Voice)
            val isTransferBusy = transferBusyMessage != null
            val pinnedClipboardCount = remember(clipboardHistory) {
                clipboardHistory.count { it.isPinned }
            }
            val customStyleCountForSelectedLang = remember(customTextStyles, selectedFontTransferCategory) {
                customTextStyles.count { it.category == selectedFontTransferCategory }
            }

            Text(
                text = "ইমপোর্ট ও এক্সপোর্ট (Import & Export)",
                style = MaterialTheme.typography.titleMedium,
                fontFamily = BanglaBodyFontFamily
            )
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                ),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (transferBusyMessage != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = transferBusyMessage.orEmpty(),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontFamily = BanglaBodyFontFamily
                            )
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                            )
                        }
                    }

                    // 1. Pinned Clipboard ONLY
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.ContentPaste,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "ক্লিপবোর্ড (শুধুমাত্র পিন করা আইটেম)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontFamily = BanglaBodyFontFamily
                                )
                                Text(
                                    text = "বর্তমানে ${pinnedClipboardCount}টি পিন করা আইটেম আছে • পিন না করা আইটেম এক্সপোর্ট হবে না",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontFamily = BanglaBodyFontFamily
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    exportClipboardLauncher.launch("aa_keyboard_pinned_clipboard.json")
                                },
                                enabled = !isTransferBusy && pinnedClipboardCount > 0,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("export_pinned_clipboard_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FileUpload,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("এক্সপোর্ট", fontFamily = BanglaBodyFontFamily)
                            }
                            Button(
                                onClick = {
                                    importClipboardLauncher.launch(
                                        arrayOf("application/json", "text/plain", "*/*")
                                    )
                                },
                                enabled = !isTransferBusy,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("import_pinned_clipboard_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FileDownload,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("ইমপোর্ট", fontFamily = BanglaBodyFontFamily)
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                    // 2. Font Styles by Language
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.FontDownload,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "ফন্ট স্টাইল (ভাষা অনুযায়ী)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontFamily = BanglaBodyFontFamily
                                )
                                Text(
                                    text = "${DataTransferManager.languageDisplayName(selectedFontTransferCategory)} ভাষায় কাস্টম ফন্ট: ${customStyleCountForSelectedLang}টি • .json প্যাক অথবা .ttf/.otf ফন্ট ইমপোর্ট করুন",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontFamily = BanglaBodyFontFamily
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StyleCategory.entries.forEach { category ->
                                val countForCat = customTextStyles.count { it.category == category }
                                FilterChip(
                                    selected = selectedFontTransferCategory == category,
                                    onClick = { selectedFontTransferCategory = category },
                                    label = {
                                        val langLabel = DataTransferManager.languageDisplayName(category)
                                        Text(
                                            text = if (countForCat > 0) "$langLabel ($countForCat)" else langLabel,
                                            fontFamily = BanglaBodyFontFamily
                                        )
                                    },
                                    modifier = Modifier.testTag("transfer_font_lang_${category.name.lowercase()}")
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    exportFontStylesLauncher.launch(
                                        DataTransferManager.suggestedFontExportFileName(selectedFontTransferCategory)
                                    )
                                },
                                enabled = !isTransferBusy,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("export_font_styles_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FileUpload,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("এক্সপোর্ট (.json)", fontFamily = BanglaBodyFontFamily)
                            }
                            Button(
                                onClick = {
                                    importFontStylesLauncher.launch(
                                        arrayOf(
                                            "application/json",
                                            "font/ttf",
                                            "font/otf",
                                            "application/x-font-ttf",
                                            "application/octet-stream",
                                            "*/*"
                                        )
                                    )
                                },
                                enabled = !isTransferBusy,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("import_font_styles_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FileDownload,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("ইমপোর্ট", fontFamily = BanglaBodyFontFamily)
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                    // 3. Offline Voice Model (Sherpa-ONNX) by Language
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "অফলাইন ভয়েস মডেল (Sherpa-ONNX)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontFamily = BanglaBodyFontFamily
                                )
                                Text(
                                    text = "ডাউনলোড করা মডেল .zip হিসেবে ব্যাকআপ করুন অথবা অন্য ফোন থেকে সরাসরি ইমপোর্ট করুন",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontFamily = BanglaBodyFontFamily
                                )
                            }
                        }

                        listOf(WordLanguage.BN, WordLanguage.EN).forEach { lang ->
                            val dlState = offlineModelStates[lang] ?: OfflineModelDownloadState.NotDownloaded
                            val isReady = dlState is OfflineModelDownloadState.Ready
                            val langTitle = if (lang == WordLanguage.BN) "বাংলা ভয়েস মডেল" else "English Voice Model"

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = if (isReady) "$langTitle • প্রস্তুত" else "$langTitle • ডাউনলোড করা নেই",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isReady) {
                                        MaterialTheme.colorScheme.secondary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    fontFamily = BanglaBodyFontFamily
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            pendingVoiceTransferLang = lang
                                            exportVoiceModelLauncher.launch(
                                                DataTransferManager.suggestedVoiceExportFileName(lang)
                                            )
                                        },
                                        enabled = !isTransferBusy && isReady,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("export_offline_voice_${lang.name.lowercase()}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.FileUpload,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text("এক্সপোর্ট (.zip)", fontFamily = BanglaBodyFontFamily)
                                    }
                                    Button(
                                        onClick = {
                                            pendingVoiceTransferLang = lang
                                            importVoiceModelLauncher.launch(
                                                arrayOf(
                                                    "application/zip",
                                                    "application/x-zip-compressed",
                                                    "application/octet-stream",
                                                    "*/*"
                                                )
                                            )
                                        },
                                        enabled = !isTransferBusy,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("import_offline_voice_${lang.name.lowercase()}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.FileDownload,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text("ইমপোর্ট (.zip)", fontFamily = BanglaBodyFontFamily)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Optional Cloud Sync / Google Account
            var isSigningIn by remember { mutableStateOf(false) }
            var authError by remember { mutableStateOf<String?>(null) }

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                ),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (currentUser != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.AccountCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = currentUser.displayName ?: "Signed-in User",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = currentUser.email ?: "Cloud sync enabled",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                signOut(
                                    credentialManager = credentialManager,
                                    scope = scope,
                                    onBeforeSignOut = { viewModel.cache.clearCloudUserAssociationOnSignOut() },
                                    onSignOutComplete = onSignedOut
                                )
                            },
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sign_out_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.sign_out))
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.CloudSync,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "Cloud Sync (Optional)",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "No Google sign-in required. Connect anytime to back up dictionary & themes.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (authError != null) {
                            Text(
                                text = authError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        Button(
                            onClick = {
                                authError = null
                                isSigningIn = true
                                onGoogleSignInClicked(
                                    context = context,
                                    credentialManager = credentialManager,
                                    onAuthSuccess = { isSigningIn = false },
                                    onAuthError = { msg ->
                                        isSigningIn = false
                                        authError = msg
                                    },
                                    scope = scope,
                                    onAuthCancelled = { isSigningIn = false }
                                )
                            },
                            enabled = !isSigningIn,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("google_sign_in_optional_button")
                        ) {
                            Text(if (isSigningIn) "Connecting…" else stringResource(R.string.auth_sign_in_google))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag)
        )
    }
}
