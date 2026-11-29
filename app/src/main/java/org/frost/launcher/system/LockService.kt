package org.frost.launcher.system

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast

/**
 * Frost's accessibility service, used only for global actions (lock the screen, screenshot).
 * It reads no events and no window content.
 *
 * It is on only for the moment it is needed. Banking and UPI apps refuse to work while any
 * accessibility service is enabled, so with WRITE_SECURE_SETTINGS (granted once over adb)
 * Frost turns the service on, performs the action and turns it straight off again.
 */
class LockService : AccessibilityService() {
    override fun onServiceConnected() {
        instance = this
        val todo = pending.toList(); pending.clear()
        todo.forEach { performGlobalAction(it) }
        scheduleOff(this)                 // also switches it off if it was turned on by hand
    }
    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        scheduleOff(this)                 // unbound but maybe still listed as enabled
        return super.onUnbind(intent)
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    companion object {
        @SuppressLint("StaticFieldLeak")
        private var instance: LockService? = null
        private val pending = mutableListOf<Int>()
        private val main = Handler(Looper.getMainLooper())
        private lateinit var app: Context
        // Works off the app context, not the bound service: if the system unbinds the service
        // before this runs (some ROMs do around screen lock), it must still be switched off.
        private val off = Runnable { if (::app.isInitialized) setEnabled(app, false) }
        private var giveUp: Runnable? = null

        /** The lock screen is up (or the phone is locked behind it). */
        fun isLocked(ctx: Context): Boolean =
            ctx.getSystemService(KeyguardManager::class.java).isKeyguardLocked

        /** Frost may switch its own service on and off (adb: pm grant … WRITE_SECURE_SETTINGS). */
        fun onDemand(ctx: Context): Boolean =
            ctx.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

        fun isEnabled(ctx: Context): Boolean = enabledList(ctx).any { it.equals(me(ctx), ignoreCase = true) }

        private fun me(ctx: Context) = ComponentName(ctx, LockService::class.java).flattenToString()

        private fun enabledList(ctx: Context): List<String> =
            (Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "")
                .split(':').filter { it.isNotBlank() }

        private fun setEnabled(ctx: Context, on: Boolean) = runCatching {
            val cr = ctx.contentResolver
            val others = enabledList(ctx).filterNot { it.equals(me(ctx), ignoreCase = true) }
            val list = if (on) others + me(ctx) else others
            Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, list.joinToString(":"))
            Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, if (list.isEmpty()) 0 else 1)
        }

        private fun scheduleOff(ctx: Context) {
            if (!onDemand(ctx)) return
            app = ctx.applicationContext
            main.removeCallbacks(off)
            main.postDelayed(off, 1500)
        }

        /**
         * Safety net, run whenever Frost comes to the front: if the service is still listed as
         * enabled and no action is waiting for it, switch it off. A standing accessibility
         * service is what makes UPI and banking apps refuse to pay.
         */
        fun ensureOff(ctx: Context) {
            if (!onDemand(ctx) || pending.isNotEmpty() || !isEnabled(ctx)) return
            app = ctx.applicationContext
            main.removeCallbacks(off)
            setEnabled(app, false)
        }

        /** Run a global action, switching the service on for it if needed. False if it can't. */
        private fun run(ctx: Context, action: Int): Boolean {
            instance?.let { s ->
                val ok = s.performGlobalAction(action)
                scheduleOff(s)
                return ok
            }
            if (!onDemand(ctx)) return false
            val app = ctx.applicationContext
            pending += action
            setEnabled(app, true)
            // if the system never binds it, don't leave it on
            giveUp?.let(main::removeCallbacks)
            giveUp = Runnable { if (instance == null) { pending.clear(); setEnabled(app, false) } }
                .also { main.postDelayed(it, 4000) }
            return true
        }

        /** Lock the screen, or explain how to allow it. */
        fun lock(ctx: Context) {
            if (tryLock(ctx)) return
            Toast.makeText(ctx, "Frost can't lock yet: see Frost settings › Home", Toast.LENGTH_LONG).show()
        }

        fun tryLock(ctx: Context): Boolean = run(ctx, GLOBAL_ACTION_LOCK_SCREEN)

        /** Screenshot through the accessibility service; false if it can't. */
        fun screenshot(ctx: Context): Boolean = run(ctx, GLOBAL_ACTION_TAKE_SCREENSHOT)

        /** Open the notification shade (the status bar's own call; needs no accessibility). */
        fun notifications(ctx: Context) {
            val ok = runCatching {
                val sb = ctx.getSystemService("statusbar")
                Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(sb)
            }.isSuccess
            if (!ok) run(ctx, GLOBAL_ACTION_NOTIFICATIONS)
        }

        /** Fold the notification shade and quick settings away. */
        fun collapsePanels(ctx: Context) {
            runCatching {
                val sb = ctx.getSystemService("statusbar")
                Class.forName("android.app.StatusBarManager").getMethod("collapsePanels").invoke(sb)
            }
        }

        fun openSettings(ctx: Context) {
            ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
