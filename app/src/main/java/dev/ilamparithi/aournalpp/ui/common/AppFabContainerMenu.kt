package dev.ilamparithi.aournalpp.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import dev.ilamparithi.aournalpp.ui.animation.LocalMotionPreferences
import dev.ilamparithi.aournalpp.ui.animation.M3Transitions
import kotlin.math.roundToInt

/** Secondary action entry displayed inside the unified morphing container of [AppFabContainerMenu]. */
data class FabMenuAction(
    val icon: ImageVector,
    val label: String,
    val onClick: () -> Unit
)

/** Standard shared width across Home, Document Hub, and Cloud FAB container menus. */
val AppFabMenuExpandedWidth: Dp = 256.dp

/**
 * Reusable unified persistent container-transform FAB menu matching the measured 60 fps
 * M3 reference video (`GM3-Transitions-TransitionPatterns-3-5-v01.mp4`):
 * - **One unified outer container** owns both the secondary action rows AND the bottom
 *   primary pill, so they can never detach or drift apart.
 * - Uses the **M3 Emphasized two-segment S-curve on BOTH enter and exit** (fast middle,
 *   gentle landing — never slams shut):
 *   - Enter (`350 ms`): width leads height by `50 ms`.
 *   - Exit (`333 ms`): height leads width by `33 ms`.
 * - The persistent [primaryIcon] glides cleanly inside the morphing pill while labels fade.
 * - Honors `LocalMotionPreferences.current.reduceAnimations` with a short non-spatial fade.
 */
@Composable
fun AppFabContainerMenu(
    isExpanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    primaryIcon: ImageVector,
    primaryLabel: String,
    primaryContentDescription: String,
    onPrimaryAction: () -> Unit,
    secondaryActions: List<FabMenuAction>,
    modifier: Modifier = Modifier,
    scrimColor: Color = Color.Black,
    expandedWidth: Dp = AppFabMenuExpandedWidth
) {
    val reduceMotion = LocalMotionPreferences.current.reduceAnimations
    val density = LocalDensity.current

    var isEntering by remember { mutableStateOf(isExpanded) }
    var shouldComposeOverlay by remember { mutableStateOf(isExpanded) }
    val lastWidthRef = remember { floatArrayOf(if (isExpanded) 1f else 0f) }
    val elapsedMs = remember {
        Animatable(
            if (isExpanded) {
                (if (reduceMotion) M3Transitions.REDUCED_ENTER_MS else M3Transitions.FAB_EXPAND_ENTER_MS).toFloat()
            } else {
                0f
            }
        )
    }

    LaunchedEffect(isExpanded, reduceMotion) {
        val prevW = lastWidthRef[0]
        if (isExpanded) {
            val totalMs = if (reduceMotion) M3Transitions.REDUCED_ENTER_MS else M3Transitions.FAB_EXPAND_ENTER_MS
            val startMs = if (!isEntering && prevW > 0.01f && !reduceMotion) {
                (prevW * totalMs * 0.55f).coerceIn(0f, totalMs.toFloat())
            } else {
                0f
            }
            shouldComposeOverlay = true
            isEntering = true
            elapsedMs.snapTo(startMs)
            val remaining = (totalMs - startMs).roundToInt().coerceAtLeast(0)
            if (remaining > 0) {
                elapsedMs.animateTo(totalMs.toFloat(), tween(durationMillis = remaining, easing = LinearEasing))
            } else {
                elapsedMs.snapTo(totalMs.toFloat())
            }
        } else {
            val totalMs = if (reduceMotion) M3Transitions.REDUCED_EXIT_MS else M3Transitions.FAB_EXPAND_EXIT_MS
            val startMs = if (isEntering && prevW < 0.99f && !reduceMotion) {
                ((1f - prevW) * totalMs * 0.55f).coerceIn(0f, totalMs.toFloat())
            } else {
                0f
            }
            isEntering = false
            elapsedMs.snapTo(startMs)
            val remaining = (totalMs - startMs).roundToInt().coerceAtLeast(0)
            if (remaining > 0) {
                elapsedMs.animateTo(totalMs.toFloat(), tween(durationMillis = remaining, easing = LinearEasing))
            } else {
                elapsedMs.snapTo(totalMs.toFloat())
            }
            shouldComposeOverlay = false
        }
    }

    val frame = M3Transitions.evaluateFabTransformFrame(
        elapsedMs = elapsedMs.value,
        isEntering = isEntering,
        reduceAnimations = reduceMotion
    )
    lastWidthRef[0] = frame.widthProgress

    // Full-screen dimming backdrop scrim (only composed while open or animating).
    if (shouldComposeOverlay || frame.scrimAlpha > 0.005f) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scrimColor.copy(alpha = frame.scrimAlpha))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { onExpandedChange(false) }
                )
        )
    }

    val fabSize = 64.dp
    val pillHeight = 56.dp
    val rowHeight = 52.dp
    val rowsVerticalPadding = 16.dp
    val extraSheetHeight = if (secondaryActions.isEmpty()) 0.dp else {
        rowsVerticalPadding + rowHeight * secondaryActions.size + (2.dp * (secondaryActions.size - 1).coerceAtLeast(0))
    }

    val wP = frame.widthProgress
    val hP = frame.heightProgress
    val currentWidth = lerp(fabSize, expandedWidth, wP)
    val currentPillHeight = lerp(fabSize, pillHeight, wP)
    val currentTotalHeight = currentPillHeight + extraSheetHeight * hP
    val currentRadius = lerp(20.dp, 28.dp, frame.radiusProgress)
    val iconStartPadding = lerp(18.dp, 20.dp, wP)
    val menuContainerAlpha = if (reduceMotion) frame.itemsAlpha else 1f
    val showMenuChrome = shouldComposeOverlay || wP > 0.001f || hP > 0.001f
    val densityPx = with(density) { 1.dp.toPx() }
    val sheetShadow = if (showMenuChrome && hP > 0.05f && densityPx > 0f) 8.dp else 6.dp

    Box(
        modifier = modifier.padding(24.dp),
        contentAlignment = Alignment.BottomEnd
    ) {
        // ONE unified morphing container: owns BOTH secondary rows and the persistent primary pill.
        Surface(
            shape = RoundedCornerShape(currentRadius),
            color = if (showMenuChrome) {
                MaterialTheme.colorScheme.surfaceContainerHigh
            } else {
                MaterialTheme.colorScheme.primaryContainer
            },
            shadowElevation = sheetShadow,
            modifier = Modifier
                .size(width = currentWidth, height = currentTotalHeight)
                .graphicsLayer {
                    alpha = if (showMenuChrome && reduceMotion) menuContainerAlpha else 1f
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds(),
                contentAlignment = Alignment.BottomEnd
            ) {
                // Secondary action rows pinned directly above the pill at fixed expandedWidth
                // so text never wraps or reflows while the unified container morphs.
                if (showMenuChrome && secondaryActions.isNotEmpty() && frame.itemsAlpha > 0.005f) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .wrapContentWidth(align = Alignment.End, unbounded = true)
                            .width(expandedWidth)
                            .padding(
                                start = 8.dp,
                                end = 8.dp,
                                top = 8.dp,
                                bottom = currentPillHeight + 8.dp
                            )
                            .graphicsLayer {
                                alpha = frame.itemsAlpha
                            },
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        secondaryActions.forEach { action ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .size(width = expandedWidth - 16.dp, height = rowHeight)
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable {
                                        onExpandedChange(false)
                                        action.onClick()
                                    }
                                    .padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = action.icon,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(16.dp))
                                Text(
                                    text = action.label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // Persistent primary FAB pill flush inside the same morphing container.
                Surface(
                    shape = RoundedCornerShape(currentRadius),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .size(width = currentWidth, height = currentPillHeight)
                        .semantics {
                            role = Role.Button
                            contentDescription = if (isExpanded) primaryLabel else primaryContentDescription
                        }
                        .clickable {
                            if (isExpanded) {
                                onExpandedChange(false)
                                onPrimaryAction()
                            } else {
                                onExpandedChange(true)
                            }
                        }
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clipToBounds(),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Row(
                            modifier = Modifier
                                .wrapContentWidth(align = Alignment.Start, unbounded = true)
                                .width(expandedWidth)
                                .padding(start = iconStartPadding, end = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = primaryIcon,
                                contentDescription = null,
                                modifier = Modifier.size(28.dp)
                            )
                            if (frame.pillLabelAlpha > 0.01f) {
                                Spacer(modifier = Modifier.width(14.dp))
                                Text(
                                    text = primaryLabel,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    modifier = Modifier.graphicsLayer {
                                        alpha = frame.pillLabelAlpha
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
