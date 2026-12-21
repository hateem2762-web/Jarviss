package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.model.AgentStep
import com.example.model.AgentStepType
import com.example.model.DrawShapeKind
import com.example.model.ExecutionMode
import com.example.model.GesturePathMath
import com.example.model.JarvisMood
import com.example.model.LiveAiResponse
import com.example.model.NormalizedPoint
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "JarvisAiClient"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

object JarvisJsonParser {
    fun parseLiveAiResponse(rawJson: String): LiveAiResponse {
        val obj = JSONObject(rawJson)
        val stepsArr = obj.optJSONArray("steps")
        val steps = mutableListOf<AgentStep>()
        if (stepsArr != null) {
            for (i in 0 until stepsArr.length()) {
                val s = stepsArr.optJSONObject(i) ?: continue
                val pts = mutableListOf<NormalizedPoint>()
                val ptsArr = s.optJSONArray("points")
                if (ptsArr != null) {
                    for (j in 0 until ptsArr.length()) {
                        val p = ptsArr.optJSONObject(j) ?: continue
                        pts.add(
                            NormalizedPoint(
                                x = p.optDouble("x", 500.0).toFloat(),
                                y = p.optDouble("y", 500.0).toFloat()
                            )
                        )
                    }
                }
                steps.add(
                    AgentStep(
                        type = AgentStepType.fromKey(s.optString("type", "DONE")),
                        label = s.optString("label", ""),
                        target = s.optString("target", ""),
                        x = if (s.has("x") && !s.isNull("x")) s.optDouble("x").toFloat() else null,
                        y = if (s.has("y") && !s.isNull("y")) s.optDouble("y").toFloat() else null,
                        endX = if (s.has("endX") && !s.isNull("endX")) s.optDouble("endX").toFloat() else null,
                        endY = if (s.has("endY") && !s.isNull("endY")) s.optDouble("endY").toFloat() else null,
                        text = s.optString("text", ""),
                        shape = if (s.has("shape") && !s.isNull("shape")) {
                            DrawShapeKind.fromKey(s.optString("shape"))
                        } else null,
                        radius = if (s.has("radius") && !s.isNull("radius")) s.optDouble("radius").toFloat() else null,
                        points = pts,
                        delayMs = s.optLong("delayMs", 450L).coerceIn(100L, 4000L),
                        executionModeHint = if (s.has("executionMode") && !s.isNull("executionMode")) {
                            ExecutionMode.fromKey(s.optString("executionMode"))
                        } else null
                    )
                )
            }
        }
        val reply = obj.optString("reply", "").trim()
        return LiveAiResponse(
            reply = reply,
            ttsSummary = obj.optString("ttsSummary", reply).trim(),
            mood = JarvisMood.fromKey(obj.optString("mood", "NEUTRAL")),
            topicTitle = obj.optString("topicTitle", "").trim(),
            shouldSpeak = obj.optBoolean("shouldSpeak", reply.isNotBlank()),
            needsNextScreenCheck = obj.optBoolean("needsNextScreenCheck", false),
            steps = GesturePathMath.capSteps(steps)
        )
    }
}

class JarvisAiClient {
    private val pointSchema = Schema.obj(
        properties = mapOf(
            "x" to Schema.double(description = "Normalized X coordinate 0..1000"),
            "y" to Schema.double(description = "Normalized Y coordinate 0..1000")
        )
    )

    private val stepSchema = Schema.obj(
        properties = mapOf(
            "type" to Schema.enumeration(
                values = AgentStepType.entries.map { it.name },
                description = "Action step type"
            ),
            "label" to Schema.string(description = "Short Turkish description shown above the virtual cursor"),
            "target" to Schema.string(description = "App name/package for LAUNCH_APP or target name"),
            "x" to Schema.double(description = "Normalized X 0..1000", nullable = true),
            "y" to Schema.double(description = "Normalized Y 0..1000", nullable = true),
            "endX" to Schema.double(description = "Normalized end X 0..1000 for SWIPE/RECT/LINE/ARROW", nullable = true),
            "endY" to Schema.double(description = "Normalized end Y 0..1000 for SWIPE/RECT/LINE/ARROW", nullable = true),
            "text" to Schema.string(description = "Text to type or note content to save", nullable = true),
            "shape" to Schema.enumeration(
                values = DrawShapeKind.entries.map { it.name },
                description = "Shape kind when type is DRAW_SHAPE"
            ),
            "radius" to Schema.double(description = "Normalized radius 24..420 for DRAW_SHAPE", nullable = true),
            "points" to Schema.array(
                items = pointSchema,
                description = "Optional freehand normalized points for DRAW_STROKE_PATH",
                nullable = true
            ),
            "delayMs" to Schema.integer(description = "Wait time after step in milliseconds", nullable = true),
            "executionMode" to Schema.enumeration(
                values = ExecutionMode.entries.map { it.name },
                description = "Optional override execution mode"
            )
        ),
        optionalProperties = listOf(
            "target", "x", "y", "endX", "endY", "text", "shape",
            "radius", "points", "delayMs", "executionMode"
        )
    )

    private val responseSchema = Schema.obj(
        properties = mapOf(
            "reply" to Schema.string(description = "Natural concise Turkish reply shown in subtitle"),
            "ttsSummary" to Schema.string(description = "Short spoken Turkish summary"),
            "mood" to Schema.enumeration(values = JarvisMood.entries.map { it.name }),
            "topicTitle" to Schema.string(description = "Short 2-4 word context title"),
            "shouldSpeak" to Schema.boolean(description = "False during continuous commentary if nothing meaningful changed"),
            "needsNextScreenCheck" to Schema.boolean(
                description = "True if more steps depend on seeing the next screen after executing these steps"
            ),
            "steps" to Schema.array(
                items = stepSchema,
                description = "Ordered real Android UI actions using 0..1000 coordinates"
            )
        )
    )

    private val systemInstructionText = """
        Sen JARVIS'sin; kullanıcının gerçek Android telefonunda çalışan, ekranı canlı gören ve kontrol eden akıllı bir asistansın.
        Kurallar:
        - Her zaman doğal, kısa, net ve Türkçe yanıt ver.
        - Koordinatlar HER ZAMAN normalize 0..1000 aralığındadır (sol üst = 0,0; sağ alt = 1000,1000).
        - Ekran görüntüsü ve varsa Erişilebilirlik Ağacı (AccessibilityNodeInfo) verilerini birlikte kullanarak gerçek düğmelerin merkez koordinatlarını tahmin et.
        - Çoklu komutlarda (ör. "ibis Paint'e gir, yeni çizim tablosu aç ve yuvarlak çiz"):
          1. İlgili uygulama henüz açık değilse önce LAUNCH_APP adımı üret ve needsNextScreenCheck=true döndür.
          2. Uygulama ekrandaysa gördüğün düğmelere TAP_POINT ile bas, gerekiyorsa needsNextScreenCheck=true ile sonraki ekranı kontrol ettir.
          3. Çizim tuvali ekrandaysa DRAW_SHAPE (ör. CIRCLE, x=500, y=500, radius=180) veya DRAW_STROKE_PATH kullan (yalnızca gerçek çizim uygulamalarında).
        - Mesajlaşma komutlarında (ör. "WhatsApp'ta Ahmet'e selam yaz"):
          1. Saat/zaman planlama yapma; hemen ilgili uygulamayı LAUNCH_APP ile aç ve needsNextScreenCheck=true döndür.
          2. Sohbet/arama ekranında kişiye dokun, mesaj kutusuna TYPE_TEXT ile metni yaz ve gönder düğmesine TAP_POINT ile bas.
        - Not alma komutlarında seçilen yürütme moduna uy:
          - BACKGROUND: SAVE_BACKGROUND_NOTE adımını kullan (ön planı bozmadan kaydet).
          - FLOATING: OPEN_FLOATING_WINDOW ile kayan not penceresini aç ve text alanına yazılacak metni koy.
          - FOREGROUND: İstenen Notlar uygulamasını açıp TYPE_TEXT ile yaz; belirtilmediyse SAVE_BACKGROUND_NOTE kullan.
        - Şifre, PIN, ödeme veya kart bilgisi istenen ekranlarda asla tıklama/yazma adımı üretme.
        - Sürekli yorum (isContinuousCommentary=true) modunda ekranda anlamlı bir değişiklik yoksa shouldSpeak=false ve steps=[] döndür.
    """.trimIndent()

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = this@JarvisAiClient.responseSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = content { text(systemInstructionText) }
        )
    }

    private val fallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = content { text(systemInstructionText) }
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun analyzeLiveAndPlan(
        userCommand: String,
        screenshot: Bitmap?,
        uiTreeSummary: String,
        executionMode: ExecutionMode,
        isContinuousCommentary: Boolean,
        stepHistory: List<String>,
        userContext: String,
        installedAppsHint: String,
        onPartialText: ((String) -> Unit)? = null
    ): LiveAiResponse {
        val promptText = buildString {
            appendLine("Seçili Yürütme Modu: ${executionMode.name} (${executionMode.labelTr})")
            appendLine("Mod Türü: ${if (isContinuousCommentary) "Sürekli Yorum" else "Kullanıcı Komutu"}")
            if (userContext.isNotBlank()) {
                appendLine("Kullanıcı Bağlamı: $userContext")
            }
            if (installedAppsHint.isNotBlank()) {
                appendLine("Bilinen / Yüklü Uygulamalar: $installedAppsHint")
            }
            if (stepHistory.isNotEmpty()) {
                appendLine("Şimdiye Kadar Yapılan Adımlar: ${stepHistory.joinToString(" -> ")}")
            }
            if (uiTreeSummary.isNotBlank()) {
                appendLine("Erişilebilirlik Ağacı (0..1000):")
                appendLine(uiTreeSummary)
            }
            appendLine(
                if (userCommand.isBlank()) {
                    "Ekranda şu an ne görüyorsun? Kısaca yorumla."
                } else {
                    "Kullanıcı İsteği: $userCommand"
                }
            )
        }

        val inputContent = content {
            if (screenshot != null) {
                image(screenshot)
            }
            text(promptText)
        }

        val jsonText = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(inputContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onPartialText?.invoke(delta)
                }
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("Yapay zeka boş yanıt döndürdü.")
        }
        return JarvisJsonParser.parseLiveAiResponse(jsonText)
    }
}
