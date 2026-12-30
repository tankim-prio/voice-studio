package io.github.tankimprio.audioproduction.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.tankimprio.audioproduction.R

/** Length of the opening animation (owner's decision: 3 s). */
private const val INTRO_MS = 3000

private val LogoYellow = Color(0xFFF2C14E)
private val LogoNavy = Color(0xFF172338)

// The logo drawing, in the same 108 × 108 units as the launcher icon (res/drawable/ic_launcher_foreground.xml).
private val EggPath = PathParser().parsePathString("M54,18c16,0 26,22 26,38a26,26 0,0 1,-52 0c0,-16 10,-38 26,-38z").toPath()
private val NestPath = PathParser().parsePathString("M20,70a34,18 0,0 0,68 0").toPath()
private val Bars = listOf(42f to 10f, 50f to 24f, 58f to 30f, 66f to 14f) // x, full height; centred on y = 58

/**
 * Opening animation built from the VoiceNest logo, drawn in code (no image or video files, so it adds no size):
 * the nest draws itself, the egg drops in with a small bounce, the voice bars grow, then the name fades in.
 * A tap skips it. Shown once per app start.
 */
@Composable
fun SplashIntro(onDone: () -> Unit) {
    val time = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        time.animateTo(1f, tween(INTRO_MS, easing = LinearEasing))
        onDone()
    }
    val t = time.value
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDone)
            // The whole screen fades out in the last 0.2 s.
            .alpha(1f - phase(t, 0.9f, 1f)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val pop = easeOutBack(phase(t, 0f, 0.2f))
        Canvas(Modifier.size(128.dp).graphicsLayer { scaleX = pop; scaleY = pop }) {
            val u = size.width / 108f
            drawRoundRect(LogoYellow, Offset.Zero, size, CornerRadius(26 * u))
            // Same safe-zone scale as the launcher icon.
            scale(0.72f, pivot = center) {
                scale(u, pivot = Offset.Zero) {
                    // 1. The nest draws itself from left to right.
                    val nest = phase(t, 0.1f, 0.4f)
                    if (nest > 0f) {
                        val measure = PathMeasure().apply { setPath(NestPath, false) }
                        val part = Path()
                        measure.getSegment(0f, measure.length * nest, part, true)
                        drawPath(part, LogoNavy, style = Stroke(6f, cap = StrokeCap.Round))
                    }
                    // 2. The egg drops in from above and settles with a small bounce.
                    val drop = phase(t, 0.3f, 0.6f)
                    if (drop > 0f) {
                        translate(top = -70f * (1f - easeOutBounce(drop))) { drawPath(EggPath, Color.White) }
                    }
                    // 3. The voice bars grow one after another.
                    Bars.forEachIndexed { i, (x, full) ->
                        val grow = easeOutBack(phase(t, 0.55f + i * 0.06f, 0.72f + i * 0.06f))
                        if (grow > 0f) {
                            val half = full * grow / 2
                            drawLine(LogoNavy, Offset(x, 58f - half), Offset(x, 58f + half), strokeWidth = 5f, cap = StrokeCap.Round)
                        }
                    }
                }
            }
        }
        // 4. The name rises and fades in.
        val name = phase(t, 0.6f, 0.8f)
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier
                .padding(top = 20.dp)
                .graphicsLayer { alpha = name; translationY = (1f - name) * 24f },
        )
    }
}

/** 0 before [from], 1 after [to], linear in between. */
private fun phase(t: Float, from: Float, to: Float): Float = ((t - from) / (to - from)).coerceIn(0f, 1f)

private fun easeOutBack(x: Float): Float {
    if (x <= 0f) return 0f
    val c1 = 1.70158f
    val c3 = c1 + 1f
    val p = x - 1f
    return 1f + c3 * p * p * p + c1 * p * p
}

private fun easeOutBounce(x: Float): Float {
    val n1 = 7.5625f
    val d1 = 2.75f
    return when {
        x < 1f / d1 -> n1 * x * x
        x < 2f / d1 -> { val p = x - 1.5f / d1; n1 * p * p + 0.75f }
        x < 2.5f / d1 -> { val p = x - 2.25f / d1; n1 * p * p + 0.9375f }
        else -> { val p = x - 2.625f / d1; n1 * p * p + 0.984375f }
    }
}
