package com.example.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.model.GesturePathMath
import com.example.model.NormalizedPoint
import java.util.ArrayDeque
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

private const val TAG = "JarvisAccessibility"

data class CapturedScreenText(
    val sourcePackage: String,
    val text: String,
)

data class DirectMessageReport(
    val success: Boolean,
    val summary: String,
)

data class ScheduledMessageReport(
    val success: Boolean,
    val sentCount: Int,
    val totalCount: Int,
    val summary: String,
)

class JarvisAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isServiceConnected.value = true
        Log.d(TAG, "JarvisAccessibilityService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val packageName = event?.packageName?.toString()?.trim().orEmpty()
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && packageName.isNotBlank()) {
            _currentForegroundPackage.value = packageName
        }
    }

    override fun onInterrupt() {
        Log.w(TAG, "JarvisAccessibilityService interrupted")
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        _isServiceConnected.value = false
        super.onDestroy()
    }

    suspend fun extractVisibleScreenText(): CapturedScreenText = withContext(Dispatchers.Main) {
        val root = rootInActiveWindow
        CapturedScreenText(
            sourcePackage = root?.packageName?.toString().orEmpty(),
            text = dumpUiTree(maxNodes = 180),
        )
    }

    suspend fun captureScreenBitmap(): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return suspendCancellableCoroutine { continuation ->
            try {
                takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    mainExecutor,
                    object : TakeScreenshotCallback {
                        override fun onSuccess(screenshot: ScreenshotResult) {
                            val hardwareBuffer = screenshot.hardwareBuffer
                            val bitmap = try {
                                Bitmap.wrapHardwareBuffer(hardwareBuffer, screenshot.colorSpace)
                                    ?.copy(Bitmap.Config.ARGB_8888, false)
                            } catch (e: Exception) {
                                Log.e(TAG, "Failed converting accessibility screenshot", e)
                                null
                            } finally {
                                hardwareBuffer.close()
                            }
                            if (continuation.isActive) continuation.resume(bitmap)
                        }

                        override fun onFailure(errorCode: Int) {
                            Log.w(TAG, "Accessibility screenshot failed: $errorCode")
                            if (continuation.isActive) continuation.resume(null)
                        }
                    },
                )
            } catch (e: Exception) {
                Log.e(TAG, "Accessibility screenshot request failed", e)
                if (continuation.isActive) continuation.resume(null)
            }
        }
    }

    suspend fun dispatchTapAtPercent(xPercent: Float, yPercent: Float): Boolean =
        tapNormalized(xPercent, yPercent)

    suspend fun dispatchTapAtPixel(xPx: Float, yPx: Float): Boolean {
        val (width, height) = getRealScreenSize(this)
        return tapNormalized(xPx / width, yPx / height)
    }

    suspend fun autoPlayFirstResult(targetPackage: String): Boolean = withContext(Dispatchers.Main) {
        delay(1_200L)
        val root = rootInActiveWindow ?: return@withContext false
        val playLabels = listOf("play", "oynat", "dinle", "listen", "çal", "cal", "izle", "watch")
        val playNode = findNodeMatching(root) { node ->
            val label = "${node.text ?: ""} ${node.contentDescription ?: ""}".lowercase(Locale.ROOT)
            playLabels.any(label::contains) && (node.isClickable || node.parent?.isClickable == true)
        }
        if (playNode != null) {
            val clickTarget = if (playNode.isClickable) playNode else playNode.parent
            if (clickTarget?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return@withContext true
        }
        Log.d(TAG, "No accessible play control found for $targetPackage")
        false
    }

    suspend fun executeScheduledMessageAutomation(
        targetPackage: String,
        targetAppName: String,
        recipients: List<String>,
        messageText: String,
    ): ScheduledMessageReport = withContext(Dispatchers.Main) {
        val cleanRecipients = recipients.map(String::trim).filter(String::isNotBlank).distinct()
        if (cleanRecipients.isEmpty() || messageText.isBlank()) {
            return@withContext ScheduledMessageReport(
                success = false,
                sentCount = 0,
                totalCount = cleanRecipients.size,
                summary = "Zamanlı mesaj için alıcı ve mesaj metni gerekli.",
            )
        }

        var sentCount = 0
        val failures = mutableListOf<String>()
        for (recipient in cleanRecipients) {
            val result = sendDirectMessageAutomation(targetPackage, targetAppName, recipient, messageText)
            if (result.success) sentCount++ else failures += "$recipient: ${result.summary}"
        }
        ScheduledMessageReport(
            success = sentCount == cleanRecipients.size,
            sentCount = sentCount,
            totalCount = cleanRecipients.size,
            summary = if (sentCount == cleanRecipients.size) {
                "$targetAppName üzerinden $sentCount alıcıya mesaj gönderildi."
            } else {
                "$targetAppName üzerinden $sentCount/${cleanRecipients.size} alıcıya gönderildi. ${failures.joinToString("; ")}"
            },
        )
    }

    suspend fun sendDirectMessageAutomation(
        targetPackage: String,
        targetAppName: String,
        recipient: String,
        messageText: String,
    ): DirectMessageReport = withContext(Dispatchers.Main) {
        val cleanRecipient = recipient.trim()
        val cleanMessage = messageText.trim()
        if (cleanRecipient.isBlank() || cleanMessage.isBlank()) {
            return@withContext DirectMessageReport(false, "Alıcı adı ve mesaj metni gerekli.")
        }
        val launchIntent = packageManager.getLaunchIntentForPackage(targetPackage)
            ?: return@withContext DirectMessageReport(false, "$targetAppName cihazda bulunamadı.")
        try {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            startActivity(launchIntent)
        } catch (e: Exception) {
            return@withContext DirectMessageReport(false, "$targetAppName açılamadı: ${e.localizedMessage}")
        }
        if (!waitForTargetWindow(targetPackage, 4_800L)) {
            return@withContext DirectMessageReport(false, "$targetAppName ön plana getirilemedi.")
        }

        val (_, screenHeight) = getRealScreenSize(this@JarvisAccessibilityService)
        val normalizedRecipient = normalizeUiText(cleanRecipient)
        var root = rootInActiveWindow ?: return@withContext DirectMessageReport(false, "Uygulama ekranı okunamadı.")
        val chatOpen = findBottomMessageInput(root) != null &&
            hasHeaderMatchingRecipient(root, normalizedRecipient, screenHeight)
        if (!chatOpen) {
            val opened = openRecipientChatViaUi(root, normalizedRecipient, cleanRecipient, screenHeight)
            if (!opened) return@withContext DirectMessageReport(false, "$cleanRecipient sohbeti bulunamadı.")
        }

        root = rootInActiveWindow ?: return@withContext DirectMessageReport(false, "Sohbet ekranı bulunamadı.")
        val input = findMessageInputNode(root, screenHeight)
            ?: return@withContext DirectMessageReport(false, "Mesaj kutusu bulunamadı.")
        if (!setNodeText(input, cleanMessage)) {
            return@withContext DirectMessageReport(false, "Mesaj kutusuna metin yazılamadı.")
        }
        delay(300L)
        root = rootInActiveWindow ?: return@withContext DirectMessageReport(false, "Gönder ekranı kayboldu.")
        if (!clickSendButton(root, input)) {
            return@withContext DirectMessageReport(false, "Gönder düğmesi bulunamadı.")
        }
        DirectMessageReport(true, "$targetAppName üzerinden $cleanRecipient kişisine mesaj gönderildi.")
    }

    private suspend fun waitForTargetWindow(targetPackage: String, timeoutMs: Long): Boolean {
        val startedAt = System.currentTimeMillis()
        while (System.currentTimeMillis() - startedAt < timeoutMs) {
            if (rootInActiveWindow?.packageName?.toString() == targetPackage ||
                _currentForegroundPackage.value == targetPackage
            ) return true
            delay(220L)
        }
        return false
    }

    private fun hasHeaderMatchingRecipient(
        root: AccessibilityNodeInfo,
        recipient: String,
        screenHeight: Int,
    ): Boolean = collectAllNodes(root).any { node ->
        val bounds = Rect().also(node::getBoundsInScreen)
        bounds.top <= screenHeight * 0.22f &&
            normalizeUiText("${node.text ?: ""} ${node.contentDescription ?: ""}").contains(recipient)
    }

    private suspend fun openRecipientChatViaUi(
        root: AccessibilityNodeInfo,
        normalizedRecipient: String,
        recipient: String,
        screenHeight: Int,
    ): Boolean {
        val matchingNode = collectAllNodes(root).firstOrNull { node ->
            val bounds = Rect().also(node::getBoundsInScreen)
            bounds.top >= screenHeight * 0.12f &&
                normalizeUiText("${node.text ?: ""} ${node.contentDescription ?: ""}")
                    .contains(normalizedRecipient)
        }
        if (matchingNode != null && performReliableClick(matchingNode)) return true

        val searchField = findTopSearchEditNode(root, screenHeight)
            ?: return false
        if (!setNodeText(searchField, recipient)) return false
        delay(1_000L)
        val resultsRoot = rootInActiveWindow ?: return false
        val result = collectAllNodes(resultsRoot).firstOrNull { node ->
            val bounds = Rect().also(node::getBoundsInScreen)
            bounds.top >= screenHeight * 0.12f &&
                normalizeUiText("${node.text ?: ""} ${node.contentDescription ?: ""}")
                    .contains(normalizedRecipient)
        } ?: return false
        return performReliableClick(result)
    }

    private fun collectAllNodes(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty() && nodes.size < 340) {
            val node = queue.removeFirst()
            nodes.add(node)
            for (index in 0 until node.childCount) {
                node.getChild(index)?.let(queue::addLast)
            }
        }
        return nodes
    }

    private fun findTopSearchEditNode(root: AccessibilityNodeInfo, screenHeight: Int): AccessibilityNodeInfo? =
        collectAllNodes(root).firstOrNull { node ->
            val bounds = Rect().also(node::getBoundsInScreen)
            val hint = normalizeUiText("${node.hintText ?: ""} ${node.text ?: ""} ${node.contentDescription ?: ""}")
            node.isEditable && bounds.top < screenHeight * 0.42f &&
                (hint.contains("ara") || hint.contains("search") || hint.contains("bul"))
        }

    private fun findBottomMessageInput(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val (_, height) = getRealScreenSize(this)
        return collectAllNodes(root).lastOrNull { node ->
            val bounds = Rect().also(node::getBoundsInScreen)
            node.isEditable && bounds.bottom >= height * 0.5f
        }
    }

    private fun findMessageInputNode(root: AccessibilityNodeInfo, screenHeight: Int): AccessibilityNodeInfo? =
        collectAllNodes(root).lastOrNull { node ->
            val bounds = Rect().also(node::getBoundsInScreen)
            val hint = normalizeUiText("${node.hintText ?: ""} ${node.text ?: ""} ${node.contentDescription ?: ""}")
            node.isEditable && bounds.bottom >= screenHeight * 0.4f &&
                (hint.contains("mesaj") || hint.contains("message") || hint.contains("yaz") || hint.isBlank())
        }

    private fun setNodeText(node: AccessibilityNodeInfo, text: String): Boolean {
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private suspend fun clickSendButton(root: AccessibilityNodeInfo, input: AccessibilityNodeInfo): Boolean {
        val send = collectAllNodes(root).firstOrNull { node ->
            val label = normalizeUiText("${node.text ?: ""} ${node.contentDescription ?: ""}")
            node.isVisibleToUser && !node.isEditable &&
                (label == "gonder" || label == "send" || label.contains("mesaj gonder") || label.contains("send message"))
        } ?: return false
        return performReliableClick(send)
    }

    private suspend fun performReliableClick(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        repeat(4) {
            if (current?.isClickable == true && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            current = current?.parent
        }
        val bounds = Rect().also(node::getBoundsInScreen)
        return !bounds.isEmpty && dispatchTapAtPixel(bounds.centerX().toFloat(), bounds.centerY().toFloat())
    }

    private fun normalizeUiText(text: String): String = text
        .lowercase(Locale.ROOT)
        .replace('ç', 'c')
        .replace('ğ', 'g')
        .replace('ı', 'i')
        .replace('ö', 'o')
        .replace('ş', 's')
        .replace('ü', 'u')
        .trim()

    private fun findNodeMatching(
        node: AccessibilityNodeInfo,
        predicate: (AccessibilityNodeInfo) -> Boolean,
    ): AccessibilityNodeInfo? {
        if (predicate(node)) return node
        for (index in 0 until node.childCount) {
            val child = node.getChild(index) ?: continue
            findNodeMatching(child, predicate)?.let { return it }
        }
        return null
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
        @get:JvmName("getServiceInstance")
        var instance: JarvisAccessibilityService? = null
            private set

        private val _isServiceConnected = MutableStateFlow(false)
        val isServiceConnected: StateFlow<Boolean> = _isServiceConnected.asStateFlow()

        private val _currentForegroundPackage = MutableStateFlow<String?>(null)
        val currentForegroundPackage: StateFlow<String?> = _currentForegroundPackage.asStateFlow()

        fun getInstance(): JarvisAccessibilityService? = instance

        fun getRealScreenSize(context: Context): Pair<Int, Int> {
            val manager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bounds = manager.currentWindowMetrics.bounds
                bounds.width().coerceAtLeast(1) to bounds.height().coerceAtLeast(1)
            } else {
                val metrics = DisplayMetrics()
                @Suppress("DEPRECATION")
                manager.defaultDisplay.getRealMetrics(metrics)
                metrics.widthPixels.coerceAtLeast(1) to metrics.heightPixels.coerceAtLeast(1)
            }
        }

        fun isAccessibilityEnabled(context: Context): Boolean {
            if (_isServiceConnected.value && instance != null) return true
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
