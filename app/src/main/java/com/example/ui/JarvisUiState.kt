package com.example.ui

import com.example.ai.AppCheckStatusInfo
import com.example.data.preferences.JarvisPreferences
import com.example.gesture.GlobalAirGestureHudState
import com.example.model.InstalledAppInfo
import com.example.model.JarvisMessage
import com.example.model.JarvisMood
import com.example.model.NoteItem
import com.example.model.ProactiveAlertItem
import com.example.model.ReminderItem
import com.example.model.TapCoordinateItem
import com.example.model.VisualCueItem
import com.example.news.NewsBriefingState
import com.example.system.AppliedVoiceInfo
import com.example.system.VoiceInputState
import com.example.webagent.WebAgentUiState
import com.example.model.NarrationSceneCard

data class JarvisUiState(
    val messages: List<JarvisMessage> = emptyList(),
    val reminders: List<ReminderItem> = emptyList(),
    val coordinates: List<TapCoordinateItem> = emptyList(),
    val proactiveAlerts: List<ProactiveAlertItem> = emptyList(),
    val notes: List<NoteItem> = emptyList(),
    val preferences: JarvisPreferences = JarvisPreferences(),
    val installedApps: List<InstalledAppInfo> = emptyList(),
    val voiceState: VoiceInputState = VoiceInputState(),
    val detectedForegroundPackage: String? = null,
    val detectedForegroundName: String = "",
    val isAccessibilityConnected: Boolean = false,
    val isProcessing: Boolean = false,
    val speakingMessageId: Long? = null,
    val errorMessage: String? = null,
    val lastFailedPrompt: String? = null,
    val toastMessage: String? = null,
    val appCheckStatus: AppCheckStatusInfo = AppCheckStatusInfo(),
    val currentMood: JarvisMood = JarvisMood.NEUTRAL,
    val currentTopicTitle: String = "",
    val newsBriefing: NewsBriefingState = NewsBriefingState(),
    val ttsVoiceInfo: AppliedVoiceInfo = AppliedVoiceInfo(),
    val webAgentState: WebAgentUiState = WebAgentUiState(),
    val visualCues: List<VisualCueItem> = emptyList(),
    val activeNarrationScene: NarrationSceneCard? = null,
    val activeSentenceText: String = "",
    val globalAirGestureState: GlobalAirGestureHudState = GlobalAirGestureHudState(),
)
