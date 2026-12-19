package com.example

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.auth.GoogleSignInPromptSheet
import com.example.auth.attemptAutoSignIn
import com.example.auth.signOut
import com.example.data.AppContainer
import com.example.data.UserUiPreferences
import com.example.model.ThemePreference
import com.example.ui.navigation.FolioNavGraph
import com.example.ui.theme.FolioDocsTheme
import com.google.firebase.auth.FirebaseAuth

class MainActivity : ComponentActivity() {
    private val pendingOpenUri = mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            pendingOpenUri.value = extractOpenWithUri(intent)
        }
        setContent {
            AppRoot(
                pendingOpenUri = pendingOpenUri.value,
                onOpenUriConsumed = { pendingOpenUri.value = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractOpenWithUri(intent)?.let { uri ->
            pendingOpenUri.value = uri
        }
    }

    private fun extractOpenWithUri(intent: Intent?): Uri? {
        if (intent?.action != Intent.ACTION_VIEW) return null
        val uri = intent.data ?: return null
        return when (uri.scheme) {
            ContentResolver.SCHEME_CONTENT,
            ContentResolver.SCHEME_FILE -> uri
            else -> null
        }
    }
}

@Composable
private fun AppRoot(
    pendingOpenUri: Uri?,
    onOpenUriConsumed: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val appContainer = remember(context) { AppContainer(context.applicationContext) }
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val preferences by appContainer.preferencesRepository.preferencesFlow
        .collectAsStateWithLifecycle(initialValue = UserUiPreferences())
    val darkTheme = when (preferences.themePreference) {
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
    }

    FolioDocsTheme(darkTheme = darkTheme) {
        val firebaseAuth = appContainer.auth
        var currentUser by remember(firebaseAuth) { mutableStateOf(firebaseAuth?.currentUser) }
        var signInPromptReason by remember { mutableStateOf<String?>(null) }

        DisposableEffect(firebaseAuth) {
            if (firebaseAuth == null) {
                return@DisposableEffect onDispose {}
            }
            val listener = FirebaseAuth.AuthStateListener { auth ->
                currentUser = auth.currentUser
            }
            firebaseAuth.addAuthStateListener(listener)
            onDispose { firebaseAuth.removeAuthStateListener(listener) }
        }

        // Quietly restore an existing Google session if already authorized, without blocking startup
        LaunchedEffect(firebaseAuth) {
            if (firebaseAuth == null) return@LaunchedEffect
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = { currentUser = firebaseAuth.currentUser },
                onUnauthenticated = {},
                scope = scope
            )
        }

        FolioNavGraph(
            appContainer = appContainer,
            user = currentUser,
            pendingOpenUri = pendingOpenUri,
            onOpenUriConsumed = onOpenUriConsumed,
            onRequestSignIn = { reason -> signInPromptReason = reason },
            onSignOut = { signOut(credentialManager, scope) }
        )

        signInPromptReason?.let { reason ->
            GoogleSignInPromptSheet(
                reason = reason,
                onDismiss = { signInPromptReason = null },
                onAuthSuccess = {
                    signInPromptReason = null
                    currentUser = appContainer.auth?.currentUser
                }
            )
        }
    }
}
