package com.example.ui

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BanglaMode
import com.example.data.BornoSyncRepository
import com.example.data.ClipboardItem
import com.example.data.CustomTheme
import com.example.data.DataTransferManager
import com.example.data.DictionaryEntry
import com.example.data.KeyStyle
import com.example.data.KeyboardBackgroundConfig
import com.example.data.KeyboardBackgroundStorage
import com.example.data.KeyboardErgonomicsConfig
import com.example.data.KeyboardHideConfig
import com.example.data.KeyboardLanguageOption
import com.example.data.KeyboardLocalCache
import com.example.data.KeyboardSettings
import com.example.data.WordLanguage
import com.example.engine.CustomTextStyleRecord
import com.example.engine.StyleCategory
import com.example.engine.TextStyleEngine
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

class BornoStudioViewModel(
    private val repository: BornoSyncRepository?,
    val cache: KeyboardLocalCache,
    private val currentUserId: String?
) : ViewModel() {

    val activeTextStyleId: StateFlow<String> = cache.activeTextStyleId
    val customTextStyles: StateFlow<List<CustomTextStyleRecord>> = cache.customTextStyles
    val hideConfig: StateFlow<KeyboardHideConfig> = cache.hideConfig
    val backgroundConfig: StateFlow<KeyboardBackgroundConfig> = cache.backgroundConfig
    val ergonomicsConfig: StateFlow<KeyboardErgonomicsConfig> = cache.ergonomicsConfig
    val clipboardHistory: StateFlow<List<ClipboardItem>> = cache.clipboardHistory

    val dictionaryState: StateFlow<UiState<List<DictionaryEntry>>> =
        if (currentUserId != null && repository != null) {
            repository.observeDictionary(currentUserId)
                .map<List<DictionaryEntry>, UiState<List<DictionaryEntry>>> { UiState.Success(it) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing dictionary", rootError)
                    emit(UiState.Success(cache.dictionary.value))
                }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                    initialValue = UiState.Success(cache.dictionary.value)
                )
        } else {
            cache.dictionary
                .map<List<DictionaryEntry>, UiState<List<DictionaryEntry>>> { UiState.Success(it) }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                    initialValue = UiState.Success(cache.dictionary.value)
                )
        }

    val settingsState: StateFlow<UiState<KeyboardSettings>> =
        if (currentUserId != null && repository != null) {
            repository.observeSettings(currentUserId)
                .map<KeyboardSettings?, UiState<KeyboardSettings>> { remote ->
                    UiState.Success(remote ?: cache.settings.value.copy(userId = currentUserId))
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing settings", rootError)
                    emit(UiState.Success(cache.settings.value))
                }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                    initialValue = UiState.Success(cache.settings.value)
                )
        } else {
            cache.settings
                .map<KeyboardSettings, UiState<KeyboardSettings>> { UiState.Success(it) }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                    initialValue = UiState.Success(cache.settings.value)
                )
        }

    val customThemesState: StateFlow<UiState<List<CustomTheme>>> =
        if (currentUserId != null && repository != null) {
            repository.observeCustomThemes(currentUserId)
                .map<List<CustomTheme>, UiState<List<CustomTheme>>> { themes ->
                    cache.updateCustomThemes(themes)
                    UiState.Success(themes)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing custom themes", rootError)
                    emit(UiState.Success(cache.customThemes.value))
                }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                    initialValue = UiState.Success(cache.customThemes.value)
                )
        } else {
            cache.customThemes
                .map<List<CustomTheme>, UiState<List<CustomTheme>>> { UiState.Success(it) }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                    initialValue = UiState.Success(cache.customThemes.value)
                )
        }

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _transferBusyMessage = MutableStateFlow<String?>(null)
    val transferBusyMessage: StateFlow<String?> = _transferBusyMessage.asStateFlow()

    init {
        if (currentUserId != null && repository != null) {
            viewModelScope.launch {
                repository.seedStarterBilingualDictionaryIfEmpty(currentUserId)
            }
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun setActiveTextStyle(styleId: String) {
        cache.setActiveTextStyle(styleId)
        val style = TextStyleEngine.findStyle(styleId)
        _statusMessage.value = if (style == null) {
            "Switched to Normal font"
        } else {
            "Active style: ${style.name}"
        }
    }

    fun saveDictionaryEntry(
        entryId: String?,
        word: String,
        shortcut: String,
        language: WordLanguage,
        frequency: Long,
        emojiHint: String
    ) {
        val uid = currentUserId
        if (uid == null || repository == null) {
            if (entryId.isNullOrBlank()) {
                cache.addLocalDictionaryEntry(word, shortcut, language, emojiHint)
            } else {
                cache.updateLocalDictionaryEntry(entryId, word, shortcut, language, frequency, emojiHint)
            }
            _statusMessage.value = "Saved \"$word\" to dictionary"
            return
        }

        viewModelScope.launch {
            val result = if (entryId.isNullOrBlank()) {
                repository.addDictionaryEntry(uid, word, shortcut, language, emojiHint)
            } else {
                repository.updateDictionaryEntry(uid, entryId, word, shortcut, language, frequency, emojiHint)
            }
            result.fold(
                onSuccess = { _statusMessage.value = "Synced \"$word\" to cloud dictionary" },
                onFailure = { _statusMessage.value = it.localizedMessage ?: "Failed to save entry" }
            )
        }
    }

    fun deleteDictionaryEntry(entryId: String) {
        val uid = currentUserId
        if (uid == null || repository == null) {
            cache.deleteLocalDictionaryEntry(entryId)
            _statusMessage.value = "Word removed from dictionary"
            return
        }

        viewModelScope.launch {
            repository.deleteDictionaryEntry(uid, entryId).fold(
                onSuccess = { _statusMessage.value = "Word removed from cloud dictionary" },
                onFailure = { _statusMessage.value = it.localizedMessage ?: "Failed to delete entry" }
            )
        }
    }

    fun updateSettings(transform: (KeyboardSettings) -> KeyboardSettings) {
        val current = when (val s = settingsState.value) {
            is UiState.Success -> s.data
            else -> cache.settings.value
        }
        val updated = transform(current)
        cache.updateSettings(updated)
        val uid = currentUserId
        if (uid != null && repository != null) {
            viewModelScope.launch {
                repository.saveKeyboardSettings(uid, updated).onFailure {
                    _statusMessage.value = it.localizedMessage ?: "Failed to sync settings"
                }
            }
        }
    }

    fun applyTheme(themeId: String, cornerRadiusDp: Int? = null) {
        updateSettings { prev ->
            prev.copy(
                themeId = themeId,
                keyCornerRadiusDp = (cornerRadiusDp?.toLong() ?: prev.keyCornerRadiusDp).coerceIn(2L, 22L)
            )
        }
        _statusMessage.value = if (currentUserId != null) {
            "Theme synced across devices"
        } else {
            "Theme applied"
        }
    }

    fun saveAndApplyCustomTheme(
        name: String,
        primaryHex: String,
        surfaceHex: String,
        keyBgHex: String,
        keyTextHex: String,
        accentHex: String,
        keyStyle: KeyStyle
    ) {
        val uid = currentUserId
        if (uid == null || repository == null) {
            val createdId = cache.addLocalCustomTheme(
                name = name,
                primaryHex = primaryHex,
                surfaceHex = surfaceHex,
                keyBgHex = keyBgHex,
                keyTextHex = keyTextHex,
                accentHex = accentHex,
                keyStyle = keyStyle
            )
            updateSettings { prev ->
                prev.copy(
                    themeId = createdId,
                    customPrimaryHex = primaryHex,
                    customSurfaceHex = surfaceHex,
                    customKeyBgHex = keyBgHex,
                    customKeyTextHex = keyTextHex,
                    keyCornerRadiusDp = keyStyle.cornerDp.toLong()
                )
            }
            _statusMessage.value = "Saved & applied \"$name\""
            return
        }

        viewModelScope.launch {
            val result = repository.saveCustomTheme(
                userId = uid,
                name = name,
                primaryHex = primaryHex,
                surfaceHex = surfaceHex,
                keyBgHex = keyBgHex,
                keyTextHex = keyTextHex,
                accentHex = accentHex,
                keyStyle = keyStyle
            )
            result.fold(
                onSuccess = { createdThemeId ->
                    updateSettings { prev ->
                        prev.copy(
                            themeId = createdThemeId,
                            customPrimaryHex = primaryHex,
                            customSurfaceHex = surfaceHex,
                            customKeyBgHex = keyBgHex,
                            customKeyTextHex = keyTextHex,
                            keyCornerRadiusDp = keyStyle.cornerDp.toLong()
                        )
                    }
                    _statusMessage.value = "Saved & applied \"$name\""
                },
                onFailure = {
                    _statusMessage.value = it.localizedMessage ?: "Failed to save custom theme"
                }
            )
        }
    }

    fun deleteCustomTheme(themeId: String) {
        val uid = currentUserId
        if (uid == null || repository == null) {
            cache.deleteLocalCustomTheme(themeId)
            if (cache.settings.value.themeId == themeId) {
                applyTheme("bengal_indigo", 10)
            } else {
                _statusMessage.value = "Custom theme deleted"
            }
            return
        }

        viewModelScope.launch {
            repository.deleteCustomTheme(uid, themeId).fold(
                onSuccess = {
                    if (cache.settings.value.themeId == themeId) {
                        applyTheme("bengal_indigo", 10)
                    } else {
                        _statusMessage.value = "Custom theme deleted"
                    }
                },
                onFailure = { _statusMessage.value = it.localizedMessage ?: "Failed to delete theme" }
            )
        }
    }

    fun setBanglaMode(mode: BanglaMode) {
        updateSettings { it.copy(banglaMode = mode.name) }
    }

    fun updateHideConfig(transform: (KeyboardHideConfig) -> KeyboardHideConfig) {
        val updated = transform(cache.hideConfig.value)
        cache.updateHideConfig(updated)
        if (cache.settings.value.emojiSuggestionsEnabled != !updated.hideQuickEmojiBar) {
            updateSettings { it.copy(emojiSuggestionsEnabled = !updated.hideQuickEmojiBar) }
        }
    }

    fun resetHideConfig() {
        cache.resetHideConfig()
        updateSettings { it.copy(emojiSuggestionsEnabled = false) }
        _statusMessage.value = "All keyboard keys restored"
    }

    fun setBackgroundImageFromUri(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            val savedPath = withContext(Dispatchers.IO) {
                KeyboardBackgroundStorage.saveBackgroundFromUri(appContext, uri)
            }
            if (savedPath != null) {
                cache.updateBackgroundConfig(cache.backgroundConfig.value.copy(imagePath = savedPath))
                _statusMessage.value = "Keyboard background photo applied"
            } else {
                _statusMessage.value = "Could not load selected photo"
            }
        }
    }

    fun updateBackgroundConfig(transform: (KeyboardBackgroundConfig) -> KeyboardBackgroundConfig) {
        cache.updateBackgroundConfig(transform(cache.backgroundConfig.value))
    }

    fun removeBackgroundImage() {
        cache.clearBackgroundImage()
        _statusMessage.value = "Background photo removed"
    }

    fun updateErgonomicsConfig(transform: (KeyboardErgonomicsConfig) -> KeyboardErgonomicsConfig) {
        cache.updateErgonomicsConfig(transform(cache.ergonomicsConfig.value))
    }

    fun toggleEnabledLanguage(option: KeyboardLanguageOption) {
        val currentEnabled = cache.ergonomicsConfig.value.enabledLanguages
            .ifEmpty { KeyboardLanguageOption.entries }
        val nextEnabled = if (option in currentEnabled) {
            if (currentEnabled.size <= 1) {
                _statusMessage.value = "কমপক্ষে ১টি ভাষা চালু রাখতে হবে"
                return
            }
            currentEnabled.filterNot { it == option }
        } else {
            KeyboardLanguageOption.entries.filter { it in currentEnabled || it == option }
        }
        cache.updateErgonomicsConfig(
            cache.ergonomicsConfig.value.copy(enabledLanguages = nextEnabled)
        )
        val activeLang = cache.activeLanguage.value
        val activeBanglaMode = cache.settings.value.safeBanglaMode()
        if (option !in nextEnabled && option.matches(activeLang, activeBanglaMode)) {
            val fallback = nextEnabled.first()
            cache.setActiveLanguage(fallback.language)
            if (fallback.banglaMode != null) {
                setBanglaMode(fallback.banglaMode)
            }
        }
    }

    fun addClipboardText(text: String) {
        cache.addClipboardText(text)
        _statusMessage.value = "Copied to AA keyboard Clipboard"
    }

    fun deleteCustomTextStyle(styleId: String) {
        cache.deleteCustomTextStyle(styleId)
        _statusMessage.value = "ইমপোর্ট করা ফন্ট স্টাইল মুছে ফেলা হয়েছে"
    }

    fun exportPinnedClipboard(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            _transferBusyMessage.value = "পিন করা ক্লিপবোর্ড এক্সপোর্ট হচ্ছে…"
            val result = withContext(Dispatchers.IO) {
                DataTransferManager.exportPinnedClipboardToUri(appContext, uri, cache)
            }
            _transferBusyMessage.value = null
            _statusMessage.value = result.message
        }
    }

    fun importPinnedClipboard(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            _transferBusyMessage.value = "পিন করা ক্লিপবোর্ড ইমপোর্ট হচ্ছে…"
            val result = withContext(Dispatchers.IO) {
                DataTransferManager.importPinnedClipboardFromUri(appContext, uri, cache)
            }
            _transferBusyMessage.value = null
            _statusMessage.value = result.message
        }
    }

    fun exportFontStylesByLanguage(context: Context, uri: Uri, category: StyleCategory) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            _transferBusyMessage.value = "${DataTransferManager.languageDisplayName(category)} ফন্ট স্টাইল এক্সপোর্ট হচ্ছে…"
            val result = withContext(Dispatchers.IO) {
                DataTransferManager.exportFontStylesByLanguageToUri(appContext, uri, category, cache)
            }
            _transferBusyMessage.value = null
            _statusMessage.value = result.message
        }
    }

    fun importFontStylesByLanguage(context: Context, uri: Uri, category: StyleCategory) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            _transferBusyMessage.value = "${DataTransferManager.languageDisplayName(category)} ফন্ট স্টাইল ইমপোর্ট হচ্ছে…"
            val result = withContext(Dispatchers.IO) {
                DataTransferManager.importFontStylesByLanguageFromUri(appContext, uri, category, cache)
            }
            _transferBusyMessage.value = null
            _statusMessage.value = result.message
        }
    }

    fun exportOfflineVoiceModel(context: Context, uri: Uri, language: WordLanguage) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            val langLabel = if (language == WordLanguage.BN) "বাংলা" else "English"
            _transferBusyMessage.value = "$langLabel অফলাইন ভয়েস মডেল (.zip) এক্সপোর্ট হচ্ছে…"
            val result = withContext(Dispatchers.IO) {
                DataTransferManager.exportOfflineVoiceModelToUri(appContext, uri, language)
            }
            _transferBusyMessage.value = null
            _statusMessage.value = result.message
        }
    }

    fun importOfflineVoiceModel(context: Context, uri: Uri, language: WordLanguage) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            val langLabel = if (language == WordLanguage.BN) "বাংলা" else "English"
            _transferBusyMessage.value = "$langLabel অফলাইন ভয়েস মডেল (.zip) ইমপোর্ট হচ্ছে…"
            val result = withContext(Dispatchers.IO) {
                DataTransferManager.importOfflineVoiceModelFromUri(appContext, uri, language)
            }
            _transferBusyMessage.value = null
            _statusMessage.value = result.message
        }
    }

    private companion object {
        const val TAG = "BornoStudioVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
