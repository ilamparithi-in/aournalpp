package dev.ilamparithi.aournalpp.data.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.Reader
import java.util.zip.GZIPOutputStream
import javax.xml.parsers.DocumentBuilderFactory

class XoppAudioRefParserTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun supportsOnlyXoppAndXoj() {
        assertTrue(XoppAudioRefParser.supportsExtension("xopp"))
        assertTrue(XoppAudioRefParser.supportsExtension(".XOJ"))
        assertFalse(XoppAudioRefParser.supportsExtension("pdf"))
        assertFalse(XoppAudioRefParser.supportsExtension("ogg"))
    }

    @Test
    fun normalizeStripsDirectoryComponentsAndRejectsTraversalTokens() {
        assertEquals("rec.ogg", XoppAudioRefParser.normalizeAudioFileName("Audio/rec.ogg"))
        assertEquals("rec.ogg", XoppAudioRefParser.normalizeAudioFileName("C:\\Audio\\rec.ogg"))
        assertNull(XoppAudioRefParser.normalizeAudioFileName("   "))
        assertNull(XoppAudioRefParser.normalizeAudioFileName(".."))
        assertNull(XoppAudioRefParser.normalizeAudioFileName("."))
    }

    @Test
    fun encodeDecodeRoundTripPreservesOrderAndCommas() {
        val raw = listOf("2026-12-23_01.ogg", "part,two.ogg", "2026-12-23_01.ogg", "Audio/third.ogg")
        val encoded = XoppAudioRefParser.encodeAudioFiles(raw)
        assertEquals("2026-12-23_01.ogg|part,two.ogg|third.ogg", encoded)
        assertEquals(
            listOf("2026-12-23_01.ogg", "part,two.ogg", "third.ogg"),
            XoppAudioRefParser.decodeAudioFiles(encoded)
        )
    }

    @Test
    fun parseFileIgnoresPdf() {
        val pdf = tempFolder.newFile("lecture.pdf").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        assertTrue(XoppAudioRefParser.parseFile(pdf).isEmpty())
    }

    @Test
    fun parseStreamExtractsOrderedUniqueAudioRefsFromGzipXml() {
        val xml = """
            <xournal fileversion="4">
              <page width="595" height="842">
                <layer>
                  <audio fn="first.ogg"/>
                  <timestamp ts="100" fn="first.ogg">
                    <stroke tool="pen" fn="second.ogg">1 2 3 4</stroke>
                  </timestamp>
                  <stroke tool="pen" audioFilename="Audio/third.ogg">5 6 7 8</stroke>
                  <text fn="second.ogg">Hello</text>
                  <other fn="ignored.ogg"/>
                </layer>
              </page>
            </xournal>
        """.trimIndent()

        val gzBytes = ByteArrayOutputStream().use { out ->
            GZIPOutputStream(out).use { it.write(xml.toByteArray(Charsets.UTF_8)) }
            out.toByteArray()
        }

        val refs = XoppAudioRefParser.parseStream(ByteArrayInputStream(gzBytes), DomXmlPullParser())
        assertEquals(listOf("first.ogg", "second.ogg", "third.ogg"), refs)
    }

    @Test(expected = SecurityException::class)
    fun parseXmlStreamRejectsDocdecl() {
        val parser = object : XmlPullParser by DomXmlPullParser() {
            override fun setInput(inputStream: InputStream?, inputEncoding: String?) {}
            override fun getEventType(): Int = XmlPullParser.DOCDECL
            override fun next(): Int = XmlPullParser.END_DOCUMENT
        }
        XoppAudioRefParser.parseXmlStream(ByteArrayInputStream(byteArrayOf()), parser)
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
