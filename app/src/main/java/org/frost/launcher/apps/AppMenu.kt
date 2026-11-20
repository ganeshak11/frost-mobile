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
import androidx.compose.material.icons.rounded.Delete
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
import org.frost.launcher.ui.FText
import org.frost.launcher.ui.Frost

/**
 * An app's long-press menu: its shortcuts (New chat, Search, …; Android only
 * shares these with the default home app), then App info, Play Store, Uninstall.
 */
@Composable
fun AppMenu(app: AppEntry, expanded: Boolean, onDismiss: () -> Unit) {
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
