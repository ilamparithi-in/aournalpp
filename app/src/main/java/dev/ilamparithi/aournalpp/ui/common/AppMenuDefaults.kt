package dev.ilamparithi.aournalpp.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuBoxScope
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.MenuItemColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import dev.ilamparithi.aournalpp.ui.animation.AppAnimationSpecs
import dev.ilamparithi.aournalpp.ui.animation.LocalMotionPreferences
import dev.ilamparithi.aournalpp.ui.animation.SpringSlideTransition
import kotlinx.coroutines.launch
import androidx.compose.ui.window.PopupProperties
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Surface
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Material 3 Expressive Menu Defaults & Components.
 * Standardizes rounded shapes (16dp container, 10dp items), surfaceContainer colors,
 * subtle border outline, and inset dividers across all dropdowns and menus in the app.
 */
object AppMenuDefaults {
    val MenuContainerShape = RoundedCornerShape(16.dp)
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
 * Calculates transform origin for menu scaling animation so it springs outwards
 * directly from the anchor that triggered it (e.g. 3-dots button or card).
 */
private fun calculateMenuTransformOrigin(
    anchorBounds: IntRect,
    menuBounds: IntRect
): TransformOrigin {
    val pivotX = when {
        menuBounds.width == 0 -> 0.85f
        menuBounds.left >= anchorBounds.right -> 0f
        menuBounds.right <= anchorBounds.left -> 1f
        else -> {
            val intersectionLeft = maxOf(anchorBounds.left, menuBounds.left)
            val intersectionRight = minOf(anchorBounds.right, menuBounds.right)
            val centerX = (intersectionLeft + intersectionRight) / 2
            ((centerX - menuBounds.left).toFloat() / menuBounds.width).coerceIn(0f, 1f)
        }
    }
    val pivotY = when {
        menuBounds.height == 0 -> 0f
        menuBounds.top >= anchorBounds.bottom -> 0f
        menuBounds.bottom <= anchorBounds.top -> 1f
        else -> {
            val intersectionTop = maxOf(anchorBounds.top, menuBounds.top)
            val intersectionBottom = minOf(anchorBounds.bottom, menuBounds.bottom)
            val centerY = (intersectionTop + intersectionBottom) / 2
            ((centerY - menuBounds.top).toFloat() / menuBounds.height).coerceIn(0f, 1f)
        }
    }
    return TransformOrigin(pivotX, pivotY)
}

/**
 * Position provider for [AppDropdownMenu] that properly aligns to anchor bounds and screen edges.
 */
@Immutable
private class AppDropdownMenuPositionProvider(
    val contentOffset: DpOffset,
    val density: Density,
    val onPositionCalculated: (anchorBounds: IntRect, menuBounds: IntRect) -> Unit = { _, _ -> }
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val margin = with(density) { 8.dp.roundToPx() }
        val offsetX = with(density) { contentOffset.x.roundToPx() } * if (layoutDirection == LayoutDirection.Ltr) 1 else -1
        val offsetY = with(density) { contentOffset.y.roundToPx() }

        val xLeftAligned = anchorBounds.left + offsetX
        val xRightAligned = anchorBounds.right - popupContentSize.width + offsetX

        val isAnchorOnRight = (anchorBounds.left + anchorBounds.right) / 2 > windowSize.width / 2
        val xCandidates = if (layoutDirection == LayoutDirection.Ltr) {
            if (isAnchorOnRight) listOf(xRightAligned, xLeftAligned) else listOf(xLeftAligned, xRightAligned)
        } else {
            if (isAnchorOnRight) listOf(xLeftAligned, xRightAligned) else listOf(xRightAligned, xLeftAligned)
        }

        val maxX = maxOf(margin, windowSize.width - popupContentSize.width - margin)
        val x = xCandidates.firstOrNull { it in margin..maxX } ?: xCandidates.first().coerceIn(margin, maxX)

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
        onPositionCalculated(anchorBounds, menuBounds)
        return menuOffset
    }
}

/**
 * Standard Material 3 Expressive DropdownMenu with springy opening animation applied directly
 * to the context menu's background Surface (so items inside stay laid out and move with the card).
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
    transformOrigin: TransformOrigin? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val reduceMotion = LocalMotionPreferences.current.reduceAnimations
    var isPopupOpen by remember { mutableStateOf(expanded) }
    val menuScale = remember { Animatable(if (expanded && reduceMotion) 1f else 0.80f) }
    val menuAlpha = remember { Animatable(if (expanded && reduceMotion) 1f else 0f) }
    var calculatedTransformOrigin by remember { mutableStateOf(transformOrigin ?: TransformOrigin(0.85f, 0f)) }

    // Google Material 3 Expressive Motion Physics tokens for component expansion & popup menus:
    // - Fast Spatial (stiffness = 800f, damping = 0.6f): punchy, tactile elastic overshoot
    // - Fast Effects (stiffness = 3800f, damping = 1.0f): critical damping to prevent alpha flicker
    val scaleSpringSpec = remember {
        spring<Float>(
            dampingRatio = AppAnimationSpecs.FAST_SPATIAL_DAMPING, // 0.6f
            stiffness = AppAnimationSpecs.FAST_SPATIAL_STIFFNESS    // 800f
        )
    }
    val fadeSpringSpec = remember {
        spring<Float>(
            dampingRatio = AppAnimationSpecs.FAST_EFFECTS_DAMPING,  // 1.0f
            stiffness = AppAnimationSpecs.FAST_EFFECTS_STIFFNESS    // 3800f
        )
    }

    LaunchedEffect(expanded) {
        if (expanded) {
            isPopupOpen = true
            if (reduceMotion) {
                menuScale.snapTo(1f)
                menuAlpha.snapTo(1f)
            } else {
                menuScale.snapTo(0.80f)
                menuAlpha.snapTo(0f)
                launch {
                    menuScale.animateTo(
                        targetValue = 1f,
                        animationSpec = scaleSpringSpec
                    )
                }
                launch {
                    menuAlpha.animateTo(
                        targetValue = 1f,
                        animationSpec = fadeSpringSpec
                    )
                }
            }
        } else {
            if (isPopupOpen) {
                if (reduceMotion) {
                    isPopupOpen = false
                } else {
                    launch {
                        menuAlpha.animateTo(0f, animationSpec = fadeSpringSpec)
                    }
                    menuScale.animateTo(0.85f, animationSpec = scaleSpringSpec)
                    isPopupOpen = false
                }
            }
        }
    }

    if (isPopupOpen) {
        val density = LocalDensity.current
        val popupPositionProvider = remember(offset, density) {
            AppDropdownMenuPositionProvider(offset, density) { anchorBounds, menuBounds ->
                calculatedTransformOrigin = calculateMenuTransformOrigin(anchorBounds, menuBounds)
            }
        }

        Popup(
            popupPositionProvider = popupPositionProvider,
            onDismissRequest = onDismissRequest,
            properties = properties
        ) {
            Surface(
                modifier = Modifier.graphicsLayer {
                    scaleX = menuScale.value
                    scaleY = menuScale.value
                    alpha = menuAlpha.value
                    this.transformOrigin = transformOrigin ?: calculatedTransformOrigin
                },
                shape = shape,
                color = containerColor,
                tonalElevation = tonalElevation,
                shadowElevation = shadowElevation,
                border = border
            ) {
                Column(
                    modifier = modifier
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
 * Standard Material 3 Expressive ExposedDropdownMenu (for form text fields).
 */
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
    ExposedDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        scrollState = scrollState,
        matchAnchorWidth = matchAnchorWidth,
        shape = shape,
        containerColor = containerColor,
        tonalElevation = tonalElevation,
        shadowElevation = shadowElevation,
        border = border,
        content = content
    )
}

/**
 * Material 3 Expressive DropdownMenuItem with rounded shape, selection state, and proper margins.
 * Follows M3 Expressive (November 2025) vertical menu specifications:
 * - Selected items stand out with a vibrant container background (primaryContainer).
 * - Automatic checkmark indicator (Icons.Default.Check) for selected items.
 * - Rounded pill shape (10.dp) with vertical and horizontal internal spacing.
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
