package dev.ilamparithi.aournalpp

import dev.ilamparithi.aournalpp.ui.settings.SettingsCategory
import dev.ilamparithi.aournalpp.ui.settings.SettingsSearchHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchHelperTest {

    private val titles = mapOf(
        SettingsCategory.FILES_STORAGE to "Files & Storage",
        SettingsCategory.CLOUD_BACKUP_SYNC to "Cloud Backup & Sync",
        SettingsCategory.APPEARANCE_CANVAS to "Appearance & Canvas",
        SettingsCategory.TOOLBAR to "Floating Toolbar",
        SettingsCategory.INPUT_STYLUS to "Input & Stylus",
        SettingsCategory.AUDIO_RECORDING to "Audio Recording",
        SettingsCategory.DISPLAY_KEYBOARD to "Display & Keyboard",
        SettingsCategory.SYSTEM_MAINTENANCE to "System & Maintenance",
        SettingsCategory.ABOUT to "About & Licenses"
    )

    private val descriptions = mapOf(
        SettingsCategory.FILES_STORAGE to "Notes folder, templates, open actions & recovery",
        SettingsCategory.CLOUD_BACKUP_SYNC to "Safeguards, automation, deletion rules & battery",
        SettingsCategory.APPEARANCE_CANVAS to "App theme, GTK canvas theme, wallpaper & animations",
        SettingsCategory.TOOLBAR to "Placement, auto-collapse & toolbar controls",
        SettingsCategory.INPUT_STYLUS to "Touch mode, finger-as-stylus, hover & pen gestures",
        SettingsCategory.AUDIO_RECORDING to "Mic source, sample rate, bitrate & audio storage",
        SettingsCategory.DISPLAY_KEYBOARD to "Canvas UI scale, resolution, safe area & keyboard",
        SettingsCategory.SYSTEM_MAINTENANCE to "Language, config backups & diagnostics",
        SettingsCategory.ABOUT to "Version, environment info & open source licenses"
    )

    @Test
    fun blankQueryReturnsAllCategories() {
        val result = SettingsSearchHelper.filterCategories(
            query = "   ",
            titleProvider = { titles[it].orEmpty() },
            descriptionProvider = { descriptions[it].orEmpty() }
        )
        assertEquals(SettingsCategory.entries.size, result.size)
        assertTrue(SettingsCategory.AUDIO_RECORDING in result)
    }

    @Test
    fun searchMatchesCategoryTitleAndKeywords() {
        val audioResult = SettingsSearchHelper.filterCategories(
            query = "bitrate",
            titleProvider = { titles[it].orEmpty() },
            descriptionProvider = { descriptions[it].orEmpty() }
        )
        assertEquals(listOf(SettingsCategory.AUDIO_RECORDING), audioResult)

        val envResult = SettingsSearchHelper.filterCategories(
            query = "bootstrap",
            titleProvider = { titles[it].orEmpty() },
            descriptionProvider = { descriptions[it].orEmpty() }
        )
        assertEquals(listOf(SettingsCategory.ABOUT), envResult)

        val safeAreaResult = SettingsSearchHelper.filterCategories(
            query = "SAFE AREA",
            titleProvider = { titles[it].orEmpty() },
            descriptionProvider = { descriptions[it].orEmpty() }
        )
        assertEquals(listOf(SettingsCategory.DISPLAY_KEYBOARD), safeAreaResult)
    }

    @Test
    fun unmatchedQueryReturnsEmptyList() {
        val result = SettingsSearchHelper.filterCategories(
            query = "zzzz-nonexistent-setting",
            titleProvider = { titles[it].orEmpty() },
            descriptionProvider = { descriptions[it].orEmpty() }
        )
        assertTrue(result.isEmpty())
    }
}
