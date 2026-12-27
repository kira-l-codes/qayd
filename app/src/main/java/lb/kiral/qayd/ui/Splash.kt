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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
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
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The app opening. The word «قيد» is drawn whole from the very first frame: it is never clipped, never
 * written letter by letter, so no phone can ever catch it half written. What moves is the mint rule
 * under it, drawn leftwards by a small pen tip, then the maker's line fades in, and the finished
 * screen holds before the app takes over.
 *
 * Every animated value here rests at its finished value. If frames are dropped or late, the screen is
 * still complete, because the complete state is the state it starts in.
 */
@Composable
fun SplashScreen(onDone: () -> Unit) {
    val colors = Qayd.colors
    val word = remember { Animatable(1f) }
    val rule = remember { Animatable(1f) }
    val pen = remember { Animatable(0f) }
    val credit = remember { Animatable(1f) }
    val glint = remember { Animatable(1f) }
    val fade = remember { Animatable(1f) }
    val lift = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        // The cap is only a way out of a stuck screen; the timing below is what shapes the opening.
        withTimeoutOrNull(6_000) {
            // All of them go to where the motion begins, so nothing is drawn twice on the way in.
            word.snapTo(0.82f)
            rule.snapTo(0f)
            credit.snapTo(0f)
            glint.snapTo(0f)
            pen.snapTo(1f)

            word.animateTo(1f, tween(durationMillis = 520, easing = FastOutSlowInEasing))
            pen.snapTo(1f)
            rule.animateTo(1f, tween(durationMillis = 340, easing = FastOutSlowInEasing))
            pen.animateTo(0f, tween(durationMillis = 120))
            credit.animateTo(1f, tween(durationMillis = 260))
            glint.animateTo(1f, tween(durationMillis = 420))
            // The hold is counted from here, where the last element has arrived, not from the launch.
            delay(HOLD_MS)
            lift.animateTo(1f, tween(durationMillis = 200))
            fade.animateTo(0f, tween(durationMillis = 200))
        }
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
            Box(contentAlignment = Alignment.Center) {
                // The whole word, always. Only its light changes on the way in.
                Text(
                    "قيد",
                    style = wordStyle,
                    color = colors.text,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .graphicsLayer { alpha = word.value }
                        .testTag("splash-word")
                )
                // A single glint crosses the finished word, after the rule is drawn.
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

            // The mint rule, drawn from its right end leftwards under the finished word, the pen tip
            // riding the ink. The rule is decoration: the word above it never waits for it.
            Box(
                Modifier
                    .width(150.dp)
                    .height(18.dp)
                    .drawBehind {
                        val cy = size.height / 2f
                        val thickness = 2.dp.toPx()
                        val tip = size.width * (1f - rule.value)
                        val ink = colors.mint.copy(alpha = 0.85f)
                        if (rule.value >= 0.999f) {
                            drawLine(
                                color = ink,
                                start = Offset(0f, cy),
                                end = Offset(size.width, cy),
                                strokeWidth = thickness,
                                cap = StrokeCap.Round
                            )
                        } else {
                            clipRect(left = tip, top = 0f, right = size.width, bottom = size.height) {
                                drawLine(
                                    color = ink,
                                    start = Offset(0f, cy),
                                    end = Offset(size.width, cy),
                                    strokeWidth = thickness,
                                    cap = StrokeCap.Round
                                )
                            }
                            if (pen.value > 0.01f) {
                                val at = Offset(tip, cy)
                                val glow = 26.dp.toPx()
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        listOf(colors.mint.copy(alpha = 0.30f * pen.value), Color.Transparent),
                                        center = at,
                                        radius = glow
                                    ),
                                    radius = glow,
                                    center = at
                                )
                                drawCircle(colors.mint.copy(alpha = pen.value), radius = 4.dp.toPx(), center = at)
                            }
                        }
                    }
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

/** How long the finished opening sits still, counted from the moment its last element arrived. */
private const val HOLD_MS = 1_700L
