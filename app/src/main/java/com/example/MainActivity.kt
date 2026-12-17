package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Workspaces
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.core.configureAppCheck
import com.example.data.local.PreferencesDataStore
import com.example.data.model.LocalPreferences
import com.example.data.remote.FirestoreRepository
import com.example.data.remote.GeminiAiRepository
import com.example.data.remote.NetworkReconService
import com.example.data.remote.OmniLinkBridgeService
import com.example.service.UltronVoiceService
import com.example.service.VoiceSessionCoordinator
import com.example.ui.UltronViewModel
import com.example.ui.auth.AuthScreen
import com.example.ui.screens.CerebroScreen
import com.example.ui.screens.CoreHudScreen
import com.example.ui.screens.LinkScreen
import com.example.ui.screens.MatrixScreen
import com.example.ui.screens.VisionScreen
import com.example.ui.theme.UltronAITheme
import com.example.util.DeviceControlExecutor
import com.example.util.DeviceTelemetryCollector
import com.example.util.TacticalAudioEngine
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.io.File

private enum class UltronDestination(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    CORE("core", "CORE", Icons.Default.Memory),
    MATRIX("matrix", "MATRIX", Icons.Default.Workspaces),
    VISION("vision", "VISION", Icons.Default.Visibility),
    CEREBRO("cerebro", "CEREBRO", Icons.Default.Hub),
    LINK("link", "LINK", Icons.Default.Link)
}

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Mandatory App Check initialization before Compose UI, ViewModels, or Firebase operations
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            val context = LocalContext.current
            val prefsStore = remember(context) { PreferencesDataStore(context) }
            val prefs by prefsStore.preferencesFlow.collectAsStateWithLifecycle(initialValue = LocalPreferences())

            UltronAITheme(accentHex = prefs.accentHex) {
                AppNavigation(prefsStore = prefsStore)
            }
        }
    }
}

@Composable
fun AppNavigation(
    prefsStore: PreferencesDataStore,
    auth: FirebaseAuth = Firebase.auth
) {
    val signOutContext = LocalContext.current
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser
    LaunchedEffect(user?.uid) {
        if (user == null && VoiceSessionCoordinator.state.value.micLockedOn) {
            UltronVoiceService.stop(signOutContext)
        }
    }
    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            UltronAuthenticatedShell(
                currentUserId = user.uid,
                prefsStore = prefsStore
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UltronAuthenticatedShell(
    currentUserId: String,
    prefsStore: PreferencesDataStore
) {
    val context = LocalContext.current
    val recordingsDir = remember(context, currentUserId) {
        File(context.filesDir, "blackbox_recordings_$currentUserId")
    }

    val viewModel: UltronViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                lateinit var vmRef: UltronViewModel
                val audioEngine = TacticalAudioEngine(app) { speaking ->
                    vmRef.onSpeakingStateChanged(speaking)
                }
                vmRef = UltronViewModel(
                    currentUserId = currentUserId,
                    firestoreRepo = FirestoreRepository(db),
                    aiRepo = GeminiAiRepository(),
                    prefsStore = prefsStore,
                    reconService = NetworkReconService(),
                    bridgeService = OmniLinkBridgeService(),
                    telemetryCollector = DeviceTelemetryCollector(app),
                    audioEngine = audioEngine,
                    deviceExecutor = DeviceControlExecutor(app),
                    recordingsDir = File(app.filesDir, "blackbox_recordings_$currentUserId")
                )
                vmRef
            }
        }
    )

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: UltronDestination.CORE.route
    val currentDestination = UltronDestination.entries.firstOrNull { it.route == currentRoute }
        ?: UltronDestination.CORE

    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(statusBanner) {
        val msg = statusBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    fun navigateTo(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideScreen = maxWidth >= 720.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = "ULTRON // ${currentDestination.label}",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            },
            bottomBar = {
                if (!isWideScreen) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        UltronDestination.entries.forEach { dest ->
                            NavigationBarItem(
                                selected = currentRoute == dest.route,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = dest.icon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = {
                                    Text(
                                        text = dest.label,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                modifier = Modifier.testTag("nav_${dest.route}")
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
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        UltronDestination.entries.forEach { dest ->
                            NavigationRailItem(
                                selected = currentRoute == dest.route,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = dest.icon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = {
                                    Text(
                                        text = dest.label,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                modifier = Modifier.testTag("nav_rail_${dest.route}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    NavHost(
                        navController = navController,
                        startDestination = UltronDestination.CORE.route
                    ) {
                        composable(UltronDestination.CORE.route) {
                            CoreHudScreen(viewModel = viewModel)
                        }
                        composable(UltronDestination.MATRIX.route) {
                            MatrixScreen(
                                viewModel = viewModel,
                                onNavigateToCore = { navigateTo(UltronDestination.CORE.route) }
                            )
                        }
                        composable(UltronDestination.VISION.route) {
                            VisionScreen(
                                viewModel = viewModel,
                                recordingsDir = recordingsDir
                            )
                        }
                        composable(UltronDestination.CEREBRO.route) {
                            CerebroScreen(viewModel = viewModel)
                        }
                        composable(UltronDestination.LINK.route) {
                            LinkScreen(viewModel = viewModel)
                        }
                    }
                }
            }
        }
    }
}
