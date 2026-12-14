package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.data.BornoSyncRepository
import com.example.data.KeyboardLocalCache
import com.example.ui.screens.CloudDictionaryScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StudioSandboxScreen
import com.example.ui.screens.TextStylesScreen
import com.example.ui.screens.ThemeStudioScreen
import com.example.ui.theme.BanglaBodyFontFamily
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore

enum class StudioTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
) {
    SANDBOX(R.string.nav_home, Icons.Filled.Keyboard, Icons.Outlined.Keyboard, "nav_studio"),
    STYLES(R.string.nav_styles, Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome, "nav_styles"),
    THEMES(R.string.nav_themes, Icons.Filled.ColorLens, Icons.Outlined.ColorLens, "nav_themes"),
    DICTIONARY(R.string.nav_dictionary, Icons.Filled.Book, Icons.Outlined.Book, "nav_dictionary"),
    SETTINGS(R.string.nav_settings, Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BornoStudioShell(
    currentUser: FirebaseUser?,
    autoPromptMicPermission: Boolean,
    onMicPromptHandled: () -> Unit,
    autoOpenThemesTab: Boolean = false,
    onOpenThemesHandled: () -> Unit = {},
    onSignedOut: () -> Unit
) {
    val currentUserId = currentUser?.uid
    val viewModelKey = currentUserId ?: "guest"
    val viewModel: BornoStudioViewModel = viewModel(
        key = viewModelKey,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val cache = KeyboardLocalCache.get(app)
                val repo = if (currentUserId != null) {
                    runCatching {
                        val databaseId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(databaseId)
                        BornoSyncRepository(db = db, cache = cache)
                    }.getOrNull()
                } else {
                    null
                }
                BornoStudioViewModel(repository = repo, cache = cache, currentUserId = currentUserId)
            }
        }
    )

    var currentTab by rememberSaveable { mutableStateOf(StudioTab.SANDBOX) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(autoOpenThemesTab) {
        if (autoOpenThemesTab) {
            currentTab = StudioTab.THEMES
            onOpenThemesHandled()
        }
    }

    LaunchedEffect(autoPromptMicPermission) {
        if (autoPromptMicPermission) {
            currentTab = StudioTab.SANDBOX
        }
    }

    val statusMessage by viewModel.statusMessage.collectAsState()
    LaunchedEffect(statusMessage) {
        val msg = statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    val dictionaryState by viewModel.dictionaryState.collectAsState()
    val settingsState by viewModel.settingsState.collectAsState()
    val customThemesState by viewModel.customThemesState.collectAsState()
    val activeTextStyleId by viewModel.activeTextStyleId.collectAsState()

    val resolvedSettings = when (val s = settingsState) {
        is UiState.Success -> s.data
        else -> viewModel.cache.settings.value
    }
    val resolvedCustomThemes = when (val t = customThemesState) {
        is UiState.Success -> t.data
        else -> emptyList()
    }

    BackHandler(enabled = currentTab != StudioTab.SANDBOX) {
        currentTab = StudioTab.SANDBOX
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideScreen = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Row {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = " • বাংলা",
                                style = MaterialTheme.typography.titleLarge,
                                fontFamily = BanglaBodyFontFamily,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            },
            bottomBar = {
                if (!isWideScreen) {
                    NavigationBar {
                        StudioTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isWideScreen) {
                    NavigationRail {
                        StudioTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (currentTab) {
                        StudioTab.SANDBOX -> StudioSandboxScreen(
                            viewModel = viewModel,
                            settings = resolvedSettings,
                            customThemes = resolvedCustomThemes,
                            activeTextStyleId = activeTextStyleId,
                            autoPromptMicPermission = autoPromptMicPermission,
                            onMicPromptHandled = onMicPromptHandled,
                            onNavigateToThemes = { currentTab = StudioTab.THEMES },
                            onSaveWordClick = { word, lang ->
                                viewModel.saveDictionaryEntry(
                                    entryId = null,
                                    word = word,
                                    shortcut = "",
                                    language = lang,
                                    frequency = 1L,
                                    emojiHint = ""
                                )
                            }
                        )

                        StudioTab.STYLES -> TextStylesScreen(
                            viewModel = viewModel,
                            activeStyleId = activeTextStyleId
                        )

                        StudioTab.THEMES -> ThemeStudioScreen(
                            viewModel = viewModel,
                            settings = resolvedSettings,
                            customThemes = resolvedCustomThemes
                        )

                        StudioTab.DICTIONARY -> CloudDictionaryScreen(
                            viewModel = viewModel,
                            dictionaryState = dictionaryState,
                            currentUser = currentUser
                        )

                        StudioTab.SETTINGS -> SettingsScreen(
                            viewModel = viewModel,
                            settings = resolvedSettings,
                            currentUser = currentUser,
                            onSignedOut = onSignedOut
                        )
                    }
                }
            }
        }
    }
}
