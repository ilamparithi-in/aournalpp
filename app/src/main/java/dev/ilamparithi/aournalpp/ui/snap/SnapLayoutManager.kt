package dev.ilamparithi.aournalpp.ui.snap

import android.content.Context
import dev.ilamparithi.aournalpp.runtime.ProcessSupervisor

/**
 * Compatibility stateful wrapper delegating all parsing, expression evaluation, geometry
 * scaling, and hit-testing directly to [SnapGeometryEngine].
 */
class SnapLayoutManager(context: Context? = null) {

    private var configs: List<SnapLayoutConfig> = context?.let {
        SnapLayoutConfigFile.loadConfigurations(it)
    } ?: SnapLayoutConfigFile.createDefaultConfigurations()

    var activeMode: SnapLayoutMode = SnapLayoutMode.SINGLE
        private set

    var isMirrored: Boolean = false
        private set

    val dividerRatios = mutableMapOf<String, Float>()
    val slotAssignments = mutableMapOf<Int, String>()

    fun getConfigs(): List<SnapLayoutConfig> = configs

    fun setConfigs(newConfigs: List<SnapLayoutConfig>) {
        configs = newConfigs
    }

    fun setMode(mode: SnapLayoutMode, mirrored: Boolean = false) {
        activeMode = mode
        isMirrored = mirrored
    }

    fun toggleMirrored() {
        isMirrored = !isMirrored
    }

    fun getAvailableModes(openWindowCount: Int): List<SnapLayoutMode> {
        val list = mutableListOf(SnapLayoutMode.SINGLE, SnapLayoutMode.UNLOCKED)
        val configMap = configs.associateBy { it.id }
        if (openWindowCount >= 2 && configMap[SnapLayoutMode.SPLIT_TWO.id]?.enabled != false) {
            list.add(SnapLayoutMode.SPLIT_TWO)
        }
        if (openWindowCount >= 3 && configMap[SnapLayoutMode.SPLIT_THREE.id]?.enabled != false) {
            list.add(SnapLayoutMode.SPLIT_THREE)
        }
        if (openWindowCount >= 4 && configMap[SnapLayoutMode.GRID_FOUR.id]?.enabled != false) {
            list.add(SnapLayoutMode.GRID_FOUR)
        }
        return list
    }

    fun updateDividerRatio(dividerId: String, ratio: Float) {
        val config = configs.find { it.id == activeMode.id } ?: return
        dividerRatios[dividerId] = SnapGeometryEngine.clampDividerRatio(config, dividerId, ratio)
    }

    fun resetDividerRatio(dividerId: String) {
        val config = configs.find { it.id == activeMode.id } ?: return
        dividerRatios[dividerId] = SnapGeometryEngine.defaultDividerRatio(config, dividerId)
    }

    fun resetDividerRatios() {
        dividerRatios.clear()
    }

    fun assignWindowToSlot(slotIndex: Int, windowId: String) {
        slotAssignments[slotIndex] = windowId
    }

    fun assignSlotAndAutoFillNthIfExact(
        slotIndex: Int,
        windowId: String,
        totalSlots: Int,
        allOpenWindows: List<ProcessSupervisor.X11WindowInfo>
    ): Boolean {
        slotAssignments.entries.removeAll { it.value == windowId && it.key != slotIndex }
        slotAssignments[slotIndex] = windowId

        if (allOpenWindows.size == totalSlots) {
            val unassignedSlots = (0 until totalSlots).filter { slotAssignments[it].isNullOrBlank() }
            if (unassignedSlots.size == 1) {
                val lastSlot = unassignedSlots.first()
                val assignedIds = slotAssignments.values.toSet()
                val remainingWin = allOpenWindows.firstOrNull { it.id !in assignedIds }
                if (remainingWin != null) {
                    slotAssignments[lastSlot] = remainingWin.id
                }
            }
        }

        return (0 until totalSlots).all { !slotAssignments[it].isNullOrBlank() }
    }

    fun clearAssignments() {
        slotAssignments.clear()
    }

    fun getActiveVariant(viewportWidth: Int, viewportHeight: Int): LayoutVariant? {
        val config = configs.find { it.id == activeMode.id } ?: return null
        return SnapGeometryEngine.getActiveVariant(config, isMirrored, viewportWidth, viewportHeight)
    }

    fun resolveAnchor(anchor: String, resolvedRatios: Map<String, Float>, defaultVal: Float): Float {
        return SnapGeometryEngine.resolveAnchor(anchor, resolvedRatios, defaultVal)
    }

    fun calculateGeometries(viewportWidth: Int, viewportHeight: Int): List<WindowSlotGeometry> {
        if (activeMode == SnapLayoutMode.SINGLE || activeMode == SnapLayoutMode.UNLOCKED) {
            return listOf(
                WindowSlotGeometry(
                    slotIndex = 0,
                    x = 0,
                    y = 0,
                    width = viewportWidth,
                    height = viewportHeight
                )
            )
        }
        val variant = getActiveVariant(viewportWidth, viewportHeight) ?: return emptyList()
        return SnapGeometryEngine.calculateGeometries(variant, dividerRatios, viewportWidth, viewportHeight)
    }

    fun calculateDividerGeometries(viewportWidth: Int, viewportHeight: Int): List<DividerGeometry> {
        if (activeMode == SnapLayoutMode.SINGLE || activeMode == SnapLayoutMode.UNLOCKED) {
            return emptyList()
        }
        val variant = getActiveVariant(viewportWidth, viewportHeight) ?: return emptyList()
        return SnapGeometryEngine.calculateDividerGeometries(variant, dividerRatios, viewportWidth, viewportHeight)
    }

    fun buildSnapAssignments(
        viewportWidth: Int,
        viewportHeight: Int,
        openWindows: List<ProcessSupervisor.X11WindowInfo>
    ): List<ProcessSupervisor.WindowSnapAssignment> {
        val config = configs.find { it.id == activeMode.id }
        val result = SnapGeometryEngine.computeAssignmentsPure(
            mode = activeMode,
            config = config,
            isMirrored = isMirrored,
            dividerRatios = dividerRatios,
            existingAssignments = slotAssignments,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            openWindows = openWindows
        )
        if (activeMode != SnapLayoutMode.SINGLE && activeMode != SnapLayoutMode.UNLOCKED) {
            slotAssignments.clear()
            slotAssignments.putAll(result.slotAssignments)
        }
        return result.snapAssignments
    }

    data class WindowCloseResolution(
        val newMode: SnapLayoutMode,
        val modeChanged: Boolean,
        val replacedSlotIndex: Int?,
        val replacementWindowId: String?,
        val updatedAssignments: Map<Int, String>
    )

    fun handleWindowClosed(
        currentOpenWindows: List<ProcessSupervisor.X11WindowInfo>,
        mruOrder: List<String> = emptyList()
    ): WindowCloseResolution {
        val currentCount = currentOpenWindows.size
        val currentOpenWindowIds = currentOpenWindows.map { it.id }.toSet()

        if (activeMode == SnapLayoutMode.UNLOCKED) {
            return WindowCloseResolution(
                newMode = SnapLayoutMode.UNLOCKED,
                modeChanged = false,
                replacedSlotIndex = null,
                replacementWindowId = null,
                updatedAssignments = emptyMap()
            )
        }

        val n = activeMode.minWindows
        val closedSlots = slotAssignments.filter { it.value !in currentOpenWindowIds }
        val survivingSlots = slotAssignments.filter { it.value in currentOpenWindowIds }

        if (currentCount < n) {
            val newMode = when {
                currentCount >= 4 -> SnapLayoutMode.GRID_FOUR
                currentCount == 3 -> SnapLayoutMode.SPLIT_THREE
                currentCount == 2 -> SnapLayoutMode.SPLIT_TWO
                else -> SnapLayoutMode.SINGLE
            }
            activeMode = newMode

            slotAssignments.clear()
            if (newMode == SnapLayoutMode.SINGLE) {
                val survivingWin = currentOpenWindows.find { it.isActive } ?: currentOpenWindows.firstOrNull()
                if (survivingWin != null) {
                    slotAssignments[0] = survivingWin.id
                }
            } else {
                val targetSlotCount = newMode.minWindows
                val orderedWindows = survivingSlots.entries.sortedBy { it.key }.map { it.value }.toMutableList()
                for ((id) in currentOpenWindows) {
                    if (id !in orderedWindows) {
                        orderedWindows.add(id)
                    }
                }
                for (i in 0 until minOf(targetSlotCount, orderedWindows.size)) {
                    slotAssignments[i] = orderedWindows[i]
                }
            }

            return WindowCloseResolution(
                newMode = newMode,
                modeChanged = true,
                replacedSlotIndex = null,
                replacementWindowId = null,
                updatedAssignments = slotAssignments.toMap()
            )
        }

        var replacedSlot: Int? = null
        var replacementId: String? = null

        if (closedSlots.isNotEmpty()) {
            val assignedIds = survivingSlots.values.toSet()
            val candidateBackground = currentOpenWindows.filter { it.id !in assignedIds }
            val sortedBackground = if (mruOrder.isNotEmpty()) {
                candidateBackground.sortedBy { win ->
                    val idx = mruOrder.indexOf(win.id)
                    if (idx >= 0) idx else Int.MAX_VALUE
                }
            } else {
                candidateBackground
            }

            var bgIdx = 0
            for ((slotIdx, _) in closedSlots) {
                if (bgIdx < sortedBackground.size) {
                    val bgWin = sortedBackground[bgIdx++]
                    slotAssignments[slotIdx] = bgWin.id
                    replacedSlot = slotIdx
                    replacementId = bgWin.id
                } else {
                    slotAssignments.remove(slotIdx)
                }
            }
        }

        for ((slotIdx, winId) in survivingSlots) {
            slotAssignments[slotIdx] = winId
        }

        val maxSlots = activeMode.minWindows
        slotAssignments.keys.filter { it >= maxSlots }.toList().forEach { slotAssignments.remove(it) }
        slotAssignments.entries.removeAll { it.value !in currentOpenWindowIds }

        return WindowCloseResolution(
            newMode = activeMode,
            modeChanged = false,
            replacedSlotIndex = replacedSlot,
            replacementWindowId = replacementId,
            updatedAssignments = slotAssignments.toMap()
        )
    }

    /**
     * Pure hit-test returning the inactive slotted window ID under `(touchX, touchY)`.
     * Never intercepts when the active window is not part of the split stage (e.g. a
     * fullscreen unassigned window opened over split mode).
     */
    fun findSwitchTarget(
        assignments: List<ProcessSupervisor.WindowSnapAssignment>,
        windows: List<ProcessSupervisor.X11WindowInfo>,
        touchX: Float,
        touchY: Float,
        presentation: ForegroundPresentation? = null
    ): String? {
        val currentActiveId = windows.find { it.isActive }?.id
        val effectivePresentation = presentation ?: when {
            activeMode == SnapLayoutMode.SINGLE -> ForegroundPresentation.Single
            activeMode == SnapLayoutMode.UNLOCKED -> ForegroundPresentation.UnlockedDesktop
            currentActiveId != null && assignments.any { it.windowId == currentActiveId } ->
                ForegroundPresentation.SplitStage
            currentActiveId != null -> ForegroundPresentation.FullscreenOverlay(currentActiveId)
            else -> ForegroundPresentation.Single
        }
        return SnapGeometryEngine.findSwitchTarget(
            presentation = effectivePresentation,
            assignments = assignments,
            activeWindowId = currentActiveId,
            touchX = touchX,
            touchY = touchY
        )
    }
}
