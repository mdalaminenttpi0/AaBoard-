package com.example.ime

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.testTag
import com.example.data.KeyboardBackgroundAnimation
import com.example.data.KeyboardThemePalette
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

private const val TWO_PI = (2.0 * PI).toFloat()

/**
 * Renders silky-smooth, seamlessly looping procedural Canvas animations behind the keyboard keys.
 * Uses integer frequencies & speeds over a single normalized [0f..1f] master phase so every particle
 * wraps seamlessly with zero pop or stutter, while reading animation state strictly inside DrawScope.
 */
@Composable
fun KeyboardBackgroundAnimationLayer(
    animationType: KeyboardBackgroundAnimation,
    intensity: Float,
    palette: KeyboardThemePalette,
    modifier: Modifier = Modifier
) {
    if (animationType == KeyboardBackgroundAnimation.NONE) return

    val infiniteTransition = rememberInfiniteTransition(label = "aa_kb_bg_anim")
    val phaseState = infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 18_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "aa_kb_bg_phase"
    )

    val reusablePath = remember { Path() }
    val reusableSecondaryPath = remember { Path() }
    val clampedIntensity = intensity.coerceIn(0.25f, 1f)

    Canvas(
        modifier = modifier
            .clipToBounds()
            .testTag("kb_bg_animation_${animationType.name.lowercase()}")
    ) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        val t = phaseState.value
        when (animationType) {
            KeyboardBackgroundAnimation.NONE -> Unit
            KeyboardBackgroundAnimation.BUTTERFLY -> drawButterflies(
                t = t,
                intensity = clampedIntensity,
                palette = palette,
                wingPath = reusablePath,
                accentPath = reusableSecondaryPath
            )
            KeyboardBackgroundAnimation.RAIN -> drawRain(
                t = t,
                intensity = clampedIntensity,
                palette = palette
            )
            KeyboardBackgroundAnimation.HEART -> drawHearts(
                t = t,
                intensity = clampedIntensity,
                palette = palette,
                heartPath = reusablePath
            )
            KeyboardBackgroundAnimation.CLOUDS -> drawClouds(
                t = t,
                intensity = clampedIntensity,
                palette = palette
            )
            KeyboardBackgroundAnimation.FIREFLIES -> drawFireflies(
                t = t,
                intensity = clampedIntensity,
                palette = palette
            )
            KeyboardBackgroundAnimation.SNOW -> drawSnow(
                t = t,
                intensity = clampedIntensity,
                palette = palette
            )
            KeyboardBackgroundAnimation.PETALS -> drawSakuraPetals(
                t = t,
                intensity = clampedIntensity,
                palette = palette,
                petalPath = reusablePath
            )
            KeyboardBackgroundAnimation.STARS -> drawStarlight(
                t = t,
                intensity = clampedIntensity,
                palette = palette,
                starPath = reusablePath
            )
        }
    }
}

private data class ButterflySeed(
    val xOffset: Float,
    val yCenter: Float,
    val xAmp: Float,
    val yAmp: Float,
    val xCycles: Int,
    val yCycles: Int,
    val phase: Float,
    val flapCycles: Int,
    val scale: Float,
    val primaryColor: Color,
    val accentColor: Color
)

private val butterflySeeds = listOf(
    ButterflySeed(0.16f, 0.30f, 0.28f, 0.18f, 1, 2, 0.05f, 32, 1.05f, Color(0xFF38BDF8), Color(0xFFE0F2FE)),
    ButterflySeed(0.52f, 0.62f, 0.34f, 0.22f, 1, 3, 0.28f, 28, 1.18f, Color(0xFFF472B6), Color(0xFFFDE68A)),
    ButterflySeed(0.80f, 0.26f, 0.24f, 0.20f, 2, 1, 0.52f, 36, 0.92f, Color(0xFFA78BFA), Color(0xFFF5D0FE)),
    ButterflySeed(0.35f, 0.78f, 0.30f, 0.16f, 1, 2, 0.71f, 30, 0.88f, Color(0xFF34D399), Color(0xFFA7F3D0)),
    ButterflySeed(0.72f, 0.68f, 0.26f, 0.20f, 1, 2, 0.14f, 34, 1.00f, Color(0xFFFB923C), Color(0xFFFEF08A)),
    ButterflySeed(0.24f, 0.50f, 0.32f, 0.24f, 2, 3, 0.86f, 38, 0.80f, Color(0xFF22D3EE), Color(0xFFBAE6FD)),
    ButterflySeed(0.60f, 0.22f, 0.22f, 0.15f, 1, 2, 0.42f, 26, 0.95f, Color(0xFFFB7185), Color(0xFFFECDD3))
)

private fun DrawScope.drawButterflies(
    t: Float,
    intensity: Float,
    palette: KeyboardThemePalette,
    wingPath: Path,
    accentPath: Path
) {
    val baseSize = (size.minDimension * 0.085f).coerceIn(13f, 28f)
    val bodyColor = if (palette.isLight) Color(0xFF1E293B) else Color(0xFFF8FAFC)

    butterflySeeds.forEach { seed ->
        val angleX = TWO_PI * (t * seed.xCycles + seed.phase)
        val angleY = TWO_PI * (t * seed.yCycles + seed.phase * 1.3f)
        val cx = (seed.xOffset + seed.xAmp * sin(angleX)) * size.width
        val cy = (seed.yCenter + seed.yAmp * cos(angleY)) * size.height

        // Compute smooth velocity tangent so butterfly faces its flight direction
        val vx = seed.xAmp * seed.xCycles * cos(angleX) * size.width
        val vy = -seed.yAmp * seed.yCycles * sin(angleY) * size.height
        val headingDeg = (atan2(vy, vx) * (180.0 / PI)).toFloat() + 90f

        val flap = 0.22f + 0.78f * abs(sin(TWO_PI * (t * seed.flapCycles + seed.phase)))
        val r = baseSize * seed.scale
        val wingAlpha = (0.72f * intensity).coerceIn(0.18f, 0.92f)

        withTransform({
            translate(left = cx, top = cy)
            rotate(degrees = headingDeg, pivot = Offset.Zero)
        }) {
            // Soft iridescent glow aura behind butterfly
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        seed.primaryColor.copy(alpha = 0.26f * intensity),
                        Color.Transparent
                    ),
                    center = Offset.Zero,
                    radius = r * 1.65f
                ),
                radius = r * 1.65f,
                center = Offset.Zero
            )

            // Draw symmetric left (-1f) and right (+1f) sculpted forewing + hindwing
            for (side in listOf(-1f, 1f)) {
                val sx = side * flap
                wingPath.reset()
                // Upper forewing
                wingPath.moveTo(0f, -r * 0.10f)
                wingPath.cubicTo(
                    sx * r * 0.55f, -r * 1.15f,
                    sx * r * 1.48f, -r * 0.82f,
                    sx * r * 1.05f, -r * 0.02f
                )
                // Lower hindwing
                wingPath.cubicTo(
                    sx * r * 1.15f, r * 0.55f,
                    sx * r * 0.52f, r * 1.02f,
                    0f, r * 0.36f
                )
                wingPath.close()

                drawPath(
                    path = wingPath,
                    brush = Brush.radialGradient(
                        colors = listOf(
                            seed.accentColor.copy(alpha = wingAlpha),
                            seed.primaryColor.copy(alpha = wingAlpha * 0.92f),
                            seed.primaryColor.copy(alpha = wingAlpha * 0.45f)
                        ),
                        center = Offset(sx * r * 0.45f, -r * 0.2f),
                        radius = r * 1.35f
                    )
                )
                drawPath(
                    path = wingPath,
                    color = seed.accentColor.copy(alpha = wingAlpha * 0.55f),
                    style = Stroke(width = 1.1f)
                )

                // Shimmering wing spot
                accentPath.reset()
                accentPath.addOval(
                    androidx.compose.ui.geometry.Rect(
                        left = minOf(sx * r * 0.36f, sx * r * 0.72f),
                        top = -r * 0.54f,
                        right = maxOf(sx * r * 0.36f, sx * r * 0.72f),
                        bottom = -r * 0.22f
                    )
                )
                drawPath(
                    path = accentPath,
                    color = Color.White.copy(alpha = 0.55f * intensity)
                )
            }

            // Slender body & curved antennae
            drawLine(
                color = bodyColor.copy(alpha = 0.82f * intensity),
                start = Offset(0f, -r * 0.42f),
                end = Offset(0f, r * 0.48f),
                strokeWidth = (r * 0.13f).coerceAtLeast(1.6f),
                cap = StrokeCap.Round
            )
            drawLine(
                color = bodyColor.copy(alpha = 0.65f * intensity),
                start = Offset(0f, -r * 0.40f),
                end = Offset(-r * 0.26f, -r * 0.74f),
                strokeWidth = 1.1f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = bodyColor.copy(alpha = 0.65f * intensity),
                start = Offset(0f, -r * 0.40f),
                end = Offset(r * 0.26f, -r * 0.74f),
                strokeWidth = 1.1f,
                cap = StrokeCap.Round
            )
        }
    }
}

private data class RainDropSeed(
    val startX: Float,
    val startY: Float,
    val speedCycles: Int,
    val lengthFactor: Float,
    val depth: Float // 0.45f far .. 1.0f near
)

private val rainSeeds = List(40) { i ->
    val frac = (i * 0.618034f) % 1f
    val yFrac = ((i * 0.371f) + 0.13f) % 1f
    val near = (i % 3 == 0)
    RainDropSeed(
        startX = frac,
        startY = yFrac,
        speedCycles = if (near) 12 + (i % 4) else 8 + (i % 3),
        lengthFactor = if (near) 0.12f else 0.075f,
        depth = if (near) 0.95f else 0.52f
    )
}

private fun DrawScope.drawRain(
    t: Float,
    intensity: Float,
    palette: KeyboardThemePalette
) {
    val dropMainColor = if (palette.isLight) Color(0xFF0284C7) else Color(0xFF7DD3FC)
    val dropHighlight = if (palette.isLight) Color(0xFF0369A1) else Color(0xFFE0F2FE)
    val slantX = -size.width * 0.055f

    // Subtle atmospheric rain mist gradient at top
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                dropMainColor.copy(alpha = 0.12f * intensity),
                Color.Transparent
            )
        )
    )

    rainSeeds.forEach { drop ->
        val progress = (drop.startY + t * drop.speedCycles) % 1f
        val headY = progress * (size.height + 50f) - 25f
        val headX = ((drop.startX - progress * 0.08f + 1f) % 1f) * size.width
        val len = size.height * drop.lengthFactor
        val tailX = headX - slantX * (len / size.height) * 2.2f
        val tailY = headY - len
        val alpha = (0.28f + 0.56f * drop.depth) * intensity

        drawLine(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.Transparent,
                    dropMainColor.copy(alpha = alpha * 0.7f),
                    dropHighlight.copy(alpha = alpha)
                ),
                start = Offset(tailX, tailY),
                end = Offset(headX, headY)
            ),
            start = Offset(tailX, tailY),
            end = Offset(headX, headY),
            strokeWidth = if (drop.depth > 0.8f) 2.2f else 1.25f,
            cap = StrokeCap.Round
        )
    }

    // Soft expanding splash ripples along the lower zone
    for (i in 0 until 8) {
        val ripplePhase = ((t * 9f) + i * 0.125f) % 1f
        val rx = (((i * 0.137f) + 0.07f) % 0.92f + 0.04f) * size.width
        val ry = size.height * (0.76f + (i % 3) * 0.08f)
        val radius = (6f + ripplePhase * 22f)
        val rippleAlpha = (1f - ripplePhase) * 0.42f * intensity
        drawOval(
            color = dropHighlight.copy(alpha = rippleAlpha),
            topLeft = Offset(rx - radius, ry - radius * 0.36f),
            size = androidx.compose.ui.geometry.Size(radius * 2f, radius * 0.72f),
            style = Stroke(width = 1.2f)
        )
    }
}

private data class HeartSeed(
    val xBase: Float,
    val startY: Float,
    val speedCycles: Int,
    val swayAmp: Float,
    val swayCycles: Int,
    val sizeScale: Float,
    val color: Color,
    val glowColor: Color
)

private val heartSeeds = listOf(
    HeartSeed(0.09f, 0.10f, 2, 0.04f, 3, 1.05f, Color(0xFFFB7185), Color(0xFFFFE4E6)),
    HeartSeed(0.21f, 0.65f, 3, 0.03f, 4, 0.82f, Color(0xFFF43F5E), Color(0xFFFECDD3)),
    HeartSeed(0.32f, 0.35f, 2, 0.05f, 2, 1.20f, Color(0xFFEC4899), Color(0xFFFBCFE8)),
    HeartSeed(0.44f, 0.88f, 3, 0.035f, 3, 0.90f, Color(0xFFE879F9), Color(0xFFF5D0FE)),
    HeartSeed(0.56f, 0.22f, 2, 0.045f, 4, 1.12f, Color(0xFFFF6B8B), Color(0xFFFFD6E0)),
    HeartSeed(0.68f, 0.74f, 3, 0.03f, 3, 0.78f, Color(0xFFFB7185), Color(0xFFFECDD3)),
    HeartSeed(0.79f, 0.46f, 2, 0.04f, 2, 1.15f, Color(0xFFF472B6), Color(0xFFFCE7F3)),
    HeartSeed(0.91f, 0.14f, 3, 0.035f, 4, 0.94f, Color(0xFFE11D48), Color(0xFFFDA4AF)),
    HeartSeed(0.14f, 0.82f, 4, 0.025f, 5, 0.68f, Color(0xFFF9A8D4), Color(0xFFFFFFFF)),
    HeartSeed(0.49f, 0.55f, 4, 0.03f, 4, 0.72f, Color(0xFFFB7185), Color(0xFFFFE4E6)),
    HeartSeed(0.74f, 0.05f, 4, 0.028f, 5, 0.66f, Color(0xFFF472B6), Color(0xFFFDF2F8)),
    HeartSeed(0.86f, 0.62f, 2, 0.04f, 3, 1.00f, Color(0xFFEC4899), Color(0xFFFBCFE8)),
    HeartSeed(0.38f, 0.08f, 3, 0.032f, 3, 0.86f, Color(0xFFF43F5E), Color(0xFFFECDD3)),
    HeartSeed(0.62f, 0.92f, 2, 0.038f, 2, 0.96f, Color(0xFFD946EF), Color(0xFFF5D0FE)),
    HeartSeed(0.26f, 0.48f, 3, 0.028f, 4, 0.74f, Color(0xFFFF758F), Color(0xFFFFE4E6)),
    HeartSeed(0.05f, 0.40f, 3, 0.03f, 3, 0.80f, Color(0xFFEC4899), Color(0xFFFBCFE8))
)

private fun DrawScope.drawHearts(
    t: Float,
    intensity: Float,
    palette: KeyboardThemePalette,
    heartPath: Path
) {
    val baseRadius = (size.minDimension * 0.058f).coerceIn(10f, 22f)

    heartSeeds.forEach { seed ->
        val progress = (seed.startY + t * seed.speedCycles) % 1f
        // Float gently upward from bottom (1.12) to top (-0.12)
        val cy = (1.12f - progress * 1.24f) * size.height
        val sway = sin(TWO_PI * (t * seed.swayCycles + seed.startY)) * seed.swayAmp * size.width
        val cx = seed.xBase * size.width + sway
        val pulse = 0.92f + 0.14f * sin(TWO_PI * (t * 6f + seed.xBase))
        val r = baseRadius * seed.sizeScale * pulse
        val edgeFade = when {
            progress < 0.12f -> progress / 0.12f
            progress > 0.85f -> (1f - progress) / 0.15f
            else -> 1f
        }.coerceIn(0f, 1f)
        val alpha = (0.72f * intensity * edgeFade).coerceIn(0f, 0.92f)
        if (alpha <= 0.02f) return@forEach

        val tiltDeg = cos(TWO_PI * (t * seed.swayCycles + seed.startY)) * 12f
        val glowAlpha = (if (palette.isLight) 0.18f else 0.28f) * intensity * edgeFade

        withTransform({
            translate(left = cx, top = cy)
            rotate(degrees = tiltDeg, pivot = Offset.Zero)
        }) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(seed.color.copy(alpha = glowAlpha), Color.Transparent),
                    center = Offset.Zero,
                    radius = r * 1.75f
                ),
                radius = r * 1.75f,
                center = Offset.Zero
            )

            heartPath.reset()
            heartPath.moveTo(0f, r * 0.85f)
            heartPath.cubicTo(-r * 1.25f, r * 0.12f, -r * 1.15f, -r * 0.98f, 0f, -r * 0.30f)
            heartPath.cubicTo(r * 1.15f, -r * 0.98f, r * 1.25f, r * 0.12f, 0f, r * 0.85f)
            heartPath.close()

            drawPath(
                path = heartPath,
                brush = Brush.linearGradient(
                    colors = listOf(
                        seed.glowColor.copy(alpha = alpha),
                        seed.color.copy(alpha = alpha)
                    ),
                    start = Offset(-r * 0.5f, -r * 0.7f),
                    end = Offset(r * 0.5f, r * 0.8f)
                )
            )
            // Specular heart shine
            drawCircle(
                color = Color.White.copy(alpha = 0.45f * alpha),
                radius = r * 0.18f,
                center = Offset(-r * 0.36f, -r * 0.26f)
            )
        }
    }
}

private data class CloudSeed(
    val startX: Float,
    val yFrac: Float,
    val speedCycles: Int,
    val scale: Float,
    val depthAlpha: Float
)

private val cloudSeeds = listOf(
    CloudSeed(0.05f, 0.22f, 1, 1.25f, 0.42f),
    CloudSeed(0.45f, 0.16f, 1, 0.95f, 0.35f),
    CloudSeed(0.78f, 0.32f, 2, 1.10f, 0.50f),
    CloudSeed(0.22f, 0.58f, 2, 1.35f, 0.55f),
    CloudSeed(0.62f, 0.72f, 1, 1.18f, 0.46f),
    CloudSeed(0.88f, 0.84f, 2, 0.92f, 0.44f),
    CloudSeed(0.36f, 0.86f, 1, 1.05f, 0.38f)
)

private fun DrawScope.drawClouds(
    t: Float,
    intensity: Float,
    palette: KeyboardThemePalette
) {
    val skyTint = if (palette.isLight) Color(0xFF38BDF8) else Color(0xFF60A5FA)
    val cloudColor = if (palette.isLight) Color(0xFFFFFFFF) else Color(0xFFE2E8F0)
    val cloudShadow = if (palette.isLight) Color(0xFFBAE6FD) else Color(0xFF94A3B8)

    // Subtle atmospheric sky wash
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                skyTint.copy(alpha = 0.16f * intensity),
                Color.Transparent,
                skyTint.copy(alpha = 0.08f * intensity)
            )
        )
    )

    val unit = (size.minDimension * 0.16f).coerceIn(22f, 54f)

    cloudSeeds.forEach { cloud ->
        val progress = (cloud.startX + t * cloud.speedCycles) % 1f
        val cx = (progress * 1.44f - 0.22f) * size.width
        val cy = cloud.yFrac * size.height + sin(TWO_PI * (t * 2f + cloud.startX)) * 5f
        val s = unit * cloud.scale
        val alpha = (cloud.depthAlpha * intensity).coerceIn(0.12f, 0.75f)

        val puffs = listOf(
            Triple(-s * 0.78f, s * 0.12f, s * 0.50f),
            Triple(-s * 0.32f, -s * 0.16f, s * 0.64f),
            Triple(s * 0.24f, -s * 0.20f, s * 0.70f),
            Triple(s * 0.74f, s * 0.08f, s * 0.52f),
            Triple(0f, s * 0.16f, s * 0.56f)
        )
        puffs.forEach { (ox, oy, rad) ->
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        cloudColor.copy(alpha = alpha),
                        cloudShadow.copy(alpha = alpha * 0.55f),
                        Color.Transparent
                    ),
                    center = Offset(cx + ox, cy + oy - rad * 0.15f),
                    radius = rad * 1.25f
                ),
                radius = rad * 1.25f,
                center = Offset(cx + ox, cy + oy)
            )
        }
    }
}

private data class FireflySeed(
    val xBase: Float,
    val yBase: Float,
    val xAmp: Float,
    val yAmp: Float,
    val xFreq: Int,
    val yFreq: Int,
    val glowFreq: Int,
    val phase: Float,
    val color: Color
)

private val fireflySeeds = List(22) { i ->
    val colors = listOf(
        Color(0xFFFDE047),
        Color(0xFFFACC15),
        Color(0xFF4ADE80),
        Color(0xFFFB923C),
        Color(0xFFA3E635)
    )
    FireflySeed(
        xBase = ((i * 0.618034f) % 0.86f) + 0.07f,
        yBase = ((i * 0.381966f) % 0.80f) + 0.10f,
        xAmp = 0.05f + (i % 4) * 0.02f,
        yAmp = 0.06f + (i % 3) * 0.025f,
        xFreq = 1 + (i % 3),
        yFreq = 1 + ((i + 1) % 3),
        glowFreq = 3 + (i % 5),
        phase = (i * 0.19f) % 1f,
        color = colors[i % colors.size]
    )
}

private fun DrawScope.drawFireflies(
    t: Float,
    intensity: Float,
    palette: KeyboardThemePalette
) {
    val boost = if (palette.isLight) 0.85f else 1.0f
    fireflySeeds.forEach { fly ->
        val cx = (fly.xBase + fly.xAmp * sin(TWO_PI * (t * fly.xFreq + fly.phase))) * size.width
        val cy = (fly.yBase + fly.yAmp * cos(TWO_PI * (t * fly.yFreq + fly.phase * 1.4f))) * size.height
        val breath = 0.25f + 0.75f * (0.5f + 0.5f * sin(TWO_PI * (t * fly.glowFreq + fly.phase)))
        val radius = 10f + 12f * breath
        val alpha = (breath * intensity * boost).coerceIn(0.08f, 0.95f)

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = alpha * 0.9f),
                    fly.color.copy(alpha = alpha * 0.65f),
                    fly.color.copy(alpha = alpha * 0.18f),
                    Color.Transparent
                ),
                center = Offset(cx, cy),
                radius = radius
            ),
            radius = radius,
            center = Offset(cx, cy)
        )
    }
}

private data class SnowSeed(
    val xBase: Float,
    val startY: Float,
    val speedCycles: Int,
    val swayAmp: Float,
    val swayFreq: Int,
    val radius: Float,
    val isCrystal: Boolean
)

private val snowSeeds = List(32) { i ->
    SnowSeed(
        xBase = (i * 0.618034f) % 1f,
        startY = (i * 0.317f) % 1f,
        speedCycles = 2 + (i % 3),
        swayAmp = 0.025f + (i % 4) * 0.01f,
        swayFreq = 2 + (i % 3),
        radius = if (i % 4 == 0) 6.5f else 3.2f + (i % 3),
        isCrystal = (i % 4 == 0)
    )
}

private fun DrawScope.drawSnow(
    t: Float,
    intensity: Float,
    palette: KeyboardThemePalette
) {
    val snowColor = if (palette.isLight) Color(0xFF0284C7) else Color(0xFFF8FAFC)
    val glowColor = if (palette.isLight) Color(0xFF7DD3FC) else Color(0xFFBAE6FD)

    snowSeeds.forEach { flake ->
        val progress = (flake.startY + t * flake.speedCycles) % 1f
        val cy = (progress * 1.16f - 0.08f) * size.height
        val cx = ((flake.xBase + sin(TWO_PI * (t * flake.swayFreq + flake.startY)) * flake.swayAmp + 1f) % 1f) * size.width
        val alpha = (0.76f * intensity).coerceIn(0.2f, 0.92f)

        if (flake.isCrystal) {
            val spin = (t * 360f * flake.speedCycles) % 360f
            rotate(degrees = spin, pivot = Offset(cx, cy)) {
                for (spoke in 0 until 3) {
                    val angle = spoke * (PI / 3.0).toFloat()
                    val dx = cos(angle) * flake.radius
                    val dy = sin(angle) * flake.radius
                    drawLine(
                        color = snowColor.copy(alpha = alpha),
                        start = Offset(cx - dx, cy - dy),
                        end = Offset(cx + dx, cy + dy),
                        strokeWidth = 1.4f,
                        cap = StrokeCap.Round
                    )
                }
            }
            drawCircle(
                color = glowColor.copy(alpha = alpha * 0.35f),
                radius = flake.radius * 1.35f,
                center = Offset(cx, cy)
            )
        } else {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        snowColor.copy(alpha = alpha),
                        glowColor.copy(alpha = alpha * 0.35f),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy),
                    radius = flake.radius * 1.6f
                ),
                radius = flake.radius * 1.6f,
                center = Offset(cx, cy)
            )
        }
    }
}

private data class PetalSeed(
    val startX: Float,
    val startY: Float,
    val speedCycles: Int,
    val spinCycles: Int,
    val scale: Float,
    val color: Color
)

private val petalSeeds = List(20) { i ->
    val colors = listOf(
        Color(0xFFFBCFE8),
        Color(0xFFF9A8D4),
        Color(0xFFF472B6),
        Color(0xFFFECDD3),
        Color(0xFFFFE4E6)
    )
    PetalSeed(
        startX = (i * 0.618034f) % 1f,
        startY = (i * 0.293f) % 1f,
        speedCycles = 2 + (i % 3),
        spinCycles = 3 + (i % 4),
        scale = 0.78f + (i % 4) * 0.14f,
        color = colors[i % colors.size]
    )
}

private fun DrawScope.drawSakuraPetals(
    t: Float,
    intensity: Float,
    palette: KeyboardThemePalette,
    petalPath: Path
) {
    val baseSize = (size.minDimension * 0.048f).coerceIn(8f, 16f)
    val rimColor = if (palette.isLight) Color(0xFFBE185D) else Color.White

    petalSeeds.forEach { petal ->
        val progress = (petal.startY + t * petal.speedCycles) % 1f
        val cy = (progress * 1.18f - 0.09f) * size.height
        val driftX = (petal.startX + progress * 0.28f + sin(TWO_PI * (t * 2f + petal.startX)) * 0.04f) % 1f
        val cx = driftX * size.width
        val r = baseSize * petal.scale
        val flip = 0.35f + 0.65f * abs(cos(TWO_PI * (t * petal.spinCycles + petal.startY)))
        val rotDeg = (t * 360f * petal.spinCycles + petal.startX * 360f) % 360f
        val alpha = (0.78f * intensity).coerceIn(0.2f, 0.92f)

        withTransform({
            translate(left = cx, top = cy)
            rotate(degrees = rotDeg, pivot = Offset.Zero)
        }) {
            petalPath.reset()
            petalPath.moveTo(0f, -r)
            petalPath.cubicTo(r * 0.9f * flip, -r * 0.4f, r * 0.8f * flip, r * 0.7f, 0f, r)
            petalPath.cubicTo(-r * 0.8f * flip, r * 0.7f, -r * 0.9f * flip, -r * 0.4f, 0f, -r)
            petalPath.close()

            drawPath(
                path = petalPath,
                color = petal.color.copy(alpha = alpha)
            )
            drawPath(
                path = petalPath,
                color = rimColor.copy(alpha = alpha * 0.25f),
                style = Stroke(width = 0.9f)
            )
        }
    }
}

private data class StarSeed(
    val x: Float,
    val y: Float,
    val twinkleFreq: Int,
    val phase: Float,
    val size: Float,
    val color: Color
)

private val starSeeds = List(28) { i ->
    val colors = listOf(
        Color(0xFFFEF08A),
        Color(0xFFFFFFFF),
        Color(0xFFBAE6FD),
        Color(0xFFE9D5FF)
    )
    StarSeed(
        x = ((i * 0.618034f) % 0.94f) + 0.03f,
        y = ((i * 0.414213f) % 0.90f) + 0.05f,
        twinkleFreq = 2 + (i % 5),
        phase = (i * 0.23f) % 1f,
        size = if (i % 3 == 0) 8.5f else 5.0f + (i % 3),
        color = colors[i % colors.size]
    )
}

private fun DrawScope.drawStarlight(
    t: Float,
    intensity: Float,
    palette: KeyboardThemePalette,
    starPath: Path
) {
    val lightFallback = Color(0xFF4F46E5)

    starSeeds.forEach { star ->
        val cx = star.x * size.width
        val cy = star.y * size.height
        val twinkle = 0.20f + 0.80f * (0.5f + 0.5f * sin(TWO_PI * (t * star.twinkleFreq + star.phase)))
        val r = star.size * (0.65f + 0.45f * twinkle)
        val alpha = (twinkle * intensity).coerceIn(0.10f, 0.95f)
        val color = if (palette.isLight) lightFallback else star.color

        // Soft halo
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(color.copy(alpha = alpha * 0.35f), Color.Transparent),
                center = Offset(cx, cy),
                radius = r * 1.9f
            ),
            radius = r * 1.9f,
            center = Offset(cx, cy)
        )

        // Crisp 4-point diamond star
        starPath.reset()
        starPath.moveTo(cx, cy - r)
        starPath.quadraticTo(cx, cy, cx + r, cy)
        starPath.quadraticTo(cx, cy, cx, cy + r)
        starPath.quadraticTo(cx, cy, cx - r, cy)
        starPath.quadraticTo(cx, cy, cx, cy - r)
        starPath.close()
        drawPath(path = starPath, color = color.copy(alpha = alpha))
    }

    // Two gentle shooting stars gliding diagonally across the backdrop
    for (s in 0 until 2) {
        val local = (t * 3f + s * 0.5f) % 1f
        if (local < 0.28f) {
            val p = local / 0.28f
            val startX = (0.18f + s * 0.35f) * size.width
            val startY = (0.08f + s * 0.14f) * size.height
            val headX = startX + p * size.width * 0.48f
            val headY = startY + p * size.height * 0.55f
            val tailX = headX - size.width * 0.13f
            val tailY = headY - size.height * 0.15f
            val fade = sin(p * PI.toFloat()).coerceIn(0f, 1f) * intensity
            val streakColor = if (palette.isLight) Color(0xFF6366F1) else Color(0xFFE0F2FE)

            drawLine(
                brush = Brush.linearGradient(
                    colors = listOf(Color.Transparent, streakColor.copy(alpha = fade * 0.9f)),
                    start = Offset(tailX, tailY),
                    end = Offset(headX, headY)
                ),
                start = Offset(tailX, tailY),
                end = Offset(headX, headY),
                strokeWidth = 2.4f,
                cap = StrokeCap.Round
            )
            drawCircle(
                color = Color.White.copy(alpha = fade),
                radius = 2.6f,
                center = Offset(headX, headY)
            )
        }
    }
}
