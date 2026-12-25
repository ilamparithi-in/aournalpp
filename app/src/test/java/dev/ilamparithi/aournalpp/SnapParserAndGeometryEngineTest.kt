package dev.ilamparithi.aournalpp

import dev.ilamparithi.aournalpp.runtime.ProcessSupervisor
import dev.ilamparithi.aournalpp.ui.snap.AnchorExpressionParser
import dev.ilamparithi.aournalpp.ui.snap.ForegroundPresentation
import dev.ilamparithi.aournalpp.ui.snap.SnapGeometryEngine
import dev.ilamparithi.aournalpp.ui.snap.SnapLayoutConfigFile
import dev.ilamparithi.aournalpp.ui.snap.SnapLayoutValidator
import dev.ilamparithi.aournalpp.ui.snap.SnapLayoutMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SnapParserAndGeometryEngineTest {

    @Test
    fun anchorParserHandlesNestedAndChainedExpressions() {
        val ratios = mapOf("v1" to 0.35f, "h1" to 0.6f, "h2" to 0.4f)
        assertEquals(0.4f, AnchorExpressionParser.parse("min(1.0 - v1, h2)").getOrThrow().eval(ratios), 0.0001f)
        assertEquals(0.65f, AnchorExpressionParser.parse("max(1.0 - v1, h1)").getOrThrow().eval(ratios), 0.0001f)
        assertEquals(0.55f, AnchorExpressionParser.parse("v1 + 0.3 - 0.1").getOrThrow().eval(ratios), 0.0001f)
        assertEquals(0.65f, AnchorExpressionParser.parse("1.0 - (v1 + 0.0)").getOrThrow().eval(ratios), 0.0001f)
        assertTrue(AnchorExpressionParser.parse("min(v1, )").isFailure)
        assertTrue(AnchorExpressionParser.parse("foo(v1)").isFailure)
        assertTrue(AnchorExpressionParser.parse("").isFailure)
    }

    @Test
    fun validatorAcceptsAllBuiltInDefaultConfigs() {
        val defaults = SnapLayoutConfigFile.createDefaultConfigurations()
        val result = SnapLayoutValidator.validateAll(defaults)
        assertTrue("Expected zero validation errors, got: ${result.errors}", result.errors.isEmpty())
        assertEquals(3, result.validConfigs.size)
    }

    @Test
    fun validatorAcceptsCustomNormalizedFivePaneLayout() {
        val customJson = """
            {
              "version": 3,
              "layouts": [
                {
                  "id": "custom_five",
                  "name": "Five Pane Focus",
                  "minWindows": 5,
                  "enabled": true,
                  "landscape": {
                    "dividers": [
                      { "id": "v1", "orientation": "VERTICAL", "defaultRatio": 0.5, "minRatio": 0.2, "maxRatio": 0.8 },
                      { "id": "h1", "orientation": "HORIZONTAL", "defaultRatio": 0.5, "minRatio": 0.2, "maxRatio": 0.8, "start": "0.0", "end": "v1" },
                      { "id": "h2", "orientation": "HORIZONTAL", "defaultRatio": 0.33, "minRatio": 0.15, "maxRatio": 0.6, "start": "v1", "end": "1.0" },
                      { "id": "h3", "orientation": "HORIZONTAL", "defaultRatio": 0.66, "minRatio": 0.4, "maxRatio": 0.85, "start": "v1", "end": "1.0" }
                    ],
                    "slots": [
                      { "slotIndex": 0, "left": "0.0", "top": "0.0", "right": "v1", "bottom": "h1" },
                      { "slotIndex": 1, "left": "0.0", "top": "h1", "right": "v1", "bottom": "1.0" },
                      { "slotIndex": 2, "left": "v1", "top": "0.0", "right": "1.0", "bottom": "h2" },
                      { "slotIndex": 3, "left": "v1", "top": "h2", "right": "1.0", "bottom": "h3" },
                      { "slotIndex": 4, "left": "v1", "top": "h3", "right": "1.0", "bottom": "1.0" }
                    ]
                  },
                  "portrait": {
                    "dividers": [
                      { "id": "h1", "orientation": "HORIZONTAL", "defaultRatio": 0.5, "minRatio": 0.2, "maxRatio": 0.8 },
                      { "id": "v1", "orientation": "VERTICAL", "defaultRatio": 0.5, "minRatio": 0.2, "maxRatio": 0.8, "start": "0.0", "end": "h1" },
                      { "id": "v2", "orientation": "VERTICAL", "defaultRatio": 0.33, "minRatio": 0.15, "maxRatio": 0.6, "start": "h1", "end": "1.0" },
                      { "id": "v3", "orientation": "VERTICAL", "defaultRatio": 0.66, "minRatio": 0.4, "maxRatio": 0.85, "start": "h1", "end": "1.0" }
                    ],
                    "slots": [
                      { "slotIndex": 0, "left": "0.0", "top": "0.0", "right": "v1", "bottom": "h1" },
                      { "slotIndex": 1, "left": "v1", "top": "0.0", "right": "1.0", "bottom": "h1" },
                      { "slotIndex": 2, "left": "0.0", "top": "h1", "right": "v2", "bottom": "1.0" },
                      { "slotIndex": 3, "left": "v2", "top": "h1", "right": "v3", "bottom": "1.0" },
                      { "slotIndex": 4, "left": "v3", "top": "h1", "right": "1.0", "bottom": "1.0" }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val result = SnapLayoutValidator.parseSnapLayoutsJson(customJson)
        assertTrue("Errors: ${result.errors}", result.errors.isEmpty())
        assertEquals(1, result.configs.size)
        assertFalse(result.migratedFromLegacy)

        val custom = result.configs.first()
        val geos = SnapGeometryEngine.calculateGeometries(custom.landscape, emptyMap(), 2560, 1600)
        assertEquals(5, geos.size)
        assertEquals(0, geos[0].x)
        assertEquals(1280, geos[0].width)
        assertEquals(2560, geos[2].x + geos[2].width)
        assertEquals(1600, geos[4].y + geos[4].height)
    }

    @Test
    fun validatorRejectsOverlappingUnknownDividerAndBadOrientation() {
        val badJson = """
            {
              "version": 3,
              "layouts": [
                {
                  "id": "bad_overlap",
                  "name": "Overlap",
                  "minWindows": 2,
                  "landscape": {
                    "dividers": [{ "id": "v1", "orientation": "VERTICAL", "defaultRatio": 0.5, "minRatio": 0.2, "maxRatio": 0.8 }],
                    "slots": [
                      { "slotIndex": 0, "left": "0.0", "top": "0.0", "right": "0.7", "bottom": "1.0" },
                      { "slotIndex": 1, "left": "0.3", "top": "0.0", "right": "1.0", "bottom": "1.0" }
                    ]
                  },
                  "portrait": {
                    "dividers": [{ "id": "h1", "orientation": "DIAGONAL", "defaultRatio": 0.5, "minRatio": 0.2, "maxRatio": 0.8 }],
                    "slots": [
                      { "slotIndex": 0, "left": "0.0", "top": "0.0", "right": "1.0", "bottom": "missing_div" },
                      { "slotIndex": 1, "left": "0.0", "top": "0.5", "right": "1.0", "bottom": "1.0" }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()
        val result = SnapLayoutValidator.parseSnapLayoutsJson(badJson)
        assertTrue(result.configs.isEmpty())
        assertTrue(result.errors.isNotEmpty())
    }

    @Test
    fun findSwitchTargetBlocksNonSplitStagePresentations() {
        val batch = listOf(
            ProcessSupervisor.WindowSnapAssignment("win1", 0, 0, 960, 1200),
            ProcessSupervisor.WindowSnapAssignment("win2", 960, 0, 960, 1200)
        )
        // Repro case: win3 is FullscreenOverlay over win1+win2 -> NEVER intercept!
        assertNull(
            SnapGeometryEngine.findSwitchTarget(
                presentation = ForegroundPresentation.FullscreenOverlay("win3"),
                assignments = batch,
                activeWindowId = "win3",
                touchX = 200f,
                touchY = 500f
            )
        )
        assertNull(
            SnapGeometryEngine.findSwitchTarget(
                presentation = ForegroundPresentation.Single,
                assignments = batch,
                activeWindowId = "win1",
                touchX = 1200f,
                touchY = 500f
            )
        )
        assertNull(
            SnapGeometryEngine.findSwitchTarget(
                presentation = ForegroundPresentation.UnlockedDesktop,
                assignments = batch,
                activeWindowId = "win1",
                touchX = 1200f,
                touchY = 500f
            )
        )
        // Inside SplitStage: tapping inactive win2 returns win2, tapping active win1 returns null
        assertEquals(
            "win2",
            SnapGeometryEngine.findSwitchTarget(
                presentation = ForegroundPresentation.SplitStage,
                assignments = batch,
                activeWindowId = "win1",
                touchX = 1200f,
                touchY = 500f
            )
        )
        assertNull(
            SnapGeometryEngine.findSwitchTarget(
                presentation = ForegroundPresentation.SplitStage,
                assignments = batch,
                activeWindowId = "win1",
                touchX = 200f,
                touchY = 500f
            )
        )
    }

    @Test
    fun computeAssignmentsPureDoesNotMutateInputMap() {
        val defaults = SnapLayoutConfigFile.createDefaultConfigurations()
        val splitTwo = defaults.first { it.id == SnapLayoutMode.SPLIT_TWO.id }
        val inputSlots = mutableMapOf(0 to "win1")
        val windows = listOf(
            ProcessSupervisor.X11WindowInfo("win1", "A", isActive = true),
            ProcessSupervisor.X11WindowInfo("win2", "B", isActive = false),
            ProcessSupervisor.X11WindowInfo("win3", "C", isActive = false)
        )
        val result = SnapGeometryEngine.computeAssignmentsPure(
            mode = SnapLayoutMode.SPLIT_TWO,
            config = splitTwo,
            isMirrored = false,
            dividerRatios = emptyMap(),
            existingAssignments = inputSlots,
            viewportWidth = 2000,
            viewportHeight = 1200,
            openWindows = windows
        )
        assertEquals(mapOf(0 to "win1"), inputSlots)
        assertEquals(mapOf(0 to "win1", 1 to "win2"), result.slotAssignments)
    }
}
