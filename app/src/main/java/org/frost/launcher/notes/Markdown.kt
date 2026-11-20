package org.frost.launcher.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.frost.launcher.ui.*

private val inlineRules = listOf(
    Regex("""\*\*(.+?)\*\*""") to SpanStyle(fontWeight = FontWeight.Bold),
    Regex("""(?<![*\w])\*(?!\*)(.+?)(?<!\*)\*(?![*\w])""") to SpanStyle(fontStyle = FontStyle.Italic),
    Regex("""~~(.+?)~~""") to SpanStyle(textDecoration = TextDecoration.LineThrough),
    Regex("""`([^`]+)`""") to SpanStyle(fontFamily = FrostMono, background = Frost.well, color = Frost.accent),
    Regex("""\[([^\]]+)\]\(([^)]+)\)""") to SpanStyle(color = Frost.accent, textDecoration = TextDecoration.Underline),
)

/**
 * Markdown styled as you type (the laptop's highlighter): the text stays plain
 * .md, only how it looks changes. Marks stay visible, in a muted colour.
 */
object MarkdownStyle : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val s = text.text
        val out = buildAnnotatedString {
            append(s)
            var pos = 0
            var inCode = false
            for (line in s.split('\n')) {
                val end = pos + line.length
                val t = line.trimStart()
                when {
                    t.startsWith("```") -> { inCode = !inCode; addStyle(SpanStyle(color = Frost.muted, fontFamily = FrostMono), pos, end) }
                    inCode -> addStyle(SpanStyle(fontFamily = FrostMono, color = Frost.text.copy(alpha = 0.8f), background = Frost.well), pos, end)
                    t.startsWith("#") -> {
                        val level = t.takeWhile { it == '#' }.length.coerceAtMost(3)
                        addStyle(SpanStyle(fontSize = (24 - level * 3).sp, color = Frost.text, fontWeight = FontWeight.SemiBold), pos, end)
                        addStyle(SpanStyle(color = Frost.accent), pos, pos + line.indexOf('#') + level)
                    }
                    Regex("""^\s*[-*+]\s+\[[xX]\]""").containsMatchIn(line) -> {
                        addStyle(SpanStyle(color = Frost.muted, textDecoration = TextDecoration.LineThrough), pos, end)
                        addStyle(SpanStyle(color = Frost.accent, textDecoration = TextDecoration.None), pos, pos + line.indexOf(']') + 1)
                    }
                    Regex("""^\s*([-*+]\s+\[ \]|[-*+]|\d+\.)\s""").containsMatchIn(line) -> {
                        val m = Regex("""^\s*([-*+]\s+\[ \]|[-*+]|\d+\.)""").find(line)!!
                        addStyle(SpanStyle(color = Frost.accent), pos, pos + m.range.last + 1)
                    }
                    t.startsWith(">") -> addStyle(SpanStyle(color = Frost.muted, fontStyle = FontStyle.Italic), pos, end)
                }
                if (!inCode && !t.startsWith("```")) for ((re, style) in inlineRules) re.findAll(line).forEach {
                    addStyle(style, pos + it.range.first, pos + it.range.last + 1)
                }
                pos = end + 1
            }
        }
        return TransformedText(out, OffsetMapping.Identity)
    }
}

/** Enter continues a list or task; Enter on an empty item ends the list. */
fun continueList(old: String, new: String, cursor: Int): Pair<String, Int>? {
    if (new.length != old.length + 1 || cursor <= 0 || new[cursor - 1] != '\n') return null
    if (old.substring(0, cursor - 1) + old.substring(cursor - 1) != new.removeRange(cursor - 1, cursor)) return null
    val lineStart = new.lastIndexOf('\n', cursor - 2) + 1
    val prev = new.substring(lineStart, cursor - 1)
    val m = Regex("""^(\s*)([-*+] \[[ xX]\] |[-*+] |(\d+)\. )(.*)$""").find(prev) ?: return null
    val (indent, marker, num, rest) = m.destructured
    if (rest.isBlank()) {   // an empty item: end the list
        val t = new.removeRange(lineStart, cursor)
        return t to lineStart
    }
    val next = when {
        marker.contains("[") -> marker.first() + " [ ] "
        num.isNotEmpty() -> "${num.toInt() + 1}. "
        else -> marker
    }
    val ins = indent + next
    return new.substring(0, cursor) + ins + new.substring(cursor) to cursor + ins.length
}

/** Rendered preview. Tap a task's box to tick it. */
@Composable
fun MarkdownPreview(text: String, onToggleTask: (lineIndex: Int) -> Unit, onLink: (String) -> Unit) {
    val lines = text.split('\n')
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val t = line.trimStart()
            when {
                t.startsWith("```") -> {
                    val block = mutableListOf<String>()
                    i++
                    while (i < lines.size && !lines[i].trimStart().startsWith("```")) { block += lines[i]; i++ }
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Frost.well).padding(10.dp)) {
                        FText(block.joinToString("\n"), size = 12.sp, mono = true, color = Frost.text.copy(alpha = 0.85f), maxLines = 200)
                    }
                }
                t.startsWith("#") -> {
                    val level = t.takeWhile { it == '#' }.length.coerceAtMost(3)
                    Inline(t.drop(level).trim(), (26 - level * 3).sp, onLink, FontWeight.SemiBold)
                }
                Regex("""^\s*[-*+]\s+\[[ xX]\]""").containsMatchIn(line) -> {
                    val done = Regex("""\[[xX]\]""").containsMatchIn(line)
                    val idx = i
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(start = (line.length - t.length).dp * 6)) {
                        Icon(if (done) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank, null,
                            Modifier.size(22.dp).pressable { onToggleTask(idx) }, tint = Frost.accent)
                        Box(Modifier.weight(1f)) {
                            Inline(t.substringAfter(']').trim(), 15.sp, onLink, color = if (done) Frost.muted else Frost.text, strike = done)
                        }
                    }
                }
                Regex("""^\s*([-*+]|\d+\.)\s""").containsMatchIn(line) -> {
                    val m = Regex("""^\s*([-*+]|\d+\.)\s""").find(line)!!
                    val bullet = m.groupValues[1].let { if (it.endsWith(".")) it else "•" }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(start = (line.length - t.length).dp * 6)) {
                        FText(bullet, size = 15.sp, color = Frost.accent, mono = bullet != "•")
                        Box(Modifier.weight(1f)) { Inline(line.substring(m.range.last + 1), 15.sp, onLink) }
                    }
                }
                t.startsWith(">") -> Row(Modifier.height(IntrinsicSize.Min)) {
                    Box(Modifier.width(3.dp).fillMaxHeight().background(Frost.accent))
                    Spacer(Modifier.width(10.dp))
                    Inline(t.drop(1).trim(), 15.sp, onLink, color = Frost.muted, italic = true)
                }
                t.isEmpty() -> Spacer(Modifier.height(6.dp))
                else -> Inline(line, 15.sp, onLink)
            }
            i++
        }
    }
}

@Composable
private fun Inline(src: String, size: androidx.compose.ui.unit.TextUnit, onLink: (String) -> Unit, weight: FontWeight? = null,
                   color: androidx.compose.ui.graphics.Color = Frost.text, strike: Boolean = false, italic: Boolean = false) {
    // **bold**, *italic*, ~~strike~~, `code`, [name](url): marks removed
    val token = Regex("""\*\*(.+?)\*\*|~~(.+?)~~|`([^`]+)`|\[([^\]]+)\]\(([^)]+)\)|(?<![*\w])\*(?!\*)(.+?)(?<!\*)\*(?![*\w])""")
    val text = buildAnnotatedString {
        var last = 0
        for (m in token.findAll(src)) {
            append(src.substring(last, m.range.first))
            val g = m.groupValues
            when {
                g[1].isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(g[1]) }
                g[2].isNotEmpty() -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { append(g[2]) }
                g[3].isNotEmpty() -> withStyle(SpanStyle(fontFamily = FrostMono, background = Frost.well, color = Frost.accent)) { append(g[3]) }
                g[4].isNotEmpty() -> {
                    val url = g[5]
                    pushLink(LinkAnnotation.Clickable(url, TextLinkStyles(SpanStyle(color = Frost.accent, textDecoration = TextDecoration.Underline))) { onLink(url) })
                    append(g[4]); pop()
                }
                g[6].isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(g[6]) }
            }
            last = m.range.last + 1
        }
        append(src.substring(last))
    }
    Text(text, fontSize = size, color = color, fontWeight = weight, fontFamily = FrostSans,
        fontStyle = if (italic) FontStyle.Italic else null,
        textDecoration = if (strike) TextDecoration.LineThrough else null)
}
