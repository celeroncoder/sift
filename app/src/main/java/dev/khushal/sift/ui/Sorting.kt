package dev.khushal.sift.ui

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.khushal.sift.data.DefaultTags
import kotlin.math.PI
import kotlin.math.sin

/** True when the user turned animations off (Settings → Accessibility → Remove animations). */
fun animationsOff(context: Context): Boolean =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

private class Grain(val color: Color, val keep: Boolean, val startX: Float, val side: Float)

/**
 * The app's verb, acted out: messages fall into the sieve. Personal, transactions and
 * OTPs drop through; promotions and spam bounce off the rim and fade.
 */
@Composable
fun SiftAnimation(modifier: Modifier = Modifier) {
    val c = Sift.colors
    val still = animationsOff(LocalContext.current)
    val grains = remember {
        val spec = DefaultTags.specs.associateBy { it.key }
        fun col(k: String) = Color(spec.getValue(k).color)
        listOf(
            Grain(col("personal"), true, -22f, 0f),
            Grain(col("promotions"), false, 18f, 1f),
            Grain(col("transactions"), true, -6f, 0f),
            Grain(col("spam"), false, -26f, -1f),
            Grain(col("otp"), true, 12f, 0f),
            Grain(col("promotions"), false, 24f, 1f),
        )
    }
    // A linear clock drives the loop; each grain applies its own easing below.
    val clock by rememberInfiniteTransition(label = "sift").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
        label = "clock",
    )
    // The sieve gives a small nudge each time a message passes through.
    val nudge = if (still) 0f else grains.indices.filter { grains[it].keep }.maxOf { i ->
        val p = (clock + i / grains.size.toFloat()) % 1f
        if (p in 0.40f..0.50f) sin((p - 0.40f) / 0.10f * PI).toFloat() else 0f
    }

    Box(modifier.size(180.dp, 260.dp), contentAlignment = Alignment.Center) {
        if (!still) {
            Canvas(Modifier.size(180.dp, 260.dp)) {
                val cx = size.width / 2
                val tileTop = size.height / 2 - 32.dp.toPx()
                val tileBottom = size.height / 2 + 32.dp.toPx()
                val r = 5.dp.toPx()
                grains.forEachIndexed { i, g ->
                    val p = (clock + i / grains.size.toFloat()) % 1f
                    var alpha = 1f
                    val pos: Offset? = when {
                        // Fall, accelerating like it has weight.
                        p < 0.42f -> {
                            val q = p / 0.42f
                            val e = q * q
                            alpha = (p / 0.08f).coerceAtMost(1f)
                            val endY = if (g.keep) tileTop + 12.dp.toPx() else tileTop - 4.dp.toPx()
                            Offset(cx + g.startX.dp.toPx() * (1 - e), -r + (endY + r) * e)
                        }
                        // Kept: hidden inside the sieve, then out the bottom.
                        g.keep && p < 0.55f -> null
                        g.keep -> {
                            val q = (p - 0.55f) / 0.45f
                            alpha = 1 - q
                            Offset(cx, tileBottom - 8.dp.toPx() + q * q * (size.height - tileBottom + 8.dp.toPx()))
                        }
                        // Filtered: bounce off the rim and fade away.
                        p < 0.78f -> {
                            val q = (p - 0.42f) / 0.36f
                            alpha = 1 - q
                            Offset(
                                cx + g.side * q * 64.dp.toPx(),
                                tileTop - 4.dp.toPx() - sin(q * PI).toFloat() * 26.dp.toPx() + q * q * 40.dp.toPx(),
                            )
                        }
                        else -> null
                    }
                    if (pos != null) drawCircle(g.color.copy(alpha = alpha), r, pos)
                }
            }
        }
        LogoMark(
            64.dp,
            Modifier.graphicsLayer {
                val s = 1f + 0.05f * nudge
                scaleX = s; scaleY = s
            },
        )
    }
}
