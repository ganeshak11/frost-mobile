package org.frost.launcher.desk

import android.appwidget.AppWidgetProviderInfo
import android.os.Bundle
import android.util.SizeF
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.frost.launcher.ui.*

/** One placed widget, sized to its cells. Long-press it to edit. */
@Composable
fun WidgetCell(w: PlacedWidget, cell: Dp, gap: Dp, onEdit: (PlacedWidget) -> Unit) {
    val ctx = LocalContext.current
    val width = cell * w.spanX + gap * (w.spanX - 1)
    val height = cell * w.spanY + gap * (w.spanY - 1)
    val edit by rememberUpdatedState(onEdit)
    Box(Modifier.size(width, height)) {
        AndroidView(
            factory = { Widgets.view(ctx, w.id) ?: android.view.View(ctx) },
            modifier = Modifier.fillMaxSize(),
            update = { v ->
                if (v is LongPressHostView) {
                    v.onLongPress = { edit(w) }
                    v.updateAppWidgetSize(Bundle(), listOf(SizeF(width.value, height.value)))
                }
            },
        )
    }
}

private class Provider(val info: AppWidgetProviderInfo, val app: String, val label: String, val preview: ImageBitmap?, val spans: Pair<Int, Int>)

/** Every widget the installed apps offer, grouped by app, with a preview. */
@Composable
fun WidgetPicker(onPick: (AppWidgetProviderInfo) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val providers by produceState<List<Provider>?>(null) {
        value = withContext(Dispatchers.IO) {
            val pm = ctx.packageManager
            val dpi = ctx.resources.displayMetrics.densityDpi
            Widgets.manager.installedProviders.mapNotNull { info ->
                runCatching {
                    val app = pm.getApplicationLabel(pm.getApplicationInfo(info.provider.packageName, 0)).toString()
                    val img = (info.loadPreviewImage(ctx, dpi) ?: info.loadIcon(ctx, dpi))?.let { d ->
                        val w = d.intrinsicWidth.coerceIn(1, 480); val h = d.intrinsicHeight.coerceIn(1, 480)
                        d.toBitmap(w, h).asImageBitmap()
                    }
                    Provider(info, app, info.loadLabel(pm), img, Widgets.spansFor(info, ctx))
                }.getOrNull()
            }.sortedWith(compareBy({ it.app.lowercase() }, { it.label.lowercase() }))
        }
    }
    Sheet(title = "Widgets", onClose = onClose) {
        val list = providers
        if (list == null) FText("Loading…", Modifier.padding(16.dp), color = Frost.muted)
        else LazyColumn(Modifier.fillMaxWidth()) {
            var lastApp = ""
            items(list, key = { it.info.provider.flattenToShortString() }) { p ->
                Column {
                    if (p.app != lastApp) Caption(p.app, Modifier.padding(start = 8.dp, top = 14.dp, bottom = 6.dp))
                    lastApp = p.app
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pressable { onPick(p.info) }.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(Modifier.size(width = 96.dp, height = 64.dp).clip(RoundedCornerShape(10.dp)).background(Frost.faint),
                            contentAlignment = Alignment.Center) {
                            p.preview?.let { Image(it, null, Modifier.fillMaxSize().padding(4.dp), contentScale = ContentScale.Fit) }
                        }
                        Column(Modifier.weight(1f)) {
                            FText(p.label, size = 15.sp, maxLines = 2)
                            FText("${p.spans.first} × ${p.spans.second}", size = 11.sp, color = Frost.muted, mono = true)
                        }
                    }
                }
            }
        }
    }
}

/** Long-press menu of a placed widget: size, order, remove. */
@Composable
fun WidgetEditor(w: PlacedWidget, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val label = remember(w.id) { Widgets.manager.getAppWidgetInfo(w.id)?.loadLabel(ctx.packageManager) ?: "Widget" }
    val cur = Widgets.placed.firstOrNull { it.id == w.id } ?: w
    Sheet(title = label, onClose = onClose) {
        Column(Modifier.padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Stepper("Width", cur.spanX) { Widgets.resize(w.id, it, cur.spanY) }
            Stepper("Height", cur.spanY) { Widgets.resize(w.id, cur.spanX, it) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SheetButton("Move up", Icons.Rounded.ArrowUpward) { Widgets.move(w.id, -1) }
                SheetButton("Move down", Icons.Rounded.ArrowDownward) { Widgets.move(w.id, 1) }
            }
            SheetButton("Remove", Icons.Rounded.Delete, danger = true) { Widgets.remove(w.id); onClose() }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun Stepper(name: String, value: Int, set: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        FText(name, Modifier.width(72.dp), size = 14.sp, color = Frost.muted)
        (1..4).forEach { n -> Box(Modifier.padding(end = 6.dp)) { Chip("$n", value == n) { set(n) } } }
    }
}

/** A glass bottom sheet with a title and a close button. */
@Composable
fun Sheet(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.45f)).pressable(onClick = onClose)) {
        GlassCard(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = 640.dp)
                .navigationBarsPadding().padding(10.dp).pressable { },
            contentPadding = PaddingValues(12.dp),
            solid = true,
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FText(title, Modifier.weight(1f).padding(start = 8.dp), size = 20.sp)
                    Box(Modifier.size(40.dp).pressable(onClick = onClose), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Close, null, Modifier.size(22.dp), tint = Frost.muted)
                    }
                }
                Spacer(Modifier.height(6.dp))
                content()
            }
        }
    }
}

@Composable
fun SheetButton(label: String, icon: ImageVector, danger: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.clip(shape).background(if (danger) Frost.accentSoft else Frost.faint).pressable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = if (danger) Frost.accent else Frost.text)
        FText(label, size = 15.sp, color = if (danger) Frost.accent else Frost.text)
    }
}

/** The home screen's long-press menu. */
@Composable
fun HomeMenu(onWidgets: () -> Unit, onApps: () -> Unit, onWallpaper: () -> Unit, onSettings: () -> Unit, onNotes: () -> Unit, onClose: () -> Unit) {
    Sheet(title = "Home", onClose = onClose) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MenuRow("Widgets", "Add a widget to the home page", Icons.Rounded.Widgets, onWidgets)
            MenuRow("Apps", "Put apps on the home page", Icons.Rounded.Apps, onApps)
            MenuRow("Frost Notes", "Also from the strip at the top-right edge, in any app", Icons.Rounded.EditNote, onNotes)
            MenuRow("Wallpaper", "Change the wallpaper", Icons.Rounded.Wallpaper, onWallpaper)
            MenuRow("Frost settings", "Clock, weather, gestures, permissions", Icons.Rounded.Settings, onSettings)
        }
    }
}

@Composable
fun MenuRow(title: String, sub: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Frost.faint).pressable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, null, Modifier.size(24.dp), tint = Frost.accent)
        Column {
            FText(title, size = 16.sp)
            FText(sub, size = 12.sp, color = Frost.muted)
        }
    }
}

/** Tick apps to put them on the home page (or untick to take them off). */
@Composable
fun AppPicker(onClose: () -> Unit) {
    val apps = org.frost.launcher.Services.apps.apps
    Sheet(title = "Apps on the home page", onClose = onClose) {
        LazyColumn(Modifier.fillMaxWidth()) {
            items(apps, key = { it.key }) { app ->
                val on = Pins.onHome(app)
                val cached = org.frost.launcher.Services.apps.cachedIcon(app)
                val icon = cached ?: produceState<ImageBitmap?>(null, app.key) { value = org.frost.launcher.Services.apps.icon(app) }.value
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .pressable { if (on) Pins.removeHome(app) else Pins.addHome(app) }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(Modifier.size(40.dp)) { icon?.let { Image(it, null, Modifier.fillMaxSize()) } }
                    FText(app.label, Modifier.weight(1f), size = 16.sp)
                    Icon(if (on) Icons.Rounded.CheckCircle else Icons.Rounded.AddCircleOutline, null,
                        Modifier.size(24.dp), tint = if (on) Frost.accent else Frost.muted)
                }
            }
        }
    }
}
