package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import android.content.Context
import android.util.Log
import com.example.data.configureAppCheck
import com.example.ime.BornoInputMethodService
import com.example.ui.BornoStudioShell
import com.example.ui.theme.MyApplicationTheme
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

private const val MAIN_TAG = "AAKeyboardMain"

class MainActivity : ComponentActivity() {

    private var requestMicFromIme by mutableStateOf(false)
    private var openThemesFromIme by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching { configureAppCheck(this, intent) }
            .onFailure { Log.w(MAIN_TAG, "App Check init skipped", it) }
        runCatching { enableEdgeToEdge() }
            .onFailure { Log.w(MAIN_TAG, "Edge-to-edge init skipped", it) }
        requestMicFromIme = intent?.getBooleanExtra(
            BornoInputMethodService.EXTRA_REQUEST_MIC_PERMISSION,
            false
        ) == true
        openThemesFromIme = intent?.getBooleanExtra(
            BornoInputMethodService.EXTRA_OPEN_THEMES_TAB,
            false
        ) == true

        setContent {
            MyApplicationTheme {
                AppContent(
                    autoPromptMicPermission = requestMicFromIme,
                    onMicPromptHandled = { requestMicFromIme = false },
                    autoOpenThemesTab = openThemesFromIme,
                    onOpenThemesHandled = { openThemesFromIme = false }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(BornoInputMethodService.EXTRA_REQUEST_MIC_PERMISSION, false)) {
            requestMicFromIme = true
        }
        if (intent.getBooleanExtra(BornoInputMethodService.EXTRA_OPEN_THEMES_TAB, false)) {
            openThemesFromIme = true
        }
    }
}

private fun safeFirebaseAuth(context: Context): FirebaseAuth? {
    return try {
        val appContext = context.applicationContext
        if (FirebaseApp.getApps(appContext).isEmpty()) {
            FirebaseApp.initializeApp(appContext)
        }
        if (FirebaseApp.getApps(appContext).isEmpty()) {
            null
        } else {
            Firebase.auth
        }
    } catch (e: Throwable) {
        if (e is VirtualMachineError) throw e
        Log.w(MAIN_TAG, "FirebaseAuth unavailable; continuing in offline guest mode", e)
        null
    }
}

@Composable
fun AppContent(
    autoPromptMicPermission: Boolean,
    onMicPromptHandled: () -> Unit,
    autoOpenThemesTab: Boolean,
    onOpenThemesHandled: () -> Unit
) {
    val context = LocalContext.current
    val authInstance = remember(context) { safeFirebaseAuth(context) }
    var currentUser by remember(authInstance) {
        mutableStateOf(
            runCatching { authInstance?.currentUser }.getOrNull()
        )
    }

    DisposableEffect(authInstance) {
        if (authInstance == null) {
            return@DisposableEffect onDispose { }
        }
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = runCatching { auth.currentUser }.getOrNull()
        }
        runCatching { authInstance.addAuthStateListener(listener) }
        onDispose {
            runCatching { authInstance.removeAuthStateListener(listener) }
        }
    }

    val user = currentUser
    key(user?.uid ?: "guest") {
        BornoStudioShell(
            currentUser = user,
            autoPromptMicPermission = autoPromptMicPermission,
            onMicPromptHandled = onMicPromptHandled,
            autoOpenThemesTab = autoOpenThemesTab,
            onOpenThemesHandled = onOpenThemesHandled,
            onSignedOut = { currentUser = null }
        )
    }
}
