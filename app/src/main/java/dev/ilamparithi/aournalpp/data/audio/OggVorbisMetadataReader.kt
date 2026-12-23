package dev.ilamparithi.aournalpp.data.audio

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Metadata extracted directly from an Ogg Vorbis container header and tail page
 * without native codecs or full-file reads (ADR 0023 § 6).
 */
data class OggVorbisMetadata(
    val sampleRateHz: Int = 0,
    val channels: Int = 0,
    val durationMs: Long = 0L,
    val title: String? = null,
    val comment: String? = null,
    val software: String? = null
) {
    /**
     * Best candidate relative note path embedded by `xopp-shim.c` (`sf_open` hook).
     */
    val vorbisNoteRelPath: String?
        get() = title?.takeIf { it.isNotBlank() } ?: comment?.takeIf { it.isNotBlank() }
}

/**
 * Pure JVM reader for Ogg Vorbis identification headers, Vorbis comments, and
 * duration (derived from the last Ogg page's granule position).
 */
object OggVorbisMetadataReader {

    private val OGG_MAGIC = byteArrayOf('O'.code.toByte(), 'g'.code.toByte(), 'g'.code.toByte(), 'S'.code.toByte())
    private val VORBIS_ID_HEADER = byteArrayOf(
        0x01, 'v'.code.toByte(), 'o'.code.toByte(), 'r'.code.toByte(),
        'b'.code.toByte(), 'i'.code.toByte(), 's'.code.toByte()
    )
    private val VORBIS_COMMENT_HEADER = byteArrayOf(
        0x03, 'v'.code.toByte(), 'o'.code.toByte(), 'r'.code.toByte(),
        'b'.code.toByte(), 'i'.code.toByte(), 's'.code.toByte()
    )

    private const val MAX_HEADER_READ_BYTES = 128 * 1024
    private const val MAX_TAIL_READ_BYTES = 64 * 1024

    /**
     * Reads metadata from an `.ogg` [file]. Never throws on corrupt or truncated input.
     */
    fun readFile(file: File): OggVorbisMetadata {
        if (!file.isFile || file.length() < 27L) return OggVorbisMetadata()
        return try {
            RandomAccessFile(file, "r").use { raf ->
                val len = raf.length()
                val headSize = minOf(len, MAX_HEADER_READ_BYTES.toLong()).toInt()
                val headBytes = ByteArray(headSize)
                raf.seek(0)
                raf.readFully(headBytes)

                val parsed = parseHeaderBytes(headBytes)
                if (parsed.sampleRateHz <= 0) {
                    return parsed
                }

                val tailSize = minOf(len, MAX_TAIL_READ_BYTES.toLong()).toInt()
                val tailBytes = ByteArray(tailSize)
                raf.seek(len - tailSize)
                raf.readFully(tailBytes)

                val lastGranule = findLastGranulePosition(tailBytes)
                val durationMs = if (lastGranule > 0L) {
                    (lastGranule * 1000L) / parsed.sampleRateHz.toLong()
                } else {
                    0L
                }
                parsed.copy(durationMs = durationMs)
            }
        } catch (_: Exception) {
            OggVorbisMetadata()
        }
    }

    /**
     * Parses Vorbis identification and comment headers from raw leading Ogg [bytes].
     */
    fun parseHeaderBytes(bytes: ByteArray): OggVorbisMetadata {
        val packets = extractLeadingPackets(bytes, maxPackets = 2)
        if (packets.isEmpty()) return OggVorbisMetadata()

        var sampleRate = 0
        var channels = 0
        val p0 = packets[0]
        if (p0.size >= 16 && startsWith(p0, VORBIS_ID_HEADER)) {
            val buf = ByteBuffer.wrap(p0).order(ByteOrder.LITTLE_ENDIAN)
            // 7 bytes header + 4 bytes version
            channels = buf.get(11).toInt() and 0xFF
            sampleRate = buf.getInt(12)
            if (sampleRate < 0 || channels <= 0) {
                sampleRate = 0
                channels = 0
            }
        }

        var title: String? = null
        var comment: String? = null
        var software: String? = null

        if (packets.size >= 2) {
            val p1 = packets[1]
            if (p1.size >= 15 && startsWith(p1, VORBIS_COMMENT_HEADER)) {
                val buf = ByteBuffer.wrap(p1).order(ByteOrder.LITTLE_ENDIAN)
                var pos = 7
                if (pos + 4 <= p1.size) {
                    val vendorLen = buf.getInt(pos)
                    pos += 4
                    if (vendorLen >= 0 && pos + vendorLen + 4 <= p1.size) {
                        pos += vendorLen
                        val commentCount = buf.getInt(pos)
                        pos += 4
                        val safeCount = commentCount.coerceIn(0, 256)
                        repeat(safeCount) {
                            if (pos + 4 > p1.size) return@repeat
                            val entryLen = buf.getInt(pos)
                            pos += 4
                            if (entryLen < 0 || pos + entryLen > p1.size) return@repeat
                            val entry = String(p1, pos, entryLen, Charsets.UTF_8)
                            pos += entryLen
                            val eq = entry.indexOf('=')
                            if (eq > 0) {
                                val key = entry.substring(0, eq).uppercase()
                                val value = entry.substring(eq + 1).trim()
                                when (key) {
                                    "TITLE" -> if (title == null && value.isNotEmpty()) title = value
                                    "COMMENT", "DESCRIPTION" -> if (comment == null && value.isNotEmpty()) comment = value
                                    "SOFTWARE" -> if (software == null && value.isNotEmpty()) software = value
                                }
                            }
                        }
                    }
                }
            }
        }

        return OggVorbisMetadata(
            sampleRateHz = sampleRate,
            channels = channels,
            durationMs = 0L,
            title = title,
            comment = comment,
            software = software
        )
    }

    /**
     * Scans trailing Ogg bytes backwards to locate the final valid page's granule position.
     */
    fun findLastGranulePosition(tailBytes: ByteArray): Long {
        if (tailBytes.size < 27) return -1L
        val buf = ByteBuffer.wrap(tailBytes).order(ByteOrder.LITTLE_ENDIAN)
        var i = tailBytes.size - 27
        while (i >= 0) {
            if (tailBytes[i] == OGG_MAGIC[0] &&
                tailBytes[i + 1] == OGG_MAGIC[1] &&
                tailBytes[i + 2] == OGG_MAGIC[2] &&
                tailBytes[i + 3] == OGG_MAGIC[3]
            ) {
                val version = tailBytes[i + 4].toInt() and 0xFF
                val numSegs = tailBytes[i + 26].toInt() and 0xFF
                if (version == 0 && i + 27 + numSegs <= tailBytes.size) {
                    val granule = buf.getLong(i + 6)
                    if (granule >= 0L) return granule
                }
            }
            i--
        }
        return -1L
    }

    private fun extractLeadingPackets(bytes: ByteArray, maxPackets: Int): List<ByteArray> {
        val packets = mutableListOf<ByteArray>()
        var current = java.io.ByteArrayOutputStream()
        var pos = 0

        while (pos + 27 <= bytes.size && packets.size < maxPackets) {
            if (!matchesAt(bytes, pos, OGG_MAGIC)) break
            val numSegs = bytes[pos + 26].toInt() and 0xFF
            val segTableStart = pos + 27
            var dataPos = segTableStart + numSegs
            if (dataPos > bytes.size) break

            for (s in 0 until numSegs) {
                val segLen = bytes[segTableStart + s].toInt() and 0xFF
                if (dataPos + segLen > bytes.size) return packets
                current.write(bytes, dataPos, segLen)
                dataPos += segLen
                if (segLen < 255) {
                    packets.add(current.toByteArray())
                    current = java.io.ByteArrayOutputStream()
                    if (packets.size >= maxPackets) return packets
                }
            }
            pos = dataPos
        }
        return packets
    }

    private fun startsWith(data: ByteArray, prefix: ByteArray): Boolean =
        data.size >= prefix.size && matchesAt(data, 0, prefix)

    private fun matchesAt(data: ByteArray, offset: Int, target: ByteArray): Boolean {
        if (offset < 0 || offset + target.size > data.size) return false
        for (i in target.indices) {
            if (data[offset + i] != target[i]) return false
        }
        return true
    }
}
