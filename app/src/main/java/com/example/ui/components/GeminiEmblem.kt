package com.example.ui.components

import android.animation.ValueAnimator
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Custom animated 4-point Gemini emblem + secondary accent micro-star.
 * Zero Unicode emojis; scales sharply across phone and tablet densities.
 */
@Composable
fun GeminiEmblem(
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
    analyzing: Boolean = false,
    active: Boolean = false,
    description: String = "Gemini Screen Analysis Copilot"
) {
    val animatorsEnabled = remember {
        runCatching { ValueAnimator.areAnimatorsEnabled() }.getOrDefault(true)
    }

    val pulseScale: Float
    val sparkRotation: Float

    if (animatorsEnabled) {
        val transition = rememberInfiniteTransition(label = "gvpl_gemini_emblem")
        val pulse = transition.animateFloat(
            initialValue = 0.94f,
            targetValue = if (analyzing) 1.10f else 1.04f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = if (analyzing) 850 else 2400, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulse"
        )
        val spin = transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = if (analyzing) 1800 else 9000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "spin"
        )
        pulseScale = pulse.value
        sparkRotation = spin.value
    } else {
        pulseScale = 1f
        sparkRotation = 0f
    }

    val primaryBrush = remember(active) {
        if (active) {
            Brush.linearGradient(
                colors = listOf(Color(0xFFFFFFFF), Color(0xFFBAE6FD), Color(0xFFC7D2FE))
            )
        } else {
            Brush.linearGradient(
                colors = listOf(Color(0xFF2563EB), Color(0xFF0EA5E9), Color(0xFF6366F1))
            )
        }
    }

    val sparkBrush = remember(active) {
        if (active) {
            Brush.linearGradient(colors = listOf(Color(0xFFFFFFFF), Color(0xFFE0E7FF)))
        } else {
            Brush.linearGradient(colors = listOf(Color(0xFF38BDF8), Color(0xFF4F46E5)))
        }
    }

    Canvas(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = description }
    ) {
        val w = this.size.width
        val h = this.size.height

        fun fourPointStarPath(cx: Float, cy: Float, outerR: Float, innerR: Float): Path {
            return Path().apply {
                moveTo(cx, cy - outerR)
                cubicTo(cx + innerR * 0.4f, cy - innerR, cx + innerR, cy - innerR * 0.4f, cx + outerR, cy)
                cubicTo(cx + innerR, cy + innerR * 0.4f, cx + innerR * 0.4f, cy + innerR, cx, cy + outerR)
                cubicTo(cx - innerR * 0.4f, cy + innerR, cx - innerR, cy + innerR * 0.4f, cx - outerR, cy)
                cubicTo(cx - innerR, cy - innerR * 0.4f, cx - innerR * 0.4f, cy - innerR, cx, cy - outerR)
                close()
            }
        }

        val mainCx = w * 0.46f
        val mainCy = h * 0.42f
        val mainR = minOf(w, h) * 0.34f
        val mainPath = fourPointStarPath(mainCx, mainCy, mainR, mainR * 0.28f)

        scale(scale = pulseScale, pivot = androidx.compose.ui.geometry.Offset(mainCx, mainCy)) {
            drawPath(path = mainPath, brush = primaryBrush)
        }

        val spCx = w * 0.79f
        val spCy = h * 0.73f
        val spR = minOf(w, h) * 0.145f
        val spPath = fourPointStarPath(spCx, spCy, spR, spR * 0.28f)

        rotate(degrees = if (analyzing) sparkRotation else 0f, pivot = androidx.compose.ui.geometry.Offset(spCx, spCy)) {
            drawPath(path = spPath, brush = sparkBrush)
        }
    }
}
