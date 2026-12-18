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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class DostMascotMood {
    IDLE,
    LISTENING,
    THINKING,
    EXPLAINING,
    SUCCESS,
    WITTY
}

/**
 * Custom animated vector mascot for GVPL Dost (zero Unicode emojis).
 * Crisp multi-state engineering character that scales cleanly across densities.
 */
@Composable
fun GvplDostEmblem(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    mood: DostMascotMood = DostMascotMood.IDLE,
    analyzing: Boolean = false,
    active: Boolean = false,
    description: String = "GVPL Dost AI Companion"
) {
    val animatorsEnabled = remember {
        runCatching { ValueAnimator.areAnimatorsEnabled() }.getOrDefault(true)
    }

    val effectiveMood = if (analyzing && mood == DostMascotMood.IDLE) DostMascotMood.THINKING else mood

    val bobScale: Float
    val tiltDeg: Float
    val orbitDeg: Float
    val blinkHeightFactor: Float
    val dotPhase: Float

    if (animatorsEnabled) {
        val transition = rememberInfiniteTransition(label = "gvpl_dost_emblem")
        bobScale = transition.animateFloat(
            initialValue = 0.96f,
            targetValue = if (effectiveMood == DostMascotMood.THINKING) 1.07f else 1.03f,
            animationSpec = infiniteRepeatable(
                animation = tween(if (effectiveMood == DostMascotMood.THINKING) 750 else 2200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "bobScale"
        ).value
        tiltDeg = transition.animateFloat(
            initialValue = if (effectiveMood == DostMascotMood.WITTY || effectiveMood == DostMascotMood.EXPLAINING) -4f else -1f,
            targetValue = if (effectiveMood == DostMascotMood.WITTY || effectiveMood == DostMascotMood.EXPLAINING) 4f else 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(2000, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "tiltDeg"
        ).value
        orbitDeg = transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(3600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "orbitDeg"
        ).value
        blinkHeightFactor = transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.25f,
            animationSpec = infiniteRepeatable(
                animation = tween(240, delayMillis = 2800, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "blink"
        ).value
        dotPhase = transition.animateFloat(
            initialValue = 0f,
            targetValue = 3f,
            animationSpec = infiniteRepeatable(
                animation = tween(900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "dots"
        ).value
    } else {
        bobScale = 1f
        tiltDeg = 0f
        orbitDeg = 0f
        blinkHeightFactor = 1f
        dotPhase = 0f
    }

    val shellBrush = remember(active) {
        if (active) {
            Brush.linearGradient(listOf(Color(0xFF1D4ED8), Color(0xFF0284C7), Color(0xFF4338CA)))
        } else {
            Brush.linearGradient(listOf(Color(0xFF2563EB), Color(0xFF0EA5E9), Color(0xFF4F46E5)))
        }
    }

    val accentColor = when (effectiveMood) {
        DostMascotMood.SUCCESS -> Color(0xFF10B981)
        DostMascotMood.LISTENING -> Color(0xFFF59E0B)
        DostMascotMood.EXPLAINING -> Color(0xFF0EA5E9)
        else -> Color(0xFF38BDF8)
    }

    val eyeColor = when (effectiveMood) {
        DostMascotMood.SUCCESS -> Color(0xFF34D399)
        DostMascotMood.LISTENING -> Color(0xFFFBBF24)
        DostMascotMood.EXPLAINING -> Color(0xFF7DD3FC)
        else -> if (active) Color.White else Color(0xFFE0F2FE)
    }

    Canvas(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = description }
    ) {
        val w = this.size.width
        val h = this.size.height
        val center = Offset(w * 0.5f, h * 0.53f)

        if (effectiveMood == DostMascotMood.LISTENING) {
            rotate(degrees = orbitDeg, pivot = center) {
                drawCircle(
                    color = Color(0xFFF59E0B),
                    radius = minOf(w, h) * 0.44f,
                    center = center,
                    style = Stroke(
                        width = maxOf(1.5f, w * 0.042f),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(w * 0.14f, w * 0.10f), 0f)
                    )
                )
            }
        }

        rotate(degrees = tiltDeg, pivot = center) {
            scale(scale = bobScale, pivot = center) {
                // Antenna / valve stem crest
                drawLine(
                    color = accentColor,
                    start = Offset(w * 0.5f, h * 0.12f),
                    end = Offset(w * 0.5f, h * 0.24f),
                    strokeWidth = maxOf(1.8f, w * 0.06f),
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = accentColor,
                    radius = w * 0.058f,
                    center = Offset(w * 0.5f, h * 0.105f)
                )

                // Outer precision robot head
                val bodyLeft = w * 0.14f
                val bodyTop = h * 0.23f
                val bodyW = w * 0.72f
                val bodyH = h * 0.61f
                drawRoundRect(
                    brush = shellBrush,
                    topLeft = Offset(bodyLeft, bodyTop),
                    size = Size(bodyW, bodyH),
                    cornerRadius = CornerRadius(w * 0.22f, w * 0.22f)
                )
                drawRoundRect(
                    color = if (active) Color.White.copy(alpha = 0.85f) else Color(0xFF93C5FD).copy(alpha = 0.45f),
                    topLeft = Offset(bodyLeft, bodyTop),
                    size = Size(bodyW, bodyH),
                    cornerRadius = CornerRadius(w * 0.22f, w * 0.22f),
                    style = Stroke(width = maxOf(1f, w * 0.033f))
                )

                // Side ear bolts
                drawRoundRect(
                    color = accentColor,
                    topLeft = Offset(w * 0.07f, h * 0.43f),
                    size = Size(w * 0.07f, h * 0.19f),
                    cornerRadius = CornerRadius(w * 0.03f, w * 0.03f)
                )
                drawRoundRect(
                    color = accentColor,
                    topLeft = Offset(w * 0.86f, h * 0.43f),
                    size = Size(w * 0.07f, h * 0.19f),
                    cornerRadius = CornerRadius(w * 0.03f, w * 0.03f)
                )

                // Dark visor
                drawRoundRect(
                    color = Color(0xFF0F172A),
                    topLeft = Offset(w * 0.235f, h * 0.34f),
                    size = Size(w * 0.53f, h * 0.35f),
                    cornerRadius = CornerRadius(w * 0.14f, w * 0.14f)
                )

                val strokeW = maxOf(1.4f, w * 0.048f)
                when (effectiveMood) {
                    DostMascotMood.THINKING -> {
                        listOf(0.375f, 0.5f, 0.625f).forEachIndexed { idx, xFrac ->
                            val activeDot = ((dotPhase.toInt()) % 3) == idx
                            drawCircle(
                                color = if (activeDot) eyeColor else eyeColor.copy(alpha = 0.38f),
                                radius = w * (if (activeDot) 0.052f else 0.04f),
                                center = Offset(w * xFrac, h * (if (activeDot) 0.46f else 0.5f))
                            )
                        }
                    }
                    DostMascotMood.WITTY -> {
                        // Left wink arc
                        val wink = Path().apply {
                            moveTo(w * 0.33f, h * 0.49f)
                            quadraticTo(w * 0.375f, h * 0.43f, w * 0.42f, h * 0.49f)
                        }
                        drawPath(wink, color = eyeColor, style = Stroke(width = strokeW, cap = StrokeCap.Round))
                        // Right eye
                        drawCircle(color = eyeColor, radius = w * 0.052f, center = Offset(w * 0.62f, h * 0.48f))
                        // Cheeky grin
                        val grin = Path().apply {
                            moveTo(w * 0.39f, h * 0.585f)
                            quadraticTo(w * 0.51f, h * 0.64f, w * 0.62f, h * 0.575f)
                        }
                        drawPath(grin, color = Color(0xFF38BDF8), style = Stroke(width = strokeW * 0.85f, cap = StrokeCap.Round))
                    }
                    DostMascotMood.SUCCESS -> {
                        listOf(0.375f, 0.625f).forEach { cx ->
                            val arc = Path().apply {
                                moveTo(w * (cx - 0.045f), h * 0.49f)
                                quadraticTo(w * cx, h * 0.43f, w * (cx + 0.045f), h * 0.49f)
                            }
                            drawPath(arc, color = eyeColor, style = Stroke(width = strokeW, cap = StrokeCap.Round))
                        }
                        val smile = Path().apply {
                            moveTo(w * 0.40f, h * 0.58f)
                            quadraticTo(w * 0.50f, h * 0.64f, w * 0.60f, h * 0.58f)
                        }
                        drawPath(smile, color = eyeColor, style = Stroke(width = strokeW * 0.9f, cap = StrokeCap.Round))
                    }
                    DostMascotMood.EXPLAINING -> {
                        drawCircle(color = eyeColor, radius = w * 0.052f, center = Offset(w * 0.38f, h * 0.475f))
                        drawCircle(color = eyeColor, radius = w * 0.052f, center = Offset(w * 0.62f, h * 0.475f))
                        drawRoundRect(
                            color = eyeColor,
                            topLeft = Offset(w * 0.44f, h * 0.57f),
                            size = Size(w * 0.12f, h * 0.055f),
                            cornerRadius = CornerRadius(w * 0.03f, w * 0.03f)
                        )
                    }
                    else -> {
                        val eyeH = h * 0.11f * blinkHeightFactor
                        val eyeY = h * 0.48f - eyeH * 0.5f
                        drawOval(
                            color = eyeColor,
                            topLeft = Offset(w * 0.335f, eyeY),
                            size = Size(w * 0.09f, maxOf(2f, eyeH))
                        )
                        drawOval(
                            color = eyeColor,
                            topLeft = Offset(w * 0.575f, eyeY),
                            size = Size(w * 0.09f, maxOf(2f, eyeH))
                        )
                        val smile = Path().apply {
                            moveTo(w * 0.41f, h * 0.585f)
                            quadraticTo(w * 0.50f, h * 0.625f, w * 0.59f, h * 0.585f)
                        }
                        drawPath(smile, color = eyeColor, style = Stroke(width = strokeW * 0.85f, cap = StrokeCap.Round))
                    }
                }
            }
        }

        // Top-right Gemini sparkle
        val sx = w * 0.84f
        val sy = h * 0.18f
        val sr = w * 0.095f
        val ir = sr * 0.3f
        val spark = Path().apply {
            moveTo(sx, sy - sr)
            cubicTo(sx + ir * 0.4f, sy - ir, sx + ir, sy - ir * 0.4f, sx + sr, sy)
            cubicTo(sx + ir, sy + ir * 0.4f, sx + ir * 0.4f, sy + ir, sx, sy + sr)
            cubicTo(sx - ir * 0.4f, sy + ir, sx - ir, sy + ir * 0.4f, sx - sr, sy)
            cubicTo(sx - ir, sy - ir * 0.4f, sx - ir * 0.4f, sy - ir, sx, sy - sr)
            close()
        }
        drawPath(spark, color = Color(0xFFFDE68A))
    }
}
