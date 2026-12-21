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
import com.example.screen.JarvisScreenCaptureService
import com.example.ui.JarvisViewModel
import com.example.ui.components.DrawingCanvasScreen
import com.example.ui.screens.AssistantHomeScreen
import com.example.ui.screens.LiveScreenModeScreen
import com.example.ui.screens.NotesScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.JarvisTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI or Firebase calls
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            JarvisTheme {
                JarvisRootApp()
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun JarvisRootApp(viewModel: JarvisViewModel = viewModel()) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val latestFrame by viewModel.latestFrame.collectAsStateWithLifecycle()
    val cursorSnapshot by viewModel.cursorSnapshot.collectAsStateWithLifecycle()

    var destination by rememberSaveable { mutableStateOf(JarvisDestination.HOME) }
    var hasAccessibility by remember { mutableStateOf(JarvisAccessibilityService.isAccessibilityEnabled(context)) }
    var hasOverlay by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var hasMic by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    LaunchedEffect(Unit) {
        viewModel.bindCanvasNavigator {
            destination = JarvisDestination.CANVAS
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasAccessibility = JarvisAccessibilityService.isAccessibilityEnabled(context)
                hasOverlay = Settings.canDrawOverlays(context)
                hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMic = granted
        if (granted) {
            viewModel.toggleMicListening()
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
            onOpenCanvas = { destination = JarvisDestination.CANVAS },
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
                if (hasMic) viewModel.toggleLiveMicMute()
                else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            },
            onAnalyzeNow = viewModel::analyzeCurrentScreenNow,
            onOpenCanvas = { destination = JarvisDestination.CANVAS },
            onStopAgent = viewModel::stopActiveAgent,
            onClose = { destination = JarvisDestination.HOME }
        )

        JarvisDestination.NOTES -> NotesScreen(
            notes = uiState.notes,
            onAddNote = { title, content -> viewModel.addNote(title, content) },
            onDeleteNote = viewModel::deleteNote,
            onBack = { destination = JarvisDestination.HOME }
        )

        JarvisDestination.CANVAS -> DrawingCanvasScreen(
            agentStrokes = uiState.canvasStrokes,
            onAddStroke = viewModel::addCanvasStroke,
            onClearAll = viewModel::clearCanvas,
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
            onSelectCommentaryInterval = viewModel::setCommentaryInterval,
            onOpenAccessibilitySettings = { JarvisAccessibilityService.openAccessibilitySettings(context) },
            onOpenOverlaySettings = openOverlaySettings,
            onRequestMicPermission = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
            onBack = { destination = JarvisDestination.HOME }
        )
    }
}
