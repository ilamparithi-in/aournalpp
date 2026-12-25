package dev.ilamparithi.aournalpp.ui.snap

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/**
 * Custom stacked-rectangles window switcher icon (replaces isometric `Icons.Default.Layers`).
 * Depicts two cleanly offset overlapping rounded rectangles matching M3 icon stroke weight.
 */
@Composable
fun WindowSwitcherIcon(
    color: Color,
    modifier: Modifier = Modifier.size(18.dp)
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = (w * 0.095f).coerceIn(1.3f, 2.2f)
        val radius = CornerRadius(w * 0.14f, w * 0.14f)
        val inset = stroke * 0.5f

        val rectW = w * 0.72f - stroke
        val rectH = h * 0.72f - stroke

        // Back rectangle (top-right offset)
        val backLeft = w - rectW - inset
        val backTop = inset
        drawRoundRect(
            color = color.copy(alpha = 0.78f),
            topLeft = Offset(backLeft, backTop),
            size = Size(rectW, rectH),
            cornerRadius = radius,
            style = Stroke(width = stroke)
        )

        // Front rectangle (bottom-left offset) with subtle cutout feel using background alpha gap
        val frontLeft = inset
        val frontTop = h - rectH - inset
        drawRoundRect(
            color = color,
            topLeft = Offset(frontLeft, frontTop),
            size = Size(rectW, rectH),
            cornerRadius = radius,
            style = Stroke(width = stroke)
        )
    }
}

/**
 * Dynamic snap layout icon that scales normalized `0.0..1.0` slots directly onto the icon box.
 * Supports `SINGLE`, `UNLOCKED`, built-in layouts (`SPLIT_TWO`, `SPLIT_THREE` ± mirrored,
 * `GRID_FOUR`), and **any custom parsed [SnapLayoutConfig]**.
 */
@Composable
fun SnapLayoutPreviewIcon(
    mode: SnapLayoutMode,
    color: Color,
    modifier: Modifier = Modifier.size(18.dp),
    config: SnapLayoutConfig? = null,
    isMirrored: Boolean = false,
    isLandscape: Boolean = true,
    dividerRatios: Map<String, Float> = emptyMap(),
    fillAlpha: Float = 0f
) {
    val normalizedRects = remember(mode, config, isMirrored, isLandscape, dividerRatios) {
        when {
            mode == SnapLayoutMode.SINGLE -> listOf(
                NormalizedRect(0, 0f, 0f, 1f, 1f)
            )
            mode == SnapLayoutMode.UNLOCKED -> emptyList()
            config != null -> {
                val variant = SnapGeometryEngine.getActiveVariant(
                    config = config,
                    isMirrored = isMirrored,
                    viewportWidth = if (isLandscape) 16 else 9,
                    viewportHeight = if (isLandscape) 9 else 16
                )
                SnapGeometryEngine.normalizeSlots(variant, dividerRatios)
            }
            else -> {
                val fallback = SnapLayoutConfigFile.createDefaultConfigurations()
                    .find { it.id == mode.id }
                if (fallback != null) {
                    val variant = SnapGeometryEngine.getActiveVariant(
                        config = fallback,
                        isMirrored = isMirrored,
                        viewportWidth = if (isLandscape) 16 else 9,
                        viewportHeight = if (isLandscape) 9 else 16
                    )
                    SnapGeometryEngine.normalizeSlots(variant, dividerRatios)
                } else {
                    listOf(
                        NormalizedRect(0, 0f, 0f, 0.5f, 1f),
                        NormalizedRect(1, 0.5f, 0f, 1f, 1f)
                    )
                }
            }
        }
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = (minOf(w, h) * 0.09f).coerceIn(1.3f, 2.0f)
        val radius = CornerRadius(minOf(w, h) * 0.14f, minOf(w, h) * 0.14f)

        if (mode == SnapLayoutMode.UNLOCKED) {
            // Free-floating panes motif representing unlocked desktop mode
            val inset = stroke * 0.5f
            val pw = w * 0.62f - stroke
            val ph = h * 0.58f - stroke
            drawRoundRect(
                color = color.copy(alpha = 0.72f),
                topLeft = Offset(w - pw - inset, inset),
                size = Size(pw, ph),
                cornerRadius = radius,
                style = Stroke(width = stroke)
            )
            drawRoundRect(
                color = color,
                topLeft = Offset(inset, h - ph - inset),
                size = Size(pw, ph),
                cornerRadius = radius,
                style = Stroke(width = stroke)
            )
            return@Canvas
        }

        val gap = (minOf(w, h) * 0.10f).coerceIn(1.5f, 3.0f)
        val halfGap = gap / 2f
        val outerInset = stroke * 0.5f

        for (rect in normalizedRects) {
            val padL = if (rect.left > 0.001f) halfGap else outerInset
            val padT = if (rect.top > 0.001f) halfGap else outerInset
            val padR = if (rect.right < 0.999f) halfGap else outerInset
            val padB = if (rect.bottom < 0.999f) halfGap else outerInset

            val left = rect.left * w + padL
            val top = rect.top * h + padT
            val right = rect.right * w - padR
            val bottom = rect.bottom * h - padB
            val rw = (right - left).coerceAtLeast(1f)
            val rh = (bottom - top).coerceAtLeast(1f)

            if (fillAlpha > 0f) {
                drawRoundRect(
                    color = color.copy(alpha = fillAlpha),
                    topLeft = Offset(left, top),
                    size = Size(rw, rh),
                    cornerRadius = radius
                )
            }
            drawRoundRect(
                color = color,
                topLeft = Offset(left, top),
                size = Size(rw, rh),
                cornerRadius = radius,
                style = Stroke(width = stroke)
            )
        }
    }
}
