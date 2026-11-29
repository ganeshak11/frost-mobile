package org.frost.launcher.desk

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import android.provider.Telephony
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import org.frost.launcher.apps.AppMenu
import org.frost.launcher.apps.AppPlace
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.frost.launcher.Services
import org.frost.launcher.data.AppEntry
import org.frost.launcher.ui.*
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * The default home page on a 4-column grid: a 2×2 clock at the top left, a 1×4
 * search bar under it, your widgets and apps below, and a dock of up to five apps
 * (phone, messages, Chrome and camera until you change it). Double-tap empty space to lock, hold it
 * for the home menu, swipe down for notifications, swipe up for Spotlight.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeskPage(scroll: ScrollState, onMenu: () -> Unit, onSwipeDown: () -> Unit, onEditWidget: (PlacedWidget) -> Unit) {
    val ctx = LocalContext.current
    val apps = Services.apps.apps
    val dock = remember(apps, Services.prefs.dock) { Pins.dock(ctx) }
    val homeApps = remember(apps, Services.prefs.homeApps) { Pins.home() }
    BoxWithConstraints(
        Modifier.fillMaxSize().homeGestures(atTop = { scroll.value == 0 }, onLongPress = onMenu, onSwipeDown = onSwipeDown)
            .statusBarsPadding().navigationBarsPadding().padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        val gap = 12.dp
        val cell = (maxWidth - gap * 3) / 4
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            ClockTile(Modifier.size(cell * 2 + gap))
            Glance(Modifier.fillMaxWidth())
            SearchBar(Modifier.fillMaxWidth().height(56.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap)) {
                Widgets.placed.forEach { w -> key(w.id) { WidgetCell(w, cell, gap, onEditWidget) } }
            }
            if (homeApps.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap)) {
                homeApps.forEach { a -> key(a.key) { HomeIcon(a, cell) } }
            }
        }
        // dock: up to five apps; hold one to remove or move it, add from any app's menu
        if (dock.isNotEmpty()) GlassCard(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), radius = 26.dp,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                dock.forEach { app -> key(app.key) { DockIcon(app) } }
            }
        }
    }
}

@Composable
private fun ClockTile(modifier: Modifier) {
    val now by rememberNow()
    val use24h = Services.prefs.use24h
    GlassCard(modifier, contentPadding = PaddingValues(16.dp)) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            FText(now.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()).uppercase(),
                size = 13.sp, color = Frost.accent, spacing = 2.5.sp)
            Column(Modifier.pressable { Services.prefs.use24h = !use24h }) {
                val h = if (use24h) now.hour else (now.hour % 12).let { if (it == 0) 12 else it }
                FText("%02d".format(h), size = 40.sp, mono = true, weight = FontWeight.Medium, lineHeight = 40.sp)
                Row(verticalAlignment = Alignment.Bottom) {
                    FText("%02d".format(now.minute), Modifier.alignByBaseline(), size = 40.sp, mono = true, weight = FontWeight.Medium, lineHeight = 40.sp)
                    FText(":%02d".format(now.second), Modifier.alignByBaseline().padding(start = 4.dp), size = 15.sp, mono = true, color = Frost.accent)
                    if (!use24h) FText(if (now.hour < 12) "AM" else "PM", Modifier.alignByBaseline().padding(start = 6.dp), size = 13.sp, color = Frost.muted)
                }
            }
            FText(now.format(DateTimeFormatter.ofPattern("d MMMM yyyy")), size = 13.sp, color = Frost.text.copy(alpha = 0.75f))
        }
    }
}

@Composable
private fun SearchBar(modifier: Modifier) {
    val ctx = LocalContext.current
    GlassCard(modifier.pressable { search(ctx) }, radius = 28.dp, contentPadding = PaddingValues(start = 18.dp, end = 6.dp)) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Rounded.Search, null, Modifier.size(22.dp), tint = Frost.text)
            FText("Search Google", Modifier.weight(1f), size = 16.sp, color = Frost.text.copy(alpha = 0.8f))
            Box(Modifier.size(44.dp).pressable { voice(ctx) }, contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Mic, null, Modifier.size(22.dp), tint = Frost.accent)
            }
        }
    }
}

@Composable
private fun DockIcon(app: AppEntry) {
    val cached = Services.apps.cachedIcon(app)
    val icon = cached ?: produceState<ImageBitmap?>(null, app.key, Services.apps.iconVersion) { value = Services.apps.icon(app) }.value
    var menu by remember { mutableStateOf(false) }
    Box(Modifier.size(56.dp).pressable(onLongClick = { menu = true }) { Services.apps.launch(app) }, contentAlignment = Alignment.Center) {
        icon?.let { Image(it, app.label, Modifier.size(52.dp).badge(app.packageName)) }
        AppMenu(app, menu, place = AppPlace.Dock) { menu = false }
    }
}

/** An app placed on the desk page: icon and label in one grid cell. */
@Composable
private fun HomeIcon(app: AppEntry, cell: androidx.compose.ui.unit.Dp) {
    val cached = Services.apps.cachedIcon(app)
    val icon = cached ?: produceState<ImageBitmap?>(null, app.key, Services.apps.iconVersion) { value = Services.apps.icon(app) }.value
    var menu by remember { mutableStateOf(false) }
    Box {
        Column(
            Modifier.width(cell).pressable(onLongClick = { menu = true }) { Services.apps.launch(app) }.padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
                icon?.let { Image(it, app.label, Modifier.size(52.dp).badge(app.packageName)) }
            }
            FText(app.label, size = 12.sp, maxLines = 1, align = androidx.compose.ui.text.style.TextAlign.Center,
                color = Frost.text.copy(alpha = 0.9f))
        }
        AppMenu(app, menu, place = AppPlace.Home) { menu = false }
    }
}

private const val GOOGLE = "com.google.android.googlequicksearchbox"

private fun search(ctx: Context) {
    val tries = listOf(
        Intent(SearchManager.INTENT_ACTION_GLOBAL_SEARCH).setPackage(GOOGLE),
        Intent(Intent.ACTION_WEB_SEARCH),
    )
    tries.firstOrNull { runCatching { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
}

private fun voice(ctx: Context) {
    val tries = listOf(
        Intent("android.speech.action.WEB_SEARCH").setPackage(GOOGLE),
        Intent("android.speech.action.WEB_SEARCH"),
    )
    tries.firstOrNull { runCatching { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
}

/** The phone's own dialer, messages app and camera, plus Chrome (or the default browser). */
internal fun defaultDock(ctx: Context, apps: List<AppEntry>): List<AppEntry?> {
    val pm = ctx.packageManager
    fun byPackage(p: String?) = p?.let { pkg -> apps.firstOrNull { it.packageName == pkg } }
    fun resolved(i: Intent) = runCatching { pm.resolveActivity(i, 0)?.activityInfo?.packageName }.getOrNull()
        ?.takeUnless { it == "android" || it.contains("resolver") }
    // the exact entry that dials: dialer apps often have a Contacts entry in the same package
    val dial = runCatching { pm.resolveActivity(Intent(Intent.ACTION_DIAL), 0)?.activityInfo }.getOrNull()
    val phone = dial?.let { a -> apps.firstOrNull { it.info.componentName.packageName == a.packageName && it.info.componentName.className == a.name } }
        ?: byPackage(resolved(Intent(Intent.ACTION_DIAL)))
    val sms = byPackage(Telephony.Sms.getDefaultSmsPackage(ctx))
        ?: byPackage(resolved(Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:"))))
        ?: listOf("com.google.android.apps.messaging", "com.transsion.smartmessage").firstNotNullOfOrNull(::byPackage)
    val chrome = byPackage("com.android.chrome")
        ?: byPackage(resolved(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://example.com"))))
    val camera = byPackage(resolved(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)))
        ?: listOf("com.transsion.camera", "com.google.android.GoogleCamera").firstNotNullOfOrNull(::byPackage)
    return listOf(phone, sms, chrome, camera)
}
