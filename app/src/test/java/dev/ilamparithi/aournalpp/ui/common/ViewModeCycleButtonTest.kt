package dev.ilamparithi.aournalpp.ui.common

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.ViewAgenda
import org.junit.Assert.assertEquals
import org.junit.Test

class ViewModeCycleButtonTest {

    private val twoOptions = listOf(
        ViewModeOption("EXPRESSIVE", 1, Icons.Default.ViewAgenda),
        ViewModeOption("NORMAL", 2, Icons.Default.GridView)
    )

    private val threeOptions = listOf(
        ViewModeOption("GROUPED", 1, Icons.Default.ViewAgenda),
        ViewModeOption("GRID", 2, Icons.Default.GridView),
        ViewModeOption("LIST", 3, Icons.AutoMirrored.Filled.ViewList)
    )

    @Test
    fun `two-option cycle wraps around`() {
        assertEquals("NORMAL", nextViewModeOption("EXPRESSIVE", twoOptions).mode)
        assertEquals("EXPRESSIVE", nextViewModeOption("NORMAL", twoOptions).mode)
    }

    @Test
    fun `three-option cycle advances in order and wraps around`() {
        assertEquals("GRID", nextViewModeOption("GROUPED", threeOptions).mode)
        assertEquals("LIST", nextViewModeOption("GRID", threeOptions).mode)
        assertEquals("GROUPED", nextViewModeOption("LIST", threeOptions).mode)
    }

    @Test
    fun `unknown current mode falls back to first option`() {
        assertEquals("EXPRESSIVE", nextViewModeOption("UNKNOWN", twoOptions).mode)
    }
}
