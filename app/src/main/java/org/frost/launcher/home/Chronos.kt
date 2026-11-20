package org.frost.launcher.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.frost.launcher.Services
import org.frost.launcher.ui.*
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import java.util.TimeZone

/** Which cards each layout profile keeps (Frost's Default / Focus / Minimal). */
val Profiles = mapOf(
    "Default" to setOf("music", "laptop", "observe", "weather", "screentime", "calendar"),
    "Focus" to setOf("music", "calendar", "screentime"),
    "Minimal" to emptySet(),
)

private fun greeting(h: Int, name: String?): String {
    val n = if (name.isNullOrBlank()) "" else ", $name"
    return when {
        h < 5 -> "Still up$n?"
        h < 12 -> "Good morning$n"
        h < 17 -> "Good afternoon$n"
        h < 21 -> "Good evening$n"
        else -> "Good night$n"
    }
}

/**
 * Chronos, the identity card: day, date, time with seconds, a greeting, a
 * 24-hour timeline with a red "now" marker and the layout profile chips.
 * Tap the time to switch between 12- and 24-hour format.
 */
@Composable
fun ChronosCard(now: LocalDateTime, name: String?) {
    val prefs = Services.prefs
    GlassCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            FText(now.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()).uppercase(),
                size = 38.sp, spacing = 4.sp)
            FText(now.format(DateTimeFormatter.ofPattern("d MMMM yyyy")).uppercase(),
                size = 15.sp, color = Frost.accent, spacing = 3.sp)

            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.Bottom) {
                Row(Modifier.pressable { prefs.use24h = !prefs.use24h }) {
                    val h = if (prefs.use24h) now.hour else (now.hour % 12).let { if (it == 0) 12 else it }
                    FText("%02d:%02d".format(h, now.minute), Modifier.alignByBaseline(),
                        size = 32.sp, mono = true, weight = FontWeight.Medium)
                    FText(":%02d".format(now.second), Modifier.alignByBaseline().padding(start = 2.dp),
                        size = 16.sp, color = Frost.accent, mono = true)
                    if (!prefs.use24h) FText(if (now.hour < 12) "AM" else "PM",
                        Modifier.alignByBaseline().padding(start = 6.dp), size = 16.sp, color = Frost.muted)
                }
                Spacer(Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    FText(greeting(now.hour, name), size = 14.sp)
                    FText(TimeZone.getDefault().getDisplayName(TimeZone.getDefault().inDaylightTime(java.util.Date()), TimeZone.SHORT),
                        size = 11.sp, color = Frost.muted)
                }
            }

            Timeline(now, Modifier.fillMaxWidth().height(14.dp).padding(top = 0.dp))
            Spacer(Modifier.height(4.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                Profiles.keys.forEach { p -> Chip(p, prefs.profile == p) { prefs.profile = p } }
            }
        }
    }
}

@Composable
private fun Timeline(now: LocalDateTime, modifier: Modifier) {
    val frac = (now.hour + now.minute / 60f) / 24f
    val x by animateFloatAsState(frac, tween(400), label = "now")
    Canvas(modifier.padding(top = 6.dp)) {
        val cy = size.height / 2
        val w = size.width
        drawLine(Frost.border, Offset(0f, cy), Offset(w, cy), 1.dp.toPx())
        for (i in 0..24) {
            val tx = i / 24f * (w - 1)
            val big = i % 6 == 0
            val th = (if (big) 8 else 4).dp.toPx()
            drawLine(if (big) Frost.muted else Frost.border, Offset(tx, cy - th / 2), Offset(tx, cy + th / 2), 1.dp.toPx())
        }
        val mw = 2.dp.toPx()
        drawRoundRect(Frost.accent, Offset(x * (w - mw), 0f), Size(mw, size.height), CornerRadius(mw / 2))
    }
}
