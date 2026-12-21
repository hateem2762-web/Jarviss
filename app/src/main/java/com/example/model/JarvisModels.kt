package com.example.model

import java.util.Locale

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
    ASSISTANT,
    HOME,
    LIVE_SCREEN,
    NOTES,
    COORDINATES,
    REMINDERS,
    CANVAS,
    SETTINGS
}

enum class ActionIntent(val wireValue: String, val displayLabel: String) {
    OPEN_APP("open_app", "Uygulama Aç"),
    OPEN_URL("open_url", "Bağlantı Aç"),
    SEARCH_YOUTUBE("search_youtube", "YouTube Ara"),
    SET_REMINDER("set_reminder", "Hatırlatıcı Kur"),
    GO_HOME("go_home", "Ana Ekrana Dön"),
    TAP_COORDINATE("tap_coordinate", "Koordinata Dokun"),
    TORCH_CONTROL("torch_control", "Fener Kontrolü"),
    VOLUME_CONTROL("volume_control", "Ses Kontrolü"),
    BATTERY_STATUS("battery_status", "Pil Durumu"),
    OPEN_SYSTEM_SETTINGS("open_system_settings", "Sistem Ayarı"),
    CAPTURE_SCREEN_NOTE("capture_screen_note", "Ekranı Not Al"),
    OPEN_NEWS_BRIEFING("open_news_briefing", "Gündem Bülteni"),
    NEWS_CONTROL("news_control", "Haber Kontrolü"),
    WEB_DOWNLOAD_AGENT("web_download_agent", "Web İndirme Ajanı"),
    SEND_MESSAGE("send_message", "Mesaj Gönder"),
    AIR_GESTURE_CONTROL("air_gesture_control", "El Kontrolü"),
    OPEN_AND_PLAY_CONTENT("open_and_play_content", "İçerik Başlat"),
    NONE("none", "Yanıt");

    companion object {
        fun fromWire(value: String?): ActionIntent {
            val normalized = value?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.wireValue == normalized } ?: NONE
        }
    }
}

enum class ActionExecutionStatus {
    PENDING,
    EXECUTED,
    FAILED,
}

data class JarvisAction(
    val intent: ActionIntent,
    val target: String = "",
    val minutes: Int? = null,
    val seconds: Int? = null,
    val message: String = "",
) {
    fun totalDelayMillis(): Long {
        val mins = (minutes ?: 0).coerceAtLeast(0)
        val secs = (seconds ?: 0).coerceAtLeast(0)
        return if (mins == 0 && secs == 0) 10 * 60_000L else mins * 60_000L + secs * 1_000L
    }

    fun formattedDurationLabel(): String {
        val mins = (minutes ?: 0).coerceAtLeast(0)
        val secs = (seconds ?: 0).coerceAtLeast(0)
        return when {
            mins >= 60 && mins % 60 == 0 && secs == 0 -> "${mins / 60} sa"
            mins >= 60 && secs == 0 -> "${mins / 60} sa ${mins % 60} dk"
            mins > 0 && secs > 0 -> "$mins dk $secs sn"
            mins > 0 -> "$mins dk"
            secs > 0 -> "$secs sn"
            else -> "10 dk"
        }
    }

    fun toPrettyJson(): String {
        fun escape(value: String) = value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t")
        val minutesLiteral = minutes?.toString() ?: "null"
        val secondsLiteral = seconds?.toString() ?: "null"
        return """
            {
              "type": "action",
              "intent": "${intent.wireValue}",
              "target": "${escape(target)}",
              "minutes": $minutesLiteral,
              "seconds": $secondsLiteral,
              "message": "${escape(message)}"
            }
        """.trimIndent()
    }
}

data class JarvisMessage(
    val id: Long,
    val isUser: Boolean,
    val text: String,
    val action: JarvisAction? = null,
    val actionStatus: ActionExecutionStatus = ActionExecutionStatus.PENDING,
    val actionStatusDetail: String = "",
    val timestampMillis: Long = System.currentTimeMillis(),
)

enum class QuickMessageTimingMode {
    IMMEDIATE,
    DELAY_MINUTES,
    CLOCK_TIME,
}

data class QuickMessageDraft(
    val id: Long = System.currentTimeMillis(),
    val appName: String,
    val appPackage: String,
    val recipientsText: String,
    val messageText: String = "",
    val timingMode: QuickMessageTimingMode = QuickMessageTimingMode.IMMEDIATE,
    val delayMinutes: Int = 5,
    val hour: Int,
    val minute: Int,
    val repeatDaily: Boolean = false,
)

enum class JarvisMood(val wireValue: String) {
    NEUTRAL("neutral"),
    ANALYTICAL("analytical"),
    ENERGETIC("energetic"),
    SERIOUS("serious"),
    ALERT("alert");

    companion object {
        fun fromKey(key: String?): JarvisMood = fromWire(key)

        fun fromWire(value: String?): JarvisMood {
            val normalized = value?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.wireValue == normalized } ?: NEUTRAL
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

enum class AirGestureScope(val wireValue: String, val label: String) {
    ALL_APPS("all_apps", "Tüm Uygulamalar"),
    VIDEO_FEEDS_ONLY("video_feeds", "Sadece TikTok / Video Akışları");

    companion object {
        fun fromWire(value: String?): AirGestureScope {
            val clean = value?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.wireValue == clean } ?: ALL_APPS
        }
    }
}

enum class AirGestureHorizontalAction(val wireValue: String, val label: String) {
    SWIPE("swipe", "Yatay Kaydırma (Sağ / Sol)"),
    BACK_NEXT("back_next", "Geri Git (Sol) / Sağa Kaydır");

    companion object {
        fun fromWire(value: String?): AirGestureHorizontalAction {
            val clean = value?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.wireValue == clean } ?: SWIPE
        }
    }
}

enum class AirGestureSensitivity(val wireValue: String, val label: String) {
    EASY("easy", "Kolay (Hafif Hareket)"),
    BALANCED("balanced", "Dengeli"),
    PRECISE("precise", "Hassas (Büyük Hareket)");

    companion object {
        fun fromWire(value: String?): AirGestureSensitivity {
            val clean = value?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.wireValue == clean } ?: EASY
        }
    }
}

enum class AirGestureTwoFingerAction(val wireValue: String, val label: String) {
    DOUBLE_TAP_LIKE("like", "Beğen (Çift Tık)"),
    PLAY_PAUSE("play_pause", "Oynat / Duraklat"),
    BACK("back", "Geri Git");

    companion object {
        fun fromWire(value: String?): AirGestureTwoFingerAction {
            val clean = value?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.wireValue == clean } ?: DOUBLE_TAP_LIKE
        }
    }
}

data class ProactiveAlertItem(
    val id: Long,
    val sourcePackage: String,
    val senderName: String,
    val originalMessage: String,
    val summary: String,
    val importanceScore: Int,
    val importanceReason: String,
    val draftReply: String,
    val messageTimestampMillis: Long,
    val createdAtMillis: Long,
    val isDismissed: Boolean = false,
)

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
    val modeUsed: ExecutionMode = ExecutionMode.BACKGROUND,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = createdAtMillis,
    val sourcePackage: String = "",
    val sourceAppName: String = "",
    val screenshotPath: String = "",
)

data class ReminderItem(
    val id: Long,
    val message: String,
    val triggerAtMillis: Long,
    val isDone: Boolean = false,
    val durationLabel: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
)
{
    val isCompleted: Boolean
        get() = isDone
}

data class TapCoordinateItem(
    val id: Long,
    val profilePackageName: String,
    val profileName: String,
    val label: String,
    val xPercent: Float,
    val yPercent: Float,
    val xPx: Int,
    val yPx: Int,
    val createdAtMillis: Long = System.currentTimeMillis(),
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
    val reminders: List<ReminderItem> = emptyList(),
    val canvasStrokes: List<List<NormalizedPoint>> = emptyList()
)

object HudTopicResolver {
    fun resolveHeader(
        isListening: Boolean,
        isProcessing: Boolean,
        hasError: Boolean,
        hasProactiveAlert: Boolean,
        latestActionIntent: ActionIntent?,
        aiTopicTitle: String,
        webAgentHeader: String = "",
    ): String = when {
        hasError -> "SİSTEM UYARISI // KRİTİK"
        isListening -> "SES KANALI // DİNLENİYOR"
        webAgentHeader.isNotBlank() -> webAgentHeader.trim().uppercase(Locale("tr", "TR"))
        isProcessing -> "NÖRAL ÇEKİRDEK // ANALİZ"
        hasProactiveAlert -> "İLETİŞİM PROTOKOLÜ // TASLAK"
        latestActionIntent == ActionIntent.CAPTURE_SCREEN_NOTE -> "GÖRSEL TARAMA // ARŞİV KAYDI"
        latestActionIntent == ActionIntent.TAP_COORDINATE -> "HEDEF KİLİTLEME // OTOMASYON"
        latestActionIntent == ActionIntent.SET_REMINDER -> "ZAMANLAYICI // HATIRLATMA"
        latestActionIntent == ActionIntent.SEND_MESSAGE -> "MESAJ İLETİMİ // ANLIK"
        latestActionIntent == ActionIntent.WEB_DOWNLOAD_AGENT -> "WEB AJANI // İNDİRME"
        latestActionIntent == ActionIntent.AIR_GESTURE_CONTROL -> "EL KONTROLÜ // KAMERA"
        latestActionIntent == ActionIntent.OPEN_AND_PLAY_CONTENT -> "MEDYA // OYNATICI"
        latestActionIntent == ActionIntent.OPEN_NEWS_BRIEFING ||
            latestActionIntent == ActionIntent.NEWS_CONTROL -> "JARVIS // GÜNDEM"
        latestActionIntent in setOf(
            ActionIntent.BATTERY_STATUS,
            ActionIntent.TORCH_CONTROL,
            ActionIntent.VOLUME_CONTROL,
            ActionIntent.OPEN_SYSTEM_SETTINGS,
        ) -> "SİSTEM DURUMU // ANALİZ"
        aiTopicTitle.isNotBlank() -> aiTopicTitle.trim().uppercase(Locale("tr", "TR"))
        latestActionIntent in setOf(
            ActionIntent.OPEN_APP,
            ActionIntent.OPEN_URL,
            ActionIntent.SEARCH_YOUTUBE,
            ActionIntent.GO_HOME,
        ) -> "KOMUT İCRASI // YÖNLENDİRME"
        else -> "ÇEKİRDEK HAZIR // BEKLEMEDE"
    }

    fun moodForAction(intent: ActionIntent, fallbackMood: JarvisMood): JarvisMood = when (intent) {
        ActionIntent.CAPTURE_SCREEN_NOTE,
        ActionIntent.BATTERY_STATUS,
        ActionIntent.WEB_DOWNLOAD_AGENT -> JarvisMood.ANALYTICAL
        ActionIntent.TAP_COORDINATE,
        ActionIntent.TORCH_CONTROL,
        ActionIntent.SEARCH_YOUTUBE,
        ActionIntent.AIR_GESTURE_CONTROL,
        ActionIntent.OPEN_AND_PLAY_CONTENT -> JarvisMood.ENERGETIC
        ActionIntent.SET_REMINDER,
        ActionIntent.SEND_MESSAGE,
        ActionIntent.OPEN_SYSTEM_SETTINGS,
        ActionIntent.VOLUME_CONTROL,
        ActionIntent.OPEN_NEWS_BRIEFING,
        ActionIntent.NEWS_CONTROL -> JarvisMood.SERIOUS
        else -> fallbackMood
    }
}
