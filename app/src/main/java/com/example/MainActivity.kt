package com.example

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.accessibility.JarvisAccessibilityService
import com.example.ai.configureAppCheck
import com.example.model.JarvisDestination
import com.example.overlay.JarvisOverlayService
import com.example.screen.JarvisScreenCaptureService
import com.example.ui.JarvisViewModel
import com.example.ui.screens.AssistantHomeScreen
import com.example.ui.screens.LiveScreenModeScreen
import com.example.ui.screens.NotesScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.JarvisTheme
import kotlinx.coroutines.flow.MutableStateFlow

private enum class PendingMicPurpose {
    NONE,
    HOME_MIC,
    LIVE_MUTE,
    WAKE_WORD
}

private data class LaunchActionRequest(
    val id: Long = System.nanoTime(),
    val openLiveScreen: Boolean = false,
    val startVoice: Boolean = false,
    val trailingCommand: String? = null
)

class MainActivity : ComponentActivity() {
    private val launchActionFlow = MutableStateFlow<LaunchActionRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI or Firebase calls
        configureAppCheck(this, intent)
        consumeLaunchIntent(intent)

        enableEdgeToEdge()
        setContent {
            JarvisTheme {
                JarvisRootApp(
                    launchActionFlow = launchActionFlow,
                    onConsumeLaunchAction = { launchActionFlow.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        configureAppCheck(this, intent)
        consumeLaunchIntent(intent)
    }

    private fun consumeLaunchIntent(intent: Intent?) {
        if (intent == null) return
        val openLive = intent.getBooleanExtra(JarvisOverlayService.EXTRA_OPEN_LIVE_SCREEN, false)
        val startVoice = intent.getBooleanExtra(JarvisOverlayService.EXTRA_START_VOICE, false)
        val trailing = intent.getStringExtra(JarvisOverlayService.EXTRA_TRAILING_COMMAND)
        if (openLive || startVoice || !trailing.isNullOrBlank()) {
            launchActionFlow.value = LaunchActionRequest(
                openLiveScreen = openLive,
                startVoice = startVoice,
                trailingCommand = trailing
            )
            intent.removeExtra(JarvisOverlayService.EXTRA_OPEN_LIVE_SCREEN)
            intent.removeExtra(JarvisOverlayService.EXTRA_START_VOICE)
            intent.removeExtra(JarvisOverlayService.EXTRA_TRAILING_COMMAND)
            intent.removeExtra(JarvisOverlayService.EXTRA_WAKE_TRIGGERED)
        }
    }
}

@androidx.compose.runtime.Composable
private fun JarvisRootApp(
    launchActionFlow: MutableStateFlow<LaunchActionRequest?>,
    onConsumeLaunchAction: () -> Unit,
    viewModel: JarvisViewModel = viewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val latestFrame by viewModel.latestFrame.collectAsStateWithLifecycle()
    val cursorSnapshot by viewModel.cursorSnapshot.collectAsStateWithLifecycle()
    val pendingLaunchAction by launchActionFlow.collectAsStateWithLifecycle()

    var destination by rememberSaveable { mutableStateOf(JarvisDestination.HOME) }
    var hasAccessibility by remember { mutableStateOf(JarvisAccessibilityService.isAccessibilityEnabled(context)) }
    var hasOverlay by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var hasMic by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var pendingMicPurpose by remember { mutableStateOf(PendingMicPurpose.NONE) }
    var isExitingApp by remember { mutableStateOf(false) }

    // Keep global wake word synced when preferences and mic permission are ready
    LaunchedEffect(uiState.preferences.wakeWordEnabled, hasMic) {
        if (uiState.preferences.wakeWordEnabled && hasMic) {
            JarvisOverlayService.setWakeWordEnabled(context, true)
        } else {
            JarvisOverlayService.setWakeWordEnabled(context, false)
        }
    }

    // Handle quick actions from Floating Bubble or Wake Word trigger
    LaunchedEffect(pendingLaunchAction) {
        val action = pendingLaunchAction ?: return@LaunchedEffect
        if (action.openLiveScreen) {
            destination = JarvisDestination.LIVE_SCREEN
        }
        val cmd = action.trailingCommand?.trim()
        when {
            !cmd.isNullOrBlank() -> {
                viewModel.submitCommand(cmd, fromLiveScreen = action.openLiveScreen)
            }
            action.startVoice -> {
                if (hasMic) {
                    viewModel.startVoiceListening()
                } else {
                    pendingMicPurpose = PendingMicPurpose.HOME_MIC
                }
            }
        }
        onConsumeLaunchAction()
    }

    // Show floating bubble when switching away via Home, skip when closing/finishing app
    DisposableEffect(lifecycleOwner, uiState.preferences.floatingBubbleEnabled, uiState.preferences.wakeWordEnabled, isExitingApp) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    isExitingApp = false
                    hasAccessibility = JarvisAccessibilityService.isAccessibilityEnabled(context)
                    hasOverlay = Settings.canDrawOverlays(context)
                    hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED
                    JarvisOverlayService.hideBubble(context)
                }
                Lifecycle.Event.ON_STOP -> {
                    val activityFinishing = (context as? Activity)?.isFinishing == true
                    if (isExitingApp || activityFinishing) {
                        return@LifecycleEventObserver
                    }
                    val canOverlay = Settings.canDrawOverlays(context)
                    if (uiState.preferences.floatingBubbleEnabled && canOverlay) {
                        JarvisOverlayService.showBubble(context)
                    }
                    if (uiState.preferences.wakeWordEnabled &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED
                    ) {
                        JarvisOverlayService.resumeWakeWord(context)
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMic = granted
        val purpose = pendingMicPurpose
        pendingMicPurpose = PendingMicPurpose.NONE
        if (granted) {
            when (purpose) {
                PendingMicPurpose.HOME_MIC -> viewModel.toggleMicListening()
                PendingMicPurpose.LIVE_MUTE -> viewModel.toggleLiveMicMute()
                PendingMicPurpose.WAKE_WORD -> viewModel.setWakeWordEnabled(true)
                PendingMicPurpose.NONE -> Unit
            }
        } else if (purpose == PendingMicPurpose.WAKE_WORD) {
            viewModel.setWakeWordEnabled(false)
        }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {}

    val projectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            JarvisScreenCaptureService.start(context, result.resultCode, result.data!!)
        }
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val toggleScreenShare: () -> Unit = {
        if (uiState.liveScreen.isProjectionActive) {
            JarvisScreenCaptureService.stop(context)
        } else {
            val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projectionLauncher.launch(mgr.createScreenCaptureIntent())
        }
    }

    val openOverlaySettings: () -> Unit = {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        context.startActivity(intent)
    }

    val onMicAction: () -> Unit = {
        if (hasMic) {
            viewModel.toggleMicListening()
        } else {
            pendingMicPurpose = PendingMicPurpose.HOME_MIC
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    BackHandler(enabled = destination != JarvisDestination.HOME) {
        destination = JarvisDestination.HOME
    }

    when (destination) {
        JarvisDestination.HOME -> AssistantHomeScreen(
            uiState = uiState,
            onOpenLiveScreen = { destination = JarvisDestination.LIVE_SCREEN },
            onOpenNotes = { destination = JarvisDestination.NOTES },
            onOpenSettings = { destination = JarvisDestination.SETTINGS },
            onMicClick = onMicAction,
            onSendTextCommand = { cmd -> viewModel.submitCommand(cmd, fromLiveScreen = false) }
        )

        JarvisDestination.LIVE_SCREEN -> LiveScreenModeScreen(
            liveState = uiState.liveScreen,
            visualState = uiState.visualState,
            mood = uiState.mood,
            rmsLevel = uiState.rmsLevel,
            executionMode = uiState.preferences.executionMode,
            latestFrame = latestFrame,
            cursorSnapshot = cursorSnapshot,
            onSelectExecutionMode = viewModel::setExecutionMode,
            onToggleScreenShare = toggleScreenShare,
            onToggleContinuousCommentary = viewModel::toggleContinuousCommentary,
            onToggleMicMute = {
                if (hasMic) {
                    viewModel.toggleLiveMicMute()
                } else {
                    pendingMicPurpose = PendingMicPurpose.LIVE_MUTE
                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
            onAnalyzeNow = viewModel::analyzeCurrentScreenNow,
            onStopAgent = viewModel::stopActiveAgent,
            onClose = { destination = JarvisDestination.HOME }
        )

        JarvisDestination.NOTES -> NotesScreen(
            notes = uiState.notes,
            onAddNote = { title, content -> viewModel.addNote(title, content) },
            onDeleteNote = viewModel::deleteNote,
            onBack = { destination = JarvisDestination.HOME }
        )

        JarvisDestination.SETTINGS -> SettingsScreen(
            preferences = uiState.preferences,
            hasAccessibility = hasAccessibility,
            hasOverlay = hasOverlay,
            hasMic = hasMic,
            onSelectExecutionMode = viewModel::setExecutionMode,
            onToggleSpeakReplies = viewModel::setSpeakReplies,
            onToggleAutoExecute = viewModel::setAutoExecuteActions,
            onToggleFloatingBubble = { enabled ->
                viewModel.setFloatingBubbleEnabled(enabled)
                if (enabled && !hasOverlay) {
                    openOverlaySettings()
                }
            },
            onToggleWakeWord = { enabled ->
                if (enabled && !hasMic) {
                    pendingMicPurpose = PendingMicPurpose.WAKE_WORD
                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                } else {
                    viewModel.setWakeWordEnabled(enabled)
                }
            },
            onSelectCommentaryInterval = viewModel::setCommentaryInterval,
            onOpenAccessibilitySettings = { JarvisAccessibilityService.openAccessibilitySettings(context) },
            onOpenOverlaySettings = openOverlaySettings,
            onRequestMicPermission = {
                pendingMicPurpose = PendingMicPurpose.NONE
                micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            },
            onExitApp = {
                isExitingApp = true
                viewModel.stopActiveAgent()
                JarvisOverlayService.stopAll(context)
                (context as? Activity)?.finishAndRemoveTask()
            },
            onBack = { destination = JarvisDestination.HOME }
        )
    }
}
