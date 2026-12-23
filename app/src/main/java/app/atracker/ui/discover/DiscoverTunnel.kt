package app.atracker.ui.discover

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.atracker.domain.MediaMetadata
import app.atracker.ui.common.Cover
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Hyperspace tunnel: covers of titles you have not added fly toward you along a starfield tunnel.
 * Drag sideways to steer/rotate, tap a cover to see it, then open it or add it to your library.
 */
@Composable
fun DiscoverTunnel(
    items: List<MediaMetadata>,
    onOpen: (MediaMetadata) -> Unit,
    onAdd: (MediaMetadata) -> Unit,
    modifier: Modifier = Modifier
) {
    var phase by remember { mutableFloatStateOf(0f) }
    var spin by remember { mutableFloatStateOf(0f) }
    var selected by remember { mutableStateOf<MediaMetadata?>(null) }
    var speed by remember { mutableFloatStateOf(0.24f) }  // laps per second of the card ring
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val paused = selected != null
    val slots = min(items.size, 10)

    LaunchedEffect(paused) {
        if (paused) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val dt = (now - last) / 1_000_000_000f
            last = now
            phase += dt * speed
        }
    }

    val palette = remember { listOf(Color.White, Color(0xFF7DF9FF), Color(0xFFFF7AD9), Color(0xFFFFD166), Color(0xFFA78BFF)) }
    Box(modifier.background(Brush.linearGradient(listOf(Color(0xFF1B1464), Color(0xFF5B2BD6), Color(0xFFC13CC0), Color(0xFFFF8A4C))))) {
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2, size.height / 2)
            val reach = max(size.width, size.height)
            // Bright core glow
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.85f), Color(0xFF7DF9FF).copy(alpha = 0.35f), Color.Transparent), center = c, radius = reach * 0.45f), radius = reach * 0.45f, center = c)
            // Tunnel rings rushing outward
            for (i in 0 until 7) {
                val z = (phase * 1.5f + i / 7f) % 1f
                drawCircle(Color.White.copy(alpha = (1f - z) * 0.35f * z * 3f), radius = reach * z * z * 0.8f + 2f, center = c, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f + 6f * z))
            }
            // Coloured star streaks; they stretch with speed.
            val stretch = 0.05f + speed * 0.5f
            for (i in 0 until 90) {
                val ang = (i * 2.399963f) + spin
                val z = ((phase * 3f + (i * 0.6180339f)) % 1f)
                val r1 = reach * z * z * 0.95f
                val r2 = reach * (z * z + stretch * z) * 0.95f + 4f
                val a = (z * 1.6f).coerceIn(0f, 1f)
                drawLine(
                    palette[i % palette.size].copy(alpha = a), c + Offset(cos(ang) * r1, sin(ang) * r1), c + Offset(cos(ang) * r2, sin(ang) * r2),
                    strokeWidth = 1.5f + 4f * z, cap = androidx.compose.ui.graphics.StrokeCap.Round
                )
            }
        }

        if (slots > 0) BoxWithConstraints(Modifier.fillMaxSize().pointerInput(Unit) {
            detectHorizontalDragGestures { _, dx -> spin += dx / 260f }
        }) {
            val w = with(LocalDensity.current) { maxWidth.toPx() }
            val h = with(LocalDensity.current) { maxHeight.toPx() }
            val cardW = w * 0.36f
            val cardH = cardW * 1.45f
            // Far cards are composed first so near cards draw on top; the order only changes ~10x per lap.
            val shift by remember(slots) { derivedStateOf { floor(phase * slots).toInt() } }
            for (k in (0 until slots).sortedBy { (it + shift) % slots }) {
                key(k) {
                    val wraps by remember(k, slots) { derivedStateOf { floor(phase + k.toFloat() / slots).toInt() } }
                    val item = items[((k + wraps * slots) % items.size + items.size) % items.size]
                    Box(
                        Modifier
                            .size(with(LocalDensity.current) { cardW.toDp() }, with(LocalDensity.current) { cardH.toDp() })
                            .graphicsLayer {
                                val u = phase + k.toFloat() / slots
                                val z = u - floor(u) // 0 far .. 1 near
                                val ang = k * 2.399963f + spin
                                val ring = min(w, h) * 0.34f * z * z * 1.9f
                                val s = 0.12f + 1.15f * z * z
                                translationX = w / 2 - cardW / 2 + cos(ang) * ring
                                translationY = h / 2 - cardH / 2 + sin(ang) * ring * 1.15f
                                scaleX = s; scaleY = s
                                alpha = (z * 4f).coerceIn(0f, 1f) * (if (z > 0.93f) (1f - z) / 0.07f else 1f)
                                shadowElevation = 0f
                                this.compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                                this.rotationZ = (cos(ang) * 6f)
                                this.cameraDistance = 24f * density
                            }
                            .clickable { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); selected = item }
                    ) { Cover(item.coverUrl, Modifier.fillMaxSize(), corner = 12.dp) }
                }
            }
        }

        Row(Modifier.align(Alignment.TopEnd).padding(8.dp)) {
            listOf("Cruise" to 0.14f, "Warp" to 0.24f, "Hyper" to 0.5f).forEach { (label, v) ->
                androidx.compose.material3.FilterChip(selected = speed == v, onClick = { speed = v }, label = { Text(label) }, modifier = Modifier.padding(start = 6.dp))
            }
        }

        selected?.let { m ->
            Card(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text(m.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(m.mediaType.label, m.startYear?.toString(), m.averageScore?.let { "★ ${it / 10.0}" }).joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary
                    )
                    m.synopsis?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp)) }
                    Row(Modifier.padding(top = 8.dp)) {
                        Button(onClick = { onAdd(m); selected = null }) { Text("Add to library") }
                        OutlinedButton(onClick = { onOpen(m) }, modifier = Modifier.padding(start = 8.dp)) { Text("Details") }
                        TextButton(onClick = { selected = null }) { Text("Keep flying") }
                    }
                }
            }
        }
    }
}
