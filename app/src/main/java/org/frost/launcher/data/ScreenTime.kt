package org.frost.launcher.data

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Process
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId

/**
 * The phone's screen time, in the laptop tracker's own day format:
 *   {"apps": {"<package>": {"secs": 812.0, "name": "WhatsApp", "icon": ""}}, "hours": [24 numbers]}
 * Worked out from Android's usage events (which app was in front, and when the screen
 * was on). Only app names and seconds, never what was on screen. Needs "Usage access".
 */
object PhoneScreenTime {
    fun hasAccess(ctx: Context): Boolean {
        val ops = ctx.getSystemService(AppOpsManager::class.java)
        return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName) == AppOpsManager.MODE_ALLOWED
    }

    /** Home apps and the system UI are not "using" the phone, like plasmashell on the laptop. */
    private fun ignored(ctx: Context): Set<String> {
        val homes = ctx.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            .map { it.activityInfo.packageName }
        return homes.toSet() + setOf(ctx.packageName, "com.android.systemui", "android")
    }

    private val cache = HashMap<LocalDate, Pair<Long, JSONObject>>()

    /** [compute], remembered: past days for good, today for a minute. */
    @Synchronized
    fun day(ctx: Context, date: LocalDate): JSONObject {
        val now = System.currentTimeMillis()
        val hit = cache[date]
        val today = LocalDate.now()
        if (hit != null && (date < today || now - hit.first < 60_000)) return hit.second
        cache.keys.removeAll { it < today.minusDays(10) }
        return compute(ctx, date).also { cache[date] = now to it }
    }

    private fun compute(ctx: Context, date: LocalDate): JSONObject {
        val zone = ZoneId.systemDefault()
        val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = minOf(date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), System.currentTimeMillis())
        val secs = mutableMapOf<String, Double>()
        val hours = DoubleArray(24)
        val skip = ignored(ctx)

        fun credit(pkg: String, from: Long, to: Long) {
            val a = maxOf(from, start); val b = minOf(to, end)
            if (b <= a || pkg in skip) return
            secs[pkg] = (secs[pkg] ?: 0.0) + (b - a) / 1000.0
            var t = a
            while (t < b) {   // split across the hours it covers
                val hourEnd = (t - start) / 3_600_000 * 3_600_000 + start + 3_600_000
                val upto = minOf(hourEnd, b)
                val h = ((t - start) / 3_600_000).toInt().coerceIn(0, 23)
                hours[h] += (upto - t) / 1000.0
                t = upto
            }
        }

        if (end > start) {
            val usm = ctx.getSystemService(UsageStatsManager::class.java)
            // from an hour before midnight, to know what was already open
            val events = usm.queryEvents(start - 3_600_000, end)
            val e = UsageEvents.Event()
            var cur: String? = null
            var since = 0L
            var screenOn = true
            while (events.hasNextEvent()) {
                events.getNextEvent(e)
                when (e.eventType) {
                    UsageEvents.Event.ACTIVITY_RESUMED -> {
                        if (cur != null && cur != e.packageName && screenOn) credit(cur, since, e.timeStamp)
                        if (cur != e.packageName || !screenOn) since = e.timeStamp
                        cur = e.packageName; screenOn = true
                    }
                    UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> if (e.packageName == cur) {
                        if (screenOn) credit(cur, since, e.timeStamp)
                        cur = null
                    }
                    UsageEvents.Event.SCREEN_NON_INTERACTIVE, UsageEvents.Event.KEYGUARD_SHOWN -> {
                        if (cur != null && screenOn) credit(cur, since, e.timeStamp)
                        screenOn = false
                    }
                    UsageEvents.Event.SCREEN_INTERACTIVE, UsageEvents.Event.KEYGUARD_HIDDEN -> if (!screenOn) {
                        screenOn = true; since = e.timeStamp
                    }
                }
            }
            if (cur != null && screenOn) credit(cur, since, end)
        }

        val pm = ctx.packageManager
        val apps = JSONObject()
        for ((pkg, s) in secs) if (s >= 1) {
            val name = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
            apps.put(pkg, JSONObject().put("secs", Math.round(s * 10) / 10.0).put("name", name).put("icon", ""))
        }
        return JSONObject().put("apps", apps).put("hours", JSONArray(hours.map { Math.round(it * 10) / 10.0 }))
    }

    fun total(day: JSONObject): Long {
        val apps = day.optJSONObject("apps") ?: return 0
        return apps.keys().asSequence().sumOf { apps.getJSONObject(it).optDouble("secs", 0.0) }.toLong()
    }
}
