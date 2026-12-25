package dev.ilamparithi.aournalpp.ui.snap

import dev.ilamparithi.aournalpp.runtime.ProcessSupervisor
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * Pure JVM geometry, scaling, hit-testing, and slot-resolution engine for snap layouts.
 *
 * Single source of truth consumed by:
 * - X11 window geometry snapping
 * - Dynamic toolbar & dropdown preview icons (`SnapLayoutPreviewIcon`)
 * - Active Workspace Portal stage rendering (`WorkspaceStageTile` / `ActiveWorkspacePortalScreen`)
 * - Split-screen touch-to-focus hit-testing
 * - `SnapDividerOverlay` and `SnapLayoutSegmentHost`
 *
 * Strictly side-effect free: never mutates caller state or touches Android APIs.
 */
object SnapGeometryEngine {
    private val compiledExprCache = ConcurrentHashMap<String, AnchorExpr>()

    fun compileAnchor(raw: String): AnchorExpr {
        val key = raw.trim()
        return compiledExprCache.getOrPut(key) {
            AnchorExpressionParser.parse(key).getOrElse { AnchorExpr.Literal(0f) }
        }
    }

    fun resolveAnchor(
        anchor: String,
        resolvedRatios: Map<String, Float>,
        defaultVal: Float
    ): Float {
        val trimmed = anchor.trim()
        return AnchorExpressionParser.parse(trimmed)
            .map { it.eval(resolvedRatios).coerceIn(0f, 1f) }
            .getOrDefault(defaultVal)
    }

    fun getActiveVariant(
        config: SnapLayoutConfig,
        isMirrored: Boolean,
        viewportWidth: Int,
        viewportHeight: Int
    ): LayoutVariant {
        val isLandscape = viewportWidth >= viewportHeight
        return if (isLandscape) {
            if (isMirrored && config.mirroredLandscape != null) config.mirroredLandscape else config.landscape
        } else {
            if (isMirrored && config.mirroredPortrait != null) config.mirroredPortrait else config.portrait
        }
    }

    fun resolveRatios(
        variant: LayoutVariant,
        dividerRatios: Map<String, Float>
    ): Map<String, Float> {
        val resolved = LinkedHashMap<String, Float>(variant.dividers.size)
        for (div in variant.dividers) {
            val raw = dividerRatios[div.id] ?: div.defaultRatio
            resolved[div.id] = raw.coerceIn(div.minRatio, div.maxRatio)
        }
        return resolved
    }

    /**
     * Evaluates normalized `0.0..1.0` slot rectangles for [variant], suitable for scaling
     * onto any X11 viewport, icon canvas, or Compose Portal tile.
     */
    fun normalizeSlots(
        variant: LayoutVariant,
        dividerRatios: Map<String, Float>
    ): List<NormalizedRect> {
        val resolvedRatios = resolveRatios(variant, dividerRatios)
        return variant.slots.map { slot ->
            val left = compileAnchor(slot.left).eval(resolvedRatios).coerceIn(0f, 1f)
            val top = compileAnchor(slot.top).eval(resolvedRatios).coerceIn(0f, 1f)
            val right = compileAnchor(slot.right).eval(resolvedRatios).coerceIn(0f, 1f)
            val bottom = compileAnchor(slot.bottom).eval(resolvedRatios).coerceIn(0f, 1f)
            NormalizedRect(
                slotIndex = slot.slotIndex,
                left = minOf(left, right),
                top = minOf(top, bottom),
                right = maxOf(left, right),
                bottom = maxOf(top, bottom)
            )
        }
    }

    /**
     * Scales normalized slot rects onto integer pixel coordinates `(viewportWidth x viewportHeight)`
     * using edge-aligned rounding so adjacent slots meet seamlessly without 1px gaps or overlap.
     */
    fun calculateGeometries(
        variant: LayoutVariant,
        dividerRatios: Map<String, Float>,
        viewportWidth: Int,
        viewportHeight: Int,
        gapPx: Int = 0
    ): List<WindowSlotGeometry> {
        if (viewportWidth <= 0 || viewportHeight <= 0) return emptyList()
        val halfGap = (gapPx.coerceAtLeast(0)) / 2
        val normalized = normalizeSlots(variant, dividerRatios)
        return normalized.map { rect ->
            val rawX = (rect.left * viewportWidth).roundToInt()
            val rawY = (rect.top * viewportHeight).roundToInt()
            val rawRight = (rect.right * viewportWidth).roundToInt()
            val rawBottom = (rect.bottom * viewportHeight).roundToInt()

            val padLeft = if (rect.left > 0.001f) halfGap else 0
            val padTop = if (rect.top > 0.001f) halfGap else 0
            val padRight = if (rect.right < 0.999f) halfGap else 0
            val padBottom = if (rect.bottom < 0.999f) halfGap else 0

            val x = (rawX + padLeft).coerceIn(0, viewportWidth - 1)
            val y = (rawY + padTop).coerceIn(0, viewportHeight - 1)
            val right = (rawRight - padRight).coerceIn(x + 1, viewportWidth)
            val bottom = (rawBottom - padBottom).coerceIn(y + 1, viewportHeight)

            WindowSlotGeometry(
                slotIndex = rect.slotIndex,
                x = x,
                y = y,
                width = (right - x).coerceAtLeast(1),
                height = (bottom - y).coerceAtLeast(1)
            )
        }
    }

    fun calculateDividerGeometries(
        variant: LayoutVariant,
        dividerRatios: Map<String, Float>,
        viewportWidth: Int,
        viewportHeight: Int
    ): List<DividerGeometry> {
        if (viewportWidth <= 0 || viewportHeight <= 0) return emptyList()
        val resolvedRatios = resolveRatios(variant, dividerRatios)
        return variant.dividers.map { div ->
            val ratio = resolvedRatios[div.id] ?: div.defaultRatio
            if (div.orientation == DividerOrientation.VERTICAL) {
                val x = (ratio * viewportWidth).roundToInt()
                val startY = (compileAnchor(div.start).eval(resolvedRatios).coerceIn(0f, 1f) * viewportHeight).roundToInt()
                val endY = (compileAnchor(div.end).eval(resolvedRatios).coerceIn(0f, 1f) * viewportHeight).roundToInt()
                DividerGeometry(
                    id = div.id,
                    orientation = DividerOrientation.VERTICAL,
                    x = x,
                    y = minOf(startY, endY),
                    length = kotlin.math.abs(endY - startY).coerceAtLeast(1),
                    currentRatio = ratio,
                    minRatio = div.minRatio,
                    maxRatio = div.maxRatio,
                    defaultRatio = div.defaultRatio
                )
            } else {
                val y = (ratio * viewportHeight).roundToInt()
                val startX = (compileAnchor(div.start).eval(resolvedRatios).coerceIn(0f, 1f) * viewportWidth).roundToInt()
                val endX = (compileAnchor(div.end).eval(resolvedRatios).coerceIn(0f, 1f) * viewportWidth).roundToInt()
                DividerGeometry(
                    id = div.id,
                    orientation = DividerOrientation.HORIZONTAL,
                    x = minOf(startX, endX),
                    y = y,
                    length = kotlin.math.abs(endX - startX).coerceAtLeast(1),
                    currentRatio = ratio,
                    minRatio = div.minRatio,
                    maxRatio = div.maxRatio,
                    defaultRatio = div.defaultRatio
                )
            }
        }
    }

    data class PureAssignmentResult(
        val slotAssignments: Map<Int, String>,
        val snapAssignments: List<ProcessSupervisor.WindowSnapAssignment>
    )

    /**
     * Purely computes slot assignments and X11 geometries without mutating any caller map.
     * Existing valid slot assignments are always retained so background/new windows (e.g. a
     * fullscreen 3rd note in `SPLIT_TWO`) never evict existing slotted windows.
     */
    fun computeAssignmentsPure(
        mode: SnapLayoutMode,
        config: SnapLayoutConfig?,
        isMirrored: Boolean,
        dividerRatios: Map<String, Float>,
        existingAssignments: Map<Int, String>,
        viewportWidth: Int,
        viewportHeight: Int,
        openWindows: List<ProcessSupervisor.X11WindowInfo>,
        gapPx: Int = 0
    ): PureAssignmentResult {
        if (openWindows.isEmpty()) {
            return PureAssignmentResult(emptyMap(), emptyList())
        }
        if (mode == SnapLayoutMode.SINGLE) {
            val activeWin = openWindows.find { it.isActive } ?: openWindows.first()
            return PureAssignmentResult(
                slotAssignments = mapOf(0 to activeWin.id),
                snapAssignments = listOf(
                    ProcessSupervisor.WindowSnapAssignment(
                        windowId = activeWin.id,
                        x = 0,
                        y = 0,
                        width = viewportWidth,
                        height = viewportHeight
                    )
                )
            )
        }
        if (mode == SnapLayoutMode.UNLOCKED || config == null) {
            return PureAssignmentResult(emptyMap(), emptyList())
        }

        val variant = getActiveVariant(config, isMirrored, viewportWidth, viewportHeight)
        val geometries = calculateGeometries(variant, dividerRatios, viewportWidth, viewportHeight, gapPx)
        val openWindowMap = openWindows.associateBy { it.id }

        val updatedSlots = LinkedHashMap<Int, String>()
        val remainingWindows = openWindows.toMutableList()

        // Pass 1: Keep valid existing slot assignments within bounds
        for (geo in geometries) {
            val existingId = existingAssignments[geo.slotIndex]
            if (existingId != null && existingId in openWindowMap && existingId !in updatedSlots.values) {
                updatedSlots[geo.slotIndex] = existingId
                remainingWindows.removeAll { it.id == existingId }
            }
        }

        // Pass 2: Fill empty slots from remaining unassigned windows (prefer active window for slot 0)
        val activeWin = openWindows.find { it.isActive }
        val snapList = mutableListOf<ProcessSupervisor.WindowSnapAssignment>()
        for (geo in geometries) {
            var winId = updatedSlots[geo.slotIndex]
            if (winId == null) {
                val candidate = if (geo.slotIndex == 0 && activeWin != null && remainingWindows.contains(activeWin)) {
                    activeWin
                } else {
                    remainingWindows.firstOrNull()
                }
                if (candidate != null) {
                    winId = candidate.id
                    updatedSlots[geo.slotIndex] = winId
                    remainingWindows.remove(candidate)
                }
            }
            if (winId != null && winId in openWindowMap) {
                snapList.add(
                    ProcessSupervisor.WindowSnapAssignment(
                        windowId = winId,
                        x = geo.x,
                        y = geo.y,
                        width = geo.width,
                        height = geo.height
                    )
                )
            }
        }

        return PureAssignmentResult(updatedSlots, snapList)
    }

    /**
     * Pure hit-test returning the inactive slotted window ID under `(touchX, touchY)`,
     * or `null` when touch-to-focus must NOT intercept (e.g. `Single`, `FullscreenOverlay`,
     * `UnlockedDesktop`, active slot tapped, or touch outside slots).
     */
    fun findSwitchTarget(
        presentation: ForegroundPresentation,
        assignments: List<ProcessSupervisor.WindowSnapAssignment>,
        activeWindowId: String?,
        touchX: Float,
        touchY: Float
    ): String? {
        if (presentation != ForegroundPresentation.SplitStage) return null
        if (assignments.size <= 1) return null
        val hit = assignments.firstOrNull { a ->
            touchX >= a.x.toFloat() && touchX < (a.x + a.width).toFloat() &&
                touchY >= a.y.toFloat() && touchY < (a.y + a.height).toFloat()
        } ?: return null
        return if (hit.windowId != activeWindowId) hit.windowId else null
    }

    /**
     * Shared slot-to-window resolution used by both Canvas and Active Workspace Portal
     * so stage panes and stashed window shelves can never disagree.
     */
    fun resolveEffectiveSlotMap(
        slotAssignments: Map<Int, String>,
        slotCount: Int,
        windowIds: List<String>
    ): Map<Int, String> {
        val validSet = windowIds.toSet()
        val result = LinkedHashMap<Int, String>()
        val used = mutableSetOf<String>()

        for (slotIdx in 0 until slotCount) {
            val assigned = slotAssignments[slotIdx]
            if (assigned != null && assigned in validSet && used.add(assigned)) {
                result[slotIdx] = assigned
            }
        }
        for (slotIdx in 0 until slotCount) {
            if (slotIdx in result) continue
            val fallback = windowIds.firstOrNull { it !in used } ?: break
            used.add(fallback)
            result[slotIdx] = fallback
        }
        return result
    }

    /**
     * Clamps a divider ratio against the divider definition found across any variant in [config].
     */
    fun clampDividerRatio(config: SnapLayoutConfig?, dividerId: String, ratio: Float): Float {
        if (config == null) return ratio.coerceIn(0.15f, 0.85f)
        val allDividers = buildList {
            addAll(config.landscape.dividers)
            addAll(config.portrait.dividers)
            config.mirroredLandscape?.dividers?.let { addAll(it) }
            config.mirroredPortrait?.dividers?.let { addAll(it) }
        }
        val def = allDividers.find { it.id == dividerId }
        val minR = def?.minRatio ?: 0.15f
        val maxR = def?.maxRatio ?: 0.85f
        return ratio.coerceIn(minR, maxR)
    }

    /**
     * Returns the default ratio for [dividerId] inside [config], or `0.5f` if unspecified.
     */
    fun defaultDividerRatio(config: SnapLayoutConfig?, dividerId: String): Float {
        if (config == null) return 0.5f
        val allDividers = buildList {
            addAll(config.landscape.dividers)
            addAll(config.portrait.dividers)
            config.mirroredLandscape?.dividers?.let { addAll(it) }
            config.mirroredPortrait?.dividers?.let { addAll(it) }
        }
        return allDividers.find { it.id == dividerId }?.defaultRatio ?: 0.5f
    }
}
