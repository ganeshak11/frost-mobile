package org.frost.launcher.data

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.TimeZone

/**
 * The calendar side of Frost Link, on the phone.
 *  - [phoneEvents]: this phone's upcoming events, for the laptop's Agenda card.
 *  - [apply]: the laptop's events (its own, and its feeds) written into a local calendar
 *    called "Laptop (Frost)" on this phone. It is a LOCAL calendar: it stays on this phone,
 *    is never uploaded to Google, and is replaced as a whole when the laptop's events change.
 * Calendars both sides already have (holidays, F1) are taken from one side only.
 */
object LaptopCalendar {
    const val NAME = "Laptop (Frost)"
    private const val ACCOUNT = "Frost"

    private fun asSync(uri: Uri): Uri = uri.buildUpon()
        .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
        .appendQueryParameter(Calendars.ACCOUNT_NAME, ACCOUNT)
        .appendQueryParameter(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
        .build()

    fun canWrite(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** This phone's events from today-7 to +180 days, without the laptop's own calendar. */
    fun phoneEvents(ctx: Context): JSONObject {
        val today = LocalDate.now()
        val list = JSONArray()
        CalendarSource.events(ctx, today.minusDays(7), today.plusDays(180))
            .filter { it.calendar != NAME }
            .forEach { e ->
                list.put(JSONObject()
                    .put("date", e.startDay.toString())
                    .put("time", if (e.allDay) "" else e.startTime.toLocalTime().toString().take(5))
                    .put("title", e.title)
                    .put("color", "#%06X".format(e.color and 0xFFFFFF))
                    .put("calendar", e.calendar))
            }
        return JSONObject().put("events", list).put("at", System.currentTimeMillis() / 1000)
    }

    /** Names of the phone's visible calendars, to leave out laptop feeds the phone already has. */
    private fun phoneCalendars(ctx: Context): List<String> = runCatching {
        ctx.contentResolver.query(Calendars.CONTENT_URI, arrayOf(Calendars.CALENDAR_DISPLAY_NAME),
            "${Calendars.VISIBLE} = 1", null, null)?.use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0) ?: "") }
        }.orEmpty()
    }.getOrDefault(emptyList())

    private fun calendarId(ctx: Context): Long? {
        ctx.contentResolver.query(Calendars.CONTENT_URI, arrayOf(Calendars._ID),
            "${Calendars.ACCOUNT_NAME} = ? AND ${Calendars.ACCOUNT_TYPE} = ?",
            arrayOf(ACCOUNT, CalendarContract.ACCOUNT_TYPE_LOCAL), null)?.use { c -> if (c.moveToFirst()) return c.getLong(0) }
        val v = ContentValues().apply {
            put(Calendars.ACCOUNT_NAME, ACCOUNT)
            put(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            put(Calendars.NAME, NAME)
            put(Calendars.CALENDAR_DISPLAY_NAME, NAME)
            put(Calendars.CALENDAR_COLOR, 0xFFF21D43.toInt())
            put(Calendars.CALENDAR_ACCESS_LEVEL, Calendars.CAL_ACCESS_OWNER)
            put(Calendars.OWNER_ACCOUNT, ACCOUNT)
            put(Calendars.VISIBLE, 1)
            put(Calendars.SYNC_EVENTS, 1)
            put(Calendars.CALENDAR_TIME_ZONE, TimeZone.getDefault().id)
        }
        return ctx.contentResolver.insert(asSync(Calendars.CONTENT_URI), v)?.lastPathSegment?.toLongOrNull()
    }

    private class Ev(val title: String, val date: LocalDate, val time: String, val repeat: String)

    /** The laptop's events this phone should show; returns how many, or null if nothing changed. */
    fun apply(ctx: Context, laptop: JSONObject, lastHash: String?): Pair<Int, String>? {
        if (!canWrite(ctx)) return null
        val mine = phoneCalendars(ctx).filter { it != NAME }.joinToString(" | ")
        val phoneHasHolidays = Regex("holiday", RegexOption.IGNORE_CASE).containsMatchIn(mine)
        val phoneHasF1 = Regex("formula ?1|\\bf1\\b", RegexOption.IGNORE_CASE).containsMatchIn(mine)

        val evs = mutableListOf<Ev>()
        laptop.optJSONArray("local")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val d = runCatching { LocalDate.parse(o.getString("date")) }.getOrNull() ?: continue
                evs += Ev(o.optString("title"), d, o.optString("time"), o.optString("repeat"))
            }
        }
        laptop.optJSONArray("feeds")?.let { a ->
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val src = o.optString("source")
                if (o.optBoolean("holiday") && phoneHasHolidays) continue
                if (phoneHasF1 && Regex("formula ?1|\\bf1\\b", RegexOption.IGNORE_CASE).containsMatchIn(src)) continue
                val d = runCatching { LocalDate.parse(o.getString("date")) }.getOrNull() ?: continue
                evs += Ev(o.optString("title"), d, o.optString("time"), "")
            }
        }
        val hash = MessageDigest.getInstance("SHA-1")
            .digest(evs.joinToString("\n") { "${it.date}|${it.time}|${it.repeat}|${it.title}" }.toByteArray())
            .joinToString("") { "%02x".format(it) }
        if (hash == lastHash) return null

        val cal = calendarId(ctx) ?: return null
        val cr = ctx.contentResolver
        val ops = ArrayList<android.content.ContentProviderOperation>()
        ops += android.content.ContentProviderOperation.newDelete(asSync(Events.CONTENT_URI))
            .withSelection("${Events.CALENDAR_ID} = ?", arrayOf(cal.toString())).build()
        val zone = ZoneId.systemDefault()
        for (e in evs) {
            val allDay = e.time.isBlank()
            val start = if (allDay) e.date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                        else e.date.atTime(runCatching { LocalTime.parse(e.time) }.getOrDefault(LocalTime.NOON)).atZone(zone).toInstant().toEpochMilli()
            val rrule = when (e.repeat) { "yearly" -> "FREQ=YEARLY"; "monthly" -> "FREQ=MONTHLY"; "weekly" -> "FREQ=WEEKLY"; else -> null }
            val v = ContentValues().apply {
                put(Events.CALENDAR_ID, cal)
                put(Events.TITLE, e.title)
                put(Events.DTSTART, start)
                put(Events.ALL_DAY, if (allDay) 1 else 0)
                put(Events.EVENT_TIMEZONE, if (allDay) "UTC" else zone.id)
                if (rrule != null) { put(Events.RRULE, rrule); put(Events.DURATION, if (allDay) "P1D" else "PT1H") }
                else put(Events.DTEND, start + if (allDay) 86_400_000L else 3_600_000L)
            }
            ops += android.content.ContentProviderOperation.newInsert(asSync(Events.CONTENT_URI)).withValues(v).build()
        }
        cr.applyBatch(CalendarContract.AUTHORITY, ops)
        return evs.size to hash
    }
}
