package org.frost.launcher.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay
import org.frost.launcher.Services
import java.time.LocalDateTime

/**
 * The current time, updated on each whole period (a second by default), but only
 * while Frost is on screen: in the background nothing wakes up to redraw a clock.
 */
@Composable
fun rememberNow(periodMs: Long = 1000L): State<LocalDateTime> =
    produceState(LocalDateTime.now(), Services.foreground) {
        value = LocalDateTime.now()
        if (!Services.foreground) return@produceState
        while (true) {
            delay(periodMs - System.currentTimeMillis() % periodMs)
            value = LocalDateTime.now()
        }
    }
