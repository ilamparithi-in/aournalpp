package dev.ilamparithi.aournalpp

import dev.ilamparithi.aournalpp.ui.animation.M3Transitions
import dev.ilamparithi.aournalpp.ui.settings.SettingsCategory
import dev.ilamparithi.aournalpp.ui.settings.SettingsTransitionHelper
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsTransitionTest {

    @Test
    fun testTwoPaneCategoryTransitionDirection() {
        // Navigating down the category hierarchy should slide forward
        assertTrue(
            SettingsTransitionHelper.isForwardCategoryTransition(
                initial = SettingsCategory.FILES_STORAGE,
                target = SettingsCategory.CLOUD_BACKUP_SYNC
            )
        )
        assertTrue(
            SettingsTransitionHelper.isForwardCategoryTransition(
                initial = SettingsCategory.CLOUD_BACKUP_SYNC,
                target = SettingsCategory.APPEARANCE_CANVAS
            )
        )
        assertTrue(
            SettingsTransitionHelper.isForwardCategoryTransition(
                initial = SettingsCategory.FILES_STORAGE,
                target = SettingsCategory.APPEARANCE_CANVAS
            )
        )
        assertTrue(
            SettingsTransitionHelper.isForwardCategoryTransition(
                initial = SettingsCategory.TOOLBAR,
                target = SettingsCategory.INPUT_STYLUS
            )
        )
        assertTrue(
            SettingsTransitionHelper.isForwardCategoryTransition(
                initial = SettingsCategory.DISPLAY_KEYBOARD,
                target = SettingsCategory.ABOUT
            )
        )

        // Navigating up the category hierarchy should slide backward
        assertFalse(
            SettingsTransitionHelper.isForwardCategoryTransition(
                initial = SettingsCategory.CLOUD_BACKUP_SYNC,
                target = SettingsCategory.FILES_STORAGE
            )
        )
        assertFalse(
            SettingsTransitionHelper.isForwardCategoryTransition(
                initial = SettingsCategory.APPEARANCE_CANVAS,
                target = SettingsCategory.FILES_STORAGE
            )
        )
        assertFalse(
            SettingsTransitionHelper.isForwardCategoryTransition(
                initial = SettingsCategory.ABOUT,
                target = SettingsCategory.SYSTEM_MAINTENANCE
            )
        )
        assertFalse(
            SettingsTransitionHelper.isForwardCategoryTransition(
                initial = SettingsCategory.INPUT_STYLUS,
                target = SettingsCategory.TOOLBAR
            )
        )
    }

    @Test
    fun testCompactCategoryTransitionDirection() {
        // Entering a detail screen from the category index (null -> Category) is forward
        assertTrue(
            SettingsTransitionHelper.isForwardCompactTransition(
                initial = null,
                target = SettingsCategory.FILES_STORAGE
            )
        )
        assertTrue(
            SettingsTransitionHelper.isForwardCompactTransition(
                initial = null,
                target = SettingsCategory.ABOUT
            )
        )

        // Backing out from a detail screen to the category index (Category -> null) is backward
        assertFalse(
            SettingsTransitionHelper.isForwardCompactTransition(
                initial = SettingsCategory.FILES_STORAGE,
                target = null
            )
        )
        assertFalse(
            SettingsTransitionHelper.isForwardCompactTransition(
                initial = SettingsCategory.ABOUT,
                target = null
            )
        )

        // Navigating directly between sections in compact mode follows category order
        assertTrue(
            SettingsTransitionHelper.isForwardCompactTransition(
                initial = SettingsCategory.FILES_STORAGE,
                target = SettingsCategory.TOOLBAR
            )
        )
        assertFalse(
            SettingsTransitionHelper.isForwardCompactTransition(
                initial = SettingsCategory.TOOLBAR,
                target = SettingsCategory.FILES_STORAGE
            )
        )
    }

    @Test
    fun testSettingsCategoryM3TransitionSpecs() {
        // Wide-screen sidebar category switching uses M3 Forward & backward (30dp easing + clean fade)
        val detailForwardSpec = M3Transitions.forwardBackward<SettingsCategory>(
            isForward = true,
            slideOffsetPx = 90,
            reduceAnimations = false
        )
        assertNotNull(detailForwardSpec)

        val detailBackwardSpec = M3Transitions.forwardBackward<SettingsCategory>(
            isForward = false,
            slideOffsetPx = 90,
            reduceAnimations = false
        )
        assertNotNull(detailBackwardSpec)

        // Reduced motion fallback
        val reducedSpec = M3Transitions.forwardBackward<SettingsCategory>(
            isForward = true,
            slideOffsetPx = 90,
            reduceAnimations = true
        )
        assertNotNull(reducedSpec)

        // Compact push-pop navigation uses M3 Forward & backward (30dp easing + clean fade)
        val compactForwardSpec = M3Transitions.forwardBackward<SettingsCategory?>(
            isForward = true,
            slideOffsetPx = 90,
            reduceAnimations = false
        )
        assertNotNull(compactForwardSpec)

        val compactBackwardSpec = M3Transitions.forwardBackward<SettingsCategory?>(
            isForward = false,
            slideOffsetPx = 90,
            reduceAnimations = true
        )
        assertNotNull(compactBackwardSpec)
    }
}
