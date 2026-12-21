package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.accessibility.JarvisAccessibilityService
import com.example.agent.JarvisAgentController
import com.example.ai.JarvisAiClient
import com.example.data.JarvisLocalStore
import com.example.model.CursorOverlaySnapshot
import com.example.model.ExecutionMode
import com.example.model.GesturePathMath
import com.example.model.JarvisVisualState
import com.example.model.MainUiState
import com.example.overlay.JarvisOverlayService
import com.example.screen.JarvisScreenCaptureService
import com.example.voice.JarvisVoiceController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "JarvisViewModel"
private const val MIN_FRAME_DELTA_FOR_COMMENTARY = 6.5f
private const val MAX_CLOSED_LOOP_ROUNDS = 5

class JarvisViewModel(application: Application) : AndroidViewModel(application) {
    private val store = JarvisLocalStore(application)
    private val aiClient = JarvisAiClient()

    private val _uiState = MutableStateFlow(
        MainUiState(
            preferences = store.loadPreferences(),
            notes = store.loadNotes(),
            reminders = store.loadReminders()
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val _cursorSnapshot = MutableStateFlow(CursorOverlaySnapshot())
    val cursorSnapshot: StateFlow<CursorOverlaySnapshot> = _cursorSnapshot.asStateFlow()

    private var activeAgentJob: Job? = null
    private var commentaryJob: Job? = null

    val latestFrame: StateFlow<Bitmap?> = JarvisScreenCaptureService.latestFrame

    private val agentController = JarvisAgentController(
        context = application,
        onSaveBackgroundNote = { title, content, mode ->
            addNote(title, content, mode)
        },
        onStatusUpdate = { status ->
            _uiState.update {
                it.copy(
                    liveScreen = it.liveScreen.copy(lastActionBadge = status),
                    lastSubtitle = status
                )
            }
        }
    )

    private val voiceController = JarvisVoiceController(
        context = application,
        onPartialResult = { partial ->
            _uiState.update {
                it.copy(
                    lastUserText = partial,
                    liveScreen = it.liveScreen.copy(liveUserTranscript = partial)
                )
            }
        },
        onFinalResult = { spoken ->
            _uiState.update {
                it.copy(
                    lastUserText = spoken,
                    liveScreen = it.liveScreen.copy(liveUserTranscript = spoken)
                )
            }
            submitCommand(spoken, fromLiveScreen = true)
        },
        onRmsChanged = { rms ->
            _uiState.update { it.copy(rmsLevel = rms) }
        },
        onListeningChanged = { listening ->
            _uiState.update {
                it.copy(
                    visualState = when {
                        listening -> JarvisVisualState.LISTENING
                        it.visualState == JarvisVisualState.LISTENING -> JarvisVisualState.IDLE
                        else -> it.visualState
                    }
                )
            }
        },
        onSpeakingChanged = { speaking ->
            _uiState.update {
                it.copy(
                    visualState = when {
                        speaking -> JarvisVisualState.SPEAKING
                        it.visualState == JarvisVisualState.SPEAKING -> JarvisVisualState.IDLE
                        else -> it.visualState
                    }
                )
            }
        },
        onError = { err ->
            _uiState.update {
                it.copy(
                    errorMessage = err,
                    liveScreen = it.liveScreen.copy(errorMessage = err)
                )
            }
        }
    )

    init {
        JarvisOverlayService.onStopRequested = { stopActiveAgent() }

        viewModelScope.launch {
            JarvisScreenCaptureService.isCapturing.collect { capturing ->
                _uiState.update {
                    it.copy(liveScreen = it.liveScreen.copy(isProjectionActive = capturing))
                }
                if (!capturing) {
                    stopContinuousCommentary()
                }
            }
        }
    }

    fun setExecutionMode(mode: ExecutionMode) {
        val next = _uiState.value.preferences.copy(executionMode = mode)
        store.savePreferences(next)
        _uiState.update { it.copy(preferences = next) }
    }

    fun setSpeakReplies(enabled: Boolean) {
        val next = _uiState.value.preferences.copy(speakReplies = enabled)
        store.savePreferences(next)
        _uiState.update { it.copy(preferences = next) }
        if (!enabled) voiceController.stopSpeaking()
    }

    fun setAutoExecuteActions(enabled: Boolean) {
        val next = _uiState.value.preferences.copy(autoExecuteActions = enabled)
        store.savePreferences(next)
        _uiState.update { it.copy(preferences = next) }
    }

    fun setFloatingBubbleEnabled(enabled: Boolean) {
        val next = _uiState.value.preferences.copy(floatingBubbleEnabled = enabled)
        store.savePreferences(next)
        _uiState.update { it.copy(preferences = next) }
        if (!enabled) {
            JarvisOverlayService.hideBubble(getApplication())
        }
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        val next = _uiState.value.preferences.copy(wakeWordEnabled = enabled)
        store.savePreferences(next)
        _uiState.update { it.copy(preferences = next) }
        JarvisOverlayService.setWakeWordEnabled(getApplication(), enabled)
    }

    fun setCommentaryInterval(seconds: Int) {
        val next = _uiState.value.preferences.copy(commentaryIntervalSec = seconds.coerceIn(4, 15))
        store.savePreferences(next)
        _uiState.update { it.copy(preferences = next) }
    }

    fun startVoiceListening() {
        if (_uiState.value.liveScreen.isMicMuted) {
            _uiState.update { it.copy(liveScreen = it.liveScreen.copy(isMicMuted = false)) }
        }
        _uiState.update { it.copy(errorMessage = null, lastSubtitle = "Dinliyorum…") }
        voiceController.startListening()
    }

    fun toggleMicListening() {
        if (_uiState.value.liveScreen.isMicMuted) {
            _uiState.update { it.copy(liveScreen = it.liveScreen.copy(isMicMuted = false)) }
        }
        if (voiceController.isCurrentlyListening()) {
            voiceController.stopListening()
        } else {
            voiceController.startListening()
        }
    }

    fun toggleLiveMicMute() {
        val nextMuted = !_uiState.value.liveScreen.isMicMuted
        _uiState.update { it.copy(liveScreen = it.liveScreen.copy(isMicMuted = nextMuted)) }
        if (nextMuted) {
            voiceController.stopListening()
        } else {
            voiceController.startListening()
        }
    }

    fun toggleContinuousCommentary() {
        val next = !_uiState.value.liveScreen.isContinuousCommentary
        if (next) {
            startContinuousCommentary()
        } else {
            stopContinuousCommentary()
        }
    }

    private fun startContinuousCommentary() {
        commentaryJob?.cancel()
        _uiState.update { it.copy(liveScreen = it.liveScreen.copy(isContinuousCommentary = true)) }
        commentaryJob = viewModelScope.launch {
            while (true) {
                val intervalMs = _uiState.value.preferences.commentaryIntervalSec * 1000L
                delay(intervalMs)
                if (!_uiState.value.liveScreen.isProjectionActive) continue
                if (_uiState.value.liveScreen.isAnalyzing || activeAgentJob?.isActive == true) continue
                val delta = JarvisScreenCaptureService.lastFrameDelta.value
                if (delta < MIN_FRAME_DELTA_FOR_COMMENTARY) continue
                runAiTurn(
                    command = "",
                    isContinuousCommentary = true,
                    fromLiveScreen = true
                )
            }
        }
    }

    private fun stopContinuousCommentary() {
        commentaryJob?.cancel()
        commentaryJob = null
        _uiState.update { it.copy(liveScreen = it.liveScreen.copy(isContinuousCommentary = false)) }
    }

    fun analyzeCurrentScreenNow() {
        submitCommand("Şu an ekranda ne görüyorsun? Kısaca anlat.", fromLiveScreen = true)
    }

    fun submitCommand(rawCommand: String, fromLiveScreen: Boolean) {
        val command = rawCommand.trim()
        if (command.isBlank()) return
        activeAgentJob?.cancel()
        activeAgentJob = viewModelScope.launch {
            runAiTurn(
                command = command,
                isContinuousCommentary = false,
                fromLiveScreen = fromLiveScreen
            )
        }
    }

    private suspend fun runAiTurn(
        command: String,
        isContinuousCommentary: Boolean,
        fromLiveScreen: Boolean
    ) {
        val history = mutableListOf<String>()
        val prefs = _uiState.value.preferences
        var currentCommand = command
        var rounds = 0

        _uiState.update {
            it.copy(
                visualState = JarvisVisualState.THINKING,
                lastSubtitle = if (isContinuousCommentary) it.lastSubtitle else "Düşünüyor…",
                errorMessage = null,
                liveScreen = it.liveScreen.copy(isAnalyzing = true, errorMessage = null)
            )
        }

        try {
            while (rounds < MAX_CLOSED_LOOP_ROUNDS) {
                rounds++
                val screenshot = latestFrame.value
                val uiTree = JarvisAccessibilityService.instance?.dumpUiTree().orEmpty()
                val installedHint = withContext(Dispatchers.IO) {
                    agentController.getInstalledAppsHint()
                }

                val response = aiClient.analyzeLiveAndPlan(
                    userCommand = currentCommand,
                    screenshot = screenshot,
                    uiTreeSummary = uiTree,
                    executionMode = prefs.executionMode,
                    isContinuousCommentary = isContinuousCommentary,
                    stepHistory = history,
                    userContext = prefs.userContext,
                    installedAppsHint = installedHint
                )

                if (isContinuousCommentary && !response.shouldSpeak && response.steps.isEmpty()) {
                    break
                }

                _uiState.update {
                    it.copy(
                        mood = response.mood,
                        lastSubtitle = response.reply.ifBlank { it.lastSubtitle },
                        liveScreen = it.liveScreen.copy(
                            jarvisSubtitle = response.reply.ifBlank { it.liveScreen.jarvisSubtitle },
                            topicTitle = response.topicTitle,
                            isAnalyzing = false
                        )
                    )
                }

                if (prefs.speakReplies && response.shouldSpeak && response.ttsSummary.isNotBlank()) {
                    voiceController.speak(response.ttsSummary)
                }

                if (!prefs.autoExecuteActions || response.steps.isEmpty()) {
                    break
                }

                _uiState.update { it.copy(visualState = JarvisVisualState.ACTING) }
                val executed = agentController.executeSteps(
                    steps = response.steps,
                    defaultMode = prefs.executionMode,
                    onCursorUpdate = { snap -> _cursorSnapshot.value = snap }
                )
                history.addAll(executed)

                if (!response.needsNextScreenCheck || isContinuousCommentary) {
                    break
                }
                delay(700L)
                currentCommand = "Önceki adımlar tamamlandı (${executed.joinToString(", ")}). Asıl istek için ekranda şimdi ne yapmalısın? Gerekirse sıradaki adımları ver, bittiyse boş adım döndür: $command"
            }

            _uiState.update {
                it.copy(
                    visualState = JarvisVisualState.IDLE,
                    liveScreen = it.liveScreen.copy(
                        isAnalyzing = false,
                        lastActionBadge = if (history.isNotEmpty()) history.last() else it.liveScreen.lastActionBadge
                    )
                )
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI turn timed out", e)
            val msg = "Yanıt zaman aşımına uğradı. Tekrar deneyin."
            _uiState.update {
                it.copy(
                    visualState = JarvisVisualState.ERROR,
                    errorMessage = msg,
                    liveScreen = it.liveScreen.copy(isAnalyzing = false, errorMessage = msg)
                )
            }
        } catch (e: CancellationException) {
            _uiState.update {
                it.copy(
                    visualState = JarvisVisualState.IDLE,
                    liveScreen = it.liveScreen.copy(isAnalyzing = false)
                )
            }
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI turn failed", e)
            val msg = e.localizedMessage ?: "AI analizi başarısız oldu."
            _uiState.update {
                it.copy(
                    visualState = JarvisVisualState.ERROR,
                    errorMessage = if (fromLiveScreen) msg else msg,
                    liveScreen = it.liveScreen.copy(isAnalyzing = false, errorMessage = msg)
                )
            }
        }
    }

    fun stopActiveAgent() {
        activeAgentJob?.cancel()
        activeAgentJob = null
        _cursorSnapshot.value = CursorOverlaySnapshot()
        JarvisOverlayService.hideCursor()
        _uiState.update {
            it.copy(
                visualState = JarvisVisualState.IDLE,
                liveScreen = it.liveScreen.copy(isAnalyzing = false, lastActionBadge = "Durduruldu")
            )
        }
    }

    fun addNote(title: String, content: String, mode: ExecutionMode = _uiState.value.preferences.executionMode) {
        val added = store.addNote(title, content, mode)
        _uiState.update { it.copy(notes = listOf(added) + it.notes) }
    }

    fun deleteNote(id: Long) {
        val updated = _uiState.value.notes.filterNot { it.id == id }
        store.saveNotes(updated)
        _uiState.update { it.copy(notes = updated) }
    }

    override fun onCleared() {
        stopContinuousCommentary()
        activeAgentJob?.cancel()
        voiceController.release()
        JarvisOverlayService.onStopRequested = null
        super.onCleared()
    }
}
