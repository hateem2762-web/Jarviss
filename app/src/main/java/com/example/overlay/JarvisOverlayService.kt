package com.example.overlay

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.model.CursorActionState
import com.example.model.CursorOverlaySnapshot
import com.example.screen.JarvisScreenCaptureService
import com.example.system.WakeWordManager
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val TAG = "JarvisOverlayService"
private const val CHANNEL_ID = "jarvis_overlay"
private const val NOTIFICATION_ID = 4102

class JarvisOverlayService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager

    private var cursorView: CursorTrailOverlayView? = null
    private var stopPillView: View? = null
    private var floatingNoteView: LinearLayout? = null
    private var floatingNoteBody: TextView? = null

    private var bubbleContainer: LinearLayout? = null
    private var bubbleOrbView: View? = null
    private var bubbleMenuView: LinearLayout? = null
    private var bubbleLayoutParams: WindowManager.LayoutParams? = null
    private var isBubbleMenuExpanded = false

    private var wakeWordManager: WakeWordManager? = null
    private var isMicFgsActive = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        startForegroundCompat(includeMicrophone = false)

        wakeWordManager = WakeWordManager(this) { trailingCommand ->
            handleWakeWordTriggered(trailingCommand)
        }

        serviceScope.launch {
            cursorSnapshot.collect { snapshot ->
                updateCursorView(snapshot)
                updateStopPill(snapshot)
                updateBubbleMenuStopButton(snapshot.isRunningAgent)
            }
        }
        serviceScope.launch {
            floatingNoteText.collect { text ->
                updateFloatingNoteWindow(text)
            }
        }
        serviceScope.launch {
            bubbleVisible.collect { visible ->
                updateFloatingBubble(visible)
            }
        }
        serviceScope.launch {
            wakeWordActive.collect { active ->
                applyWakeWordState(active)
                updateBubbleAppearance(active)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HIDE_ALL -> {
                _bubbleVisible.value = false
                _wakeWordActive.value = false
                wakeWordManager?.stop()
                clearAllViews()
                runCatching { JarvisScreenCaptureService.stop(this) }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_SHOW_FLOATING_NOTE -> {
                val note = intent.getStringExtra(EXTRA_TEXT).orEmpty()
                _floatingNoteText.value = note
            }
            ACTION_CLOSE_FLOATING_NOTE -> {
                _floatingNoteText.value = null
                stopSelfIfIdle()
            }
            ACTION_SHOW_BUBBLE -> {
                _bubbleVisible.value = true
            }
            ACTION_HIDE_BUBBLE -> {
                isBubbleMenuExpanded = false
                _bubbleVisible.value = false
                stopSelfIfIdle()
            }
            ACTION_SET_WAKE_WORD -> {
                val enabled = intent.getBooleanExtra(EXTRA_WAKE_ENABLED, false)
                _wakeWordActive.value = enabled
                if (!enabled) {
                    stopSelfIfIdle()
                }
            }
            ACTION_PAUSE_WAKE_WORD -> {
                wakeWordManager?.pauseForActiveVoiceSession()
            }
            ACTION_RESUME_WAKE_WORD -> {
                if (_wakeWordActive.value) {
                    wakeWordManager?.resumeAfterVoiceSession()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // User swiped the app away from Recents: shut everything down cleanly.
        _bubbleVisible.value = false
        _wakeWordActive.value = false
        _cursorSnapshot.value = CursorOverlaySnapshot()
        _floatingNoteText.value = null
        wakeWordManager?.stop()
        clearAllViews()
        runCatching { JarvisScreenCaptureService.stop(this) }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    private fun stopSelfIfIdle() {
        val snap = _cursorSnapshot.value
        val hasWork = _bubbleVisible.value ||
            _wakeWordActive.value ||
            _floatingNoteText.value != null ||
            snap.isVisible ||
            snap.isRunningAgent
        if (!hasWork) {
            wakeWordManager?.stop()
            clearAllViews()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun hasMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun startForegroundCompat(includeMicrophone: Boolean) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "JARVIS Yüzen Baloncuk ve Sesli Uyandırma",
            NotificationManager.IMPORTANCE_LOW
        )
        manager.createNotificationChannel(channel)

        val subtitle = if (includeMicrophone) {
            "Yüzen baloncuk etkin · \"Jarvis\" uyandırma kelimesi dinleniyor."
        } else {
            "Yüzen baloncuk ve ekran katmanı hazır."
        }
        val stopIntent = Intent(this, JarvisOverlayService::class.java).apply {
            action = ACTION_HIDE_ALL
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            901,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("JARVIS Hazır")
            .setContentText(subtitle)
            .setOngoing(true)
            .addAction(0, "Kapat", stopPendingIntent)
            .build()

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val type = if (includeMicrophone && hasMicPermission()) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                } else {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                }
                startForeground(NOTIFICATION_ID, notification, type)
                isMicFgsActive = includeMicrophone && hasMicPermission()
            } else {
                startForeground(NOTIFICATION_ID, notification)
                isMicFgsActive = includeMicrophone && hasMicPermission()
            }
        }.onFailure { err ->
            Log.e(TAG, "startForeground failed (mic=$includeMicrophone)", err)
            if (includeMicrophone && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                runCatching {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                    )
                    isMicFgsActive = false
                }
            }
        }
    }

    private fun applyWakeWordState(shouldListen: Boolean) {
        if (shouldListen && hasMicPermission()) {
            if (!isMicFgsActive) {
                startForegroundCompat(includeMicrophone = true)
            }
            wakeWordManager?.start()
        } else {
            wakeWordManager?.stop()
            if (isMicFgsActive) {
                startForegroundCompat(includeMicrophone = false)
            }
        }
    }

    private fun handleWakeWordTriggered(trailingCommand: String?) {
        Log.d(TAG, "Wake word detected! trailingCommand=${trailingCommand.orEmpty()}")
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_WAKE_TRIGGERED, true)
            if (!trailingCommand.isNullOrBlank()) {
                putExtra(EXTRA_TRAILING_COMMAND, trailingCommand)
            } else {
                putExtra(EXTRA_START_VOICE, true)
            }
        }
        runCatching { startActivity(launchIntent) }
            .onFailure { Log.e(TAG, "Failed launching MainActivity from wake word", it) }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    @SuppressLint("ClickableViewAccessibility")
    private fun updateFloatingBubble(visible: Boolean) {
        if (!Settings.canDrawOverlays(this)) return
        if (!visible) {
            isBubbleMenuExpanded = false
            bubbleContainer?.let { runCatching { windowManager.removeView(it) } }
            bubbleContainer = null
            bubbleOrbView = null
            bubbleMenuView = null
            bubbleLayoutParams = null
            return
        }
        if (bubbleContainer != null) return

        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = screenW - dp(72)
            y = (screenH * 0.42f).toInt()
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }

        // Expandable quick control card
        val menu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                setColor(Color.parseColor("#F00C1018"))
                setStroke(dp(1), Color.parseColor("#6638BDF8"))
            }
        }
        menu.addView(buildMenuButton("Uygulamayı Aç", "#E0F2FE", "#1E293B") {
            isBubbleMenuExpanded = false
            menu.visibility = View.GONE
            launchMainAction()
        })
        menu.addView(buildMenuButton("Canlı Ekran", "#38BDF8", "#0F2638") {
            isBubbleMenuExpanded = false
            menu.visibility = View.GONE
            launchMainAction(openLiveScreen = true)
        })
        menu.addView(buildMenuButton("Sesli Komut", "#34D399", "#0D2B24") {
            isBubbleMenuExpanded = false
            menu.visibility = View.GONE
            launchMainAction(startVoice = true)
        })
        val stopBtn = buildMenuButton("Ajanı Durdur", "#FDA4AF", "#33161E") {
            isBubbleMenuExpanded = false
            menu.visibility = View.GONE
            onStopRequested?.invoke()
        }.apply {
            tag = "bubble_stop_btn"
            visibility = if (_cursorSnapshot.value.isRunningAgent) View.VISIBLE else View.GONE
        }
        menu.addView(stopBtn)
        menu.addView(buildMenuButton("Baloncuğu Kapat", "#94A3B8", "#18202C") {
            isBubbleMenuExpanded = false
            _bubbleVisible.value = false
            stopSelfIfIdle()
        })
        menu.addView(buildMenuButton("Tamamen Kapat", "#FDA4AF", "#33161E") {
            isBubbleMenuExpanded = false
            _bubbleVisible.value = false
            _wakeWordActive.value = false
            _cursorSnapshot.value = CursorOverlaySnapshot()
            _floatingNoteText.value = null
            wakeWordManager?.stop()
            clearAllViews()
            runCatching { JarvisScreenCaptureService.stop(this) }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        })

        // Draggable 56dp glowing orb button
        val orbSize = dp(56)
        val orbFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(orbSize, orbSize).apply {
                topMargin = dp(8)
            }
            background = createBubbleBackground(_wakeWordActive.value)
            elevation = dp(8).toFloat()
        }
        val innerDot = TextView(this).apply {
            text = "J"
            setTextColor(Color.parseColor("#E0F2FE"))
            textSize = 18f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        orbFrame.addView(innerDot, FrameLayout.LayoutParams(orbSize, orbSize, Gravity.CENTER))

        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var dragged = false

        orbFrame.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = lp.x
                    startY = lp.y
                    downRawX = ev.rawX
                    downRawY = ev.rawY
                    dragged = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (ev.rawX - downRawX).toInt()
                    val dy = (ev.rawY - downRawY).toInt()
                    if (abs(dx) > dp(6) || abs(dy) > dp(6)) {
                        dragged = true
                    }
                    lp.x = (startX + dx).coerceIn(0, (screenW - orbSize).coerceAtLeast(0))
                    lp.y = (startY + dy).coerceIn(dp(24), (screenH - orbSize - dp(24)).coerceAtLeast(dp(24)))
                    runCatching { windowManager.updateViewLayout(root, lp) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragged) {
                        isBubbleMenuExpanded = !isBubbleMenuExpanded
                        menu.visibility = if (isBubbleMenuExpanded) View.VISIBLE else View.GONE
                    } else {
                        // Snap smoothly to left or right edge
                        val snapRight = (lp.x + orbSize / 2) >= screenW / 2
                        root.gravity = if (snapRight) Gravity.END else Gravity.START
                        lp.x = if (snapRight) (screenW - root.width.coerceAtLeast(orbSize) - dp(8)) else dp(8)
                        runCatching { windowManager.updateViewLayout(root, lp) }
                    }
                    true
                }
                else -> false
            }
        }

        root.addView(menu)
        root.addView(orbFrame)

        runCatching { windowManager.addView(root, lp) }
            .onFailure { Log.e(TAG, "Failed adding floating bubble", it) }
        bubbleContainer = root
        bubbleOrbView = orbFrame
        bubbleMenuView = menu
        bubbleLayoutParams = lp
    }

    private fun createBubbleBackground(listening: Boolean): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#EE0B1220"))
            setStroke(
                dp(2),
                if (listening) Color.parseColor("#34D399") else Color.parseColor("#38BDF8")
            )
        }
    }

    private fun updateBubbleAppearance(listening: Boolean) {
        bubbleOrbView?.background = createBubbleBackground(listening)
    }

    private fun updateBubbleMenuStopButton(isRunning: Boolean) {
        bubbleMenuView?.findViewWithTag<View>("bubble_stop_btn")?.visibility =
            if (isRunning) View.VISIBLE else View.GONE
    }

    private fun buildMenuButton(
        label: String,
        textColorHex: String,
        bgColorHex: String,
        onClick: () -> Unit
    ): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(Color.parseColor(textColorHex))
            textSize = 13f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            gravity = Gravity.CENTER
            minHeight = dp(44)
            setPadding(dp(18), dp(10), dp(18), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor(bgColorHex))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(6)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun launchMainAction(openLiveScreen: Boolean = false, startVoice: Boolean = false) {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (openLiveScreen) putExtra(EXTRA_OPEN_LIVE_SCREEN, true)
            if (startVoice) putExtra(EXTRA_START_VOICE, true)
        }
        runCatching { startActivity(intent) }
            .onFailure { Log.e(TAG, "Failed launching MainActivity from bubble", it) }
    }

    private fun updateCursorView(snapshot: CursorOverlaySnapshot) {
        if (!Settings.canDrawOverlays(this)) return
        if (!snapshot.isVisible) {
            cursorView?.let { runCatching { windowManager.removeView(it) } }
            cursorView = null
            return
        }
        val view = cursorView ?: CursorTrailOverlayView(this).also { created ->
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            )
            runCatching { windowManager.addView(created, lp) }
                .onFailure { Log.e(TAG, "Failed adding cursor overlay", it) }
            cursorView = created
        }
        view.updateSnapshot(snapshot)
    }

    private fun updateStopPill(snapshot: CursorOverlaySnapshot) {
        if (!Settings.canDrawOverlays(this)) return
        if (!snapshot.isRunningAgent) {
            stopPillView?.let { runCatching { windowManager.removeView(it) } }
            stopPillView = null
            return
        }
        val existing = stopPillView
        if (existing != null) {
            val labelTv = existing.findViewWithTag<TextView>("step_label")
            labelTv?.text = buildString {
                if (snapshot.totalSteps > 0) {
                    append("${(snapshot.stepIndex + 1).coerceAtMost(snapshot.totalSteps)}/${snapshot.totalSteps} · ")
                }
                append(snapshot.label.ifBlank { "JARVIS çalışıyor…" })
            }
            return
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(28, 16, 18, 16)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 48f
                setColor(Color.parseColor("#E6090B0F"))
                setStroke(3, Color.parseColor("#38BDF8"))
            }
        }
        val labelTv = TextView(this).apply {
            tag = "step_label"
            setTextColor(Color.WHITE)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            text = snapshot.label.ifBlank { "JARVIS çalışıyor…" }
            maxLines = 1
        }
        val stopBtn = Button(this).apply {
            text = "Durdur"
            textSize = 11f
            setTextColor(Color.parseColor("#FDA4AF"))
            background = GradientDrawable().apply {
                cornerRadius = 28f
                setColor(Color.parseColor("#33FB7185"))
                setStroke(2, Color.parseColor("#FB7185"))
            }
            setPadding(24, 8, 24, 8)
            setOnClickListener {
                onStopRequested?.invoke()
            }
        }
        container.addView(labelTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = 18
        })
        container.addView(stopBtn)

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 110
        }
        runCatching { windowManager.addView(container, lp) }
        stopPillView = container
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun updateFloatingNoteWindow(contentText: String?) {
        if (!Settings.canDrawOverlays(this)) return
        if (contentText == null) {
            floatingNoteView?.let { runCatching { windowManager.removeView(it) } }
            floatingNoteView = null
            floatingNoteBody = null
            return
        }
        if (floatingNoteView != null) {
            floatingNoteBody?.text = contentText
            return
        }

        val lp = WindowManager.LayoutParams(
            (resources.displayMetrics.widthPixels * 0.72f).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 28
            y = 260
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 22, 28, 24)
            background = GradientDrawable().apply {
                cornerRadius = 36f
                setColor(Color.parseColor("#F0101319"))
                setStroke(3, Color.parseColor("#22D3EE"))
            }
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleTv = TextView(this).apply {
            text = "JARVIS // KAYAN NOT"
            setTextColor(Color.parseColor("#38BDF8"))
            textSize = 11f
            typeface = Typeface.MONOSPACE
        }
        val closeTv = TextView(this).apply {
            text = "  ✕  "
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 14f
            setOnClickListener { _floatingNoteText.value = null }
        }
        header.addView(titleTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(closeTv)

        val bodyTv = TextView(this).apply {
            text = contentText
            setTextColor(Color.parseColor("#F1F5F9"))
            textSize = 14f
            setPadding(0, 14, 0, 4)
        }
        card.addView(header)
        card.addView(bodyTv)

        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        header.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = lp.x
                    startY = lp.y
                    touchX = ev.rawX
                    touchY = ev.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = startX - (ev.rawX - touchX).toInt()
                    lp.y = startY + (ev.rawY - touchY).toInt()
                    runCatching { windowManager.updateViewLayout(card, lp) }
                    true
                }
                else -> false
            }
        }

        runCatching { windowManager.addView(card, lp) }
        floatingNoteView = card
        floatingNoteBody = bodyTv
    }

    private fun clearAllViews() {
        cursorView?.let { runCatching { windowManager.removeView(it) } }
        stopPillView?.let { runCatching { windowManager.removeView(it) } }
        floatingNoteView?.let { runCatching { windowManager.removeView(it) } }
        bubbleContainer?.let { runCatching { windowManager.removeView(it) } }
        cursorView = null
        stopPillView = null
        floatingNoteView = null
        floatingNoteBody = null
        bubbleContainer = null
        bubbleOrbView = null
        bubbleMenuView = null
        bubbleLayoutParams = null
    }

    override fun onDestroy() {
        wakeWordManager?.stop()
        wakeWordManager = null
        clearAllViews()
        serviceScope.cancel()
        super.onDestroy()
    }

    private class CursorTrailOverlayView(context: Context) : View(context) {
        private var snapshot = CursorOverlaySnapshot()

        private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#38BDF8")
            strokeWidth = 10f
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#22D3EE")
            strokeWidth = 5f
            style = Paint.Style.STROKE
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#4438BDF8")
            style = Paint.Style.FILL
        }
        private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E6090B0F")
            style = Paint.Style.FILL
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#38BDF8")
            textSize = 26f
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.CENTER
        }

        fun updateSnapshot(next: CursorOverlaySnapshot) {
            snapshot = next
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val s = snapshot
            if (!s.isVisible) return

            if (s.trailPointsPx.size >= 2) {
                val path = Path()
                path.moveTo(s.trailPointsPx.first().first, s.trailPointsPx.first().second)
                for (i in 1 until s.trailPointsPx.size) {
                    path.lineTo(s.trailPointsPx[i].first, s.trailPointsPx[i].second)
                }
                canvas.drawPath(path, trailPaint)
            }

            val cx = s.xPx
            val cy = s.yPx
            val isTap = s.actionState == CursorActionState.TAPPING
            val radius = if (isTap) 42f else 30f
            ringPaint.color = when (s.actionState) {
                CursorActionState.DRAWING -> Color.parseColor("#FBBF24")
                CursorActionState.TYPING -> Color.parseColor("#34D399")
                CursorActionState.TAPPING -> Color.parseColor("#22D3EE")
                else -> Color.parseColor("#38BDF8")
            }
            if (isTap) {
                canvas.drawCircle(cx, cy, 68f, fillPaint)
            }
            canvas.drawCircle(cx, cy, radius, fillPaint)
            canvas.drawCircle(cx, cy, radius, ringPaint)
            canvas.drawCircle(cx, cy, 8f, ringPaint)

            val badge = s.actionState.badgeTr
            val badgeY = cy + radius + 42f
            canvas.drawRoundRect(cx - 88f, badgeY - 28f, cx + 88f, badgeY + 14f, 16f, 16f, badgeBgPaint)
            canvas.drawText(badge, cx, badgeY + 2f, textPaint)
        }
    }

    companion object {
        const val ACTION_START = "com.example.overlay.ACTION_START"
        const val ACTION_HIDE_ALL = "com.example.overlay.ACTION_HIDE_ALL"
        const val ACTION_SHOW_FLOATING_NOTE = "com.example.overlay.ACTION_SHOW_FLOATING_NOTE"
        const val ACTION_CLOSE_FLOATING_NOTE = "com.example.overlay.ACTION_CLOSE_FLOATING_NOTE"
        const val ACTION_SHOW_BUBBLE = "com.example.overlay.ACTION_SHOW_BUBBLE"
        const val ACTION_HIDE_BUBBLE = "com.example.overlay.ACTION_HIDE_BUBBLE"
        const val ACTION_SET_WAKE_WORD = "com.example.overlay.ACTION_SET_WAKE_WORD"
        const val ACTION_PAUSE_WAKE_WORD = "com.example.overlay.ACTION_PAUSE_WAKE_WORD"
        const val ACTION_RESUME_WAKE_WORD = "com.example.overlay.ACTION_RESUME_WAKE_WORD"

        const val EXTRA_TEXT = "extra_text"
        const val EXTRA_WAKE_ENABLED = "extra_wake_enabled"
        const val EXTRA_WAKE_TRIGGERED = "extra_wake_triggered"
        const val EXTRA_TRAILING_COMMAND = "extra_trailing_command"
        const val EXTRA_OPEN_LIVE_SCREEN = "extra_open_live_screen"
        const val EXTRA_START_VOICE = "extra_start_voice"

        var onStopRequested: (() -> Unit)? = null

        private val _cursorSnapshot = MutableStateFlow(CursorOverlaySnapshot())
        val cursorSnapshot: StateFlow<CursorOverlaySnapshot> = _cursorSnapshot.asStateFlow()

        private val _floatingNoteText = MutableStateFlow<String?>(null)
        val floatingNoteText: StateFlow<String?> = _floatingNoteText.asStateFlow()

        private val _bubbleVisible = MutableStateFlow(false)
        val bubbleVisible: StateFlow<Boolean> = _bubbleVisible.asStateFlow()

        private val _wakeWordActive = MutableStateFlow(false)
        val wakeWordActive: StateFlow<Boolean> = _wakeWordActive.asStateFlow()

        fun ensureRunning(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, JarvisOverlayService::class.java).apply { action = ACTION_START }
            runCatching { context.startForegroundService(intent) }
        }

        fun showOverlay(context: Context) {
            showBubble(context)
        }

        fun startCrosshair(context: Context) {
            // Legacy entry point from quick tile; open floating bubble cleanly
            showBubble(context)
        }

        fun showBubble(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            _bubbleVisible.value = true
            val intent = Intent(context, JarvisOverlayService::class.java).apply {
                action = ACTION_SHOW_BUBBLE
            }
            runCatching { context.startForegroundService(intent) }
        }

        fun hideBubble(context: Context) {
            _bubbleVisible.value = false
            val intent = Intent(context, JarvisOverlayService::class.java).apply {
                action = ACTION_HIDE_BUBBLE
            }
            runCatching { context.startService(intent) }
        }

        fun setWakeWordEnabled(context: Context, enabled: Boolean) {
            _wakeWordActive.value = enabled
            if (enabled) {
                val hasMic = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (!hasMic) return
                val intent = Intent(context, JarvisOverlayService::class.java).apply {
                    action = ACTION_SET_WAKE_WORD
                    putExtra(EXTRA_WAKE_ENABLED, true)
                }
                runCatching { context.startForegroundService(intent) }
            } else {
                val intent = Intent(context, JarvisOverlayService::class.java).apply {
                    action = ACTION_SET_WAKE_WORD
                    putExtra(EXTRA_WAKE_ENABLED, false)
                }
                runCatching { context.startService(intent) }
            }
        }

        fun pauseWakeWord(context: Context) {
            if (!_wakeWordActive.value) return
            val intent = Intent(context, JarvisOverlayService::class.java).apply {
                action = ACTION_PAUSE_WAKE_WORD
            }
            runCatching { context.startService(intent) }
        }

        fun resumeWakeWord(context: Context) {
            if (!_wakeWordActive.value) return
            val intent = Intent(context, JarvisOverlayService::class.java).apply {
                action = ACTION_RESUME_WAKE_WORD
            }
            runCatching { context.startService(intent) }
        }

        fun syncMode(context: Context) = ensureRunning(context)

        fun updateCursor(snapshot: CursorOverlaySnapshot) {
            _cursorSnapshot.value = snapshot
        }

        fun hideCursor() {
            _cursorSnapshot.value = CursorOverlaySnapshot(isVisible = false, isRunningAgent = false)
        }

        fun showFloatingNote(context: Context, text: String) {
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, JarvisOverlayService::class.java).apply {
                action = ACTION_SHOW_FLOATING_NOTE
                putExtra(EXTRA_TEXT, text)
            }
            runCatching { context.startForegroundService(intent) }
        }

        fun closeFloatingNote() {
            _floatingNoteText.value = null
        }

        fun stopAll(context: Context) {
            _cursorSnapshot.value = CursorOverlaySnapshot()
            _floatingNoteText.value = null
            _bubbleVisible.value = false
            _wakeWordActive.value = false
            runCatching { JarvisScreenCaptureService.stop(context) }
            runCatching {
                context.startService(
                    Intent(context, JarvisOverlayService::class.java).apply { action = ACTION_HIDE_ALL }
                )
            }
        }
    }
}
