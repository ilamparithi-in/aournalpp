package dev.ilamparithi.aournalpp.ui.snap

import android.content.Context
import android.util.Log
import java.io.File

/**
 * Loads, validates, migrates, and atomically persists normalized snap layout definitions
 * (`snap_layouts.json` v3) inside app-private storage.
 */
object SnapLayoutConfigFile {
    private const val TAG = "SnapLayoutConfigFile"
    const val CONFIG_FILENAME = "snap_layouts.json"

    fun getConfigDir(context: Context): File {
        val configDir = File(context.filesDir, "config")
        if (!configDir.exists()) {
            configDir.mkdirs()
        }
        return configDir
    }

    fun getConfigFile(context: Context): File {
        val configDir = getConfigDir(context)
        return resolveSafeChild(configDir, CONFIG_FILENAME)
    }

    /**
     * Canonical bounds check per ADR 0019 (SEC-03) so custom layout paths cannot escape [baseDir].
     */
    internal fun resolveSafeChild(baseDir: File, relativeName: String): File {
        val canonicalBase = baseDir.canonicalFile
        val candidate = File(canonicalBase, relativeName).canonicalFile
        if (candidate.parentFile != canonicalBase && !candidate.path.startsWith(canonicalBase.path + File.separator)) {
            throw SecurityException("Path traversal detected for snap layout file: '$relativeName'")
        }
        return candidate
    }

    fun loadConfigurations(context: Context): List<SnapLayoutConfig> {
        val file = getConfigFile(context)
        if (!file.exists()) {
            val defaults = createDefaultConfigurations()
            saveConfigurations(context, defaults)
            return defaults
        }

        if (file.length() > SnapLayoutValidator.MAX_CONFIG_FILE_BYTES) {
            Log.w(TAG, "$CONFIG_FILENAME exceeds max size (${file.length()} bytes); falling back to defaults")
            return createDefaultConfigurations()
        }

        return try {
            val content = file.readText(Charsets.UTF_8)
            val result = SnapLayoutValidator.parseSnapLayoutsJson(content)
            if (result.errors.isNotEmpty()) {
                Log.w(TAG, "Validation issues in $CONFIG_FILENAME: ${result.errors.joinToString("; ")}")
            }
            if (result.configs.isEmpty()) {
                val defaults = createDefaultConfigurations()
                saveConfigurations(context, defaults)
                defaults
            } else {
                val gridConfig = result.configs.find { it.id == SnapLayoutMode.GRID_FOUR.id }
                if (result.migratedFromLegacy && (gridConfig == null || gridConfig.landscape.dividers.size < 4)) {
                    val defaults = createDefaultConfigurations()
                    saveConfigurations(context, defaults)
                    defaults
                } else {
                    if (result.migratedFromLegacy) {
                        saveConfigurations(context, result.configs)
                    }
                    result.configs
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse $CONFIG_FILENAME, falling back to defaults", e)
            createDefaultConfigurations()
        }
    }

    /**
     * Imports a user-supplied JSON layout string, validating strictly before merging into
     * app-private `snap_layouts.json`. Returns validation errors on failure without modifying disk.
     */
    fun importCustomLayout(context: Context, jsonContent: String): Result<SnapLayoutConfig> {
        val parsed = SnapLayoutValidator.parseSnapLayoutsJson(jsonContent)
        if (parsed.errors.isNotEmpty() || parsed.configs.isEmpty()) {
            val msg = parsed.errors.ifEmpty { listOf("No valid layout found") }.joinToString("; ")
            return Result.failure(IllegalArgumentException(msg))
        }
        val imported = parsed.configs.first().copy(builtIn = false)
        val existing = loadConfigurations(context).filterNot { it.id == imported.id }
        saveConfigurations(context, existing + imported)
        return Result.success(imported)
    }

    fun saveConfigurations(context: Context, configs: List<SnapLayoutConfig>) {
        try {
            val file = getConfigFile(context)
            val tmpFile = resolveSafeChild(file.parentFile ?: getConfigDir(context), "$CONFIG_FILENAME.tmp")
            tmpFile.writeText(SnapLayoutValidator.serializeConfigs(configs), Charsets.UTF_8)
            if (!tmpFile.renameTo(file)) {
                file.writeText(tmpFile.readText(Charsets.UTF_8), Charsets.UTF_8)
                tmpFile.delete()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save $CONFIG_FILENAME", e)
        }
    }

    fun createDefaultConfigurations(): List<SnapLayoutConfig> {
        return listOf(
            createSplitTwoConfig(),
            createSplitThreeConfig(),
            createGridFourConfig()
        )
    }

    private fun createSplitTwoConfig(): SnapLayoutConfig {
        val landDividers = listOf(
            DividerDef(id = "v1", orientation = DividerOrientation.VERTICAL, defaultRatio = 0.5f, minRatio = 0.15f, maxRatio = 0.85f)
        )
        val landSlots = listOf(
            SlotDef(slotIndex = 0, left = "0.0", top = "0.0", right = "v1", bottom = "1.0", role = "primary"),
            SlotDef(slotIndex = 1, left = "v1", top = "0.0", right = "1.0", bottom = "1.0", role = "secondary")
        )

        val portDividers = listOf(
            DividerDef(id = "h1", orientation = DividerOrientation.HORIZONTAL, defaultRatio = 0.5f, minRatio = 0.15f, maxRatio = 0.85f)
        )
        val portSlots = listOf(
            SlotDef(slotIndex = 0, left = "0.0", top = "0.0", right = "1.0", bottom = "h1", role = "primary"),
            SlotDef(slotIndex = 1, left = "0.0", top = "h1", right = "1.0", bottom = "1.0", role = "secondary")
        )

        return SnapLayoutConfig(
            id = SnapLayoutMode.SPLIT_TWO.id,
            name = SnapLayoutMode.SPLIT_TWO.title,
            minWindows = 2,
            builtIn = true,
            landscape = LayoutVariant(dividers = landDividers, slots = landSlots),
            portrait = LayoutVariant(dividers = portDividers, slots = portSlots)
        )
    }

    private fun createSplitThreeConfig(): SnapLayoutConfig {
        val landDividers = listOf(
            DividerDef(id = "v1", orientation = DividerOrientation.VERTICAL, defaultRatio = 0.5f, minRatio = 0.15f, maxRatio = 0.85f),
            DividerDef(id = "h1", orientation = DividerOrientation.HORIZONTAL, defaultRatio = 0.5f, minRatio = 0.15f, maxRatio = 0.85f, start = "v1", end = "1.0")
        )
        val landSlots = listOf(
            SlotDef(slotIndex = 0, left = "0.0", top = "0.0", right = "v1", bottom = "1.0", role = "primary"),
            SlotDef(slotIndex = 1, left = "v1", top = "0.0", right = "1.0", bottom = "h1", role = "secondary"),
            SlotDef(slotIndex = 2, left = "v1", top = "h1", right = "1.0", bottom = "1.0", role = "secondary")
        )

        val landMirroredDividers = listOf(
            DividerDef(id = "v1", orientation = DividerOrientation.VERTICAL, defaultRatio = 0.5f, minRatio = 0.15f, maxRatio = 0.85f),
            DividerDef(id = "h1", orientation = DividerOrientation.HORIZONTAL, defaultRatio = 0.5f, minRatio = 0.15f, maxRatio = 0.85f, start = "0.0", end = "v1")
        )
        val landMirroredSlots = listOf(
            SlotDef(slotIndex = 1, left = "0.0", top = "0.0", right = "v1", bottom = "h1", role = "secondary"),
            SlotDef(slotIndex = 2, left = "0.0", top = "h1", right = "v1", bottom = "1.0", role = "secondary"),
            SlotDef(slotIndex = 0, left = "v1", top = "0.0", right = "1.0", bottom = "1.0", role = "primary")
        )

        val portDividers = listOf(
            DividerDef(id = "h1", orientation = DividerOrientation.HORIZONTAL, defaultRatio = 0.5f, minRatio = 0.15f, maxRatio = 0.85f),
            DividerDef(id = "v1", orientation = DividerOrientation.VERTICAL, defaultRatio = 0.5f, minRatio = 0.15f, maxRatio = 0.85f, start = "h1", end = "1.0")
        )
        val portSlots = listOf(
            SlotDef(slotIndex = 0, left = "0.0", top = "0.0", right = "1.0", bottom = "h1", role = "primary"),
            SlotDef(slotIndex = 1, left = "0.0", top = "h1", right = "v1", bottom = "1.0", role = "secondary"),
            SlotDef(slotIndex = 2, left = "v1", top = "h1", right = "1.0", bottom = "1.0", role = "secondary")
        )

        val portMirroredDividers = listOf(
            DividerDef(id = "h1", orientation = DividerOrientation.HORIZONTAL, defaultRatio = 0.5f, minRatio = 0.15f, maxRatio = 0.85f),
            DividerDef(id = "v1", orientation = DividerOrientation.VERTICAL, defaultRatio = 0.5f, minRatio = 0.15f, maxRatio = 0.85f, start = "0.0", end = "h1")
        )
        val portMirroredSlots = listOf(
            SlotDef(slotIndex = 1, left = "0.0", top = "0.0", right = "v1", bottom = "h1", role = "secondary"),
            SlotDef(slotIndex = 2, left = "v1", top = "0.0", right = "1.0", bottom = "h1", role = "secondary"),
            SlotDef(slotIndex = 0, left = "0.0", top = "h1", right = "1.0", bottom = "1.0", role = "primary")
        )

        return SnapLayoutConfig(
            id = SnapLayoutMode.SPLIT_THREE.id,
            name = SnapLayoutMode.SPLIT_THREE.title,
            minWindows = 3,
            builtIn = true,
            landscape = LayoutVariant(dividers = landDividers, slots = landSlots),
            portrait = LayoutVariant(dividers = portDividers, slots = portSlots),
            mirroredLandscape = LayoutVariant(dividers = landMirroredDividers, slots = landMirroredSlots),
            mirroredPortrait = LayoutVariant(dividers = portMirroredDividers, slots = portMirroredSlots)
        )
    }

    private fun createGridFourConfig(): SnapLayoutConfig {
        val dividers = listOf(
            DividerDef(
                id = "v_top",
                orientation = DividerOrientation.VERTICAL,
                defaultRatio = 0.5f,
                minRatio = 0.15f,
                maxRatio = 0.85f,
                start = "0.0",
                end = "min(h_left, h_right)"
            ),
            DividerDef(
                id = "v_bottom",
                orientation = DividerOrientation.VERTICAL,
                defaultRatio = 0.5f,
                minRatio = 0.15f,
                maxRatio = 0.85f,
                start = "max(h_left, h_right)",
                end = "1.0"
            ),
            DividerDef(
                id = "h_left",
                orientation = DividerOrientation.HORIZONTAL,
                defaultRatio = 0.5f,
                minRatio = 0.15f,
                maxRatio = 0.85f,
                start = "0.0",
                end = "min(v_top, v_bottom)"
            ),
            DividerDef(
                id = "h_right",
                orientation = DividerOrientation.HORIZONTAL,
                defaultRatio = 0.5f,
                minRatio = 0.15f,
                maxRatio = 0.85f,
                start = "max(v_top, v_bottom)",
                end = "1.0"
            )
        )
        val slots = listOf(
            SlotDef(slotIndex = 0, left = "0.0", top = "0.0", right = "v_top", bottom = "h_left"),
            SlotDef(slotIndex = 1, left = "v_top", top = "0.0", right = "1.0", bottom = "h_right"),
            SlotDef(slotIndex = 2, left = "0.0", top = "h_left", right = "v_bottom", bottom = "1.0"),
            SlotDef(slotIndex = 3, left = "v_bottom", top = "h_right", right = "1.0", bottom = "1.0")
        )

        return SnapLayoutConfig(
            id = SnapLayoutMode.GRID_FOUR.id,
            name = SnapLayoutMode.GRID_FOUR.title,
            minWindows = 4,
            builtIn = true,
            landscape = LayoutVariant(dividers = dividers, slots = slots),
            portrait = LayoutVariant(dividers = dividers, slots = slots)
        )
    }
}
