package dev.ilamparithi.aournalpp.ui.common

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ilamparithi.aournalpp.ui.animation.LocalMotionPreferences
import dev.ilamparithi.aournalpp.ui.animation.M3Transitions

/**
 * Reusable Material 3 Expressive Pull-to-Refresh wrapper implementing `m0fcq8u9-Loading-Indicator-Overview-B.mp4`:
 * - **Zero recompositions during drag**: `state.distanceFraction` is ONLY read inside
 *   `graphicsLayer { ... }` (Layer phase) and `progress = { ... }` (Draw phase) — never in
 *   composition — so heavy screens like `HomeScreen`'s collage layout stay 120 fps smooth.
 * - Keeps the indicator mounted inside the overlay (faded out at rest) to avoid first-frame
 *   polygon-morph allocation hitches when a pull starts.
 * - Under `LocalMotionPreferences.current.reduceAnimations`, keeps content stationary and shows
 *   a simple static/non-morphing circular indicator toggled by opacity.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppPullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    state: PullToRefreshState = rememberPullToRefreshState(),
    contentAlignment: Alignment = Alignment.TopStart,
    maxContentShiftDp: Dp = M3Transitions.PULL_TO_REFRESH_MAX_SHIFT_DP.dp,
    indicatorTopPadding: Dp = 14.dp,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    indicatorColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    content: @Composable BoxScope.() -> Unit
) {
    val reduceMotion = LocalMotionPreferences.current.reduceAnimations
    val density = LocalDensity.current
    val maxShiftValue = maxContentShiftDp.value

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        state = state,
        contentAlignment = contentAlignment,
        indicator = {
            AppPullToRefreshIndicator(
                state = state,
                isRefreshing = isRefreshing,
                maxContentShiftDp = maxShiftValue,
                reduceAnimations = reduceMotion,
                containerColor = containerColor,
                indicatorColor = indicatorColor,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = indicatorTopPadding)
            )
        },
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    // Deferred read: ONLY runs on Layer phase, zero recomposition of content().
                    val frame = M3Transitions.evaluatePullToRefreshFrame(
                        distanceFraction = state.distanceFraction,
                        isRefreshing = isRefreshing,
                        maxContentShiftDp = maxShiftValue,
                        reduceAnimations = reduceMotion
                    )
                    translationY = with(density) { frame.contentOffsetDp.dp.toPx() }
                }
        ) {
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AppPullToRefreshIndicator(
    state: PullToRefreshState,
    isRefreshing: Boolean,
    maxContentShiftDp: Float,
    reduceAnimations: Boolean,
    containerColor: Color,
    indicatorColor: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(48.dp)
            .graphicsLayer {
                // Deferred read: zero recomposition and zero mount/unmount hitch on drag start.
                val frame = M3Transitions.evaluatePullToRefreshFrame(
                    distanceFraction = state.distanceFraction,
                    isRefreshing = isRefreshing,
                    maxContentShiftDp = maxContentShiftDp,
                    reduceAnimations = reduceAnimations
                )
                scaleX = frame.indicatorScale
                scaleY = frame.indicatorScale
                alpha = frame.indicatorAlpha
            },
        contentAlignment = Alignment.Center
    ) {
        if (reduceAnimations) {
            Surface(
                shape = CircleShape,
                color = containerColor,
                shadowElevation = 2.dp,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isRefreshing) {
                        CircularProgressIndicator(
                            color = indicatorColor,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(22.dp)
                        )
                    } else {
                        CircularProgressIndicator(
                            progress = { state.distanceFraction.coerceIn(0f, 1f) },
                            color = indicatorColor,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        } else {
            Crossfade(
                targetState = isRefreshing,
                animationSpec = tween(durationMillis = M3Transitions.SHORT_3_MS),
                label = "pullRefreshCrossfade"
            ) { refreshing ->
                if (refreshing) {
                    ContainedLoadingIndicator(
                        containerColor = containerColor,
                        indicatorColor = indicatorColor,
                        modifier = Modifier.size(48.dp)
                    )
                } else {
                    ContainedLoadingIndicator(
                        progress = { state.distanceFraction.coerceIn(0f, 1f) },
                        containerColor = containerColor,
                        indicatorColor = indicatorColor,
                        modifier = Modifier.size(48.dp)
                    )
                }
            }
        }
    }
}
