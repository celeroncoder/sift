package dev.khushal.sift.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs

class SwipeAction(val icon: ImageVector, val label: String, val color: Color, val dismisses: Boolean, val run: () -> Unit)

/**
 * Swipe a row left or right to act on it. Past the threshold the action "arms" (haptic tick,
 * icon pops); letting go runs it. [SwipeAction.dismisses] slides the row away first (archive),
 * otherwise it springs back (mark read).
 */
@Composable
fun SwipeRow(start: SwipeAction?, end: SwipeAction?, content: @Composable () -> Unit) {
    val c = Sift.colors
    // Tracked synchronously while dragging so fast flicks never read a stale position;
    // only the settle (snap back or slide away) is animated.
    var x by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var width by remember { mutableIntStateOf(1) }
    var armed by remember { mutableStateOf(false) }
    val threshold = width * 0.28f
    // The gesture handler outlives recompositions; read the latest actions through these.
    val currentStart by rememberUpdatedState(start)
    val currentEnd by rememberUpdatedState(end)
    val o = x
    val action = if (o > 0) start else if (o < 0) end else null
    val iconScale by animateFloatAsState(if (armed) 1.15f else 0.8f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), label = "swipeIcon")

    Box(Modifier.fillMaxWidth().onSizeChanged { width = it.width }) {
        if (action != null) {
            val progress = (abs(o) / threshold).coerceIn(0f, 1f)
            Box(
                Modifier.matchParentSize().background(action.color.copy(alpha = 0.10f + 0.22f * progress)).padding(horizontal = 28.dp),
                contentAlignment = if (o > 0) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.graphicsLayer { scaleX = iconScale; scaleY = iconScale; alpha = 0.4f + 0.6f * progress },
                ) {
                    Icon(action.icon, ink(action.color), 22.dp)
                    T(action.label, Sift.type.caption, ink(action.color))
                }
            }
        }
        Box(
            Modifier
                .graphicsLayer { translationX = o }
                .background(c.bg)
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            val from = x
                            val a = if (from > 0) currentStart else currentEnd
                            val fire = a != null && abs(from) >= threshold
                            armed = false
                            scope.launch {
                                if (fire && a!!.dismisses) {
                                    animate(from, if (from > 0) width.toFloat() else -width.toFloat(), animationSpec = tween(180, easing = FastOutSlowInEasing)) { v, _ -> x = v }
                                    a.run()
                                    x = 0f
                                } else {
                                    if (fire) a!!.run()
                                    animate(from, 0f, animationSpec = spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow)) { v, _ -> x = v }
                                }
                            }
                        },
                        onDragCancel = {
                            val from = x
                            armed = false
                            scope.launch { animate(from, 0f, animationSpec = spring()) { v, _ -> x = v } }
                        },
                    ) { change, drag ->
                        val next = x + drag
                        // Only swipe toward a side that has an action; resist past the threshold.
                        if ((next > 0 && currentStart == null) || (next < 0 && currentEnd == null)) return@detectHorizontalDragGestures
                        change.consume()
                        val resisted = if (abs(next) > threshold * 1.6f) x + drag * 0.35f else next
                        x = resisted
                        val nowArmed = abs(resisted) >= threshold
                        if (nowArmed != armed) {
                            armed = nowArmed
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
                },
        ) { content() }
    }
}

/** The top bar surface: its own color, rounded at the bottom, behind the status bar. */
@Composable
fun TopBar(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
            .background(Sift.colors.chrome)
            .statusBarsPadding()
            .padding(bottom = 4.dp),
        content = content,
    )
}

/** Large title header for a top-level screen: 32 title (optional caption under it), round actions on the right. */
@Composable
fun LargeTitle(
    title: String,
    subtitle: String? = null,
    titleModifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().padding(start = Space.gutter, end = 12.dp, top = 16.dp, bottom = 4.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Column(Modifier.weight(1f)) {
            T(title, Sift.type.display, maxLines = 1, modifier = titleModifier)
            if (subtitle != null) T(subtitle, Sift.type.caption, Sift.colors.muted, maxLines = 1)
        }
        Row(verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/** Sub-screen header: back (and optional actions) on one row, the large left-aligned title under it. */
@Composable
fun ColumnScope.ScreenHeader(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        IconButton(Icons.Back, onBack, Modifier.align(Alignment.CenterStart))
        T(title, Sift.type.heading, maxLines = 1, modifier = Modifier.padding(horizontal = 64.dp))
        Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/** "Archived Swiggy · Undo", slides up for a few seconds after an action. */
@Composable
fun UndoBar(label: String?, onUndo: () -> Unit, modifier: Modifier = Modifier) {
    val c = Sift.colors
    var last by remember { mutableStateOf("") }
    if (label != null) last = label
    AnimatedVisibility(
        label != null, modifier = modifier,
        enter = slideInVertically(tween(240, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(180)),
        exit = slideOutVertically(tween(180)) { it } + fadeOut(tween(140)),
    ) {
        // The platform's Material 3 snackbar: inverse colours, so it reads as system feedback.
        // Like Material's inversePrimary: the accent pushed toward the snackbar's contrast.
        val action = androidx.compose.ui.graphics.lerp(c.accent, if (c.dark) Color.Black else Color.White, if (c.dark) 0.45f else 0.3f)
        androidx.compose.material3.Snackbar(
            Modifier.padding(horizontal = 20.dp, vertical = 6.dp).widthIn(max = 420.dp).fillMaxWidth(),
            shape = CircleShape,
            containerColor = c.text,
            contentColor = c.bg,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(last, Sift.type.label, c.bg, Modifier.weight(1f).padding(start = 8.dp), maxLines = 1)
                androidx.compose.material3.TextButton(onClick = onUndo, shape = CircleShape) {
                    T("Undo", Sift.type.bodyStrong, action)
                }
            }
        }
    }
}
