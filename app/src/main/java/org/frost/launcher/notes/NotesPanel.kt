package org.frost.launcher.notes

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.frost.launcher.Services
import org.frost.launcher.ui.*

/**
 * Frost Notes over any app: a glass panel at the top right. The list of notes
 * (newest first, with search), and the editor: Markdown styled as you type,
 * saved as you type, Preview to read it rendered. Tap outside or press back to close.
 */
@Composable
fun NotesPanel(store: NotesStore, onClose: () -> Unit) {
    val prefs = Services.prefs
    var open by remember {
        mutableStateOf(prefs.lastNote.takeIf { it.isNotEmpty() && it in store.ids() })
    }
    LaunchedEffect(open) { prefs.lastNote = open ?: "" }
    var fresh by remember { mutableStateOf(false) }       // a new note: focus the editor at once

    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)).pressable(onClick = onClose)) {
        GlassCard(
            Modifier.align(Alignment.TopEnd).padding(top = 40.dp, end = 8.dp, start = 8.dp, bottom = 12.dp)
                .fillMaxWidth().fillMaxHeight(0.82f).pressable { },
            solid = true,
            contentPadding = PaddingValues(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        ) {
            val id = open
            if (id == null) NoteList(store, onOpen = { open = it; fresh = false }, onNew = { open = store.newId(); fresh = true }, onClose = onClose)
            else NoteEditor(store, id, fresh, onBack = { open = null }, onClose = onClose)
        }
    }
}

@Composable
private fun RoundIcon(icon: ImageVector, tint: Color = Frost.muted, filled: Boolean = false, onClick: () -> Unit) {
    Box(Modifier.size(38.dp).clip(CircleShape).background(if (filled) Frost.accent else Color.Transparent).pressable(onClick = onClick),
        contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(21.dp), tint = if (filled) Color.White else tint)
    }
}

@Composable
private fun NoteList(store: NotesStore, onOpen: (String) -> Unit, onNew: () -> Unit, onClose: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val notes = remember(store.version, query) {
        store.ids().map { Triple(it, store.read(it), store.mtime(it)) }
            .filter { query.isBlank() || it.second.contains(query, ignoreCase = true) }
    }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FText("Frost Notes", size = 21.sp)
            FText("  ${notes.size}", Modifier.weight(1f), size = 12.sp, color = Frost.muted, mono = true)
            RoundIcon(Icons.Rounded.Add, filled = true, onClick = onNew)
            Spacer(Modifier.width(4.dp))
            RoundIcon(Icons.Rounded.Close, onClick = onClose)
        }
        Spacer(Modifier.height(8.dp))
        val shape = RoundedCornerShape(11.dp)
        Row(Modifier.fillMaxWidth().padding(end = 6.dp).height(42.dp).clip(shape).background(Frost.well).border(1.dp, Frost.border, shape)
            .padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Search, null, Modifier.size(18.dp), tint = Frost.muted)
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) FText("Search", size = 15.sp, color = Color.White.copy(alpha = 0.38f))
                BasicTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                    textStyle = TextStyle(color = Frost.text, fontSize = 15.sp, fontFamily = FrostSans), cursorBrush = SolidColor(Frost.accent))
            }
        }
        Spacer(Modifier.height(6.dp))
        if (notes.isEmpty()) FText(if (query.isBlank()) "No notes yet. Tap + to start one." else "Nothing matches",
            Modifier.padding(top = 14.dp, start = 4.dp), size = 14.sp, color = Frost.muted)
        LazyColumn(Modifier.fillMaxSize()) {
            items(notes, key = { it.first }) { (id, text, t) ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pressable { onOpen(id) }.padding(vertical = 12.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        FText(NotesStore.titleOf(text), size = 16.sp)
                        val second = text.lines().map { it.trim() }.filter { it.isNotEmpty() }.drop(1).firstOrNull()
                        if (second != null) FText(second, size = 12.sp, color = Frost.muted)
                    }
                    FText(NotesStore.ago(t), Modifier.padding(start = 8.dp, end = 6.dp), size = 11.sp, color = Frost.muted, mono = true)
                }
                Box(Modifier.fillMaxWidth().padding(end = 6.dp).height(1.dp).background(Frost.faint))
            }
        }
    }
}

@Composable
private fun NoteEditor(store: NotesStore, id: String, fresh: Boolean, onBack: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var value by remember(id) { mutableStateOf(TextFieldValue(store.read(id).let { it }, TextRange(store.read(id).length))) }
    var saved by remember(id) { mutableStateOf(value.text) }
    var preview by remember(id) { mutableStateOf(false) }
    var confirmDelete by remember(id) { mutableStateOf(false) }
    val focus = remember { FocusRequester() }

    // saved as you type, a moment after the last key; and when leaving
    LaunchedEffect(value.text) {
        delay(400)
        if (value.text != saved) { store.write(id, value.text); saved = value.text }
    }
    DisposableEffect(id) { onDispose { if (value.text != saved) store.write(id, value.text) } }
    LaunchedEffect(fresh, id) { if (fresh) { delay(120); runCatching { focus.requestFocus() } } }

    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoundIcon(Icons.AutoMirrored.Rounded.ArrowBack, tint = Frost.text, onClick = onBack)
            FText(NotesStore.titleOf(value.text), Modifier.weight(1f).padding(horizontal = 4.dp), size = 15.sp, color = Frost.muted)
            Chip(if (preview) "Edit" else "Preview", preview) { preview = !preview }
            Spacer(Modifier.width(6.dp))
            Chip(if (confirmDelete) "Delete?" else "Delete", confirmDelete) {
                if (confirmDelete) { store.trash(id); saved = value.text; onBack() } else confirmDelete = true
            }
            Spacer(Modifier.width(4.dp))
            RoundIcon(Icons.Rounded.Close, onClick = onClose)
        }
        Spacer(Modifier.height(8.dp))
        if (preview) {
            Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(end = 6.dp)) {
                MarkdownPreview(value.text,
                    onToggleTask = { line ->
                        val lines = value.text.split('\n').toMutableList()
                        val l = lines[line]
                        lines[line] = if (Regex("""\[[xX]\]""").containsMatchIn(l)) l.replaceFirst(Regex("""\[[xX]\]"""), "[ ]") else l.replaceFirst("[ ]", "[x]")
                        value = value.copy(text = lines.joinToString("\n"))
                    },
                    onLink = { url ->
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        onClose()
                    })
            }
        } else {
            Box(Modifier.fillMaxSize().padding(end = 6.dp)) {
                if (value.text.isEmpty()) FText("Start typing. It saves itself.  # heading  **bold**  - [ ] task",
                    size = 15.sp, color = Color.White.copy(alpha = 0.35f), maxLines = 3)
                BasicTextField(
                    value,
                    { nv ->
                        val cont = continueList(value.text, nv.text, nv.selection.start)
                        value = cont?.let { (t, c) -> TextFieldValue(t, TextRange(c)) } ?: nv
                    },
                    Modifier.fillMaxSize().focusRequester(focus),
                    textStyle = TextStyle(color = Frost.text, fontSize = 16.sp, fontFamily = FrostSans, lineHeight = 24.sp),
                    cursorBrush = SolidColor(Frost.accent),
                    visualTransformation = MarkdownStyle,
                )
            }
        }
    }
}
