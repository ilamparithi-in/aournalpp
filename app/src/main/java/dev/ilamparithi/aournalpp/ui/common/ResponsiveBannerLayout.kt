package dev.ilamparithi.aournalpp.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal const val DEFAULT_BANNER_STACK_THRESHOLD_DP = 480f

/**
 * Pure predicate deciding whether a banner/settings row with text and an action button
 * should stack vertically to prevent squeezing text on narrow portrait screens or panes.
 */
internal fun shouldStackBannerAction(
    maxWidthDp: Float,
    thresholdDp: Float = DEFAULT_BANNER_STACK_THRESHOLD_DP
): Boolean = maxWidthDp < thresholdDp

/**
 * Responsive layout for banners and settings rows that pair an optional leading icon
 * and text block with a primary action button (and optional secondary footer action).
 *
 * - Wide containers (`maxWidth >= stackThreshold`): single horizontal row with the action at the end.
 * - Narrow containers (`maxWidth < stackThreshold`): full-width header row with the action placed below.
 */
@Composable
fun ResponsiveActionRow(
    modifier: Modifier = Modifier,
    stackThreshold: Dp = DEFAULT_BANNER_STACK_THRESHOLD_DP.dp,
    iconSpacing: Dp = 12.dp,
    actionSpacing: Dp = 12.dp,
    leadingIcon: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
    action: @Composable () -> Unit,
    secondaryAction: (@Composable () -> Unit)? = null
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val stack = shouldStackBannerAction(maxWidth.value, stackThreshold.value)

        if (stack) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(actionSpacing)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = if (leadingIcon != null) Alignment.Top else Alignment.CenterVertically
                ) {
                    if (leadingIcon != null) {
                        leadingIcon()
                        Spacer(modifier = Modifier.width(iconSpacing))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        content()
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (secondaryAction != null) {
                        Arrangement.SpaceBetween
                    } else {
                        Arrangement.End
                    }
                ) {
                    if (secondaryAction != null) {
                        secondaryAction()
                    }
                    action()
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(if (secondaryAction != null) 6.dp else 0.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (leadingIcon != null) {
                        leadingIcon()
                        Spacer(modifier = Modifier.width(iconSpacing))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        content()
                    }
                    Spacer(modifier = Modifier.width(actionSpacing))
                    action()
                }
                if (secondaryAction != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        secondaryAction()
                    }
                }
            }
        }
    }
}
