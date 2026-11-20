package org.frost.launcher.ui

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.frost.launcher.R

/** Obsidian Glass tokens, the same values as Frost's widgets/shared/Style.qml. Dark only. */
object Frost {
    val accent = Color(0xFFF21D43)
    val accentSoft = Color(242, 29, 67, 56)                  // 0.22
    val accentSelect = Color(242, 29, 67, 107)               // 0.42, Spotlight's current row
    val accentSelectBorder = Color(255, 89, 115, 191)        // 0.75
    val textOnAccent = Color.White
    val text = Color(0xFFF2F2F5)
    val muted = Color(0xFF9A9AA6)
    val faint = Color.White.copy(alpha = 0.08f)
    val hover = Color.White.copy(alpha = 0.12f)
    val subtle = Color.White.copy(alpha = 0.25f)
    val glass = Color(18, 18, 22, 77)                        // 0.30 (desktop Frost: 0.48)
    val glassSoft = Color(28, 28, 34, 56)                    // 0.22 (desktop Frost: 0.38)
    val border = Color.White.copy(alpha = 0.12f)
    val highlight = Color.White.copy(alpha = 0.08f)
    val fill = Color(242, 242, 245, 230)                     // 0.9
    val textOnFill = Color(0xFF1A1A1F)
    val well = Color.Black.copy(alpha = 0.28f)               // search field, text previews
    val sheet = Color(16, 16, 20, 238)                       // menus and settings: solid enough to read over anything

    val radius = 18.dp
    val pad = 18.dp
}

/** Frost's fonts: Rufscript for everything, JetBrains Mono for numbers and code. */
val FrostSans = FontFamily(Font(R.font.rufscript))
val FrostMono = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_medium, FontWeight.Medium),
)

private val scheme = darkColorScheme(
    primary = Frost.accent,
    onPrimary = Frost.textOnAccent,
    background = Color.Transparent,
    onBackground = Frost.text,
    surface = Frost.glass,
    onSurface = Frost.text,
    onSurfaceVariant = Frost.muted,
    outline = Frost.border,
)

@Composable
fun FrostTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(
            LocalTextStyle provides TextStyle(fontFamily = FrostSans, color = Frost.text),
            content = content,
        )
    }
}
