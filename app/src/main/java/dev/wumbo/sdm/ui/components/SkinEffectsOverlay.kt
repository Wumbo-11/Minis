package dev.wumbo.sdm.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import dev.wumbo.sdm.data.WindowSkin
import kotlin.random.Random

private data class MatrixDrop(val colFrac: Float, val speed: Float, val phase: Float, val trail: Int)

/**
 * Zero-recomposition GPU animated overlays for Living OS Window Skins:
 * - Hacker CRT: Matrix falling code rain + moving CRT scanline sweep
 * - Win 7 Aero: Periodic diagonal frosted glass shimmer
 */
@Composable
fun SkinEffectsOverlay(
    skin: WindowSkin,
    overdrive: Boolean = false,
    paused: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (skin != WindowSkin.RETRO_CRT && skin != WindowSkin.WIN7_AERO) return

    val elapsedState = remember { mutableFloatStateOf(0f) }
    val aeroPath = remember { Path() }
    LaunchedEffect(skin, paused) {
        if (paused) return@LaunchedEffect
        val startMs = System.currentTimeMillis() - (elapsedState.floatValue * 1000f).toLong()
        while (true) {
            elapsedState.floatValue = (System.currentTimeMillis() - startMs) / 1000f
            delay(75L) // ~13fps ultra-low GPU overhead
        }
    }

    val drops = remember {
        val rng = Random(1337)
        List(20) { idx ->
            MatrixDrop(
                colFrac = (idx + 0.5f) / 20f,
                speed = 0.22f + rng.nextFloat() * 0.38f,
                phase = rng.nextFloat(),
                trail = 5 + rng.nextInt(5)
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                val t = elapsedState.floatValue
                val w = size.width
                val h = size.height

                when (skin) {
                    WindowSkin.RETRO_CRT -> {
                        val speedMul = if (overdrive) 2.1f else 1.0f
                        val baseAlpha = if (overdrive) 0.34f else 0.17f
                        val cellH = 9.dp.toPx()
                        val cellW = 4.5.dp.toPx()
                        for (d in drops) {
                            val headY = (((d.phase + t * d.speed * speedMul) % 1.3f) - 0.15f) * h
                            val x = d.colFrac * w
                            for (k in 0 until d.trail) {
                                val y = headY - k * cellH
                                if (y < -cellH || y > h) continue
                                val fade = 1f - (k.toFloat() / d.trail.toFloat())
                                val col = if (k == 0) {
                                    Color(0xFFCCFFE0).copy(alpha = (baseAlpha * 1.8f).coerceAtMost(0.65f))
                                } else {
                                    Color(0xFF00FF66).copy(alpha = (baseAlpha * fade).coerceIn(0.02f, 0.5f))
                                }
                                drawRect(
                                    color = col,
                                    topLeft = Offset(x, y),
                                    size = Size(cellW, cellH * 0.62f)
                                )
                            }
                        }

                        // Subtle CRT scanlines
                        val step = 5.dp.toPx()
                        var sy = 0f
                        while (sy < h) {
                            drawLine(
                                color = Color(0xFF00FF66).copy(alpha = 0.045f),
                                start = Offset(0f, sy),
                                end = Offset(w, sy),
                                strokeWidth = 1f
                            )
                            sy += step
                        }

                        // Moving CRT phosphor sweep beam
                        val sweepY = ((t * 0.18f) % 1.4f - 0.2f) * h
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color(0xFF00FF66).copy(alpha = 0.09f), Color.Transparent),
                                startY = sweepY - 24f,
                                endY = sweepY + 24f
                            ),
                            topLeft = Offset(0f, (sweepY - 24f).coerceAtLeast(0f)),
                            size = Size(w, 48f)
                        )
                    }

                    WindowSkin.WIN7_AERO -> {
                        // Static glass diagonal sheen
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFFBAE6FD).copy(alpha = 0.13f),
                                    Color.Transparent,
                                    Color(0xFF38BDF8).copy(alpha = 0.08f),
                                    Color.Transparent
                                )
                            )
                        )
                        // Periodic soft diagonal Aero shimmer glide every ~5s
                        val cycle = (t % 5.2f) / 5.2f
                        if (cycle < 0.35f) {
                            val p = cycle / 0.35f
                            val cx = (-0.3f + p * 1.6f) * w
                            val bandW = w * 0.22f
                            aeroPath.reset()
                            aeroPath.moveTo(cx, 0f)
                            aeroPath.lineTo(cx + bandW, 0f)
                            aeroPath.lineTo(cx + bandW - h * 0.35f, h)
                            aeroPath.lineTo(cx - h * 0.35f, h)
                            aeroPath.close()
                            drawPath(
                                path = aeroPath,
                                color = Color.White.copy(alpha = 0.08f)
                            )
                        }
                    }

                    else -> Unit
                }
            }
    )
}
