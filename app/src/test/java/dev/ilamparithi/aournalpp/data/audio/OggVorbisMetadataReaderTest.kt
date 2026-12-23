package dev.ilamparithi.aournalpp.data.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class OggVorbisMetadataReaderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun readFileParsesIdentificationCommentsAndDuration() {
        val sampleRate = 48000
        val channels = 1
        val granuleEnd = sampleRate * 12L // 12 seconds

        val idPacket = buildVorbisIdPacket(channels = channels, sampleRate = sampleRate)
        val commentPacket = buildVorbisCommentPacket(
            vendor = "libVorbis",
            comments = listOf(
                "SOFTWARE=Aournal++ (libsndfile-1.2.2)",
                "TITLE=Sem2/Physics.xopp",
                "COMMENT=Sem2/Physics.xopp"
            )
        )
        val oggBytes = ByteArrayOutputStream().apply {
            write(buildOggPage(idPacket, granule = 0L, seq = 0))
            write(buildOggPage(commentPacket, granule = 0L, seq = 1))
            write(buildOggPage(byteArrayOf(0x05, 0x00, 0x01), granule = granuleEnd, seq = 2))
        }.toByteArray()

        val file = tempFolder.newFile("test.ogg").apply { writeBytes(oggBytes) }
        val meta = OggVorbisMetadataReader.readFile(file)

        assertEquals(48000, meta.sampleRateHz)
        assertEquals(1, meta.channels)
        assertEquals(12000L, meta.durationMs)
        assertEquals("Sem2/Physics.xopp", meta.title)
        assertEquals("Sem2/Physics.xopp", meta.comment)
        assertEquals("Aournal++ (libsndfile-1.2.2)", meta.software)
        assertEquals("Sem2/Physics.xopp", meta.vorbisNoteRelPath)
    }

    @Test
    fun parseHeaderFallsBackToCommentWhenTitleMissing() {
        val bytes = ByteArrayOutputStream().apply {
            write(buildOggPage(buildVorbisIdPacket(2, 44100), granule = 0L, seq = 0))
            write(buildOggPage(buildVorbisCommentPacket("vendor", listOf("COMMENT=scratch/note.xopp")), granule = 0L, seq = 1))
        }.toByteArray()

        val meta = OggVorbisMetadataReader.parseHeaderBytes(bytes)
        assertEquals(44100, meta.sampleRateHz)
        assertEquals(2, meta.channels)
        assertNull(meta.title)
        assertEquals("scratch/note.xopp", meta.vorbisNoteRelPath)
    }

    @Test
    fun readFileHandlesCorruptOrTruncatedBytesSafely() {
        val bad = tempFolder.newFile("bad.ogg").apply { writeBytes(byteArrayOf(1, 2, 3, 4, 5)) }
        val meta = OggVorbisMetadataReader.readFile(bad)
        assertEquals(0, meta.sampleRateHz)
        assertEquals(0, meta.channels)
        assertEquals(0L, meta.durationMs)
        assertNull(meta.vorbisNoteRelPath)
    }

    private fun buildVorbisIdPacket(channels: Int, sampleRate: Int): ByteArray {
        val buf = ByteBuffer.allocate(30).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(0x01)
        buf.put("vorbis".toByteArray(Charsets.US_ASCII))
        buf.putInt(0) // version
        buf.put(channels.toByte())
        buf.putInt(sampleRate)
        buf.putInt(0) // bitrate max
        buf.putInt(86000) // bitrate nominal
        buf.putInt(0) // bitrate min
        buf.put(0xB8.toByte()) // blocksize
        buf.put(0x01) // framing
        return buf.array()
    }

    private fun buildVorbisCommentPacket(vendor: String, comments: List<String>): ByteArray {
        val vendorBytes = vendor.toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream()
        out.write(0x03)
        out.write("vorbis".toByteArray(Charsets.US_ASCII))
        out.write(intLe(vendorBytes.size))
        out.write(vendorBytes)
        out.write(intLe(comments.size))
        for (c in comments) {
            val cb = c.toByteArray(Charsets.UTF_8)
            out.write(intLe(cb.size))
            out.write(cb)
        }
        out.write(0x01) // framing bit
        return out.toByteArray()
    }

    private fun buildOggPage(packet: ByteArray, granule: Long, seq: Int): ByteArray {
        val segs = mutableListOf<Byte>()
        var rem = packet.size
        while (rem >= 255) {
            segs.add(255.toByte())
            rem -= 255
        }
        segs.add(rem.toByte())

        val buf = ByteBuffer.allocate(27 + segs.size + packet.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("OggS".toByteArray(Charsets.US_ASCII))
        buf.put(0) // version
        buf.put(0) // header type
        buf.putLong(granule)
        buf.putInt(1) // serial
        buf.putInt(seq)
        buf.putInt(0) // crc (not validated by lightweight reader)
        buf.put(segs.size.toByte())
        buf.put(segs.toByteArray())
        buf.put(packet)
        return buf.array()
    }

    private fun intLe(v: Int): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array()
}
