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

// Shared visual and motion vocabulary. No continuous blur pass on controls.
internal object FrostMotion {
    val easing = CubicBezierEasing(.2f, .75f, .23f, 1f)
    fun <T> settle(): SpringSpec<T> = spring(dampingRatio = .84f, stiffness = 245f)
    fun <T> press(): SpringSpec<T> = spring(dampingRatio = .86f, stiffness = 520f)
    fun <T> fade(): TweenSpec<T> = tween(280, easing = easing)
}

internal fun Modifier.frost(
    shape: Shape = RoundedCornerShape(24.dp),
    strong: Boolean = false,
    selected: Boolean = false
): Modifier {
    val top = when {
        selected -> Color(0xFF777C89).copy(alpha = .42f)
        strong -> Color(0xFF353943).copy(alpha = .97f)
        else -> Color.White.copy(alpha = .18f)
    }
    val bottom = when {
        selected -> Color(0xFF3B3F4B).copy(alpha = .56f)
        strong -> Color(0xFF191B22).copy(alpha = .97f)
        else -> Color(0xFF20232B).copy(alpha = .36f)
    }
    return clip(shape).background(Brush.verticalGradient(listOf(top, bottom)))
        .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = .22f), Color.White.copy(alpha = .055f))), shape)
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
    val scale by animateFloatAsState(if (pressed) .94f else 1f, FrostMotion.press())
    val light by animateFloatAsState(if (pressed) .10f else 0f, FrostMotion.fade())
    val surface = if (glass) Modifier.frost(shape, strong, selected) else Modifier.clip(shape)
    Box(modifier.graphicsLayer { scaleX = scale; scaleY = scale }
        .then(surface)
        .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)
        .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
        .background(Color.White.copy(alpha = light)),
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
    val phase by animation.animateFloat(0f, 3f, infiniteRepeatable(tween(1150, easing = LinearEasing), RepeatMode.Restart))
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { index ->
            val distance = kotlin.math.abs(phase - index)
            val wrap = minOf(distance, 3f - distance)
            val strength = (1f - wrap).coerceIn(0f, 1f)
            Box(Modifier.size(8.dp).graphicsLayer {
                alpha = .30f + strength * .70f
                scaleX = .78f + strength * .30f
                scaleY = scaleX
            }.background(Color.White, RoundedCornerShape(50)))
        }
    }
}
