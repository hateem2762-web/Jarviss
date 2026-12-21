package com.example.overlay

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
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
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.example.R
import com.example.model.CursorActionState
import com.example.model.CursorOverlaySnapshot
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

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        startForegroundCompat()

        serviceScope.launch {
            cursorSnapshot.collect { snapshot ->
                updateCursorView(snapshot)
                updateStopPill(snapshot)
            }
        }
        serviceScope.launch {
            floatingNoteText.collect { text ->
                updateFloatingNoteWindow(text)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HIDE_ALL -> {
                clearAllViews()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_SHOW_FLOATING_NOTE -> {
                val note = intent.getStringExtra(EXTRA_TEXT).orEmpty()
                _floatingNoteText.value = note
            }
            ACTION_CLOSE_FLOATING_NOTE -> {
                _floatingNoteText.value = null
            }
        }
        return START_STICKY
    }

    private fun startForegroundCompat() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "JARVIS Görünür İmleç ve Kayan Pencere",
            NotificationManager.IMPORTANCE_LOW
        )
        manager.createNotificationChannel(channel)
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("JARVIS Ekran Katmanı Hazır")
            .setContentText("Görünür imleç ve kayan pencere etkin.")
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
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
        cursorView = null
        stopPillView = null
        floatingNoteView = null
        floatingNoteBody = null
    }

    override fun onDestroy() {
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
        const val EXTRA_TEXT = "extra_text"

        var onStopRequested: (() -> Unit)? = null

        private val _cursorSnapshot = MutableStateFlow(CursorOverlaySnapshot())
        val cursorSnapshot: StateFlow<CursorOverlaySnapshot> = _cursorSnapshot.asStateFlow()

        private val _floatingNoteText = MutableStateFlow<String?>(null)
        val floatingNoteText: StateFlow<String?> = _floatingNoteText.asStateFlow()

        fun ensureRunning(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, JarvisOverlayService::class.java).apply { action = ACTION_START }
            context.startForegroundService(intent)
        }

        fun showOverlay(context: Context) = ensureRunning(context)

        fun startCrosshair(context: Context) = ensureRunning(context)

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
            context.startForegroundService(intent)
        }

        fun closeFloatingNote() {
            _floatingNoteText.value = null
        }

        fun stopAll(context: Context) {
            _cursorSnapshot.value = CursorOverlaySnapshot()
            _floatingNoteText.value = null
            context.startService(
                Intent(context, JarvisOverlayService::class.java).apply { action = ACTION_HIDE_ALL }
            )
        }
    }
}
