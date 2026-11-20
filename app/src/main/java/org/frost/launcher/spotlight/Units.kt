package org.frost.launcher.spotlight

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Unit and currency conversion: "10 km in miles", "72 f to c", "100 usd in inr". */
object Units {
    private class U(val dim: String, val factor: Double, val offset: Double = 0.0, val symbol: String)

    private val table = mutableMapOf<String, U>()
    private fun def(dim: String, factor: Double, symbol: String, vararg names: String, offset: Double = 0.0) {
        val u = U(dim, factor, offset, symbol)
        (names.toList() + symbol).forEach { table[it.lowercase()] = u }
    }

    init {
        // length (m)
        def("length", 0.001, "mm", "millimeter", "millimetre")
        def("length", 0.01, "cm", "centimeter", "centimetre")
        def("length", 1.0, "m", "meter", "metre")
        def("length", 1000.0, "km", "kilometer", "kilometre")
        def("length", 0.0254, "in", "inch", "inches", "\"")
        def("length", 0.3048, "ft", "foot", "feet", "'")
        def("length", 0.9144, "yd", "yard")
        def("length", 1609.344, "mi", "mile")
        def("length", 1852.0, "nmi", "nautical mile")
        // mass (kg)
        def("mass", 1e-6, "mg", "milligram")
        def("mass", 0.001, "g", "gram", "gm")
        def("mass", 1.0, "kg", "kilogram", "kilo")
        def("mass", 1000.0, "t", "tonne", "ton")
        def("mass", 0.028349523125, "oz", "ounce")
        def("mass", 0.45359237, "lb", "pound", "lbs")
        def("mass", 6.35029318, "st", "stone")
        // temperature (K)
        def("temp", 1.0, "°C", "c", "celsius", "degc", offset = 273.15)
        def("temp", 5.0 / 9, "°F", "f", "fahrenheit", "degf", offset = 459.67 * 5 / 9)
        def("temp", 1.0, "K", "kelvin")
        // volume (L)
        def("volume", 0.001, "ml", "milliliter", "millilitre")
        def("volume", 1.0, "L", "l", "liter", "litre")
        def("volume", 1000.0, "m³", "m3", "cubic meter")
        def("volume", 3.785411784, "gal", "gallon")
        def("volume", 0.946352946, "qt", "quart")
        def("volume", 0.473176473, "pt", "pint")
        def("volume", 0.2365882365, "cup")
        def("volume", 0.0295735295625, "fl oz", "floz", "fluid ounce")
        def("volume", 0.01478676478125, "tbsp", "tablespoon")
        def("volume", 0.00492892159375, "tsp", "teaspoon")
        // speed (m/s)
        def("speed", 1.0, "m/s", "mps")
        def("speed", 1 / 3.6, "km/h", "kmh", "kph", "kmph")
        def("speed", 0.44704, "mph")
        def("speed", 0.514444, "kn", "knot")
        // area (m²)
        def("area", 1e-4, "cm²", "cm2")
        def("area", 1.0, "m²", "m2", "sqm")
        def("area", 1e6, "km²", "km2")
        def("area", 1e4, "ha", "hectare")
        def("area", 4046.8564224, "acre")
        def("area", 0.09290304, "ft²", "ft2", "sqft")
        def("area", 2589988.110336, "mi²", "mi2", "sqmi")
        // data (bytes)
        def("data", 0.125, "bit")
        def("data", 1.0, "B", "byte")
        def("data", 1e3, "kB", "kb", "kilobyte")
        def("data", 1e6, "MB", "mb", "megabyte")
        def("data", 1e9, "GB", "gb", "gigabyte")
        def("data", 1e12, "TB", "tb", "terabyte")
        def("data", 1024.0, "KiB", "kib")
        def("data", 1048576.0, "MiB", "mib")
        def("data", 1073741824.0, "GiB", "gib")
        // time (s)
        def("time", 0.001, "ms", "millisecond")
        def("time", 1.0, "s", "sec", "second")
        def("time", 60.0, "min", "minute")
        def("time", 3600.0, "h", "hr", "hour")
        def("time", 86400.0, "d", "day")
        def("time", 604800.0, "wk", "week")
        def("time", 2629746.0, "mo", "month")
        def("time", 31556952.0, "yr", "year")
        // angle (rad)
        def("angle", Math.PI / 180, "°", "deg", "degree")
        def("angle", 1.0, "rad", "radian")
    }

    private val pattern = Regex("""^\s*(-?\d+(?:[.,]\d+)?)\s*(.+?)\s+(?:in|to|as|into)\s+(.+?)\s*$""", RegexOption.IGNORE_CASE)

    private fun unit(name: String): U? {
        val n = name.trim().lowercase()
        return table[n] ?: table[n.removeSuffix("s")] ?: table[n.removeSuffix("es")]
    }

    data class Conversion(val from: String, val to: String)

    /** Physical units; null if the query is not a conversion. */
    fun convert(q: String): Conversion? {
        val m = pattern.matchEntire(q) ?: return null
        val v = m.groupValues[1].replace(",", ".").toDoubleOrNull() ?: return null
        val a = unit(m.groupValues[2]) ?: return null
        val b = unit(m.groupValues[3]) ?: return null
        if (a.dim != b.dim) return null
        val base = v * a.factor + a.offset
        val out = (base - b.offset) / b.factor
        return Conversion("${Calc.format(v)} ${a.symbol}", "${Calc.format(round(out))} ${b.symbol}")
    }

    /** Currencies, from a daily rates table (USD based). */
    fun currency(q: String, rates: Map<String, Double>?): Conversion? {
        val m = pattern.matchEntire(q) ?: return null
        val v = m.groupValues[1].replace(",", ".").toDoubleOrNull() ?: return null
        val a = m.groupValues[2].trim().uppercase()
        val b = m.groupValues[3].trim().uppercase()
        val ra = rates?.get(a) ?: return null
        val rb = rates[b] ?: return null
        return Conversion("${Calc.format(v)} $a", "%.2f %s".format(v / ra * rb, b))
    }

    fun mightBeCurrency(q: String): Boolean = Regex("""^\s*-?\d+(?:[.,]\d+)?\s*[a-zA-Z]{3}\s+(in|to|as|into)\s+[a-zA-Z]{3}\s*$""").matches(q)

    /** USD-based rates from open.er-api.com (free, no key). */
    fun fetchRates(): Pair<Long, Map<String, Double>> {
        val c = URL("https://open.er-api.com/v6/latest/USD").openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000
        try {
            val j = JSONObject(c.inputStream.bufferedReader().readText())
            val r = j.getJSONObject("rates")
            return System.currentTimeMillis() to r.keys().asSequence().associateWith { r.getDouble(it) }
        } finally { c.disconnect() }
    }

    private fun round(v: Double) = if (kotlin.math.abs(v) >= 1e-4) "%.6g".format(v).toDouble() else v
}
