package dev.khushal.sift.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The Sift mark: two overlapping speech bubbles. The back bubble is solid [SiftColors.accent2];
 * the front one is a glassy [SiftColors.accent] gradient with a soft top gloss, so the back
 * bubble shows through it. Paths are on a 24×24 grid and shared with the launcher icons.
 */
object LogoPaths {
    const val FRONT =
        "M10.5,3.5C15.5,3.5 19,6.4 19,10C19,13.6 15.5,16.5 10.5,16.5L9.4,16.5C8.2,17.7 6.4,18.6 4.4,18.9" +
            "C5.1,17.9 5.4,16.9 5.3,15.9C3.3,14.6 2,12.4 2,10C2,6.4 5.5,3.5 10.5,3.5Z"
    const val BACK =
        "M15.2,8.6C19,8.6 22,11 22,14C22,15.8 21,17.3 19.5,18.3C19.5,19.2 19.9,20.1 20.5,20.8" +
            "C19,20.6 17.6,20 16.6,19.3L15.2,19.4C11.4,19.4 8.4,17 8.4,14C8.4,11 11.4,8.6 15.2,8.6Z"
}

@Composable
fun LogoGlyph(size: Dp, front: Color, back: Color, modifier: Modifier = Modifier) {
    val frontPath = remember { PathParser().parsePathString(LogoPaths.FRONT).toPath() }
    val backPath = remember { PathParser().parsePathString(LogoPaths.BACK).toPath() }
    Canvas(modifier.size(size)) {
        scale(this.size.width / 24f, pivot = Offset.Zero) {
            drawPath(backPath, Brush.verticalGradient(listOf(lerp(back, Color.White, 0.25f), back), startY = 8.6f, endY = 20.8f))
            // Glass: mostly opaque so it reads on any tile, light enough to hint at the bubble behind.
            drawPath(frontPath, Brush.verticalGradient(listOf(lerp(front, Color.White, 0.35f), front), startY = 3.5f, endY = 18.9f), alpha = 0.92f)
            clipPath(frontPath) {
                drawOval(
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0f)), startY = 3f, endY = 10f),
                    topLeft = Offset(4f, 3.8f), size = androidx.compose.ui.geometry.Size(13f, 6.5f),
                )
            }
            drawPath(frontPath, Color.White.copy(alpha = 0.35f), style = Stroke(0.35f))
        }
    }
}

/** The mark on its tile, colored by the current theme. */
@Composable
fun LogoMark(size: Dp = 64.dp, modifier: Modifier = Modifier) {
    val c = Sift.colors
    val shape = RoundedCornerShape(size * 0.28f)
    Box(
        modifier.size(size).clip(shape)
            .background(Brush.verticalGradient(listOf(lerp(c.chrome, c.surfaceHi, 0.6f), c.chrome)))
            .border(1.dp, c.line, shape),
        contentAlignment = Alignment.Center,
    ) { LogoGlyph(size * 0.72f, c.accent, c.accent2) }
}
