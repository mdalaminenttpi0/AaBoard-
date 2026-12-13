package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.tasks.await

/**
 * Firestore synchronization repository for personal bilingual dictionary, keyboard preferences,
 * and custom themes. Always uses R.string.firestore_database_id and enforces auth gating.
 */
class BornoSyncRepository(
    private val db: FirebaseFirestore,
    private val cache: KeyboardLocalCache,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        cache = KeyboardLocalCache.get(context.applicationContext)
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeDictionary(userId: String): Flow<List<DictionaryEntry>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch for dictionary stream." }
        val path = "users/$uid/dictionary"
        emitAll(
            db.collection("users").document(uid).collection("dictionary")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        DictionaryEntry::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.frequency }
                }
                .onEach { entries ->
                    cache.updateDictionary(entries)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeSettings(userId: String): Flow<KeyboardSettings?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch for settings stream." }
        val docRef = db.collection("users").document(uid).collection("settings").document("preferences")
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            KeyboardSettings::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .onEach { settings ->
                    if (settings != null) {
                        cache.updateSettings(settings)
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    fun observeCustomThemes(userId: String): Flow<List<CustomTheme>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch for themes stream." }
        val path = "users/$uid/themes"
        emitAll(
            db.collection("users").document(uid).collection("themes")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CustomTheme::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun addDictionaryEntry(
        userId: String,
        word: String,
        shortcut: String,
        language: WordLanguage,
        emojiHint: String
    ): Result<Unit> {
        var docPath = "users/$userId/dictionary"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val trimmedWord = word.trim()
            val trimmedShortcut = shortcut.trim()
            val trimmedEmoji = emojiHint.trim()
            require(trimmedWord.length in 1..60) { "Word must be between 1 and 60 characters." }
            require(trimmedShortcut.length <= 24) { "Shortcut must be 24 characters or fewer." }
            require(trimmedEmoji.length <= 16) { "Emoji hint must be 16 characters or fewer." }

            val docRef = db.collection("users").document(uid).collection("dictionary").document()
            docPath = docRef.path
            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "word" to trimmedWord,
                "language" to language.name,
                "frequency" to 1L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (trimmedShortcut.isNotEmpty()) payload["shortcut"] = trimmedShortcut
            if (trimmedEmoji.isNotEmpty()) payload["emojiHint"] = trimmedEmoji

            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateDictionaryEntry(
        userId: String,
        entryId: String,
        word: String,
        shortcut: String,
        language: WordLanguage,
        frequency: Long,
        emojiHint: String
    ): Result<Unit> {
        var docPath = "users/$userId/dictionary/$entryId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            require(entryId.isNotBlank()) { "Entry ID must not be blank." }
            val trimmedWord = word.trim()
            val trimmedShortcut = shortcut.trim()
            val trimmedEmoji = emojiHint.trim()
            require(trimmedWord.length in 1..60) { "Word must be between 1 and 60 characters." }
            require(trimmedShortcut.length <= 24) { "Shortcut must be 24 characters or fewer." }
            require(trimmedEmoji.length <= 16) { "Emoji hint must be 16 characters or fewer." }

            val docRef = db.collection("users").document(uid).collection("dictionary").document(entryId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "word" to trimmedWord,
                    "shortcut" to trimmedShortcut,
                    "language" to language.name,
                    "frequency" to frequency.coerceIn(0L, 1_000_000L),
                    "emojiHint" to trimmedEmoji,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun incrementDictionaryFrequency(userId: String, entryId: String): Result<Unit> {
        var docPath = "users/$userId/dictionary/$entryId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            require(entryId.isNotBlank()) { "Entry ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("dictionary").document(entryId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "frequency" to FieldValue.increment(1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteDictionaryEntry(userId: String, entryId: String): Result<Unit> {
        var docPath = "users/$userId/dictionary/$entryId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            require(entryId.isNotBlank()) { "Entry ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("dictionary").document(entryId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun seedStarterBilingualDictionaryIfEmpty(userId: String): Result<Unit> {
        var path = "users/$userId/dictionary"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val colRef = db.collection("users").document(uid).collection("dictionary")
            path = colRef.path
            val existing = colRef.limit(1).get().await()
            if (!existing.isEmpty) return Result.success(Unit)

            val starterWords = listOf(
                Triple("ভালোবাসা", "lv", WordLanguage.BN) to "❤️",
                Triple("ধন্যবাদ", "dhn", WordLanguage.BN) to "🙏",
                Triple("বাংলাদেশ", "bd", WordLanguage.BN) to "🇧🇩",
                Triple("আসসালামু আলাইকুম", "slm", WordLanguage.BN) to "🌙",
                Triple("Be right back", "brb", WordLanguage.EN) to "⏳",
                Triple("On my way", "omw", WordLanguage.EN) to "🚀"
            )
            val batch = db.batch()
            starterWords.forEachIndexed { idx, (triple, emoji) ->
                val (word, shortcut, lang) = triple
                val docRef = colRef.document("starter_$idx")
                batch.set(
                    docRef,
                    mapOf(
                        "userId" to uid,
                        "word" to word,
                        "shortcut" to shortcut,
                        "language" to lang.name,
                        "frequency" to (6L - idx),
                        "emojiHint" to emoji,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun saveKeyboardSettings(userId: String, settings: KeyboardSettings): Result<Unit> {
        var docPath = "users/$userId/settings/preferences"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val validated = settings.copy(
                userId = uid,
                themeId = settings.themeId.trim().take(40).ifBlank { "bengal_indigo" },
                customPrimaryHex = sanitizeHex(settings.customPrimaryHex, "#3B82F6"),
                customSurfaceHex = sanitizeHex(settings.customSurfaceHex, "#0F172A"),
                customKeyBgHex = sanitizeHex(settings.customKeyBgHex, "#1E293B"),
                customKeyTextHex = sanitizeHex(settings.customKeyTextHex, "#F8FAFC"),
                banglaMode = settings.safeBanglaMode().name,
                keyCornerRadiusDp = settings.keyCornerRadiusDp.coerceIn(0L, 24L)
            )
            cache.updateSettings(validated)

            val docRef = db.collection("users").document(uid)
                .collection("settings").document("preferences")
            docPath = docRef.path
            val snapshot = docRef.get().await()

            if (snapshot.exists()) {
                docRef.update(
                    mapOf(
                        "themeId" to validated.themeId,
                        "customPrimaryHex" to validated.customPrimaryHex,
                        "customSurfaceHex" to validated.customSurfaceHex,
                        "customKeyBgHex" to validated.customKeyBgHex,
                        "customKeyTextHex" to validated.customKeyTextHex,
                        "banglaMode" to validated.banglaMode,
                        "autoCorrectEnabled" to validated.autoCorrectEnabled,
                        "emojiSuggestionsEnabled" to validated.emojiSuggestionsEnabled,
                        "voiceTypingEnabled" to validated.voiceTypingEnabled,
                        "hapticEnabled" to validated.hapticEnabled,
                        "keyCornerRadiusDp" to validated.keyCornerRadiusDp,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "themeId" to validated.themeId,
                        "customPrimaryHex" to validated.customPrimaryHex,
                        "customSurfaceHex" to validated.customSurfaceHex,
                        "customKeyBgHex" to validated.customKeyBgHex,
                        "customKeyTextHex" to validated.customKeyTextHex,
                        "banglaMode" to validated.banglaMode,
                        "autoCorrectEnabled" to validated.autoCorrectEnabled,
                        "emojiSuggestionsEnabled" to validated.emojiSuggestionsEnabled,
                        "voiceTypingEnabled" to validated.voiceTypingEnabled,
                        "hapticEnabled" to validated.hapticEnabled,
                        "keyCornerRadiusDp" to validated.keyCornerRadiusDp,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveCustomTheme(
        userId: String,
        name: String,
        primaryHex: String,
        surfaceHex: String,
        keyBgHex: String,
        keyTextHex: String,
        accentHex: String,
        keyStyle: KeyStyle
    ): Result<String> {
        var docPath = "users/$userId/themes"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val trimmedName = name.trim()
            require(trimmedName.length in 1..40) { "Theme name must be 1 to 40 characters." }

            val docRef = db.collection("users").document(uid).collection("themes").document()
            docPath = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "name" to trimmedName,
                    "primaryHex" to sanitizeHex(primaryHex, "#3B82F6"),
                    "surfaceHex" to sanitizeHex(surfaceHex, "#0F172A"),
                    "keyBgHex" to sanitizeHex(keyBgHex, "#1E293B"),
                    "keyTextHex" to sanitizeHex(keyTextHex, "#F8FAFC"),
                    "accentHex" to sanitizeHex(accentHex, "#10B981"),
                    "keyStyle" to keyStyle.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteCustomTheme(userId: String, themeId: String): Result<Unit> {
        var docPath = "users/$userId/themes/$themeId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            require(themeId.isNotBlank()) { "Theme ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("themes").document(themeId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    private fun sanitizeHex(raw: String, fallback: String): String {
        val trimmed = raw.trim()
        val regex = Regex("^#[0-9A-Fa-f]{6}([0-9A-Fa-f]{2})?$")
        return if (regex.matches(trimmed)) trimmed.uppercase() else fallback
    }
}
