package dev.ilamparithi.aournalpp.utils

import dev.ilamparithi.aournalpp.ui.collage.CollageLayoutMemoryCache
import dev.ilamparithi.aournalpp.ui.collage.CollageLayoutResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class XoppNativeRendererTest {

    @Test
    fun `test parseXoppColor with 8-digit RGBA hex`() {
        // Xournal stores #RRGGBBAA -> #FF000080 is Red with 50% alpha (128 = 0x80)
        val argb = XoppNativeRenderer.parseXoppColor("#FF000080", 0)
        val alpha = (argb ushr 24) and 0xFF
        val red = (argb ushr 16) and 0xFF
        val green = (argb ushr 8) and 0xFF
        val blue = argb and 0xFF

        assertEquals(0x80, alpha)
        assertEquals(0xFF, red)
        assertEquals(0x00, green)
        assertEquals(0x00, blue)
    }

    @Test
    fun `test parseXoppColor with 6-digit RGB hex`() {
        val argb = XoppNativeRenderer.parseXoppColor("#00FF00", 0)
        val alpha = (argb ushr 24) and 0xFF
        val red = (argb ushr 16) and 0xFF
        val green = (argb ushr 8) and 0xFF
        val blue = argb and 0xFF

        assertEquals(0xFF, alpha)
        assertEquals(0x00, red)
        assertEquals(0xFF, green)
        assertEquals(0x00, blue)
    }

    @Test
    fun `test parseXoppColor with named colors`() {
        assertEquals(0xFF000000.toInt(), XoppNativeRenderer.parseXoppColor("black", 0))
        assertEquals(0xFFFFFFFF.toInt(), XoppNativeRenderer.parseXoppColor("white", 0))
        assertEquals(0xFFFF0000.toInt(), XoppNativeRenderer.parseXoppColor("red", 0))
        assertEquals(0xFF008000.toInt(), XoppNativeRenderer.parseXoppColor("green", 0))
        assertEquals(0xFF3333CC.toInt(), XoppNativeRenderer.parseXoppColor("blue", 0))
    }

    @Test
    fun `test version disable and permanent latching`() {
        assertTrue(XoppNativeRenderer.isNativeRenderingEnabled("xournalpp-v1.2.0"))

        // Disable for version 1.2.0
        XoppNativeRenderer.disableNativeRenderingForVersion("xournalpp-v1.2.0")
        assertFalse(XoppNativeRenderer.isNativeRenderingEnabled("xournalpp-v1.2.0"))

        // Other versions should still be enabled
        assertTrue(XoppNativeRenderer.isNativeRenderingEnabled("xournalpp-v1.3.0"))

        // Global disable disables all versions
        XoppNativeRenderer.disableNativeRenderingGlobally()
        assertFalse(XoppNativeRenderer.isNativeRenderingEnabled("xournalpp-v1.3.0"))
    }

    @Test
    fun `test collage layout memory cache`() {
        CollageLayoutMemoryCache.clear()
        assertNull(CollageLayoutMemoryCache.getLayout(800, 123))

        val dummyResult = CollageLayoutResult(
            cards = emptyList(),
            totalWidth = 800f,
            totalHeight = 600f,
            isScrollable = false
        )
        CollageLayoutMemoryCache.putLayout(800, 123, dummyResult)

        val retrieved = CollageLayoutMemoryCache.getLayout(800, 123)
        assertNotNull(retrieved)
        assertEquals(800f, retrieved?.totalWidth)
        assertEquals(600f, retrieved?.totalHeight)

        CollageLayoutMemoryCache.clear()
        assertNull(CollageLayoutMemoryCache.getLayout(800, 123))
    }

    @Test
    fun `collage layout memory cache keys by seed and bounds size`() {
        CollageLayoutMemoryCache.clear()
        val resultSeed1 = CollageLayoutResult(emptyList(), 100f, 100f, isScrollable = false)
        val resultSeed2 = CollageLayoutResult(emptyList(), 200f, 200f, isScrollable = false)

        CollageLayoutMemoryCache.putLayout(800, 123, resultSeed1, seed = 1L)
        CollageLayoutMemoryCache.putLayout(800, 123, resultSeed2, seed = 2L)

        assertEquals(100f, CollageLayoutMemoryCache.getLayout(800, 123, seed = 1L)?.totalWidth)
        assertEquals(200f, CollageLayoutMemoryCache.getLayout(800, 123, seed = 2L)?.totalWidth)
        assertNull(CollageLayoutMemoryCache.getLayout(800, 123, seed = 3L))

        for (i in 0 until 20) {
            CollageLayoutMemoryCache.putLayout(800, i, resultSeed1, seed = 10L + i)
        }
        assertNull(CollageLayoutMemoryCache.getLayout(800, 123, seed = 1L))
        assertNotNull(CollageLayoutMemoryCache.getLayout(800, 19, seed = 29L))

        CollageLayoutMemoryCache.clear()
    }

    @Test
    fun `test cache key uniqueness for same name in different folders`() {
        val fileInFolderA = java.io.File("/storage/emulated/0/Notes/Math/lecture.xopp")
        val fileInFolderB = java.io.File("/storage/emulated/0/Notes/Physics/lecture.xopp")

        val keyA = ThumbnailManager.cacheKeyFor(fileInFolderA)
        val keyB = ThumbnailManager.cacheKeyFor(fileInFolderB)

        org.junit.Assert.assertNotEquals("Files with the same name in different folders must not share cache key", keyA, keyB)
    }

    @Test
    fun `test cache key uniqueness for same name with different extensions in same folder`() {
        val xoppFile = java.io.File("/storage/emulated/0/Notes/lecture.xopp")
        val pdfFile = java.io.File("/storage/emulated/0/Notes/lecture.pdf")

        val keyXopp = ThumbnailManager.cacheKeyFor(xoppFile)
        val keyPdf = ThumbnailManager.cacheKeyFor(pdfFile)

        org.junit.Assert.assertNotEquals("Same name with different extensions must not share cache key", keyXopp, keyPdf)
    }

    @Test
    fun `test cache key sanitization for special characters and emojis`() {
        val fileWithSpecialChars = java.io.File("/storage/emulated/0/Notes/🔥 Note: 1 #test?.xopp")
        val key = ThumbnailManager.cacheKeyFor(fileWithSpecialChars)

        // Must not contain invalid filesystem characters like :, ?, *, /, #, space or emoji
        assertFalse(key.contains(":"))
        assertFalse(key.contains("?"))
        assertFalse(key.contains("#"))
        assertFalse(key.contains("🔥"))
        assertTrue(key.endsWith(".webp"))
    }

    @Test
    fun `test parseCoordinates with standard float list`() {
        val raw = "10.5 20.25 30.75 -40.5 50.0 60 70.125"
        val result = dev.ilamparithi.aournalpp.utils.xopp.XoppParser.parseCoordinates(raw)

        assertEquals(7, result.size)
        assertEquals(10.5f, result[0], 0.001f)
        assertEquals(20.25f, result[1], 0.001f)
        assertEquals(30.75f, result[2], 0.001f)
        assertEquals(-40.5f, result[3], 0.001f)
        assertEquals(50.0f, result[4], 0.001f)
        assertEquals(60.0f, result[5], 0.001f)
        assertEquals(70.125f, result[6], 0.001f)
    }

    @Test
    fun `test parseCoordinates with irregular whitespace and empty strings`() {
        val emptyResult = dev.ilamparithi.aournalpp.utils.xopp.XoppParser.parseCoordinates("   ")
        assertEquals(0, emptyResult.size)

        val singleToken = dev.ilamparithi.aournalpp.utils.xopp.XoppParser.parseCoordinates("42.0")
        assertEquals(0, singleToken.size) // Less than 2 coordinates returns empty

        val irregular = dev.ilamparithi.aournalpp.utils.xopp.XoppParser.parseCoordinates("  \t 1.5  \n  -2.5   3.75  ")
        assertEquals(3, irregular.size)
        assertEquals(1.5f, irregular[0], 0.001f)
        assertEquals(-2.5f, irregular[1], 0.001f)
        assertEquals(3.75f, irregular[2], 0.001f)
    }
}
