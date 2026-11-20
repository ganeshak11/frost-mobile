package org.frost.launcher.spotlight

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.graphics.vector.ImageVector
import org.frost.launcher.Services
import org.frost.launcher.data.AppEntry
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.DateFormat
import java.util.Date

/** Groups, in the order Spotlight shows them. */
enum class Group(val label: String) {
    Calculator("Calculator"), Units("Unit Conversion"), Terminal("Terminal"), GitHub("GitHub"),
    Apps("Applications"), Contacts("Contacts"), Settings("System Settings"), Files("Files"), Web("Web Search"),
}

sealed interface RIcon {
    data class App(val app: AppEntry) : RIcon
    data class Vec(val v: ImageVector) : RIcon
    data class Thumb(val uri: Uri, val fallback: ImageVector) : RIcon
    data class Letter(val text: String) : RIcon
}

class Act(val label: String, val icon: ImageVector, val run: (Context) -> Unit)

/** Details for the preview: a line about it, key/value rows, some text, a picture. */
data class Details(val about: String = "", val rows: List<Pair<String, String>> = emptyList(),
                   val text: String = "", val image: Uri? = null)

class Result(
    val key: String,
    val group: Group,
    val title: String,
    val sub: String = "",
    val icon: RIcon,
    val mono: Boolean = false,
    /** A bare answer (calculator, units) is shown large in the preview. */
    val answer: Boolean = false,
    /** For "> command" rows: run in the launcher's shell, output in the preview. */
    val command: String? = null,
    /** Whether Spotlight closes after opening it (copying an answer keeps it open). */
    val closes: Boolean = true,
    val actions: List<Act> = emptyList(),
    val details: suspend (Context) -> Details = { Details() },
    val open: (Context) -> Unit,
)

data class Repo(val name: String, val description: String, val url: String)

private fun Context.go(intent: Intent) {
    runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { Toast.makeText(this, "Nothing on this phone can open that", Toast.LENGTH_SHORT).show() }
}
private fun Context.url(u: String) = go(Intent(Intent.ACTION_VIEW, Uri.parse(u)))
private fun Context.copy(text: String) {
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Frost", text))
    Toast.makeText(this, "Copied $text", Toast.LENGTH_SHORT).show()
}
private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

object Search {
    /** Fuzzy: whole-word prefix > substring > letters in order (fr -> frost, fortis). Frost's score(). */
    fun score(text: String, q: String): Double {
        val a = text.lowercase(); val t = q.lowercase()
        if (t.isEmpty()) return 0.0
        if (a.startsWith(t)) return 3.0
        if (a.split(Regex("[/\\-_ .]")).any { it.startsWith(t) }) return 2.5
        if (a.contains(t)) return 2.0
        var i = 0
        for (c in a) if (i < t.length && c == t[i]) i++
        return if (i == t.length) 1.0 else 0.0
    }

    // ---- web shortcuts (KRunner's gg: dd: yt: …) --------------------------------
    private val web = linkedMapOf(
        "gg" to ("Google" to "https://www.google.com/search?q="),
        "dd" to ("DuckDuckGo" to "https://duckduckgo.com/?q="),
        "yt" to ("YouTube" to "https://www.youtube.com/results?search_query="),
        "wp" to ("Wikipedia" to "https://en.wikipedia.org/w/index.php?search="),
        "mp" to ("Maps" to "https://www.google.com/maps/search/?api=1&query="),
        "ps" to ("Play Store" to "market://search?q="),
    )

    fun isCommand(q: String) = q.startsWith(">")
    fun isGh(q: String) = q.lowercase().startsWith("gh:")
    private fun webPrefix(q: String) = web.keys.firstOrNull { q.lowercase().startsWith("$it:") }
    fun special(q: String) = isCommand(q) || isGh(q) || webPrefix(q) != null

    /** Everything that can be answered at once, without I/O. */
    fun instant(q: String, apps: List<AppEntry>, repos: List<Repo>, rates: Map<String, Double>?): List<Result> {
        val t = q.trim()
        if (t.isEmpty()) return emptyList()
        val out = mutableListOf<Result>()

        if (isCommand(t)) {
            val c = t.drop(1).trim()
            if (c.isNotEmpty()) out += Result("cmd:$c", Group.Terminal, c, "Run in the launcher's shell (sandboxed)",
                RIcon.Vec(Icons.Rounded.Terminal), mono = true, command = c, closes = false,
                actions = listOf(Act("Copy", Icons.Rounded.ContentCopy) { it.copy(c) })) {}
            return out
        }
        if (isGh(t)) {
            val g = t.drop(3).trim()
            repos.map { it to if (g.isEmpty()) 1.0 else maxOf(score(it.name.substringAfter('/'), g), score(it.name, g)) }
                .filter { it.second > 0 }.sortedByDescending { it.second }.take(6).forEach { (r, _) ->
                    out += Result("gh:" + r.name, Group.GitHub, r.name, r.description.ifEmpty { "Open on GitHub" },
                        RIcon.Vec(Icons.Rounded.Code), details = { Details(about = r.description, rows = listOf("Link" to r.url)) },
                        actions = listOf(Act("Copy link", Icons.Rounded.Link) { it.copy(r.url) })) { it.url(r.url) }
                }
            if (g.isNotEmpty()) {
                val u = "https://github.com/search?q=${enc(g)}&type=repositories"
                out += Result("gh-search:$g", Group.GitHub, "Search GitHub for “$g”", "github.com/search",
                    RIcon.Vec(Icons.Rounded.Search)) { it.url(u) }
            }
            return out
        }
        webPrefix(t)?.let { p ->
            val (name, base) = web.getValue(p)
            val words = t.substring(p.length + 1).trim()
            if (words.isNotEmpty()) out += Result("web:$p:$words", Group.Web, "Search $name for “$words”", base.substringBefore("?").removePrefix("https://"),
                RIcon.Vec(Icons.Rounded.Public)) { it.url(base + enc(words)) }
            return out
        }

        // calculator
        Calc.expression(t)?.let { e ->
            Calc.eval(e)?.let { v ->
                val s = Calc.format(v)
                out += Result("calc:$e", Group.Calculator, s, "", RIcon.Vec(Icons.Rounded.Calculate), answer = true, closes = false,
                    details = { Details(rows = listOf("Sum" to e)) }) { it.copy(s) }
            }
        }
        // units and currencies
        (Units.convert(t) ?: Units.currency(t, rates))?.let { c ->
            val value = c.to.substringBefore(' ')
            out += Result("units:$t", Group.Units, c.to, "", RIcon.Vec(Icons.Rounded.Straighten), answer = true, closes = false,
                details = { Details(rows = listOf("From" to c.from, "To" to c.to)) }) { it.copy(value) }
        }

        // applications
        apps.map { it to maxOf(score(it.label, t), score(it.packageName, t) - 0.5) }
            .filter { it.second > 0 }.sortedWith(compareByDescending<Pair<AppEntry, Double>> { it.second }.thenBy { it.first.label.length })
            .take(6).forEach { (a, _) -> out += appResult(a) }

        // settings pages
        settings.map { s -> s to (listOf(s.title) + s.words).maxOf { score(it, t) } }
            .filter { it.second >= 2.0 || (t.length >= 3 && it.second > 0 && score(it.first.title, t) > 0) }
            .sortedByDescending { it.second }.take(4).forEach { (s, _) ->
                out += Result("set:" + s.title, Group.Settings, s.title, "Settings", RIcon.Vec(s.icon),
                    details = { Details(about = s.words.joinToString(", ")) }) { it.go(Intent(s.action)) }
            }

        // web search, always last
        out += Result("web:$t", Group.Web, "Search Google for “$t”", "gg: google · dd: duckduckgo · yt: youtube",
            RIcon.Vec(Icons.Rounded.Public)) { it.url(web.getValue("gg").second + enc(t)) }
        return out
    }

    private fun appResult(a: AppEntry) = Result(
        "app:" + a.key, Group.Apps, a.label, "", RIcon.App(a),
        actions = listOf(
            Act("App info", Icons.Rounded.Info) { Services.apps.details(a) },
            Act("Play Store", Icons.Rounded.Shop) { it.url("market://details?id=${a.packageName}") },
            Act("Uninstall", Icons.Rounded.Delete) { it.go(Intent(Intent.ACTION_DELETE, Uri.parse("package:${a.packageName}"))) },
        ),
        details = { ctx ->
            val rows = mutableListOf("Package" to a.packageName)
            runCatching {
                val pi = ctx.packageManager.getPackageInfo(a.packageName, 0)
                pi.versionName?.let { rows += "Version" to it }
                rows += "Installed" to DateFormat.getDateInstance().format(Date(pi.firstInstallTime))
                rows += "Updated" to DateFormat.getDateInstance().format(Date(pi.lastUpdateTime))
            }
            Details(rows = rows)
        },
    ) { Services.apps.launch(a) }

    // ---- contacts ---------------------------------------------------------------
    fun contacts(ctx: Context, q: String): List<Result> = runCatching {
        val uri = Uri.withAppendedPath(ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI, Uri.encode(q))
        val proj = arrayOf(ContactsContract.CommonDataKinds.Phone.CONTACT_ID, ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI)
        val seen = mutableMapOf<Long, MutableList<String>>()
        val out = mutableListOf<Result>()
        ctx.contentResolver.query(uri, proj, null, null, null)?.use { c ->
            while (c.moveToNext() && out.size < 4) {
                val id = c.getLong(0)
                val number = c.getString(3) ?: ""
                seen[id]?.let { it += number; continue }
                val numbers = mutableListOf(number)
                seen[id] = numbers
                val name = c.getString(2) ?: number
                val lookup = ContactsContract.Contacts.getLookupUri(id, c.getString(1))
                val photo = c.getString(4)?.let(Uri::parse)
                out += Result("contact:$id", Group.Contacts, name, number,
                    if (photo != null) RIcon.Thumb(photo, Icons.Rounded.Person) else RIcon.Letter(name.take(1).uppercase()),
                    actions = listOf(
                        Act("Call", Icons.Rounded.Call) { it.go(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number"))) },
                        Act("Message", Icons.AutoMirrored.Rounded.Message) { it.go(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number"))) },
                        Act("Copy number", Icons.Rounded.ContentCopy) { it.copy(number) },
                    ),
                    details = { Details(rows = numbers.distinct().map { "Phone" to it }, image = photo) },
                ) { it.go(Intent(Intent.ACTION_VIEW, lookup)) }
            }
        }
        out
    }.getOrDefault(emptyList())

    // ---- files (photos, videos, music, downloads the phone has indexed) -------------
    fun files(ctx: Context, q: String): List<Result> = runCatching {
        val base = MediaStore.Files.getContentUri("external")
        val proj = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_MODIFIED, MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.Files.FileColumns.MEDIA_TYPE)
        val args = Bundle().apply {
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION, "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?")
            putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, arrayOf("%$q%"))
            putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf(MediaStore.MediaColumns.DATE_MODIFIED))
            putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION, ContentResolver.QUERY_SORT_DIRECTION_DESCENDING)
            putInt(ContentResolver.QUERY_ARG_LIMIT, 6)
        }
        val out = mutableListOf<Result>()
        ctx.contentResolver.query(base, proj, args, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val name = c.getString(1) ?: continue
                val mime = c.getString(2) ?: "application/octet-stream"
                val size = c.getLong(3)
                val modified = c.getLong(4) * 1000
                val path = c.getString(5) ?: ""
                val (uri, icon) = when (c.getInt(6)) {
                    MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE -> ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id) to Icons.Rounded.Image
                    MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO -> ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id) to Icons.Rounded.Movie
                    MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO -> ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id) to Icons.Rounded.MusicNote
                    else -> ContentUris.withAppendedId(base, id) to Icons.Rounded.Description
                }
                val visual = mime.startsWith("image/") || mime.startsWith("video/")
                out += Result("file:$id", Group.Files, name, path.trimEnd('/'),
                    if (visual) RIcon.Thumb(uri, icon) else RIcon.Vec(icon),
                    actions = listOf(Act("Share", Icons.Rounded.Share) {
                        it.go(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), name))
                    }),
                    details = { cx ->
                        Details(rows = listOf("Type" to mime, "Size" to Formatter.formatShortFileSize(cx, size),
                            "Modified" to DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(modified)),
                            "Folder" to path.trimEnd('/')), image = if (visual) uri else null)
                    },
                ) { it.go(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
            }
        }
        out
    }.getOrDefault(emptyList())

    // ---- GitHub repositories (public API) ---------------------------------------------
    fun repos(user: String): List<Repo> = runCatching {
        val c = URL("https://api.github.com/users/${enc(user)}/repos?per_page=100&sort=updated").openConnection() as HttpURLConnection
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.connectTimeout = 8000; c.readTimeout = 8000
        try {
            val a = JSONArray(c.inputStream.bufferedReader().readText())
            (0 until a.length()).map { a.getJSONObject(it) }.map {
                Repo(it.getString("full_name"), it.optString("description").takeUnless { d -> d == "null" } ?: "", it.getString("html_url"))
            }
        } finally { c.disconnect() }
    }.getOrDefault(emptyList())

    // ---- "> command" ---------------------------------------------------------------------
    fun run(ctx: Context, cmd: String): String = runCatching {
        val p = ProcessBuilder("sh", "-c", cmd).directory(ctx.filesDir).redirectErrorStream(true).start()
        val text = p.inputStream.bufferedReader().use { r ->
            val sb = StringBuilder()
            val buf = CharArray(4096)
            while (sb.length < 4000) { val n = r.read(buf); if (n < 0) break; sb.append(buf, 0, n) }
            sb.toString()
        }
        if (!p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)) p.destroyForcibly()
        text.ifEmpty { "(no output, exit ${runCatching { p.exitValue() }.getOrDefault(-1)})" }
    }.getOrElse { "Could not run: ${it.message}" }

    // ---- Android settings pages ------------------------------------------------------------
    class SettingPage(val title: String, val action: String, val icon: ImageVector, val words: List<String>)

    val settings = listOf(
        SettingPage("Wi-Fi", Settings.ACTION_WIFI_SETTINGS, Icons.Rounded.Wifi, listOf("wifi", "wireless", "network", "internet")),
        SettingPage("Bluetooth", Settings.ACTION_BLUETOOTH_SETTINGS, Icons.Rounded.Bluetooth, listOf("bluetooth", "pair", "headphones", "earbuds")),
        SettingPage("Mobile network", Settings.ACTION_NETWORK_OPERATOR_SETTINGS, Icons.Rounded.SignalCellularAlt, listOf("sim", "mobile data", "cellular", "5g", "apn")),
        SettingPage("Data usage", Settings.ACTION_DATA_USAGE_SETTINGS, Icons.Rounded.DataUsage, listOf("data", "usage", "limit")),
        SettingPage("Hotspot & tethering", "android.settings.TETHER_SETTINGS", Icons.Rounded.WifiTethering, listOf("hotspot", "tether", "share internet")),
        SettingPage("Airplane mode", Settings.ACTION_AIRPLANE_MODE_SETTINGS, Icons.Rounded.AirplanemodeActive, listOf("airplane", "flight")),
        SettingPage("NFC", Settings.ACTION_NFC_SETTINGS, Icons.Rounded.Nfc, listOf("nfc", "tap to pay", "contactless")),
        SettingPage("VPN", Settings.ACTION_VPN_SETTINGS, Icons.Rounded.VpnKey, listOf("vpn", "private network")),
        SettingPage("Cast", Settings.ACTION_CAST_SETTINGS, Icons.Rounded.Cast, listOf("cast", "screen mirror", "tv")),
        SettingPage("Display", Settings.ACTION_DISPLAY_SETTINGS, Icons.Rounded.Brightness6, listOf("brightness", "screen", "refresh rate", "font size", "timeout")),
        SettingPage("Night light", Settings.ACTION_NIGHT_DISPLAY_SETTINGS, Icons.Rounded.NightsStay, listOf("night light", "eye comfort", "blue light")),
        SettingPage("Wallpaper", Intent.ACTION_SET_WALLPAPER, Icons.Rounded.Wallpaper, listOf("wallpaper", "background")),
        SettingPage("Sound & vibration", Settings.ACTION_SOUND_SETTINGS, Icons.AutoMirrored.Rounded.VolumeUp, listOf("sound", "volume", "ringtone", "vibration", "silent")),
        SettingPage("Do not disturb", Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS, Icons.Rounded.DoNotDisturbOn, listOf("dnd", "do not disturb", "focus", "quiet")),
        SettingPage("Notifications", Settings.ACTION_ALL_APPS_NOTIFICATION_SETTINGS, Icons.Rounded.Notifications, listOf("notifications", "alerts")),
        SettingPage("Notification access", Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, Icons.Rounded.NotificationsActive, listOf("notification access", "listener", "media")),
        SettingPage("Battery", Intent.ACTION_POWER_USAGE_SUMMARY, Icons.Rounded.BatteryFull, listOf("battery", "power", "saver", "charging")),
        SettingPage("Apps", Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS, Icons.Rounded.Apps, listOf("apps", "applications", "installed")),
        SettingPage("Default apps", Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, Icons.Rounded.Star, listOf("default apps", "browser", "sms app")),
        SettingPage("Home app", Settings.ACTION_HOME_SETTINGS, Icons.Rounded.Home, listOf("launcher", "home screen", "home app")),
        SettingPage("Storage", Settings.ACTION_INTERNAL_STORAGE_SETTINGS, Icons.Rounded.Storage, listOf("storage", "space", "free up")),
        SettingPage("Location", Settings.ACTION_LOCATION_SOURCE_SETTINGS, Icons.Rounded.LocationOn, listOf("location", "gps")),
        SettingPage("Security", Settings.ACTION_SECURITY_SETTINGS, Icons.Rounded.Security, listOf("security", "lock screen", "fingerprint", "face unlock", "pin")),
        SettingPage("Privacy", Settings.ACTION_PRIVACY_SETTINGS, Icons.Rounded.PrivacyTip, listOf("privacy", "permissions")),
        SettingPage("Accounts", Settings.ACTION_SYNC_SETTINGS, Icons.Rounded.AccountCircle, listOf("accounts", "sync", "google account")),
        SettingPage("Accessibility", Settings.ACTION_ACCESSIBILITY_SETTINGS, Icons.Rounded.Accessibility, listOf("accessibility", "talkback")),
        SettingPage("Date & time", Settings.ACTION_DATE_SETTINGS, Icons.Rounded.Schedule, listOf("date", "time", "time zone", "clock")),
        SettingPage("Languages & input", Settings.ACTION_LOCALE_SETTINGS, Icons.Rounded.Language, listOf("language", "locale")),
        SettingPage("Keyboard", Settings.ACTION_INPUT_METHOD_SETTINGS, Icons.Rounded.Keyboard, listOf("keyboard", "input", "gboard")),
        SettingPage("Developer options", Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, Icons.Rounded.DeveloperMode, listOf("developer", "usb debugging", "adb")),
        SettingPage("About phone", Settings.ACTION_DEVICE_INFO_SETTINGS, Icons.Rounded.Info, listOf("about", "build number", "android version", "model")),
        SettingPage("System update", "android.settings.SYSTEM_UPDATE_SETTINGS", Icons.Rounded.SystemUpdate, listOf("update", "ota")),
        SettingPage("Printing", Settings.ACTION_PRINT_SETTINGS, Icons.Rounded.Print, listOf("print", "printer")),
    )
}
