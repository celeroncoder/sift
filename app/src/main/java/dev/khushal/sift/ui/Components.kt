package dev.khushal.sift.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.ripple
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Press feedback for anything tappable: a quick, ease-out scale plus the platform's Material ripple.
 * Pass the visual's [shape] so the ripple stays inside it. When the 48dp touch area is bigger than
 * the visual (chips, icon buttons), set [ripple] = false and draw it on the visual with
 * `Modifier.indication(source, ripple())`, sharing [interactionSource].
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.press(
    enabled: Boolean = true,
    scale: Float = 0.97f,
    onLongClick: (() -> Unit)? = null,
    shape: Shape? = null,
    ripple: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) scale else 1f, tween(140, easing = FastOutSlowInEasing), label = "press")
    graphicsLayer { scaleX = s; scaleY = s }
        .then(if (shape != null) Modifier.clip(shape) else Modifier)
        .combinedClickable(
            interactionSource = source,
            indication = if (ripple) ripple() else null,
            enabled = enabled,
            onLongClick = onLongClick,
            onClick = onClick,
        )
}

@Composable
fun T(
    text: String,
    style: TextStyle,
    color: Color = Sift.colors.text,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
) {
    BasicText(text, modifier, style.copy(color = color), maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

@Composable
fun Icon(icon: ImageVector, tint: Color = Sift.colors.text, size: Dp = 20.dp, modifier: Modifier = Modifier) {
    Image(icon, contentDescription = null, modifier = modifier.size(size), colorFilter = ColorFilter.tint(tint))
}

/** Translucent neutral fill for controls ("glass"), and its selected strength. */
@Composable
fun glass(selected: Boolean = false): Color = Sift.colors.text.copy(alpha = if (selected) 0.13f else 0.06f)

/** Round icon control: 44dp visual, 48dp touch area. */
@Composable
fun IconButton(icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier, filled: Boolean = true, tint: Color = Sift.colors.text) {
    val source = remember { MutableInteractionSource() }
    Box(
        modifier.size(Space.touch).press(scale = 0.92f, ripple = false, interactionSource = source, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(if (filled) glass() else Color.Transparent).indication(source, ripple()),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, tint, 20.dp) }
    }
}

/** Pill button, 48dp tall. Use `primary` for the one main action on a screen; everything else is neutral. */
@Composable
fun Button(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val c = Sift.colors
    val bg = if (primary) c.accent else glass(selected = true)
    val fg = if (primary) c.onAccent else c.text
    Row(
        modifier
            .press(enabled = enabled, shape = CircleShape, onClick = onClick)
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .heightIn(min = Space.touch)
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, fg, 18.dp)
            Spacer(Modifier.width(8.dp))
        }
        T(text, Sift.type.label, fg)
    }
}

/** A tag colour dot. */
@Composable
fun Dot(color: Color, size: Dp = 8.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(color))
}

/** A tag as a quiet label: coloured dot, neutral text. */
@Composable
fun TagPill(name: String, color: Color, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Row(
        modifier
            .then(if (onClick != null) Modifier.press(shape = CircleShape, onClick = onClick) else Modifier)
            .clip(CircleShape)
            .background(glass())
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Dot(color, 6.dp)
        Spacer(Modifier.width(8.dp))
        T(name, Sift.type.caption, Sift.colors.muted)
    }
}

/**
 * Filter pill: 36dp visual inside a 48dp touch row. Resting = neutral glass; selected = inverted
 * (label colour fill, page-colour text), so the active filter reads at a glance. Never brand colour.
 */
@Composable
fun Chip(label: String, selected: Boolean, onClick: () -> Unit, dot: Color? = null, count: Int = 0) {
    val c = Sift.colors
    val haptic = LocalHapticFeedback.current
    val bg by animateColorAsState(if (selected) c.text else glass(), tween(150), label = "chipBg")
    val fg by animateColorAsState(if (selected) c.bg else c.text, tween(150), label = "chipFg")
    val source = remember { MutableInteractionSource() }
    Box(
        Modifier.heightIn(min = Space.touch)
            .press(ripple = false, interactionSource = source) { if (!selected) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.height(Space.control).clip(CircleShape).background(bg).indication(source, ripple()).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (dot != null) {
                Dot(dot, 7.dp)
                Spacer(Modifier.width(8.dp))
            }
            T(label, Sift.type.label, fg)
            if (count > 0) {
                Spacer(Modifier.width(8.dp))
                T(if (count > 99) "99+" else count.toString(), Sift.type.caption, fg.copy(alpha = 0.55f))
            }
        }
    }
}

/** One destination in [NavBar]. */
class NavItem(val icon: ImageVector, val label: String, val selected: Boolean, val onClick: () -> Unit)

/**
 * Floating bottom bar: a raised pill of icon tabs, the current one on a neutral glass pill. 64dp tall,
 * each tab a 48dp+ touch target. Sits above the gesture bar with a 12dp margin.
 */
@Composable
fun NavBar(items: List<NavItem>, modifier: Modifier = Modifier) {
    val c = Sift.colors
    val haptic = LocalHapticFeedback.current
    Row(
        modifier.height(64.dp)
            .shadow(16.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.10f), spotColor = Color.Black.copy(alpha = 0.18f))
            .clip(CircleShape)
            .background(if (c.dark) c.surfaceHi else c.surface)
            .border(1.dp, c.line, CircleShape)
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { item ->
            val bg by animateColorAsState(if (item.selected) glass(selected = true) else Color.Transparent, tween(150), label = "navBg")
            Box(
                Modifier.weight(1f).fillMaxHeight()
                    .semantics { contentDescription = item.label; role = Role.Tab; selected = item.selected }
                    .press(shape = CircleShape) {
                        if (!item.selected) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        item.onClick()
                    }
                    .background(bg, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(item.icon, if (item.selected) c.text else c.muted, 22.dp) }
        }
    }
}

/** The floating "new message" button beside [NavBar]: the screen's one accent-filled action. */
@Composable
fun ComposeFab(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = Sift.colors
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier.size(64.dp)
            .shadow(16.dp, shape, ambientColor = Color.Black.copy(alpha = 0.10f), spotColor = Color.Black.copy(alpha = 0.18f))
            .semantics { contentDescription = "New message"; role = Role.Button }
            .press(scale = 0.94f, shape = shape, onClick = onClick)
            .background(c.accent, shape),
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.SquarePen, c.onAccent, 22.dp) }
}

/** On/off: the platform's Material 3 switch, in Sift's colours. */
@Composable
fun Toggle(checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = Sift.colors
    val haptic = LocalHapticFeedback.current
    Switch(
        checked = checked,
        onCheckedChange = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onChange(it) },
        thumbContent = if (checked) { { Icon(Icons.Check, c.accent, 14.dp) } } else null,
        colors = SwitchDefaults.colors(
            checkedThumbColor = c.onAccent,
            checkedTrackColor = c.accent,
            checkedBorderColor = c.accent,
            uncheckedThumbColor = c.muted,
            uncheckedTrackColor = glass(),
            uncheckedBorderColor = c.faint,
        ),
    )
}

@Composable
fun Field(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    secret: Boolean = false,
    leading: ImageVector? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    minLines: Int = 1,
    multiline: Boolean = minLines > 1,
) {
    val c = Sift.colors
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = !multiline,
        minLines = minLines,
        maxLines = if (multiline) 6 else 1,
        textStyle = Sift.type.body.copy(color = c.text),
        cursorBrush = SolidColor(c.text),
        keyboardOptions = keyboardOptions,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        modifier = modifier,
        decorationBox = { inner ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = Space.touch).clip(RoundedCornerShape(24.dp)).background(glass()).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = if (!multiline || minLines == 1) Alignment.CenterVertically else Alignment.Top,
            ) {
                if (leading != null) {
                    Icon(leading, c.muted, 18.dp)
                    Spacer(Modifier.width(12.dp))
                }
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) T(placeholder, Sift.type.body, c.faint, maxLines = 1)
                    inner()
                }
            }
        },
    )
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, bottom: Dp = 8.dp) {
    // Sentence case, lined up with the text inside the card below it.
    T(text, Sift.type.label, Sift.colors.muted, modifier.padding(start = 16.dp, bottom = bottom))
}

/** A rounded group of rows, iOS-settings style but flatter. */
@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Sift.colors.surface), content = content)
}

@Composable
fun Hairline(start: Dp = 16.dp) {
    Box(Modifier.padding(start = start).fillMaxWidth().height(1.dp).background(Sift.colors.line))
}

@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val c = Sift.colors
    Row(Modifier.fillMaxWidth().height(40.dp).clip(CircleShape).background(glass()).padding(4.dp)) {
        options.forEachIndexed { i, o ->
            val bg by animateColorAsState(if (i == selected) c.surface else Color.Transparent, tween(150), label = "seg")
            Box(
                Modifier.weight(1f).fillMaxHeight().press(shape = CircleShape) { onSelect(i) }.clip(CircleShape).background(bg),
                contentAlignment = Alignment.Center,
            ) { T(o, Sift.type.label, if (i == selected) c.text else c.muted) }
        }
    }
}

/** Bottom sheet built from foundation pieces: scrim fade + slide up. */
@Composable
fun BoxScope.Sheet(visible: Boolean, onDismiss: () -> Unit, tall: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val c = Sift.colors
    BackHandler(visible, onDismiss)
    AnimatedVisibility(visible, enter = fadeIn(tween(200)), exit = fadeOut(tween(160))) {
        Box(
            Modifier.fillMaxSize().background(c.scrim)
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        )
    }
    AnimatedVisibility(
        visible,
        modifier = Modifier.align(Alignment.BottomCenter),
        enter = slideInVertically(tween(300, easing = FastOutSlowInEasing)) { it },
        exit = slideOutVertically(tween(200)) { it },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .then(if (tall) Modifier.fillMaxHeight(0.92f) else Modifier)
                .clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
                // Tall drawers hold grouped cards, so they use the page colour and the cards stand out.
                .background(if (tall) c.bg else c.surface)
                .clickable(remember { MutableInteractionSource() }, indication = null) {}
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(top = 12.dp, bottom = 16.dp),
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).size(36.dp, 4.dp).clip(CircleShape).background(c.line))
            Spacer(Modifier.height(16.dp))
            content()
        }
    }
}

/** Initials (or a person glyph for bare numbers) on a neutral disc with a hairline ring. */
@Composable
fun Avatar(name: String, color: Color, size: Dp = Space.avatar) {
    val c = Sift.colors
    val n = name.trim()
    val number = n.startsWith("+") || n.firstOrNull()?.isDigit() == true
    val words = n.split(Regex("\\s+")).filter { it.isNotEmpty() && it[0].isLetterOrDigit() }
    val initials = when {
        words.size >= 2 -> "${words[0][0]}${words[1][0]}"
        words.size == 1 -> words[0].take(2)
        else -> "?"
    }.uppercase()
    Box(
        Modifier.size(size).clip(CircleShape).background(glass(selected = true)).border(1.dp, c.line, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (number) Icon(Icons.User, c.muted, size * 0.45f)
        else T(initials, if (size > 40.dp) Sift.type.bodyStrong else Sift.type.caption, c.muted)
    }
}

/**
 * Fades the edges a list can still scroll toward, so it's clear there's more.
 * [reverse] is for reverse-layout lists (the conversation view).
 */
fun Modifier.fadingEdges(state: ScrollableState, reverse: Boolean = false, edge: Dp = 28.dp): Modifier = composed {
    val showTop = if (reverse) state.canScrollForward else state.canScrollBackward
    val showBottom = if (reverse) state.canScrollBackward else state.canScrollForward
    val top by animateFloatAsState(if (showTop) 1f else 0f, tween(150), label = "fadeTop")
    val bottom by animateFloatAsState(if (showBottom) 1f else 0f, tween(150), label = "fadeBottom")
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val h = edge.toPx().coerceAtMost(size.height / 3)
        if (top > 0f) drawRect(
            Brush.verticalGradient(listOf(Color.Black.copy(alpha = 1 - top), Color.Black), startY = 0f, endY = h),
            size = Size(size.width, h), blendMode = BlendMode.DstIn,
        )
        if (bottom > 0f) drawRect(
            Brush.verticalGradient(listOf(Color.Black, Color.Black.copy(alpha = 1 - bottom)), startY = size.height - h, endY = size.height),
            topLeft = Offset(0f, size.height - h), size = Size(size.width, h), blendMode = BlendMode.DstIn,
        )
    }
}

/** Horizontal version of [fadingEdges], for chip rows. */
fun Modifier.fadingEdgesX(state: ScrollableState, edge: Dp = 24.dp): Modifier = composed {
    val start by animateFloatAsState(if (state.canScrollBackward) 1f else 0f, tween(150), label = "fadeStart")
    val end by animateFloatAsState(if (state.canScrollForward) 1f else 0f, tween(150), label = "fadeEnd")
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val w = edge.toPx()
        if (start > 0f) drawRect(
            Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 1 - start), Color.Black), startX = 0f, endX = w),
            size = Size(w, size.height), blendMode = BlendMode.DstIn,
        )
        if (end > 0f) drawRect(
            Brush.horizontalGradient(listOf(Color.Black, Color.Black.copy(alpha = 1 - end)), startX = size.width - w, endX = size.width),
            topLeft = Offset(size.width - w, 0f), size = Size(w, size.height), blendMode = BlendMode.DstIn,
        )
    }
}

@Composable
fun PulseDot(color: Color = Sift.colors.accent, size: Dp = 7.dp) {
    val a by rememberInfiniteTransition(label = "pulse").animateFloat(
        0.35f, 1f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "a",
    )
    Box(Modifier.size(size).graphicsLayer { alpha = a }.clip(CircleShape).background(color))
}

/** Thin progress bar (Material 3). A null [fraction] shows an indeterminate sweep. */
@Composable
fun ProgressBar(fraction: Float?, modifier: Modifier = Modifier) {
    val c = Sift.colors
    if (fraction != null) {
        val f by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(400, easing = FastOutSlowInEasing), label = "progress")
        LinearProgressIndicator(progress = { f }, modifier = modifier.fillMaxWidth(), color = c.accent, trackColor = c.line)
    } else {
        LinearProgressIndicator(modifier = modifier.fillMaxWidth(), color = c.accent, trackColor = c.line)
    }
}

/** Small circular spinner (Material 3). */
@Composable
fun Spinner(size: Dp = 16.dp, color: Color = Sift.colors.text) {
    CircularProgressIndicator(Modifier.size(size), color = color, strokeWidth = size * 0.14f, trackColor = Color.Transparent, strokeCap = androidx.compose.ui.graphics.StrokeCap.Round)
}

/**
 * A conversation's picture: the contact photo for people, the company logo for businesses,
 * initials otherwise. Images load off the main thread and are cached.
 */
@Composable
fun SenderAvatar(name: String, color: Color, address: String, domain: String?, size: Dp = Space.avatar) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val business = dev.khushal.sift.ingest.Logos.isBusiness(address)
    val key = if (business) domain?.takeIf { it.isNotBlank() }?.let { "d:$it" } else dev.khushal.sift.classify.Senders.phoneKey(address)?.let { "c:$it" }
    var image by androidx.compose.runtime.remember(key) { androidx.compose.runtime.mutableStateOf(key?.let { dev.khushal.sift.ingest.Logos.cached(it) }) }
    androidx.compose.runtime.LaunchedEffect(key) {
        if (image == null && key != null) {
            image = if (business) dev.khushal.sift.ingest.Logos.logo(ctx, domain!!) else dev.khushal.sift.ingest.Logos.contactPhoto(ctx, address)
        }
    }
    val bmp = image
    if (bmp == null) {
        Avatar(name, color, size)
        return
    }
    val bitmap = androidx.compose.runtime.remember(bmp) { bmp.asImageBitmap() }
    Box(
        Modifier.size(size).clip(CircleShape).background(if (business) Color.White else Sift.colors.surfaceHi).border(1.dp, Sift.colors.line, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            bitmap, contentDescription = null,
            contentScale = if (business) androidx.compose.ui.layout.ContentScale.Fit else androidx.compose.ui.layout.ContentScale.Crop,
            modifier = if (business) Modifier.size(size * 0.66f) else Modifier.size(size),
        )
    }
}

/**
 * Background work, at a glance: a progress ring beside search. Tap for the list of jobs.
 * Hidden when nothing is running.
 */
@Composable
fun ActivityButton(vm: dev.khushal.sift.AppViewModel) {
    val c = Sift.colors
    val tasks by vm.activity.collectAsStateWithLifecycle()
    val fractions = tasks.mapNotNull { it.fraction }
    val overall = if (fractions.isEmpty()) null else fractions.average().toFloat()
    val shown by animateFloatAsState(overall ?: 0f, tween(400, easing = FastOutSlowInEasing), label = "ring")
    AnimatedVisibility(tasks.isNotEmpty(), enter = androidx.compose.animation.scaleIn(tween(200)) + fadeIn(tween(150)), exit = androidx.compose.animation.scaleOut(tween(150)) + fadeOut(tween(120))) {
        Box(
            Modifier.padding(end = 8.dp).press(scale = 0.92f, shape = CircleShape) { vm.sheet = dev.khushal.sift.SheetState.Activity }
                .size(44.dp).clip(CircleShape).background(glass()),
            contentAlignment = Alignment.Center,
        ) {
            if (overall != null) {
                CircularProgressIndicator(progress = { shown }, modifier = Modifier.size(24.dp), color = c.accent, trackColor = c.line, strokeWidth = 3.dp)
            } else {
                CircularProgressIndicator(Modifier.size(24.dp), color = c.accent, trackColor = c.line, strokeWidth = 3.dp)
            }
            if (tasks.size > 1) {
                T(tasks.size.toString(), Sift.type.caption, c.text)
            }
        }
    }
}

/** Thin progress line for the bottom edge of a top bar while anything runs. */
@Composable
fun ActivityLine(vm: dev.khushal.sift.AppViewModel) {
    val tasks by vm.activity.collectAsStateWithLifecycle()
    val fractions = tasks.mapNotNull { it.fraction }
    AnimatedVisibility(tasks.isNotEmpty(), enter = fadeIn(tween(200)), exit = fadeOut(tween(300))) {
        ProgressBar(if (fractions.isEmpty()) null else fractions.average().toFloat(), Modifier.padding(horizontal = 24.dp, vertical = 2.dp))
    }
}

/**
 * A row that shows its current value on the right with an up/down chevron, and opens a small
 * menu of choices in place (no extra screen). Use for "pick one of a few" settings.
 */
@Composable
fun PickerRow(
    title: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    icon: ImageVector? = null,
) {
    val c = Sift.colors
    var open by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    Row(
        Modifier.fillMaxWidth().press(scale = 0.99f) { open = true }.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) { Icon(icon, c.muted, 18.dp) }
            Spacer(Modifier.width(12.dp))
        }
        T(title, Sift.type.label, modifier = Modifier.weight(1f), maxLines = 1)
        Spacer(Modifier.width(12.dp))
        // The menu anchors to the value, so it opens under it, lined up with the right edge.
        Box {
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(options.firstOrNull { it.first == selected }?.second ?: "", Sift.type.body, c.muted, maxLines = 1)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.UpDown, c.faint, 16.dp)
            }
            DropdownMenu(
                expanded = open,
                onDismissRequest = { open = false },
                modifier = Modifier.widthIn(min = 200.dp),
                offset = androidx.compose.ui.unit.DpOffset(0.dp, 8.dp),
                shape = RoundedCornerShape(16.dp),
                containerColor = c.surfaceHi,
                shadowElevation = 8.dp,
            ) {
                options.forEach { (key, label) ->
                    DropdownMenuItem(
                        text = { T(label, Sift.type.body) },
                        trailingIcon = if (key == selected) { { Icon(Icons.Check, c.text, 16.dp) } } else null,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            open = false
                            onSelect(key)
                        },
                    )
                }
            }
        }
    }
}

/** Header for a tall drawer: round back/close button, centred title. */
@Composable
fun DrawerHeader(title: String, onBack: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(Space.touch), contentAlignment = Alignment.Center) {
        IconButton(Icons.Back, onBack, Modifier.align(Alignment.CenterStart))
        T(title, Sift.type.heading, maxLines = 1, modifier = Modifier.padding(horizontal = 56.dp))
    }
}

