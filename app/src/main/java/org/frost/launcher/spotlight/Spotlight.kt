package org.frost.launcher.spotlight

import android.content.Intent
import android.provider.Settings
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.frost.launcher.Services
import org.frost.launcher.ui.*
import org.json.JSONObject

/**
 * Spotlight, portrait: Frost's glass search panel. Results are grouped by kind
 * (apps, contacts, settings, calculator, units and currencies, files, web) with
 * the developer extras on top (> command, gh: repos). The current result is
 * shown in the preview above the list with its extra actions.
 *
 *   tap      open                hold     preview it and its extra actions
 *   Go key   open the current    ?        what can I type
 */
@Composable
fun Spotlight(active: Boolean, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = Services.prefs
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    var showTips by remember { mutableStateOf(false) }
    var selected by remember { mutableIntStateOf(0) }
    var repos by remember { mutableStateOf<List<Repo>>(emptyList()) }
    var rates by remember { mutableStateOf<Map<String, Double>?>(null) }
    var slow by remember { mutableStateOf<List<Result>>(emptyList()) }   // contacts and files
    var slowFor by remember { mutableStateOf("") }
    var output by remember { mutableStateOf<Pair<String, String>?>(null) }  // command -> its output
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    LaunchedEffect(active) {
        if (active) { delay(60); runCatching { focus.requestFocus() }; keyboard?.show() }
        else { query = ""; showTips = false; output = null; focusManager.clearFocus(); keyboard?.hide() }
    }
    LaunchedEffect(query) {
        selected = 0
        if (query.isNotEmpty()) showTips = false
        if (query == "?") { showTips = true; query = "" }
    }
    // contacts and files: a short pause after typing, then one lookup
    LaunchedEffect(query) {
        val t = query.trim()
        if (Search.special(t) || t.length < 2 || Calc.expression(t) != null) { slow = emptyList(); slowFor = t; return@LaunchedEffect }
        delay(160)
        slow = withContext(Dispatchers.IO) { Search.contacts(ctx, t) + if (t.length >= 3) Search.files(ctx, t) else emptyList() }
        slowFor = t
    }
    LaunchedEffect(Search.isGh(query)) {
        if (Search.isGh(query) && repos.isEmpty()) repos = withContext(Dispatchers.IO) { Search.repos(prefs.githubUser) }
    }
    LaunchedEffect(Units.mightBeCurrency(query)) {
        if (!Units.mightBeCurrency(query) || rates != null) return@LaunchedEffect
        val cached = runCatching { JSONObject(prefs.ratesCache) }.getOrNull()
        if (cached != null && System.currentTimeMillis() - cached.getLong("at") < 86_400_000) {
            val r = cached.getJSONObject("rates"); rates = r.keys().asSequence().associateWith { r.getDouble(it) }
        } else runCatching { withContext(Dispatchers.IO) { Units.fetchRates() } }.onSuccess { (at, r) ->
            rates = r
            prefs.ratesCache = JSONObject().put("at", at).put("rates", JSONObject(r)).toString()
        }
    }

    val apps = Services.apps.apps
    val results = remember(query, apps, repos, rates, slow) {
        val all = Search.instant(query, apps, repos, rates) + (if (slowFor == query.trim()) slow else emptyList())
        all.sortedBy { it.group.ordinal }
    }
    val querying = query.trim().length >= 2 && slowFor != query.trim() && !Search.special(query.trim())
    val current = results.getOrNull(selected)

    fun open(r: Result) {
        val cmd = r.command
        if (cmd != null) {
            scope.launch { output = cmd to "…"; output = cmd to withContext(Dispatchers.IO) { Search.run(ctx, cmd) } }
            return
        }
        r.open(ctx)
        if (r.closes && !prefs.pinned) onClose()
    }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().imePadding().navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        GlassCard(Modifier.fillMaxWidth().weight(1f, fill = false), contentPadding = PaddingValues(10.dp)) {
            Column {
                // ---- top row: gear, search field, ?, pin
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconButton(Icons.Rounded.Settings) {
                        ctx.startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                    Row(
                        Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(11.dp)).background(Frost.well)
                            .border(1.5.dp, if (focused) Frost.accent else Frost.border, RoundedCornerShape(11.dp))
                            .drawWithContent {
                                drawContent()
                                val m = 12.dp.toPx(); val y = 2.dp.toPx()
                                drawLine(Frost.highlight, Offset(m, y), Offset(size.width - m, y), 1.dp.toPx())
                            }
                            .padding(start = 12.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Rounded.Search, null, Modifier.size(18.dp), tint = if (query.isEmpty()) Frost.muted else Frost.text)
                        Box(Modifier.weight(1f)) {
                            if (query.isEmpty()) FText("Search", size = 16.sp, color = Color.White.copy(alpha = 0.38f))
                            BasicTextField(
                                query, { query = it },
                                Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { focused = it.isFocused },
                                singleLine = true,
                                textStyle = TextStyle(color = Frost.text, fontSize = 16.sp, fontFamily = FrostSans),
                                cursorBrush = SolidColor(Frost.accent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go, autoCorrectEnabled = false),
                                keyboardActions = KeyboardActions(onGo = { current?.let(::open) }),
                            )
                        }
                        if (querying) FText("…", size = 16.sp, color = Frost.muted)
                        if (query.isNotEmpty()) IconButton(Icons.Rounded.Close, size = 32) { query = ""; output = null }
                    }
                    IconButton(Icons.AutoMirrored.Rounded.HelpOutline, checked = showTips) { showTips = !showTips; if (showTips) query = "" }
                    IconButton(Icons.Rounded.PushPin, checked = prefs.pinned) { prefs.pinned = !prefs.pinned }
                }

                if (results.isNotEmpty() && current != null) {
                    Spacer(Modifier.height(10.dp))
                    Preview(current, output?.takeIf { it.first == current.command }?.second, onOpen = { open(current) })
                    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(Frost.faint))
                    val listState = rememberLazyListState()
                    LaunchedEffect(results) { listState.scrollToItem(0) }
                    LazyColumn(Modifier.weight(1f, fill = false), state = listState) {
                        itemsIndexed(results, key = { _, r -> r.key }) { i, r ->
                            val first = i == 0 || results[i - 1].group != r.group
                            ResultRow(r, first, sepAbove = i > 0 && first, current = i == selected,
                                onClick = { open(r) }, onHold = { selected = i })
                        }
                    }
                } else if (query.isNotBlank() && !querying) {
                    FText("No results", Modifier.padding(start = 16.dp, top = 14.dp, bottom = 8.dp), size = 13.sp, color = Frost.muted)
                } else if (showTips) {
                    Tips()
                }
            }
        }
    }
}

/** Round icon button for the top row (gear, clear, ?, pin). */
@Composable
private fun IconButton(icon: ImageVector, checked: Boolean = false, size: Int = 38, onClick: () -> Unit) {
    val shape = RoundedCornerShape((size / 2 - 4).dp)
    Box(
        Modifier.size(size.dp).clip(shape)
            .background(if (checked) Frost.accentSoft else Color.Transparent)
            .border(1.dp, if (checked) Frost.accent.copy(alpha = 0.55f) else Color.Transparent, shape)
            .pressable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size((size * 0.56f).dp), tint = if (checked) Frost.accent else Frost.muted)
    }
}

@Composable
private fun ResultIcon(icon: RIcon, size: Int) {
    val ctx = LocalContext.current
    when (icon) {
        is RIcon.App -> {
            // the cached icon directly; produceState keeps its old value when the key changes,
            // which showed the previous result's icon in the preview
            val bmp = Services.apps.cachedIcon(icon.app)
                ?: produceState<ImageBitmap?>(null, icon.app.key, Services.apps.iconVersion) { value = Services.apps.icon(icon.app) }.value
            bmp?.let { Image(it, null, Modifier.size(size.dp)) } ?: Spacer(Modifier.size(size.dp))
        }
        is RIcon.Vec -> Box(Modifier.size(size.dp), contentAlignment = Alignment.Center) {
            Icon(icon.v, null, Modifier.size((size * 0.85f).dp), tint = Frost.text)
        }
        is RIcon.Thumb -> {
            val bmp by produceState<ImageBitmap?>(null, icon.uri) {
                value = null
                value = withContext(Dispatchers.IO) {
                    runCatching { ctx.contentResolver.loadThumbnail(icon.uri, Size(192, 192), null).asImageBitmap() }.getOrNull()
                }
            }
            bmp?.let {
                Image(it, null, Modifier.size(size.dp).clip(RoundedCornerShape((size / 4).dp)), contentScale = ContentScale.Crop)
            } ?: Icon(icon.fallback, null, Modifier.size(size.dp), tint = Frost.text)
        }
        is RIcon.Letter -> Box(Modifier.size(size.dp).clip(CircleShape).background(Frost.accentSoft), contentAlignment = Alignment.Center) {
            FText(icon.text, size = (size * 0.45f).sp, color = Frost.accent)
        }
    }
}

/** One result row, KRunner style: [category, right-aligned] [icon] name over subtext. */
@Composable
private fun ResultRow(r: Result, firstInGroup: Boolean, sepAbove: Boolean, current: Boolean, onClick: () -> Unit, onHold: () -> Unit) {
    Column {
        if (sepAbove) Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp).height(1.dp).background(Frost.faint))
        val shape = RoundedCornerShape(9.dp)
        Row(
            Modifier.fillMaxWidth().height(52.dp).padding(vertical = 1.dp).clip(shape)
                .background(if (current) Frost.accentSelect else Color.Transparent)
                .border(1.dp, if (current) Frost.accentSelectBorder else Color.Transparent, shape)
                .pressable(onLongClick = onHold, onClick = onClick)
                .padding(end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FText(if (firstInGroup) r.group.label else "", Modifier.width(78.dp).padding(end = 10.dp),
                size = 11.sp, color = if (current) Frost.textOnAccent else Frost.muted, align = TextAlign.End, maxLines = 2)
            ResultIcon(r.icon, 28)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                FText(r.title, size = 15.sp, mono = r.mono, color = if (current) Frost.textOnAccent else Frost.text)
                if (r.sub.isNotEmpty()) FText(r.sub, size = 11.sp,
                    color = if (current) Color.White.copy(alpha = 0.72f) else Frost.muted)
            }
        }
    }
}

/** Details of the current result: icon or picture, name, a line about it, rows, text, actions. */
@Composable
private fun Preview(r: Result, output: String?, onOpen: () -> Unit) {
    val ctx = LocalContext.current
    val d by produceState(Details(), r.key) { value = Details(); delay(90); value = withContext(Dispatchers.IO) { r.details(ctx) } }
    val image by produceState<ImageBitmap?>(null, d.image) {
        value = d.image?.let { u ->
            withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.loadThumbnail(u, Size(720, 360), null).asImageBitmap() }.getOrNull() }
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (image != null && r.icon is RIcon.Thumb && r.group == Group.Files) {
                Image(image!!, null, Modifier.height(96.dp).widthIn(max = 160.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Fit)
            } else ResultIcon(r.icon, 52)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                FText(r.title, size = if (r.answer) 30.sp else 16.sp, weight = FontWeight.SemiBold, maxLines = 2, mono = r.answer || r.mono)
                val about = d.about.ifEmpty { r.sub }
                if (about.isNotEmpty()) FText(about, size = 12.sp, color = Frost.muted, maxLines = 2)
                FText(r.group.label.uppercase(), size = 10.sp, color = Frost.accent, spacing = 1.4.sp)
            }
        }
        if (d.rows.isNotEmpty()) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(Frost.faint))
            d.rows.take(4).forEach { (k, v) ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FText(k, Modifier.width(72.dp), size = 11.sp, color = Frost.muted, align = TextAlign.End)
                    FText(v, Modifier.weight(1f), size = 11.sp)
                }
            }
        }
        val text = output ?: d.text
        if (text.isNotEmpty()) {
            Box(Modifier.fillMaxWidth().heightIn(min = 40.dp, max = 150.dp).clip(RoundedCornerShape(8.dp))
                .background(Frost.well).border(1.dp, Frost.faint, RoundedCornerShape(8.dp)).padding(8.dp)) {
                FText(text, size = 10.sp, mono = true, color = Color.White.copy(alpha = 0.72f), maxLines = 12)
            }
        }
        // what tapping does, and the extra actions (Frost's Shift+Enter)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ActionChip(if (r.command != null) "Run" else if (r.answer) "Copy" else "Open",
                if (r.command != null) Icons.Rounded.PlayArrow else Icons.AutoMirrored.Rounded.OpenInNew, primary = true, onClick = onOpen)
            r.actions.forEach { a -> ActionChip(a.label, a.icon) { a.run(ctx) } }
        }
    }
}

@Composable
private fun ActionChip(label: String, icon: ImageVector, primary: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.pressable(onClick = onClick).clip(shape)
            .background(if (primary) Frost.accentSoft else Color.Transparent)
            .border(1.dp, if (primary) Frost.accent else Frost.border, shape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, Modifier.size(14.dp), tint = if (primary) Frost.accent else Frost.muted)
        FText(label, size = 12.sp, color = if (primary) Frost.accent else Frost.text)
    }
}

/** The "?" tips, in the same two-column layout as results. */
@Composable
private fun Tips() {
    val tips = listOf(
        "firefox" to "apps, contacts, settings pages, files",
        "= 1250 * 1.18" to "calculator",
        "10 km in miles" to "units and currencies (100 usd in inr)",
        "gg: frost kde" to "web search (dd: yt: wp: mp: maps, ps: play store)",
        "> ls -la" to "run a command in the launcher's shell",
        "gh: frost" to "your GitHub repos, or search GitHub",
        "tap · hold" to "open · preview with more actions",
        "pull down" to "back to the home page",
    )
    Column(Modifier.padding(top = 8.dp, bottom = 4.dp)) {
        tips.forEach { (k, v) ->
            Row(Modifier.height(30.dp), verticalAlignment = Alignment.CenterVertically) {
                FText(k, Modifier.width(118.dp), size = 12.sp, color = Frost.accent, mono = true, align = TextAlign.End)
                Spacer(Modifier.width(14.dp))
                FText(v, Modifier.weight(1f), size = 12.sp, color = Frost.muted)
            }
        }
    }
}
