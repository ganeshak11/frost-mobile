package org.frost.launcher.system

import android.annotation.SuppressLint
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import org.frost.launcher.Services

/**
 * Frost Notes over any app: the strip and the panel, drawn as ordinary app overlays
 * ("Display over other apps") from Frost's own process, so no accessibility service
 * has to stay on. Notes never show on the lock screen.
 */
@SuppressLint("StaticFieldLeak")
object Notes {
    private lateinit var app: Application
    private var overlay: NotesOverlay? = null

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_OFF -> { overlay?.close(); overlay?.hideStrip() }
                Intent.ACTION_USER_PRESENT -> refreshStrip()
                Intent.ACTION_SCREEN_ON -> if (!LockService.isLocked(c)) refreshStrip()
            }
        }
    }

    fun init(a: Application) {
        app = a
        overlay = NotesOverlay(a)
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= 33) a.registerReceiver(screen, filter, Context.RECEIVER_NOT_EXPORTED)
        else a.registerReceiver(screen, filter)
        refreshStrip()
    }

    fun allowed(ctx: Context = app): Boolean = Settings.canDrawOverlays(ctx)

    fun askPermission(ctx: Context) {
        runCatching {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Open the notes panel; false (and asks for the permission) if Frost may not draw over apps. */
    fun open(ctx: Context): Boolean {
        if (!allowed(ctx)) { askPermission(ctx); return false }
        overlay?.open(); return true
    }

    /** From a quick settings tile: fold the panel away first, then open the notes. */
    fun openFromPanel(ctx: Context): Boolean {
        if (!allowed(ctx)) return false
        if (LockService.isLocked(ctx)) return true      // never over the lock screen (the tile asks to unlock first)
        LockService.collapsePanels(ctx)
        Handler(Looper.getMainLooper()).postDelayed({ overlay?.open() }, 300)
        return true
    }

    /** Show or hide the strip after the setting or the permission changes. */
    fun refreshStrip() {
        val o = overlay ?: return
        if (Services.prefs.notesStrip && allowed() && !LockService.isLocked(app)) o.showStrip() else o.hideStrip()
    }

    fun isOpen(): Boolean = overlay?.isOpen == true
    fun store() = overlay?.store
}
