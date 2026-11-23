package org.frost.launcher.settings

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.frost.launcher.Services
import org.frost.launcher.home.Profiles
import org.frost.launcher.system.LockService
import org.frost.launcher.ui.*
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

private class Place(val name: String, val area: String, val lat: Double, val lon: Double)

/** Open-Meteo's geocoder (free, no account): only the typed place name is sent. */
private fun findPlaces(q: String): List<Place> = runCatching {
    val c = URL("https://geocoding-api.open-meteo.com/v1/search?count=6&language=en&name=" + URLEncoder.encode(q, "UTF-8"))
        .openConnection() as HttpURLConnection
    c.connectTimeout = 8000; c.readTimeout = 8000
    try {
        val a = JSONObject(c.inputStream.bufferedReader().readText()).optJSONArray("results") ?: return@runCatching emptyList()
        (0 until a.length()).map { a.getJSONObject(it) }.map {
            Place(it.getString("name"), listOf(it.optString("admin1"), it.optString("country")).filter { s -> s.isNotEmpty() }.joinToString(", "),
                it.getDouble("latitude"), it.getDouble("longitude"))
        }
    } finally { c.disconnect() }
}.getOrDefault(emptyList())

private fun isDefaultHome(ctx: Context): Boolean =
    ctx.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
        ?.activityInfo?.packageName == ctx.packageName

/** Frost settings: home app, gestures and permissions, clock, weather place, Spotlight. */
@Composable
fun SettingsPage(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = Services.prefs
    val v = Services.permissionsVersion          // re-read the statuses after returning from Android's settings
    val home = remember(v) { isDefaultHome(ctx) }
    val onDemand = remember(v) { LockService.onDemand(ctx) }
    val lock = remember(v) { onDemand || LockService.isEnabled(ctx) }
    val overlays = remember(v) { org.frost.launcher.system.Notes.allowed(ctx) }
    val notif = remember(v) { NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName) }
    fun open(action: String) = runCatching { ctx.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).pressable(onClick = onClose)) {
        GlassCard(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(12.dp).pressable { },
            contentPadding = PaddingValues(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
            solid = true,
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FText("Frost settings", Modifier.weight(1f), size = 22.sp)
                    Box(Modifier.size(40.dp).pressable(onClick = onClose), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Close, null, Modifier.size(22.dp), tint = Frost.muted)
                    }
                }
                Column(Modifier.verticalScroll(rememberScrollState()).padding(end = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Section("Home")
                    Status("Default home app", if (home) "Frost is your home app" else "Another launcher is the home app", home,
                        if (home) "Change" else "Set Frost") { open(Settings.ACTION_HOME_SETTINGS) }
                    Status("Double-tap to lock, Lock tile",
                        when {
                            onDemand -> "On, without staying in Accessibility (UPI apps keep working)"
                            lock -> "On, but always on in Accessibility: UPI apps will refuse to pay"
                            else -> "Run once from a computer: adb shell pm grant ${ctx.packageName} android.permission.WRITE_SECURE_SETTINGS"
                        }, onDemand, "Open") { LockService.openSettings(ctx) }
                    Status("Frost Notes over other apps", if (overlays) "Display over other apps is on" else "Needs “Display over other apps”",
                        overlays, if (overlays) "Open" else "Turn on") { org.frost.launcher.system.Notes.askPermission(ctx) }
                    Status("Music card and notification dots", if (notif) "Notification access is on" else "Needs notification access", notif,
                        if (notif) "Open" else "Turn on") { open(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) }

                    val usage = remember(v) { org.frost.launcher.data.PhoneScreenTime.hasAccess(ctx) }
                    Status("Screen time on this phone", if (usage) "Usage access is on" else "Needs Usage access", usage,
                        if (usage) "Open" else "Turn on") { open(Settings.ACTION_USAGE_ACCESS_SETTINGS) }

                    Section("Laptop link")
                    val link = Services.link
                    Status("frost-link on the laptop", if (link.online) "Connected over Tailscale" else ("Not reached" + if (link.lastError.isNotEmpty()) ": ${link.lastError}" else ""),
                        link.online, "Sync now") { link.kick() }
                    Field("Laptop address (Tailscale)", prefs.linkHost) { prefs.linkHost = it.trim(); link.kick() }

                    Section("Fortis Observe")
                    FText("Today's portfolio traffic as a card on the Frost widgets page. The token is the dashboard's WIDGET_TOKEN; it only reads counts and page paths.",
                        size = 13.sp, color = Frost.muted, maxLines = 4)
                    Field("Dashboard address", prefs.observeUrl) { prefs.observeUrl = it.trim().trimEnd('/') }
                    Field("Widget token", prefs.observeToken) { prefs.observeToken = it.trim(); prefs.observeCache = "" }

                    Section("Frost Notes and tiles")
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FText("Notes strip", Modifier.width(90.dp), size = 14.sp, color = Frost.muted)
                        Chip("Show", prefs.notesStrip) { prefs.notesStrip = true; org.frost.launcher.system.Notes.refreshStrip() }
                        Chip("Hide", !prefs.notesStrip) { prefs.notesStrip = false; org.frost.launcher.system.Notes.refreshStrip() }
                    }
                    FText("Add to the phone's quick settings panel:", size = 13.sp, color = Frost.muted)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(Triple("Notes", org.frost.launcher.tiles.NotesTile::class.java, org.frost.launcher.R.drawable.ic_tile_notes),
                               Triple("Spotlight", org.frost.launcher.tiles.SpotlightTile::class.java, org.frost.launcher.R.drawable.ic_tile_search),
                               Triple("Lock", org.frost.launcher.tiles.LockTile::class.java, org.frost.launcher.R.drawable.ic_tile_lock)).forEach { (label, cls, icon) ->
                            Chip("+ $label", false) {
                                runCatching {
                                    ctx.getSystemService(android.app.StatusBarManager::class.java).requestAddTileService(
                                        android.content.ComponentName(ctx, cls), if (label == "Notes") "Frost Notes" else label,
                                        android.graphics.drawable.Icon.createWithResource(ctx, icon), ctx.mainExecutor) { }
                                }
                            }
                        }
                    }

                    Section("Wallpaper")
                    ParallaxButton()

                    Section("Clock")
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FText("Format", Modifier.width(90.dp), size = 14.sp, color = Frost.muted)
                        Chip("24-hour", prefs.use24h) { prefs.use24h = true }
                        Chip("12-hour", !prefs.use24h) { prefs.use24h = false }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FText("Profile", Modifier.width(90.dp), size = 14.sp, color = Frost.muted)
                        Profiles.keys.forEach { p -> Chip(p, prefs.profile == p) { prefs.profile = p } }
                    }

                    Section("Icons")
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FText("Style", Modifier.width(90.dp), size = 14.sp, color = Frost.muted)
                        Chip("Frost glass", prefs.iconStyle == "frost") { Services.apps.setIconStyle("frost") }
                        Chip("Original", prefs.iconStyle != "frost") { Services.apps.setIconStyle("original") }
                    }

                    Section("Weather")
                    WeatherPlace()

                    Section("Spotlight")
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FText("After opening", Modifier.width(90.dp), size = 14.sp, color = Frost.muted)
                        Chip("Close", !prefs.pinned) { prefs.pinned = false }
                        Chip("Stay open", prefs.pinned) { prefs.pinned = true }
                    }
                    Field("GitHub user (gh:)", prefs.githubUser) { prefs.githubUser = it.trim() }

                    Section("About")
                    val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "" }
                    FText("Frost Mobile $version · dark only", size = 13.sp, color = Frost.muted)
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

/** Pick your wallpaper picture; Frost sets a slightly wider copy so it can slide (parallax). */
@Composable
private fun ParallaxButton() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        status = "Making it…"
        scope.launch {
            status = runCatching {
                withContext(Dispatchers.IO) {
                    val bmp = org.frost.launcher.desk.ParallaxWallpaper.widen(ctx, uri)
                    org.frost.launcher.desk.ParallaxWallpaper.apply(ctx, bmp)
                }
                "Done. Swipe between pages to see it move."
            }.getOrElse { "Could not set it: ${it.message}" }
        }
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            FText("Parallax", size = 15.sp)
            FText(status.ifEmpty { "Pick your wallpaper picture; Frost sets a 25% wider copy on the home screen" },
                size = 12.sp, color = Frost.muted, maxLines = 3)
        }
        Chip("Pick picture", false) {
            pick.launch(androidx.activity.result.PickVisualMediaRequest(
                androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
    }
}

@Composable
private fun Section(name: String) = Caption(name, Modifier.padding(top = 18.dp, bottom = 4.dp), color = Frost.accent)

@Composable
private fun Status(title: String, sub: String, ok: Boolean, action: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(if (ok) Frost.text else Frost.accent))
        Column(Modifier.weight(1f)) {
            FText(title, size = 15.sp, maxLines = 2)
            FText(sub, size = 12.sp, color = if (ok) Frost.muted else Frost.accent, maxLines = 2)
        }
        Chip(action, !ok, onClick = onClick)
    }
}

@Composable
private fun Field(label: String, value: String, onDone: (String) -> Unit) {
    var text by remember(value) { mutableStateOf(value) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FText(label, size = 13.sp, color = Frost.muted)
        TextBox(text, { text = it }, onDone = { onDone(text) }, Modifier.fillMaxWidth())
    }
    DisposableEffect(Unit) { onDispose { if (text != value) onDone(text) } }
}

@Composable
private fun TextBox(value: String, onChange: (String) -> Unit, onDone: () -> Unit, modifier: Modifier, placeholder: String = "") {
    val shape = RoundedCornerShape(11.dp)
    Box(modifier.height(44.dp).clip(shape).background(Frost.well).border(1.dp, Frost.border, shape).padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart) {
        if (value.isEmpty()) FText(placeholder, size = 15.sp, color = Color.White.copy(alpha = 0.38f))
        BasicTextField(value, onChange, Modifier.fillMaxWidth(), singleLine = true,
            textStyle = TextStyle(color = Frost.text, fontSize = 15.sp, fontFamily = FrostSans),
            cursorBrush = SolidColor(Frost.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }))
    }
}

/** Current place, and a search to change it. */
@Composable
private fun WeatherPlace() {
    val prefs = Services.prefs
    val scope = rememberCoroutineScope()
    var q by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<List<Place>?>(null) }
    FText("${prefs.city}  ·  %.3f, %.3f".format(prefs.latitude.toDoubleOrNull() ?: 0.0, prefs.longitude.toDoubleOrNull() ?: 0.0),
        size = 14.sp)
    TextBox(q, { q = it }, onDone = {
        val t = q.trim()
        if (t.length >= 2) scope.launch { found = withContext(Dispatchers.IO) { findPlaces(t) } }
    }, Modifier.fillMaxWidth().padding(top = 6.dp), placeholder = "Search a city, then press Done")
    found?.let { list ->
        if (list.isEmpty()) FText("No places found", size = 13.sp, color = Frost.muted)
        list.forEach { p ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).pressable {
                prefs.city = p.name; prefs.latitude = p.lat.toString(); prefs.longitude = p.lon.toString()
                prefs.weatherCache = ""; found = null; q = ""
            }.padding(vertical = 8.dp, horizontal = 4.dp)) {
                FText(p.name, size = 15.sp)
                FText("  " + p.area, Modifier.weight(1f), size = 12.sp, color = Frost.muted)
            }
        }
    }
}
