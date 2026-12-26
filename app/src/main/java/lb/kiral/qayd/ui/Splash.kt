package lb.kiral.qayd.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * The app opening: a ledger page swings open, «قيد» is written on it in ink, and a ruled line is
 * drawn under the word. About a second, once per launch, in the phone's own light or dark, and it
 * never holds up the screen behind it.
 */
@Composable
fun SplashScreen(onDone: () -> Unit) {
    val colors = Qayd.colors
    val page = remember { Animatable(0.06f) }
    val ink = remember { Animatable(0f) }
    val rise = remember { Animatable(14f) }
    val rule = remember { Animatable(0f) }
    val fade = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        page.animateTo(1f, tween(durationMillis = 430, easing = FastOutSlowInEasing))
        ink.animateTo(1f, tween(durationMillis = 230))
        rise.animateTo(0f, tween(durationMillis = 230))
        rule.animateTo(1f, tween(durationMillis = 260, easing = FastOutSlowInEasing))
        delay(130)
        fade.animateTo(0f, tween(durationMillis = 220))
        onDone()
    }

    Box(
        Modifier
            .fillMaxSize()
            .alpha(fade.value)
            .background(colors.bg)
            .testTag("splash"),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .width(240.dp)
                    .height(300.dp)
                    .graphicsLayer {
                        scaleX = page.value
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0.5f)
                    }
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.hairline, RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center
            ) {
                // The ruled lines of a ledger page, faint under the word.
                Column(
                    Modifier.fillMaxSize().padding(horizontal = 26.dp, vertical = 40.dp),
                    verticalArrangement = Arrangement.spacedBy(30.dp)
                ) {
                    repeat(6) {
                        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "قيد",
                        style = Type.hero,
                        color = colors.text,
                        modifier = Modifier
                            .alpha(ink.value)
                            .graphicsLayer { translationY = rise.value }
                    )
                    Spacer(Modifier.height(10.dp))
                    Box(
                        Modifier
                            .width(96.dp * rule.value)
                            .height(2.dp)
                            .background(colors.mint)
                    )
                }
            }
        }
    }
}
