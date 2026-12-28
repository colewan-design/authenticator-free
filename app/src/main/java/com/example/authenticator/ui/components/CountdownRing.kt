package com.example.authenticator.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Circular countdown. Progress is animated linearly between the once-per-second
 * ticks, and snaps back when a new period starts.
 */
@Composable
fun CountdownRing(
    progress: Float,
    secondsRemaining: Int,
    isExpiring: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    strokeWidth: Dp = 4.dp,
) {
    val animated = remember { Animatable(progress) }
    LaunchedEffect(progress) {
        if (progress > animated.value + 0.001f) {
            animated.snapTo(progress)
        } else {
            animated.animateTo(progress, tween(durationMillis = 1000, easing = LinearEasing))
        }
    }
    val arcColor by animateColorAsState(
        targetValue = if (isExpiring) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        label = "ringColor",
    )
    val trackColor = MaterialTheme.colorScheme.outlineVariant
    Box(
        modifier = modifier
            .size(size)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round)
            val inset = strokeWidth.toPx() / 2
            val arcSize = androidx.compose.ui.geometry.Size(this.size.width - inset * 2, this.size.height - inset * 2)
            val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
            drawArc(trackColor, 0f, 360f, useCenter = false, topLeft = topLeft, size = arcSize, style = stroke)
            drawArc(
                color = arcColor,
                startAngle = -90f,
                sweepAngle = 360f * animated.value.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = stroke,
            )
        }
        Text(
            text = secondsRemaining.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = if (isExpiring) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        )
    }
}
