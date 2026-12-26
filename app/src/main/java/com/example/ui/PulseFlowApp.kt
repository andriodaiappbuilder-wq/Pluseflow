package com.example.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.core.signOutUser
import com.example.data.AiEngine
import com.example.data.PulseFlowRepository
import com.example.ui.screens.AppsBridgeScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.PulseHomeScreen
import com.example.ui.screens.TasksScreen
import com.example.ui.screens.VoiceSettingsScreen
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

private enum class PulseDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    PULSE("route_pulse", "Pulse", Icons.Rounded.GraphicEq, Icons.Outlined.GraphicEq),
    TASKS("route_tasks", "Tasks", Icons.Rounded.CheckCircle, Icons.Outlined.CheckCircle),
    BRIDGE("route_bridge", "Apps", Icons.Rounded.Hub, Icons.Outlined.Hub),
    VOICE("route_voice", "Voice", Icons.Rounded.Tune, Icons.Outlined.Tune),
}

data class IncomingSharePayload(
    val text: String,
    val sourceApp: String,
    val timestampMs: Long = System.currentTimeMillis(),
)

@Composable
fun PulseFlowApp(
    incomingShare: IncomingSharePayload?,
    onShareConsumed: () -> Unit,
) {
    val context = LocalContext.current
    val isFirebaseReady = remember(context) {
        try {
            FirebaseApp.getApps(context).isNotEmpty() || FirebaseApp.initializeApp(context) != null
        } catch (_: Exception) {
            false
        }
    }

    if (!isFirebaseReady) {
        FirebaseConfigMissingScreen()
        return
    }

    var currentUser by remember {
        mutableStateOf(
            try {
                Firebase.auth.currentUser
            } catch (_: Exception) {
                null
            }
        )
    }

    DisposableEffect(Unit) {
        val auth = try {
            Firebase.auth
        } catch (_: Exception) {
            null
        }
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
        }
        auth?.addAuthStateListener(listener)
        onDispose { auth?.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onAuthSuccess = {
                currentUser = try {
                    Firebase.auth.currentUser
                } catch (_: Exception) {
                    null
                }
            }
        )
    } else {
        val uid = user.uid
        key(uid) {
            AuthenticatedPulseFlowShell(
                uid = uid,
                userEmail = user.email,
                incomingShare = incomingShare,
                onShareConsumed = onShareConsumed,
            )
        }
    }
}

@Composable
private fun FirebaseConfigMissingScreen() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = "Setup needed",
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(44.dp),
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Firebase setup missing",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "This APK was built without app/google-services.json, so Google Sign-In, cloud sync, and AI voice can't start yet.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Add app/google-services.json to your GitHub repo (or set the GOOGLE_SERVICES_JSON secret in GitHub), then rebuild the APK.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun AuthenticatedPulseFlowShell(
    uid: String,
    userEmail: String?,
    incomingShare: IncomingSharePayload?,
    onShareConsumed: () -> Unit,
) {
    val context = LocalContext.current
    val application = context.applicationContext as Application
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val vm: PulseFlowViewModel = viewModel(
        key = uid,
        factory = viewModelFactory {
            initializer {
                PulseFlowViewModel(
                    app = application,
                    uid = uid,
                    repository = PulseFlowRepository(application),
                    aiEngine = AiEngine(),
                )
            }
        },
    )

    val tasksState by vm.tasksState.collectAsStateWithLifecycle()
    val appLinksState by vm.appLinksState.collectAsStateWithLifecycle()
    val conversationState by vm.conversationState.collectAsStateWithLifecycle()
    val preferences by vm.preferences.collectAsStateWithLifecycle()
    val usageReport by vm.usageReport.collectAsStateWithLifecycle()
    val hasNotificationAccess by vm.hasNotificationAccess.collectAsStateWithLifecycle()
    val interceptedCount by vm.interceptedCount.collectAsStateWithLifecycle()
    val isThinking by vm.aiThinking.collectAsStateWithLifecycle()
    val aiError by vm.aiError.collectAsStateWithLifecycle()
    val lastGestureBanner by vm.lastGestureBanner.collectAsStateWithLifecycle()
    val pendingSharedPrompt by vm.pendingSharedPrompt.collectAsStateWithLifecycle()

    val isSpeaking by vm.voiceEngine.isSpeaking.collectAsStateWithLifecycle()
    val isListening by vm.voiceEngine.isListening.collectAsStateWithLifecycle()
    val rmsLevel by vm.voiceEngine.rmsLevel.collectAsStateWithLifecycle()
    val partialTranscript by vm.voiceEngine.partialTranscript.collectAsStateWithLifecycle()
    val voiceStatus by vm.voiceEngine.voiceStatus.collectAsStateWithLifecycle()
    val tiltNormalized by vm.gestureEngine.tiltNormalized.collectAsStateWithLifecycle()

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            vm.updatePreferences { it.copy(handsFreeListenEnabled = true) }
            vm.voiceEngine.triggerSingleListen()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, vm) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    hasMicPermission = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO,
                    ) == PackageManager.PERMISSION_GRANTED
                    vm.onForegroundChanged(true)
                }
                Lifecycle.Event.ON_PAUSE -> vm.onForegroundChanged(false)
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(vm) {
        vm.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(incomingShare?.timestampMs) {
        if (incomingShare != null && incomingShare.text.isNotBlank()) {
            vm.handleIncomingSharedMessage(incomingShare.text, incomingShare.sourceApp)
            navController.navigate(PulseDestination.PULSE.route) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
            onShareConsumed()
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 680.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        windowInsets = WindowInsets.navigationBars,
                    ) {
                        PulseDestination.entries.forEach { dest ->
                            val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(dest.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label,
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag("nav_${dest.name.lowercase()}"),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxHeight(),
                    ) {
                        PulseDestination.entries.forEach { dest ->
                            val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(dest.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label,
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag("rail_${dest.name.lowercase()}"),
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = PulseDestination.PULSE.route,
                    modifier = Modifier.weight(1f),
                ) {
                    composable(PulseDestination.PULSE.route) {
                        PulseHomeScreen(
                            tasksState = tasksState,
                            conversationState = conversationState,
                            preferences = preferences,
                            isSpeaking = isSpeaking,
                            isListening = isListening,
                            isThinking = isThinking,
                            rmsLevel = rmsLevel,
                            tiltNormalized = tiltNormalized,
                            partialTranscript = partialTranscript,
                            aiError = aiError,
                            lastGestureBanner = lastGestureBanner,
                            pendingSharedPrompt = pendingSharedPrompt,
                            totalUsageMinutes = usageReport.totalMinutesToday,
                            hasUsagePermission = usageReport.hasUsagePermission,
                            hasMicPermission = hasMicPermission,
                            onRequestMicPermission = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                            onOrbTap = {
                                if (isSpeaking) vm.voiceEngine.stopSpeaking()
                                else vm.voiceEngine.triggerSingleListen()
                            },
                            onToggleProactiveVoice = {
                                vm.updatePreferences { it.copy(proactiveVoiceEnabled = !it.proactiveVoiceEnabled) }
                            },
                            onToggleHandsFree = {
                                vm.updatePreferences { it.copy(handsFreeListenEnabled = !it.handsFreeListenEnabled) }
                            },
                            onSendTypedMessage = { vm.sendUserMessage(it, fromVoice = false) },
                            onGenerateRandomTask = vm::generateRandomUsageTask,
                            onSpeakCheckInNow = { vm.triggerProactiveCheckIn(silentIfDisabled = false) },
                            onCompleteTask = vm::completeTask,
                            onAcceptSharedTask = vm::acceptSharedTask,
                            onSendDirectReply = vm::sendDirectReply,
                            onDismissSharedPrompt = vm::dismissSharedPrompt,
                            onDismissError = vm::dismissError,
                        )
                    }

                    composable(PulseDestination.TASKS.route) {
                        TasksScreen(
                            tasksState = tasksState,
                            isThinking = isThinking,
                            onGenerateRandomTask = vm::generateRandomUsageTask,
                            onAddManualTask = vm::createManualTask,
                            onCompleteTask = vm::completeTask,
                            onDeleteTask = vm::deleteTask,
                        )
                    }

                    composable(PulseDestination.BRIDGE.route) {
                        AppsBridgeScreen(
                            usageReport = usageReport,
                            hasNotificationAccess = hasNotificationAccess,
                            interceptedCount = interceptedCount,
                            appLinksState = appLinksState,
                            onRefreshUsage = { vm.refreshUsageAnalysis(syncToCloud = true) },
                            onToggleAppLink = vm::toggleAppLink,
                            onAddCustomApp = vm::addCustomAppLink,
                            onRemoveAppLink = vm::removeAppLink,
                            onAnalyzeSharedMessage = { text, source ->
                                vm.handleIncomingSharedMessage(text, source)
                                navController.navigate(PulseDestination.PULSE.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                        )
                    }

                    composable(PulseDestination.VOICE.route) {
                        VoiceSettingsScreen(
                            userEmail = userEmail,
                            preferences = preferences,
                            hasMicPermission = hasMicPermission,
                            voiceStatus = voiceStatus,
                            onRequestMicPermission = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                            onUpdatePreferences = vm::updatePreferences,
                            onTestVoice = vm::testAiVoice,
                            onSignOut = {
                                signOutUser(credentialManager, scope)
                            },
                        )
                    }
                }
            }
        }
    }
}
