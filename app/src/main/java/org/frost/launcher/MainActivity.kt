package org.frost.launcher

import android.Manifest
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.app.WallpaperManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import org.frost.launcher.apps.AppsPage
import org.frost.launcher.system.LockService
import org.frost.launcher.desk.DeskPage
import org.frost.launcher.desk.HomeMenu
import org.frost.launcher.desk.PlacedWidget
import org.frost.launcher.desk.WidgetEditor
import org.frost.launcher.desk.WidgetPicker
import org.frost.launcher.desk.Widgets
import org.frost.launcher.settings.SettingsPage
import org.frost.launcher.home.HomePage
import org.frost.launcher.spotlight.Spotlight
import org.frost.launcher.ui.FrostTheme

private const val REQ_CONFIGURE = 41

class MainActivity : ComponentActivity() {
    companion object { const val ACTION_SPOTLIGHT = "org.frost.launcher.SPOTLIGHT" }

    private val homePresses = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val spotlightRequests = MutableSharedFlow<Unit>(replay = 1, extraBufferCapacity = 1)

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        Services.permissionsVersion++
    }

    // ---- adding a widget: allocate, ask to bind if needed, run its setup screen, place it
    private var pendingId = -1
    private var pendingInfo: AppWidgetProviderInfo? = null
    private val bind = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK) configureWidget() else cancelWidget()
    }

    private fun addWidget(info: AppWidgetProviderInfo) {
        val id = Widgets.host.allocateAppWidgetId()
        pendingId = id; pendingInfo = info
        if (Widgets.manager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null)) configureWidget()
        else bind.launch(Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile))
    }

    private fun configureWidget() {
        val info = pendingInfo ?: return
        val optional = info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0
        if (info.configure != null && !optional) {
            try { Widgets.host.startAppWidgetConfigureActivityForResult(this, pendingId, 0, REQ_CONFIGURE, null); return }
            catch (e: Exception) { /* no setup screen after all: place it as is */ }
        }
        placeWidget()
    }

    private fun placeWidget() {
        val info = pendingInfo ?: return
        Widgets.add(pendingId, info, this)
        pendingId = -1; pendingInfo = null
    }

    private fun cancelWidget() {
        if (pendingId != -1) Widgets.host.deleteAppWidgetId(pendingId)
        pendingId = -1; pendingInfo = null
    }

    @Deprecated("AppWidgetHost's setup screen still reports back through onActivityResult")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_CONFIGURE) { if (resultCode == RESULT_OK) placeWidget() else cancelWidget() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent { FrostTheme { Root(homePresses, spotlightRequests, ::addWidget) } }
        if (intent?.action == ACTION_SPOTLIGHT) spotlightRequests.tryEmit(Unit)
        // added later: writing the laptop's events into a local calendar (asked once)
        if (Services.prefs.askedPermissions && !Services.prefs.askedWriteCalendar &&
            checkSelfPermission(Manifest.permission.WRITE_CALENDAR) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            Services.prefs.askedWriteCalendar = true
            permissions.launch(arrayOf(Manifest.permission.WRITE_CALENDAR))
        }
        if (!Services.prefs.askedPermissions) {
            Services.prefs.askedPermissions = true
            permissions.launch(arrayOf(
                Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR, Manifest.permission.READ_CONTACTS,
                Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.RECORD_AUDIO,
            ))
        }
    }

    override fun onStart() {
        super.onStart()
        Services.foreground = true
        Services.media.start()
        runCatching { Widgets.host.startListening() }
        Services.permissionsVersion++     // permissions may have changed in Settings meanwhile
        org.frost.launcher.system.Notes.refreshStrip()   // e.g. "Display over other apps" was just allowed
        org.frost.launcher.system.LockService.ensureOff(this) // never leave the lock service on (UPI apps)
        Services.link.kick()
    }

    override fun onStop() {
        Services.foreground = false
        Services.media.stop()
        runCatching { Widgets.host.stopListening() }
        super.onStop()
    }

    /** The home button while Frost is already showing. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ACTION_SPOTLIGHT) spotlightRequests.tryEmit(Unit)
        else if (intent.action == Intent.ACTION_MAIN) homePresses.tryEmit(Unit)
    }
}

private sealed interface Overlay {
    data object Menu : Overlay
    data object Picker : Overlay
    data object Apps : Overlay
    data object Settings : Overlay
    data class Edit(val w: PlacedWidget) : Overlay
}

/**
 * Three pages side by side: Frost's widget column, the desk (the default home)
 * and the app list. Spotlight sits below them: swipe up from the desk, or scroll
 * past the end of the widget column, to open it. The app list keeps its own
 * vertical scrolling, so Spotlight does not open from there. The home menu,
 * widget picker, widget editor and settings open on top.
 */
@Composable
private fun Root(homePresses: SharedFlow<Unit>, spotlightRequests: MutableSharedFlow<Unit>, onAddWidget: (AppWidgetProviderInfo) -> Unit) {
    val ctx = LocalContext.current
    val pager = rememberPagerState { 2 }                       // vertical: home pages, Spotlight
    val sideways = rememberPagerState(initialPage = 1) { 3 }   // horizontal: Frost widgets, desk, app list
    val scope = rememberCoroutineScope()
    val homeScroll = rememberScrollState()
    val deskScroll = rememberScrollState()
    val appList = rememberScrollState()
    var overlay by remember { mutableStateOf<Overlay?>(null) }

    suspend fun goHome() {
        overlay = null
        if (pager.currentPage != 0) pager.animateScrollToPage(0)
        if (sideways.currentPage != 1) sideways.animateScrollToPage(1)
        homeScroll.scrollTo(0); appList.scrollTo(0); deskScroll.scrollTo(0)
    }
    LaunchedEffect(Unit) { homePresses.collect { goHome() } }
    LaunchedEffect(Unit) {
        spotlightRequests.collect {
            overlay = null
            if (sideways.currentPage == 2) sideways.scrollToPage(1)
            pager.animateScrollToPage(1)
            spotlightRequests.resetReplayCache()
        }
    }
    BackHandler(enabled = true) {     // a launcher has nowhere else to go
        if (overlay != null) overlay = null else scope.launch { goHome() }
    }
    val openMenu = { overlay = Overlay.Menu }

    // parallax: the wallpaper slides a little as you move across the three pages
    val view = LocalView.current
    LaunchedEffect(Unit) {
        val wm = WallpaperManager.getInstance(ctx)
        runCatching { wm.setWallpaperOffsetSteps(0.5f, 1f) }
        snapshotFlow { (sideways.currentPage + sideways.currentPageOffsetFraction) / 2f }.collect { x ->
            view.windowToken?.let { t -> runCatching { wm.setWallpaperOffsets(t, x.coerceIn(0f, 1f), 0.5f) } }
        }
    }
    val swipeDown = { LockService.notifications(ctx) }     // the phone's own panel

    Box(Modifier.fillMaxSize()) {
        // the wallpaper dims as Spotlight or the app list comes in
        Box(Modifier.fillMaxSize().graphicsLayer {
            val down = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
            val side = (sideways.currentPage + sideways.currentPageOffsetFraction - 1f).coerceIn(0f, 1f)
            alpha = maxOf(down, side)
        }.background(Color.Black.copy(alpha = 0.5f)))
        VerticalPager(
            pager, Modifier.fillMaxSize(),
            beyondViewportPageCount = 1,
            // a short pull is enough: Spotlight opens past 12 % of the screen (about 110 dp), or on any flick
            flingBehavior = PagerDefaults.flingBehavior(pager, snapPositionalThreshold = 0.12f),
            userScrollEnabled = overlay == null && sideways.currentPage != 2 && sideways.currentPageOffsetFraction == 0f,
        ) { page ->
            if (page == 0) HorizontalPager(
                sideways, Modifier.fillMaxSize(), beyondViewportPageCount = 2,
                userScrollEnabled = overlay == null && pager.currentPage == 0 && pager.currentPageOffsetFraction == 0f,
            ) { side ->
                when (side) {
                    0 -> HomePage(homeScroll, visible = pager.settledPage == 0 && sideways.settledPage == 0, onMenu = openMenu, onSwipeDown = swipeDown)
                    1 -> DeskPage(deskScroll, onMenu = openMenu, onSwipeDown = swipeDown, onEditWidget = { overlay = Overlay.Edit(it) })
                    else -> AppsPage(appList)
                }
            }
            else Spotlight(active = pager.settledPage == 1) { scope.launch { pager.scrollToPage(0) } }
        }

        when (val o = overlay) {
            Overlay.Menu -> HomeMenu(
                onWidgets = { overlay = Overlay.Picker },
                onApps = { overlay = Overlay.Apps },
                onWallpaper = {
                    overlay = null
                    runCatching { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Wallpaper")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                },
                onSettings = { overlay = Overlay.Settings },
                onNotes = {
                    overlay = null
                    org.frost.launcher.system.Notes.open(ctx)   // asks for "Display over other apps" if needed
                },
                onClose = { overlay = null },
            )
            Overlay.Picker -> WidgetPicker(onPick = {
                overlay = null
                scope.launch { if (sideways.currentPage != 1) sideways.animateScrollToPage(1) }
                onAddWidget(it)
            }, onClose = { overlay = null })
            Overlay.Apps -> org.frost.launcher.desk.AppPicker { overlay = null }
            Overlay.Settings -> SettingsPage { overlay = null }
            is Overlay.Edit -> WidgetEditor(o.w) { overlay = null }
            null -> {}
        }
    }
}
