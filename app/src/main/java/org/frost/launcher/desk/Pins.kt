package org.frost.launcher.desk

import android.content.Context
import org.frost.launcher.Services
import org.frost.launcher.data.AppEntry

/**
 * Apps placed on the desk page and in the dock, saved as AppEntry keys.
 * The dock starts as the default four (phone, messages, browser, camera)
 * and becomes its own list the first time it's edited.
 */
object Pins {
    const val DOCK_MAX = 5

    private fun parse(s: String) = s.split('\n').filter { it.isNotBlank() && it != EMPTY }
    private const val EMPTY = "-"      // an emptied dock, so it doesn't fall back to the defaults
    private val apps get() = Services.apps.apps
    private fun resolve(keys: List<String>) = keys.mapNotNull { k -> apps.firstOrNull { it.key == k } }

    // ---- desk page
    private val homeKeys get() = parse(Services.prefs.homeApps)
    fun home(): List<AppEntry> = resolve(homeKeys)
    fun onHome(app: AppEntry) = app.key in homeKeys
    fun addHome(app: AppEntry) { if (!onHome(app)) Services.prefs.homeApps = (homeKeys + app.key).joinToString("\n") }
    fun removeHome(app: AppEntry) { Services.prefs.homeApps = (homeKeys - app.key).joinToString("\n") }
    fun moveHome(app: AppEntry, by: Int) { Services.prefs.homeApps = moved(homeKeys, app.key, by).joinToString("\n") }

    // ---- dock
    private fun dockKeys(ctx: Context): List<String> =
        Services.prefs.dock.let { if (it.isBlank()) defaultDock(ctx, apps).filterNotNull().map { a -> a.key } else parse(it) }
    fun dock(ctx: Context): List<AppEntry> = resolve(dockKeys(ctx))
    fun inDock(ctx: Context, app: AppEntry) = app.key in dockKeys(ctx)
    fun dockFull(ctx: Context) = dockKeys(ctx).size >= DOCK_MAX
    fun addDock(ctx: Context, app: AppEntry) {
        val k = dockKeys(ctx)
        if (app.key !in k && k.size < DOCK_MAX) Services.prefs.dock = (k + app.key).joinToString("\n")
    }
    fun removeDock(ctx: Context, app: AppEntry) {
        Services.prefs.dock = (dockKeys(ctx) - app.key).joinToString("\n").ifEmpty { EMPTY }
    }
    fun moveDock(ctx: Context, app: AppEntry, by: Int) { Services.prefs.dock = moved(dockKeys(ctx), app.key, by).joinToString("\n") }

    private fun moved(list: List<String>, key: String, by: Int): List<String> {
        val i = list.indexOf(key); val j = i + by
        if (i < 0 || j !in list.indices) return list
        return list.toMutableList().also { val t = it[i]; it[i] = it[j]; it[j] = t }
    }
}
