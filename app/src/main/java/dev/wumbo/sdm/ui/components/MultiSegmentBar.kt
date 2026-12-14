package dev.wumbo.sdm.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.wumbo.sdm.data.DownloadState
import dev.wumbo.sdm.data.DownloadStore
import dev.wumbo.sdm.data.DownloadTask
import dev.wumbo.sdm.data.SegmentSnapshot
import dev.wumbo.sdm.data.SegmentState

data class LiveDownloadReadout(
    val downloadedBytes: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Double,
    val etaSeconds: Long,
    val activeConnections: Int,
    val smoothProgress: Float,
    val segments: List<SegmentSnapshot>
)

/**
 * Polls high-frequency engine telemetry at display refresh rate (60-120fps) via withFrameNanos
 * when the download is active, interpolating progress smoothly for zero-stutter rendering.
 */
@Composable
fun rememberLiveTelemetry(task: DownloadTask): LiveDownloadReadout {
    var downloaded by remember(task.id) { mutableLongStateOf(task.downloadedBytes) }
    var total by remember(task.id) { mutableLongStateOf(task.totalBytes) }
    var speed by remember(task.id) { mutableDoubleStateOf(task.speedBytesPerSec) }
    var eta by remember(task.id) { mutableLongStateOf(task.etaSeconds) }
    var conns by remember(task.id) { mutableIntStateOf(task.activeConnections) }
    var smoothProg by remember(task.id) { mutableStateOf(task.progressFraction) }
    var segs by remember(task.id) { mutableStateOf(task.segments) }

    val isRunning = task.state == DownloadState.RUNNING || task.state == DownloadState.CONNECTING

    LaunchedEffect(task.id, task.state) {
        if (!isRunning) {
            downloaded = task.downloadedBytes
            total = task.totalBytes
            speed = task.speedBytesPerSec
            eta = task.etaSeconds
            conns = task.activeConnections
            smoothProg = if (task.state == DownloadState.COMPLETED) 1f else task.progressFraction
            segs = task.segments
            return@LaunchedEffect
        }

        var lastNumberUpdateNs = 0L
        while (true) {
            withFrameNanos { frameNs ->
                val tel = DownloadStore.telemetry(task.id)
                if (tel != null) {
                    val targetProg = if (tel.totalBytes > 0L) {
                        (tel.downloadedBytes.toFloat() / tel.totalBytes.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    // Snappy 60-120fps visual interpolation so high-speed 10+ MB/s progress never lags behind
                    smoothProg = smoothProg + (targetProg - smoothProg) * 0.6f
                    segs = tel.segments

                    // Update numeric readouts every ~65ms (~15Hz) so digits are crisp & readable yet instant
                    if (frameNs - lastNumberUpdateNs >= 65_000_000L) {
                        lastNumberUpdateNs = frameNs
                        downloaded = tel.downloadedBytes
                        total = tel.totalBytes
                        speed = tel.speedBytesPerSec
                        eta = tel.etaSeconds
                        conns = tel.activeConnections
                    }
                }
            }
        }
    }

    return LiveDownloadReadout(
        downloadedBytes = downloaded,
        totalBytes = total,
        speedBytesPerSec = speed,
        etaSeconds = eta,
        activeConnections = conns,
        smoothProgress = smoothProg,
        segments = segs
    )
}

/**
 * IDM-style multi-segment progress bar rendered directly on GPU Canvas at 60-120fps.
 * Shows downloaded/active/rescuing/done segments with booster edge glow and split markers.
 */
@Composable
fun MultiSegmentBar(
    segments: List<SegmentSnapshot>,
    totalBytes: Long,
    overallProgress: Float,
    isRunning: Boolean,
    modifier: Modifier = Modifier,
    height: Dp = 14.dp
) {
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val activeBlue = Color(0xFF2563EB)
    val doneGreen = Color(0xFF22C55E)
    val rescueYellow = Color(0xFFF59E0B)
    val boosterGlow = Color(0xFF38BDF8)
    val splitPink = Color(0xFFEC4899)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
    ) {
        val w = size.width
        val h = size.height
        val radius = CornerRadius(h / 2f, h / 2f)
        val clip = Path().apply {
            addOutline(Outline.Rounded(RoundRect(0f, 0f, w, h, radius)))
        }

        // Track background
        drawRoundRect(color = trackColor, cornerRadius = radius)

        clipPath(clip) {
            if (segments.isEmpty() || totalBytes <= 0L) {
                val fillW = (w * overallProgress.coerceIn(0f, 1f))
                if (fillW > 0f) {
                    drawRect(
                        color = if (overallProgress >= 0.999f) doneGreen else activeBlue,
                        topLeft = Offset.Zero,
                        size = Size(fillW, h)
                    )
                }
            } else {
                val totalF = totalBytes.toFloat()
                for (seg in segments) {
                    val segStartX = (seg.start.toFloat() / totalF) * w
                    val segEndX = ((seg.end + 1L).toFloat() / totalF) * w
                    val segCurX = (seg.current.toFloat() / totalF) * w
                    val fillW = (segCurX - segStartX).coerceIn(0f, (segEndX - segStartX).coerceAtLeast(0f))

                    val segColor = when (seg.state) {
                        SegmentState.DONE -> doneGreen
                        SegmentState.RESCUING -> rescueYellow
                        SegmentState.ACTIVE -> activeBlue
                        SegmentState.WAITING -> activeBlue.copy(alpha = 0.45f)
                    }

                    if (fillW > 0.5f) {
                        drawRect(
                            color = segColor,
                            topLeft = Offset(segStartX, 0f),
                            size = Size(fillW, h)
                        )
                        // Booster leading-edge highlight on active segments
                        if (isRunning && seg.state == SegmentState.ACTIVE && fillW > 6f) {
                            drawRect(
                                color = boosterGlow,
                                topLeft = Offset((segStartX + fillW - 4f).coerceAtLeast(segStartX), 0f),
                                size = Size(4f, h)
                            )
                        }
                    }

                    // Clean subtle segment boundary divider matching configured thread count
                    if (seg.start > 0L) {
                        drawLine(
                            color = Color.Black.copy(alpha = 0.55f),
                            start = Offset(segStartX, 0f),
                            end = Offset(segStartX, h),
                            strokeWidth = if (segments.size > 16) 1.2f else 2.0f
                        )
                    }
                }
            }
        }
    }
}
