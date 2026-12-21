package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Circle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.DrawShapeKind
import com.example.model.GesturePathMath
import com.example.model.NormalizedPoint
import com.example.ui.theme.JarvisCyan
import com.example.ui.theme.JarvisSurfaceVariant

@Composable
fun DrawingCanvasScreen(
    agentStrokes: List<List<NormalizedPoint>>,
    onAddStroke: (List<NormalizedPoint>) -> Unit,
    onClearAll: () -> Unit,
    onBack: () -> Unit
) {
    val activeStroke = remember { mutableStateListOf<NormalizedPoint>() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("canvas_back_button")
                ) {
                    Icon(Icons.Rounded.ArrowBack, contentDescription = "Geri")
                }
                Text(
                    text = "Çizim Tuvali",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(
                    onClick = {
                        val circle = GesturePathMath.generateShapeNormPoints(
                            shape = DrawShapeKind.CIRCLE,
                            centerX = 500f,
                            centerY = 500f,
                            radius = 220f
                        )
                        onAddStroke(circle)
                    },
                    modifier = Modifier.testTag("canvas_draw_circle_button")
                ) {
                    Icon(Icons.Rounded.Circle, contentDescription = "Yuvarlak Çiz")
                    Text(" Yuvarlak")
                }
                IconButton(
                    onClick = onClearAll,
                    modifier = Modifier.testTag("canvas_clear_button")
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Temizle")
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(top = 10.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(JarvisSurfaceVariant)
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            activeStroke.clear()
                            activeStroke.add(
                                GesturePathMath.pxToNorm(offset.x, offset.y, size.width, size.height)
                            )
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val p = change.position
                            activeStroke.add(
                                GesturePathMath.pxToNorm(p.x, p.y, size.width, size.height)
                            )
                        },
                        onDragEnd = {
                            if (activeStroke.size >= 2) {
                                onAddStroke(activeStroke.toList())
                            }
                            activeStroke.clear()
                        }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val all = agentStrokes + if (activeStroke.size >= 2) listOf(activeStroke.toList()) else emptyList()
                all.forEach { stroke ->
                    if (stroke.size >= 2) {
                        val path = Path()
                        val (sx, sy) = GesturePathMath.normToPx(
                            stroke.first().x,
                            stroke.first().y,
                            size.width.toInt(),
                            size.height.toInt()
                        )
                        path.moveTo(sx, sy)
                        for (i in 1 until stroke.size) {
                            val (px, py) = GesturePathMath.normToPx(
                                stroke[i].x,
                                stroke[i].y,
                                size.width.toInt(),
                                size.height.toInt()
                            )
                            path.lineTo(px, py)
                        }
                        drawPath(
                            path = path,
                            color = JarvisCyan,
                            style = Stroke(width = 7f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                }
                // Subtle center crosshair guide
                drawCircle(
                    color = Color.White.copy(alpha = 0.08f),
                    radius = 8f,
                    center = Offset(size.width / 2f, size.height / 2f)
                )
            }
        }
    }
}
