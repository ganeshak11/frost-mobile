package org.frost.launcher.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.frost.launcher.Services
import org.frost.launcher.data.WeatherApi
import org.frost.launcher.data.Wx
import org.frost.launcher.ui.*
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/** WMO weather code -> text and icon (Frost's wmo()). */
fun wmo(code: Int, night: Boolean): Pair<String, ImageVector> = when {
    code == 0 -> "Clear" to if (night) Icons.Rounded.Bedtime else Icons.Rounded.WbSunny
    code <= 2 -> "Partly cloudy" to if (night) Icons.Rounded.NightsStay else Icons.Rounded.WbCloudy
    code == 3 -> "Overcast" to Icons.Rounded.Cloud
    code <= 48 -> "Fog" to Icons.Rounded.Dehaze
    code <= 57 -> "Drizzle" to Icons.Rounded.Grain
    code <= 67 -> "Rain" to Icons.Rounded.Umbrella
    code <= 77 -> "Snow" to Icons.Rounded.AcUnit
    code <= 82 -> "Rain showers" to Icons.Rounded.Umbrella
    code <= 86 -> "Snow showers" to Icons.Rounded.AcUnit
    else -> "Thunderstorm" to Icons.Rounded.Thunderstorm
}

/**
 * Weather Intelligence: conditions, feels-like, humidity, wind, today's high/low,
 * a rain alert for the next 6 hours, and a strip that flips between the next
 * 5 days and the next hours (tap it). Refreshes every 15 minutes.
 */
@Composable
fun WeatherCard() {
    val prefs = Services.prefs
    var status by remember { mutableStateOf(if (prefs.weatherCache.isEmpty()) "Loading…" else "") }
    var showDaily by remember { mutableStateOf(true) }
    val wx = remember(prefs.weatherCache) { runCatching { Wx(prefs.weatherCache) }.getOrNull() }

    LaunchedEffect(prefs.latitude, prefs.longitude) {
        while (true) {
            val ok = runCatching { prefs.weatherCache = WeatherApi.fetch(prefs.latitude, prefs.longitude) }.isSuccess
            status = if (ok || wx != null) "" else "Offline"
            delay(if (ok) 15 * 60_000L else 2 * 60_000L)
        }
    }

    val now = wx?.let { wmo(it.code, !it.isDay) } ?: ("" to Icons.Rounded.Cloud)
    val rain = wx?.hours?.take(6)?.firstOrNull { it.rain >= 60 }?.let {
        "Rain likely around " + it.time.format(DateTimeFormatter.ofPattern("h a")) + " (${it.rain}%)"
    }

    GlassCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Caption(prefs.city)
                Spacer(Modifier.weight(1f))
                if (status.isNotEmpty()) FText(status, size = 11.sp, color = Frost.accent)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(now.second, null, Modifier.size(52.dp), tint = Frost.text)
                Column {
                    FText(wx?.let { "${it.temp.roundToInt()}°" } ?: "–", size = 38.sp, mono = true)
                    FText(now.first, size = 14.sp)
                }
                Spacer(Modifier.weight(1f))
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Detail("Feels like", wx?.let { "${it.feels.roundToInt()}°" })
                    Detail("Hi / Lo", wx?.days?.firstOrNull()?.let { "${it.max.roundToInt()}°/${it.min.roundToInt()}°" })
                    Detail("Humidity", wx?.let { "${it.humidity}%" })
                    Detail("Wind", wx?.let { "${it.wind.roundToInt()} km/h" })
                }
            }
            if (rain != null) FText(rain, size = 11.sp, color = Frost.accent)
            Box(Modifier.fillMaxWidth().height(1.dp).background(Frost.faint))
            if (wx != null) Row(Modifier.fillMaxWidth().pressable { showDaily = !showDaily }.padding(top = 2.dp)) {
                repeat(5) { i ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (showDaily) {
                            val d = wx.days.getOrNull(i) ?: return@Column
                            FText(if (i == 0) "Today" else d.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                                size = 10.sp, color = Frost.muted)
                            Icon(wmo(d.code, false).second, null, Modifier.size(22.dp), tint = Frost.text)
                            FText("${d.max.roundToInt()}°/${d.min.roundToInt()}°", size = 10.sp, mono = true)
                        } else {
                            val h = wx.hours.getOrNull(i * 2 + 1) ?: return@Column     // every 2nd hour
                            FText(h.time.format(DateTimeFormatter.ofPattern("h a")), size = 10.sp, color = Frost.muted)
                            Icon(wmo(h.code, !h.isDay).second, null, Modifier.size(22.dp), tint = Frost.text)
                            FText("${h.temp.roundToInt()}°", size = 10.sp, mono = true)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Detail(k: String, v: String?) {
    Row(Modifier.width(132.dp)) {
        FText(k, size = 11.sp, color = Frost.muted)
        Spacer(Modifier.weight(1f))
        FText(v ?: "–", size = 11.sp, mono = true)
    }
}
