package dev.ilamparithi.aournalpp.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.RecomposeScope
import androidx.compose.runtime.currentRecomposeScope
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.AccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.ilamparithi.aournalpp.ui.animation.M3Transitions
import dev.ilamparithi.aournalpp.ui.animation.M3VerticalExpandContainer
import kotlinx.coroutines.delay

/**
 * Drop-in replacement for Compose Material 3's [androidx.compose.material3.SnackbarHost]
 * backed by [M3VerticalExpandContainer] using [M3Transitions.SnackbarVerticalExpand]:
 * - Fixed width, bottom-edge pinned, instant-opaque dark pill expanding upward (400 ms EmphasizedDecelerate).
 * - Delayed message & action fade-in + upward glide (55..180 ms).
 * - Text exits first (15..100 ms) before pill collapses downward & fades (150 ms EmphasizedAccelerate).
 * - Preserves TalkBack `LiveRegionMode.Polite` and `dismiss` semantic actions (ADR 0015).
 * - Honors `LocalMotionPreferences.current.reduceAnimations`.
 */
@Composable
fun AppSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    snackbar: (@Composable (SnackbarData) -> Unit)? = null
) {
    val currentSnackbarData = hostState.currentSnackbarData
    val accessibilityManager = LocalAccessibilityManager.current

    LaunchedEffect(currentSnackbarData) {
        if (currentSnackbarData != null) {
            val duration = currentSnackbarData.visuals.duration.toMillisCompat(
                hasAction = currentSnackbarData.visuals.actionLabel != null,
                accessibilityManager = accessibilityManager
            )
            delay(duration)
            currentSnackbarData.dismiss()
        }
    }

    val state = remember { SnackbarFadeQueueState<SnackbarData?>() }
    if (currentSnackbarData != state.current) {
        state.current = currentSnackbarData
        val keys = state.items.map { it.key }.toMutableList()
        if (!keys.contains(currentSnackbarData)) {
            keys.add(currentSnackbarData)
        }
        state.items.clear()
        keys.filterNotNull().forEach { data ->
            state.items.add(
                SnackbarQueueItem(key = data) { isVisible, onExitFinished ->
                    val a11yModifier = Modifier.semantics {
                        if (isVisible) {
                            liveRegion = LiveRegionMode.Polite
                        }
                        dismiss {
                            data.dismiss()
                            true
                        }
                    }

                    if (snackbar != null) {
                        // Custom snackbar composable: animate outer expand container with transparent surface
                        // so the caller's Snackbar owns its pill styling cleanly.
                        M3VerticalExpandContainer(
                            visible = isVisible,
                            spec = M3Transitions.SnackbarVerticalExpand,
                            anchorEdge = M3Transitions.AnchorEdge.BOTTOM,
                            shape = RoundedCornerShape(12.dp),
                            containerColor = androidx.compose.ui.graphics.Color.Transparent,
                            topCornerRadius = 12.dp,
                            bottomCornerRadius = 12.dp,
                            modifier = a11yModifier,
                            onExitFinished = onExitFinished
                        ) {
                            snackbar(data)
                        }
                    } else {
                        // Default M3 snackbar: split pill surface and text onto decoupled tracks
                        // exactly matching GM3-Transitions-TransitionPatterns-7-3-v01.mp4.
                        M3VerticalExpandContainer(
                            visible = isVisible,
                            spec = M3Transitions.SnackbarVerticalExpand,
                            anchorEdge = M3Transitions.AnchorEdge.BOTTOM,
                            shape = RoundedCornerShape(12.dp),
                            containerColor = MaterialTheme.colorScheme.inverseSurface,
                            shadowElevation = 6.dp,
                            fillWidth = true,
                            topCornerRadius = 12.dp,
                            bottomCornerRadius = 12.dp,
                            modifier = a11yModifier
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .widthIn(max = 600.dp)
                                .fillMaxWidth(),
                            onExitFinished = onExitFinished
                        ) {
                            AppSnackbarRowContent(data = data)
                        }
                    }
                }
            )
        }
    }

    Box(modifier = modifier, contentAlignment = Alignment.BottomCenter) {
        state.scope = currentRecomposeScope
        state.items.forEach { item ->
            val data = item.key ?: return@forEach
            key(data) {
                val isVisible = data == state.current
                item.content(isVisible) {
                    if (data != state.current) {
                        state.items.removeAll { it.key == data }
                        state.scope?.invalidate()
                    }
                }
            }
        }
    }
}

@Composable
private fun AppSnackbarRowContent(data: SnackbarData) {
    val actionLabel = data.visuals.actionLabel
    val contentColor = MaterialTheme.colorScheme.inverseOnSurface
    val actionColor = MaterialTheme.colorScheme.inversePrimary

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = 16.dp,
                end = if (actionLabel != null || data.visuals.withDismissAction) 8.dp else 16.dp,
                top = 8.dp,
                bottom = 8.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = data.visuals.message,
            style = MaterialTheme.typography.bodyMedium,
            color = contentColor,
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 6.dp)
        )
        if (actionLabel != null) {
            Spacer(modifier = Modifier.width(8.dp))
            TextButton(
                onClick = { data.performAction() },
                colors = ButtonDefaults.textButtonColors(contentColor = actionColor)
            ) {
                Text(text = actionLabel)
            }
        }
        if (data.visuals.withDismissAction) {
            IconButton(onClick = { data.dismiss() }) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(android.R.string.cancel),
                    tint = contentColor
                )
            }
        }
    }
}

private class SnackbarFadeQueueState<T> {
    var current: Any? = Any()
    val items = mutableListOf<SnackbarQueueItem<T>>()
    var scope: RecomposeScope? = null
}

private class SnackbarQueueItem<T>(
    val key: T,
    val content: @Composable (isVisible: Boolean, onExitFinished: () -> Unit) -> Unit
)

private fun SnackbarDuration.toMillisCompat(
    hasAction: Boolean,
    accessibilityManager: AccessibilityManager?
): Long {
    val original = when (this) {
        SnackbarDuration.Indefinite -> Long.MAX_VALUE
        SnackbarDuration.Long -> 10000L
        SnackbarDuration.Short -> 4000L
    }
    return accessibilityManager?.calculateRecommendedTimeoutMillis(
        originalTimeoutMillis = original,
        containsIcons = true,
        containsText = true,
        containsControls = hasAction
    ) ?: original
}
