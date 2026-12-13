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
import com.example.data.configureAppCheck
import com.example.ime.BornoInputMethodService
import com.example.ui.BornoStudioShell
import com.example.ui.theme.MyApplicationTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {

    private var requestMicFromIme by mutableStateOf(false)
    private var openThemesFromIme by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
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

@Composable
fun AppContent(
    autoPromptMicPermission: Boolean,
    onMicPromptHandled: () -> Unit,
    autoOpenThemesTab: Boolean,
    onOpenThemesHandled: () -> Unit
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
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
