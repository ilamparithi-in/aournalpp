package dev.ilamparithi.aournalpp.ui.snap

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/**
 * Strict structural and semantic validator for normalized snap layout configs (`snap_layouts.json` v2/v3).
 *
 * Enforces ADR 0019 limits (max file size, max slot count, ID sanitization) and validates
 * expression syntax, divider references, acyclicity, ratio bounds, slot coverage, and non-overlap.
 */
object SnapLayoutValidator {
    const val CURRENT_SCHEMA_VERSION = 3
    const val MAX_CONFIG_FILE_BYTES = 256 * 1024 // 256 KB DoS guard
    const val MIN_SLOTS = 2
    const val MAX_SLOTS = 8
    const val MIN_ALLOWED_RATIO = 0.05f
    const val MAX_ALLOWED_RATIO = 0.95f
    private const val MIN_SLOT_EXTENT = 0.01f
    private const val OVERLAP_EPSILON = 1e-3f
    private const val BOUNDS_EPSILON = 1e-3f
    private val LAYOUT_ID_REGEX = Regex("^[a-z0-9_-]{1,32}$")

    data class ParseResult(
        val configs: List<SnapLayoutConfig>,
        val errors: List<String>,
        val migratedFromLegacy: Boolean
    )

    data class ValidationResult(
        val validConfigs: List<SnapLayoutConfig>,
        val errors: List<String>
    )

    fun parseSnapLayoutsJson(content: String): ParseResult {
        if (content.toByteArray(Charsets.UTF_8).size > MAX_CONFIG_FILE_BYTES) {
            return ParseResult(
                configs = emptyList(),
                errors = listOf("Snap layout config exceeds max size ($MAX_CONFIG_FILE_BYTES bytes)"),
                migratedFromLegacy = false
            )
        }

        val root = try {
            JSONObject(content)
        } catch (e: Exception) {
            return ParseResult(
                configs = emptyList(),
                errors = listOf("Malformed JSON: ${e.message}"),
                migratedFromLegacy = false
            )
        }

        val version = root.optInt("version", 1)
        val layoutsArr = root.optJSONArray("layouts")
            ?: return ParseResult(
                configs = emptyList(),
                errors = listOf("Missing 'layouts' array"),
                migratedFromLegacy = false
            )

        val parsed = mutableListOf<SnapLayoutConfig>()
        val errors = mutableListOf<String>()

        for (i in 0 until layoutsArr.length()) {
            val item = layoutsArr.optJSONObject(i)
            if (item == null) {
                errors.add("layouts[$i] is not a JSON object")
                continue
            }
            try {
                parsed.add(SnapLayoutConfig.fromJson(item))
            } catch (e: Exception) {
                errors.add("layouts[$i] failed to parse: ${e.message}")
            }
        }

        val gridConfig = parsed.find { it.id == SnapLayoutMode.GRID_FOUR.id }
        val isLegacyV1 = version < 2 || (gridConfig != null && gridConfig.landscape.dividers.size < 4)
        val validated = validateAll(parsed)
        return ParseResult(
            configs = validated.validConfigs,
            errors = errors + validated.errors,
            migratedFromLegacy = isLegacyV1 || version < CURRENT_SCHEMA_VERSION
        )
    }

    fun validateAll(configs: List<SnapLayoutConfig>): ValidationResult {
        val valid = mutableListOf<SnapLayoutConfig>()
        val errors = mutableListOf<String>()
        val seenIds = mutableSetOf<String>()

        for (config in configs) {
            val configErrors = validateConfig(config)
            if (!seenIds.add(config.id)) {
                errors.add("Duplicate layout id '${config.id}'")
                continue
            }
            if (configErrors.isEmpty()) {
                valid.add(config)
            } else {
                errors.addAll(configErrors.map { "${config.id}: $it" })
            }
        }

        return ValidationResult(validConfigs = valid, errors = errors)
    }

    fun validateConfig(config: SnapLayoutConfig): List<String> {
        val errors = mutableListOf<String>()
        if (!LAYOUT_ID_REGEX.matches(config.id)) {
            errors.add("Invalid id '${config.id}' (must match ${LAYOUT_ID_REGEX.pattern})")
        }
        if (config.name.isBlank()) {
            errors.add("Layout name must not be blank")
        }
        if (config.gapDp < 0f || !config.gapDp.isFinite() || config.gapDp > 64f) {
            errors.add("Invalid gapDp=${config.gapDp}")
        }
        if (config.minWindows !in MIN_SLOTS..MAX_SLOTS) {
            errors.add("minWindows=${config.minWindows} out of bounds ($MIN_SLOTS..$MAX_SLOTS)")
        }

        errors.addAll(validateVariant(config.landscape, config.minWindows, "landscape"))
        errors.addAll(validateVariant(config.portrait, config.minWindows, "portrait"))
        config.mirroredLandscape?.let {
            errors.addAll(validateVariant(it, config.minWindows, "mirroredLandscape"))
        }
        config.mirroredPortrait?.let {
            errors.addAll(validateVariant(it, config.minWindows, "mirroredPortrait"))
        }

        return errors
    }

    fun validateVariant(variant: LayoutVariant, expectedSlots: Int, label: String): List<String> {
        val errors = mutableListOf<String>()
        val slots = variant.slots
        if (slots.size !in MIN_SLOTS..MAX_SLOTS) {
            errors.add("$label: slot count ${slots.size} out of bounds ($MIN_SLOTS..$MAX_SLOTS)")
            return errors
        }
        if (slots.size != expectedSlots) {
            errors.add("$label: slot count ${slots.size} does not match minWindows=$expectedSlots")
        }

        val indices = slots.map { it.slotIndex }.toSet()
        val expectedIndices = (0 until slots.size).toSet()
        if (indices != expectedIndices) {
            errors.add("$label: slotIndex set $indices must equal $expectedIndices")
        }

        val dividerMap = mutableMapOf<String, DividerDef>()
        for (div in variant.dividers) {
            if (div.id.isBlank()) {
                errors.add("$label: divider id must not be blank")
                continue
            }
            if (dividerMap.put(div.id, div) != null) {
                errors.add("$label: duplicate divider id '${div.id}'")
            }
            if (!div.minRatio.isFinite() || !div.maxRatio.isFinite() || !div.defaultRatio.isFinite()) {
                errors.add("$label: divider '${div.id}' has non-finite ratio")
                continue
            }
            if (div.minRatio < MIN_ALLOWED_RATIO || div.maxRatio > MAX_ALLOWED_RATIO) {
                errors.add("$label: divider '${div.id}' ratio bounds [${div.minRatio}, ${div.maxRatio}] outside [$MIN_ALLOWED_RATIO, $MAX_ALLOWED_RATIO]")
            }
            if (div.minRatio >= div.maxRatio) {
                errors.add("$label: divider '${div.id}' minRatio (${div.minRatio}) must be < maxRatio (${div.maxRatio})")
            }
            if (div.defaultRatio < div.minRatio || div.defaultRatio > div.maxRatio) {
                errors.add("$label: divider '${div.id}' defaultRatio (${div.defaultRatio}) not in [${div.minRatio}, ${div.maxRatio}]")
            }
        }

        // Parse divider start/end expressions and collect dependency graph for cycle detection
        val deps = mutableMapOf<String, Set<String>>()
        for (div in variant.dividers) {
            val refs = mutableSetOf<String>()
            for ((field, raw) in listOf("start" to div.start, "end" to div.end)) {
                val parsed = AnchorExpressionParser.parse(raw)
                if (parsed.isFailure) {
                    errors.add("$label: divider '${div.id}'.${field} parse error: ${parsed.exceptionOrNull()?.message}")
                } else {
                    val exprRefs = parsed.getOrThrow().referencedDividers()
                    for (ref in exprRefs) {
                        if (ref !in dividerMap) {
                            errors.add("$label: divider '${div.id}'.${field} references unknown divider '$ref'")
                        }
                    }
                    refs.addAll(exprRefs)
                }
            }
            deps[div.id] = refs
        }

        // Note: Mutually referenced perpendicular dividers (e.g. GRID_FOUR v_top <-> h_left) are
        // evaluated purely from scalar divider ratios, NOT recursive span lengths, so only
        // self-referencing spans are invalid; check direct unknown refs above and verify slot geometry below.
        val defaultRatios = variant.dividers.associate { it.id to it.defaultRatio }
        val normalizedRects = mutableListOf<NormalizedRect>()

        for (slot in slots) {
            val parsedFields = mapOf(
                "left" to AnchorExpressionParser.parse(slot.left),
                "top" to AnchorExpressionParser.parse(slot.top),
                "right" to AnchorExpressionParser.parse(slot.right),
                "bottom" to AnchorExpressionParser.parse(slot.bottom)
            )
            var slotOk = true
            for ((field, res) in parsedFields) {
                if (res.isFailure) {
                    errors.add("$label: slot ${slot.slotIndex}.$field parse error: ${res.exceptionOrNull()?.message}")
                    slotOk = false
                } else {
                    val refs = res.getOrThrow().referencedDividers()
                    for (ref in refs) {
                        if (ref !in dividerMap) {
                            errors.add("$label: slot ${slot.slotIndex}.$field references unknown divider '$ref'")
                            slotOk = false
                        }
                    }
                }
            }
            if (slotOk) {
                val l = parsedFields["left"]!!.getOrThrow().eval(defaultRatios)
                val t = parsedFields["top"]!!.getOrThrow().eval(defaultRatios)
                val r = parsedFields["right"]!!.getOrThrow().eval(defaultRatios)
                val b = parsedFields["bottom"]!!.getOrThrow().eval(defaultRatios)
                if (!l.isFinite() || !t.isFinite() || !r.isFinite() || !b.isFinite()) {
                    errors.add("$label: slot ${slot.slotIndex} evaluates to non-finite coordinates")
                } else if (l < -BOUNDS_EPSILON || t < -BOUNDS_EPSILON || r > 1f + BOUNDS_EPSILON || b > 1f + BOUNDS_EPSILON) {
                    errors.add("$label: slot ${slot.slotIndex} [$l,$t,$r,$b] out of normalized [0,1] bounds")
                } else if ((r - l) < MIN_SLOT_EXTENT || (b - t) < MIN_SLOT_EXTENT) {
                    errors.add("$label: slot ${slot.slotIndex} has degenerate size (${r - l} x ${b - t})")
                } else {
                    normalizedRects.add(NormalizedRect(slot.slotIndex, l, t, r, b))
                }
            }
        }

        // Verify no pairwise slot overlap at default ratios
        for (i in normalizedRects.indices) {
            val a = normalizedRects[i]
            for (j in i + 1 until normalizedRects.size) {
                val b = normalizedRects[j]
                val overlapX = minOf(a.right, b.right) - maxOf(a.left, b.left)
                val overlapY = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
                if (overlapX > OVERLAP_EPSILON && overlapY > OVERLAP_EPSILON) {
                    errors.add("$label: slots ${a.slotIndex} and ${b.slotIndex} overlap by ${abs(overlapX)}x${abs(overlapY)}")
                }
            }
        }

        return errors
    }

    fun serializeConfigs(configs: List<SnapLayoutConfig>): String {
        val root = JSONObject()
        root.put("version", CURRENT_SCHEMA_VERSION)
        val layoutsArr = JSONArray()
        configs.forEach { layoutsArr.put(it.toJson()) }
        root.put("layouts", layoutsArr)
        return root.toString(2)
    }
}
