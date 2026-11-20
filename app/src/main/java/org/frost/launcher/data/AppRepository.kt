package org.frost.launcher.data

import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import org.frost.launcher.Services
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppEntry(val info: LauncherActivityInfo) {
    val label: String = info.label.toString()
    val packageName: String = info.componentName.packageName
    val user: UserHandle = info.user
    val key: String = info.componentName.flattenToShortString() + "#" + user.hashCode()
}

/**
 * Every launchable app (work profile included), kept up to date as apps are
 * installed or removed. Labels load at once; icons load on demand and are cached.
 */
class AppRepository(private val context: Context) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val icons = LruCache<String, ImageBitmap>(600)

    var apps by mutableStateOf<List<AppEntry>>(emptyList())
        private set

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(p: String, u: UserHandle) = reload()
        override fun onPackageAdded(p: String, u: UserHandle) = reload()
        override fun onPackageChanged(p: String, u: UserHandle) = reload()
        override fun onPackagesAvailable(p: Array<out String>, u: UserHandle, r: Boolean) = reload()
        override fun onPackagesUnavailable(p: Array<out String>, u: UserHandle, r: Boolean) = reload()
    }

    init {
        launcherApps.registerCallback(callback, Handler(Looper.getMainLooper()))
        reload()
    }

    fun reload() {
        scope.launch {
            apps = withContext(Dispatchers.IO) {
                launcherApps.profiles.flatMap { launcherApps.getActivityList(null, it) }
                    .map(::AppEntry)
                    .filter { it.packageName != context.packageName }
                    .sortedBy { it.label.lowercase() }
            }
            icons.evictAll()
            preload()
        }
    }

    /** Load every icon once in the background, so lists never wait for one. */
    private var preloading: kotlinx.coroutines.Job? = null
    private fun preload() {
        preloading?.cancel()
        val list = apps
        preloading = scope.launch(Dispatchers.IO) { list.forEach { runCatching { icon(it) } } }
    }

    /** Bumped when the icon style changes, so every icon on screen is redrawn. */
    var iconVersion by mutableIntStateOf(0)
        private set

    /** Switch between Frost's red glass icons and the apps' own icons. */
    fun setIconStyle(style: String) {
        Services.prefs.iconStyle = style
        icons.evictAll()
        iconVersion++
        preload()
    }

    fun cachedIcon(app: AppEntry): ImageBitmap? { iconVersion; return icons.get(app.key) }

    suspend fun icon(app: AppEntry): ImageBitmap = icons.get(app.key) ?: withContext(Dispatchers.IO) {
        val density = context.resources.displayMetrics.densityDpi
        val bmp = if (Services.prefs.iconStyle == "frost") FrostIcons.render(app.info.getIcon(density), 144)
                  else app.info.getBadgedIcon(density).toBitmap(144, 144)
        bmp.asImageBitmap().also { icons.put(app.key, it) }
    }

    fun launch(app: AppEntry) = launcherApps.startMainActivity(app.info.componentName, app.user, null, null)

    fun details(app: AppEntry) = launcherApps.startAppDetailsActivity(app.info.componentName, app.user, null, null)
}
