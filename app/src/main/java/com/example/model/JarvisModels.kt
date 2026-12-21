package com.example.model

enum class ExecutionMode(val labelTr: String, val shortTr: String, val descriptionTr: String) {
    FOREGROUND(
        labelTr = "Doğrudan Ekranda",
        shortTr = "Doğrudan",
        descriptionTr = "Hedef uygulamayı açar ve görünür imleçle düğmelere dokunup yazar/çizer."
    ),
    FLOATING(
        labelTr = "Kayan Pencere",
        shortTr = "Kayan",
        descriptionTr = "YouTube veya başka bir uygulamanın üstünde kayan pencerede işlem yapar."
    ),
    BACKGROUND(
        labelTr = "Arka Planda",
        shortTr = "Arka Plan",
        descriptionTr = "Ön planı bozmadan not, hatırlatıcı ve sistem işlemlerini sessizce yürütür."
    );

    companion object {
        fun fromKey(key: String?): ExecutionMode {
            return entries.firstOrNull { it.name.equals(key, ignoreCase = true) } ?: FOREGROUND
        }
    }
}

enum class JarvisDestination {
    HOME,
    LIVE_SCREEN,
    NOTES,
    SETTINGS
}

enum class JarvisMood {
    NEUTRAL,
    ANALYTICAL,
    ENERGETIC,
    SERIOUS,
    ALERT;

    companion object {
        fun fromKey(key: String?): JarvisMood {
            return entries.firstOrNull { it.name.equals(key, ignoreCase = true) } ?: NEUTRAL
        }
    }
}

enum class JarvisVisualState {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING,
    ACTING,
    ERROR
}

enum class CursorActionState(val badgeTr: String) {
    IDLE("JARVIS"),
    MOVING("HEDEFLEDİ"),
    TAPPING("DOKUNDU"),
    SWIPING("KAYDIRIYOR"),
    DRAWING("ÇİZİYOR"),
    TYPING("YAZIYOR")
}

enum class AgentStepType {
    LAUNCH_APP,
    TAP_POINT,
    DOUBLE_TAP_POINT,
    SWIPE_PATH,
    DRAW_SHAPE,
    DRAW_STROKE_PATH,
    TYPE_TEXT,
    PRESS_BACK,
    PRESS_HOME,
    WAIT,
    SAVE_BACKGROUND_NOTE,
    OPEN_FLOATING_WINDOW,
    DONE;

    companion object {
        fun fromKey(key: String?): AgentStepType {
            val normalized = key?.trim()?.uppercase()?.replace('-', '_') ?: return DONE
            return entries.firstOrNull { it.name == normalized } ?: DONE
        }
    }
}

enum class DrawShapeKind {
    CIRCLE,
    RECT,
    LINE,
    ARROW;

    companion object {
        fun fromKey(key: String?): DrawShapeKind {
            return entries.firstOrNull { it.name.equals(key, ignoreCase = true) } ?: CIRCLE
        }
    }
}

data class NormalizedPoint(
    val x: Float,
    val y: Float
)

data class AgentStep(
    val type: AgentStepType,
    val label: String = "",
    val target: String = "",
    val x: Float? = null,
    val y: Float? = null,
    val endX: Float? = null,
    val endY: Float? = null,
    val text: String = "",
    val shape: DrawShapeKind? = null,
    val radius: Float? = null,
    val points: List<NormalizedPoint> = emptyList(),
    val delayMs: Long = 500L,
    val executionModeHint: ExecutionMode? = null
)

data class LiveAiResponse(
    val reply: String,
    val ttsSummary: String,
    val mood: JarvisMood,
    val topicTitle: String,
    val shouldSpeak: Boolean,
    val needsNextScreenCheck: Boolean,
    val steps: List<AgentStep>
)

data class CursorOverlaySnapshot(
    val isVisible: Boolean = false,
    val actionState: CursorActionState = CursorActionState.IDLE,
    val xPx: Float = 0f,
    val yPx: Float = 0f,
    val label: String = "",
    val stepIndex: Int = 0,
    val totalSteps: Int = 0,
    val highlightNormX: Float? = null,
    val highlightNormY: Float? = null,
    val trailPointsPx: List<Pair<Float, Float>> = emptyList(),
    val isRunningAgent: Boolean = false
)

data class NoteItem(
    val id: Long,
    val title: String,
    val content: String,
    val modeUsed: ExecutionMode,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

data class ReminderItem(
    val id: Long,
    val message: String,
    val triggerAtMillis: Long,
    val isDone: Boolean = false,
    val durationLabel: String = "",
    val isCompleted: Boolean = isDone,
)

data class TapCoordinateItem(
    val id: Long,
    val profilePackageName: String,
    val profileName: String,
    val label: String,
    val xPercent: Float,
    val yPercent: Float,
    val xPx: Int,
    val yPx: Int,
)

data class InstalledAppInfo(
    val label: String,
    val packageName: String,
)

data class JarvisPreferences(
    val executionMode: ExecutionMode = ExecutionMode.FOREGROUND,
    val commentaryIntervalSec: Int = 6,
    val speakReplies: Boolean = true,
    val autoExecuteActions: Boolean = true,
    val continuousCommentaryEnabled: Boolean = false,
    val floatingBubbleEnabled: Boolean = true,
    val wakeWordEnabled: Boolean = false,
    val userContext: String = ""
)

data class LiveScreenUiState(
    val isProjectionActive: Boolean = false,
    val isContinuousCommentary: Boolean = false,
    val isMicMuted: Boolean = false,
    val isAnalyzing: Boolean = false,
    val liveUserTranscript: String = "",
    val jarvisSubtitle: String = "Ekranı paylaştığında gördüklerimi yorumlayabilir ve komutlarınla dokunup çizebilirim.",
    val topicTitle: String = "",
    val lastActionBadge: String = "",
    val errorMessage: String? = null
)

data class MainUiState(
    val visualState: JarvisVisualState = JarvisVisualState.IDLE,
    val mood: JarvisMood = JarvisMood.NEUTRAL,
    val rmsLevel: Float = 0f,
    val lastSubtitle: String = "Hazırım. Canlı Ekran Modunu açabilir veya bir komut söyleyebilirsin.",
    val lastUserText: String = "",
    val errorMessage: String? = null,
    val statusToast: String? = null,
    val preferences: JarvisPreferences = JarvisPreferences(),
    val liveScreen: LiveScreenUiState = LiveScreenUiState(),
    val notes: List<NoteItem> = emptyList(),
    val reminders: List<ReminderItem> = emptyList()
)
