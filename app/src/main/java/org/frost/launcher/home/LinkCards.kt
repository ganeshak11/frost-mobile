package org.frost.launcher.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.frost.launcher.Services
import org.frost.launcher.data.PhoneScreenTime
import org.frost.launcher.ui.*
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

fun dur(secs: Long): String {
    if (secs < 60) return if (secs > 0) "<1m" else "0m"
    val h = secs / 3600; val m = secs % 3600 / 60
    return if (h > 0) "${h}h %02dm".format(m) else "${m}m"
}

private val PhoneColor = Frost.accent
private val LaptopColor = Frost.fill

/**
 * The laptop, from the phone: online or not, battery, what it's playing (with
 * controls) and its screen time today. Comes from frost-link over Tailscale.
 */
@Composable
fun LaptopCard(polling: Boolean = true) {
    val link = Services.link
    val l = link.laptop
    LaunchedEffect(polling) { while (polling) { link.refreshLaptop(); delay(10_000) } }
    GlassCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(if (link.online) Frost.accent else Frost.subtle))
                Spacer(Modifier.width(8.dp))
                Caption("Laptop" + (l?.optString("host")?.takeIf { it.isNotEmpty() }?.let { "  ·  " + it.substringBefore('-') } ?: ""))
                Spacer(Modifier.weight(1f))
                FText(if (link.online) "online" else "offline", size = 11.sp, color = if (link.online) Frost.text else Frost.muted, mono = true)
            }
            if (l == null) {
                FText("Not reached yet. frost-link runs on the laptop; both need Tailscale on.", size = 13.sp, color = Frost.muted, maxLines = 3)
                return@Column
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Icon(Icons.Rounded.Laptop, null, Modifier.size(40.dp), tint = Frost.text)
                l.optJSONObject("battery")?.let { b ->
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            FText("${b.optInt("pct")}%", size = 26.sp, mono = true)
                            if (b.optBoolean("charging")) Icon(Icons.Rounded.Bolt, null, Modifier.size(18.dp), tint = Frost.accent)
                        }
                        FText("battery", size = 11.sp, color = Frost.muted)
                    }
                }
                Spacer(Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    FText(dur(l.optLong("screentime_today")), size = 18.sp, mono = true)
                    FText("screen time today", size = 11.sp, color = Frost.muted)
                }
            }
            l.optJSONObject("media")?.let { m ->
                Box(Modifier.fillMaxWidth().height(1.dp).background(Frost.faint))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        FText((if (m.optBoolean("playing")) "PLAYING" else "PAUSED") + "  ·  " + m.optString("player").uppercase(),
                            size = 10.sp, color = Frost.muted, spacing = 1.5.sp)
                        FText(m.optString("title"), size = 15.sp)
                        if (m.optString("artist").isNotEmpty()) FText(m.optString("artist"), size = 12.sp, color = Frost.muted)
                    }
                    CircleBtn(Icons.Rounded.SkipPrevious) { link.media("previous") }
                    CircleBtn(if (m.optBoolean("playing")) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, big = true) { link.media("play-pause") }
                    CircleBtn(Icons.Rounded.SkipNext) { link.media("next") }
                }
            }
        }
    }
}

@Composable
private fun CircleBtn(icon: androidx.compose.ui.graphics.vector.ImageVector, big: Boolean = false, onClick: () -> Unit) {
    Box(Modifier.size(if (big) 42.dp else 34.dp).clip(CircleShape).background(if (big) Frost.accent else Color.Transparent).pressable(onClick = onClick),
        contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(if (big) 24.dp else 22.dp), tint = if (big) Color.White else Frost.text)
    }
}

private class AppUse(val id: String, val name: String, val secs: Long, val phone: Boolean)

private fun total(day: JSONObject?) = day?.let { PhoneScreenTime.total(it) } ?: 0L

/**
 * Screen time for both devices in one card (the same card is on the laptop):
 * today's total with phone and laptop apart, the day by hour, top apps from both,
 * and the last seven days. Phone in Frost red, laptop in white.
 */
@Composable
fun ScreenTimeCard() {
    val ctx = LocalContext.current
    val link = Services.link
    val s = link.screen
    val today = LocalDate.now()
    val key = today.toString()
    val phoneDays = s?.optJSONObject("phone")
    val laptopDays = s?.optJSONObject("laptop")
    val pToday = phoneDays?.optJSONObject(key)
    val lToday = laptopDays?.optJSONObject(key)
    val pSecs = total(pToday); val lSecs = total(lToday)
    val yesterday = today.minusDays(1).toString()
    val ySecs = total(phoneDays?.optJSONObject(yesterday)) + total(laptopDays?.optJSONObject(yesterday))
    val access = remember(Services.permissionsVersion) { PhoneScreenTime.hasAccess(ctx) }

    GlassCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Caption("Screen time")
                Spacer(Modifier.weight(1f))
                if (ySecs > 0) {
                    val d = pSecs + lSecs - ySecs
                    FText(if (kotlin.math.abs(d) < 60) "same as yesterday" else (if (d > 0) "▲ " else "▼ ") + dur(kotlin.math.abs(d)) + " vs yesterday",
                        size = 10.sp, mono = true, color = if (d > 0) Frost.accent else Frost.muted)
                }
            }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FText(dur(pSecs + lSecs), Modifier.alignByBaseline(), size = 34.sp, mono = true)
                FText("today", Modifier.alignByBaseline(), size = 12.sp, color = Frost.muted)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Legend(PhoneColor, "Phone", pSecs)
                Legend(LaptopColor, "Laptop", lSecs)
            }
            if (!access) FText("Allow Usage access for Frost to count the phone (Frost settings)", size = 12.sp, color = Frost.accent, maxLines = 2)

            // 24 hours, phone stacked under laptop
            HoursStrip(pToday?.optJSONArray("hours"), lToday?.optJSONArray("hours"))

            Box(Modifier.fillMaxWidth().height(1.dp).background(Frost.faint))

            // top apps from both devices
            val apps = buildList {
                pToday?.optJSONObject("apps")?.let { a -> a.keys().forEach { k -> val o = a.getJSONObject(k); add(AppUse(k, o.optString("name", k), o.optDouble("secs").toLong(), true)) } }
                lToday?.optJSONObject("apps")?.let { a -> a.keys().forEach { k -> val o = a.getJSONObject(k); add(AppUse(k, o.optString("name", k), o.optDouble("secs").toLong(), false)) } }
            }.sortedByDescending { it.secs }.take(5)
            if (apps.isEmpty()) FText("Nothing counted yet today.", size = 12.sp, color = Frost.muted)
            apps.forEachIndexed { i, a -> AppRow(a, apps.first().secs, i == 0) }

            // last seven days
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val days = (6 downTo 0).map { today.minusDays(it.toLong()) }
                val vals = days.map { d -> total(phoneDays?.optJSONObject(d.toString())) to total(laptopDays?.optJSONObject(d.toString())) }
                val peak = maxOf(3600L, vals.maxOf { it.first + it.second })
                days.forEachIndexed { i, d ->
                    val (p, l) = vals[i]
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Canvas(Modifier.fillMaxWidth().height(28.dp)) {
                            val w = minOf(size.width, 18.dp.toPx()); val x = (size.width - w) / 2
                            val ph = size.height * p / peak; val lh = size.height * l / peak
                            if (p + l == 0L) drawRoundRect(Frost.faint, Offset(x, size.height - 2.dp.toPx()), Size(w, 2.dp.toPx()))
                            drawRoundRect(PhoneColor, Offset(x, size.height - ph), Size(w, ph), CornerRadius(2.dp.toPx()), alpha = if (i == 6) 1f else 0.6f)
                            drawRoundRect(LaptopColor, Offset(x, size.height - ph - lh), Size(w, lh), CornerRadius(2.dp.toPx()), alpha = if (i == 6) 0.9f else 0.45f)
                        }
                        FText(d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(1), size = 9.sp, mono = true,
                            color = if (i == 6) Frost.text else Frost.muted)
                    }
                }
            }
            if (!link.online && laptopDays == null) FText("Laptop numbers appear once frost-link is reached.", size = 11.sp, color = Frost.muted)
        }
    }
}

@Composable
private fun Legend(color: Color, name: String, secs: Long) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        FText(name, size = 12.sp, color = Frost.muted)
        FText(dur(secs), size = 12.sp, mono = true)
    }
}

@Composable
private fun HoursStrip(phone: org.json.JSONArray?, laptop: org.json.JSONArray?) {
    val now = LocalTime.now().hour
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(Modifier.fillMaxWidth().height(40.dp)) {
            val gap = 3.dp.toPx()
            val cell = (size.width - gap * 23) / 24
            val v = (0 until 24).map { (phone?.optDouble(it) ?: 0.0) to (laptop?.optDouble(it) ?: 0.0) }
            val peak = maxOf(900.0, v.maxOf { it.first + it.second })
            v.forEachIndexed { h, (p, l) ->
                val x = h * (cell + gap)
                val ph = (size.height * p / peak).toFloat(); val lh = (size.height * l / peak).toFloat()
                if (p + l == 0.0) drawRoundRect(Frost.faint, Offset(x, size.height - 2.dp.toPx()), Size(cell, 2.dp.toPx()))
                drawRoundRect(PhoneColor, Offset(x, size.height - ph), Size(cell, ph), CornerRadius(2.dp.toPx()), alpha = if (h == now) 1f else 0.7f)
                drawRoundRect(LaptopColor, Offset(x, size.height - ph - lh), Size(cell, lh), CornerRadius(2.dp.toPx()), alpha = if (h == now) 0.95f else 0.5f)
            }
        }
        Row(Modifier.fillMaxWidth()) {
            listOf("12a", "6a", "12p", "6p").forEach { FText(it, Modifier.weight(1f), size = 9.sp, mono = true, color = Frost.muted) }
        }
    }
}

@Composable
private fun AppRow(a: AppUse, top: Long, first: Boolean) {
    val app = remember(a.id, Services.apps.apps) { if (a.phone) Services.apps.apps.firstOrNull { it.packageName == a.id } else null }
    val icon: ImageBitmap? = app?.let { e ->
        Services.apps.cachedIcon(e) ?: produceState<ImageBitmap?>(null, e.key, Services.apps.iconVersion) { value = Services.apps.icon(e) }.value
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (icon != null) Image(icon, null, Modifier.size(22.dp))
        else Box(Modifier.size(22.dp).clip(RoundedCornerShape(7.dp)).background(Frost.faint), contentAlignment = Alignment.Center) {
            Icon(if (a.phone) Icons.Rounded.PhoneAndroid else Icons.Rounded.Laptop, null, Modifier.size(14.dp), tint = Frost.text)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FText(a.name, Modifier.weight(1f, fill = false), size = 12.sp)
                FText("  " + (if (a.phone) "phone" else "laptop"), size = 10.sp, color = if (a.phone) Frost.accent else Frost.muted)
                Spacer(Modifier.weight(1f))
                FText(dur(a.secs), size = 11.sp, mono = true, color = Frost.muted)
            }
            Canvas(Modifier.fillMaxWidth().height(3.dp)) {
                drawRoundRect(Frost.faint, cornerRadius = CornerRadius(1.5.dp.toPx()))
                drawRoundRect(if (a.phone) PhoneColor else LaptopColor, size = Size(size.width * a.secs / maxOf(1L, top), size.height),
                    cornerRadius = CornerRadius(1.5.dp.toPx()), alpha = if (first) 1f else 0.6f)
            }
        }
    }
}
