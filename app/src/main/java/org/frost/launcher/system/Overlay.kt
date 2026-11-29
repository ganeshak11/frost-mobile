package org.frost.launcher.system

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.os.Bundle
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import org.frost.launcher.Services
import org.frost.launcher.notes.NotesPanel
import org.frost.launcher.notes.NotesStore
import org.frost.launcher.ui.FrostTheme
import kotlin.math.abs

/** Lifecycle for Compose in a window that has no activity. */
private class OverlayOwner : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
    fun start() { saved.performRestore(Bundle()); registry.currentState = Lifecycle.State.RESUMED }
    fun stop() { registry.currentState = Lifecycle.State.DESTROYED }
}

/**
 * Frost Notes over any app. A thin Frost-red strip sits at the top-right edge;
 * tap it or swipe it left to open the notes panel. Both are app overlays
 * ("Display over other apps"); [Notes] owns them.
 */
class NotesOverlay(private val ctx: Context) {
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private val dp = ctx.resources.displayMetrics.density
    private var strip: View? = null
    private var panel: View? = null
    private var owner: OverlayOwner? = null
    val store by lazy { NotesStore(ctx) }

    fun showStrip() {
        if (strip != null || !Services.prefs.notesStrip || LockService.isLocked(ctx)) return
        val v = StripView(ctx) { open() }
        val lp = WindowManager.LayoutParams(
            (22 * dp).toInt(), (84 * dp).toInt(),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.END; y = (96 * dp).toInt() }
        runCatching { wm.addView(v, lp); strip = v }.onFailure { android.util.Log.w("FrostNotes", "could not add the strip", it) }
    }

    fun hideStrip() { strip?.let { runCatching { wm.removeView(it) } }; strip = null }

    val isOpen get() = panel != null

    fun toggle() = if (isOpen) close() else open()

    fun open() {
        if (panel != null) return
        if (LockService.isLocked(ctx)) return          // notes are private: never over the lock screen
        Services.link.kick()                  // fetch the laptop's latest notes as the panel opens
        strip?.visibility = View.GONE
        val o = OverlayOwner()
        val root = BackFrame(ctx) { close() }
        root.addView(ComposeView(ctx).apply { setContent { FrostTheme { org.frost.launcher.ui.FrostTextMenuHost { NotesPanel(store) { close() } } } } })
        root.setViewTreeLifecycleOwner(o)
        root.setViewTreeSavedStateRegistryOwner(o)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply { softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE }
        o.start()
        runCatching { wm.addView(root, lp); panel = root; owner = o }
            .onFailure { android.util.Log.w("FrostNotes", "could not open the notes panel", it); o.stop(); strip?.visibility = View.VISIBLE }
    }

    fun close() {
        val wasOpen = panel != null
        panel?.let { runCatching { wm.removeView(it) } }
        owner?.stop()
        panel = null; owner = null
        strip?.visibility = View.VISIBLE
        if (wasOpen) Services.link.kick()     // send what was just written to the laptop
    }

    fun destroy() { close(); hideStrip() }
}

/** Closes the panel on back. */
@SuppressLint("ViewConstructor")
private class BackFrame(ctx: Context, val onBack: () -> Unit) : FrameLayout(ctx) {
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP) {
                // with the keyboard up, back only hides the keyboard
                val ime = rootWindowInsets?.isVisible(android.view.WindowInsets.Type.ime()) == true
                if (ime) windowInsetsController?.hide(android.view.WindowInsets.Type.ime()) else onBack()
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }
}

/** The thin strip: a short Frost-red line on a dark glass pill, flush with the right edge. */
@SuppressLint("ViewConstructor")
private class StripView(ctx: Context, val onOpen: () -> Unit) : View(ctx) {
    private val dp = ctx.resources.displayMetrics.density
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private val glass = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(150, 18, 18, 22) }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(46, 255, 255, 255); style = Paint.Style.STROKE; strokeWidth = dp }
    private val red = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(0xF2, 0x1D, 0x43) }
    private var downX = 0f
    private var downY = 0f

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val pill = RectF(w - 9 * dp, h * 0.18f, w + 6 * dp, h * 0.82f)
        c.drawRoundRect(pill, 6 * dp, 6 * dp, glass)
        c.drawRoundRect(pill, 6 * dp, 6 * dp, edge)
        c.drawRoundRect(RectF(w - 5.5f * dp, h * 0.28f, w - 2.5f * dp, h * 0.72f), 2 * dp, 2 * dp, red)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY }
            MotionEvent.ACTION_UP -> {
                val dx = e.rawX - downX; val dy = e.rawY - downY
                val tap = abs(dx) < slop && abs(dy) < slop
                if (tap || dx < -16 * dp) { performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); onOpen() }
            }
        }
        return true
    }
}
