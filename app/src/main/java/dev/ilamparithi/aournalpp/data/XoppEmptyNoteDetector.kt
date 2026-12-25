package dev.ilamparithi.aournalpp.data

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream

/**
 * Pure, streaming empty-note detector for Xournal++ (`.xopp`) and Xournal (`.xoj`) files.
 *
 * A note is considered structurally empty when it contains exactly one `<page>`,
 * a solid background (not PDF or pixmap), at most one default unnamed (or `"Layer 1"`)
 * `<layer>`, and zero content elements (`<stroke>`, `<text>`, `<image>`, `<teximage>`,
 * `<audio>`, `<timestamp>`) or audio filename attributes (`fn`, `audioFilename`).
 *
 * Because structural inspection does not hardcode a specific page size, background style,
 * or color, it works across any user-configured default `pageTemplate` as well as across
 * renames, folder moves, and cloud sync.
 *
 * Follows ADR 0019 (SEC-03 canonical bounds checks, SEC-08 DTD/entity hardening) and fails
 * closed (returns `false`) on any I/O, parse, or security error so non-empty or corrupt
 * files are never misclassified or auto-deleted.
 */
object XoppEmptyNoteDetector {

    /**
     * Upper bound on compressed file size eligible for empty-note scanning.
     * Blank notes created by Aournal++ are ~250-350 bytes; blank notes saved by
     * Xournal++ with a `<preview>` PNG thumbnail are typically 2-15 KB.
     */
    const val MAX_EMPTY_FILE_SIZE_BYTES: Long = 512L * 1024L

    private val SUPPORTED_EXTENSIONS = setOf("xopp", "xoj")

    private val CONTENT_TAGS = setOf(
        "stroke",
        "text",
        "image",
        "teximage",
        "audio",
        "timestamp"
    )

    private val ALLOWED_LAYER_NAMES_LOWER = setOf("layer 1")

    fun supportsExtension(extension: String): Boolean =
        extension.lowercase().removePrefix(".") in SUPPORTED_EXTENSIONS

    fun isHiddenOrBackupName(fileName: String): Boolean =
        fileName.startsWith(".") ||
            fileName.endsWith("~") ||
            fileName.contains(".autosave.", ignoreCase = true)

    /**
     * Checks whether any Xournal++ autosave or backup file currently exists next to [mainFile].
     */
    fun hasMatchingAutosave(mainFile: File): Boolean {
        val parentDir = mainFile.parentFile ?: return false
        val base = mainFile.nameWithoutExtension
        val ext = mainFile.extension
        val candidates = listOf(
            File(parentDir, ".${mainFile.name}.autosave.$ext"),
            File(parentDir, ".$base.autosave.$ext"),
            File(parentDir, ".${mainFile.name}~"),
            File(parentDir, "${mainFile.name}~"),
            File(parentDir, ".$base.$ext~")
        )
        return candidates.any { it.exists() && it.isFile && it.length() > 0L }
    }

    /**
     * Returns `true` if [file] is a readable, non-hidden `.xopp`/`.xoj` file whose XML
     * structure represents an unmodified single blank page with no user content.
     *
     * Always fails closed to `false` for PDFs, hidden/backup files, missing files,
     * oversized files, notes with matching autosaves, corrupt archives, or security errors.
     */
    fun isFileEmpty(
        file: File,
        checkAutosave: Boolean = true,
        pullParser: XmlPullParser? = null
    ): Boolean {
        if (!file.exists() || !file.isFile) return false
        if (!supportsExtension(file.extension)) return false
        if (isHiddenOrBackupName(file.name)) return false

        val length = file.length()
        if (length <= 0L || length > MAX_EMPTY_FILE_SIZE_BYTES) return false

        if (checkAutosave && hasMatchingAutosave(file)) return false

        return try {
            FileInputStream(file).use { fis ->
                isStreamEmpty(fis, pullParser)
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Inspects an [inputStream] (auto-detecting GZIP compression) for empty-note structure.
     * Propagates [SecurityException] on forbidden DTD declarations (SEC-08).
     */
    fun isStreamEmpty(
        inputStream: InputStream,
        pullParser: XmlPullParser? = null
    ): Boolean {
        val buffered = BufferedInputStream(inputStream, 8192)
        val xmlStream = if (isGzipStream(buffered)) GZIPInputStream(buffered, 8192) else buffered
        return xmlStream.use { stream ->
            isXmlStreamEmpty(stream, pullParser)
        }
    }

    /**
     * Inspects an uncompressed XML [inputStream] for empty-note structure.
     * Short-circuits immediately on the first content tag, audio ref, extra page,
     * extra layer, custom layer name, or non-solid background.
     */
    fun isXmlStreamEmpty(
        inputStream: InputStream,
        pullParser: XmlPullParser? = null
    ): Boolean {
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

        var sawXournalRoot = false
        var pageCount = 0
        var layerCount = 0
        var inPage = false
        var layerDepth = 0

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            if (eventType == XmlPullParser.DOCDECL) {
                throw SecurityException("DTD declarations are forbidden in Xournal++ XML (SEC-08)")
            }
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name?.lowercase() ?: return false

                    // Any audio reference attribute anywhere in the document means non-empty
                    val fnAttr = parser.getAttributeValue(null, "fn")
                        ?: parser.getAttributeValue(null, "audioFilename")
                    if (!fnAttr.isNullOrBlank()) return false

                    if (tag in CONTENT_TAGS) return false

                    if (!sawXournalRoot) {
                        if (tag != "xournal") return false
                        sawXournalRoot = true
                    } else if (layerDepth > 0) {
                        // Any child element inside <layer> (including unknown future elements)
                        // fails closed so we never misclassify real user content as empty.
                        return false
                    } else {
                        when (tag) {
                            "page" -> {
                                pageCount++
                                if (pageCount > 1) return false
                                inPage = true
                                layerCount = 0
                            }
                            "background" -> {
                                if (inPage) {
                                    val bgType = parser.getAttributeValue(null, "type")?.trim()?.lowercase()
                                    if (!bgType.isNullOrEmpty() && bgType != "solid") {
                                        return false
                                    }
                                }
                            }
                            "layer" -> {
                                if (inPage) {
                                    layerCount++
                                    if (layerCount > 1) return false
                                    val layerName = parser.getAttributeValue(null, "name")?.trim()
                                    if (!layerName.isNullOrEmpty() &&
                                        layerName.lowercase() !in ALLOWED_LAYER_NAMES_LOWER
                                    ) {
                                        return false
                                    }
                                    layerDepth++
                                }
                            }
                            "title", "preview" -> {
                                // Allowed document-level metadata tags
                            }
                            "xournal" -> {
                                // Nested <xournal> is unexpected; fail closed
                                return false
                            }
                            else -> {
                                // Unknown element outside <layer>; fail closed
                                return false
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name?.lowercase()
                    when (tag) {
                        "layer" -> if (layerDepth > 0) layerDepth--
                        "page" -> {
                            inPage = false
                            layerDepth = 0
                        }
                    }
                }
            }
            eventType = parser.next()
        }

        return sawXournalRoot && pageCount == 1
    }

    /**
     * Pure policy deciding whether [file] opened during a canvas session should be
     * automatically moved to Trash upon session closure.
     *
     * Requires all of:
     * 1. [file] resolves canonically strictly inside [notesDir] (SEC-03).
     * 2. [file] exists, is a regular non-hidden `.xopp`/`.xoj` file.
     * 3. No matching autosave file exists.
     * 4. Neither `lastModified` nor byte length changed since opening in the session.
     * 5. Structural XML inspection confirms the file is empty.
     */
    fun shouldAutoDeleteOnClose(
        file: File,
        initialLastModifiedMs: Long,
        initialSizeBytes: Long,
        notesDir: File,
        isEmptyCheck: (File) -> Boolean = { isFileEmpty(it, checkAutosave = true) }
    ): Boolean {
        if (!file.exists() || !file.isFile) return false
        if (!supportsExtension(file.extension)) return false
        if (isHiddenOrBackupName(file.name)) return false

        val isInsideNotesDir = try {
            val basePrefix = notesDir.canonicalPath.trimEnd(File.separatorChar) + File.separatorChar
            val targetCanon = file.canonicalPath
            targetCanon.startsWith(basePrefix) &&
                !targetCanon.contains("${File.separatorChar}.Trash${File.separatorChar}")
        } catch (_: Exception) {
            false
        }
        if (!isInsideNotesDir) return false

        if (file.lastModified() != initialLastModifiedMs || file.length() != initialSizeBytes) {
            return false
        }

        if (hasMatchingAutosave(file)) return false

        return isEmptyCheck(file)
    }

    private fun isGzipStream(stream: BufferedInputStream): Boolean {
        stream.mark(2)
        val b1 = stream.read()
        val b2 = stream.read()
        stream.reset()
        return b1 == 0x1F && b2 == 0x8B
    }
}
