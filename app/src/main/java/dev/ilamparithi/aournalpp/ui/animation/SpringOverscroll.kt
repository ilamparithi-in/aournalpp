package dev.ilamparithi.aournalpp.ui.animation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.OverscrollFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.tanh

/**
 * Pure math helpers for Pixel OS–style rubber-band spring overscroll.
 * Extracted for Host JVM unit testing per ADR 0018.
 */
object SpringOverscrollMath {
    const val MAX_OFFSET_PX = 160f
    const val RESISTANCE_DIVISOR = 260f
    const val MAX_VELOCITY_IMPULSE = 54f
    const val VELOCITY_TO_OFFSET_DIVISOR = 120f

    /**
     * Smooth asymptotic rubber-band curve mapping raw overscroll drag distance
     * to a bounded visual offset (`-MAX_OFFSET_PX..MAX_OFFSET_PX`).
     */
    fun applyResistance(rawOffsetPx: Float, maxOffsetPx: Float = MAX_OFFSET_PX): Float {
        if (rawOffsetPx == 0f || maxOffsetPx <= 0f) return 0f
        return maxOffsetPx * tanh(rawOffsetPx / RESISTANCE_DIVISOR)
    }

    /**
     * Converts residual boundary fling velocity (px/s) into a subtle initial spring kick
     * so hitting the edge at speed produces a crisp Pixel OS–style rebound.
     */
    fun velocityToImpulsePx(
        remainingVelocityPxPerSec: Float,
        maxImpulsePx: Float = MAX_VELOCITY_IMPULSE
    ): Float {
        if (remainingVelocityPxPerSec == 0f) return 0f
        val scaled = remainingVelocityPxPerSec / VELOCITY_TO_OFFSET_DIVISOR
        return (abs(scaled).coerceAtMost(maxImpulsePx)) * sign(scaled)
    }

    /** Inverse helper to accumulate raw pull distance safely. */
    fun clampRawOverscroll(value: Float): Float = value.coerceIn(-1200f, 1200f)
}

/**
 * Pixel OS–style elastic overscroll effect backed by M3 Expressive spatial spring physics.
 *
 * Uses a `LayoutModifierNode` placing content with `placeWithLayer` (pure graphicsLayer
 * translation — zero per-frame recomposition). Works cleanly with `LazyColumn`, `LazyRow`,
 * `LazyVerticalGrid`, `verticalScroll`, `horizontalScroll`, and `HorizontalMultiBrowseCarousel`.
 */
class SpringOverscrollEffect(
    private val scope: CoroutineScope
) : OverscrollEffect {

    private val rawOffsetX = Animatable(0f)
    private val rawOffsetY = Animatable(0f)

    override val isInProgress: Boolean
        get() = abs(rawOffsetX.value) > 0.5f || abs(rawOffsetY.value) > 0.5f

    override val node: DelegatableNode = object : Modifier.Node(), LayoutModifierNode {
        override fun MeasureScope.measure(
            measurable: Measurable,
            constraints: Constraints
        ): MeasureResult {
            val placeable = measurable.measure(constraints)
            return layout(placeable.width, placeable.height) {
                val tx = SpringOverscrollMath.applyResistance(rawOffsetX.value)
                val ty = SpringOverscrollMath.applyResistance(rawOffsetY.value)
                if (abs(tx) > 0.5f || abs(ty) > 0.5f) {
                    placeable.placeWithLayer(x = 0, y = 0) {
                        translationX = tx
                        translationY = ty
                    }
                } else {
                    placeable.place(x = 0, y = 0)
                }
            }
        }
    }

    override fun applyToScroll(
        delta: Offset,
        source: NestedScrollSource,
        performScroll: (Offset) -> Offset
    ): Offset {
        // First, if currently pulled past the edge, unwind the overscroll before scrolling back.
        val consumedToUnwindX = consumeToUnwind(delta.x, rawOffsetX.value)
        val consumedToUnwindY = consumeToUnwind(delta.y, rawOffsetY.value)
        val unwindDelta = Offset(consumedToUnwindX, consumedToUnwindY)

        if (consumedToUnwindX != 0f || consumedToUnwindY != 0f) {
            scope.launch {
                if (consumedToUnwindX != 0f) {
                    rawOffsetX.snapTo(SpringOverscrollMath.clampRawOverscroll(rawOffsetX.value + consumedToUnwindX))
                }
                if (consumedToUnwindY != 0f) {
                    rawOffsetY.snapTo(SpringOverscrollMath.clampRawOverscroll(rawOffsetY.value + consumedToUnwindY))
                }
            }
        }

        val leftForScroll = delta - unwindDelta
        val consumedByScroll = performScroll(leftForScroll)
        val leftover = leftForScroll - consumedByScroll

        if (source == NestedScrollSource.UserInput && (abs(leftover.x) > 0.1f || abs(leftover.y) > 0.1f)) {
            scope.launch {
                if (abs(leftover.x) > 0.1f) {
                    rawOffsetX.snapTo(SpringOverscrollMath.clampRawOverscroll(rawOffsetX.value + leftover.x))
                }
                if (abs(leftover.y) > 0.1f) {
                    rawOffsetY.snapTo(SpringOverscrollMath.clampRawOverscroll(rawOffsetY.value + leftover.y))
                }
            }
        }

        return unwindDelta + consumedByScroll + if (source == NestedScrollSource.UserInput) leftover else Offset.Zero
    }

    override suspend fun applyToFling(
        velocity: Velocity,
        performFling: suspend (Velocity) -> Velocity
    ) {
        val consumed = performFling(velocity)
        val remaining = velocity - consumed

        val settleSpec = spring<Float>(
            dampingRatio = AppAnimationSpecs.DEFAULT_SPATIAL_DAMPING,
            stiffness = AppAnimationSpecs.DEFAULT_SPATIAL_STIFFNESS
        )

        val kickX = SpringOverscrollMath.velocityToImpulsePx(remaining.x)
        val kickY = SpringOverscrollMath.velocityToImpulsePx(remaining.y)

        if (abs(rawOffsetX.value) > 0.5f || abs(kickX) > 0.5f) {
            scope.launch {
                if (abs(kickX) > 0.5f && abs(rawOffsetX.value) < 1f) {
                    rawOffsetX.snapTo(SpringOverscrollMath.clampRawOverscroll(kickX))
                }
                rawOffsetX.animateTo(
                    targetValue = 0f,
                    initialVelocity = (remaining.x / 6f).roundToInt().toFloat(),
                    animationSpec = settleSpec
                )
            }
        }
        if (abs(rawOffsetY.value) > 0.5f || abs(kickY) > 0.5f) {
            scope.launch {
                if (abs(kickY) > 0.5f && abs(rawOffsetY.value) < 1f) {
                    rawOffsetY.snapTo(SpringOverscrollMath.clampRawOverscroll(kickY))
                }
                rawOffsetY.animateTo(
                    targetValue = 0f,
                    initialVelocity = (remaining.y / 6f).roundToInt().toFloat(),
                    animationSpec = settleSpec
                )
            }
        }
    }

    private fun consumeToUnwind(delta: Float, currentOffset: Float): Float {
        if (delta == 0f || currentOffset == 0f) return 0f
        if (sign(delta) == sign(currentOffset)) return 0f
        return if (abs(delta) >= abs(currentOffset)) -currentOffset else delta
    }
}

/**
 * [OverscrollFactory] producing [SpringOverscrollEffect] instances across the Compose hierarchy.
 */
data class SpringOverscrollFactory(
    private val scope: CoroutineScope
) : OverscrollFactory {
    override fun createOverscrollEffect(): OverscrollEffect = SpringOverscrollEffect(scope)
}

@Composable
fun rememberSpringOverscrollFactory(): OverscrollFactory {
    val scope = rememberCoroutineScope()
    return remember(scope) { SpringOverscrollFactory(scope) }
}
