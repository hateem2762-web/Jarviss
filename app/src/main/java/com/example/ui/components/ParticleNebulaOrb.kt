package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.example.model.JarvisMood
import com.example.model.JarvisVisualState
import com.example.ui.theme.JarvisCyan
import com.example.ui.theme.JarvisError
import com.example.ui.theme.JarvisPrimary
import com.example.ui.theme.JarvisSecondary
import com.example.ui.theme.JarvisTertiary
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private data class OrbParticle(
    val angleOffset: Float,
    val radiusFactor: Float,
    val speedFactor: Float,
    val sizeDp: Float
)

@Composable
fun ParticleNebulaOrb(
    visualState: JarvisVisualState,
    mood: JarvisMood,
    rmsLevel: Float,
    modifier: Modifier = Modifier
) {
    val particles = remember {
        List(72) { idx ->
            OrbParticle(
                angleOffset = (idx * 2.39996f),
                radiusFactor = 0.25f + ((idx * 17) % 75) / 100f * 0.65f,
                speedFactor = 0.6f + ((idx * 13) % 10) * 0.14f,
                sizeDp = 1.6f + ((idx * 7) % 5) * 0.65f
            )
        }
    }

    val transition = rememberInfiniteTransition(label = "nebula")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 8200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val coreColor = when {
        visualState == JarvisVisualState.ERROR -> JarvisError
        visualState == JarvisVisualState.ACTING -> JarvisSecondary
        visualState == JarvisVisualState.SPEAKING -> JarvisCyan
        visualState == JarvisVisualState.LISTENING -> JarvisTertiary
        mood == JarvisMood.ALERT -> JarvisError
        mood == JarvisMood.ENERGETIC -> JarvisSecondary
        mood == JarvisMood.ANALYTICAL -> JarvisCyan
        else -> JarvisPrimary
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val baseRadius = min(size.width, size.height) * 0.36f
        val boost = 1f + rmsLevel.coerceIn(0f, 1f) * 0.34f
        val speedMul = when (visualState) {
            JarvisVisualState.THINKING -> 2.4f
            JarvisVisualState.ACTING -> 2.1f
            JarvisVisualState.SPEAKING -> 1.8f
            JarvisVisualState.LISTENING -> 1.4f
            else -> 1f
        }
        val activeRadius = baseRadius * pulse * boost

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(coreColor.copy(alpha = 0.32f), Color.Transparent),
                center = Offset(cx, cy),
                radius = activeRadius * 1.45f
            ),
            radius = activeRadius * 1.45f,
            center = Offset(cx, cy)
        )

        drawCircle(
            color = coreColor.copy(alpha = 0.2f),
            radius = activeRadius * 0.56f,
            center = Offset(cx, cy)
        )

        particles.forEachIndexed { idx, p ->
            val a = p.angleOffset + phase * p.speedFactor * speedMul
            val wobble = sin(phase * 2f + idx * 0.4f) * 0.12f
            val r = activeRadius * (p.radiusFactor + wobble)
            val px = cx + cos(a) * r
            val py = cy + sin(a) * r * (if (visualState == JarvisVisualState.SPEAKING) 0.88f else 1f)
            val alpha = 0.35f + 0.55f * (0.5f + 0.5f * sin(a * 1.5f))
            drawCircle(
                color = coreColor.copy(alpha = alpha),
                radius = p.sizeDp * density,
                center = Offset(px, py)
            )
        }
    }
}
