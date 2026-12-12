package dev.wumbo.sdm.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import dev.wumbo.sdm.data.BackgroundStyle
import dev.wumbo.sdm.data.SdmPrefs
import dev.wumbo.sdm.data.ThemeMode
import dev.wumbo.sdm.ui.theme.isSdmDarkTheme
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

private data class ParticlePoint(val x: Float, val y: Float, val r: Float, val phase: Float)

@Composable
fun ThemeBackgroundCanvas(
    style: BackgroundStyle,
    modifier: Modifier = Modifier
) {
    if (style == BackgroundStyle.NONE) return

    val settings by SdmPrefs.settings.collectAsState()
    val isDark = isSdmDarkTheme()
    val isAmoled = settings.themeMode == ThemeMode.AMOLED

    val elapsedSecState = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var startMs = -1L
        while (true) {
            withFrameMillis { ms ->
                if (startMs < 0L) startMs = ms
                elapsedSecState.floatValue = (ms - startMs) / 1000f
            }
        }
    }

    val particles = remember {
        val rng = Random(42)
        List(32) {
            ParticlePoint(
                x = rng.nextFloat(),
                y = rng.nextFloat() * 0.78f,
                r = 1.1f + rng.nextFloat() * 2.1f,
                phase = rng.nextFloat() * 6.28f
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val p1 = Path()
                val p2 = Path()
                val p3 = Path()

                val bgBrush = when {
                    isAmoled -> Brush.verticalGradient(listOf(Color.Black, Color(0xFF050508), Color.Black))
                    !isDark -> when (style) {
                        BackgroundStyle.STARRY_DUNES -> Brush.verticalGradient(listOf(Color(0xFFE8F1FF), Color(0xFFF3E8FF), Color(0xFFFFEDE1)))
                        BackgroundStyle.OCEAN_WAVES -> Brush.verticalGradient(listOf(Color(0xFFE3F6FF), Color(0xFFCCF0FA), Color(0xFFB3E5FC)))
                        BackgroundStyle.MOON_RAIN -> Brush.verticalGradient(listOf(Color(0xFFE9EEF5), Color(0xFFDCE6F2), Color(0xFFCFE0F0)))
                        BackgroundStyle.AURORA -> Brush.verticalGradient(listOf(Color(0xFFE8FFF8), Color(0xFFE4F4FF), Color(0xFFF1E8FF)))
                        BackgroundStyle.SAKURA_BREEZE -> Brush.verticalGradient(listOf(Color(0xFFFFF0F5), Color(0xFFFFE4EE), Color(0xFFFCE4EC)))
                        BackgroundStyle.SUNSET_GLOW -> Brush.verticalGradient(listOf(Color(0xFFFFF3E0), Color(0xFFFFE0B2), Color(0xFFFFCCBC)))
                        BackgroundStyle.CYBER_GRID -> Brush.verticalGradient(listOf(Color(0xFFF0F4FF), Color(0xFFE8EDFF), Color(0xFFEDE7F6)))
                        BackgroundStyle.NONE -> Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
                    }
                    else -> when (style) {
                        BackgroundStyle.STARRY_DUNES -> Brush.verticalGradient(listOf(Color(0xFF12101B), Color(0xFF231C30), Color(0xFF3A2838)))
                        BackgroundStyle.OCEAN_WAVES -> Brush.verticalGradient(listOf(Color(0xFF0A141E), Color(0xFF0D2333), Color(0xFF0E384A)))
                        BackgroundStyle.MOON_RAIN -> Brush.verticalGradient(listOf(Color(0xFF0B101C), Color(0xFF121C2E), Color(0xFF16273B)))
                        BackgroundStyle.AURORA -> Brush.verticalGradient(listOf(Color(0xFF071119), Color(0xFF0B1F2A), Color(0xFF12152E)))
                        BackgroundStyle.SAKURA_BREEZE -> Brush.verticalGradient(listOf(Color(0xFF1C101B), Color(0xFF2B1628), Color(0xFF3A1C33)))
                        BackgroundStyle.SUNSET_GLOW -> Brush.verticalGradient(listOf(Color(0xFF1C1117), Color(0xFF361922), Color(0xFF4D2322)))
                        BackgroundStyle.CYBER_GRID -> Brush.verticalGradient(listOf(Color(0xFF090B16), Color(0xFF13162B), Color(0xFF1B1033)))
                        BackgroundStyle.NONE -> Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
                    }
                }

                onDrawBehind {
                    val elapsedSec = elapsedSecState.floatValue
                    val phase = elapsedSec * 0.62831855f
                    val drift = elapsedSec * 0.15384616f
                    val w = size.width
                    val h = size.height
                    drawRect(brush = bgBrush)

                    when (style) {
                        BackgroundStyle.STARRY_DUNES -> {
                            if (isDark) {
                                val mc = Offset(w * 0.80f, h * 0.24f)
                                drawCircle(Color(0xFFE7D3A3).copy(alpha = 0.20f), 30f, mc)
                                drawCircle(Color(0xFFE7D3A3).copy(alpha = 0.85f), 17f, mc)
                                drawCircle(if (isAmoled) Color.Black else Color(0xFF1A1526), 14f, Offset(mc.x + 6f, mc.y - 4f))
                                for (s in particles) {
                                    val a = 0.25f + 0.65f * ((sin(phase + s.phase) + 1f) * 0.5f)
                                    drawCircle(Color.White.copy(alpha = a), s.r, Offset(w * s.x, h * s.y))
                                }
                                drawWaveCached(p1, w, h, h * 0.68f, 13f, 1.4f, phase * 0.4f, Color(0xFF42304A).copy(alpha = if (isAmoled) 0.4f else 0.7f))
                                drawWaveCached(p2, w, h, h * 0.79f, 15f, 1.8f, -phase * 0.5f, Color(0xFF6B4845).copy(alpha = if (isAmoled) 0.45f else 0.75f))
                                drawWaveCached(p3, w, h, h * 0.89f, 11f, 1.2f, phase * 0.6f, Color(0xFF915C3F).copy(alpha = if (isAmoled) 0.5f else 0.85f))
                            } else {
                                val sc = Offset(w * 0.80f, h * 0.24f)
                                drawCircle(Color(0xFFFFB74D).copy(alpha = 0.28f), 32f, sc)
                                drawCircle(Color(0xFFFFA726).copy(alpha = 0.85f), 18f, sc)
                                drawWaveCached(p1, w, h, h * 0.68f, 13f, 1.4f, phase * 0.4f, Color(0xFFD1C4E9).copy(alpha = 0.65f))
                                drawWaveCached(p2, w, h, h * 0.79f, 15f, 1.8f, -phase * 0.5f, Color(0xFFFFCCBC).copy(alpha = 0.75f))
                                drawWaveCached(p3, w, h, h * 0.89f, 11f, 1.2f, phase * 0.6f, Color(0xFFFFAB91).copy(alpha = 0.85f))
                            }
                        }

                        BackgroundStyle.OCEAN_WAVES -> {
                            val bubbleColor = if (isDark) Color(0xFF80DEEA).copy(alpha = 0.22f) else Color(0xFF0288D1).copy(alpha = 0.20f)
                            for (i in 0 until 14) {
                                val s = particles[i]
                                val yFrac = (s.y + 1f - drift * (0.4f + (i % 3) * 0.2f)) % 1f
                                drawCircle(bubbleColor, s.r * 1.3f, Offset(w * s.x, h * yFrac))
                            }
                            if (isDark) {
                                val aScale = if (isAmoled) 0.45f else 1f
                                drawWaveCached(p1, w, h, h * 0.66f, 13f, 1.7f, phase, Color(0xFF13485C).copy(alpha = 0.65f * aScale))
                                drawWaveCached(p2, w, h, h * 0.77f, 15f, 2.1f, phase + 1.5f, Color(0xFF17607A).copy(alpha = 0.72f * aScale))
                                drawWaveCached(p3, w, h, h * 0.88f, 11f, 1.4f, phase + 3.0f, Color(0xFF1C7A94).copy(alpha = 0.82f * aScale))
                            } else {
                                drawWaveCached(p1, w, h, h * 0.66f, 13f, 1.7f, phase, Color(0xFF81D4FA).copy(alpha = 0.55f))
                                drawWaveCached(p2, w, h, h * 0.77f, 15f, 2.1f, phase + 1.5f, Color(0xFF4FC3F7).copy(alpha = 0.60f))
                                drawWaveCached(p3, w, h, h * 0.88f, 11f, 1.4f, phase + 3.0f, Color(0xFF29B6F6).copy(alpha = 0.68f))
                            }
                        }

                        BackgroundStyle.MOON_RAIN -> {
                            val mc = Offset(w * 0.82f, h * 0.23f)
                            val moonColor = if (isDark) Color(0xFFD6CEAE) else Color(0xFF90A4AE)
                            drawCircle(moonColor.copy(alpha = 0.18f), 32f, mc)
                            drawCircle(moonColor.copy(alpha = 0.85f), 18f, mc)
                            val streakColor = if (isDark) Color(0xFF90CAF9).copy(alpha = 0.24f) else Color(0xFF1E88E5).copy(alpha = 0.20f)
                            for (i in 0 until 18) {
                                val s = particles[i]
                                val x = w * s.x
                                val y = ((s.y + drift * 1.4f) % 1f) * h
                                drawLine(streakColor, Offset(x, y), Offset(x - 4f, y + 15f), 1.5f)
                            }
                            if (isDark) {
                                val aScale = if (isAmoled) 0.45f else 1f
                                drawWaveCached(p1, w, h, h * 0.76f, 11f, 1.6f, phase * 0.7f, Color(0xFF1B2E45).copy(alpha = 0.85f * aScale))
                                drawWaveCached(p2, w, h, h * 0.87f, 9f, 2.0f, -phase * 0.8f, Color(0xFF132236).copy(alpha = 0.92f * aScale))
                            } else {
                                drawWaveCached(p1, w, h, h * 0.76f, 11f, 1.6f, phase * 0.7f, Color(0xFFB0BEC5).copy(alpha = 0.60f))
                                drawWaveCached(p2, w, h, h * 0.87f, 9f, 2.0f, -phase * 0.8f, Color(0xFF90A4AE).copy(alpha = 0.70f))
                            }
                        }

                        BackgroundStyle.AURORA -> {
                            val a = if (isDark) (if (isAmoled) 0.12f else 0.15f) else 0.22f
                            drawWaveCached(p1, w, h, h * 0.35f, 24f, 1.3f, phase, Color(0xFF00E5FF).copy(alpha = a))
                            drawWaveCached(p2, w, h, h * 0.48f, 22f, 1.7f, phase + 2.1f, Color(0xFF00E676).copy(alpha = a))
                            drawWaveCached(p3, w, h, h * 0.62f, 18f, 1.5f, -phase, Color(0xFF7C4DFF).copy(alpha = a))
                        }

                        BackgroundStyle.SAKURA_BREEZE -> {
                            val petalColor = if (isDark) Color(0xFFF48FB1).copy(alpha = 0.42f) else Color(0xFFEC407A).copy(alpha = 0.35f)
                            for (i in 0 until 20) {
                                val s = particles[i]
                                val x = ((s.x + drift * 0.35f + sin(phase + s.phase) * 0.04f) % 1f) * w
                                val y = ((s.y + drift * 0.9f) % 1f) * h
                                drawCircle(petalColor, s.r * 1.5f, Offset(x, y))
                            }
                            val hillA = if (isDark) Color(0xFF5C2449).copy(alpha = if (isAmoled) 0.4f else 0.7f) else Color(0xFFF8BBD0).copy(alpha = 0.65f)
                            val hillB = if (isDark) Color(0xFF883367).copy(alpha = if (isAmoled) 0.45f else 0.78f) else Color(0xFFF48FB1).copy(alpha = 0.65f)
                            drawWaveCached(p1, w, h, h * 0.74f, 13f, 1.4f, phase * 0.5f, hillA)
                            drawWaveCached(p2, w, h, h * 0.87f, 10f, 1.8f, -phase * 0.4f, hillB)
                        }

                        BackgroundStyle.SUNSET_GLOW -> {
                            val sunC = Offset(w * 0.50f, h * 0.56f)
                            val sunColor = if (isDark) Color(0xFFFF7043) else Color(0xFFFF9800)
                            drawCircle(sunColor.copy(alpha = 0.22f), 46f, sunC)
                            drawCircle(sunColor.copy(alpha = 0.65f), 26f, sunC)
                            val h1 = if (isDark) Color(0xFF5D2A2C).copy(alpha = if (isAmoled) 0.45f else 0.75f) else Color(0xFFFFB74D).copy(alpha = 0.60f)
                            val h2 = if (isDark) Color(0xFF8D3B32).copy(alpha = if (isAmoled) 0.5f else 0.82f) else Color(0xFFFF8A65).copy(alpha = 0.72f)
                            drawWaveCached(p1, w, h, h * 0.72f, 12f, 1.5f, phase * 0.3f, h1)
                            drawWaveCached(p2, w, h, h * 0.86f, 10f, 1.9f, -phase * 0.4f, h2)
                        }

                        BackgroundStyle.CYBER_GRID -> {
                            val gridColor = if (isDark) Color(0xFF38BDF8).copy(alpha = 0.14f) else Color(0xFF3B82F6).copy(alpha = 0.12f)
                            val step = 42f
                            var x = 0f
                            while (x < w) {
                                drawLine(gridColor, Offset(x, 0f), Offset(x, h), 1f)
                                x += step
                            }
                            var y = (drift * step) % step
                            while (y < h) {
                                drawLine(gridColor, Offset(0f, y), Offset(w, y), 1f)
                                y += step
                            }
                            val dotColor = if (isDark) Color(0xFFA855F7).copy(alpha = 0.35f) else Color(0xFF7C3AED).copy(alpha = 0.25f)
                            for (i in 0 until 12) {
                                val s = particles[i]
                                drawCircle(dotColor, s.r * 1.4f, Offset(w * s.x, h * s.y))
                            }
                        }

                        BackgroundStyle.NONE -> Unit
                    }
                }
            }
    )
}

private fun DrawScope.drawWaveCached(
    path: Path,
    w: Float,
    h: Float,
    baseY: Float,
    amp: Float,
    freq: Float,
    phase: Float,
    color: Color
) {
    path.reset()
    path.moveTo(0f, h)
    val steps = 16
    val dx = w / steps
    for (i in 0..steps) {
        val x = i * dx
        val normX = (x / w) * (2f * PI.toFloat()) * freq
        val y = baseY + sin(normX + phase) * amp
        path.lineTo(x, y)
    }
    path.lineTo(w, h)
    path.close()
    drawPath(path = path, color = color)
}
