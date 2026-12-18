package dev.ilamparithi.aournalpp

import dev.ilamparithi.aournalpp.data.DocumentRepository
import dev.ilamparithi.aournalpp.data.DocumentRepository.ShareExportFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ShareExportFormatTest {

    @Test
    fun `test share export format enum values`() {
        assertEquals(3, ShareExportFormat.entries.size)
        assertTrue(ShareExportFormat.entries.contains(ShareExportFormat.PDF))
        assertTrue(ShareExportFormat.entries.contains(ShareExportFormat.XOPP))
        assertTrue(ShareExportFormat.entries.contains(ShareExportFormat.ORIGINAL))
    }

    @Test
    fun `test single note format feasibility rules`() {
        assertFalse(DocumentRepository.canExportNoteAsXopp(File("/path/to/document.pdf")))
        assertFalse(DocumentRepository.canExportNoteAsXopp(File("/path/to/legacy.xoj")))
        assertTrue(DocumentRepository.canExportNoteAsXopp(File("/path/to/note.xopp")))
    }

    @Test
    fun `test batch note format rules`() {
        val pureXopp = listOf(File("1.xopp"), File("2.xopp"), File("3.xopp"))
        assertTrue(DocumentRepository.areAllXoppFiles(pureXopp))

        val mixedWithPdf = listOf(File("1.xopp"), File("2.pdf"))
        assertFalse(DocumentRepository.areAllXoppFiles(mixedWithPdf))

        val mixedWithXoj = listOf(File("1.xopp"), File("2.xoj"))
        assertFalse(DocumentRepository.areAllXoppFiles(mixedWithXoj))
    }

    @Test
    fun `test dynamic extension resolution`() {
        assertEquals(".pdf", DocumentRepository.resolveShareExportExtension(ShareExportFormat.PDF, "xopp"))
        assertEquals(".pdf", DocumentRepository.resolveShareExportExtension(ShareExportFormat.PDF, "pdf"))
        assertEquals(".xopp", DocumentRepository.resolveShareExportExtension(ShareExportFormat.XOPP, "xopp"))
        assertEquals(".xoj", DocumentRepository.resolveShareExportExtension(ShareExportFormat.ORIGINAL, "xoj"))
        assertEquals(".pdf", DocumentRepository.resolveShareExportExtension(ShareExportFormat.ORIGINAL, "pdf"))
        assertEquals("xopp", DocumentRepository.resolveShareExportExtension(ShareExportFormat.ORIGINAL, "", includeDot = false))
    }
}
