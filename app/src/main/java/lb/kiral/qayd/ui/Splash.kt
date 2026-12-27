package lb.kiral.qayd.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * The app opening: «قيد» is written from its right edge leftwards, the ink running out from under a
 * small pen tip, then a thin line settles under it and a light glint crosses the word. About a
 * second, once per launch, in the phone's own light or dark, and it never holds up the screen behind.
 */
@Composable
fun SplashScreen(onDone: () -> Unit) {
    val colors = Qayd.colors
    val write = remember { Animatable(0f) }
    val rule = remember { Animatable(0f) }
    val glint = remember { Animatable(0f) }
    val credit = remember { Animatable(0f) }
    val fade = remember { Animatable(1f) }
    val lift = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        // The whole word is written inside the first second; after that it simply holds.
        write.animateTo(1f, tween(durationMillis = 950, easing = FastOutSlowInEasing))
        rule.animateTo(1f, tween(durationMillis = 170, easing = FastOutSlowInEasing))
        credit.animateTo(1f, tween(durationMillis = 200))
        glint.animateTo(1f, tween(durationMillis = 240))
        // He wants the opening to sit for three to four seconds: the hold is what fills the rest.
        delay(1_700)
        lift.animateTo(1f, tween(durationMillis = 200))
        fade.animateTo(0f, tween(durationMillis = 200))
        onDone()
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .alpha(fade.value)
            .background(colors.bg)
            .testTag("splash"),
        contentAlignment = Alignment.Center
    ) {
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val base = Type.hero.copy(fontSize = 96.sp, lineHeight = 124.sp)
        // How wide «قيد» wants to be at the base size, measured with the phone's own font scale.
        val measured = remember(measurer, base, density) {
            measurer.measure(AnnotatedString("قيد"), base, maxLines = 1, softWrap = false)
        }
        val room = with(density) { maxWidth.toPx() } * 0.92f
        // A word that would not fit is set smaller, never wrapped: one line at every font scale.
        val fit = if (measured.size.width > room && measured.size.width > 0) room / measured.size.width else 1f
        val wordStyle = base.copy(
            fontSize = (96f * fit).sp,
            lineHeight = (124f * fit).sp
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.graphicsLayer {
                translationY = -10f * lift.value
                scaleX = 1f + 0.02f * lift.value
                scaleY = 1f + 0.02f * lift.value
            }
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .drawWithContent {
                        // The word is written from its right edge leftwards, which is how it reads.
                        val edge = size.width * (1f - write.value)
                        if (write.value >= 1f) {
                            this@drawWithContent.drawContent()
                        } else {
                            // A little past the left edge, so the last letter is uncovered whole.
                            clipRect(left = edge - 2f, top = 0f, right = size.width, bottom = size.height) {
                                this@drawWithContent.drawContent()
                            }
                        }
                        // The pen tip: the ink leaves it as it moves, and it lifts away at the end.
                        if (write.value > 0.02f && write.value < 0.98f) {
                            val tip = Offset(edge, size.height * 0.54f)
                            val glow = 30.dp.toPx()
                            drawCircle(
                                brush = Brush.radialGradient(
                                    listOf(colors.mint.copy(alpha = 0.30f), Color.Transparent),
                                    center = tip,
                                    radius = glow
                                ),
                                radius = glow,
                                center = tip
                            )
                            drawCircle(colors.mint.copy(alpha = 0.20f), radius = 10.dp.toPx(), center = tip)
                            drawCircle(colors.mint, radius = 4.dp.toPx(), center = tip)
                        }
                    }
                    .padding(horizontal = 6.dp)
            ) {
                Text(
                    "قيد",
                    style = wordStyle,
                    color = colors.text,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false
                )
                // A light glint crosses the word once it is written.
                if (glint.value > 0.01f && glint.value < 0.99f) {
                    Box(
                        Modifier
                            .height(104.dp)
                            .width(34.dp)
                            .graphicsLayer {
                                translationX = -180f + 360f * glint.value
                                alpha = 0.30f
                            }
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color.Transparent, colors.mint, Color.Transparent)
                                )
                            )
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Box(
                Modifier
                    .width(150.dp)
                    .height(2.dp)
                    .graphicsLayer {
                        scaleX = rule.value
                        transformOrigin = TransformOrigin(1f, 0.5f)
                    }
                    .clip(RoundedCornerShape(1.dp))
                    .background(colors.mint.copy(alpha = 0.85f))
            )

            Spacer(Modifier.height(16.dp))

            // The maker's line, as quiet as it is on his other app.
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = colors.faint)) { append("made by ") }
                    withStyle(SpanStyle(color = colors.mint)) { append("kira") }
                },
                fontSize = 16.sp,
                letterSpacing = 0.6.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.alpha(credit.value)
            )
        }
    }
}
