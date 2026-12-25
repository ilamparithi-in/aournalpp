package dev.ilamparithi.aournalpp.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBoxScope
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.MenuItemColors
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import dev.ilamparithi.aournalpp.ui.animation.M3Transitions
import dev.ilamparithi.aournalpp.ui.animation.M3VerticalExpandContainer

/**
 * Material 3 Expressive Menu Defaults & Components.
 * Standardizes rounded shapes (16dp container, 10dp items), surfaceContainer colors,
 * subtle border outline, and inset dividers across all dropdowns and menus in the app.
 */
object AppMenuDefaults {
    val MenuContainerShape = RoundedCornerShape(16.dp)
    val AttachedBelowShape = RoundedCornerShape(topStart = 0.dp, topEnd = 0.dp, bottomStart = 16.dp, bottomEnd = 16.dp)
    val AttachedAboveShape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 0.dp, bottomEnd = 0.dp)
    val MenuItemShape = RoundedCornerShape(10.dp)
    val AnchorFieldShape = RoundedCornerShape(12.dp)
    val anchorFieldShape: Shape get() = AnchorFieldShape

    val ShadowElevation: Dp = 3.dp
    val TonalElevation: Dp = 2.dp

    val ItemHorizontalPadding = 6.dp
    val ItemVerticalPadding = 2.dp

    @Composable
    fun containerColor(): Color = MaterialTheme.colorScheme.surfaceContainer

    @Composable
    fun border(): BorderStroke = BorderStroke(
        width = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    )

    @Composable
    fun InsetDivider(modifier: Modifier = Modifier) {
        HorizontalDivider(
            modifier = modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        )
    }
}

/**
 * Locks placement and [M3Transitions.AnchorEdge] ONCE on the very first calculation per popup
 * open session. Because [M3VerticalExpandContainer] runs with `preserveOuterBounds = true`,
 * `popupContentSize` is ALWAYS the true final `(width x fullHeight)` on frame 0 — so the popup
 * picks the right side once, never flips mid-animation, and never vibrates.
 */
@Immutable
private class AppDropdownMenuPositionProvider(
    val contentOffset: DpOffset,
    val density: Density,
    val alignFlushToAnchorStart: Boolean = false,
    val onFirstPositionResolved: (M3Transitions.AnchorEdge) -> Unit = {}
) : PopupPositionProvider {
    private var hasLocked = false
    private var lockedOffset = IntOffset.Zero

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        if (hasLocked) return lockedOffset

        val margin = if (alignFlushToAnchorStart) 0 else with(density) { 8.dp.roundToPx() }
        val offsetX = with(density) { contentOffset.x.roundToPx() } *
            if (layoutDirection == LayoutDirection.Ltr) 1 else -1
        val offsetY = with(density) { contentOffset.y.roundToPx() }

        val x = if (alignFlushToAnchorStart) {
            val maxX = maxOf(0, windowSize.width - popupContentSize.width)
            (anchorBounds.left + offsetX).coerceIn(0, maxX)
        } else {
            val xLeftAligned = anchorBounds.left + offsetX
            val xRightAligned = anchorBounds.right - popupContentSize.width + offsetX
            val isAnchorOnRight = (anchorBounds.left + anchorBounds.right) / 2 > windowSize.width / 2
            val xCandidates = if (layoutDirection == LayoutDirection.Ltr) {
                if (isAnchorOnRight) listOf(xRightAligned, xLeftAligned) else listOf(xLeftAligned, xRightAligned)
            } else {
                if (isAnchorOnRight) listOf(xLeftAligned, xRightAligned) else listOf(xRightAligned, xLeftAligned)
            }
            val maxX = maxOf(margin, windowSize.width - popupContentSize.width - margin)
            xCandidates.firstOrNull { it in margin..maxX } ?: xCandidates.first().coerceIn(margin, maxX)
        }

        val yBelow = anchorBounds.bottom + offsetY
        val yAbove = anchorBounds.top - popupContentSize.height - offsetY

        val maxY = maxOf(margin, windowSize.height - popupContentSize.height - margin)
        val y = when {
            yBelow + popupContentSize.height <= windowSize.height - margin -> yBelow
            yAbove >= margin -> yAbove
            anchorBounds.top > windowSize.height - anchorBounds.bottom -> yAbove.coerceAtLeast(margin)
            else -> yBelow.coerceAtMost(maxY)
        }

        val menuOffset = IntOffset(x, y)
        val menuBounds = IntRect(menuOffset, popupContentSize)
        val resolvedEdge = M3Transitions.resolveMenuAnchorEdge(
            anchorTop = anchorBounds.top,
            anchorBottom = anchorBounds.bottom,
            menuTop = menuBounds.top,
            menuBottom = menuBounds.bottom
        )
        lockedOffset = menuOffset
        hasLocked = true
        onFirstPositionResolved(resolvedEdge)
        return menuOffset
    }
}

/**
 * Shared popup host backing both [AppDropdownMenu] and [AppExposedDropdownMenu].
 * Uses `preserveOuterBounds = true` so placement is calculated once at full size (zero
 * side-flipping, zero WindowManager resizing vibration).
 */
@Composable
private fun AppMenuPopupHost(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    offset: DpOffset,
    scrollState: ScrollState,
    properties: PopupProperties,
    shape: Shape,
    containerColor: Color,
    tonalElevation: Dp,
    shadowElevation: Dp,
    border: BorderStroke?,
    attachedToAnchor: Boolean,
    contentModifier: Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    var isPopupOpen by remember { mutableStateOf(expanded) }
    var sessionToken by remember { mutableIntStateOf(0) }
    // Plain non-state holder written at most once inside calculatePosition; read on next frame if needed
    // without triggering mid-animation recomposition storms.
    var resolvedEdge by remember(sessionToken) { mutableStateOf(M3Transitions.AnchorEdge.TOP) }

    LaunchedEffect(expanded) {
        if (expanded) {
            sessionToken += 1
            isPopupOpen = true
        }
    }

    if (isPopupOpen) {
        val density = LocalDensity.current
        val popupPositionProvider = remember(sessionToken, offset, density, attachedToAnchor) {
            AppDropdownMenuPositionProvider(
                contentOffset = offset,
                density = density,
                alignFlushToAnchorStart = attachedToAnchor,
                onFirstPositionResolved = { edge ->
                    if (resolvedEdge != edge) {
                        resolvedEdge = edge
                    }
                }
            )
        }

        val effectiveShape = if (attachedToAnchor) {
            if (resolvedEdge == M3Transitions.AnchorEdge.BOTTOM) {
                AppMenuDefaults.AttachedAboveShape
            } else {
                AppMenuDefaults.AttachedBelowShape
            }
        } else {
            shape
        }

                Popup(
            popupPositionProvider = popupPositionProvider,
            onDismissRequest = onDismissRequest,
            properties = properties
        ) {
            val topCorner = if (attachedToAnchor && resolvedEdge == M3Transitions.AnchorEdge.TOP) 0.dp else 16.dp
            val bottomCorner = if (attachedToAnchor && resolvedEdge == M3Transitions.AnchorEdge.BOTTOM) 0.dp else 16.dp
            M3VerticalExpandContainer(
                visible = expanded,
                spec = M3Transitions.MenuVerticalExpand,
                anchorEdge = resolvedEdge,
                shape = effectiveShape,
                containerColor = containerColor,
                tonalElevation = tonalElevation,
                shadowElevation = shadowElevation,
                border = border,
                topCornerRadius = topCorner,
                bottomCornerRadius = bottomCorner,
                onExitFinished = {
                    if (!expanded) {
                        isPopupOpen = false
                    }
                }
            ) {
                Column(
                    modifier = contentModifier
                        .padding(vertical = 4.dp)
                        .width(IntrinsicSize.Max)
                        .verticalScroll(scrollState),
                    content = content
                )
            }
        }
    }
}

/**
 * Standard Material 3 Expressive DropdownMenu using the M3 transition-patterns
 * vertical-expand reveal (fixed width, crisp corners, zero bounce, locked edge-aware direction).
 */
@Composable
fun AppDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 4.dp),
    scrollState: ScrollState = rememberScrollState(),
    properties: PopupProperties = PopupProperties(focusable = true),
    shape: Shape = AppMenuDefaults.MenuContainerShape,
    containerColor: Color = AppMenuDefaults.containerColor(),
    tonalElevation: Dp = AppMenuDefaults.TonalElevation,
    shadowElevation: Dp = AppMenuDefaults.ShadowElevation,
    border: BorderStroke? = AppMenuDefaults.border(),
    @Suppress("UNUSED_PARAMETER") transformOrigin: TransformOrigin? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    AppMenuPopupHost(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        offset = offset,
        scrollState = scrollState,
        properties = properties,
        shape = shape,
        containerColor = containerColor,
        tonalElevation = tonalElevation,
        shadowElevation = shadowElevation,
        border = border,
        attachedToAnchor = false,
        contentModifier = modifier,
        content = content
    )
}

/**
 * Standard Material 3 Expressive ExposedDropdownMenu attached flush to the anchor text field
 * (`offset = 0.dp`, flat mating corners) sharing [AppMenuPopupHost]'s vertical-expand animation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExposedDropdownMenuBoxScope.AppExposedDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    scrollState: ScrollState = rememberScrollState(),
    matchAnchorWidth: Boolean = true,
    shape: Shape = AppMenuDefaults.MenuContainerShape,
    containerColor: Color = AppMenuDefaults.containerColor(),
    tonalElevation: Dp = AppMenuDefaults.TonalElevation,
    shadowElevation: Dp = AppMenuDefaults.ShadowElevation,
    border: BorderStroke? = AppMenuDefaults.border(),
    content: @Composable ColumnScope.() -> Unit
) {
    AppMenuPopupHost(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        offset = DpOffset(0.dp, 0.dp),
        scrollState = scrollState,
        properties = PopupProperties(focusable = true),
        shape = shape,
        containerColor = containerColor,
        tonalElevation = tonalElevation,
        shadowElevation = shadowElevation,
        border = border,
        attachedToAnchor = true,
        contentModifier = modifier.exposedDropdownSize(matchAnchorWidth),
        content = content
    )
}

/**
 * Material 3 Expressive DropdownMenuItem with rounded shape, selection state, and proper margins.
 */
@Composable
fun AppDropdownMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    colors: MenuItemColors? = null,
    contentPadding: PaddingValues = MenuDefaults.DropdownMenuItemContentPadding
) {
    val effectiveColors = colors ?: if (selected) {
        MenuDefaults.itemColors(
            textColor = MaterialTheme.colorScheme.onPrimaryContainer,
            leadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
            trailingIconColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
    } else {
        MenuDefaults.itemColors(
            textColor = MaterialTheme.colorScheme.onSurface,
            leadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            trailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    val effectiveLeadingIcon: (@Composable () -> Unit)? = when {
        selected && leadingIcon == null -> {
            {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        else -> leadingIcon
    }

    val effectiveTrailingIcon: (@Composable () -> Unit)? = when {
        selected && leadingIcon != null && trailingIcon == null -> {
            {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        else -> trailingIcon
    }

    val itemShape = AppMenuDefaults.MenuItemShape
    val backgroundColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        Color.Transparent
    }

    DropdownMenuItem(
        text = {
            ProvideTextStyle(
                value = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                ),
                content = text
            )
        },
        onClick = onClick,
        modifier = modifier
            .padding(
                horizontal = AppMenuDefaults.ItemHorizontalPadding,
                vertical = AppMenuDefaults.ItemVerticalPadding
            )
            .clip(itemShape)
            .background(backgroundColor, itemShape),
        leadingIcon = effectiveLeadingIcon,
        trailingIcon = effectiveTrailingIcon,
        enabled = enabled,
        colors = effectiveColors,
        contentPadding = contentPadding
    )
}
