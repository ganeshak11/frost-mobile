package org.frost.launcher.data

import android.content.Context
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** Settings, saved in SharedPreferences and readable as Compose state. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("frost", Context.MODE_PRIVATE)

    var use24h by bool("use24h", true)
    /** Chronos' layout profile: Default, Focus or Minimal. */
    var profile by string("profile", "Default")
    // Weather place, same default as desktop Frost.
    var city by string("city", "Mysuru")
    var latitude by string("latitude", "12.2958")
    var longitude by string("longitude", "76.6394")
    var weatherCache by string("weatherCache", "")
    var ratesCache by string("ratesCache", "")
    var githubUser by string("githubUser", "ganeshak11")
    /** Spotlight's pin: stay open after opening something. */
    var pinned by bool("pinned", false)
    var askedPermissions by bool("askedPermissions", false)
    var askedWriteCalendar by bool("askedWriteCalendar", false)
    /** "frost" (red symbol on a glass tile) or "original". */
    var iconStyle by string("iconStyle", "frost")
    /** Frost Notes' strip at the top-right edge, over every app. */
    var notesStrip by bool("notesStrip", true)
    var lastNote by string("lastNote", "")
    /** Frost Link: the laptop's Tailscale address and port. */
    var linkHost by string("linkHost", "100.96.179.60:47830")
    /** Fortis Observe: the dashboard's address and its read-only WIDGET_TOKEN. */
    var observeUrl by string("observeUrl", "https://analytics.ganeshangadi.online")
    var observeToken by string("observeToken", "")
    var observeCache by string("observeCache", "")
    /** Widgets on the desk page, as JSON: [{id, x, y}]. */
    var widgets by string("widgets", "[]")
    /** Apps placed on the desk page, one AppEntry.key per line. */
    var homeApps by string("homeApps", "")
    /** The dock's apps, one key per line; empty until edited (then the default four are used). */
    var dock by string("dock", "")

    private fun bool(k: String, d: Boolean) =
        Pref(mutableStateOf(sp.getBoolean(k, d))) { sp.edit().putBoolean(k, it).apply() }

    private fun string(k: String, d: String) =
        Pref(mutableStateOf(sp.getString(k, d) ?: d)) { sp.edit().putString(k, it).apply() }

    class Pref<T>(private val state: MutableState<T>, private val save: (T) -> Unit) :
        ReadWriteProperty<Any?, T> {
        override fun getValue(thisRef: Any?, property: KProperty<*>): T = state.value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
            state.value = value
            save(value)
        }
    }
}
