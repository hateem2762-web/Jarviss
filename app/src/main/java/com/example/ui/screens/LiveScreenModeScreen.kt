package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.StopScreenShare
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.CursorActionState
import com.example.model.CursorOverlaySnapshot
import com.example.model.ExecutionMode
import com.example.model.JarvisMood
import com.example.model.JarvisVisualState
import com.example.model.LiveScreenUiState
import com.example.ui.components.ParticleNebulaOrb
import com.example.ui.theme.JarvisBg
import com.example.ui.theme.JarvisCyan
import com.example.ui.theme.JarvisError
import com.example.ui.theme.JarvisPrimary
import com.example.ui.theme.JarvisSecondary
import com.example.ui.theme.JarvisSurface
import com.example.ui.theme.JarvisTertiary

@Composable
fun LiveScreenModeScreen(
    liveState: LiveScreenUiState,
    visualState: JarvisVisualState,
    mood: JarvisMood,
    rmsLevel: Float,
    executionMode: ExecutionMode,
    latestFrame: Bitmap?,
    cursorSnapshot: CursorOverlaySnapshot,
    onSelectExecutionMode: (ExecutionMode) -> Unit,
    onToggleScreenShare: () -> Unit,
    onToggleContinuousCommentary: () -> Unit,
    onToggleMicMute: () -> Unit,
    onAnalyzeNow: () -> Unit,
    onOpenCanvas: () -> Unit,
    onStopAgent: () -> Unit,
    onClose: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(JarvisBg)
    ) {
        // Full-bleed live MediaProjection preview or atmospheric empty state
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 64.dp, bottom = 180.dp, start = 12.dp, end = 12.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(JarvisSurface)
                .border(
                    width = 1.5.dp,
                    color = if (liveState.isAnalyzing || cursorSnapshot.isRunningAgent) {
                        JarvisCyan.copy(alpha = 0.7f)
                    } else {
                        Color.White.copy(alpha = 0.08f)
                    },
                    shape = RoundedCornerShape(28.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (latestFrame != null) {
                Image(
                    bitmap = latestFrame.asImageBitmap(),
                    contentDescription = "Canlı telefon ekranı önizlemesi",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ScreenShare,
                        contentDescription = "Ekran paylaşımı hazır",
                        tint = JarvisPrimary,
                        modifier = Modifier.size(52.dp)
                    )
                    Text(
                        text = "Canlı Ekran Görme Hazır",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Ekranı paylaştığında gördüğüm düğmeleri algılayıp görünür imleçle dokunabilir, çizim yapabilir ve not alabilirim.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Button(
                        onClick = onToggleScreenShare,
                        modifier = Modifier.testTag("live_start_share_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = JarvisPrimary)
                    ) {
                        Icon(Icons.Rounded.ScreenShare, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Ekran Paylaşımını Başlat")
                    }
                }
            }

            // Mirror virtual cursor / drawing trail inside preview card
            if (cursorSnapshot.isVisible && cursorSnapshot.highlightNormX != null && cursorSnapshot.highlightNormY != null) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = (cursorSnapshot.highlightNormX / 1000f) * size.width
                    val cy = (cursorSnapshot.highlightNormY / 1000f) * size.height
                    val ringColor = when (cursorSnapshot.actionState) {
                        CursorActionState.DRAWING -> JarvisSecondary
                        CursorActionState.TYPING -> JarvisTertiary
                        else -> JarvisCyan
                    }
                    drawCircle(
                        color = ringColor.copy(alpha = 0.25f),
                        radius = 34.dp.toPx(),
                        center = Offset(cx, cy)
                    )
                    drawCircle(
                        color = ringColor,
                        radius = 18.dp.toPx(),
                        center = Offset(cx, cy),
                        style = Stroke(width = 3.dp.toPx())
                    )
                    if (cursorSnapshot.trailPointsPx.size >= 2) {
                        val path = Path()
                        val sx = cursorSnapshot.trailPointsPx.first().first
                        val sy = cursorSnapshot.trailPointsPx.first().second
                        path.moveTo(sx.coerceIn(0f, size.width), sy.coerceIn(0f, size.height))
                        for (i in 1 until cursorSnapshot.trailPointsPx.size) {
                            val pt = cursorSnapshot.trailPointsPx[i]
                            path.lineTo(pt.first.coerceIn(0f, size.width), pt.second.coerceIn(0f, size.height))
                        }
                        drawPath(
                            path = path,
                            color = JarvisCyan,
                            style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                }
            }
        }

        // Top minimal live status bar + mode switcher
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = JarvisSurface.copy(alpha = 0.88f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (liveState.isProjectionActive) JarvisTertiary else JarvisSecondary
                                )
                        )
                        Text(
                            text = if (liveState.isProjectionActive) "CANLI EKRAN" else "HAZIR",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // Quick 3 execution mode switcher
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ExecutionMode.entries.forEach { mode ->
                        val selected = executionMode == mode
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (selected) JarvisPrimary.copy(alpha = 0.22f) else JarvisSurface.copy(alpha = 0.72f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .border(
                                    1.dp,
                                    if (selected) JarvisPrimary else Color.White.copy(alpha = 0.1f),
                                    RoundedCornerShape(999.dp)
                                )
                                .clickable { onSelectExecutionMode(mode) }
                                .testTag("live_mode_${mode.name.lowercase()}")
                        ) {
                            Text(
                                text = mode.shortTr,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) JarvisPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }

        // Bottom Gemini Live scrim: transcript, reactive orb & pill control bar
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, JarvisBg.copy(alpha = 0.92f), JarvisBg)
                    )
                )
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (liveState.lastActionBadge.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = JarvisPrimary.copy(alpha = 0.16f),
                    modifier = Modifier.padding(bottom = 6.dp)
                ) {
                    Text(
                        text = liveState.lastActionBadge,
                        style = MaterialTheme.typography.labelMedium,
                        color = JarvisCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
            }

            if (liveState.liveUserTranscript.isNotBlank()) {
                Text(
                    text = liveState.liveUserTranscript,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Text(
                text = liveState.errorMessage ?: liveState.jarvisSubtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = if (liveState.errorMessage != null) JarvisError else MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )

            Box(modifier = Modifier.size(64.dp)) {
                ParticleNebulaOrb(
                    visualState = visualState,
                    mood = mood,
                    rmsLevel = rmsLevel
                )
            }

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = JarvisSurface.copy(alpha = 0.94f),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(999.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onToggleScreenShare,
                        modifier = Modifier.testTag("live_toggle_share_button")
                    ) {
                        Icon(
                            imageVector = if (liveState.isProjectionActive) {
                                Icons.Rounded.StopScreenShare
                            } else {
                                Icons.Rounded.ScreenShare
                            },
                            contentDescription = "Ekran Paylaşımı",
                            tint = if (liveState.isProjectionActive) JarvisTertiary else MaterialTheme.colorScheme.onSurface
                        )
                    }

                    IconButton(
                        onClick = onToggleContinuousCommentary,
                        modifier = Modifier.testTag("live_toggle_commentary_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = "Sürekli Yorum",
                            tint = if (liveState.isContinuousCommentary) JarvisSecondary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    IconButton(
                        onClick = onToggleMicMute,
                        modifier = Modifier.testTag("live_toggle_mic_button")
                    ) {
                        Icon(
                            imageVector = if (liveState.isMicMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                            contentDescription = "Mikrofon",
                            tint = if (liveState.isMicMuted) JarvisError else JarvisPrimary
                        )
                    }

                    IconButton(
                        onClick = onAnalyzeNow,
                        modifier = Modifier.testTag("live_analyze_now_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = "Şimdi Analiz Et",
                            tint = JarvisCyan
                        )
                    }

                    IconButton(
                        onClick = onOpenCanvas,
                        modifier = Modifier.testTag("live_open_canvas_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Brush,
                            contentDescription = "Çizim Tuvali",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    if (cursorSnapshot.isRunningAgent) {
                        IconButton(
                            onClick = onStopAgent,
                            modifier = Modifier.testTag("live_stop_agent_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.StopCircle,
                                contentDescription = "Ajanı Durdur",
                                tint = JarvisSecondary
                            )
                        }
                    }

                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(JarvisError.copy(alpha = 0.22f))
                            .testTag("live_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CallEnd,
                            contentDescription = "Canlı Modu Kapat",
                            tint = JarvisError
                        )
                    }
                }
            }
        }
    }
}
