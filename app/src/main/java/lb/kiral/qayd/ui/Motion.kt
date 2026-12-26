package lb.kiral.qayd.ui

import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/**
 * The motion of the app, kept in one place so every surface moves at the same pace: springs for
 * anything the finger touches, short eased fades for anything that appears.
 */
object Motion {

    fun <T> springy(stiffness: Float = 420f, damping: Float = 0.82f): SpringSpec<T> =
        spring(stiffness = stiffness, dampingRatio = damping)

    val press = spring<Float>(stiffness = 900f, dampingRatio = 0.55f)
    val enter = tween<Float>(durationMillis = 220, easing = LinearOutSlowInEasing)
    val exit = tween<Float>(durationMillis = 160, easing = FastOutLinearInEasing)

    const val PRESSED_SCALE = 0.955f
}

/** A surface that gives a little under the finger, the way a physical key does. */
@Composable
fun Modifier.pressScale(interaction: MutableInteractionSource, pressed: Float = Motion.PRESSED_SCALE): Modifier {
    val isPressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressed else 1f,
        animationSpec = Motion.press,
        label = "pressScale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
