package dev.ilamparithi.aournalpp.ui.snap

import org.json.JSONArray
import org.json.JSONObject
import java.io.Serializable

enum class DividerOrientation {
    VERTICAL,
    HORIZONTAL;

    companion object {
        fun fromJsonString(raw: String?): DividerOrientation? = when (raw?.trim()?.uppercase()) {
            "VERTICAL" -> VERTICAL
            "HORIZONTAL" -> HORIZONTAL
            else -> null
        }
    }
}

enum class SnapLayoutMode(val id: String, val title: String, val minWindows: Int) {
    SINGLE("single", "Single Window", 1),
    SPLIT_TWO("split_two", "Two Windows (Split)", 2),
    SPLIT_THREE("split_three", "Three Windows", 3),
    GRID_FOUR("grid_four", "Four Windows (2x2)", 4),
    UNLOCKED("unlocked", "Unlock (Desktop Mode)", 1);

    companion object {
        fun fromId(id: String): SnapLayoutMode {
            return entries.find { it.id.equals(id, ignoreCase = true) } ?: SINGLE
        }
    }
}

/**
 * Explicit model of what is currently visible and interactive in the foreground of Canvas.
 *
 * Separating [activeMode][SnapLayoutState.activeMode] (the configured split group) from
 * [ForegroundPresentation] prevents unassigned fullscreen windows (e.g. a 3rd note opened
 * while 2 notes remain in `SPLIT_TWO`) from being intercepted by split touch/divider/preview logic.
 */
sealed interface ForegroundPresentation : Serializable {
    val id: String

    data object Single : ForegroundPresentation {
        override val id: String = "single"
    }

    data object SplitStage : ForegroundPresentation {
        override val id: String = "split_stage"
    }

    data class FullscreenOverlay(val windowId: String) : ForegroundPresentation {
        override val id: String = "fullscreen_overlay"
    }

    data object UnlockedDesktop : ForegroundPresentation {
        override val id: String = "unlocked"
    }

    companion object {
        fun fromPersisted(id: String?, overlayWindowId: String?): ForegroundPresentation = when (id) {
            "split_stage" -> SplitStage
            "fullscreen_overlay" -> if (!overlayWindowId.isNullOrBlank()) {
                FullscreenOverlay(overlayWindowId)
            } else {
                Single
            }
            "unlocked" -> UnlockedDesktop
            else -> Single
        }
    }
}

data class DividerDef(
    val id: String,
    val orientation: DividerOrientation,
    val defaultRatio: Float = 0.5f,
    val minRatio: Float = 0.15f,
    val maxRatio: Float = 0.85f,
    val start: String = "0.0",
    val end: String = "1.0"
) : Serializable {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("orientation", orientation.name)
        put("defaultRatio", defaultRatio.toDouble())
        put("minRatio", minRatio.toDouble())
        put("maxRatio", maxRatio.toDouble())
        put("start", start)
        put("end", end)
    }

    companion object {
        fun fromJson(json: JSONObject): DividerDef {
            val orientation = DividerOrientation.fromJsonString(json.optString("orientation", "VERTICAL"))
                ?: throw IllegalArgumentException("Invalid divider orientation: '${json.optString("orientation")}'")
            return DividerDef(
                id = json.optString("id", "d1"),
                orientation = orientation,
                defaultRatio = json.optDouble("defaultRatio", 0.5).toFloat(),
                minRatio = json.optDouble("minRatio", 0.15).toFloat(),
                maxRatio = json.optDouble("maxRatio", 0.85).toFloat(),
                start = json.optString("start", "0.0"),
                end = json.optString("end", "1.0")
            )
        }
    }
}

data class SlotDef(
    val slotIndex: Int,
    val left: String,
    val top: String,
    val right: String,
    val bottom: String,
    val role: String? = null
) : Serializable {
    fun toJson(): JSONObject = JSONObject().apply {
        put("slotIndex", slotIndex)
        put("left", left)
        put("top", top)
        put("right", right)
        put("bottom", bottom)
        if (!role.isNullOrBlank()) {
            put("role", role)
        }
    }

    companion object {
        fun fromJson(json: JSONObject): SlotDef {
            val roleVal = if (json.has("role") && !json.isNull("role")) json.optString("role").takeIf { it.isNotBlank() } else null
            return SlotDef(
                slotIndex = json.optInt("slotIndex", 0),
                left = json.optString("left", "0.0"),
                top = json.optString("top", "0.0"),
                right = json.optString("right", "1.0"),
                bottom = json.optString("bottom", "1.0"),
                role = roleVal
            )
        }
    }
}

data class LayoutVariant(
    val dividers: List<DividerDef>,
    val slots: List<SlotDef>
) : Serializable {
    fun toJson(): JSONObject = JSONObject().apply {
        val divArr = JSONArray()
        dividers.forEach { divArr.put(it.toJson()) }
        put("dividers", divArr)

        val slotArr = JSONArray()
        slots.forEach { slotArr.put(it.toJson()) }
        put("slots", slotArr)
    }

    companion object {
        fun fromJson(json: JSONObject): LayoutVariant {
            val divList = mutableListOf<DividerDef>()
            json.optJSONArray("dividers")?.let { arr ->
                for (i in 0 until arr.length()) {
                    divList.add(DividerDef.fromJson(arr.getJSONObject(i)))
                }
            }

            val slotList = mutableListOf<SlotDef>()
            json.optJSONArray("slots")?.let { arr ->
                for (i in 0 until arr.length()) {
                    slotList.add(SlotDef.fromJson(arr.getJSONObject(i)))
                }
            }

            return LayoutVariant(dividers = divList, slots = slotList)
        }
    }
}

data class SnapLayoutConfig(
    val id: String,
    val name: String,
    val minWindows: Int,
    val enabled: Boolean = true,
    val builtIn: Boolean = true,
    val gapDp: Float = 0f,
    val landscape: LayoutVariant,
    val portrait: LayoutVariant,
    val mirroredLandscape: LayoutVariant? = null,
    val mirroredPortrait: LayoutVariant? = null
) : Serializable {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("minWindows", minWindows)
        put("enabled", enabled)
        put("builtIn", builtIn)
        if (gapDp != 0f) {
            put("gapDp", gapDp.toDouble())
        }
        put("landscape", landscape.toJson())
        put("portrait", portrait.toJson())
        mirroredLandscape?.let { put("mirroredLandscape", it.toJson()) }
        mirroredPortrait?.let { put("mirroredPortrait", it.toJson()) }
    }

    companion object {
        fun fromJson(json: JSONObject): SnapLayoutConfig {
            val landscape = LayoutVariant.fromJson(json.getJSONObject("landscape"))
            val inferredMinWindows = json.optInt("minWindows", landscape.slots.size)
            val id = json.optString("id", "layout")
            val isBuiltInDefault = id == SnapLayoutMode.SPLIT_TWO.id ||
                id == SnapLayoutMode.SPLIT_THREE.id ||
                id == SnapLayoutMode.GRID_FOUR.id
            return SnapLayoutConfig(
                id = id,
                name = json.optString("name", "Snap Layout"),
                minWindows = inferredMinWindows,
                enabled = json.optBoolean("enabled", true),
                builtIn = json.optBoolean("builtIn", isBuiltInDefault),
                gapDp = json.optDouble("gapDp", 0.0).toFloat().coerceAtLeast(0f),
                landscape = landscape,
                portrait = LayoutVariant.fromJson(json.getJSONObject("portrait")),
                mirroredLandscape = json.optJSONObject("mirroredLandscape")?.let { LayoutVariant.fromJson(it) },
                mirroredPortrait = json.optJSONObject("mirroredPortrait")?.let { LayoutVariant.fromJson(it) }
            )
        }
    }
}

/**
 * Resolution-independent normalized slot rectangle (`0.0..1.0`).
 * Used identically for X11 geometry scaling, dynamic toolbar icons, dropdown previews, and Portal stage rendering.
 */
data class NormalizedRect(
    val slotIndex: Int,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) : Serializable {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
}

data class WindowSlotGeometry(
    val slotIndex: Int,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int
) : Serializable

data class DividerGeometry(
    val id: String,
    val orientation: DividerOrientation,
    val x: Int,
    val y: Int,
    val length: Int,
    val currentRatio: Float,
    val minRatio: Float,
    val maxRatio: Float,
    val defaultRatio: Float = 0.5f
) : Serializable

/**
 * Immutable single source of truth for the active snap layout configuration and slot state.
 */
data class SnapLayoutState(
    val configs: List<SnapLayoutConfig>,
    val activeMode: SnapLayoutMode = SnapLayoutMode.SINGLE,
    val activeLayoutId: String = SnapLayoutMode.SINGLE.id,
    val isMirrored: Boolean = false,
    val dividerRatios: Map<String, Float> = emptyMap(),
    val slotAssignments: Map<Int, String> = emptyMap(),
    val presentation: ForegroundPresentation = ForegroundPresentation.Single
) {
    val isSplitModeConfigured: Boolean
        get() = activeMode != SnapLayoutMode.SINGLE && activeMode != SnapLayoutMode.UNLOCKED

    val isSplitStageVisible: Boolean
        get() = isSplitModeConfigured && presentation == ForegroundPresentation.SplitStage

    fun activeConfig(): SnapLayoutConfig? {
        if (!isSplitModeConfigured) return null
        return configs.find { it.id == activeLayoutId } ?: configs.find { it.id == activeMode.id }
    }
}
