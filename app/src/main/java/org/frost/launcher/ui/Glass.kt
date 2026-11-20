package org.frost.launcher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val OutCubic = CubicBezierEasing(0.33f, 1f, 0.68f, 1f)

/**
 * Frost's level-1 glass surface (GlassCard.qml): translucent fill, 1 px light
 * border, a faint highlight along the top edge, and a fade-up entrance.
 * [background] is drawn under the padding, inside the rounded clip.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    soft: Boolean = false,
    /** Menus and settings: a near-solid surface, so what is behind never shows through. */
    solid: Boolean = false,
    radius: Dp = Frost.radius,
    contentPadding: PaddingValues = PaddingValues(Frost.pad),
    background: @Composable BoxScope.() -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(260, easing = OutCubic)) }
    Box(
        modifier
            .graphicsLayer {
                alpha = enter.value
                translationY = (1f - enter.value) * 8.dp.toPx()
            }
            .clip(shape)
            .background(if (solid) Frost.sheet else if (soft) Frost.glassSoft else Frost.glass, shape)
            .drawWithContent {
                drawContent()
                val r = radius.toPx()
                val y = 1.dp.toPx() + 0.5f
                drawLine(Frost.highlight, Offset(r, y), Offset(size.width - r, y), 1.dp.toPx())
            }
            .border(1.dp, Frost.border, shape),
    ) {
        background()
        Box(Modifier.padding(contentPadding), content = content)
    }
}

/** Plain text in Frost's type: Rufscript, or JetBrains Mono for numbers. */
@Composable
fun FText(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = 14.sp,
    color: Color = Frost.text,
    mono: Boolean = false,
    weight: FontWeight? = null,
    spacing: TextUnit = TextUnit.Unspecified,
    maxLines: Int = 1,
    align: TextAlign? = null,
    overflow: TextOverflow = TextOverflow.Ellipsis,
    lineHeight: TextUnit = TextUnit.Unspecified,
) = Text(
    text, modifier,
    color = color, fontSize = size, fontWeight = weight, letterSpacing = spacing,
    fontFamily = if (mono) FrostMono else FrostSans,
    maxLines = maxLines, overflow = overflow, textAlign = align,
    softWrap = maxLines > 1, lineHeight = lineHeight,
)

/** Small uppercase caption, like Weather's city or Agenda's section names. */
@Composable
fun Caption(text: String, modifier: Modifier = Modifier, color: Color = Frost.muted) =
    FText(text.uppercase(), modifier, size = 11.sp, color = color, spacing = 2.5.sp)

/** Tap and long-press with Frost's press feedback: a slight shrink, no ripple. */
@Composable
fun Modifier.pressable(onLongClick: (() -> Unit)? = null, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.92f else 1f, tween(90), label = "press")
    return this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .combinedClickable(source, indication = null, onLongClick = onLongClick, onClick = onClick)
}

/** Profile-style chip: accent outline when on. */
@Composable
fun Chip(label: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    FText(
        label,
        modifier
            .pressable(onClick = onClick)
            .clip(shape)
            .background(if (on) Frost.accentSoft else Color.Transparent, shape)
            .border(1.dp, if (on) Frost.accent else Frost.border, shape)
            .padding(horizontal = 12.dp, vertical = 5.dp),
        size = 12.sp,
        color = if (on) Frost.accent else Frost.muted,
    )
}
