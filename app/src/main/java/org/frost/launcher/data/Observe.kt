package org.frost.launcher.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

/**
 * Fortis Observe's read-only summary (/api/widget/summary): today's traffic on
 * the portfolio. Needs the dashboard's WIDGET_TOKEN; nothing is sent but the token.
 */
object ObserveApi {
    class HttpError(val code: Int) : Exception("HTTP $code")

    suspend fun fetch(baseUrl: String, token: String): String = withContext(Dispatchers.IO) {
        val c = URL(baseUrl.trimEnd('/') + "/api/widget/summary").openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 10_000
        c.setRequestProperty("Authorization", "Bearer $token")
        try {
            if (c.responseCode != 200) throw HttpError(c.responseCode)
            c.inputStream.bufferedReader().readText().also { JSONObject(it) }   // throws if not JSON
        } finally {
            c.disconnect()
        }
    }
}

class ObserveSummary(raw: String) {
    private val j = JSONObject(raw)

    class Hour(val hour: Int, val human: Int, val bot: Int)
    class Recent(val time: Instant, val path: String, val bot: Boolean, val place: String)

    val siteState: String = j.optJSONObject("site")?.optString("state") ?: "unknown"
    val siteLabel: String = j.optJSONObject("site")?.optString("label") ?: ""

    private val today = j.getJSONObject("today")
    val visitors = today.optInt("visitors")
    val visits = today.optInt("visits")
    val pageViews = today.optInt("pageViews")
    val botEvents = today.optInt("botEvents")

    /** Same part of yesterday; null if the dashboard sent none. */
    val visitorsYesterday: Int? = j.optJSONObject("yesterday")?.optInt("visitors")

    val hours: List<Hour> = j.optJSONArray("hours")?.let { a ->
        (0 until a.length()).map { a.getJSONObject(it).let { h -> Hour(h.optInt("hour"), h.optInt("human"), h.optInt("bot")) } }
    } ?: emptyList()

    val recent: List<Recent> = j.optJSONArray("recent")?.let { a ->
        (0 until a.length()).mapNotNull { i ->
            val r = a.getJSONObject(i)
            runCatching {
                Recent(Instant.parse(r.getString("time")), r.optString("path"), r.optBoolean("bot"),
                    r.optString("city").takeIf { it.isNotEmpty() && it != "null" } ?: r.optString("country").takeIf { it != "null" } ?: "")
            }.getOrNull()
        }
    } ?: emptyList()
}
