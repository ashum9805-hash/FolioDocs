package com.example

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.GoogleSignInPromptSheet
import com.example.auth.attemptAutoSignIn
import com.example.auth.signOut
import com.example.data.DocumentRepository
import com.example.data.LocalGuestStore
import com.example.data.NetworkMonitor
import com.example.data.PreferencesRepository
import com.example.data.UserUiPreferences
import com.example.engine.LocalFileVault
import com.example.model.FolioDocument
import com.example.model.ThemePreference
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.WorkspaceScreen
import com.example.ui.theme.FolioDocsTheme
import com.example.viewmodel.DashboardEvent
import com.example.viewmodel.DashboardViewModel
import com.example.viewmodel.WorkspaceViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.firestoreSettings

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AppRoot()
        }
    }
}

@Composable
private fun AppRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val prefsRepo = remember(context) { PreferencesRepository(context.applicationContext) }
    val preferences by prefsRepo.preferencesFlow.collectAsStateWithLifecycle(
        initialValue = UserUiPreferences()
    )
    val darkTheme = when (preferences.themePreference) {
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
    }

    FolioDocsTheme(darkTheme = darkTheme) {
        var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
        var signInPromptReason by remember { mutableStateOf<String?>(null) }
        var activeDocument by remember { mutableStateOf<FolioDocument?>(null) }

        DisposableEffect(Unit) {
            val listener = FirebaseAuth.AuthStateListener { auth ->
                currentUser = auth.currentUser
            }
            Firebase.auth.addAuthStateListener(listener)
            onDispose { Firebase.auth.removeAuthStateListener(listener) }
        }

        // Quietly restore an existing Google session if already authorized, without blocking startup
        LaunchedEffect(Unit) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = { currentUser = Firebase.auth.currentUser },
                onUnauthenticated = {},
                scope = scope
            )
        }

        val sessionKey = currentUser?.uid ?: "guest"
        key(sessionKey) {
            FolioAppContent(
                user = currentUser,
                preferencesRepository = prefsRepo,
                activeDocument = activeDocument,
                onActiveDocumentChange = { activeDocument = it },
                onRequestSignIn = { reason -> signInPromptReason = reason },
                onSignOut = {
                    activeDocument = null
                    signOut(credentialManager, scope)
                }
            )
        }

        signInPromptReason?.let { reason ->
            GoogleSignInPromptSheet(
                reason = reason,
                onDismiss = { signInPromptReason = null },
                onAuthSuccess = {
                    signInPromptReason = null
                    currentUser = Firebase.auth.currentUser
                }
            )
        }
    }
}

@Composable
private fun FolioAppContent(
    user: FirebaseUser?,
    preferencesRepository: PreferencesRepository,
    activeDocument: FolioDocument?,
    onActiveDocumentChange: (FolioDocument?) -> Unit,
    onRequestSignIn: (String) -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val uid = user?.uid
    val isSignedIn = !uid.isNullOrBlank()
    val vmKey = uid ?: "guest"

    val dashboardViewModel: DashboardViewModel = viewModel(
        key = vmKey,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId).also { instance ->
                    try {
                        instance.firestoreSettings = firestoreSettings {
                            setLocalCacheSettings(
                                PersistentCacheSettings.newBuilder()
                                    .setSizeBytes(100L * 1024L * 1024L)
                                    .build()
                            )
                        }
                    } catch (_: IllegalStateException) {
                    }
                }
                val vault = LocalFileVault(app)
                val networkMonitor = NetworkMonitor(app)
                val repository = DocumentRepository(
                    db = db,
                    fileVault = vault,
                    networkMonitor = networkMonitor
                )
                val guestStore = LocalGuestStore(app, vault)
                DashboardViewModel(
                    repository = repository,
                    guestStore = guestStore,
                    networkMonitor = networkMonitor,
                    preferencesRepository = preferencesRepository,
                    currentUserId = uid
                )
            }
        }
    )

    val dashboardState by dashboardViewModel.dashboardState.collectAsStateWithLifecycle()
    val searchQuery by dashboardViewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedFilter by dashboardViewModel.selectedFilter.collectAsStateWithLifecycle()
    val selectedFolder by dashboardViewModel.selectedFolder.collectAsStateWithLifecycle()
    val preferences by dashboardViewModel.preferences.collectAsStateWithLifecycle()
    val isOnline by dashboardViewModel.isOnline.collectAsStateWithLifecycle()
    val isBusy by dashboardViewModel.isBusy.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var pendingExportDoc by remember { mutableStateOf<FolioDocument?>(null) }

    val importDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            dashboardViewModel.importFromDevice(uri)
        }
    }

    val exportDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        val doc = pendingExportDoc
        pendingExportDoc = null
        if (result.resultCode == Activity.RESULT_OK && uri != null && doc != null) {
            dashboardViewModel.exportDocumentToUri(doc, uri)
        }
    }

    val launchExport: (FolioDocument) -> Unit = { doc ->
        pendingExportDoc = doc
        val type = doc.resolvedType()
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            this.type = type.mimeType
            putExtra(Intent.EXTRA_TITLE, "${doc.title}.${type.extension}")
        }
        exportDocumentLauncher.launch(intent)
    }

    LaunchedEffect(dashboardViewModel) {
        dashboardViewModel.events.collect { event ->
            when (event) {
                is DashboardEvent.OpenDocument -> onActiveDocumentChange(event.document)
                is DashboardEvent.ShowMessage -> snackbarHostState.showSnackbar(event.message)
                is DashboardEvent.LaunchShareIntent -> context.startActivity(event.intent)
                is DashboardEvent.RequireSignIn -> onRequestSignIn(event.reason)
            }
        }
    }

    Crossfade(targetState = activeDocument, label = "screen_transition") { openDoc ->
        if (openDoc == null) {
            DashboardScreen(
                isSignedIn = isSignedIn,
                userEmail = user?.email.orEmpty(),
                userName = user?.displayName.orEmpty(),
                dashboardState = dashboardState,
                searchQuery = searchQuery,
                selectedFilter = selectedFilter,
                selectedFolder = selectedFolder,
                preferences = preferences,
                isOnline = isOnline,
                isBusy = isBusy,
                snackbarHostState = snackbarHostState,
                onSearchChanged = dashboardViewModel::onSearchChanged,
                onFilterSelected = dashboardViewModel::onFilterSelected,
                onFolderSelected = dashboardViewModel::onFolderSelected,
                onToggleGridView = dashboardViewModel::setGridView,
                onSortChanged = dashboardViewModel::setSortOrder,
                onThemeChanged = dashboardViewModel::setThemePreference,
                onImportFromDevice = {
                    importDocumentLauncher.launch(
                        arrayOf(
                            "application/pdf",
                            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                            "application/vnd.ms-powerpoint",
                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                            "application/msword",
                            "text/plain",
                            "text/*"
                        )
                    )
                },
                onCreateDocument = dashboardViewModel::createNewDocument,
                onOpenDocument = { doc -> onActiveDocumentChange(doc) },
                onTogglePin = dashboardViewModel::togglePinned,
                onMoveFolder = dashboardViewModel::moveToFolder,
                onExportDocument = launchExport,
                onShareDocument = dashboardViewModel::shareDocument,
                onDeleteDocument = dashboardViewModel::deleteDocument,
                onRequestSignIn = onRequestSignIn,
                onSignOut = onSignOut
            )
        } else {
            val workspaceViewModel: WorkspaceViewModel = viewModel(
                key = "${vmKey}_${openDoc.id}",
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val databaseId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(databaseId)
                        val repo = DocumentRepository(
                            db = db,
                            fileVault = LocalFileVault(app),
                            networkMonitor = NetworkMonitor(app)
                        )
                        WorkspaceViewModel(
                            repository = repo,
                            initialDocument = openDoc,
                            isSignedIn = isSignedIn
                        )
                    }
                }
            )
            WorkspaceScreen(
                viewModel = workspaceViewModel,
                isSignedIn = isSignedIn,
                onRequireSignIn = onRequestSignIn,
                onNavigateBack = { onActiveDocumentChange(null) },
                onExportRequested = { doc -> launchExport(doc) }
            )
        }
    }
}
