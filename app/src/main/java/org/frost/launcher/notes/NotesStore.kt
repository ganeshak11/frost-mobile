package org.frost.launcher.notes

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Frost Notes' storage, the same as on the laptop: one plain .md file per note,
 * named by when it was made (20261120-161502-123.md), written atomically;
 * deleted notes go to trash/.
 */
class NotesStore(context: Context) {
    val dir = File(context.filesDir, "frost-notes").apply { mkdirs(); File(this, "trash").mkdirs() }
    /** Bumped on every change, so lists can refresh. */
    var version by mutableIntStateOf(0)
        private set

    fun ids(): List<String> = dir.listFiles { f -> f.isFile && f.name.endsWith(".md") }.orEmpty()
        .sortedByDescending { it.lastModified() }.map { it.name.removeSuffix(".md") }

    fun read(id: String): String = runCatching { File(dir, "$id.md").readText() }.getOrDefault("")
    fun mtime(id: String): Long = File(dir, "$id.md").lastModified()

    fun write(id: String, text: String) {
        val f = File(dir, "$id.md")
        val tmp = File(dir, "$id.md.tmp")
        tmp.outputStream().use { it.write(text.toByteArray()); it.fd.sync() }
        tmp.renameTo(f)
        version++
    }

    /** For Frost Link: the raw bytes, a hash like the laptop's (sha1), and writes that keep the other side's time. */
    fun bytes(id: String): ByteArray? = File(dir, "$id.md").takeIf { it.exists() }?.readBytes()

    fun writeSynced(id: String, data: ByteArray, mtimeSecs: Double) {
        val f = File(dir, "$id.md")
        val tmp = File(dir, "$id.md.tmp")
        tmp.outputStream().use { it.write(data); it.fd.sync() }
        tmp.renameTo(f)
        f.setLastModified((mtimeSecs * 1000).toLong())
        version++
    }

    fun refresh() { version++ }

    fun newId(): String {
        val now = System.currentTimeMillis()
        return SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(now)) + "-%03d".format(now % 1000)
    }

    fun trash(id: String) {
        File(dir, "$id.md").renameTo(File(dir, "trash/$id.md"))
        version++
    }

    companion object {
        /** The first line with words in it, without Markdown marks. Like the laptop's title_of(). */
        fun titleOf(text: String): String {
            for (raw in text.lines()) {
                var l = raw.trim().replace(Regex("""^(#+|>|[-*+]\s+\[[ xX]\]|[-*+]|\d+\.)\s*"""), "")
                l = l.replace(Regex("""\[([^\]]*)\]\([^)]*\)"""), "$1")
                l = l.replace(Regex("""(\*\*|__|~~|`|(?<!\w)[*_](?=\S)|(?<=\S)[*_](?!\w))"""), "").trim()
                if (l.isNotEmpty()) return l
            }
            return "New note"
        }

        fun ago(t: Long): String {
            val d = (System.currentTimeMillis() - t) / 1000
            return when {
                d < 60 -> "now"
                d < 3600 -> "${d / 60} min"
                d < 86400 -> "${d / 3600} h"
                d < 7 * 86400 -> SimpleDateFormat("EEE", Locale.getDefault()).format(Date(t))
                else -> SimpleDateFormat("dd MMM", Locale.getDefault()).format(Date(t))
            }
        }
    }
}
