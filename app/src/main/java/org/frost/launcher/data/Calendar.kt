package org.frost.launcher.data

import android.content.ContentUris
import android.content.Context
import android.provider.CalendarContract.Instances
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

data class CalEvent(
    val id: Long,
    val title: String,
    val begin: Long,
    val end: Long,
    val allDay: Boolean,
    val color: Int,
    val calendar: String,
) {
    val holiday get() = calendar.contains("holiday", ignoreCase = true)

    /** All-day events are stored at UTC midnight; timed ones in real time. */
    private fun day(ms: Long): LocalDate =
        if (allDay) Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
        else Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()

    val startDay get() = day(begin)
    /** Last day it covers (end is exclusive). */
    val lastDay get() = if (end > begin) day(end - 1) else startDay
    val startTime: LocalDateTime get() = Instant.ofEpochMilli(begin).atZone(ZoneId.systemDefault()).toLocalDateTime()
}

/** Events from the phone's calendars (Google and any other synced account). */
object CalendarSource {
    fun events(context: Context, from: LocalDate, toExclusive: LocalDate): List<CalEvent> {
        val zone = ZoneId.systemDefault()
        // a day either side, so all-day events (UTC) near the edges are not missed
        val a = from.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val b = toExclusive.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val uri = Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, a); ContentUris.appendId(it, b)
        }.build()
        val proj = arrayOf(Instances.EVENT_ID, Instances.TITLE, Instances.BEGIN, Instances.END,
            Instances.ALL_DAY, Instances.DISPLAY_COLOR, Instances.CALENDAR_DISPLAY_NAME)
        val out = mutableListOf<CalEvent>()
        try {
            context.contentResolver.query(uri, proj, "${Instances.VISIBLE} = 1", null, "${Instances.BEGIN} ASC")?.use { c ->
                while (c.moveToNext()) {
                    out += CalEvent(c.getLong(0), c.getString(1) ?: "(No title)", c.getLong(2), c.getLong(3),
                        c.getInt(4) == 1, c.getInt(5), c.getString(6) ?: "")
                }
            }
        } catch (e: SecurityException) {
            return emptyList()
        }
        return out.filter { it.lastDay >= from && it.startDay < toExclusive }
    }
}
