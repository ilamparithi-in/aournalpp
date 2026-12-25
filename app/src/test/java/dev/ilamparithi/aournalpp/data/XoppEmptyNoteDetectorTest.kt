package dev.ilamparithi.aournalpp.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.Reader
import java.util.zip.GZIPOutputStream
import javax.xml.parsers.DocumentBuilderFactory

class XoppEmptyNoteDetectorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun gzip(xml: String): ByteArray =
        ByteArrayOutputStream().use { out ->
            GZIPOutputStream(out).use { it.write(xml.toByteArray(Charsets.UTF_8)) }
            out.toByteArray()
        }

    private fun writeGzipNote(dir: File, name: String, xml: String): File {
        val file = File(dir, name)
        file.parentFile?.mkdirs()
        file.writeBytes(gzip(xml))
        return file
    }

    @Test
    fun supportsOnlyXoppAndXoj() {
        assertTrue(XoppEmptyNoteDetector.supportsExtension("xopp"))
        assertTrue(XoppEmptyNoteDetector.supportsExtension(".XOPP"))
        assertTrue(XoppEmptyNoteDetector.supportsExtension("xoj"))
        assertFalse(XoppEmptyNoteDetector.supportsExtension("pdf"))
        assertFalse(XoppEmptyNoteDetector.supportsExtension("txt"))
    }

    @Test
    fun detectsDefaultAndCustomPageTemplatesAsEmpty() {
        val defaultXml = PageTemplate().buildXml()
        assertTrue(
            XoppEmptyNoteDetector.isStreamEmpty(
                ByteArrayInputStream(gzip(defaultXml)),
                DomXmlPullParser()
            )
        )

        val customTemplate = PageTemplate(
            width = 612.0,
            height = 792.0,
            style = "graph",
            color = "#1e1e1eff",
            config = "m1=40,rm=1"
        )
        assertTrue(
            XoppEmptyNoteDetector.isStreamEmpty(
                ByteArrayInputStream(gzip(customTemplate.buildXml())),
                DomXmlPullParser()
            )
        )
    }

    @Test
    fun allowsPreviewTagAndDefaultLayerName() {
        val xml = """
            <?xml version="1.0" standalone="no"?>
            <xournal creator="Xournal++ 1.3.8" fileversion="4">
              <title>Xournal++ document</title>
              <preview>AAAA</preview>
              <page width="595.27559100" height="841.88976400">
                <background type="solid" color="#ffffffff" style="plain"/>
                <layer name="Layer 1"/>
              </page>
            </xournal>
        """.trimIndent()
        assertTrue(
            XoppEmptyNoteDetector.isStreamEmpty(
                ByteArrayInputStream(gzip(xml)),
                DomXmlPullParser()
            )
        )
    }

    @Test
    fun detectsStrokeTextImageAudioTimestampAsNonEmpty() {
        val cases = listOf(
            """<stroke tool="pen" color="black" width="1.41">1 2 3 4</stroke>""",
            """<text font="Sans" size="12" x="10" y="20" color="black">Hi</text>""",
            """<image left="0" top="0" right="10" bottom="10">AAAA</image>""",
            """<teximage left="0" top="0" right="10" bottom="10" text="x^2">AAAA</teximage>""",
            """<audio fn="clip.ogg"/>""",
            """<timestamp ts="100" fn="clip.ogg"/>"""
        )
        for (element in cases) {
            val xml = """
                <xournal creator="Xournal++ 1.3.8" fileversion="4">
                  <page width="595" height="842">
                    <background type="solid" color="#ffffffff" style="lined"/>
                    <layer>$element</layer>
                  </page>
                </xournal>
            """.trimIndent()
            assertFalse(
                "Expected non-empty for $element",
                XoppEmptyNoteDetector.isStreamEmpty(
                    ByteArrayInputStream(gzip(xml)),
                    DomXmlPullParser()
                )
            )
        }
    }

    @Test
    fun rejectsMultiplePagesMultipleLayersCustomLayerNameAndNonSolidBackground() {
        val twoPages = """
            <xournal fileversion="4">
              <page width="595" height="842"><background type="solid"/><layer/></page>
              <page width="595" height="842"><background type="solid"/><layer/></page>
            </xournal>
        """.trimIndent()
        val twoLayers = """
            <xournal fileversion="4">
              <page width="595" height="842"><background type="solid"/><layer/><layer/></page>
            </xournal>
        """.trimIndent()
        val customLayer = """
            <xournal fileversion="4">
              <page width="595" height="842"><background type="solid"/><layer name="Draft"/></page>
            </xournal>
        """.trimIndent()
        val pdfBg = """
            <xournal fileversion="4">
              <page width="595" height="842"><background type="pdf" filename="doc.pdf" pageno="1"/><layer/></page>
            </xournal>
        """.trimIndent()
        val pixmapBg = """
            <xournal fileversion="4">
              <page width="595" height="842"><background type="pixmap" filename="bg.png"/><layer/></page>
            </xournal>
        """.trimIndent()
        val unknownInLayer = """
            <xournal fileversion="4">
              <page width="595" height="842"><background type="solid"/><layer><shape/></layer></page>
            </xournal>
        """.trimIndent()
        val audioAttr = """
            <xournal fileversion="4">
              <page width="595" height="842"><background type="solid" audioFilename="rec.ogg"/><layer/></page>
            </xournal>
        """.trimIndent()

        for (xml in listOf(twoPages, twoLayers, customLayer, pdfBg, pixmapBg, unknownInLayer, audioAttr)) {
            assertFalse(
                XoppEmptyNoteDetector.isStreamEmpty(
                    ByteArrayInputStream(gzip(xml)),
                    DomXmlPullParser()
                )
            )
        }
    }

    @Test
    fun failsClosedOnAutosavePdfHiddenAndCorruptFiles() {
        val notesDir = tempFolder.newFolder("notes")
        val blankXml = PageTemplate().buildXml()

        val pdf = File(notesDir, "doc.pdf").apply { writeBytes(gzip(blankXml)) }
        assertFalse(XoppEmptyNoteDetector.isFileEmpty(pdf, pullParser = DomXmlPullParser()))

        val hidden = writeGzipNote(notesDir, ".hidden.xopp", blankXml)
        assertFalse(XoppEmptyNoteDetector.isFileEmpty(hidden, pullParser = DomXmlPullParser()))

        val corrupt = File(notesDir, "corrupt.xopp").apply { writeText("not gzip or xml") }
        assertFalse(XoppEmptyNoteDetector.isFileEmpty(corrupt, pullParser = DomXmlPullParser()))

        val noteWithAutosave = writeGzipNote(notesDir, "draft.xopp", blankXml)
        File(notesDir, ".draft.autosave.xopp").apply { writeBytes(gzip(blankXml)) }
        assertFalse(XoppEmptyNoteDetector.isFileEmpty(noteWithAutosave, checkAutosave = true, pullParser = DomXmlPullParser()))
        assertTrue(XoppEmptyNoteDetector.isFileEmpty(noteWithAutosave, checkAutosave = false, pullParser = DomXmlPullParser()))
    }

    @Test(expected = SecurityException::class)
    fun rejectsDocdeclPerSec08() {
        val parser = object : XmlPullParser by DomXmlPullParser() {
            override fun setInput(inputStream: InputStream?, inputEncoding: String?) {}
            override fun getEventType(): Int = XmlPullParser.DOCDECL
            override fun next(): Int = XmlPullParser.END_DOCUMENT
        }
        XoppEmptyNoteDetector.isXmlStreamEmpty(ByteArrayInputStream(byteArrayOf()), parser)
    }

    @Test
    fun shouldAutoDeleteOnCloseEnforcesBoundsUnmodifiedStateAndAutosave() {
        val notesDir = tempFolder.newFolder("notes")
        val outsideDir = tempFolder.newFolder("outside")
        val trashDir = File(notesDir, ".Trash").apply { mkdirs() }
        val blankXml = PageTemplate().buildXml()

        val untouched = writeGzipNote(File(notesDir, "Math"), "Untitled.xopp", blankXml)
        val initialMtime = untouched.lastModified()
        val initialSize = untouched.length()

        assertTrue(
            XoppEmptyNoteDetector.shouldAutoDeleteOnClose(
                file = untouched,
                initialLastModifiedMs = initialMtime,
                initialSizeBytes = initialSize,
                notesDir = notesDir,
                isEmptyCheck = { XoppEmptyNoteDetector.isFileEmpty(it, pullParser = DomXmlPullParser()) }
            )
        )

        // Modified timestamp blocks auto-delete
        assertFalse(
            XoppEmptyNoteDetector.shouldAutoDeleteOnClose(
                file = untouched,
                initialLastModifiedMs = initialMtime - 1000L,
                initialSizeBytes = initialSize,
                notesDir = notesDir,
                isEmptyCheck = { true }
            )
        )

        // Modified size blocks auto-delete
        assertFalse(
            XoppEmptyNoteDetector.shouldAutoDeleteOnClose(
                file = untouched,
                initialLastModifiedMs = initialMtime,
                initialSizeBytes = initialSize + 10L,
                notesDir = notesDir,
                isEmptyCheck = { true }
            )
        )

        // Outside notesDir blocked (SEC-03)
        val outside = writeGzipNote(outsideDir, "Outside.xopp", blankXml)
        assertFalse(
            XoppEmptyNoteDetector.shouldAutoDeleteOnClose(
                file = outside,
                initialLastModifiedMs = outside.lastModified(),
                initialSizeBytes = outside.length(),
                notesDir = notesDir,
                isEmptyCheck = { true }
            )
        )

        // Inside .Trash blocked
        val trashed = writeGzipNote(trashDir, "Trashed.xopp", blankXml)
        assertFalse(
            XoppEmptyNoteDetector.shouldAutoDeleteOnClose(
                file = trashed,
                initialLastModifiedMs = trashed.lastModified(),
                initialSizeBytes = trashed.length(),
                notesDir = notesDir,
                isEmptyCheck = { true }
            )
        )

        // Matching autosave blocks auto-delete
        val autosaveFile = File(untouched.parentFile, ".Untitled.autosave.xopp")
        autosaveFile.writeBytes(gzip(blankXml))
        assertFalse(
            XoppEmptyNoteDetector.shouldAutoDeleteOnClose(
                file = untouched,
                initialLastModifiedMs = initialMtime,
                initialSizeBytes = initialSize,
                notesDir = notesDir,
                isEmptyCheck = { true }
            )
        )
        autosaveFile.delete()
        assertEquals(false, XoppEmptyNoteDetector.hasMatchingAutosave(untouched))
    }

    /**
     * Minimal JDK DOM-backed XmlPullParser adapter for host JVM tests.
     */
    private class DomXmlPullParser : XmlPullParser {
        private data class Event(val type: Int, val name: String? = null, val attrs: Map<String, String> = emptyMap())
        private var events: List<Event> = emptyList()
        private var index = 0

        override fun setInput(inputStream: InputStream?, inputEncoding: String?) {
            val doc = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
            }.newDocumentBuilder().parse(inputStream)
            val list = mutableListOf<Event>()
            fun walk(node: Node) {
                if (node.nodeType == Node.ELEMENT_NODE) {
                    val el = node as Element
                    val attrMap = mutableMapOf<String, String>()
                    for (i in 0 until el.attributes.length) {
                        val a = el.attributes.item(i)
                        attrMap[a.nodeName] = a.nodeValue
                    }
                    list.add(Event(XmlPullParser.START_TAG, el.tagName, attrMap))
                    for (i in 0 until el.childNodes.length) {
                        walk(el.childNodes.item(i))
                    }
                    list.add(Event(XmlPullParser.END_TAG, el.tagName))
                }
            }
            walk(doc.documentElement)
            list.add(Event(XmlPullParser.END_DOCUMENT))
            events = list
            index = 0
        }

        override fun setFeature(name: String?, state: Boolean) {}
        override fun getFeature(name: String?): Boolean = false
        override fun setProperty(name: String?, value: Any?) {}
        override fun getProperty(name: String?): Any? = null
        override fun setInput(`in`: Reader?) {}
        override fun getInputEncoding(): String = "UTF-8"
        override fun defineEntityReplacementText(entityName: String?, replacementText: String?) {}
        override fun getNamespaceCount(depth: Int): Int = 0
        override fun getNamespacePrefix(pos: Int): String? = null
        override fun getNamespaceUri(pos: Int): String? = null
        override fun getNamespace(prefix: String?): String? = null
        override fun getDepth(): Int = 0
        override fun getPositionDescription(): String = "event=$index"
        override fun getLineNumber(): Int = 0
        override fun getColumnNumber(): Int = 0
        override fun isWhitespace(): Boolean = false
        override fun getText(): String = ""
        override fun getTextCharacters(holderForStartAndLength: IntArray?): CharArray = CharArray(0)
        override fun getNamespace(): String = ""
        override fun getName(): String? = events.getOrNull(index)?.name
        override fun getPrefix(): String? = null
        override fun isEmptyElementTag(): Boolean = false
        override fun getAttributeCount(): Int = events.getOrNull(index)?.attrs?.size ?: 0
        override fun getAttributeNamespace(index: Int): String = ""
        override fun getAttributeName(index: Int): String = ""
        override fun getAttributePrefix(index: Int): String? = null
        override fun getAttributeType(index: Int): String = "CDATA"
        override fun isAttributeDefault(index: Int): Boolean = false
        override fun getAttributeValue(index: Int): String? = null
        override fun getAttributeValue(namespace: String?, name: String?): String? =
            events.getOrNull(index)?.attrs?.get(name)
        override fun getEventType(): Int = events.getOrNull(index)?.type ?: XmlPullParser.END_DOCUMENT
        override fun next(): Int {
            if (index < events.size - 1) index++
            return eventType
        }
        override fun nextToken(): Int = next()
        override fun require(type: Int, namespace: String?, name: String?) {}
        override fun nextText(): String = ""
        override fun nextTag(): Int = next()
    }
}
