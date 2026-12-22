package dev.ilamparithi.aournalpp.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ilamparithi.aournalpp.ui.animation.LocalMotionPreferences
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

private val M3SlideBackEasing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)

/**
 * Interactive Text component that displays single-line text with ellipsis by default.
 * When hovered or triggered externally (e.g. from thumbnail touches):
 * 1. Measures full unconstrained text width inside layout so NO glyphs are clipped.
 * 2. Smoothly runs forward at steady velocity for the complete text length.
 * 3. Pauses at the end so the entire name is easily readable.
 * 4. Animates BACK to the starting position using a quick Material 3 easing slide.
 * 5. Resets to default resting ellipsis.
 *
 * Idle cards avoid allocating Animatable, TextMeasurer, or animation CoroutineScopes.
 */
@Composable
fun InteractiveMarqueeText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    fontWeight: FontWeight? = null,
    color: Color = Color.Unspecified,
    textAlign: TextAlign? = null,
    minWidth: Dp = Dp.Unspecified,
    maxWidth: Dp = Dp.Unspecified,
    externalTrigger: Any? = null
) {
    val reduceMotion = LocalMotionPreferences.current.reduceAnimations
    var isInteracted by remember { mutableStateOf(false) }
    val currentReduceMotion by rememberUpdatedState(reduceMotion)
    val currentExternalTrigger by rememberUpdatedState(externalTrigger)

    if (externalTrigger != null) {
        LaunchedEffect(externalTrigger) {
            if (currentExternalTrigger != 0L && currentExternalTrigger != false && !isInteracted && !currentReduceMotion) {
                isInteracted = true
            }
        }
    }

    val widthModifier = when {
        minWidth != Dp.Unspecified && maxWidth != Dp.Unspecified -> Modifier.widthIn(min = minWidth, max = maxWidth)
        minWidth != Dp.Unspecified -> Modifier.widthIn(min = minWidth)
        maxWidth != Dp.Unspecified -> Modifier.widthIn(max = maxWidth)
        else -> Modifier
    }

    if (!isInteracted) {
        Text(
            text = text,
            style = style,
            fontWeight = fontWeight,
            color = color,
            textAlign = textAlign,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            softWrap = false,
            modifier = modifier
                .then(widthModifier)
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            if (event.type == PointerEventType.Enter &&
                                event.changes.none { it.pressed } &&
                                !currentReduceMotion
                            ) {
                                isInteracted = true
                            }
                        }
                    }
                }
        )
    } else {
        ActiveMarqueeText(
            text = text,
            modifier = modifier.then(widthModifier),
            style = style,
            fontWeight = fontWeight,
            color = color,
            textAlign = textAlign,
            onFinished = { isInteracted = false }
        )
    }
}

@Composable
private fun ActiveMarqueeText(
    text: String,
    modifier: Modifier,
    style: TextStyle,
    fontWeight: FontWeight?,
    color: Color,
    textAlign: TextAlign?,
    onFinished: () -> Unit
) {
    val density = LocalDensity.current
    val animOffset = remember { Animatable(0f) }
    var containerWidthPx by remember { mutableIntStateOf(-1) }
    var contentWidthPx by remember { mutableIntStateOf(-1) }

    LaunchedEffect(text, containerWidthPx, contentWidthPx) {
        if (containerWidthPx < 0 || contentWidthPx < 0) return@LaunchedEffect
        val maxScrollPx = (contentWidthPx - containerWidthPx).coerceAtLeast(0)
        if (maxScrollPx <= 0) {
            onFinished()
            return@LaunchedEffect
        }
        try {
            val scrollDistanceDp = with(density) { maxScrollPx.toDp().value }
            val forwardDurationMs = ((scrollDistanceDp / 50f) * 1000f).toInt().coerceAtLeast(100)

            animOffset.snapTo(0f)
            animOffset.animateTo(
                targetValue = maxScrollPx.toFloat(),
                animationSpec = tween(durationMillis = forwardDurationMs, easing = LinearEasing)
            )
            delay(1500.milliseconds)
            animOffset.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 420, easing = M3SlideBackEasing)
            )
            delay(100.milliseconds)
        } finally {
            onFinished()
        }
    }

    Box(
        modifier = modifier
            .clipToBounds()
            .onSizeChanged { size ->
                if (containerWidthPx != size.width) {
                    containerWidthPx = size.width
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text = text,
            style = style,
            fontWeight = fontWeight,
            color = color,
            textAlign = textAlign,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.layout { measurable, constraints ->
                val placeable = measurable.measure(
                    constraints.copy(
                        minWidth = 0,
                        maxWidth = Constraints.Infinity
                    )
                )
                if (contentWidthPx != placeable.width) {
                    contentWidthPx = placeable.width
                }
                layout(constraints.maxWidth, placeable.height) {
                    placeable.placeRelative(-animOffset.value.toInt(), 0)
                }
            }
        )
    }
}
