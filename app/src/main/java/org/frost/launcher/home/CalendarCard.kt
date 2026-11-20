package org.frost.launcher.home

import android.content.ContentUris
import android.content.Intent
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.frost.launcher.Services
import org.frost.launcher.data.CalEvent
import org.frost.launcher.data.CalendarSource
import org.frost.launcher.ui.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Calendar & Agenda: Monday-first month grid (today in red, coloured dots on days
 * with events, holidays in red) and an agenda below. Tap a day to see its events;
 * "+" adds an event to the selected day in the phone's calendar app.
 */
@Composable
fun CalendarCard(today: LocalDate) {
    val ctx = LocalContext.current
    var month by remember { mutableStateOf(YearMonth.from(today)) }
    var selected by remember { mutableStateOf(today) }
    var reload by remember { mutableIntStateOf(0) }

    DisposableEffect(Unit) {
        val obs = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { reload++ }
        }
        runCatching { ctx.contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, obs) }
        onDispose { ctx.contentResolver.unregisterContentObserver(obs) }
    }

    val gridStart = month.atDay(1).let { it.minusDays((it.dayOfWeek.value - 1).toLong()) }   // Monday
    val events by produceState(emptyList<CalEvent>(), month, reload, today, Services.permissionsVersion) {
        if (reload > 0) kotlinx.coroutines.delay(400)     // a sync writes many events at once: reload once
        val to = maxOf(gridStart.plusDays(42), today.plusDays(15))
        value = withContext(Dispatchers.IO) { CalendarSource.events(ctx, minOf(gridStart, today), to) }
    }
    fun on(day: LocalDate) = events.filter { day >= it.startDay && day <= it.lastDay }

    GlassCard(Modifier.fillMaxWidth()) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FText(month.format(DateTimeFormatter.ofPattern("MMMM yyyy")), size = 17.sp)
                Spacer(Modifier.weight(1f))
                if (month != YearMonth.from(today) || selected != today) FText("Today",
                    Modifier.pressable { month = YearMonth.from(today); selected = today }.padding(horizontal = 6.dp, vertical = 4.dp),
                    size = 12.sp, color = Frost.muted)
                RoundBtn(Icons.AutoMirrored.Rounded.KeyboardArrowLeft) { month = month.minusMonths(1) }
                RoundBtn(Icons.AutoMirrored.Rounded.KeyboardArrowRight) { month = month.plusMonths(1) }
            }
            Spacer(Modifier.height(8.dp))
            Row {
                listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").forEach {
                    FText(it, Modifier.weight(1f), size = 11.sp, color = Frost.muted, align = TextAlign.Center)
                }
            }
            for (w in 0 until 6) Row(Modifier.padding(top = 2.dp)) {
                for (d in 0 until 7) {
                    val day = gridStart.plusDays((w * 7 + d).toLong())
                    DayCell(day, inMonth = YearMonth.from(day) == month, isToday = day == today,
                        isSelected = day == selected, events = on(day), modifier = Modifier.weight(1f)) {
                        selected = day
                    }
                }
            }

            Box(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(1.dp).background(Frost.faint))

            // agenda: the selected day, or what's coming up when it is today
            val upcoming = selected == today
            Row(verticalAlignment = Alignment.CenterVertically) {
                Caption(if (upcoming) "Coming up" else selected.format(DateTimeFormatter.ofPattern("EEEE d MMMM")))
                Spacer(Modifier.weight(1f))
                RoundBtn(Icons.Rounded.Add, tint = Frost.accent) {
                    val start = selected.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    runCatching {
                        ctx.startActivity(Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
                            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, start + 3_600_000)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
            }
            val list = if (upcoming) events.filter { it.lastDay >= today }.take(6) else on(selected)
            if (list.isEmpty()) FText(if (upcoming) "Nothing coming up" else "No events",
                Modifier.padding(vertical = 6.dp), size = 13.sp, color = Frost.muted)
            list.forEach { e -> AgendaRow(e, today, showDate = upcoming) }
        }
    }
}

@Composable
private fun DayCell(day: LocalDate, inMonth: Boolean, isToday: Boolean, isSelected: Boolean,
                    events: List<CalEvent>, modifier: Modifier, onClick: () -> Unit) {
    val holiday = events.any { it.holiday }
    Column(modifier.height(40.dp).pressable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(28.dp).clip(CircleShape)
                .background(if (isToday) Frost.accent else Color.Transparent)
                .border(1.dp, if (isSelected && !isToday) Frost.accent else Color.Transparent, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            FText(day.dayOfMonth.toString(), size = 12.sp, mono = true,
                color = when {
                    isToday -> Color.White
                    holiday -> Frost.accent
                    inMonth -> Frost.text
                    else -> Frost.subtle
                })
        }
        Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            events.map { it.color }.distinct().take(3).forEach {
                Box(Modifier.size(4.dp).clip(CircleShape).background(Color(it)).alpha(if (inMonth) 1f else 0.4f))
            }
        }
    }
}

@Composable
private fun AgendaRow(e: CalEvent, today: LocalDate, showDate: Boolean) {
    val ctx = LocalContext.current
    val whenText = buildString {
        if (showDate) append(when (e.startDay.coerceAtLeast(today)) {
            today -> "Today"
            today.plusDays(1) -> "Tmrw"
            else -> e.startDay.format(DateTimeFormatter.ofPattern("EEE d"))
        }).append("  ")
        append(if (e.allDay) "all day" else e.startTime.format(DateTimeFormatter.ofPattern("HH:mm")))
    }
    Row(
        Modifier.fillMaxWidth().pressable {
            runCatching {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.id))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }.padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(width = 3.dp, height = 18.dp).clip(CircleShape).background(Color(e.color)))
        FText(whenText, Modifier.width(if (showDate) 104.dp else 52.dp), size = 11.sp, mono = true,
            color = if (e.holiday) Frost.accent else Frost.muted)
        FText(e.title, Modifier.weight(1f), size = 14.sp)
    }
}

@Composable
private fun RoundBtn(icon: ImageVector, tint: Color = Frost.muted, onClick: () -> Unit) {
    Box(Modifier.size(32.dp).clip(CircleShape).pressable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(20.dp), tint = tint)
    }
}
