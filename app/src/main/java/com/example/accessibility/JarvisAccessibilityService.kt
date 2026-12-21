package com.example.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.model.GesturePathMath
import com.example.model.NormalizedPoint
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

private const val TAG = "JarvisAccessibility"

class JarvisAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.d(TAG, "JarvisAccessibilityService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Screen analysis is driven on-demand by MediaProjection + dumpUiTree()
    }

    override fun onInterrupt() {
        Log.w(TAG, "JarvisAccessibilityService interrupted")
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }

    fun getScreenSizePx(): Pair<Int, Int> {
        val dm = resources.displayMetrics
        return dm.widthPixels to dm.heightPixels
    }

    suspend fun tapNormalized(normX: Float, normY: Float): Boolean {
        val (w, h) = getScreenSizePx()
        val (px, py) = GesturePathMath.normToPx(normX, normY, w, h)
        val path = Path().apply { moveTo(px, py) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 65L))
            .build()
        return dispatchGestureAwait(gesture)
    }

    suspend fun doubleTapNormalized(normX: Float, normY: Float): Boolean {
        val first = tapNormalized(normX, normY)
        if (!first) return false
        kotlinx.coroutines.delay(90L)
        return tapNormalized(normX, normY)
    }

    suspend fun swipeNormalized(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long = 380L
    ): Boolean {
        val points = GesturePathMath.interpolateLine(
            NormalizedPoint(startX, startY),
            NormalizedPoint(endX, endY),
            segments = 14
        )
        return drawStrokeNormalized(points, durationMs)
    }

    suspend fun drawStrokeNormalized(
        points: List<NormalizedPoint>,
        durationMs: Long = 900L
    ): Boolean {
        if (points.size < 2) return false
        val (w, h) = getScreenSizePx()
        val path = Path()
        val (sx, sy) = GesturePathMath.normToPx(points.first().x, points.first().y, w, h)
        path.moveTo(sx, sy)
        for (i in 1 until points.size) {
            val (px, py) = GesturePathMath.normToPx(points[i].x, points[i].y, w, h)
            path.lineTo(px, py)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(
                GestureDescription.StrokeDescription(
                    path,
                    0L,
                    durationMs.coerceIn(120L, 4500L)
                )
            )
            .build()
        return dispatchGestureAwait(gesture)
    }

    fun typeTextIntoFocusedOrBestField(
        text: String,
        targetHintX: Float? = null,
        targetHintY: Float? = null
    ): Boolean {
        val root = rootInActiveWindow ?: return false
        val target = findEditableNode(root, targetHintX, targetHintY) ?: return false

        val label = "${target.text ?: ""} ${target.contentDescription ?: ""} ${target.hintText ?: ""}"
        if (target.isPassword || GesturePathMath.isSensitiveFieldLabel(label)) {
            Log.w(TAG, "Blocked typing into sensitive field: $label")
            return false
        }

        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        if (target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            return true
        }

        // Clipboard paste fallback for custom editors that ignore ACTION_SET_TEXT
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("JARVIS", text))
        return target.performAction(AccessibilityNodeInfo.ACTION_PASTE)
    }

    fun pressBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)
    fun pressHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)

    fun dumpUiTree(maxNodes: Int = 45): String {
        val root = rootInActiveWindow ?: return ""
        val (w, h) = getScreenSizePx()
        val lines = mutableListOf<String>()
        val pkg = root.packageName?.toString().orEmpty()
        if (pkg.isNotBlank()) {
            lines.add("aktif_paket=$pkg")
        }
        collectNodes(root, w, h, lines, maxNodes)
        return lines.joinToString("\n")
    }

    private fun collectNodes(
        node: AccessibilityNodeInfo?,
        screenW: Int,
        screenH: Int,
        out: MutableList<String>,
        maxNodes: Int
    ) {
        if (node == null || out.size >= maxNodes) return
        val rect = Rect()
        node.getBoundsInScreen(rect)
        val label = (node.text ?: node.contentDescription ?: node.hintText)?.toString()?.trim().orEmpty()
        val interesting = label.isNotBlank() || node.isClickable || node.isEditable
        if (interesting && rect.width() > 8 && rect.height() > 8 && !node.isPassword) {
            val center = GesturePathMath.pxToNorm(
                rect.exactCenterX(),
                rect.exactCenterY(),
                screenW,
                screenH
            )
            val role = node.className?.toString()?.substringAfterLast('.') ?: "View"
            val flags = buildList {
                if (node.isClickable) add("tık")
                if (node.isEditable) add("yaz")
            }.joinToString(",")
            val shortLabel = label.replace('\n', ' ').take(42)
            out.add("[$role](${center.x.toInt()},${center.y.toInt()}) ${if (flags.isNotEmpty()) "{$flags} " else ""}\"$shortLabel\"")
        }
        for (i in 0 until node.childCount) {
            if (out.size >= maxNodes) break
            collectNodes(node.getChild(i), screenW, screenH, out, maxNodes)
        }
    }

    private fun findEditableNode(
        root: AccessibilityNodeInfo,
        hintX: Float?,
        hintY: Float?
    ): AccessibilityNodeInfo? {
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null && focused.isEditable && !focused.isPassword) {
            return focused
        }
        val editables = mutableListOf<AccessibilityNodeInfo>()
        collectEditables(root, editables)
        if (editables.isEmpty()) return null
        if (hintX == null || hintY == null) return editables.first()

        val (w, h) = getScreenSizePx()
        val (targetPx, targetPy) = GesturePathMath.normToPx(hintX, hintY, w, h)
        return editables.minByOrNull { node ->
            val r = Rect()
            node.getBoundsInScreen(r)
            val dx = r.exactCenterX() - targetPx
            val dy = r.exactCenterY() - targetPy
            dx * dx + dy * dy
        }
    }

    private fun collectEditables(node: AccessibilityNodeInfo?, out: MutableList<AccessibilityNodeInfo>) {
        if (node == null) return
        if (node.isEditable && !node.isPassword) {
            out.add(node)
        }
        for (i in 0 until node.childCount) {
            collectEditables(node.getChild(i), out)
        }
    }

    private suspend fun dispatchGestureAwait(gesture: GestureDescription): Boolean {
        return suspendCancellableCoroutine { cont ->
            val dispatched = dispatchGesture(
                gesture,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(false)
                    }
                },
                null
            )
            if (!dispatched && cont.isActive) {
                cont.resume(false)
            }
        }
    }

    companion object {
        @Volatile
        var instance: JarvisAccessibilityService? = null
            private set

        fun isAccessibilityEnabled(context: Context): Boolean {
            val expected = "${context.packageName}/${JarvisAccessibilityService::class.java.canonicalName}"
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabled)
            while (splitter.hasNext()) {
                if (splitter.next().equals(expected, ignoreCase = true)) {
                    return true
                }
            }
            return instance != null
        }

        fun openAccessibilitySettings(context: Context) {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
}
