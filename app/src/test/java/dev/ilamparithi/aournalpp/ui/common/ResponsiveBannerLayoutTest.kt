package dev.ilamparithi.aournalpp.ui.common

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResponsiveBannerLayoutTest {

    @Test
    fun `narrow portrait widths stack banner actions`() {
        assertTrue(shouldStackBannerAction(maxWidthDp = 320f))
        assertTrue(shouldStackBannerAction(maxWidthDp = 411f))
        assertTrue(shouldStackBannerAction(maxWidthDp = 479.9f))
    }

    @Test
    fun `wide widths keep inline banner actions`() {
        assertFalse(shouldStackBannerAction(maxWidthDp = 480f))
        assertFalse(shouldStackBannerAction(maxWidthDp = 720f))
    }

    @Test
    fun `custom threshold respected for wide button labels`() {
        assertTrue(shouldStackBannerAction(maxWidthDp = 500f, thresholdDp = 540f))
        assertFalse(shouldStackBannerAction(maxWidthDp = 560f, thresholdDp = 540f))
    }
}
