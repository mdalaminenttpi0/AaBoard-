package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.engine.CustomTextStyleRecord
import com.example.engine.StyleCategory
import com.example.engine.TextStyleEngine
import com.example.engine.VisualFontChoice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Fast local cache backed by SharedPreferences + StateFlow so BornoInputMethodService
 * and the Studio App work seamlessly offline/without sign-in, and stay synced when signed in.
 */
class KeyboardLocalCache private constructor(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettingsFromPrefs())
    val settings: StateFlow<KeyboardSettings> = _settings.asStateFlow()

    private val _dictionary = MutableStateFlow(loadDictionaryFromPrefs())
    val dictionary: StateFlow<List<DictionaryEntry>> = _dictionary.asStateFlow()

    private val _customThemes = MutableStateFlow(loadCustomThemesFromPrefs())
    val customThemes: StateFlow<List<CustomTheme>> = _customThemes.asStateFlow()

    private val _activeLanguage = MutableStateFlow(loadLanguageFromPrefs())
    val activeLanguage: StateFlow<WordLanguage> = _activeLanguage.asStateFlow()

    private val _activeTextStyleId = MutableStateFlow(
        prefs.getString(KEY_TEXT_STYLE_ID, TextStyleEngine.NORMAL_STYLE_ID)
            ?: TextStyleEngine.NORMAL_STYLE_ID
    )
    val activeTextStyleId: StateFlow<String> = _activeTextStyleId.asStateFlow()

    private val _lastSyncMillis = MutableStateFlow(prefs.getLong(KEY_LAST_SYNC, 0L))
    val lastSyncMillis: StateFlow<Long> = _lastSyncMillis.asStateFlow()

    private val _hideConfig = MutableStateFlow(loadHideConfigFromPrefs())
    val hideConfig: StateFlow<KeyboardHideConfig> = _hideConfig.asStateFlow()

    private val _backgroundConfig = MutableStateFlow(loadBackgroundConfigFromPrefs())
    val backgroundConfig: StateFlow<KeyboardBackgroundConfig> = _backgroundConfig.asStateFlow()

    private val _ergonomicsConfig = MutableStateFlow(loadErgonomicsConfigFromPrefs())
    val ergonomicsConfig: StateFlow<KeyboardErgonomicsConfig> = _ergonomicsConfig.asStateFlow()

    private val _clipboardHistory = MutableStateFlow(loadClipboardHistoryFromPrefs())
    val clipboardHistory: StateFlow<List<ClipboardItem>> = _clipboardHistory.asStateFlow()

    private val _recentEmojis = MutableStateFlow(loadRecentEmojisFromPrefs())
    val recentEmojis: StateFlow<List<String>> = _recentEmojis.asStateFlow()

    private val _learnedWords = MutableStateFlow(loadLearnedWordsFromPrefs())
    val learnedWords: StateFlow<Map<String, Int>> = _learnedWords.asStateFlow()

    private val _customPhrases = MutableStateFlow(loadCustomPhrasesFromPrefs())
    val customPhrases: StateFlow<List<String>> = _customPhrases.asStateFlow()

    private val _customTextStyles = MutableStateFlow(loadCustomTextStylesFromPrefs())
    val customTextStyles: StateFlow<List<CustomTextStyleRecord>> = _customTextStyles.asStateFlow()

    init {
        TextStyleEngine.setCustomStyles(_customTextStyles.value)
        seedStarterLocalDictionaryIfEmpty()
        seedStarterClipboardIfEmpty()
        migrateQuickEmojiHiddenDefault()
        migrateBanglaVowelsHiddenDefault()
    }

    fun updateHideConfig(config: KeyboardHideConfig) {
        _hideConfig.value = config
        prefs.edit()
            .putBoolean(KEY_HIDE_QUICK_EMOJI, config.hideQuickEmojiBar)
            .putBoolean(KEY_HIDE_BANGLA_VOWELS, config.hideBanglaVowelsKey)
            .putBoolean(KEY_HIDE_TRANSLATE, config.hideTranslateKey)
            .putBoolean(KEY_HIDE_SUGGESTIONS, config.hideSuggestionBar)
            .putBoolean(KEY_HIDE_BANGLA_MODE, config.hideBanglaModeKey)
            .putBoolean(KEY_HIDE_STYLES, config.hideStylesKey)
            .putBoolean(KEY_HIDE_VOICE, config.hideVoiceKey)
            .putBoolean(KEY_HIDE_EMOJI_KEY, config.hideEmojiKey)
            .putBoolean(KEY_HIDE_LANG_KEY, config.hideLanguageKey)
            .putBoolean(KEY_HIDE_PERIOD_KEY, config.hidePeriodKey)
            .putBoolean(KEY_HIDE_NUMBER_ROW, config.hideNumberRow)
            .putBoolean(KEY_HIDE_KEY_HINTS, config.hideKeyHints)
            .putBoolean(KEY_HIDE_DISMISS_KEY, config.hideKeyboardDismissKey)
            .putBoolean(KEY_HIDE_LONG_PRESS, config.hideLongPressKeys)
            .apply()
    }

    fun resetHideConfig() {
        updateHideConfig(KeyboardHideConfig())
    }

    fun updateBackgroundConfig(config: KeyboardBackgroundConfig) {
        val sanitized = config.copy(
            overlayAlpha = config.overlayAlpha.coerceIn(0f, 0.88f),
            keyBgAlpha = config.keyBgAlpha.coerceIn(0.25f, 1f),
            animationIntensity = config.animationIntensity.coerceIn(0.25f, 1f)
        )
        _backgroundConfig.value = sanitized
        prefs.edit().apply {
            if (sanitized.imagePath.isNullOrBlank()) {
                remove(KEY_BG_IMAGE_PATH)
            } else {
                putString(KEY_BG_IMAGE_PATH, sanitized.imagePath)
            }
            putFloat(KEY_BG_OVERLAY_ALPHA, sanitized.overlayAlpha)
            putFloat(KEY_BG_KEY_ALPHA, sanitized.keyBgAlpha)
            putString(KEY_BG_ANIMATION_TYPE, sanitized.animationType.name)
            putFloat(KEY_BG_ANIMATION_INTENSITY, sanitized.animationIntensity)
        }.apply()
    }

    fun clearBackgroundImage() {
        KeyboardBackgroundStorage.deleteBackgroundFile(_backgroundConfig.value.imagePath)
        updateBackgroundConfig(_backgroundConfig.value.copy(imagePath = null))
    }

    fun updateErgonomicsConfig(config: KeyboardErgonomicsConfig) {
        val sanitizedLanguages = KeyboardLanguageOption.entries
            .filter { it in config.enabledLanguages }
            .ifEmpty { KeyboardLanguageOption.entries }
        val sanitized = config.copy(enabledLanguages = sanitizedLanguages)
        _ergonomicsConfig.value = sanitized
        prefs.edit()
            .putString(KEY_ERGO_HEIGHT, sanitized.heightPreset.name)
            .putString(KEY_ERGO_ONE_HANDED, sanitized.oneHandedMode.name)
            .putBoolean(KEY_ERGO_KEY_PREVIEW, sanitized.keyPreviewPopupEnabled)
            .putBoolean(KEY_ERGO_SPACE_GLIDE, sanitized.spacebarCursorGlideEnabled)
            .putBoolean(KEY_ERGO_DOUBLE_SPACE, sanitized.doubleSpacePunctuationEnabled)
            .putBoolean(KEY_ERGO_AUTO_SPACE_PUNCT, sanitized.autoSpaceAfterPunctuationEnabled)
            .putBoolean(KEY_ERGO_3D_KEYS, sanitized.tactile3dKeysEnabled)
            .putString(KEY_ERGO_SUGGESTION_LEVEL, sanitized.suggestionLevel.name)
            .putBoolean(KEY_ERGO_KEY_SOUND, sanitized.keyClickSoundEnabled)
            .putString(KEY_ERGO_KEY_FONT_SIZE, sanitized.keyFontSizePreset.name)
            .putString(KEY_ERGO_ENABLED_LANGUAGES, sanitizedLanguages.joinToString(",") { it.name })
            .apply()
    }

    fun recordRecentEmoji(emoji: String) {
        val clean = emoji.trim()
        if (clean.isEmpty()) return
        val updated = (listOf(clean) + _recentEmojis.value.filterNot { it == clean }).take(MAX_RECENT_EMOJIS)
        _recentEmojis.value = updated
        val arr = JSONArray()
        updated.forEach { arr.put(it) }
        prefs.edit().putString(KEY_RECENT_EMOJIS_JSON, arr.toString()).apply()
    }

    /**
     * Automatically learns words typed by the user and boosts frequently used words in suggestions.
     */
    fun recordLearnedWord(rawWord: String) {
        val clean = rawWord.trim().trim('.', '।', ',', '!', '?', ';', ':', '"', '\'', '(', ')')
        if (clean.length < 2 || clean.length > 36 || clean.any { it.isWhitespace() }) return
        if (!clean.any { it.isLetter() || it in '\u0980'..'\u09FF' }) return
        val key = if (clean.any { it in '\u0980'..'\u09FF' }) clean else clean.lowercase()
        val nextMap = LinkedHashMap(_learnedWords.value)
        nextMap[key] = ((nextMap[key] ?: 0) + 1).coerceAtMost(10_000)
        val trimmed = if (nextMap.size > MAX_LEARNED_WORDS) {
            nextMap.entries
                .sortedByDescending { it.value }
                .take(MAX_LEARNED_WORDS)
                .associate { it.key to it.value }
        } else {
            nextMap
        }
        _learnedWords.value = trimmed
        val obj = JSONObject()
        trimmed.forEach { (w, freq) -> obj.put(w, freq) }
        prefs.edit().putString(KEY_LEARNED_WORDS_JSON, obj.toString()).apply()
    }

    fun clearLearnedWords() {
        _learnedWords.value = emptyMap()
        prefs.edit().remove(KEY_LEARNED_WORDS_JSON).apply()
    }

    fun addCustomPhrase(rawPhrase: String): Boolean {
        val clean = rawPhrase.trim()
        if (clean.isEmpty()) return false
        val updated = (listOf(clean) + _customPhrases.value.filterNot { it == clean }).take(MAX_CUSTOM_PHRASES)
        _customPhrases.value = updated
        val arr = JSONArray()
        updated.forEach { arr.put(it) }
        prefs.edit().putString(KEY_CUSTOM_PHRASES_JSON, arr.toString()).apply()
        return true
    }

    fun deleteCustomPhrase(phrase: String) {
        val updated = _customPhrases.value.filterNot { it == phrase }
        _customPhrases.value = updated
        val arr = JSONArray()
        updated.forEach { arr.put(it) }
        prefs.edit().putString(KEY_CUSTOM_PHRASES_JSON, arr.toString()).apply()
    }

    fun addClipboardText(rawText: String, pinned: Boolean = false) {
        val text = rawText.trim()
        if (text.isEmpty()) return
        val current = _clipboardHistory.value
        val existing = current.firstOrNull { it.text == text }
        val updatedItem = ClipboardItem(
            id = existing?.id ?: "clip_${UUID.randomUUID().toString().take(8)}",
            text = text,
            isPinned = existing?.isPinned ?: pinned,
            timestampMillis = System.currentTimeMillis()
        )
        val withoutDuplicate = current.filterNot { it.text == text }
        val sorted = trimClipboardPreservingPinned(listOf(updatedItem) + withoutDuplicate)
        updateClipboardHistory(sorted)
    }

    fun getPinnedClipboardItems(): List<ClipboardItem> =
        _clipboardHistory.value.filter { it.isPinned }

    /**
     * Imports items strictly as pinned clipboard entries, deduplicating by exact text and
     * upgrading existing unpinned duplicates to pinned. Returns count of added/pinned entries.
     */
    fun importPinnedClipboardItems(imported: List<ClipboardItem>): Int {
        if (imported.isEmpty()) return 0
        val current = _clipboardHistory.value.toMutableList()
        var addedOrPromoted = 0
        var baseTimestamp = System.currentTimeMillis()
        for (entry in imported) {
            val cleanText = entry.text.trim()
            if (cleanText.isEmpty()) continue
            val existingIdx = current.indexOfFirst { it.text == cleanText }
            if (existingIdx >= 0) {
                val existing = current[existingIdx]
                if (!existing.isPinned) {
                    current[existingIdx] = existing.copy(isPinned = true)
                    addedOrPromoted++
                }
            } else {
                val ts = if (entry.timestampMillis > 0L) entry.timestampMillis else baseTimestamp--
                current.add(
                    ClipboardItem(
                        id = entry.id.ifBlank { "clip_${UUID.randomUUID().toString().take(8)}" },
                        text = cleanText,
                        isPinned = true,
                        timestampMillis = ts
                    )
                )
                addedOrPromoted++
            }
        }
        val sorted = trimClipboardPreservingPinned(current)
        updateClipboardHistory(sorted)
        return addedOrPromoted
    }

    private fun trimClipboardPreservingPinned(items: List<ClipboardItem>): List<ClipboardItem> {
        val sorted = items.sortedWith(
            compareByDescending<ClipboardItem> { it.isPinned }.thenByDescending { it.timestampMillis }
        )
        val pinned = sorted.filter { it.isPinned }.take(MAX_PINNED_CLIPBOARD_ITEMS)
        val unpinnedQuota = (MAX_CLIPBOARD_ITEMS - pinned.size).coerceAtLeast(0)
        val unpinned = sorted.filterNot { it.isPinned }.take(unpinnedQuota)
        return pinned + unpinned
    }

    fun toggleClipboardPin(itemId: String) {
        val updated = trimClipboardPreservingPinned(
            _clipboardHistory.value.map { item ->
                if (item.id == itemId) item.copy(isPinned = !item.isPinned) else item
            }
        )
        updateClipboardHistory(updated)
    }

    fun deleteClipboardItem(itemId: String) {
        updateClipboardHistory(_clipboardHistory.value.filterNot { it.id == itemId })
    }

    fun clearUnpinnedClipboard() {
        updateClipboardHistory(_clipboardHistory.value.filter { it.isPinned })
    }

    private fun updateClipboardHistory(items: List<ClipboardItem>) {
        _clipboardHistory.value = items
        saveClipboardHistory(items)
    }

    fun upsertCustomTextStyles(incoming: List<CustomTextStyleRecord>): Int {
        if (incoming.isEmpty()) return 0
        val current = _customTextStyles.value.toMutableList()
        var count = 0
        for (style in incoming) {
            val cleanName = style.name.trim()
            if (cleanName.isEmpty()) continue
            val normalized = style.copy(
                id = style.id.ifBlank { "custom_${style.category.name.lowercase()}_${UUID.randomUUID().toString().take(8)}" },
                name = cleanName
            )
            val existingIdx = current.indexOfFirst {
                it.id == normalized.id ||
                    (it.category == normalized.category && it.name.equals(normalized.name, ignoreCase = true))
            }
            if (existingIdx >= 0) {
                current[existingIdx] = normalized
            } else {
                current.add(0, normalized)
            }
            count++
        }
        val trimmed = current.take(MAX_CUSTOM_TEXT_STYLES)
        _customTextStyles.value = trimmed
        TextStyleEngine.setCustomStyles(trimmed)
        saveCustomTextStyles(trimmed)
        return count
    }

    fun deleteCustomTextStyle(styleId: String) {
        val existing = _customTextStyles.value.firstOrNull { it.id == styleId } ?: return
        existing.customFontPath?.let { path ->
            runCatching {
                val file = File(path)
                if (file.exists()) file.delete()
            }
        }
        val updated = _customTextStyles.value.filterNot { it.id == styleId }
        _customTextStyles.value = updated
        TextStyleEngine.setCustomStyles(updated)
        saveCustomTextStyles(updated)
        if (_activeTextStyleId.value == styleId) {
            setActiveTextStyle(TextStyleEngine.NORMAL_STYLE_ID)
        }
    }

    private fun migrateQuickEmojiHiddenDefault() {
        if (prefs.getBoolean(KEY_QUICK_EMOJI_HIDDEN_MIGRATED, false)) return
        val updatedSettings = _settings.value.copy(emojiSuggestionsEnabled = false)
        updateSettings(updatedSettings)
        val updatedHide = _hideConfig.value.copy(hideQuickEmojiBar = true)
        updateHideConfig(updatedHide)
        prefs.edit().putBoolean(KEY_QUICK_EMOJI_HIDDEN_MIGRATED, true).apply()
    }

    private fun migrateBanglaVowelsHiddenDefault() {
        if (prefs.getBoolean(KEY_BANGLA_VOWELS_HIDDEN_MIGRATED, false)) return
        updateHideConfig(_hideConfig.value.copy(hideBanglaVowelsKey = true))
        prefs.edit().putBoolean(KEY_BANGLA_VOWELS_HIDDEN_MIGRATED, true).apply()
    }

    fun setActiveTextStyle(styleId: String) {
        val normalized = styleId.ifBlank { TextStyleEngine.NORMAL_STYLE_ID }
        _activeTextStyleId.value = normalized
        prefs.edit().putString(KEY_TEXT_STYLE_ID, normalized).apply()
    }

    fun updateSettings(settings: KeyboardSettings) {
        _settings.value = settings
        prefs.edit()
            .putString(KEY_THEME_ID, settings.themeId)
            .putString(KEY_PRIMARY_HEX, settings.customPrimaryHex)
            .putString(KEY_SURFACE_HEX, settings.customSurfaceHex)
            .putString(KEY_KEY_BG_HEX, settings.customKeyBgHex)
            .putString(KEY_KEY_TEXT_HEX, settings.customKeyTextHex)
            .putString(KEY_BANGLA_MODE, settings.banglaMode)
            .putBoolean(KEY_AUTO_CORRECT, settings.autoCorrectEnabled)
            .putBoolean(KEY_EMOJI_SUGGEST, settings.emojiSuggestionsEnabled)
            .putBoolean(KEY_VOICE_TYPING, settings.voiceTypingEnabled)
            .putBoolean(KEY_HAPTIC, settings.hapticEnabled)
            .putLong(KEY_CORNER_RADIUS, settings.keyCornerRadiusDp)
            .apply()
    }

    fun updateDictionary(entries: List<DictionaryEntry>) {
        _dictionary.value = entries
        saveDictionaryList(entries)
    }

    fun addLocalDictionaryEntry(
        word: String,
        shortcut: String,
        language: WordLanguage,
        emojiHint: String
    ) {
        val entry = DictionaryEntry(
            id = "local_${UUID.randomUUID().toString().take(8)}",
            userId = "local",
            word = word.trim(),
            shortcut = shortcut.trim(),
            language = language.name,
            frequency = 1L,
            emojiHint = emojiHint.trim()
        )
        val updated = listOf(entry) + _dictionary.value
        updateDictionary(updated)
    }

    fun updateLocalDictionaryEntry(
        entryId: String,
        word: String,
        shortcut: String,
        language: WordLanguage,
        frequency: Long,
        emojiHint: String
    ) {
        val updated = _dictionary.value.map { existing ->
            if (existing.id == entryId) {
                existing.copy(
                    word = word.trim(),
                    shortcut = shortcut.trim(),
                    language = language.name,
                    frequency = frequency,
                    emojiHint = emojiHint.trim()
                )
            } else {
                existing
            }
        }
        updateDictionary(updated)
    }

    fun deleteLocalDictionaryEntry(entryId: String) {
        val updated = _dictionary.value.filterNot { it.id == entryId }
        updateDictionary(updated)
    }

    fun updateCustomThemes(themes: List<CustomTheme>) {
        _customThemes.value = themes
        saveCustomThemesList(themes)
    }

    fun addLocalCustomTheme(
        name: String,
        primaryHex: String,
        surfaceHex: String,
        keyBgHex: String,
        keyTextHex: String,
        accentHex: String,
        keyStyle: KeyStyle
    ): String {
        val id = "local_theme_${UUID.randomUUID().toString().take(8)}"
        val theme = CustomTheme(
            id = id,
            userId = "local",
            name = name.trim(),
            primaryHex = primaryHex,
            surfaceHex = surfaceHex,
            keyBgHex = keyBgHex,
            keyTextHex = keyTextHex,
            accentHex = accentHex,
            keyStyle = keyStyle.name
        )
        updateCustomThemes(listOf(theme) + _customThemes.value)
        return id
    }

    fun deleteLocalCustomTheme(themeId: String) {
        updateCustomThemes(_customThemes.value.filterNot { it.id == themeId })
    }

    fun setActiveLanguage(lang: WordLanguage) {
        _activeLanguage.value = lang
        prefs.edit().putString(KEY_ACTIVE_LANGUAGE, lang.name).apply()
    }

    fun clearCloudUserAssociationOnSignOut() {
        _lastSyncMillis.value = 0L
        prefs.edit().remove(KEY_LAST_SYNC).apply()
    }

    private fun seedStarterLocalDictionaryIfEmpty() {
        if (prefs.getBoolean(KEY_STARTER_SEEDED, false) || _dictionary.value.isNotEmpty()) return
        val starters = listOf(
            DictionaryEntry("starter_0", "local", "ভালোবাসা", "lv", WordLanguage.BN.name, 6L, "❤️"),
            DictionaryEntry("starter_1", "local", "ধন্যবাদ", "dhn", WordLanguage.BN.name, 5L, "🙏"),
            DictionaryEntry("starter_2", "local", "বাংলাদেশ", "bd", WordLanguage.BN.name, 4L, "🇧🇩"),
            DictionaryEntry("starter_3", "local", "আসসালামু আলাইকুম", "slm", WordLanguage.BN.name, 3L, "🌙"),
            DictionaryEntry("starter_4", "local", "Be right back", "brb", WordLanguage.EN.name, 2L, "⏳"),
            DictionaryEntry("starter_5", "local", "On my way", "omw", WordLanguage.EN.name, 1L, "🚀")
        )
        _dictionary.value = starters
        saveDictionaryList(starters)
        prefs.edit().putBoolean(KEY_STARTER_SEEDED, true).apply()
    }

    private fun seedStarterClipboardIfEmpty() {
        if (prefs.getBoolean(KEY_CLIPBOARD_SEEDED, false) || _clipboardHistory.value.isNotEmpty()) return
        val now = System.currentTimeMillis()
        val starters = listOf(
            ClipboardItem(
                id = "clip_bn_salam",
                text = "আসসালামু আলাইকুম, কেমন আছেন?",
                isPinned = true,
                timestampMillis = now
            ),
            ClipboardItem(
                id = "clip_bn_thanks",
                text = "অনেক ধন্যবাদ! 🙏",
                isPinned = true,
                timestampMillis = now - 1000L
            )
        )
        _clipboardHistory.value = starters
        saveClipboardHistory(starters)
        prefs.edit().putBoolean(KEY_CLIPBOARD_SEEDED, true).apply()
    }

    private fun saveDictionaryList(entries: List<DictionaryEntry>) {
        val arr = JSONArray()
        entries.forEach { entry ->
            arr.put(
                JSONObject().apply {
                    put("id", entry.id)
                    put("userId", entry.userId)
                    put("word", entry.word)
                    put("shortcut", entry.shortcut)
                    put("language", entry.language)
                    put("frequency", entry.frequency)
                    put("emojiHint", entry.emojiHint)
                }
            )
        }
        val now = System.currentTimeMillis()
        _lastSyncMillis.value = now
        prefs.edit()
            .putString(KEY_DICTIONARY_JSON, arr.toString())
            .putLong(KEY_LAST_SYNC, now)
            .apply()
    }

    private fun saveCustomThemesList(themes: List<CustomTheme>) {
        val arr = JSONArray()
        themes.forEach { theme ->
            arr.put(
                JSONObject().apply {
                    put("id", theme.id)
                    put("userId", theme.userId)
                    put("name", theme.name)
                    put("primaryHex", theme.primaryHex)
                    put("surfaceHex", theme.surfaceHex)
                    put("keyBgHex", theme.keyBgHex)
                    put("keyTextHex", theme.keyTextHex)
                    put("accentHex", theme.accentHex)
                    put("keyStyle", theme.keyStyle)
                }
            )
        }
        prefs.edit().putString(KEY_THEMES_JSON, arr.toString()).apply()
    }

    private fun loadLanguageFromPrefs(): WordLanguage {
        val raw = prefs.getString(KEY_ACTIVE_LANGUAGE, WordLanguage.EN.name)
        return enumValues<WordLanguage>().firstOrNull { it.name == raw } ?: WordLanguage.EN
    }

    private fun loadSettingsFromPrefs(): KeyboardSettings {
        return KeyboardSettings(
            themeId = prefs.getString(KEY_THEME_ID, "bengal_indigo") ?: "bengal_indigo",
            customPrimaryHex = prefs.getString(KEY_PRIMARY_HEX, "#3B82F6") ?: "#3B82F6",
            customSurfaceHex = prefs.getString(KEY_SURFACE_HEX, "#0F172A") ?: "#0F172A",
            customKeyBgHex = prefs.getString(KEY_KEY_BG_HEX, "#1E293B") ?: "#1E293B",
            customKeyTextHex = prefs.getString(KEY_KEY_TEXT_HEX, "#F8FAFC") ?: "#F8FAFC",
            banglaMode = prefs.getString(KEY_BANGLA_MODE, BanglaMode.AVRO.name) ?: BanglaMode.AVRO.name,
            autoCorrectEnabled = prefs.getBoolean(KEY_AUTO_CORRECT, false),
            emojiSuggestionsEnabled = prefs.getBoolean(KEY_EMOJI_SUGGEST, false),
            voiceTypingEnabled = prefs.getBoolean(KEY_VOICE_TYPING, true),
            hapticEnabled = prefs.getBoolean(KEY_HAPTIC, true),
            keyCornerRadiusDp = prefs.getLong(KEY_CORNER_RADIUS, 10L)
        )
    }

    private fun loadHideConfigFromPrefs(): KeyboardHideConfig {
        return KeyboardHideConfig(
            hideQuickEmojiBar = prefs.getBoolean(KEY_HIDE_QUICK_EMOJI, true),
            hideBanglaVowelsKey = prefs.getBoolean(KEY_HIDE_BANGLA_VOWELS, true),
            hideTranslateKey = prefs.getBoolean(KEY_HIDE_TRANSLATE, false),
            hideSuggestionBar = prefs.getBoolean(KEY_HIDE_SUGGESTIONS, false),
            hideBanglaModeKey = prefs.getBoolean(KEY_HIDE_BANGLA_MODE, false),
            hideStylesKey = prefs.getBoolean(KEY_HIDE_STYLES, false),
            hideVoiceKey = prefs.getBoolean(KEY_HIDE_VOICE, false),
            hideEmojiKey = prefs.getBoolean(KEY_HIDE_EMOJI_KEY, false),
            hideLanguageKey = prefs.getBoolean(KEY_HIDE_LANG_KEY, false),
            hidePeriodKey = prefs.getBoolean(KEY_HIDE_PERIOD_KEY, false),
            hideNumberRow = prefs.getBoolean(KEY_HIDE_NUMBER_ROW, false),
            hideKeyHints = prefs.getBoolean(KEY_HIDE_KEY_HINTS, false),
            hideKeyboardDismissKey = prefs.getBoolean(KEY_HIDE_DISMISS_KEY, false),
            hideLongPressKeys = prefs.getBoolean(KEY_HIDE_LONG_PRESS, false)
        )
    }

    private fun loadBackgroundConfigFromPrefs(): KeyboardBackgroundConfig {
        val rawPath = prefs.getString(KEY_BG_IMAGE_PATH, null)
        val validPath = rawPath?.takeIf { java.io.File(it).exists() }
        val animRaw = prefs.getString(KEY_BG_ANIMATION_TYPE, KeyboardBackgroundAnimation.NONE.name)
        val parsedAnim = enumValues<KeyboardBackgroundAnimation>().firstOrNull { it.name == animRaw }
            ?: KeyboardBackgroundAnimation.NONE
        return KeyboardBackgroundConfig(
            imagePath = validPath,
            overlayAlpha = prefs.getFloat(KEY_BG_OVERLAY_ALPHA, 0.45f).coerceIn(0f, 0.88f),
            keyBgAlpha = prefs.getFloat(KEY_BG_KEY_ALPHA, 0.78f).coerceIn(0.25f, 1f),
            animationType = parsedAnim,
            animationIntensity = prefs.getFloat(KEY_BG_ANIMATION_INTENSITY, 0.78f).coerceIn(0.25f, 1f)
        )
    }

    private fun loadErgonomicsConfigFromPrefs(): KeyboardErgonomicsConfig {
        val heightRaw = prefs.getString(KEY_ERGO_HEIGHT, KeyboardHeightPreset.STANDARD.name)
        val handRaw = prefs.getString(KEY_ERGO_ONE_HANDED, OneHandedMode.OFF.name)
        val levelRaw = prefs.getString(KEY_ERGO_SUGGESTION_LEVEL, SuggestionCorrectionLevel.MEDIUM.name)
        val fontSizeRaw = prefs.getString(KEY_ERGO_KEY_FONT_SIZE, KeyFontSizePreset.NORMAL.name)
        val enabledLanguagesRaw = prefs.getString(KEY_ERGO_ENABLED_LANGUAGES, null)
        val parsedLanguages = enabledLanguagesRaw
            ?.split(",")
            ?.mapNotNull { token ->
                val clean = token.trim()
                enumValues<KeyboardLanguageOption>().firstOrNull { it.name == clean }
            }
            ?.let { chosen -> KeyboardLanguageOption.entries.filter { it in chosen } }
            ?.ifEmpty { KeyboardLanguageOption.entries }
            ?: KeyboardLanguageOption.entries
        return KeyboardErgonomicsConfig(
            heightPreset = enumValues<KeyboardHeightPreset>().firstOrNull { it.name == heightRaw }
                ?: KeyboardHeightPreset.STANDARD,
            oneHandedMode = enumValues<OneHandedMode>().firstOrNull { it.name == handRaw }
                ?: OneHandedMode.OFF,
            keyPreviewPopupEnabled = prefs.getBoolean(KEY_ERGO_KEY_PREVIEW, true),
            spacebarCursorGlideEnabled = prefs.getBoolean(KEY_ERGO_SPACE_GLIDE, true),
            doubleSpacePunctuationEnabled = prefs.getBoolean(KEY_ERGO_DOUBLE_SPACE, true),
            autoSpaceAfterPunctuationEnabled = prefs.getBoolean(KEY_ERGO_AUTO_SPACE_PUNCT, true),
            tactile3dKeysEnabled = prefs.getBoolean(KEY_ERGO_3D_KEYS, true),
            suggestionLevel = enumValues<SuggestionCorrectionLevel>().firstOrNull { it.name == levelRaw }
                ?: SuggestionCorrectionLevel.MEDIUM,
            keyClickSoundEnabled = prefs.getBoolean(KEY_ERGO_KEY_SOUND, false),
            keyFontSizePreset = enumValues<KeyFontSizePreset>().firstOrNull { it.name == fontSizeRaw }
                ?: KeyFontSizePreset.NORMAL,
            enabledLanguages = parsedLanguages
        )
    }

    private fun loadRecentEmojisFromPrefs(): List<String> {
        val raw = prefs.getString(KEY_RECENT_EMOJIS_JSON, null) ?: return DEFAULT_RECENT_EMOJIS
        return try {
            val arr = JSONArray(raw)
            val parsed = buildList {
                for (i in 0 until arr.length()) {
                    val value = arr.optString(i)
                    if (value.isNotBlank()) add(value)
                }
            }
            parsed.ifEmpty { DEFAULT_RECENT_EMOJIS }
        } catch (_: Exception) {
            DEFAULT_RECENT_EMOJIS
        }
    }

    private fun loadLearnedWordsFromPrefs(): Map<String, Int> {
        val raw = prefs.getString(KEY_LEARNED_WORDS_JSON, null) ?: return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val result = LinkedHashMap<String, Int>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val freq = obj.optInt(k, 1)
                if (k.isNotBlank() && freq > 0) result[k] = freq
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun loadCustomPhrasesFromPrefs(): List<String> {
        val raw = prefs.getString(KEY_CUSTOM_PHRASES_JSON, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i)
                    if (v.isNotBlank()) add(v)
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveClipboardHistory(items: List<ClipboardItem>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("text", item.text)
                    put("isPinned", item.isPinned)
                    put("timestampMillis", item.timestampMillis)
                }
            )
        }
        prefs.edit().putString(KEY_CLIPBOARD_JSON, arr.toString()).apply()
    }

    private fun saveCustomTextStyles(styles: List<CustomTextStyleRecord>) {
        val arr = JSONArray()
        styles.forEach { s ->
            arr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("name", s.name)
                    put("category", s.category.name)
                    put("visualFont", s.visualFont.name)
                    put("prefix", s.prefix)
                    put("suffix", s.suffix)
                    put("separator", s.separator)
                    if (s.combiningMarkCodePoint != null) {
                        put("combiningMarkCodePoint", s.combiningMarkCodePoint)
                    }
                    if (!s.customFontPath.isNullOrBlank()) {
                        put("customFontPath", s.customFontPath)
                    }
                }
            )
        }
        prefs.edit().putString(KEY_CUSTOM_TEXT_STYLES_JSON, arr.toString()).apply()
    }

    private fun loadCustomTextStylesFromPrefs(): List<CustomTextStyleRecord> {
        val raw = prefs.getString(KEY_CUSTOM_TEXT_STYLES_JSON, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val name = obj.optString("name").trim()
                    if (id.isEmpty() || name.isEmpty()) continue
                    val category = enumValues<StyleCategory>()
                        .firstOrNull { it.name == obj.optString("category") }
                        ?: StyleCategory.ENGLISH
                    val visualFont = enumValues<VisualFontChoice>()
                        .firstOrNull { it.name == obj.optString("visualFont") }
                        ?: if (category == StyleCategory.BANGLA) VisualFontChoice.BANGLA_NOTO else VisualFontChoice.DEFAULT_BODY
                    val mark = if (obj.has("combiningMarkCodePoint") && !obj.isNull("combiningMarkCodePoint")) {
                        obj.optInt("combiningMarkCodePoint").takeIf { it in 0x0300..0x036F }
                    } else {
                        null
                    }
                    val fontPath = obj.optString("customFontPath").takeIf { it.isNotBlank() && File(it).exists() }
                    add(
                        CustomTextStyleRecord(
                            id = id,
                            name = name,
                            category = category,
                            visualFont = visualFont,
                            prefix = obj.optString("prefix"),
                            suffix = obj.optString("suffix"),
                            separator = obj.optString("separator"),
                            combiningMarkCodePoint = mark,
                            customFontPath = fontPath
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun loadClipboardHistoryFromPrefs(): List<ClipboardItem> {
        val raw = prefs.getString(KEY_CLIPBOARD_JSON, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val text = obj.optString("text")
                    if (text.isNotBlank()) {
                        add(
                            ClipboardItem(
                                id = obj.optString("id"),
                                text = text,
                                isPinned = obj.optBoolean("isPinned", false),
                                timestampMillis = obj.optLong("timestampMillis", 0L)
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun loadDictionaryFromPrefs(): List<DictionaryEntry> {
        val raw = prefs.getString(KEY_DICTIONARY_JSON, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        DictionaryEntry(
                            id = obj.optString("id"),
                            userId = obj.optString("userId"),
                            word = obj.optString("word"),
                            shortcut = obj.optString("shortcut"),
                            language = obj.optString("language", WordLanguage.BN.name),
                            frequency = obj.optLong("frequency", 1L),
                            emojiHint = obj.optString("emojiHint")
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun loadCustomThemesFromPrefs(): List<CustomTheme> {
        val raw = prefs.getString(KEY_THEMES_JSON, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        CustomTheme(
                            id = obj.optString("id"),
                            userId = obj.optString("userId"),
                            name = obj.optString("name"),
                            primaryHex = obj.optString("primaryHex", "#3B82F6"),
                            surfaceHex = obj.optString("surfaceHex", "#0F172A"),
                            keyBgHex = obj.optString("keyBgHex", "#1E293B"),
                            keyTextHex = obj.optString("keyTextHex", "#F8FAFC"),
                            accentHex = obj.optString("accentHex", "#10B981"),
                            keyStyle = obj.optString("keyStyle", KeyStyle.ROUNDED.name)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        private const val PREFS_NAME = "bornokey_ime_cache"
        private const val KEY_THEME_ID = "theme_id"
        private const val KEY_PRIMARY_HEX = "primary_hex"
        private const val KEY_SURFACE_HEX = "surface_hex"
        private const val KEY_KEY_BG_HEX = "key_bg_hex"
        private const val KEY_KEY_TEXT_HEX = "key_text_hex"
        private const val KEY_BANGLA_MODE = "bangla_mode"
        private const val KEY_AUTO_CORRECT = "auto_correct"
        private const val KEY_EMOJI_SUGGEST = "emoji_suggest"
        private const val KEY_VOICE_TYPING = "voice_typing"
        private const val KEY_HAPTIC = "haptic"
        private const val KEY_CORNER_RADIUS = "corner_radius"
        private const val KEY_DICTIONARY_JSON = "dictionary_json"
        private const val KEY_THEMES_JSON = "themes_json"
        private const val KEY_ACTIVE_LANGUAGE = "active_language"
        private const val KEY_TEXT_STYLE_ID = "text_style_id"
        private const val KEY_LAST_SYNC = "last_sync"
        private const val KEY_STARTER_SEEDED = "starter_seeded"
        private const val KEY_QUICK_EMOJI_HIDDEN_MIGRATED = "quick_emoji_hidden_v2"
        private const val KEY_BANGLA_VOWELS_HIDDEN_MIGRATED = "bangla_vowels_hidden_v1"
        private const val KEY_HIDE_QUICK_EMOJI = "hide_quick_emoji"
        private const val KEY_HIDE_BANGLA_VOWELS = "hide_bangla_vowels"
        private const val KEY_HIDE_TRANSLATE = "hide_translate_key"
        private const val KEY_HIDE_SUGGESTIONS = "hide_suggestions"
        private const val KEY_HIDE_BANGLA_MODE = "hide_bangla_mode"
        private const val KEY_HIDE_STYLES = "hide_styles_key"
        private const val KEY_HIDE_VOICE = "hide_voice_key"
        private const val KEY_HIDE_EMOJI_KEY = "hide_emoji_key"
        private const val KEY_HIDE_LANG_KEY = "hide_lang_key"
        private const val KEY_HIDE_PERIOD_KEY = "hide_period_key"
        private const val KEY_HIDE_NUMBER_ROW = "hide_number_row"
        private const val KEY_HIDE_KEY_HINTS = "hide_key_hints"
        private const val KEY_HIDE_DISMISS_KEY = "hide_dismiss_key"
        private const val KEY_HIDE_LONG_PRESS = "hide_long_press"
        private const val KEY_BG_IMAGE_PATH = "bg_image_path"
        private const val KEY_BG_OVERLAY_ALPHA = "bg_overlay_alpha"
        private const val KEY_BG_KEY_ALPHA = "bg_key_alpha"
        private const val KEY_BG_ANIMATION_TYPE = "bg_animation_type"
        private const val KEY_BG_ANIMATION_INTENSITY = "bg_animation_intensity"
        private const val KEY_ERGO_HEIGHT = "ergo_height"
        private const val KEY_ERGO_ONE_HANDED = "ergo_one_handed"
        private const val KEY_ERGO_KEY_PREVIEW = "ergo_key_preview"
        private const val KEY_ERGO_SPACE_GLIDE = "ergo_space_glide"
        private const val KEY_ERGO_DOUBLE_SPACE = "ergo_double_space"
        private const val KEY_ERGO_AUTO_SPACE_PUNCT = "ergo_auto_space_punct"
        private const val KEY_ERGO_3D_KEYS = "ergo_3d_keys"
        private const val KEY_ERGO_SUGGESTION_LEVEL = "ergo_suggestion_level"
        private const val KEY_ERGO_KEY_SOUND = "ergo_key_sound"
        private const val KEY_ERGO_KEY_FONT_SIZE = "ergo_key_font_size"
        private const val KEY_ERGO_ENABLED_LANGUAGES = "ergo_enabled_languages"
        private const val KEY_CLIPBOARD_JSON = "clipboard_json"
        private const val KEY_CLIPBOARD_SEEDED = "clipboard_seeded_v1"
        private const val KEY_RECENT_EMOJIS_JSON = "recent_emojis_json"
        private const val KEY_LEARNED_WORDS_JSON = "learned_words_json"
        private const val KEY_CUSTOM_PHRASES_JSON = "custom_phrases_json"
        private const val KEY_CUSTOM_TEXT_STYLES_JSON = "custom_text_styles_json"
        private const val MAX_CLIPBOARD_ITEMS = 20
        private const val MAX_PINNED_CLIPBOARD_ITEMS = 100
        private const val MAX_CUSTOM_TEXT_STYLES = 60
        private const val MAX_RECENT_EMOJIS = 24
        private const val MAX_LEARNED_WORDS = 250
        private const val MAX_CUSTOM_PHRASES = 30
        private val DEFAULT_RECENT_EMOJIS = listOf(
            "😊", "😂", "❤️", "🙏", "👍", "🔥", "🎉", "😍",
            "🥰", "✨", "🇧🇩", "🤲", "🌙", "💯", "🤝", "😎"
        )

        @Volatile
        private var instance: KeyboardLocalCache? = null

        fun get(context: Context): KeyboardLocalCache {
            return instance ?: synchronized(this) {
                instance ?: KeyboardLocalCache(context).also { instance = it }
            }
        }
    }
}
