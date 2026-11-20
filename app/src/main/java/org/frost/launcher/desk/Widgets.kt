package org.frost.launcher.desk

import android.annotation.SuppressLint
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewGroup
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.frost.launcher.Services
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.ceil
import kotlin.math.hypot

/** A widget on the desk page: its id and its size in grid cells (4 columns). */
data class PlacedWidget(val id: Int, val spanX: Int, val spanY: Int)

/** Hosts real Android widgets (Google, Calendar, Spotify, …) on the desk page. */
object Widgets {
    private const val HOST_ID = 0xF057
    lateinit var manager: AppWidgetManager; private set
    lateinit var host: FrostWidgetHost; private set

    var placed by mutableStateOf<List<PlacedWidget>>(emptyList())
        private set

    /** Views are kept so a widget is not rebuilt each time its page is composed. */
    private val views = mutableMapOf<Int, LongPressHostView>()

    fun init(ctx: Context) {
        manager = AppWidgetManager.getInstance(ctx)
        host = FrostWidgetHost(ctx.applicationContext, HOST_ID)
        placed = runCatching {
            val a = JSONArray(Services.prefs.widgets)
            (0 until a.length()).map { a.getJSONObject(it) }.map { PlacedWidget(it.getInt("id"), it.getInt("x"), it.getInt("y")) }
        }.getOrDefault(emptyList()).filter { manager.getAppWidgetInfo(it.id) != null }
    }

    private fun save() {
        Services.prefs.widgets = JSONArray(placed.map { JSONObject().put("id", it.id).put("x", it.spanX).put("y", it.spanY) }).toString()
    }

    /** Starting size from the widget's own minimum size; cells are about 80 dp. */
    fun spansFor(info: AppWidgetProviderInfo, ctx: Context): Pair<Int, Int> {
        val d = ctx.resources.displayMetrics.density
        fun cells(px: Int) = ceil((px / d + 12) / 92f).toInt().coerceIn(1, 4)
        val x = if (info.targetCellWidth > 0) info.targetCellWidth else cells(info.minWidth)
        val y = if (info.targetCellHeight > 0) info.targetCellHeight else cells(info.minHeight)
        return x.coerceIn(1, 4) to y.coerceIn(1, 4)
    }

    fun add(id: Int, info: AppWidgetProviderInfo, ctx: Context) {
        val (x, y) = spansFor(info, ctx)
        placed = placed + PlacedWidget(id, x, y)
        save()
    }

    fun remove(id: Int) {
        host.deleteAppWidgetId(id)
        views.remove(id)
        placed = placed.filterNot { it.id == id }
        save()
    }

    fun resize(id: Int, spanX: Int, spanY: Int) {
        placed = placed.map { if (it.id == id) it.copy(spanX = spanX.coerceIn(1, 4), spanY = spanY.coerceIn(1, 4)) else it }
        save()
    }

    fun move(id: Int, by: Int) {
        val i = placed.indexOfFirst { it.id == id }
        val j = i + by
        if (i < 0 || j !in placed.indices) return
        placed = placed.toMutableList().also { val t = it[i]; it[i] = it[j]; it[j] = t }
        save()
    }

    fun view(ctx: Context, id: Int): LongPressHostView? {
        val info = manager.getAppWidgetInfo(id) ?: return null
        val v = views.getOrPut(id) { host.createView(ctx.applicationContext, id, info) as LongPressHostView }
        (v.parent as? ViewGroup)?.removeView(v)
        return v
    }
}

class FrostWidgetHost(ctx: Context, id: Int) : AppWidgetHost(ctx, id) {
    override fun onCreateView(context: Context, appWidgetId: Int, appWidget: AppWidgetProviderInfo?): AppWidgetHostView =
        LongPressHostView(context)
}

/**
 * A widget view that notices a long press anywhere on it (even over the
 * widget's own buttons) and then takes the touch away from the widget.
 */
@SuppressLint("ViewConstructor")
class LongPressHostView(ctx: Context) : AppWidgetHostView(ctx) {
    var onLongPress: (() -> Unit)? = null
    private val handler = Handler(Looper.getMainLooper())
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var fired = false
    private val longPress = Runnable {
        fired = true
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        onLongPress?.invoke()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                fired = false; downX = ev.x; downY = ev.y
                handler.postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> if (hypot(ev.x - downX, ev.y - downY) > slop) handler.removeCallbacks(longPress)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> handler.removeCallbacks(longPress)
        }
        return fired
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) handler.removeCallbacks(longPress)
        return fired || super.onTouchEvent(ev)
    }
}
