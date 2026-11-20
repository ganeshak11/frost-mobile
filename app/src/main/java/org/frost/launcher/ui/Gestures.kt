package org.frost.launcher.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.frost.launcher.system.Badges
import org.frost.launcher.system.LockService
import kotlin.math.abs

/**
 * Home screen gestures on empty space: double-tap locks the screen, a long
 * press opens the home menu, and a swipe down (while the page is at its top)
 * opens the phone's notification panel. Taps on buttons and cards' controls are theirs.
 */
@Composable
fun Modifier.homeGestures(atTop: () -> Boolean, onLongPress: () -> Unit, onSwipeDown: () -> Unit): Modifier {
    val ctx = LocalContext.current
    val top by rememberUpdatedState(atTop)
    val long by rememberUpdatedState(onLongPress)
    val swipe by rememberUpdatedState(onSwipeDown)
    return this
        .pointerInput(Unit) {
            detectTapGestures(onDoubleTap = { LockService.lock(ctx) }, onLongPress = { long() })
        }
        .pointerInput(Unit) {
            // watches without consuming, so Spotlight's swipe up and page swipes still work
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (!top()) return@awaitEachGesture
                // a short pull (36 dp), or a quick flick (16 dp within 120 ms), arms it; it opens when
                // the finger lifts, so the lift never lands as a tap on the panel that just opened
                var armed = false
                while (true) {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    val c = e.changes.firstOrNull { it.id == down.id } ?: break
                    val dy = c.position.y - down.position.y
                    val dx = abs(c.position.x - down.position.x)
                    if (!c.pressed) { if (armed && dy > 0) swipe(); break }
                    val quick = c.uptimeMillis - down.uptimeMillis < 120 && dy > 16.dp.toPx()
                    if ((dy > 36.dp.toPx() || quick) && dx < dy * 0.7f) armed = true
                    if (dy < 8.dp.toPx() && armed) armed = false     // pulled back up: cancel
                }
            }
        }
}

/** A red dot at the top-right corner when the app has notifications. */
fun Modifier.badge(packageName: String): Modifier = drawWithContent {
    drawContent()
    if (packageName in Badges.packages) {
        val r = 5.dp.toPx()
        drawCircle(Frost.glass, r + 1.5.dp.toPx(), Offset(size.width - r, r))
        drawCircle(Frost.accent, r, Offset(size.width - r, r))
    }
}
