package org.frost.launcher.apps

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.frost.launcher.Services
import org.frost.launcher.data.AppEntry
import org.frost.launcher.ui.*
import java.text.Normalizer
import kotlin.math.exp
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode

/** The scrubber's letters: * (symbols and other scripts), # (digits), then A to Z. */
val Letters = listOf("*", "#") + ('A'..'Z').map { it.toString() }

/** Which scrubber letter an app belongs to. */
fun sectionOf(label: String): String {
    val c = Normalizer.normalize(label.trim().take(1), Normalizer.Form.NFD).firstOrNull() ?: return "*"
    return when {
        c.uppercaseChar() in 'A'..'Z' -> c.uppercaseChar().toString()
        c.isDigit() -> "#"
        else -> "*"
    }
}

/**
 * All apps as a list, with a header per letter and the * 1 A–Z scrubber on the
 * right: touch or drag it to glide to that letter. Tap an app to open it; hold
 * it for App info, Play Store and Uninstall.
 *
 * The whole list is built once (not lazily), so scrubbing only scrolls: nothing
 * new has to be built while the finger moves.
 */
@Composable
fun AppsPage(scroll: ScrollState = rememberScrollState()) {
    val apps = Services.apps.apps
    val sections = remember(apps) {
        apps.groupBy { sectionOf(it.label) }
            .toSortedMap(compareBy { Letters.indexOf(it) })
            .mapValues { (_, v) -> v.sortedBy { it.label.lowercase() } }
    }
    val headerY = remember(sections) { mutableStateMapOf<String, Int>() }   // y of each header in the list
    var touched by remember { mutableStateOf<String?>(null) }
    var touchY by remember { mutableFloatStateOf(0f) }

    // glide to the letter under the finger; a newer letter cancels the glide in progress
    LaunchedEffect(sections) {
        snapshotFlow { touched }.filterNotNull().collectLatest { letter ->
            val target = Letters.drop(Letters.indexOf(letter)).firstNotNullOfOrNull { headerY[it] }
                ?: headerY.values.maxOrNull() ?: return@collectLatest
            scroll.animateScrollTo(target, tween(170, easing = FastOutSlowInEasing))
        }
    }
    // while scrubbing, every app outside the letter in focus blurs and fades
    val focus = remember(sections) {
        derivedStateOf { touched?.let { l -> Letters.drop(Letters.indexOf(l)).firstOrNull { it in sections } } }
    }
    val blur = remember { Animatable(0f) }
    LaunchedEffect(touched != null) { blur.animateTo(if (touched != null) 1f else 0f, tween(if (touched != null) 160 else 260)) }

    // the section at the top of the list, for the pinned header
    val pinned by remember(sections) {
        derivedStateOf {
            if (scroll.value <= 0) null
            else headerY.entries.filter { it.value <= scroll.value + 1 }.maxByOrNull { it.value }?.key
        }
    }

    Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 14.dp, vertical = 12.dp)) {
        GlassCard(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 6.dp, top = 14.dp, end = 0.dp, bottom = 0.dp)) {
            Column {
                Row(Modifier.padding(start = 12.dp, bottom = 6.dp), verticalAlignment = Alignment.Bottom) {
                    FText("Applications", size = 22.sp)
                    FText("  ${apps.size}", size = 13.sp, color = Frost.muted, mono = true)
                }
                Row(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).fillMaxHeight().clipToBounds()) {
                        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = 16.dp)) {
                            sections.forEach { (letter, list) ->
                                Header(letter, Modifier.onPlaced { headerY[letter] = it.positionInParent().y.toInt() }
                                    .unfocused(letter, focus, blur))
                                list.forEach { key(it.key) { AppRow(it, Modifier.unfocused(letter, focus, blur)) } }
                            }
                        }
                        // pinned header, once the real one has scrolled past the top
                        pinned?.let { Header(it) }
                    }
                    Scrubber(
                        present = sections.keys,
                        active = touched,
                        modifier = Modifier.width(30.dp).fillMaxHeight().padding(vertical = 4.dp),
                        onTouch = { letter, y -> touchY = y; touched = letter },
                        onRelease = { touched = null },
                    )
                }
            }
        }
        // the big letter beside the finger
        val density = LocalDensity.current
        AnimatedVisibility(
            touched != null,
            Modifier.align(Alignment.TopEnd).offset {
                IntOffset(-with(density) { 64.dp.roundToPx() }, (touchY + with(density) { 20.dp.toPx() }).toInt())
            },
            enter = fadeIn(tween(90)) + scaleIn(initialScale = 0.6f), exit = fadeOut(tween(160)) + scaleOut(targetScale = 0.6f),
        ) {
            var shown by remember { mutableStateOf("") }
            touched?.let { shown = it }       // keep the last letter while fading out
            Box(Modifier.size(68.dp).clip(CircleShape).background(Frost.glass).background(Frost.accentSoft)
                .border(1.dp, Frost.accent, CircleShape), contentAlignment = Alignment.Center) {
                FText(shown, size = 32.sp, color = Frost.text)
            }
        }
    }
}

/**
 * Blurs and fades this item while the scrubber focuses another letter. It reads
 * the state while drawing, so scrubbing never rebuilds the list.
 */
private fun Modifier.unfocused(section: String, focus: State<String?>, strength: Animatable<Float, *>) = graphicsLayer {
    val f = focus.value
    val w = if (f != null && f != section) strength.value else 0f
    val r = 9.dp.toPx() * w
    renderEffect = if (r > 0.5f) BlurEffect(r, r, TileMode.Decal) else null
    alpha = 1f - 0.5f * w
}

@Composable
private fun Header(letter: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(start = 12.dp, top = 10.dp, bottom = 4.dp)) {
        Box(Modifier.clip(RoundedCornerShape(8.dp)).background(Frost.glass).padding(horizontal = 8.dp, vertical = 2.dp)) {
            FText(letter, size = 13.sp, color = Frost.accent, mono = true, spacing = 1.sp)
        }
    }
}

@Composable
private fun AppRow(app: AppEntry, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val cached = Services.apps.cachedIcon(app)
    val icon = cached ?: produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, app.key, Services.apps.iconVersion) { value = Services.apps.icon(app) }.value
    Box(modifier) {
        Row(
            Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(12.dp))
                .pressable(onLongClick = { menu = true }) { Services.apps.launch(app) }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            icon?.let { Image(it, null, Modifier.size(34.dp).badge(app.packageName)) } ?: Spacer(Modifier.size(34.dp))
            FText(app.label, Modifier.weight(1f), size = 19.sp)
        }
        AppMenu(app, menu) { menu = false }
    }
}

/**
 * The letter strip. Touch or drag anywhere on it: a wave of enlarged letters
 * follows the finger smoothly (drawn without recomposing), the letter under it
 * turns red, and the phone ticks on each new letter. Letters with no apps are faint.
 */
@Composable
private fun Scrubber(present: Set<String>, active: String?, modifier: Modifier,
                     onTouch: (String, Float) -> Unit, onRelease: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val touch by rememberUpdatedState(onTouch)
    val release by rememberUpdatedState(onRelease)
    val scope = rememberCoroutineScope()
    val pos = remember { mutableFloatStateOf(-10f) }        // letter index under the finger, fractional
    val strength = remember { Animatable(0f) }               // 0 at rest, 1 while touching
    Column(
        modifier.pointerInput(Unit) {
            var last: String? = null
            fun pick(y: Float) {
                val f = (y / size.height * Letters.size).coerceIn(0f, Letters.size - 0.001f)
                pos.floatValue = f - 0.5f
                val l = Letters[f.toInt()]
                if (l != last) { last = l; haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                touch(l, y.coerceIn(0f, size.height.toFloat()))
            }
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume(); pick(down.position.y)
                scope.launch { strength.animateTo(1f, tween(140)) }
                while (true) {
                    val e = awaitPointerEvent()
                    val c = e.changes.firstOrNull { it.id == down.id } ?: break
                    if (!c.pressed) break
                    c.consume(); pick(c.position.y)
                }
                last = null
                scope.launch { strength.animateTo(0f, tween(220)) }
                release()
            }
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Letters.forEachIndexed { i, l ->
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                FText(l,
                    Modifier.graphicsLayer {
                        val d = i - pos.floatValue
                        val w = exp(-d * d / 2.2f) * strength.value      // a smooth bump around the finger
                        val sc = 1f + 0.85f * w
                        scaleX = sc; scaleY = sc
                        translationX = -20.dp.toPx() * w
                    },
                    size = 11.sp, mono = true, align = TextAlign.Center,
                    color = when {
                        l == active -> Frost.accent
                        l in present -> Frost.text
                        else -> Frost.subtle
                    })
            }
        }
    }
}
