package org.frost.launcher.home

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.frost.launcher.Services
import org.frost.launcher.data.ObserveApi
import org.frost.launcher.data.ObserveSummary
import org.frost.launcher.ui.*
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val Clock = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())
private val Ok = Color(0xFF34C759)

/**
 * Fortis Observe on the phone: people on the portfolio today (and the change
 * against the same part of yesterday), visits, views, a 24-hour strip with
 * humans in red and bots in white, and the latest page views. Tap to open the
 * dashboard. Only shown once a token is set in Frost settings; refreshes every
 * minute while the page is on screen.
 */
@Composable
fun ObserveCard(polling: Boolean = true) {
    val prefs = Services.prefs
    val ctx = LocalContext.current
    var status by remember { mutableStateOf("") }
    val s = remember(prefs.observeCache) { runCatching { ObserveSummary(prefs.observeCache) }.getOrNull() }

    LaunchedEffect(polling, prefs.observeUrl, prefs.observeToken) {
        while (polling) {
            val result = runCatching { ObserveApi.fetch(prefs.observeUrl, prefs.observeToken) }
            result.onSuccess { prefs.observeCache = it; status = "" }
            result.onFailure { e ->
                status = when ((e as? ObserveApi.HttpError)?.code) {
                    401 -> "Token rejected"
                    503 -> "Token not set on the dashboard"
                    else -> if (s == null) "Offline" else ""
                }
            }
            delay(if (result.isSuccess) 60_000L else 2 * 60_000L)
        }
    }

    GlassCard(Modifier.fillMaxWidth().pressable {
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(prefs.observeUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Caption("Fortis Observe")
                Spacer(Modifier.weight(1f))
                if (status.isNotEmpty()) {
                    FText(status, size = 11.sp, color = Frost.accent)
                } else if (s != null) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(
                        when (s.siteState) { "up" -> Ok; "down" -> Frost.accent; else -> Frost.subtle }))
                    Spacer(Modifier.width(6.dp))
                    FText(s.siteLabel, size = 11.sp, mono = true, color = Frost.muted)
                }
            }

            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FText(s?.visitors?.toString() ?: "–", size = 40.sp, mono = true)
                        FText("people today", Modifier.padding(bottom = 7.dp), size = 13.sp, color = Frost.muted)
                    }
                    s?.visitorsYesterday?.let { y ->
                        val d = s.visitors - y
                        FText(
                            if (d == 0) "= yesterday" else (if (d > 0) "▲ " else "▼ ") + abs(d) + " vs yesterday",
                            size = 11.sp, mono = true, color = if (d > 0) Frost.accent else Frost.muted,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Stat("Visits", s?.visits)
                    Stat("Views", s?.pageViews)
                    Stat("Bots", s?.botEvents)
                }
            }

            // 24 hours: humans red at the bottom, bots white on top, current hour brightest
            val hours = s?.hours.orEmpty()
            if (hours.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Canvas(Modifier.fillMaxWidth().height(40.dp)) {
                        val gap = 3.dp.toPx()
                        val cell = (size.width - gap * (hours.size - 1)) / hours.size
                        val peak = maxOf(1, hours.maxOf { it.human + it.bot }).toFloat()
                        hours.forEachIndexed { i, h ->
                            val x = i * (cell + gap)
                            val now = i == hours.lastIndex
                            val hh = size.height * h.human / peak; val bh = size.height * h.bot / peak
                            if (h.human + h.bot == 0) drawRoundRect(Frost.faint, Offset(x, size.height - 2.dp.toPx()), Size(cell, 2.dp.toPx()))
                            drawRoundRect(Frost.accent, Offset(x, size.height - hh), Size(cell, hh), CornerRadius(2.dp.toPx()), alpha = if (now) 1f else 0.7f)
                            drawRoundRect(Frost.fill, Offset(x, size.height - hh - bh), Size(cell, bh), CornerRadius(2.dp.toPx()), alpha = if (now) 0.95f else 0.5f)
                        }
                    }
                    Row(Modifier.fillMaxWidth()) {
                        hours.forEach { h ->
                            FText(if (h.hour % 6 == 0) hourLabel(h.hour) else "", Modifier.weight(1f), size = 9.sp, mono = true,
                                color = Frost.muted, overflow = androidx.compose.ui.text.style.TextOverflow.Visible)
                        }
                    }
                }
            }

            if (s != null && s.recent.isNotEmpty()) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(Frost.faint))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    s.recent.take(3).forEach { r ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FText(Clock.format(r.time), size = 11.sp, mono = true, color = Frost.muted)
                            val shape = RoundedCornerShape(50)
                            FText(
                                if (r.bot) "bot" else "in",
                                Modifier.clip(shape)
                                    .background(if (r.bot) Frost.accentSoft else Color.Transparent, shape)
                                    .border(1.dp, if (r.bot) Frost.accent else Frost.border, shape)
                                    .padding(horizontal = 7.dp, vertical = 1.dp),
                                size = 9.sp, mono = true, color = if (r.bot) Frost.accent else Frost.text,
                            )
                            FText(r.path, Modifier.weight(1f), size = 12.sp, mono = true)
                            if (r.place.isNotEmpty()) FText(r.place, Modifier.widthIn(max = 110.dp), size = 11.sp, color = Frost.muted)
                        }
                    }
                }
            } else if (s == null && status.isEmpty()) {
                FText("Loading…", size = 12.sp, color = Frost.muted)
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: Int?) {
    Column(horizontalAlignment = Alignment.End) {
        FText(label.uppercase(), size = 10.sp, color = Frost.muted, spacing = 1.5.sp)
        FText(value?.toString() ?: "–", size = 17.sp, mono = true, weight = FontWeight.Medium)
    }
}

private fun hourLabel(h: Int) = when {
    h == 0 -> "12a"
    h == 12 -> "12p"
    h < 12 -> "${h}a"
    else -> "${h - 12}p"
}
