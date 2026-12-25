package dev.ilamparithi.aournalpp.ui.animation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.ilamparithi.aournalpp.ui.animation.M3Transitions.AnchorEdge
import dev.ilamparithi.aournalpp.ui.animation.M3Transitions.VerticalExpandSpec
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Single reusable Material 3 in-bounds vertical-expand container shared by
 * dropdown menus, exposed dropdowns, snackbars, in-app toasts, and dialogs.
 *
 * Architecture (zero WindowManager jitter, zero side-flipping, single composition):
 * - Composes [content] **once** at its full natural `(width x fullHeight)` from frame 0, so
 *   `PopupPositionProvider` always picks the true final side BEFORE frame 1 and Android
 *   `PopupWindow` / `DialogWindow` never resizes mid-animation.
 * - Clips the container, background fill, optional border, and elevation shadow using an
 *   animated GPU `graphicsLayer` [RoundRect] shape at `targetHeight = fullHeight * heightFraction`
 *   — keeping rounded corners crisp and circular at every height with ZERO `scaleX` / `scaleY`.
 * - Decouples card alpha from unscaled content alpha & vertical glide (`contentOffsetDp`).
 * - Honors `LocalMotionPreferences.current.reduceAnimations` (non-spatial fade fallback).
 */
@Composable
fun M3VerticalExpandContainer(
    visible: Boolean,
    spec: VerticalExpandSpec,
    anchorEdge: AnchorEdge,
    shape: Shape,
    containerColor: Color,
    modifier: Modifier = Modifier,
    tonalElevation: Dp = 0.dp,
    shadowElevation: Dp = 0.dp,
    border: BorderStroke? = null,
    fillWidth: Boolean = false,
    topCornerRadius: Dp = 16.dp,
    bottomCornerRadius: Dp = 16.dp,
    animateInitialEnter: Boolean = true,
    onExitFinished: () -> Unit = {},
    content: @Composable () -> Unit
) {
    val reduceMotion = LocalMotionPreferences.current.reduceAnimations
    val density = LocalDensity.current

    var isEntering by remember { mutableStateOf(visible) }
    var hasEverShown by remember { mutableStateOf(visible) }
    var hasInitialized by remember { mutableStateOf(false) }
    val lastHeightFractionRef = remember {
        floatArrayOf(if (visible && !animateInitialEnter) 1f else 0f)
    }
    val elapsedMs = remember {
        Animatable(
            if (visible && !animateInitialEnter) {
                spec.durationMs(isEntering = true, reduceAnimations = reduceMotion).toFloat()
            } else {
                0f
            }
        )
    }

    LaunchedEffect(visible, reduceMotion, spec) {
        if (!hasInitialized) {
            hasInitialized = true
            if (!visible) {
                // Mounted hidden: never run an exit animation or populate prevH = 1f!
                isEntering = false
                lastHeightFractionRef[0] = 0f
                elapsedMs.snapTo(0f)
                return@LaunchedEffect
            }
            if (!animateInitialEnter) {
                hasEverShown = true
                isEntering = true
                lastHeightFractionRef[0] = 1f
                elapsedMs.snapTo(spec.durationMs(isEntering = true, reduceAnimations = reduceMotion).toFloat())
                return@LaunchedEffect
            }
        }

        val prevH = lastHeightFractionRef[0]
        val wasMidTransition = hasEverShown && elapsedMs.value > 0f
        if (visible) {
            hasEverShown = true
            val totalMs = spec.durationMs(isEntering = true, reduceAnimations = reduceMotion)
            val startMs = if (wasMidTransition && !isEntering && prevH > 0.01f && prevH < 0.99f && !reduceMotion) {
                (prevH * totalMs * 0.65f).coerceIn(0f, totalMs.toFloat())
            } else {
                0f
            }
            isEntering = true
            elapsedMs.snapTo(startMs)
            val remaining = (totalMs - startMs).roundToInt().coerceAtLeast(0)
            if (remaining > 0) {
                elapsedMs.animateTo(
                    targetValue = totalMs.toFloat(),
                    animationSpec = tween(durationMillis = remaining, easing = LinearEasing)
                )
            } else {
                elapsedMs.snapTo(totalMs.toFloat())
            }
        } else {
            if (!hasEverShown) {
                elapsedMs.snapTo(0f)
                return@LaunchedEffect
            }
            val totalMs = spec.durationMs(isEntering = false, reduceAnimations = reduceMotion)
            val startMs = if (wasMidTransition && isEntering && prevH > 0.01f && prevH < 0.99f && !reduceMotion) {
                ((1f - prevH) * totalMs * 0.65f).coerceIn(0f, totalMs.toFloat())
            } else {
                0f
            }
            isEntering = false
            elapsedMs.snapTo(startMs)
            val remaining = (totalMs - startMs).roundToInt().coerceAtLeast(0)
            if (remaining > 0) {
                elapsedMs.animateTo(
                    targetValue = totalMs.toFloat(),
                    animationSpec = tween(durationMillis = remaining, easing = LinearEasing)
                )
            } else {
                elapsedMs.snapTo(totalMs.toFloat())
            }
            onExitFinished()
        }
    }

    // Helper evaluates the current frame on demand (safe to read inside Layer/Draw lambdas
    // without triggering per-frame composition of [content]).
    fun currentFrame(): M3Transitions.VerticalExpandFrame {
        if (!hasEverShown) {
            return M3Transitions.VerticalExpandFrame(
                heightFraction = if (reduceMotion) 1f else 0f,
                cardAlpha = 0f,
                contentAlpha = 0f,
                contentOffsetDp = 0f
            )
        }
        val f = M3Transitions.evaluateVerticalExpandFrame(
            spec = spec,
            isEntering = isEntering,
            elapsedMs = elapsedMs.value,
            anchorEdge = anchorEdge,
            reduceAnimations = reduceMotion
        )
        lastHeightFractionRef[0] = f.heightFraction
        return f
    }

    val topRadiusPx = with(density) { topCornerRadius.toPx() }
    val bottomRadiusPx = with(density) { bottomCornerRadius.toPx() }
    val shadowPx = with(density) { shadowElevation.toPx() }
    val borderWidthPx = border?.let { with(density) { it.width.toPx() } } ?: 0f
    val borderColor = border?.let {
        (it.brush as? androidx.compose.ui.graphics.SolidColor)?.value
    }

    // Dynamic rounded-rect clip shape evaluated strictly in the Layer phase.
    // Using a data class ensures RenderNode always regenerates Outline as heightFraction changes.
    Box(
        modifier = modifier
            .graphicsLayer {
                val frame = currentFrame()
                alpha = frame.cardAlpha
                this.shape = AnimatedRoundRectClipShape(
                    heightFraction = frame.heightFraction,
                    anchorEdge = anchorEdge,
                    topRadiusPx = topRadiusPx,
                    bottomRadiusPx = bottomRadiusPx
                )
                this.clip = true
                this.shadowElevation = if (frame.heightFraction > 0.04f && frame.cardAlpha > 0.05f) {
                    shadowPx
                } else {
                    0f
                }
            }
            .drawBehind {
                val frame = currentFrame()
                val rect = animatedClipRect(size, frame.heightFraction, anchorEdge)
                if (rect.height <= 0.5f || containerColor.alpha <= 0f) return@drawBehind
                val maxR = min(rect.width, rect.height) * 0.5f
                val topR = CornerRadius(topRadiusPx.coerceAtMost(maxR))
                val botR = CornerRadius(bottomRadiusPx.coerceAtMost(maxR))
                val roundRect = RoundRect(
                    rect = rect,
                    topLeft = topR,
                    topRight = topR,
                    bottomRight = botR,
                    bottomLeft = botR
                )
                val path = Path().apply { addRoundRect(roundRect) }
                drawPath(path = path, color = containerColor)
            }
    ) {
        val useLeadingFade = spec.useLeadingEdgeFade && !reduceMotion
        Box(
            modifier = (if (fillWidth) Modifier.fillMaxWidth() else Modifier)
                .graphicsLayer {
                    val frame = currentFrame()
                    alpha = frame.contentAlpha
                    translationY = frame.contentOffsetDp.dp.toPx()
                    if (useLeadingFade) {
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                }
                .then(
                    if (useLeadingFade) {
                        Modifier.drawWithContent {
                            drawContent()
                            val frame = currentFrame()
                            if (frame.heightFraction < 0.99f && frame.heightFraction > 0.02f) {
                                val visibleTop = if (anchorEdge == AnchorEdge.TOP) 0f else size.height * (1f - frame.heightFraction)
                                val visibleBot = if (anchorEdge == AnchorEdge.TOP) size.height * frame.heightFraction else size.height
                                val span = (visibleBot - visibleTop).coerceAtLeast(1f)
                                val feather = (span * 0.28f).coerceAtMost(48f)
                                val brush = if (anchorEdge == AnchorEdge.TOP) {
                                    Brush.verticalGradient(
                                        0f to Color.Black,
                                        ((visibleBot - feather) / size.height).coerceIn(0f, 1f) to Color.Black,
                                        (visibleBot / size.height).coerceIn(0f, 1f) to Color.Transparent
                                    )
                                } else {
                                    Brush.verticalGradient(
                                        (visibleTop / size.height).coerceIn(0f, 1f) to Color.Transparent,
                                        ((visibleTop + feather) / size.height).coerceIn(0f, 1f) to Color.Black,
                                        1f to Color.Black
                                    )
                                }
                                drawRect(brush = brush, blendMode = BlendMode.DstIn)
                            }
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            content()
        }

        // Draw border on top of content along the exact animated RoundRect perimeter.
        if (border != null && borderWidthPx > 0f && borderColor != null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .drawBehind {
                        val frame = currentFrame()
                        val rect = animatedClipRect(size, frame.heightFraction, anchorEdge)
                        if (rect.height <= 1f) return@drawBehind
                        val inset = borderWidthPx * 0.5f
                        val insetRect = Rect(
                            left = rect.left + inset,
                            top = rect.top + inset,
                            right = (rect.right - inset).coerceAtLeast(rect.left + inset),
                            bottom = (rect.bottom - inset).coerceAtLeast(rect.top + inset)
                        )
                        val maxR = min(insetRect.width, insetRect.height) * 0.5f
                        val topR = CornerRadius(topRadiusPx.coerceAtMost(maxR))
                        val botR = CornerRadius(bottomRadiusPx.coerceAtMost(maxR))
                        val path = Path().apply {
                            addRoundRect(
                                RoundRect(
                                    rect = insetRect,
                                    topLeft = topR,
                                    topRight = topR,
                                    bottomRight = botR,
                                    bottomLeft = botR
                                )
                            )
                        }
                        drawPath(
                            path = path,
                            color = borderColor,
                            style = Stroke(width = borderWidthPx)
                        )
                    }
            )
        }
    }
}

private data class AnimatedRoundRectClipShape(
    val heightFraction: Float,
    val anchorEdge: AnchorEdge,
    val topRadiusPx: Float,
    val bottomRadiusPx: Float
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val rect = animatedClipRect(size, heightFraction, anchorEdge)
        if (rect.height <= 0.5f) {
            return Outline.Rectangle(Rect.Zero)
        }
        val maxR = min(rect.width, rect.height) * 0.5f
        val topR = CornerRadius(topRadiusPx.coerceAtMost(maxR))
        val botR = CornerRadius(bottomRadiusPx.coerceAtMost(maxR))
        return Outline.Rounded(
            RoundRect(
                rect = rect,
                topLeft = topR,
                topRight = topR,
                bottomRight = botR,
                bottomLeft = botR
            )
        )
    }
}

private fun animatedClipRect(size: Size, heightFraction: Float, anchorEdge: AnchorEdge): Rect {
    val targetH = (size.height * heightFraction.coerceIn(0f, 1f)).coerceIn(0f, size.height)
    return when (anchorEdge) {
        AnchorEdge.TOP -> Rect(Offset.Zero, Size(size.width, targetH))
        AnchorEdge.BOTTOM -> Rect(Offset(0f, size.height - targetH), Size(size.width, targetH))
    }
}
