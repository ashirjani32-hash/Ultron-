package com.example.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AvatarMode
import com.example.data.model.HudState
import com.example.ui.theme.LocalUltronPalette
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun UltronCoreHud(
    hudState: HudState,
    avatarMode: AvatarMode,
    onToggleAvatarMode: () -> Unit,
    onToggleSleep: () -> Unit,
    speechEnergy: Float = 0f,
    speechTick: Long = 0L,
    modifier: Modifier = Modifier
) {
    val palette = LocalUltronPalette.current
    val baseAccent = when (hudState) {
        HudState.ONLINE -> palette.accent
        HudState.LISTENING -> palette.info
        HudState.THINKING -> palette.caution
        HudState.SPEAKING -> palette.accent
        HudState.SLEEPING -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
        HudState.MUTED -> MaterialTheme.colorScheme.outline
    }

    val transition = rememberInfiniteTransition(label = "ultron_hud_anim")
    val spinDuration = when (hudState) {
        HudState.THINKING -> 2200
        HudState.LISTENING -> 4000
        HudState.SPEAKING -> 2800
        HudState.SLEEPING -> 16000
        else -> 8000
    }
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = spinDuration, easing = LinearEasing)
        ),
        label = "hud_spin"
    )

    val pulseDuration = when (hudState) {
        HudState.SPEAKING -> 210
        HudState.THINKING -> 420
        HudState.LISTENING -> 500
        HudState.SLEEPING -> 2400
        else -> 1200
    }
    val pulse by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = pulseDuration, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "hud_pulse"
    )

    val wavePhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (hudState == HudState.SPEAKING) 620 else 900,
                easing = LinearEasing
            )
        ),
        label = "hud_wave"
    )

    val headMotionPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (hudState == HudState.SPEAKING) 2600 else 5200,
                easing = LinearEasing
            )
        ),
        label = "hud_head_motion"
    )

    val scanSweep by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (hudState == HudState.THINKING) 1400 else 2800,
                easing = LinearEasing
            )
        ),
        label = "hud_scan_sweep"
    )

    // Smooth syllable envelope combining live TTS onRangeStart cadence with continuous talking rhythm
    val animatedSpeechBoost by animateFloatAsState(
        targetValue = if (hudState == HudState.SPEAKING) {
            speechEnergy.coerceAtLeast(0.68f) + if (speechTick % 2L == 0L) 0.08f else 0f
        } else {
            0f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "speech_boost"
    )

    val syllableWave = abs(sin(wavePhase * 1.9f) * 0.62f + cos(wavePhase * 3.1f) * 0.38f)
    val targetJawOpen = if (hudState == HudState.SPEAKING) {
        (0.14f + 0.86f * syllableWave * animatedSpeechBoost).coerceIn(0f, 1f)
    } else {
        0f
    }
    val jawOpen by animateFloatAsState(
        targetValue = targetJawOpen,
        animationSpec = tween(durationMillis = 55, easing = FastOutSlowInEasing),
        label = "jaw_open"
    )

    val hudDesc = stringResource(R.string.cd_ultron_hud)
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainer

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = baseAccent.copy(alpha = 0.45f),
                shape = RoundedCornerShape(18.dp)
            ),
        shape = RoundedCornerShape(18.dp),
        color = surfaceColor
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = baseAccent.copy(alpha = 0.16f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onToggleSleep)
                        .testTag("hud_state_badge")
                ) {
                    Text(
                        text = "● ${hudState.label}",
                        style = MaterialTheme.typography.labelMedium,
                        color = baseAccent,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onToggleAvatarMode)
                        .testTag("toggle_avatar_mode_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Autorenew,
                            contentDescription = "Switch HUD Avatar Mode",
                            tint = baseAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = avatarMode.label.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(232.dp)
                    .semantics { contentDescription = hudDesc }
                    .clickable(onClick = onToggleAvatarMode),
                contentAlignment = Alignment.Center
            ) {
                // Outer animated tactical reticle & corner framing
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val radius = minOf(size.width, size.height) * 0.43f
                    val speakingGlowBoost = if (hudState == HudState.SPEAKING) jawOpen * 0.16f else 0f

                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                baseAccent.copy(alpha = (0.28f * pulse + speakingGlowBoost).coerceAtMost(0.6f)),
                                Color.Transparent
                            ),
                            center = center,
                            radius = radius * (1.48f + jawOpen * 0.14f)
                        ),
                        radius = radius * (1.48f + jawOpen * 0.14f),
                        center = center
                    )

                    drawCornerBrackets(baseAccent, pulse)
                    drawOuterReticle(center, radius * 1.12f, rotation, baseAccent, hudState)
                }

                Crossfade(
                    targetState = avatarMode,
                    label = "avatar_mode_crossfade"
                ) { mode ->
                    if (mode == AvatarMode.CYBERNETIC_FACE) {
                        AnimatedUltronAvatarVisor(
                            hudState = hudState,
                            baseAccent = baseAccent,
                            surfaceColor = surfaceColor,
                            pulse = pulse,
                            wavePhase = wavePhase,
                            headMotionPhase = headMotionPhase,
                            jawOpen = jawOpen,
                            scanSweep = scanSweep,
                            rotation = rotation
                        )
                    } else {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val center = Offset(size.width / 2f, size.height / 2f)
                            val radius = minOf(size.width, size.height) * 0.40f
                            drawNeuralReactorOrb(
                                center = center,
                                radius = radius,
                                rotation = rotation,
                                pulse = pulse,
                                wavePhase = wavePhase,
                                accent = baseAccent,
                                hudState = hudState
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimatedUltronAvatarVisor(
    hudState: HudState,
    baseAccent: Color,
    surfaceColor: Color,
    pulse: Float,
    wavePhase: Float,
    headMotionPhase: Float,
    jawOpen: Float,
    scanSweep: Float,
    rotation: Float
) {
    // Expressive whole-head motion synchronized to speech, listening, thinking, and sleep
    val headTiltDeg = when (hudState) {
        HudState.SPEAKING -> sin(headMotionPhase) * 3.2f + (jawOpen - 0.35f) * 1.8f
        HudState.LISTENING -> sin(headMotionPhase) * 1.8f
        HudState.THINKING -> cos(headMotionPhase * 1.5f) * 2.1f
        HudState.SLEEPING -> -3.5f
        else -> sin(headMotionPhase) * 0.8f
    }
    val headTurnDeg = when (hudState) {
        HudState.SPEAKING -> cos(headMotionPhase * 0.85f) * 8.0f
        HudState.LISTENING -> sin(headMotionPhase * 0.7f) * 4.0f
        HudState.THINKING -> sin(headMotionPhase * 1.3f) * 6.5f
        else -> 0f
    }
    val headPitchDeg = when (hudState) {
        HudState.SPEAKING -> -jawOpen * 3.8f + sin(headMotionPhase * 1.7f) * 2.4f
        HudState.LISTENING -> 2.5f
        HudState.SLEEPING -> -7.0f
        else -> 0f
    }
    val headScale = when (hudState) {
        HudState.SPEAKING -> 1.015f + 0.03f * jawOpen
        HudState.LISTENING -> 1.02f + 0.018f * pulse
        HudState.THINKING -> 1.015f + 0.012f * pulse
        HudState.SLEEPING -> 0.96f
        else -> 1.0f + 0.008f * pulse
    }

    val colorFilter = when (hudState) {
        HudState.SLEEPING, HudState.MUTED -> ColorFilter.colorMatrix(
            ColorMatrix().apply { setToSaturation(0.25f) }
        )
        else -> ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    1.08f, 0f, 0f, 0f, -6f,
                    0f, 1.05f, 0f, 0f, -6f,
                    0f, 0f, 1.08f, 0f, -4f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
    }

    // Precision jaw-line shapes aligned to Ultron's horizontal mouth seam (~0.565h)
    val upperHeadShape = remember {
        GenericShape { size, _ ->
            val w = size.width
            val h = size.height
            moveTo(0f, 0f)
            lineTo(w, 0f)
            lineTo(w, h * 0.556f)
            lineTo(w * 0.72f, h * 0.576f)
            lineTo(w * 0.58f, h * 0.584f)
            lineTo(w * 0.43f, h * 0.574f)
            lineTo(0f, h * 0.556f)
            close()
        }
    }
    val lowerJawShape = remember {
        GenericShape { size, _ ->
            val w = size.width
            val h = size.height
            moveTo(0f, h * 0.550f)
            lineTo(w * 0.43f, h * 0.568f)
            lineTo(w * 0.58f, h * 0.578f)
            lineTo(w * 0.72f, h * 0.570f)
            lineTo(w, h * 0.550f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
    }

    val avatarPainter = painterResource(id = R.drawable.ultron_avatar_hud)
    val cdHud = stringResource(R.string.cd_ultron_hud)

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(178.dp)
                .clip(CircleShape)
                .background(surfaceColor)
                .border(
                    width = 2.dp,
                    color = baseAccent.copy(alpha = (0.55f + 0.35f * pulse + jawOpen * 0.25f).coerceAtMost(1f)),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            // Whole-head animated 3D articulation container
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        cameraDistance = 14f * density
                        rotationZ = headTiltDeg
                        rotationY = headTurnDeg
                        rotationX = headPitchDeg
                        scaleX = headScale
                        scaleY = headScale
                        translationY = if (hudState == HudState.SLEEPING) {
                            4.dp.toPx()
                        } else {
                            -jawOpen * 2.dp.toPx()
                        }
                        alpha = if (hudState == HudState.SLEEPING) 0.55f else 0.98f
                    }
            ) {
                // Layer 1: Inner vocal plasma cavity revealed behind the jaw when speaking
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawRect(color = Color(0xFF06080F))
                    if (jawOpen > 0.01f) {
                        val mouthCenterX = size.width * 0.58f
                        val mouthCenterY = size.height * 0.595f
                        val slitWidth = size.width * 0.30f
                        val slitHeight = 2.5.dp.toPx() + jawOpen * 10.dp.toPx()

                        // Glowing inner vocal plasma emitter
                        drawOval(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.85f * jawOpen),
                                    baseAccent.copy(alpha = 0.95f * jawOpen),
                                    Color.Transparent
                                ),
                                center = Offset(mouthCenterX, mouthCenterY),
                                radius = slitWidth * 0.65f
                            ),
                            topLeft = Offset(mouthCenterX - slitWidth / 2f, mouthCenterY - slitHeight / 2f),
                            size = Size(slitWidth, slitHeight)
                        )
                    }
                }

                // Layer 2: Upper cranium, brow, & optics
                Image(
                    painter = avatarPainter,
                    contentDescription = cdHud,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    colorFilter = colorFilter,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(upperHeadShape)
                        .graphicsLayer {
                            scaleX = 1.12f
                            scaleY = 1.12f
                            translationY = -jawOpen * 1.4.dp.toPx()
                        }
                )

                // Layer 3: Articulated lower jaw & chin mandible (drops & hinges open on speech)
                Image(
                    painter = avatarPainter,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    colorFilter = colorFilter,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(lowerJawShape)
                        .graphicsLayer {
                            cameraDistance = 12f * density
                            transformOrigin = TransformOrigin(0.55f, 0.56f)
                            scaleX = 1.12f
                            scaleY = 1.12f + jawOpen * 0.045f
                            translationY = jawOpen * 8.5.dp.toPx()
                            rotationX = -jawOpen * 12f
                        }
                )

                // Layer 4: Dynamic optical & turbine vent flare synced to head motion & jaw speech
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (hudState != HudState.SLEEPING && hudState != HudState.MUTED) {
                        val energy = if (hudState == HudState.SPEAKING) {
                            (0.32f + 0.68f * jawOpen)
                        } else {
                            pulse
                        }

                        // Left & Right Glowing Optics
                        val leftEye = Offset(size.width * 0.455f, size.height * 0.315f)
                        val rightEye = Offset(size.width * 0.695f, size.height * 0.322f)
                        val eyeRadius = size.minDimension * (0.11f + 0.05f * energy)

                        listOf(leftEye, rightEye).forEach { eyePos ->
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        baseAccent.copy(alpha = 0.55f * energy),
                                        Color.Transparent
                                    ),
                                    center = eyePos,
                                    radius = eyeRadius
                                ),
                                radius = eyeRadius,
                                center = eyePos,
                                blendMode = BlendMode.Screen
                            )
                        }

                        // Left cheek turbine vent glow pulsing during speech
                        val cheekVent = Offset(
                            size.width * 0.335f,
                            size.height * 0.585f + jawOpen * 4.dp.toPx()
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    baseAccent.copy(alpha = 0.42f * energy),
                                    Color.Transparent
                                ),
                                center = cheekVent,
                                radius = size.minDimension * 0.14f
                            ),
                            radius = size.minDimension * 0.14f,
                            center = cheekVent,
                            blendMode = BlendMode.Screen
                        )
                    }
                }
            }

            // Outer visor effects (non-tilting): dark edge vignette, scanlines, laser sweep, equalizer
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val radius = size.minDimension / 2f

                // Melt portrait perimeter seamlessly into dark obsidian HUD
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to Color.Transparent,
                        0.50f to Color.Transparent,
                        0.76f to surfaceColor.copy(alpha = 0.58f),
                        0.95f to surfaceColor.copy(alpha = 0.94f),
                        1.0f to surfaceColor,
                        center = center,
                        radius = radius
                    ),
                    radius = radius,
                    center = center
                )

                // Subtle HUD scanlines
                val lineStep = 6.dp.toPx()
                var y = 0f
                while (y < size.height) {
                    drawLine(
                        color = Color.Black.copy(alpha = 0.14f),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.dp.toPx()
                    )
                    y += lineStep
                }

                // Moving holographic scan beam
                if (hudState != HudState.SLEEPING && hudState != HudState.MUTED) {
                    val beamY = size.height * scanSweep
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                baseAccent.copy(alpha = 0.22f),
                                Color.Transparent
                            ),
                            startY = beamY - 16.dp.toPx(),
                            endY = beamY + 16.dp.toPx()
                        ),
                        topLeft = Offset(0f, beamY - 16.dp.toPx()),
                        size = Size(size.width, 32.dp.toPx()),
                        blendMode = BlendMode.Screen
                    )
                }

                // Rotating inner HUD target arcs
                rotate(degrees = -rotation * 1.15f, pivot = center) {
                    val innerArcR = radius * 0.89f
                    for (i in 0 until 3) {
                        drawArc(
                            color = baseAccent.copy(alpha = 0.55f),
                            startAngle = i * 120f + 18f,
                            sweepAngle = 44f,
                            useCenter = false,
                            topLeft = Offset(center.x - innerArcR, center.y - innerArcR),
                            size = Size(innerArcR * 2f, innerArcR * 2f),
                            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                }

                // Live vocal modulation equalizer bars synced to jawOpen
                val barCount = 11
                val barSpacing = 8.dp.toPx()
                val startX = center.x - ((barCount - 1) * barSpacing) / 2f
                val mouthY = size.height * 0.85f
                for (i in 0 until barCount) {
                    val distFromCenter = 1f - abs(i - barCount / 2) / (barCount / 2f + 0.5f)
                    val amp = when (hudState) {
                        HudState.SPEAKING -> (0.25f + 0.75f * jawOpen * abs(sin(wavePhase + i * 0.7f))) * distFromCenter
                        HudState.LISTENING -> (0.28f + 0.58f * abs(cos(wavePhase * 0.85f + i * 0.55f))) * distFromCenter
                        HudState.THINKING -> (0.25f + 0.45f * abs(sin(wavePhase * 1.5f + i))) * distFromCenter
                        HudState.MUTED, HudState.SLEEPING -> 0.08f
                        HudState.ONLINE -> (0.16f + 0.18f * pulse) * distFromCenter
                    }
                    val barH = maxOf(3.dp.toPx(), 22.dp.toPx() * amp)
                    val barX = startX + i * barSpacing
                    drawRoundRect(
                        color = baseAccent.copy(alpha = 0.92f),
                        topLeft = Offset(barX - 1.6.dp.toPx(), mouthY - barH / 2f),
                        size = Size(3.2.dp.toPx(), barH),
                        cornerRadius = CornerRadius(1.6.dp.toPx(), 1.6.dp.toPx())
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawCornerBrackets(accent: Color, pulse: Float) {
    val len = 16.dp.toPx()
    val stroke = 2.dp.toPx()
    val pad = 8.dp.toPx()
    val col = accent.copy(alpha = 0.45f + 0.35f * pulse)

    drawLine(col, Offset(pad, pad), Offset(pad + len, pad), stroke)
    drawLine(col, Offset(pad, pad), Offset(pad, pad + len), stroke)
    drawLine(col, Offset(size.width - pad, pad), Offset(size.width - pad - len, pad), stroke)
    drawLine(col, Offset(size.width - pad, pad), Offset(size.width - pad, pad + len), stroke)
    drawLine(col, Offset(pad, size.height - pad), Offset(pad + len, size.height - pad), stroke)
    drawLine(col, Offset(pad, size.height - pad), Offset(pad, size.height - pad - len), stroke)
    drawLine(col, Offset(size.width - pad, size.height - pad), Offset(size.width - pad - len, size.height - pad), stroke)
    drawLine(col, Offset(size.width - pad, size.height - pad), Offset(size.width - pad, size.height - pad - len), stroke)
}

private fun DrawScope.drawOuterReticle(
    center: Offset,
    radius: Float,
    rotation: Float,
    accent: Color,
    hudState: HudState
) {
    rotate(degrees = rotation, pivot = center) {
        val arcStroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        val topLeft = Offset(center.x - radius, center.y - radius)
        val arcSize = Size(radius * 2f, radius * 2f)
        for (i in 0 until 4) {
            drawArc(
                color = accent.copy(alpha = 0.62f),
                startAngle = i * 90f + 10f,
                sweepAngle = 58f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = arcStroke
            )
        }
    }

    rotate(degrees = -rotation * 0.65f, pivot = center) {
        val innerR = radius * 0.90f
        val tickCount = if (hudState == HudState.THINKING) 24 else 18
        for (i in 0 until tickCount) {
            val angleRad = (i * (360f / tickCount)) * (PI / 180f)
            val start = Offset(
                center.x + (innerR * cos(angleRad)).toFloat(),
                center.y + (innerR * sin(angleRad)).toFloat()
            )
            val end = Offset(
                center.x + ((innerR + 6.dp.toPx()) * cos(angleRad)).toFloat(),
                center.y + ((innerR + 6.dp.toPx()) * sin(angleRad)).toFloat()
            )
            drawLine(
                color = accent.copy(alpha = if (i % 2 == 0) 0.55f else 0.25f),
                start = start,
                end = end,
                strokeWidth = 1.5.dp.toPx()
            )
        }
    }
}

private fun DrawScope.drawNeuralReactorOrb(
    center: Offset,
    radius: Float,
    rotation: Float,
    pulse: Float,
    wavePhase: Float,
    accent: Color,
    hudState: HudState
) {
    rotate(degrees = rotation * 1.4f, pivot = center) {
        val r1 = radius * 0.74f
        for (i in 0 until 6) {
            drawArc(
                color = accent.copy(alpha = 0.7f),
                startAngle = i * 60f + 8f,
                sweepAngle = 38f,
                useCenter = false,
                topLeft = Offset(center.x - r1, center.y - r1),
                size = Size(r1 * 2f, r1 * 2f),
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
            )
        }
    }

    rotate(degrees = -rotation * 1.8f, pivot = center) {
        val r2 = radius * 0.54f
        for (i in 0 until 3) {
            drawArc(
                color = accent.copy(alpha = 0.85f),
                startAngle = i * 120f + 15f,
                sweepAngle = 82f,
                useCenter = false,
                topLeft = Offset(center.x - r2, center.y - r2),
                size = Size(r2 * 2f, r2 * 2f),
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
            )
        }
    }

    if (hudState != HudState.SLEEPING && hudState != HudState.MUTED) {
        val waveRadius = radius * 0.38f
        val path = Path()
        val steps = 64
        for (i in 0..steps) {
            val angle = (i.toFloat() / steps) * 2f * PI.toFloat()
            val modAmp = when (hudState) {
                HudState.SPEAKING -> 6.dp.toPx() * sin(angle * 6f + wavePhase)
                HudState.LISTENING -> 5.dp.toPx() * cos(angle * 4f - wavePhase)
                HudState.THINKING -> 4.dp.toPx() * sin(angle * 8f + wavePhase * 1.5f)
                else -> 2.dp.toPx() * sin(angle * 4f + wavePhase)
            }
            val rr = waveRadius + modAmp
            val x = center.x + rr * cos(angle)
            val y = center.y + rr * sin(angle)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        drawPath(
            path = path,
            color = accent.copy(alpha = 0.75f),
            style = Stroke(width = 1.8.dp.toPx())
        )
    }

    val coreR = radius * (0.20f + 0.08f * pulse)
    val diamond = Path().apply {
        moveTo(center.x, center.y - coreR)
        lineTo(center.x + coreR * 0.78f, center.y)
        lineTo(center.x, center.y + coreR)
        lineTo(center.x - coreR * 0.78f, center.y)
        close()
    }
    drawPath(diamond, color = accent.copy(alpha = 0.85f * pulse))
    drawCircle(
        color = Color.White.copy(alpha = 0.75f * pulse),
        radius = coreR * 0.25f,
        center = center
    )
}
