package org.frost.launcher.home

import android.support.v4.media.session.PlaybackStateCompat
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.frost.launcher.Services
import org.frost.launcher.data.MediaInfo
import org.frost.launcher.ui.*

private fun clock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "${s / 60}:%02d".format(s % 60)
}

/**
 * Music: shown while something plays (and for 30 s after a pause). Artwork,
 * a blurred artwork glow behind the glass, live beat bars, a seekable progress
 * bar and shuffle / previous / play-pause / next / repeat.
 */
@Composable
fun MusicCard(m: MediaInfo, bars: FloatArray, ticking: Boolean = true) {
    val media = Services.media
    val art = remember(m.art) { m.art?.asImageBitmap() }
    var pos by remember { mutableLongStateOf(m.positionNow()) }
    LaunchedEffect(m, ticking) { pos = m.positionNow(); while (ticking) { delay(250); pos = m.positionNow() } }

    GlassCard(
        Modifier.fillMaxWidth(),
        background = {
            if (art != null) Image(
                art, null,
                Modifier.matchParentSize().blur(48.dp, BlurredEdgeTreatment.Rectangle).alpha(0.35f),
                contentScale = ContentScale.Crop,
                colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.2f) }),
            )
            Box(Modifier.matchParentSize().background(Color(10, 10, 14, 115)))
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                // artwork (thumbnail only, also for videos)
                Box(
                    Modifier.size(112.dp).clip(RoundedCornerShape(22.dp)).background(Frost.faint)
                        .border(1.dp, Frost.border, RoundedCornerShape(22.dp))
                        .pressable { media.openPlayer() },
                    contentAlignment = Alignment.Center,
                ) {
                    if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else Icon(Icons.Rounded.Album, null, Modifier.size(56.dp), tint = Frost.muted)
                }
                Column(Modifier.weight(1f).padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val pulse = rememberInfiniteTransition(label = "pulse")
                        val a by pulse.animateFloat(1f, 0.3f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "a")
                        Box(Modifier.size(7.dp).alpha(if (m.playing) a else 1f).clip(CircleShape)
                            .background(if (m.playing) Frost.accent else Frost.muted))
                        FText((if (m.playing) "NOW PLAYING" else "PAUSED") + "  ·  " + m.source.uppercase(),
                            size = 10.sp, color = Frost.muted, spacing = 1.5.sp)
                    }
                    FText(m.title, size = 19.sp, maxLines = 2)
                    FText(m.artist, size = 13.sp, color = Frost.text.copy(alpha = 0.8f))
                    if (m.album.isNotEmpty()) FText(m.album, size = 11.sp, color = Frost.muted)
                }
            }

            BeatBars(bars, m.playing, Modifier.fillMaxWidth().height(40.dp).padding(top = 6.dp))

            SeekBar(m, pos)

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically) {
                Ctl(Icons.Rounded.Shuffle, enabled = m.shuffle >= 0,
                    on = m.shuffle == PlaybackStateCompat.SHUFFLE_MODE_ALL || m.shuffle == PlaybackStateCompat.SHUFFLE_MODE_GROUP) { media.toggleShuffle() }
                Ctl(Icons.Rounded.SkipPrevious, enabled = m.canPrev) { media.previous() }
                Ctl(if (m.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, big = true) { media.playPause() }
                Ctl(Icons.Rounded.SkipNext, enabled = m.canNext) { media.next() }
                Ctl(if (m.repeat == PlaybackStateCompat.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    enabled = m.repeat >= 0, on = m.repeat > 0) { media.cycleRepeat() }
            }
        }
    }
}

/** Rounded cylinders, red at the base fading to white (Frost's beat bars). */
@Composable
private fun BeatBars(bars: FloatArray, playing: Boolean, modifier: Modifier) {
    Canvas(modifier) {
        val n = bars.size
        val gap = 3.dp.toPx()
        val w = (size.width - gap * (n - 1)) / n
        val brush = Brush.verticalGradient(listOf(Frost.fill, Frost.accent), 0f, size.height)
        for (i in 0 until n) {
            val h = maxOf(w, size.height * bars[i].coerceIn(0f, 100f) / 100f)
            drawRoundRect(brush, Offset(i * (w + gap), size.height - h), Size(w, h), CornerRadius(w / 2),
                alpha = if (playing) 0.95f else 0.35f)
        }
    }
}

@Composable
private fun SeekBar(m: MediaInfo, pos: Long) {
    var drag by remember { mutableFloatStateOf(-1f) }
    LaunchedEffect(drag) { if (drag >= 0f) { delay(1200); drag = -1f } }   // until the player catches up
    val canSeek = m.canSeek && m.duration > 0
    val ratio = if (drag >= 0f) drag else if (m.duration > 0) pos.toFloat() / m.duration else 0f
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FText(clock(if (drag >= 0f) (drag * m.duration).toLong() else pos), size = 10.sp, mono = true,
            color = if (drag >= 0f) Frost.text else Frost.muted)
        Box(
            Modifier.weight(1f).height(24.dp)
                .pointerInput(canSeek, m.duration) {
                    if (!canSeek) return@pointerInput
                    fun at(x: Float) = (x / size.width).coerceIn(0f, 1f)
                    detectTapGestures { drag = at(it.x); Services.media.seekTo((drag * m.duration).toLong()) }
                }
                .pointerInput(canSeek, m.duration) {
                    if (!canSeek) return@pointerInput
                    fun at(x: Float) = (x / size.width).coerceIn(0f, 1f)
                    var last = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { drag = at(it.x); last = drag },
                        onDragEnd = { Services.media.seekTo((last * m.duration).toLong()); drag = last },
                    ) { change, _ -> last = at(change.position.x); drag = last }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Canvas(Modifier.fillMaxWidth().height(if (drag >= 0f) 6.dp else 4.dp)) {
                val r = CornerRadius(size.height / 2)
                drawRoundRect(Frost.hover, cornerRadius = r)
                drawRoundRect(Frost.accent, size = Size(size.width * ratio.coerceIn(0f, 1f), size.height), cornerRadius = r)
            }
            if (drag >= 0f) Canvas(Modifier.fillMaxWidth().height(12.dp)) {
                drawCircle(Frost.text, 6.dp.toPx(), Offset(size.width * drag, size.height / 2))
            }
        }
        FText(clock(m.duration), size = 10.sp, mono = true, color = Frost.muted)
    }
}

@Composable
private fun Ctl(icon: ImageVector, enabled: Boolean = true, on: Boolean = false, big: Boolean = false, onClick: () -> Unit) {
    val s = if (big) 52.dp else 40.dp
    Box(
        Modifier.size(s).alpha(if (enabled) 1f else 0.3f).clip(CircleShape)
            .background(if (big) Frost.accent else Color.Transparent)
            .then(if (enabled) Modifier.pressable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(if (big) 26.dp else 22.dp),
            tint = if (big) Color.White else if (on) Frost.accent else Frost.text)
    }
}

/** Shown instead of the music card until notification access is allowed. */
@Composable
fun MediaAccessCard(onAllow: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth().pressable(onClick = onAllow), soft = true) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Rounded.MusicNote, null, Modifier.size(22.dp), tint = Frost.accent)
            Column {
                FText("Music needs notification access", size = 14.sp)
                FText("Tap, then allow Frost media", size = 11.sp, color = Frost.muted)
            }
        }
    }
}
