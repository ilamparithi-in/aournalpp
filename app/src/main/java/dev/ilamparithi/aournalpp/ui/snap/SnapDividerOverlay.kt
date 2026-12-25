package dev.ilamparithi.aournalpp.ui.snap

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import dev.ilamparithi.aournalpp.ui.animation.appAnimateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class DividerHitboxBounds(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int
)

internal fun calculateDividerHitbox(
    div: DividerGeometry,
    viewportWidth: Int,
    viewportHeight: Int,
    density: Float,
    ratioOverride: Float = div.currentRatio
): DividerHitboxBounds {
    val hitThicknessPx = (18f * density).roundToInt()
    val maxHitLengthPx = (56f * density).roundToInt()
    val hitLengthPx = minOf(maxHitLengthPx, div.length)

    return if (div.orientation == DividerOrientation.VERTICAL) {
        val handleX = (ratioOverride * viewportWidth).roundToInt()
        val handleLeftPx = handleX - (hitThicknessPx / 2f).toInt()
        val centerYPx = div.y + ((div.length - hitLengthPx) / 2f).toInt()
        DividerHitboxBounds(x = handleLeftPx, y = centerYPx, width = hitThicknessPx, height = hitLengthPx)
    } else {
        val handleY = (ratioOverride * viewportHeight).roundToInt()
        val handleTopPx = handleY - (hitThicknessPx / 2f).toInt()
        val centerXPx = div.x + ((div.length - hitLengthPx) / 2f).toInt()
        DividerHitboxBounds(x = centerXPx, y = handleTopPx, width = hitLengthPx, height = hitThicknessPx)
    }
}

@Composable
fun SnapDividerOverlay(
    viewportWidth: Int,
    viewportHeight: Int,
    dividers: List<DividerGeometry>,
    modifier: Modifier = Modifier,
    onUpdateRatio: (String, Float) -> Unit,
    onResetDivider: (String) -> Unit = {},
    onDragEnd: () -> Unit = {}
) {
    if (dividers.isEmpty() || viewportWidth <= 0 || viewportHeight <= 0) return

    val density = LocalDensity.current
    val view = LocalView.current
    val coroutineScope = rememberCoroutineScope()

    val currentOnUpdateRatio by rememberUpdatedState(onUpdateRatio)
    val currentOnResetDivider by rememberUpdatedState(onResetDivider)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)

    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(50f)
    ) {
        for (div in dividers) {
            val currentDiv by rememberUpdatedState(div)
            val interactionSource = remember(div.id) { MutableInteractionSource() }
            val isHovered by interactionSource.collectIsHoveredAsState()
            var isDragging by remember(div.id) { mutableStateOf(false) }
            var isResetAnimating by remember(div.id) { mutableStateOf(false) }
            var currentLiveRatio by remember(div.id) { mutableFloatStateOf(div.currentRatio) }
            var rawDragRatio by remember(div.id) { mutableFloatStateOf(div.currentRatio) }
            var isMagneticallySnapped by remember(div.id) { mutableStateOf(false) }
            val animRatio = remember(div.id) { Animatable(div.currentRatio) }

            LaunchedEffect(div.currentRatio) {
                if (!isDragging && !isResetAnimating) {
                    currentLiveRatio = div.currentRatio
                    rawDragRatio = div.currentRatio
                    animRatio.snapTo(div.currentRatio)
                }
            }

            val reduceMotion = dev.ilamparithi.aournalpp.ui.animation.LocalMotionPreferences.current.reduceAnimations
            val animatedAlpha by appAnimateFloatAsState(
                targetValue = if (isDragging || isResetAnimating) 1.0f else if (isHovered) 0.85f else 0.0f,
                animationSpec = tween(durationMillis = 200),
                label = "handleAlpha_${div.id}"
            )

            val hitThicknessDp = 18.dp
            val hitThicknessPx = with(density) { hitThicknessDp.toPx() }
            val maxHitLengthDp = 56.dp
            val divLengthDp = with(density) { div.length.toDp() }
            val hitLengthDp = minOf(maxHitLengthDp, divLengthDp)
            val hitLengthPx = with(density) { hitLengthDp.toPx() }
            val pillLengthDp = minOf(48.dp, hitLengthDp - 6.dp).coerceAtLeast(16.dp)

            if (div.orientation == DividerOrientation.VERTICAL) {
                Box(
                    modifier = Modifier
                        .offset {
                            val effRatio =
                                if (isResetAnimating) animRatio.value else if (isDragging) currentLiveRatio else currentDiv.currentRatio
                            val bounds = calculateDividerHitbox(currentDiv, viewportWidth, viewportHeight, density.density, effRatio)
                            IntOffset(bounds.x, bounds.y)
                        }
                        .width(hitThicknessDp)
                        .height(hitLengthDp)
                        .hoverable(interactionSource = interactionSource)
                        .pointerInput(div.id, viewportWidth) {
                            detectTapGestures(
                                onDoubleTap = {
                                    isResetAnimating = true
                                    try {
                                        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                    } catch (_: Exception) {
                                    }
                                    coroutineScope.launch {
                                        animRatio.snapTo(currentLiveRatio)
                                        if (reduceMotion) {
                                            animRatio.snapTo(currentDiv.defaultRatio)
                                            currentLiveRatio = currentDiv.defaultRatio
                                            rawDragRatio = currentDiv.defaultRatio
                                            currentOnResetDivider(currentDiv.id)
                                        } else {
                                            animRatio.animateTo(
                                                targetValue = currentDiv.defaultRatio,
                                                animationSpec = tween(
                                                    durationMillis = 280,
                                                    easing = FastOutSlowInEasing
                                                )
                                            ) {
                                                currentLiveRatio = value
                                                rawDragRatio = value
                                                currentOnUpdateRatio(currentDiv.id, value)
                                            }
                                            currentOnResetDivider(currentDiv.id)
                                        }
                                        isResetAnimating = false
                                        currentOnDragEnd()
                                    }
                                }
                            )
                        }
                        .pointerInput(div.id, viewportWidth) {
                            detectDragGestures(
                                onDragStart = {
                                    isDragging = true
                                    isResetAnimating = false
                                    coroutineScope.launch { animRatio.stop() }
                                    rawDragRatio = currentDiv.currentRatio
                                    currentLiveRatio = currentDiv.currentRatio
                                    isMagneticallySnapped = abs(currentDiv.currentRatio - 0.5f) < 0.005f
                                    try {
                                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                    } catch (_: Exception) {
                                    }
                                },
                                onDragEnd = {
                                    isDragging = false
                                    isMagneticallySnapped = false
                                    try {
                                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                    } catch (_: Exception) {
                                    }
                                    currentOnDragEnd()
                                },
                                onDragCancel = {
                                    isDragging = false
                                    isMagneticallySnapped = false
                                    currentOnDragEnd()
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val deltaRatio = dragAmount.x / viewportWidth.toFloat()
                                    rawDragRatio =
                                        (rawDragRatio + deltaRatio).coerceIn(currentDiv.minRatio, currentDiv.maxRatio)
                                    val distToCenter = abs(rawDragRatio - 0.5f)
                                    val snapThreshold = 0.024f
                                    val releaseThreshold = 0.038f
                                    val shouldSnap =
                                        if (isMagneticallySnapped) distToCenter < releaseThreshold else distToCenter < snapThreshold

                                    if (!isMagneticallySnapped && shouldSnap) {
                                        try {
                                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        } catch (_: Exception) {
                                        }
                                    }
                                    isMagneticallySnapped = shouldSnap

                                    val nextRatio = if (shouldSnap) 0.5f else rawDragRatio
                                    currentLiveRatio = nextRatio
                                    currentOnUpdateRatio(currentDiv.id, nextRatio)
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    // Visible pill handle
                    if (animatedAlpha > 0.01f) {
                        Box(
                            modifier = Modifier
                                .width(5.dp)
                                .height(pillLengthDp)
                                .alpha(animatedAlpha)
                                .shadow(4.dp, RoundedCornerShape(3.dp))
                                .clip(RoundedCornerShape(3.dp))
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .offset {
                            val effRatio =
                                if (isResetAnimating) animRatio.value else if (isDragging) currentLiveRatio else currentDiv.currentRatio
                            val bounds = calculateDividerHitbox(currentDiv, viewportWidth, viewportHeight, density.density, effRatio)
                            IntOffset(bounds.x, bounds.y)
                        }
                        .width(hitLengthDp)
                        .height(hitThicknessDp)
                        .hoverable(interactionSource = interactionSource)
                        .pointerInput(div.id, viewportHeight) {
                            detectTapGestures(
                                onDoubleTap = {
                                    isResetAnimating = true
                                    try {
                                        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                    } catch (_: Exception) {
                                    }
                                    coroutineScope.launch {
                                        animRatio.snapTo(currentLiveRatio)
                                        if (reduceMotion) {
                                            animRatio.snapTo(currentDiv.defaultRatio)
                                            currentLiveRatio = currentDiv.defaultRatio
                                            rawDragRatio = currentDiv.defaultRatio
                                            currentOnResetDivider(currentDiv.id)
                                        } else {
                                            animRatio.animateTo(
                                                targetValue = currentDiv.defaultRatio,
                                                animationSpec = tween(
                                                    durationMillis = 280,
                                                    easing = FastOutSlowInEasing
                                                )
                                            ) {
                                                currentLiveRatio = value
                                                rawDragRatio = value
                                                currentOnUpdateRatio(currentDiv.id, value)
                                            }
                                            currentOnResetDivider(currentDiv.id)
                                        }
                                        isResetAnimating = false
                                        currentOnDragEnd()
                                    }
                                }
                            )
                        }
                        .pointerInput(div.id, viewportHeight) {
                            detectDragGestures(
                                onDragStart = {
                                    isDragging = true
                                    isResetAnimating = false
                                    coroutineScope.launch { animRatio.stop() }
                                    rawDragRatio = currentDiv.currentRatio
                                    currentLiveRatio = currentDiv.currentRatio
                                    isMagneticallySnapped = abs(currentDiv.currentRatio - 0.5f) < 0.005f
                                    try {
                                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                    } catch (_: Exception) {
                                    }
                                },
                                onDragEnd = {
                                    isDragging = false
                                    isMagneticallySnapped = false
                                    try {
                                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                    } catch (_: Exception) {
                                    }
                                    currentOnDragEnd()
                                },
                                onDragCancel = {
                                    isDragging = false
                                    isMagneticallySnapped = false
                                    currentOnDragEnd()
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val deltaRatio = dragAmount.y / viewportHeight.toFloat()
                                    rawDragRatio =
                                        (rawDragRatio + deltaRatio).coerceIn(currentDiv.minRatio, currentDiv.maxRatio)
                                    val distToCenter = abs(rawDragRatio - 0.5f)
                                    val snapThreshold = 0.024f
                                    val releaseThreshold = 0.038f
                                    val shouldSnap =
                                        if (isMagneticallySnapped) distToCenter < releaseThreshold else distToCenter < snapThreshold

                                    if (!isMagneticallySnapped && shouldSnap) {
                                        try {
                                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        } catch (_: Exception) {
                                        }
                                    }
                                    isMagneticallySnapped = shouldSnap

                                    val nextRatio = if (shouldSnap) 0.5f else rawDragRatio
                                    currentLiveRatio = nextRatio
                                    currentOnUpdateRatio(currentDiv.id, nextRatio)
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    // Visible pill handle
                    if (animatedAlpha > 0.01f) {
                        Box(
                            modifier = Modifier
                                .height(5.dp)
                                .width(pillLengthDp)
                                .alpha(animatedAlpha)
                                .shadow(4.dp, RoundedCornerShape(3.dp))
                                .clip(RoundedCornerShape(3.dp))
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                }
            }
        }
    }
}

