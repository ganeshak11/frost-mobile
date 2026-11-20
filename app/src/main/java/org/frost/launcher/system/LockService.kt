package org.frost.launcher.system

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast

/**
 * Only performs global actions for Frost: lock the screen (double-tap) and open
 * the notification shade (swipe down). It reads no events and no window content.
 */
class LockService : AccessibilityService() {
    private var notes: NotesOverlay? = null

    override fun onServiceConnected() {
        instance = this
        notes = NotesOverlay(this).also { it.showStrip() }
    }
    override fun onUnbind(intent: Intent?): Boolean {
        notes?.destroy(); notes = null
        instance = null
        return super.onUnbind(intent)
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    companion object {
        @SuppressLint("StaticFieldLeak")
        private var instance: LockService? = null

        fun isEnabled(ctx: Context): Boolean {
            val me = ComponentName(ctx, LockService::class.java).flattenToString()
            val on = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            return on.split(':').any { it.equals(me, ignoreCase = true) }
        }

        /** Lock the screen, or explain how to turn it on. */
        fun lock(ctx: Context) {
            if (instance?.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) == true) return
            Toast.makeText(ctx, "Turn on “Frost: lock, notes strip” in Accessibility", Toast.LENGTH_LONG).show()
            openSettings(ctx)
        }

        /** Open the notification shade. */
        fun notifications(ctx: Context) {
            if (instance?.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS) == true) return
            runCatching {   // without the service: the status bar's own call (needs EXPAND_STATUS_BAR)
                val sb = ctx.getSystemService("statusbar")
                Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(sb)
            }
        }

        /** Frost Notes over whatever is on screen; false if the service is off. */
        fun openNotes(): Boolean {
            val n = instance?.notes ?: return false
            n.open(); return true
        }

        /** From a quick settings tile: fold the panel away first, then open the notes. */
        fun openNotesFromPanel(): Boolean {
            val s = instance ?: return false
            s.performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ s.notes?.open() }, 300)
            return true
        }

        /** Show or hide the strip after the setting changes. */
        fun refreshStrip() {
            val n = instance?.notes ?: return
            if (org.frost.launcher.Services.prefs.notesStrip) n.showStrip() else n.hideStrip()
        }

        fun notesOpen(): Boolean = instance?.notes?.isOpen == true
        fun notesStore() = instance?.notes?.store

        fun tryLock(): Boolean = instance?.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) == true

        /** Screenshot through the accessibility service; false if it is off. */
        fun screenshot(): Boolean = instance?.performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT) == true

        fun openSettings(ctx: Context) {
            ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
