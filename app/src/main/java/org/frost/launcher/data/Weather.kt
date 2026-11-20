package org.frost.launcher.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalDateTime

/** Open-Meteo forecast (free, no account). Only the configured place's coordinates are sent. */
object WeatherApi {
    suspend fun fetch(lat: String, lon: String): String = withContext(Dispatchers.IO) {
        val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
            "&current=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,weather_code,is_day" +
            "&hourly=temperature_2m,weather_code,precipitation_probability,is_day" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
            "&timezone=auto&forecast_days=5&forecast_hours=12"
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 10_000
        try {
            if (c.responseCode != 200) error("HTTP ${c.responseCode}")
            c.inputStream.bufferedReader().readText().also { JSONObject(it) }   // throws if not JSON
        } finally {
            c.disconnect()
        }
    }
}

class Wx(raw: String) {
    private val j = JSONObject(raw)
    private val cur = j.getJSONObject("current")
    val temp = cur.getDouble("temperature_2m")
    val feels = cur.getDouble("apparent_temperature")
    val humidity = cur.getInt("relative_humidity_2m")
    val wind = cur.getDouble("wind_speed_10m")
    val code = cur.getInt("weather_code")
    val isDay = cur.getInt("is_day") == 1

    class Day(val date: LocalDate, val code: Int, val max: Double, val min: Double)
    class Hour(val time: LocalDateTime, val temp: Double, val code: Int, val rain: Int, val isDay: Boolean)

    val days: List<Day> = j.getJSONObject("daily").let { d ->
        val t = d.getJSONArray("time")
        (0 until t.length()).map {
            Day(LocalDate.parse(t.getString(it)), d.getJSONArray("weather_code").getInt(it),
                d.getJSONArray("temperature_2m_max").getDouble(it), d.getJSONArray("temperature_2m_min").getDouble(it))
        }
    }
    val hours: List<Hour> = j.getJSONObject("hourly").let { h ->
        val t = h.getJSONArray("time")
        (0 until t.length()).map {
            Hour(LocalDateTime.parse(t.getString(it)), h.getJSONArray("temperature_2m").getDouble(it),
                h.getJSONArray("weather_code").getInt(it),
                h.getJSONArray("precipitation_probability").optInt(it, 0),
                h.getJSONArray("is_day").getInt(it) == 1)
        }
    }
}
