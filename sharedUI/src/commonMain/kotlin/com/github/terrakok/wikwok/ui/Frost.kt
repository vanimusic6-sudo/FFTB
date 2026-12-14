package com.github.terrakok.wikwok.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.ExperimentalHazeApi

// Shared visual and motion vocabulary. No continuous blur pass on controls.
internal object FrostMotion {
    val easing = CubicBezierEasing(.2f, 0f, 0f, 1f)
    fun <T> settle(): SpringSpec<T> = spring(dampingRatio = .95f, stiffness = 360f)
    fun <T> press(): SpringSpec<T> = spring(dampingRatio = .93f, stiffness = 680f)
    fun <T> fade(): TweenSpec<T> = tween(210, easing = easing)
    // Equal-depth changes are quick and quiet; a reader is a separate depth.
    fun <T> tab(): TweenSpec<T> = tween(220, easing = CubicBezierEasing(.25f, .1f, .25f, 1f))
    const val ReaderOpenMillis = 290
    fun <T> readerOpen(): TweenSpec<T> = tween(ReaderOpenMillis, easing = CubicBezierEasing(.2f, .72f, .25f, 1f))
    fun <T> readerReveal(): TweenSpec<T> = tween(ReaderOpenMillis, easing = CubicBezierEasing(.2f, .72f, .25f, 1f))
    fun <T> readerClose(): TweenSpec<T> = tween(230, easing = CubicBezierEasing(.4f, .0f, .3f, 1f))
    fun <T> indicator(): SpringSpec<T> = spring(dampingRatio = .97f, stiffness = 380f)
}

internal fun Modifier.frost(
    shape: Shape = RoundedCornerShape(24.dp),
    strong: Boolean = false,
    selected: Boolean = false
): Modifier {
    val fill = when {
        selected -> Color.White.copy(alpha = .14f)
        strong -> Color(0xFF25272B)
        else -> Color.White.copy(alpha = .09f)
    }
    return clip(shape).background(fill)
}

// Source-backed glass: the source is captured once and only these surfaces are filtered.
// Older devices receive the Haze fallback tint rather than costly software effects.
@OptIn(ExperimentalHazeApi::class)
internal fun Modifier.backdropGlass(state: HazeState, shape: Shape, radius: androidx.compose.ui.unit.Dp = 22.dp): Modifier =
    clip(shape).hazeEffect(
        state = state,
        style = HazeStyle(
            backgroundColor = Color(0xFF141518),
            tint = HazeTint(Color(0xFF15161A).copy(alpha = .53f)),
            blurRadius = radius,
            noiseFactor = .035f
        )
    ) {
        inputScale = HazeInputScale.Fixed(.5f)
    }

@Composable
internal fun FrostPress(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    selected: Boolean = false,
    glass: Boolean = true,
    strong: Boolean = false,
    shape: Shape = RoundedCornerShape(22.dp),
    content: @Composable BoxScope.() -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed) .975f else 1f, FrostMotion.press())
    val light = animateFloatAsState(if (pressed) .07f else 0f, FrostMotion.fade())
    val surface = if (glass) Modifier.frost(shape, strong, selected) else Modifier.clip(shape)
    Box(modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value; alpha = 1f - light.value }
        .then(surface)
        .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)
        .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center, content = content)
}

@Composable
internal fun FrostButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    FrostPress(onClick, modifier.heightIn(min = 46.dp), strong = true) {
        Text(text, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp))
    }
}

@Composable
internal fun FrostLoading(modifier: Modifier = Modifier) {
    val animation = rememberInfiniteTransition()
    val phase = animation.animateFloat(0f, 3f, infiniteRepeatable(tween(1150, easing = LinearEasing), RepeatMode.Restart))
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { index ->
            Box(Modifier.size(8.dp).graphicsLayer {
                val distance = kotlin.math.abs(phase.value - index)
                val wrap = minOf(distance, 3f - distance)
                val strength = (1f - wrap).coerceIn(0f, 1f)
                alpha = .30f + strength * .70f
                scaleX = .78f + strength * .30f
                scaleY = scaleX
            }.background(Color.White, RoundedCornerShape(50)))
        }
    }
}
