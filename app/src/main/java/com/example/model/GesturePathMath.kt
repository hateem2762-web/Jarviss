package com.example.model

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

object GesturePathMath {
    const val MAX_NORM = 1000f
    const val MAX_AGENT_STEPS = 15

    fun clampNorm(value: Float): Float = min(MAX_NORM, max(0f, value))

    fun normToPx(
        normX: Float,
        normY: Float,
        widthPx: Int,
        heightPx: Int
    ): Pair<Float, Float> {
        val safeW = max(1, widthPx).toFloat()
        val safeH = max(1, heightPx).toFloat()
        val px = (clampNorm(normX) / MAX_NORM) * safeW
        val py = (clampNorm(normY) / MAX_NORM) * safeH
        return px to py
    }

    fun pxToNorm(
        px: Float,
        py: Float,
        widthPx: Int,
        heightPx: Int
    ): NormalizedPoint {
        val safeW = max(1, widthPx).toFloat()
        val safeH = max(1, heightPx).toFloat()
        return NormalizedPoint(
            x = clampNorm((px / safeW) * MAX_NORM),
            y = clampNorm((py / safeH) * MAX_NORM)
        )
    }

    fun generateShapeNormPoints(
        shape: DrawShapeKind,
        centerX: Float,
        centerY: Float,
        radius: Float = 140f,
        endX: Float? = null,
        endY: Float? = null,
        circleSegments: Int = 36
    ): List<NormalizedPoint> {
        val cx = clampNorm(centerX)
        val cy = clampNorm(centerY)
        val r = radius.coerceIn(24f, 420f)

        return when (shape) {
            DrawShapeKind.CIRCLE -> {
                val segs = circleSegments.coerceIn(16, 72)
                (0..segs).map { idx ->
                    val angle = (2.0 * PI * idx) / segs
                    NormalizedPoint(
                        x = clampNorm(cx + (cos(angle) * r).toFloat()),
                        y = clampNorm(cy + (sin(angle) * r).toFloat())
                    )
                }
            }

            DrawShapeKind.RECT -> {
                val x1 = clampNorm(cx - r)
                val y1 = clampNorm(cy - r)
                val x2 = clampNorm(endX ?: (cx + r))
                val y2 = clampNorm(endY ?: (cy + r))
                listOf(
                    NormalizedPoint(x1, y1),
                    NormalizedPoint(x2, y1),
                    NormalizedPoint(x2, y2),
                    NormalizedPoint(x1, y2),
                    NormalizedPoint(x1, y1)
                )
            }

            DrawShapeKind.LINE -> {
                val tx = clampNorm(endX ?: (cx + r))
                val ty = clampNorm(endY ?: cy)
                interpolateLine(NormalizedPoint(cx, cy), NormalizedPoint(tx, ty), 12)
            }

            DrawShapeKind.ARROW -> {
                val tx = clampNorm(endX ?: (cx + r))
                val ty = clampNorm(endY ?: cy)
                val headLen = (r * 0.35f).coerceIn(28f, 90f)
                val angle = atan2((ty - cy).toDouble(), (tx - cx).toDouble())
                val wing1 = NormalizedPoint(
                    x = clampNorm(tx - (cos(angle - 0.52) * headLen).toFloat()),
                    y = clampNorm(ty - (sin(angle - 0.52) * headLen).toFloat())
                )
                val wing2 = NormalizedPoint(
                    x = clampNorm(tx - (cos(angle + 0.52) * headLen).toFloat()),
                    y = clampNorm(ty - (sin(angle + 0.52) * headLen).toFloat())
                )
                interpolateLine(NormalizedPoint(cx, cy), NormalizedPoint(tx, ty), 10) +
                    listOf(wing1, NormalizedPoint(tx, ty), wing2)
            }
        }
    }

    fun interpolateLine(
        start: NormalizedPoint,
        end: NormalizedPoint,
        segments: Int = 10
    ): List<NormalizedPoint> {
        val count = max(1, segments)
        return (0..count).map { i ->
            val t = i.toFloat() / count.toFloat()
            NormalizedPoint(
                x = clampNorm(start.x + (end.x - start.x) * t),
                y = clampNorm(start.y + (end.y - start.y) * t)
            )
        }
    }

    /**
     * Computes average luma delta across sampled RGB pixels (0f..255f).
     */
    fun computeFrameDifference(prevSamples: IntArray?, nextSamples: IntArray): Float {
        if (prevSamples == null || prevSamples.size != nextSamples.size || nextSamples.isEmpty()) {
            return 255f
        }
        var total = 0L
        for (i in nextSamples.indices) {
            total += abs(nextSamples[i] - prevSamples[i])
        }
        return total.toFloat() / nextSamples.size.toFloat()
    }

    private val SENSITIVE_KEYWORDS = listOf(
        "şifre", "sifre", "parola", "password", "pin", "cvv", "iban",
        "kart numarası", "kredi kartı", "passcode", "otp", "doğrulama kodu"
    )

    fun isSensitiveFieldLabel(label: String?): Boolean {
        if (label.isNullOrBlank()) return false
        val lower = label.lowercase()
        return SENSITIVE_KEYWORDS.any { it in lower }
    }

    fun capSteps(steps: List<AgentStep>): List<AgentStep> {
        return steps.take(MAX_AGENT_STEPS)
    }
}
