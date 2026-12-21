package com.example

import com.example.model.DrawShapeKind
import com.example.model.GesturePathMath
import com.example.model.NormalizedPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GesturePathMathTest {
    @Test
    fun normToPx_clampsAndScalesAccurately() {
        val (x, y) = GesturePathMath.normToPx(500f, 250f, 1080, 2400)
        assertEquals(540f, x, 0.01f)
        assertEquals(600f, y, 0.01f)

        val (clampedX, clampedY) = GesturePathMath.normToPx(1500f, -20f, 1000, 2000)
        assertEquals(1000f, clampedX, 0.01f)
        assertEquals(0f, clampedY, 0.01f)
    }

    @Test
    fun generateCircleShape_closesLoopInsideBounds() {
        val pts = GesturePathMath.generateShapeNormPoints(
            shape = DrawShapeKind.CIRCLE,
            centerX = 500f,
            centerY = 500f,
            radius = 180f,
            circleSegments = 36
        )
        assertEquals(37, pts.size)
        assertEquals(pts.first().x, pts.last().x, 1.0f)
        assertEquals(pts.first().y, pts.last().y, 1.0f)
        assertTrue(pts.all { it.x in 0f..1000f && it.y in 0f..1000f })
    }

    @Test
    fun computeFrameDifference_detectsStaticVsChangedFrames() {
        val prev = IntArray(16) { 100 }
        val same = IntArray(16) { 101 }
        val changed = IntArray(16) { 180 }

        assertTrue(GesturePathMath.computeFrameDifference(prev, same) < 5f)
        assertTrue(GesturePathMath.computeFrameDifference(prev, changed) > 50f)
        assertEquals(255f, GesturePathMath.computeFrameDifference(null, same), 0.01f)
    }

    @Test
    fun sensitiveFieldGuard_blocksPasswordAndOtpLabels() {
        assertTrue(GesturePathMath.isSensitiveFieldLabel("Lütfen şifre giriniz"))
        assertTrue(GesturePathMath.isSensitiveFieldLabel("Bank OTP code"))
        assertFalse(GesturePathMath.isSensitiveFieldLabel("Not başlığı"))
    }

    @Test
    fun interpolateLine_returnsEndpointsAndMidpoint() {
        val line = GesturePathMath.interpolateLine(
            NormalizedPoint(100f, 100f),
            NormalizedPoint(900f, 500f),
            segments = 4
        )
        assertEquals(5, line.size)
        assertEquals(500f, line[2].x, 0.01f)
        assertEquals(300f, line[2].y, 0.01f)
    }
}
