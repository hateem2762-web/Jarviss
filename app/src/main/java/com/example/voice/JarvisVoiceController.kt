package com.example.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.overlay.JarvisOverlayService
import com.example.system.VoiceInputManager
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

private const val TAG = "JarvisVoiceController"

class JarvisVoiceController(
    context: Context,
    private val onPartialResult: (String) -> Unit,
    private val onFinalResult: (String) -> Unit,
    private val onRmsChanged: (Float) -> Unit,
    private val onListeningChanged: (Boolean) -> Unit,
    private val onSpeakingChanged: (Boolean) -> Unit,
    private val onError: (String) -> Unit
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val voiceInputManager = VoiceInputManager(appContext)
    private var stateJob: Job? = null

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var lastListening = false
    private var lastPartial = ""
    private var lastError: String? = null

    init {
        initTtsSafely()
        stateJob = scope.launch {
            voiceInputManager.state.collect { st ->
                if (st.isListening != lastListening) {
                    lastListening = st.isListening
                    onListeningChanged(st.isListening)
                    if (!st.isListening) {
                        JarvisOverlayService.resumeWakeWord(appContext)
                    }
                }
                if (st.partialText.isNotBlank() && st.partialText != lastPartial) {
                    lastPartial = st.partialText
                    onPartialResult(st.partialText)
                }
                onRmsChanged(st.rmsLevel)
                val err = st.errorMessage
                if (!err.isNullOrBlank() && err != lastError) {
                    lastError = err
                    onError(err)
                } else if (err == null) {
                    lastError = null
                }
            }
        }
    }

    private fun initTtsSafely() {
        runCatching {
            tts = TextToSpeech(appContext) { status ->
                mainHandler.post {
                    if (status == TextToSpeech.SUCCESS) {
                        runCatching {
                            val tr = Locale.forLanguageTag("tr-TR")
                            val avail = tts?.isLanguageAvailable(tr) ?: TextToSpeech.LANG_NOT_SUPPORTED
                            if (avail >= TextToSpeech.LANG_AVAILABLE) {
                                tts?.language = tr
                            } else {
                                tts?.language = Locale.getDefault()
                            }
                            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                                override fun onStart(utteranceId: String?) {
                                    mainHandler.post { onSpeakingChanged(true) }
                                }

                                override fun onDone(utteranceId: String?) {
                                    mainHandler.post {
                                        onSpeakingChanged(false)
                                        JarvisOverlayService.resumeWakeWord(appContext)
                                    }
                                }

                                @Deprecated("Deprecated in Java")
                                override fun onError(utteranceId: String?) {
                                    mainHandler.post {
                                        onSpeakingChanged(false)
                                        JarvisOverlayService.resumeWakeWord(appContext)
                                    }
                                }
                            })
                            ttsReady = true
                        }.onFailure { err ->
                            Log.w(TAG, "TTS configuration failed", err)
                            ttsReady = false
                        }
                    }
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "TTS initialization failed", err)
            ttsReady = false
        }
    }

    fun startListening() {
        mainHandler.post {
            val hasMic = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasMic) {
                onError("Mikrofon izni gerekli.")
                return@post
            }

            stopSpeaking()
            lastPartial = ""
            lastError = null
            voiceInputManager.clearError()
            JarvisOverlayService.pauseWakeWord(appContext)

            voiceInputManager.startListening { transcript ->
                mainHandler.post {
                    if (transcript.isNotBlank()) {
                        onFinalResult(transcript)
                    }
                }
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            voiceInputManager.stopListening()
            JarvisOverlayService.resumeWakeWord(appContext)
        }
    }

    fun speak(text: String) {
        if (text.isBlank()) return
        mainHandler.post {
            if (!ttsReady || tts == null) return@post
            stopListening()
            JarvisOverlayService.pauseWakeWord(appContext)
            runCatching {
                tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
            }.onFailure { err ->
                Log.w(TAG, "TTS speak failed", err)
                onSpeakingChanged(false)
                JarvisOverlayService.resumeWakeWord(appContext)
            }
        }
    }

    fun stopSpeaking() {
        mainHandler.post {
            runCatching { tts?.stop() }
            onSpeakingChanged(false)
        }
    }

    fun isCurrentlyListening(): Boolean = lastListening

    fun release() {
        stateJob?.cancel()
        scope.cancel()
        voiceInputManager.destroy()
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        tts = null
    }
}
