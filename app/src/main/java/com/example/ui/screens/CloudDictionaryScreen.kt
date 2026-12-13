package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.data.DictionaryEntry
import com.example.data.WordLanguage
import com.example.ui.BornoStudioViewModel
import com.example.ui.UiState
import com.example.ui.auth.onGoogleSignInClicked
import com.example.ui.theme.BanglaBodyFontFamily
import com.google.firebase.auth.FirebaseUser

@Composable
fun CloudDictionaryScreen(
    viewModel: BornoStudioViewModel,
    dictionaryState: UiState<List<DictionaryEntry>>,
    currentUser: FirebaseUser?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    var isSigningIn by remember { mutableStateOf(false) }
    var syncError by remember { mutableStateOf<String?>(null) }

    var searchQuery by remember { mutableStateOf("") }
    var languageFilter by remember { mutableStateOf<WordLanguage?>(null) }
    var showEditorDialog by remember { mutableStateOf(false) }
    var editingEntry by remember { mutableStateOf<DictionaryEntry?>(null) }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editingEntry = null
                    showEditorDialog = true
                },
                modifier = Modifier.testTag("add_dictionary_word_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.dictionary_add_word))
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Local / Optional Cloud Sync Status Header
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    ),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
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
                                    imageVector = if (currentUser != null) Icons.Default.CloudDone else Icons.Default.CloudOff,
                                    contentDescription = null,
                                    tint = if (currentUser != null) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = if (currentUser != null) "Cloud Dictionary Active" else "On-Device Dictionary",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = if (currentUser != null) {
                                            currentUser.email ?: "Synced to your Google account"
                                        } else {
                                            "Saved locally on device — sign in optional for cloud sync"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (dictionaryState is UiState.Success) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.2f))
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = "${dictionaryState.data.size} words",
                                        color = MaterialTheme.colorScheme.secondary,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        if (currentUser == null) {
                            OutlinedButton(
                                onClick = {
                                    syncError = null
                                    isSigningIn = true
                                    onGoogleSignInClicked(
                                        context = context,
                                        credentialManager = credentialManager,
                                        onAuthSuccess = { isSigningIn = false },
                                        onAuthError = { msg ->
                                            isSigningIn = false
                                            syncError = msg
                                        },
                                        scope = scope,
                                        onAuthCancelled = { isSigningIn = false }
                                    )
                                },
                                enabled = !isSigningIn,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("optional_sync_signin_button")
                            ) {
                                Icon(Icons.Default.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(if (isSigningIn) "Connecting…" else "Optional: Sync with Google")
                            }
                            if (syncError != null) {
                                Text(
                                    text = syncError.orEmpty(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }

                // Search & Language Filter
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    placeholder = { Text("Search words, shortcuts, or emojis…") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dictionary_search_input")
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = languageFilter == null,
                        onClick = { languageFilter = null },
                        label = { Text("All") }
                    )
                    FilterChip(
                        selected = languageFilter == WordLanguage.BN,
                        onClick = { languageFilter = WordLanguage.BN },
                        label = { Text("বাংলা", fontFamily = BanglaBodyFontFamily) }
                    )
                    FilterChip(
                        selected = languageFilter == WordLanguage.EN,
                        onClick = { languageFilter = WordLanguage.EN },
                        label = { Text("English") }
                    )
                }

                when (dictionaryState) {
                    UiState.Loading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }

                    is UiState.Error -> {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = dictionaryState.message,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }

                    is UiState.Success -> {
                        val filtered = remember(dictionaryState.data, searchQuery, languageFilter) {
                            val q = searchQuery.trim().lowercase()
                            dictionaryState.data.filter { entry ->
                                val matchesLang = languageFilter == null || entry.safeLanguage() == languageFilter
                                val matchesQuery = q.isEmpty() ||
                                    entry.word.lowercase().contains(q) ||
                                    entry.shortcut.lowercase().contains(q) ||
                                    entry.emojiHint.contains(q)
                                matchesLang && matchesQuery
                            }
                        }

                        if (filtered.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 36.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = stringResource(R.string.dictionary_empty),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(bottom = 84.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(filtered, key = { it.id }) { entry ->
                                    DictionaryEntryCard(
                                        entry = entry,
                                        onEdit = {
                                            editingEntry = entry
                                            showEditorDialog = true
                                        },
                                        onDelete = {
                                            viewModel.deleteDictionaryEntry(entry.id)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditorDialog) {
        DictionaryEntryDialog(
            initialEntry = editingEntry,
            isCloudSynced = currentUser != null,
            onDismiss = { showEditorDialog = false },
            onSave = { word, shortcut, lang, emoji ->
                viewModel.saveDictionaryEntry(
                    entryId = editingEntry?.id,
                    word = word,
                    shortcut = shortcut,
                    language = lang,
                    frequency = editingEntry?.frequency ?: 1L,
                    emojiHint = emoji
                )
                showEditorDialog = false
            }
        )
    }
}

@Composable
private fun DictionaryEntryCard(
    entry: DictionaryEntry,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit)
            .testTag("dictionary_entry_card_${entry.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = entry.word,
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = BanglaBodyFontFamily
                    )
                    if (entry.emojiHint.isNotBlank()) {
                        Text(text = entry.emojiHint, fontSize = 18.sp)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = entry.safeLanguage().name,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                if (entry.shortcut.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "Shortcut: \"${entry.shortcut}\" → ${entry.word}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontFamily = BanglaBodyFontFamily
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onEdit) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Edit dictionary entry",
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Delete dictionary entry",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun DictionaryEntryDialog(
    initialEntry: DictionaryEntry?,
    isCloudSynced: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (word: String, shortcut: String, language: WordLanguage, emojiHint: String) -> Unit
) {
    var word by remember { mutableStateOf(initialEntry?.word.orEmpty()) }
    var shortcut by remember { mutableStateOf(initialEntry?.shortcut.orEmpty()) }
    var language by remember { mutableStateOf(initialEntry?.safeLanguage() ?: WordLanguage.BN) }
    var emojiHint by remember { mutableStateOf(initialEntry?.emojiHint.orEmpty()) }

    val isWordValid = word.trim().length in 1..60

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (initialEntry == null) "Add Word" else "Edit Word")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = word,
                    onValueChange = { if (it.length <= 60) word = it },
                    label = { Text("Word or Phrase") },
                    placeholder = { Text("e.g. ভালোবাসা or AA keyboard") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_word_input")
                )
                OutlinedTextField(
                    value = shortcut,
                    onValueChange = { if (it.length <= 24) shortcut = it },
                    label = { Text("Shortcut (optional)") },
                    placeholder = { Text("e.g. lv or brb") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_shortcut_input")
                )
                OutlinedTextField(
                    value = emojiHint,
                    onValueChange = { if (it.length <= 16) emojiHint = it },
                    label = { Text("Emoji Hint (optional)") },
                    placeholder = { Text("e.g. ❤️ or 🙏") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = language == WordLanguage.BN,
                        onClick = { language = WordLanguage.BN },
                        label = { Text("Bangla (BN)") }
                    )
                    FilterChip(
                        selected = language == WordLanguage.EN,
                        onClick = { language = WordLanguage.EN },
                        label = { Text("English (EN)") }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(word.trim(), shortcut.trim(), language, emojiHint.trim()) },
                enabled = isWordValid,
                modifier = Modifier.testTag("dialog_save_word_button")
            ) {
                Text(if (isCloudSynced) "Save & Sync" else "Save Word")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
