package org.frost.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuItem
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuSession
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/**
 * Cut / Copy / Paste / Select all for text fields in windows that have no activity
 * (the Frost Notes overlay). Android's own floating bar is an ActionMode, and an
 * overlay window can't start one, so the bar never appeared. This draws Frost's own.
 */
private class FrostTextMenu : TextContextMenuProvider {
    var shown by mutableStateOf<TextContextMenuDataProvider?>(null)
    private var waiting: CancellableContinuation<Unit>? = null

    val session = object : TextContextMenuSession {
        override fun close() { waiting?.let { if (it.isActive) it.resume(Unit) } }
    }

    override suspend fun showTextContextMenu(dataProvider: TextContextMenuDataProvider) {
        try {
            suspendCancellableCoroutine { c -> waiting = c; shown = dataProvider }
        } finally {
            if (shown === dataProvider) shown = null
            waiting = null
        }
    }
}

/** Wrap a window's content so its text fields get the Frost selection bar. */
@Composable
fun FrostTextMenuHost(content: @Composable () -> Unit) {
    val menu = remember { FrostTextMenu() }
    var host by remember { mutableStateOf<LayoutCoordinates?>(null) }
    CompositionLocalProvider(LocalTextContextMenuToolbarProvider provides menu) {
        Box(Modifier.fillMaxSize().onGloballyPositioned { host = it }) {
            content()
            val data = menu.shown
            val h = host
            if (data != null && h != null) {
                val items = data.data().components.filterIsInstance<TextContextMenuItem>()
                if (items.isNotEmpty()) Layout(content = { Bar(items) { it.onClick(menu.session) } }) { m, c ->
                    val bar = m.first().measure(c.copy(minWidth = 0, minHeight = 0))
                    layout(c.maxWidth, c.maxHeight) {
                        if (!h.isAttached) return@layout
                        val b = data.contentBounds(h)
                        val gap = 10.dp.roundToPx()
                        val x = (b.center.x - bar.width / 2f).roundToInt().coerceIn(gap, (c.maxWidth - bar.width - gap).coerceAtLeast(gap))
                        val above = b.top.roundToInt() - bar.height - gap
                        // below the selection handles when there's no room above
                        val y = if (above >= gap) above else (b.bottom.roundToInt() + gap * 3).coerceAtMost(c.maxHeight - bar.height - gap)
                        bar.place(x, y)
                    }
                }
            }
        }
    }
}

@Composable
private fun Bar(items: List<TextContextMenuItem>, onClick: (TextContextMenuItem) -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(Modifier.clip(shape).background(Frost.sheet).border(1.dp, Frost.border, shape).padding(horizontal = 4.dp)) {
        items.forEach { item ->
            Box(Modifier.clip(RoundedCornerShape(10.dp)).pressable { onClick(item) }.padding(horizontal = 12.dp, vertical = 10.dp)) {
                FText(item.label, size = 14.sp)
            }
        }
    }
}
