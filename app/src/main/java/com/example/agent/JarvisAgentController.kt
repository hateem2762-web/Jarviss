package com.example.agent

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.example.accessibility.JarvisAccessibilityService
import com.example.model.AgentStep
import com.example.model.AgentStepType
import com.example.model.CursorActionState
import com.example.model.CursorOverlaySnapshot
import com.example.model.DrawShapeKind
import com.example.model.ExecutionMode
import com.example.model.GesturePathMath
import com.example.model.NormalizedPoint
import com.example.overlay.JarvisOverlayService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

private const val TAG = "JarvisAgentController"

class JarvisAgentController(
    private val context: Context,
    private val onSaveBackgroundNote: (title: String, content: String, mode: ExecutionMode) -> Unit,
    private val onAddCanvasStroke: (List<NormalizedPoint>) -> Unit,
    private val onOpenInAppCanvas: () -> Unit,
    private val onStatusUpdate: (String) -> Unit
) {
    private val appContext = context.applicationContext

    suspend fun executeSteps(
        steps: List<AgentStep>,
        defaultMode: ExecutionMode,
        onCursorUpdate: (CursorOverlaySnapshot) -> Unit
    ): List<String> {
        val executedLabels = mutableListOf<String>()
        if (steps.isEmpty()) return executedLabels

        val dm = appContext.resources.displayMetrics
        val screenW = dm.widthPixels
        val screenH = dm.heightPixels
        val hasOverlay = Settings.canDrawOverlays(appContext)
        if (hasOverlay) {
            JarvisOverlayService.ensureRunning(appContext)
        }

        val capped = GesturePathMath.capSteps(steps)
        val emitCursor: (CursorOverlaySnapshot) -> Unit = { snap ->
            onCursorUpdate(snap)
            if (hasOverlay) {
                JarvisOverlayService.updateCursor(snap)
            }
        }

        try {
            capped.forEachIndexed { idx, step ->
                val effectiveMode = step.executionModeHint ?: defaultMode
                val label = step.label.ifBlank { step.type.name }
                onStatusUpdate(label)

                when (step.type) {
                    AgentStepType.LAUNCH_APP -> {
                        val ok = launchAppByNameOrPackage(step.target, effectiveMode)
                        if (ok) {
                            executedLabels.add("Açıldı: ${step.target}")
                            emitCursor(
                                CursorOverlaySnapshot(
                                    isVisible = true,
                                    actionState = CursorActionState.IDLE,
                                    xPx = screenW * 0.5f,
                                    yPx = screenH * 0.5f,
                                    label = label,
                                    stepIndex = idx,
                                    totalSteps = capped.size,
                                    isRunningAgent = true
                                )
                            )
                            delay(step.delayMs.coerceAtLeast(900L))
                        } else {
                            if (step.target.contains("çizim", ignoreCase = true) ||
                                step.target.contains("canvas", ignoreCase = true) ||
                                step.target.contains("tuval", ignoreCase = true)
                            ) {
                                onOpenInAppCanvas()
                                executedLabels.add("Uygulama içi tuval açıldı")
                                delay(450L)
                            } else {
                                executedLabels.add("Uygulama bulunamadı: ${step.target}")
                            }
                        }
                    }

                    AgentStepType.TAP_POINT, AgentStepType.DOUBLE_TAP_POINT -> {
                        val nx = step.x ?: 500f
                        val ny = step.y ?: 500f
                        val (px, py) = GesturePathMath.normToPx(nx, ny, screenW, screenH)
                        emitCursor(
                            CursorOverlaySnapshot(
                                isVisible = true,
                                actionState = CursorActionState.MOVING,
                                xPx = px,
                                yPx = py,
                                label = label,
                                stepIndex = idx,
                                totalSteps = capped.size,
                                highlightNormX = nx,
                                highlightNormY = ny,
                                isRunningAgent = true
                            )
                        )
                        delay(360L)
                        emitCursor(
                            CursorOverlaySnapshot(
                                isVisible = true,
                                actionState = CursorActionState.TAPPING,
                                xPx = px,
                                yPx = py,
                                label = label,
                                stepIndex = idx,
                                totalSteps = capped.size,
                                isRunningAgent = true
                            )
                        )
                        val acc = JarvisAccessibilityService.instance
                        if (acc != null) {
                            if (step.type == AgentStepType.DOUBLE_TAP_POINT) {
                                acc.doubleTapNormalized(nx, ny)
                            } else {
                                acc.tapNormalized(nx, ny)
                            }
                            executedLabels.add("Dokunuldu: $label")
                        } else {
                            executedLabels.add("İşaretlendi (Erişilebilirlik kapalı): $label")
                        }
                        delay(step.delayMs.coerceAtLeast(350L))
                    }

                    AgentStepType.SWIPE_PATH -> {
                        val sx = step.x ?: 500f
                        val sy = step.y ?: 700f
                        val ex = step.endX ?: sx
                        val ey = step.endY ?: 260f
                        val points = GesturePathMath.interpolateLine(
                            NormalizedPoint(sx, sy),
                            NormalizedPoint(ex, ey),
                            segments = 14
                        )
                        val trailPx = points.map { GesturePathMath.normToPx(it.x, it.y, screenW, screenH) }
                        emitCursor(
                            CursorOverlaySnapshot(
                                isVisible = true,
                                actionState = CursorActionState.SWIPING,
                                xPx = trailPx.last().first,
                                yPx = trailPx.last().second,
                                label = label,
                                stepIndex = idx,
                                totalSteps = capped.size,
                                trailPointsPx = trailPx,
                                isRunningAgent = true
                            )
                        )
                        JarvisAccessibilityService.instance?.swipeNormalized(sx, sy, ex, ey)
                        executedLabels.add("Kaydırıldı: $label")
                        delay(step.delayMs.coerceAtLeast(450L))
                    }

                    AgentStepType.DRAW_SHAPE, AgentStepType.DRAW_STROKE_PATH -> {
                        val normPoints = if (step.type == AgentStepType.DRAW_SHAPE) {
                            GesturePathMath.generateShapeNormPoints(
                                shape = step.shape ?: DrawShapeKind.CIRCLE,
                                centerX = step.x ?: 500f,
                                centerY = step.y ?: 500f,
                                radius = step.radius ?: 165f,
                                endX = step.endX,
                                endY = step.endY
                            )
                        } else {
                            step.points
                        }
                        if (normPoints.size >= 2) {
                            val trail = mutableListOf<Pair<Float, Float>>()
                            val acc = JarvisAccessibilityService.instance
                            // Animate preview trail smoothly for visible cursor feedback
                            for (p in normPoints) {
                                val pxPt = GesturePathMath.normToPx(p.x, p.y, screenW, screenH)
                                trail.add(pxPt)
                                emitCursor(
                                    CursorOverlaySnapshot(
                                        isVisible = true,
                                        actionState = CursorActionState.DRAWING,
                                        xPx = pxPt.first,
                                        yPx = pxPt.second,
                                        label = label,
                                        stepIndex = idx,
                                        totalSteps = capped.size,
                                        trailPointsPx = trail.toList(),
                                        isRunningAgent = true
                                    )
                                )
                                delay(22L)
                            }
                            if (acc != null) {
                                acc.drawStrokeNormalized(normPoints, durationMs = 950L)
                            }
                            onAddCanvasStroke(normPoints)
                            executedLabels.add("Çizildi: $label")
                        }
                        delay(step.delayMs.coerceAtLeast(400L))
                    }

                    AgentStepType.TYPE_TEXT -> {
                        if (GesturePathMath.isSensitiveFieldLabel(step.target)) {
                            executedLabels.add("Güvenlik: Hassas alana yazma engellendi")
                            return@forEachIndexed
                        }
                        val (px, py) = GesturePathMath.normToPx(
                            step.x ?: 500f,
                            step.y ?: 500f,
                            screenW,
                            screenH
                        )
                        emitCursor(
                            CursorOverlaySnapshot(
                                isVisible = true,
                                actionState = CursorActionState.TYPING,
                                xPx = px,
                                yPx = py,
                                label = label,
                                stepIndex = idx,
                                totalSteps = capped.size,
                                isRunningAgent = true
                            )
                        )
                        val typed = JarvisAccessibilityService.instance
                            ?.typeTextIntoFocusedOrBestField(step.text, step.x, step.y) == true
                        if (typed) {
                            executedLabels.add("Yazıldı: ${step.text.take(24)}")
                        } else if (effectiveMode == ExecutionMode.FLOATING && hasOverlay) {
                            streamTextIntoFloatingWindow(step.text)
                            onSaveBackgroundNote("JARVIS Kayan Not", step.text, ExecutionMode.FLOATING)
                            executedLabels.add("Kayan pencerede yazıldı")
                        } else {
                            onSaveBackgroundNote("JARVIS Notu", step.text, effectiveMode)
                            executedLabels.add("Notlara kaydedildi")
                        }
                        delay(step.delayMs.coerceAtLeast(350L))
                    }

                    AgentStepType.SAVE_BACKGROUND_NOTE -> {
                        onSaveBackgroundNote(
                            step.target.ifBlank { "JARVIS Notu" },
                            step.text,
                            ExecutionMode.BACKGROUND
                        )
                        executedLabels.add("Arka planda kaydedildi")
                        delay(200L)
                    }

                    AgentStepType.OPEN_FLOATING_WINDOW -> {
                        val contentText = step.text.ifBlank { step.label }
                        onSaveBackgroundNote(
                            step.target.ifBlank { "Kayan Not" },
                            contentText,
                            ExecutionMode.FLOATING
                        )
                        if (hasOverlay) {
                            streamTextIntoFloatingWindow(contentText)
                            executedLabels.add("Kayan pencerede açıldı")
                        } else {
                            executedLabels.add("Üstte Göster izni gerekli; not kaydedildi")
                        }
                        delay(350L)
                    }

                    AgentStepType.PRESS_BACK -> {
                        JarvisAccessibilityService.instance?.pressBack()
                        executedLabels.add("Geri basıldı")
                        delay(400L)
                    }

                    AgentStepType.PRESS_HOME -> {
                        JarvisAccessibilityService.instance?.pressHome()
                        executedLabels.add("Ana ekrana dönüldü")
                        delay(450L)
                    }

                    AgentStepType.WAIT -> {
                        delay(step.delayMs.coerceIn(150L, 4000L))
                    }

                    AgentStepType.DONE -> {
                        executedLabels.add("Tamamlandı")
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } finally {
            delay(320L)
            onCursorUpdate(CursorOverlaySnapshot())
            if (hasOverlay) {
                JarvisOverlayService.hideCursor()
            }
        }
        return executedLabels
    }

    private suspend fun streamTextIntoFloatingWindow(fullText: String) {
        if (fullText.isBlank()) {
            JarvisOverlayService.showFloatingNote(appContext, "")
            return
        }
        val chunk = if (fullText.length > 60) 3 else 1
        val delayMs = if (fullText.length > 60) 28L else 42L
        var pos = chunk
        while (pos < fullText.length) {
            JarvisOverlayService.showFloatingNote(appContext, fullText.substring(0, pos))
            delay(delayMs)
            pos += chunk
        }
        JarvisOverlayService.showFloatingNote(appContext, fullText)
    }

    fun getInstalledAppsHint(): String {
        val pm = appContext.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        val resolved = runCatching { pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL) }
            .getOrDefault(emptyList())
        return resolved.take(28).joinToString(", ") { ri ->
            val label = ri.loadLabel(pm).toString()
            "$label (${ri.activityInfo.packageName})"
        }
    }

    private fun launchAppByNameOrPackage(rawTarget: String, mode: ExecutionMode): Boolean {
        val target = rawTarget.trim()
        if (target.isBlank()) return false
        val pm = appContext.packageManager

        val resolvedPackage = KNOWN_APP_PACKAGES.entries.firstOrNull { (k, _) ->
            target.contains(k, ignoreCase = true)
        }?.value ?: run {
            if (target.contains('.')) {
                target
            } else {
                val mainIntent = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
                val apps = runCatching { pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL) }
                    .getOrDefault(emptyList())
                apps.firstOrNull {
                    it.loadLabel(pm).toString().contains(target, ignoreCase = true)
                }?.activityInfo?.packageName
            }
        } ?: return false

        val launchIntent = pm.getLaunchIntentForPackage(resolvedPackage) ?: return false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        return try {
            if (mode == ExecutionMode.FLOATING && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val dm = appContext.resources.displayMetrics
                val options = ActivityOptions.makeBasic()
                val bounds = Rect(
                    (dm.widthPixels * 0.14f).toInt(),
                    (dm.heightPixels * 0.18f).toInt(),
                    (dm.widthPixels * 0.92f).toInt(),
                    (dm.heightPixels * 0.72f).toInt()
                )
                options.launchBounds = bounds
                appContext.startActivity(launchIntent, options.toBundle())
            } else {
                appContext.startActivity(launchIntent)
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed launching $resolvedPackage", e)
            runCatching { appContext.startActivity(launchIntent) }.isSuccess
        }
    }

    companion object {
        private val KNOWN_APP_PACKAGES = mapOf(
            "ibis" to "jp.ne.ibis.ibispaintx.app",
            "youtube" to "com.google.android.youtube",
            "whatsapp" to "com.whatsapp",
            "telegram" to "org.telegram.messenger",
            "instagram" to "com.instagram.android",
            "google keep" to "com.google.android.keep",
            "keep" to "com.google.android.keep",
            "samsung notes" to "com.samsung.android.app.notes",
            "notlar" to "com.google.android.keep"
        )
    }
}
