package dev.ilamparithi.aournalpp.data.audio

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream

/**
 * Streaming parser that extracts ordered, deduplicated audio filenames (`fn="..."`)
 * referenced inside `.xopp` and `.xoj` XML documents (ADR 0023 § 6).
 *
 * Explicitly ignores `.pdf` files and hardens XML parsing against DTD / entity
 * expansion attacks per ADR 0019 (SEC-08).
 */
object XoppAudioRefParser {

    const val DELIMITER = "|"
    private const val MAX_AUDIO_REFS = 2000

    private val SUPPORTED_EXTENSIONS = setOf("xopp", "xoj")

    /**
     * Tags in Xournal++ XML schema (v4 and legacy) that may carry an audio filename
     * attribute (`fn="..."` or legacy `audioFilename="..."`).
     */
    private val AUDIO_REF_TAGS = setOf(
        "audio",
        "timestamp",
        "stroke",
        "text",
        "image",
        "teximage"
    )

    fun supportsExtension(extension: String): Boolean =
        extension.lowercase().removePrefix(".") in SUPPORTED_EXTENSIONS

    /**
     * Encodes an ordered list of audio filenames into a pipe-delimited string for Room storage.
     */
    fun encodeAudioFiles(files: List<String>): String =
        files.mapNotNull { normalizeAudioFileName(it) }.distinct().joinToString(DELIMITER)

    /**
     * Decodes a pipe-delimited Room column back into an ordered, deduplicated list of filenames.
     */
    fun decodeAudioFiles(encoded: String?): List<String> {
        if (encoded.isNullOrBlank()) return emptyList()
        return encoded.split(DELIMITER)
            .mapNotNull { normalizeAudioFileName(it) }
            .distinct()
    }

    /**
     * Extracts the bare filename from a raw `fn` attribute value, rejecting blank values
     * and stripping any accidental directory components.
     */
    fun normalizeAudioFileName(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        val lastSlash = maxOf(trimmed.lastIndexOf('/'), trimmed.lastIndexOf('\\'))
        val base = if (lastSlash >= 0) trimmed.substring(lastSlash + 1) else trimmed
        return base.takeIf { it.isNotBlank() && it != "." && it != ".." }
    }

    /**
     * Parses audio references from a note [file]. Returns an empty list for PDFs,
     * missing files, or unreadable/corrupt archives.
     */
    fun parseFile(file: File): List<String> {
        if (!file.isFile || !supportsExtension(file.extension)) return emptyList()
        return try {
            FileInputStream(file).use { fis ->
                parseStream(fis)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Parses audio references from an [inputStream] (automatically handling GZIP compression).
     */
    fun parseStream(
        inputStream: InputStream,
        pullParser: XmlPullParser? = null
    ): List<String> {
        val buffered = BufferedInputStream(inputStream, 8192)
        val xmlStream = if (isGzipStream(buffered)) GZIPInputStream(buffered, 8192) else buffered
        return xmlStream.use { stream ->
            parseXmlStream(stream, pullParser)
        }
    }

    /**
     * Parses audio references from an uncompressed XML [inputStream].
     */
    fun parseXmlStream(
        inputStream: InputStream,
        pullParser: XmlPullParser? = null
    ): List<String> {
        val parser = pullParser ?: XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = false
        }.newPullParser()

        try {
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setFeature("http://xmlpull.org/v1/doc/features.html#process-docdecl", false)
        } catch (_: Exception) {
            // Some host/mock XmlPullParser implementations reject optional features.
        }

        parser.setInput(inputStream, "UTF-8")

        val refs = LinkedHashSet<String>()
        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            if (eventType == XmlPullParser.DOCDECL) {
                throw SecurityException("DTD declarations are forbidden in Xournal++ XML (SEC-08)")
            }
            if (eventType == XmlPullParser.START_TAG) {
                val tag = parser.name?.lowercase()
                if (tag != null && tag in AUDIO_REF_TAGS) {
                    val rawFn = parser.getAttributeValue(null, "fn")
                        ?: parser.getAttributeValue(null, "audioFilename")
                    val normalized = normalizeAudioFileName(rawFn)
                    if (normalized != null) {
                        refs.add(normalized)
                        if (refs.size >= MAX_AUDIO_REFS) {
                            break
                        }
                    }
                }
            }
            eventType = parser.next()
        }
        return refs.toList()
    }

    private fun isGzipStream(stream: BufferedInputStream): Boolean {
        stream.mark(2)
        val b1 = stream.read()
        val b2 = stream.read()
        stream.reset()
        return b1 == 0x1F && b2 == 0x8B
    }
}
