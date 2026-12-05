package com.example.ui.navigation

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.AppContainer
import com.example.model.FolioDocument
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.WorkspaceScreen
import com.example.viewmodel.DashboardEvent
import com.example.viewmodel.DashboardViewModel
import com.example.viewmodel.UiState
import com.example.viewmodel.WorkspaceViewModel
import com.google.firebase.auth.FirebaseUser

object FolioRoutes {
    const val ROUTE_DASHBOARD = "dashboard"
    const val ARG_DOC_ID = "docId"
    const val ROUTE_WORKSPACE = "workspace/{$ARG_DOC_ID}"

    fun workspace(docId: String): String = "workspace/${Uri.encode(docId)}"
}

@Composable
fun FolioNavGraph(
    appContainer: AppContainer,
    user: FirebaseUser?,
    pendingOpenUri: Uri? = null,
    onOpenUriConsumed: () -> Unit = {},
    onRequestSignIn: (String) -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val uid = user?.uid
    val isSignedIn = !uid.isNullOrBlank()
    val vmKey = uid ?: "guest"

    val dashboardViewModel: DashboardViewModel = viewModel(
        key = vmKey,
        factory = viewModelFactory {
            initializer {
                DashboardViewModel(
                    repository = appContainer.documentRepository,
                    guestStore = appContainer.guestStore,
                    networkMonitor = appContainer.networkMonitor,
                    preferencesRepository = appContainer.preferencesRepository,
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
    val selectedDocuments = remember { mutableStateMapOf<String, FolioDocument>() }
    var pendingExportDoc by remember { mutableStateOf<FolioDocument?>(null) }

    val openDocumentInWorkspace: (FolioDocument) -> Unit = { doc ->
        selectedDocuments[doc.id] = doc
        navController.navigate(FolioRoutes.workspace(doc.id)) {
            launchSingleTop = true
        }
    }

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

    LaunchedEffect(pendingOpenUri, dashboardViewModel) {
        val uri = pendingOpenUri ?: return@LaunchedEffect
        onOpenUriConsumed()
        dashboardViewModel.importFromDevice(uri)
    }

    LaunchedEffect(dashboardViewModel) {
        dashboardViewModel.events.collect { event ->
            when (event) {
                is DashboardEvent.OpenDocument -> openDocumentInWorkspace(event.document)
                is DashboardEvent.ShowMessage -> snackbarHostState.showSnackbar(event.message)
                is DashboardEvent.LaunchShareIntent -> context.startActivity(event.intent)
                is DashboardEvent.RequireSignIn -> onRequestSignIn(event.reason)
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = FolioRoutes.ROUTE_DASHBOARD,
        enterTransition = { fadeIn(animationSpec = tween(200)) },
        exitTransition = { fadeOut(animationSpec = tween(180)) },
        popEnterTransition = { fadeIn(animationSpec = tween(200)) },
        popExitTransition = { fadeOut(animationSpec = tween(180)) }
    ) {
        composable(route = FolioRoutes.ROUTE_DASHBOARD) {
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
                onOpenDocument = openDocumentInWorkspace,
                onTogglePin = dashboardViewModel::togglePinned,
                onMoveFolder = dashboardViewModel::moveToFolder,
                onExportDocument = launchExport,
                onShareDocument = dashboardViewModel::shareDocument,
                onDeleteDocument = dashboardViewModel::deleteDocument,
                onRequestSignIn = onRequestSignIn,
                onSignOut = {
                    selectedDocuments.clear()
                    navController.popBackStack(FolioRoutes.ROUTE_DASHBOARD, inclusive = false)
                    onSignOut()
                }
            )
        }

        composable(
            route = FolioRoutes.ROUTE_WORKSPACE,
            arguments = listOf(
                navArgument(FolioRoutes.ARG_DOC_ID) { type = NavType.StringType }
            )
        ) { backStackEntry ->
            val rawDocId = backStackEntry.arguments?.getString(FolioRoutes.ARG_DOC_ID).orEmpty()
            val docId = remember(rawDocId) { Uri.decode(rawDocId) }

            val cachedFromDashboard = (dashboardState as? UiState.Success)
                ?.data
                ?.allItems
                ?.firstOrNull { it.document.id == docId }
                ?.document
            val immediateDoc = selectedDocuments[docId] ?: cachedFromDashboard

            var resolvedDoc by remember(docId, vmKey) { mutableStateOf(immediateDoc) }
            var loadError by remember(docId, vmKey) { mutableStateOf<String?>(null) }

            LaunchedEffect(docId, uid, immediateDoc) {
                if (immediateDoc != null) {
                    resolvedDoc = immediateDoc
                    loadError = null
                    return@LaunchedEffect
                }
                if (docId.isBlank()) {
                    loadError = "Invalid document reference."
                    return@LaunchedEffect
                }
                if (uid.isNullOrBlank()) {
                    val guestDoc = appContainer.guestStore.getDocument(docId)
                    if (guestDoc != null) {
                        selectedDocuments[docId] = guestDoc
                        resolvedDoc = guestDoc
                    } else {
                        loadError = "Document could not be found on this device."
                    }
                } else {
                    appContainer.documentRepository.getDocument(uid, docId)
                        .onSuccess { doc ->
                            if (doc != null) {
                                selectedDocuments[docId] = doc
                                resolvedDoc = doc
                            } else {
                                loadError = "Document could not be found."
                            }
                        }
                        .onFailure { err ->
                            loadError = err.localizedMessage ?: "Unable to load document."
                        }
                }
            }

            val navigateBack: () -> Unit = {
                if (!navController.popBackStack()) {
                    navController.navigate(FolioRoutes.ROUTE_DASHBOARD) {
                        launchSingleTop = true
                    }
                }
            }

            val currentDoc = resolvedDoc
            if (currentDoc != null) {
                val workspaceViewModel: WorkspaceViewModel = viewModel(
                    key = "${vmKey}_$docId",
                    factory = viewModelFactory {
                        initializer {
                            WorkspaceViewModel(
                                repository = appContainer.documentRepository,
                                initialDocument = currentDoc,
                                isSignedIn = isSignedIn
                            )
                        }
                    }
                )
                WorkspaceScreen(
                    viewModel = workspaceViewModel,
                    isSignedIn = isSignedIn,
                    onRequireSignIn = onRequestSignIn,
                    onNavigateBack = navigateBack,
                    onExportRequested = launchExport
                )
            } else {
                WorkspaceRestoreFallback(
                    errorMessage = loadError,
                    onNavigateBack = navigateBack
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WorkspaceRestoreFallback(
    errorMessage: String?,
    onNavigateBack: () -> Unit
) {
    BackHandler(onBack = onNavigateBack)
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("workspace_restore_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back to dashboard"
                        )
                    }
                },
                title = { Text("FolioDocs") }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            if (errorMessage == null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Opening document…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ErrorOutline,
                        contentDescription = "Document unavailable",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(36.dp)
                    )
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center
                    )
                    Button(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("workspace_restore_return_button")
                    ) {
                        Text("Return to Dashboard")
                    }
                }
            }
        }
    }
}
