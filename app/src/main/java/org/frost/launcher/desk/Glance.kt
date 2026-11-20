package org.frost.launcher.desk

import android.content.ContentUris
import android.content.Intent
import android.provider.CalendarContract
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Umbrella
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.frost.launcher.Services
import org.frost.launcher.data.CalEvent
import org.frost.launcher.data.CalendarSource
import org.frost.launcher.data.Wx
import org.frost.launcher.home.wmo
import org.frost.launcher.ui.*
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/**
 * One glance line under the clock: the next event in the coming day, and a rain
 * warning for the next hours (or the weather now). Tap the event to open it.
 */
@Composable
fun Glance(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val prefs = Services.prefs
    var minute by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { minute++; delay(60_000L - System.currentTimeMillis() % 60_000L) } }

    val next by produceState<CalEvent?>(null, minute, Services.permissionsVersion) {
        value = withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val today = LocalDate.now()
            CalendarSource.events(ctx, today, today.plusDays(2)).filter { e ->
                if (e.allDay) e.startDay == today else e.end > now && e.begin < now + 24 * 3_600_000L
            }.sortedWith(compareBy({ it.allDay }, { it.begin })).firstOrNull()
        }
    }
    val wx = remember(prefs.weatherCache) { runCatching { Wx(prefs.weatherCache) }.getOrNull() }
    val rain = wx?.hours?.take(6)?.firstOrNull { it.rain >= 60 }

    GlassCard(modifier, soft = true, radius = 16.dp, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            next?.let { e ->
                val now = LocalDateTime.now()
                val whenText = when {
                    e.allDay -> "Today"
                    e.begin <= System.currentTimeMillis() -> "Now"
                    e.startTime.toLocalDate() == now.toLocalDate() -> e.startTime.format(DateTimeFormatter.ofPattern("HH:mm"))
                    else -> "Tomorrow " + e.startTime.format(DateTimeFormatter.ofPattern("HH:mm"))
                }
                Line(Icons.Rounded.Event, whenText, e.title, Modifier.pressable {
                    runCatching {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.id))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                })
            }
            when {
                rain != null -> Line(Icons.Rounded.Umbrella, rain.time.format(DateTimeFormatter.ofPattern("h a")), "Rain likely (${rain.rain}%)")
                wx != null -> {
                    val (text, icon) = wmo(wx.code, !wx.isDay)
                    Line(icon, "${wx.temp.roundToInt()}°", "$text in ${prefs.city}")
                }
            }
        }
    }
}

@Composable
private fun Line(icon: ImageVector, lead: String, text: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, null, Modifier.size(18.dp), tint = Frost.accent)
        FText(lead, size = 13.sp, mono = true)
        FText(text, Modifier.weight(1f), size = 14.sp, color = Frost.text.copy(alpha = 0.85f))
    }
}
