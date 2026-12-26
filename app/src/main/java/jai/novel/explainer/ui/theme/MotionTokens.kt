package jai.novel.explainer.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Shared motion palette for consistent, GPU-friendly transitions across the app.
 */
object MotionTokens {
    /** Crisp deceleration curve with zero wobble (Apple / Material emphasized feel). */
    val EaseOutQuint = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    val EaseInCubic = CubicBezierEasing(0.32f, 0f, 0.67f, 0f)

    const val DURATION_FAST = 150
    const val DURATION_MEDIUM = 240
    const val DURATION_NAV = 280

    val SpringSnappy = spring<Float>(
        dampingRatio = 0.80f,
        stiffness = Spring.StiffnessMediumLow
    )
}

/**
 * Lightweight GPU-only press feedback modifier (uses graphicsLayer, zero relayout).
 */
fun Modifier.pressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.97f
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = MotionTokens.SpringSnappy,
        label = "pressScale"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
