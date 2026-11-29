package org.frost.launcher.apps

import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.net.Uri
import android.os.Process
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dock
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Shop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MenuDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.frost.launcher.Services
import org.frost.launcher.data.AppEntry
import org.frost.launcher.desk.Pins
import org.frost.launcher.ui.FText
import org.frost.launcher.ui.Frost

/** Where the app whose menu is open sits: the menu offers moving it there. */
enum class AppPlace { List, Home, Dock }

/**
 * An app's long-press menu: its shortcuts (New chat, Search, …; Android only
 * shares these with the default home app), then placing it on the home screen
 * and in the dock, then App info, Play Store, Uninstall.
 */
@Composable
fun AppMenu(app: AppEntry, expanded: Boolean, place: AppPlace = AppPlace.List, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val la = remember { ctx.getSystemService(LauncherApps::class.java) }
    val shortcuts by produceState<List<Pair<ShortcutInfo, ImageBitmap?>>>(emptyList(), expanded, app.key) {
        if (!expanded) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                if (!la.hasShortcutHostPermission()) return@runCatching emptyList()
                val q = LauncherApps.ShortcutQuery().setPackage(app.packageName).setQueryFlags(
                    LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
                la.getShortcuts(q, app.user).orEmpty().filter { it.isEnabled }.sortedBy { it.rank }.take(5).map { si ->
                    si to runCatching {
                        la.getShortcutIconDrawable(si, ctx.resources.displayMetrics.densityDpi)?.toBitmap(72, 72)?.asImageBitmap()
                    }.getOrNull()
                }
            }.getOrDefault(emptyList())
        }
    }
    DropdownMenu(
        expanded, onDismiss,
        containerColor = Color(0xF0141418),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Frost.border),
    ) {
        val colors = MenuDefaults.itemColors(textColor = Frost.text, leadingIconColor = Frost.muted)
        shortcuts.forEach { (si, icon) ->
            DropdownMenuItem({ FText((si.shortLabel ?: si.longLabel ?: "").toString(), size = 15.sp) }, {
                onDismiss()
                runCatching { la.startShortcut(si, null, null) }
            }, leadingIcon = { icon?.let { Image(it, null, Modifier.size(22.dp)) } }, colors = colors)
        }
        if (shortcuts.isNotEmpty()) HorizontalDivider(color = Frost.faint)
        fun item(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, act: () -> Unit) =
            @Composable { DropdownMenuItem({ FText(label, size = 15.sp) }, { onDismiss(); act() },
                leadingIcon = { Icon(icon, null) }, colors = colors) }
        if (place == AppPlace.Home) {
            item("Move left", Icons.AutoMirrored.Rounded.ArrowBack) { Pins.moveHome(app, -1) }()
            item("Move right", Icons.AutoMirrored.Rounded.ArrowForward) { Pins.moveHome(app, 1) }()
        }
        if (place == AppPlace.Dock) {
            item("Move left", Icons.AutoMirrored.Rounded.ArrowBack) { Pins.moveDock(ctx, app, -1) }()
            item("Move right", Icons.AutoMirrored.Rounded.ArrowForward) { Pins.moveDock(ctx, app, 1) }()
        }
        if (Pins.onHome(app)) item("Remove from home", Icons.Rounded.RemoveCircleOutline) { Pins.removeHome(app) }()
        else item("Add to home", Icons.Rounded.AddToHomeScreen) { Pins.addHome(app) }()
        if (Pins.inDock(ctx, app)) item("Remove from dock", Icons.Rounded.RemoveCircleOutline) { Pins.removeDock(ctx, app) }()
        else if (!Pins.dockFull(ctx)) item("Add to dock", Icons.Rounded.Dock) { Pins.addDock(ctx, app) }()
        HorizontalDivider(color = Frost.faint)
        DropdownMenuItem({ FText("App info", size = 15.sp) }, { onDismiss(); Services.apps.details(app) },
            leadingIcon = { Icon(Icons.Rounded.Info, null) }, colors = colors)
        DropdownMenuItem({ FText("Play Store", size = 15.sp) }, {
            onDismiss()
            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${app.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }, leadingIcon = { Icon(Icons.Rounded.Shop, null) }, colors = colors)
        if (app.user == Process.myUserHandle()) DropdownMenuItem({ FText("Uninstall", size = 15.sp, color = Frost.accent) }, {
            onDismiss()
            runCatching { ctx.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }, leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = Frost.accent) }, colors = colors)
    }
}
