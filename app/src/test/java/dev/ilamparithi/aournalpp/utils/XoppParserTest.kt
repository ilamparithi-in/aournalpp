package dev.ilamparithi.aournalpp.utils

import dev.ilamparithi.aournalpp.utils.xopp.XoppParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.Reader
import javax.xml.parsers.DocumentBuilderFactory

class XoppParserTest {

    @Test
    fun testParseCoordinates() {
        val raw = "10.5 20.25 30.75 -40.5 50.0 60 70.125"
        val result = XoppParser.parseCoordinates(raw)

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
    fun testParseColor() {
        // Hex 8-digit RGBA -> ARGB
        val color8 = XoppParser.parseXoppColor("#FF0000FF", 0)
        assertEquals(0xFFFF0000.toInt(), color8)

        // Hex 6-digit RGB -> ARGB
        val color6 = XoppParser.parseXoppColor("#00FF00", 0)
        assertEquals(0xFF00FF00.toInt(), color6)

        // Named color
        val colorNamed = XoppParser.parseXoppColor("blue", 0)
        assertEquals(0xFF3333CC.toInt(), colorNamed)
    }

    @Test
    fun testParseStrokeWidth() {
        assertEquals(1.41f, XoppParser.parseStrokeWidth(null), 0.001f)
        assertEquals(1.41f, XoppParser.parseStrokeWidth(""), 0.001f)
        assertEquals(2.5f, XoppParser.parseStrokeWidth("2.5"), 0.001f)
        assertEquals(5.0f, XoppParser.parseStrokeWidth("5.0 2.0 1.0"), 0.001f)
        assertEquals(80f, XoppParser.parseStrokeWidth("150.0"), 0.001f) // Clamped to 80f
        assertEquals(0.2f, XoppParser.parseStrokeWidth("0.01"), 0.001f) // Clamped to 0.2f
    }

    @Test
    fun testParsePageFirstVsLast() {
        val xml = """
            <xournal creator="Xournal++ 1.3.8" fileversion="4">
              <page width="500" height="700">
                <background type="solid" color="#ffffffff" style="lined"/>
                <layer>
                  <text x="10" y="20" size="12" color="#000000ff">First page</text>
                  <stroke tool="pen" color="#ff0000ff" width="2.0">1 2 3 4</stroke>
                </layer>
              </page>
              <page width="600" height="800">
                <background type="solid" color="#112233ff" style="graph"/>
                <layer>
                  <text x="30" y="40" size="14" color="#00ff00ff">Last page</text>
                </layer>
              </page>
            </xournal>
        """.trimIndent()

        val first = XoppParser.parsePage(
            ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)),
            lastPage = false,
            pullParser = JvmDomPullParser()
        )
        assertNotNull(first)
        assertEquals(500f, first!!.pageWidth, 0.01f)
        assertEquals("lined", first.background?.style)
        assertEquals(1, first.texts.size)
        assertEquals("First page", first.texts[0].text)
        assertEquals(1, first.strokes.size)

        val last = XoppParser.parsePage(
            ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)),
            lastPage = true,
            pullParser = JvmDomPullParser()
        )
        assertNotNull(last)
        assertEquals(600f, last!!.pageWidth, 0.01f)
        assertEquals("graph", last.background?.style)
        assertEquals(1, last.texts.size)
        assertEquals("Last page", last.texts[0].text)
        assertEquals(0, last.strokes.size)
    }

    @Test
    fun testParsePageLastOnSinglePageDocument() {
        val xml = """
            <xournal creator="Xournal++ 1.3.8" fileversion="4">
              <page width="595" height="842">
                <background type="solid" color="#ffffffff" style="plain"/>
                <layer>
                  <text x="10" y="20" size="12" color="#000000ff">Only page</text>
                </layer>
              </page>
            </xournal>
        """.trimIndent()

        val last = XoppParser.parsePage(
            ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)),
            lastPage = true,
            pullParser = JvmDomPullParser()
        )
        assertNotNull(last)
        assertEquals("Only page", last!!.texts[0].text)
    }

    private class JvmDomPullParser : XmlPullParser {
        private data class Ev(val type: Int, val name: String? = null, val attrs: Map<String, String> = emptyMap(), val text: String? = null)
        private val events = mutableListOf<Ev>()
        private var idx = 0

        private fun walk(node: Node) {
            when (node.nodeType) {
                Node.ELEMENT_NODE -> {
                    val el = node as Element
                    val attrs = mutableMapOf<String, String>()
                    for (i in 0 until el.attributes.length) {
                        val a = el.attributes.item(i)
                        attrs[a.nodeName] = a.nodeValue
                    }
                    events.add(Ev(XmlPullParser.START_TAG, el.tagName, attrs))
                    for (i in 0 until el.childNodes.length) walk(el.childNodes.item(i))
                    events.add(Ev(XmlPullParser.END_TAG, el.tagName))
                }
                Node.TEXT_NODE -> {
                    val t = node.nodeValue
                    if (!t.isNullOrEmpty()) events.add(Ev(XmlPullParser.TEXT, text = t))
                }
            }
        }

        override fun setInput(inputStream: InputStream, inputEncoding: String?) {
            events.clear()
            events.add(Ev(XmlPullParser.START_DOCUMENT))
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(inputStream)
            walk(doc.documentElement)
            events.add(Ev(XmlPullParser.END_DOCUMENT))
            idx = 0
        }

        override fun setFeature(name: String?, state: Boolean) {}
        override fun getFeature(name: String?): Boolean = false
        override fun setProperty(name: String?, value: Any?) {}
        override fun getProperty(name: String?): Any? = null
        override fun setInput(reader: Reader?) = throw UnsupportedOperationException()
        override fun getInputEncoding(): String? = "UTF-8"
        override fun defineEntityReplacementText(entityName: String?, replacementText: String?) {}
        override fun getNamespaceCount(depth: Int): Int = 0
        override fun getNamespacePrefix(pos: Int): String? = null
        override fun getNamespaceUri(pos: Int): String? = null
        override fun getNamespace(prefix: String?): String? = null
        override fun getDepth(): Int = 0
        override fun getPositionDescription(): String = "idx=$idx"
        override fun getLineNumber(): Int = 0
        override fun getColumnNumber(): Int = 0
        override fun isWhitespace(): Boolean = text.isNullOrBlank()
        override fun getText(): String? = events[idx].text
        override fun getTextCharacters(holderForStartAndLength: IntArray?): CharArray = CharArray(0)
        override fun getNamespace(): String = ""
        override fun getName(): String? = events[idx].name
        override fun getPrefix(): String? = null
        override fun isEmptyElementTag(): Boolean = false
        override fun getAttributeCount(): Int = events[idx].attrs.size
        override fun getAttributeNamespace(index: Int): String = ""
        override fun getAttributeName(index: Int): String = events[idx].attrs.keys.elementAt(index)
        override fun getAttributePrefix(index: Int): String? = null
        override fun getAttributeType(index: Int): String = "CDATA"
        override fun isAttributeDefault(index: Int): Boolean = false
        override fun getAttributeValue(index: Int): String = events[idx].attrs.values.elementAt(index)
        override fun getAttributeValue(namespace: String?, name: String?): String? = events[idx].attrs[name]
        override fun getEventType(): Int = events[idx].type
        override fun next(): Int = events[++idx].type
        override fun nextToken(): Int = next()
        override fun require(type: Int, namespace: String?, name: String?) {}
        override fun nextText(): String = ""
        override fun nextTag(): Int = next()
    }
}
