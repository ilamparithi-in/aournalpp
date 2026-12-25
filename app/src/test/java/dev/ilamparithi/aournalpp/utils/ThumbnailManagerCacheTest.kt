package dev.ilamparithi.aournalpp.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ThumbnailManagerCacheTest {

    @Test
    fun testCacheKeyConsistency() {
        val file = File("/data/user/0/dev.ilamparithi.aournalpp/files/Notes/sample.xopp")
        val key1 = ThumbnailManager.cacheKeyFor(file, 1000L)
        val key2 = ThumbnailManager.cacheKeyFor(file, 1000L)

        assertEquals("Identical file and timestamp must produce identical cache keys", key1, key2)
        assertTrue("Cache key must start with thumb_", key1.startsWith("thumb_"))
        assertTrue("Cache key must end with .webp", key1.endsWith(".webp"))
        assertTrue("Cache key must contain the modification timestamp", key1.contains("_1000.webp"))
    }

    @Test
    fun testCacheKeyDifferentModificationTimes() {
        val file = File("/data/user/0/dev.ilamparithi.aournalpp/files/Notes/sample.xopp")
        val key1 = ThumbnailManager.cacheKeyFor(file, 1000L)
        val key2 = ThumbnailManager.cacheKeyFor(file, 2000L)

        assertNotEquals("Different modification timestamps must produce different cache keys", key1, key2)
    }

    @Test
    fun testGetCachedThumbnailNullWhenNotCached() {
        val dummyFile = File("/tmp/non_existent_note_${System.currentTimeMillis()}.xopp")
        val cached = ThumbnailManager.getCachedThumbnail(dummyFile, 12345L)
        assertNull("Uncached note must return null without throwing", cached)
    }

    @Test
    fun testGetCachedEmbeddedPreviewNullWhenNotCached() {
        val dummyFile = File("/tmp/non_existent_embedded_${System.currentTimeMillis()}.xopp")
        val cached = ThumbnailManager.getCachedEmbeddedPreview(dummyFile, 12345L)
        assertNull("Uncached embedded preview must return null without throwing", cached)
    }

    @Test
    fun testGetCachedThumbnailFileNullWhenNotResolved() {
        val dummyFile = File("/tmp/non_existent_file_${System.currentTimeMillis()}.xopp")
        val cachedFile = ThumbnailManager.getCachedThumbnailFile(dummyFile, 12345L)
        assertNull("Unresolved thumbnail file must return null without throwing", cachedFile)
    }

    @Test
    fun testCacheKeyVariantsAreDistinct() {
        val file = File("/data/user/0/dev.ilamparithi.aournalpp/files/Notes/sample.xopp")
        val firstStd = ThumbnailManager.cacheKeyFor(file, 1000L, lastPage = false, highQuality = false)
        val lastStd = ThumbnailManager.cacheKeyFor(file, 1000L, lastPage = true, highQuality = false)
        val firstHq = ThumbnailManager.cacheKeyFor(file, 1000L, lastPage = false, highQuality = true)
        val lastHq = ThumbnailManager.cacheKeyFor(file, 1000L, lastPage = true, highQuality = true)

        assertTrue(firstStd.endsWith("_1000.webp"))
        assertTrue(lastStd.endsWith("_1000_last.webp"))
        assertTrue(firstHq.endsWith("_1000_hq.webp"))
        assertTrue(lastHq.endsWith("_1000_last_hq.webp"))
        assertEquals(4, setOf(firstStd, lastStd, firstHq, lastHq).size)
    }

    @Test
    fun testGetOrCreateHighQualityThumbnailFileReusesDiskCacheWithoutMemoryPin() = kotlinx.coroutines.test.runTest {
        val tempCacheDir = kotlin.io.path.createTempDirectory("thumb_test").toFile()
        try {
            val mockContext = io.mockk.mockk<android.content.Context>()
            io.mockk.every { mockContext.cacheDir } returns tempCacheDir

            val noteFile = File(tempCacheDir, "sample.xopp").apply { writeText("dummy") }
            val thumbDir = File(tempCacheDir, "thumbnails").apply { mkdirs() }
            val expectedKey = ThumbnailManager.cacheKeyFor(noteFile, 1234L, lastPage = false, highQuality = true)
            val preCachedHqFile = File(thumbDir, expectedKey).apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }

            val resolved = ThumbnailManager.getOrCreateHighQualityThumbnailFile(
                context = mockContext,
                noteFile = noteFile,
                pdfExportManager = null,
                lastModifiedMs = 1234L,
                lastPage = false
            )

            assertNotNull(resolved)
            assertEquals(preCachedHqFile.absolutePath, resolved?.absolutePath)
            assertEquals(
                preCachedHqFile.absolutePath,
                ThumbnailManager.getCachedThumbnailFile(noteFile, 1234L, highQuality = true, lastPage = false)?.absolutePath
            )
            assertNull(
                "Disk-only HQ lookup must not populate in-memory card cache",
                ThumbnailManager.getCachedThumbnail(noteFile, 1234L, highQuality = true, lastPage = false)
            )
        } finally {
            tempCacheDir.deleteRecursively()
        }
    }
}
