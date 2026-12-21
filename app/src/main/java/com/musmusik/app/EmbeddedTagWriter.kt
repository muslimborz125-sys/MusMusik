package com.musmusik.app

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import kotlin.math.min

/**
 * Rewrites real embedded metadata directly in the audio file bytes.
 *
 * Supported containers:
 *  - MP3 (ID3v2.3, replacing old ID3v2 / ID3v1, optional APIC front cover)
 *  - FLAC (Vorbis comments + PICTURE front cover)
 *
 * Other formats return null so callers can fall back to MediaStore columns.
 * Pure Kotlin so the byte-level rewriting can be tested on the JVM.
 */
object EmbeddedTagWriter {

    private val UTF8: Charset = Charsets.UTF_8
    private val UTF16BE: Charset = Charsets.UTF_16BE

    /**
     * @return rewritten file bytes or null when the container is unsupported
     *         or the produced tag would be invalid.
     */
    fun rewrite(bytes: ByteArray, plan: TagWriteValidator.WritePlan, coverBytes: ByteArray? = null): ByteArray? {
        if (bytes.isEmpty()) return null
        val cover = coverBytes?.takeIf { TagWriteValidator.isValidImage(it) }
        if (isFlac(bytes)) return rewriteFlac(bytes, plan, cover)
        if (isMp3(bytes)) return rewriteMp3(bytes, plan, cover)
        return null
    }

    fun isMp3(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        if (bytes[0] == 'I'.code.toByte() && bytes[1] == 'D'.code.toByte() && bytes[2] == '3'.code.toByte()) return true
        val b1 = bytes[1].toInt() and 0xFF
        return (bytes[0].toInt() and 0xFF) == 0xFF && (b1 and 0xE0) == 0xE0 && (b1 and 0x06) != 0
    }

    fun isFlac(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 'f'.code.toByte() && bytes[1] == 'L'.code.toByte() &&
            bytes[2] == 'a'.code.toByte() && bytes[3] == 'C'.code.toByte()

    private fun syncsafe(value: Int): ByteArray = byteArrayOf(
        ((value ushr 21) and 0x7F).toByte(),
        ((value ushr 14) and 0x7F).toByte(),
        ((value ushr 7) and 0x7F).toByte(),
        (value and 0x7F).toByte()
    )

    private fun int32be(value: Int): ByteArray = byteArrayOf(
        ((value ushr 24) and 0xFF).toByte(),
        ((value ushr 16) and 0xFF).toByte(),
        ((value ushr 8) and 0xFF).toByte(),
        (value and 0xFF).toByte()
    )

    private fun int32le(value: Int): ByteArray = byteArrayOf(
        (value and 0xFF).toByte(),
        ((value ushr 8) and 0xFF).toByte(),
        ((value ushr 16) and 0xFF).toByte(),
        ((value ushr 24) and 0xFF).toByte()
    )

    private fun readInt32be(bytes: ByteArray, off: Int): Int =
        ((bytes[off].toInt() and 0xFF) shl 24) or
            ((bytes[off + 1].toInt() and 0xFF) shl 16) or
            ((bytes[off + 2].toInt() and 0xFF) shl 8) or
            (bytes[off + 3].toInt() and 0xFF)

    private fun readSyncsafe(bytes: ByteArray, off: Int): Int =
        ((bytes[off].toInt() and 0x7F) shl 21) or
            ((bytes[off + 1].toInt() and 0x7F) shl 14) or
            ((bytes[off + 2].toInt() and 0x7F) shl 7) or
            (bytes[off + 3].toInt() and 0x7F)

    private fun readInt32le(bytes: ByteArray, off: Int): Int =
        (bytes[off].toInt() and 0xFF) or
            ((bytes[off + 1].toInt() and 0xFF) shl 8) or
            ((bytes[off + 2].toInt() and 0xFF) shl 16) or
            ((bytes[off + 3].toInt() and 0xFF) shl 24)

    /** Finds where the audio data starts after an optional leading ID3v2 tag. */
    private fun id3v2End(bytes: ByteArray): Int {
        if (bytes.size < 10) return 0
        if (bytes[0] != 'I'.code.toByte() || bytes[1] != 'D'.code.toByte() || bytes[2] != '3'.code.toByte()) return 0
        val version = bytes[3].toInt() and 0xFF
        val flags = bytes[5].toInt() and 0xFF
        val size = readSyncsafe(bytes, 6)
        val footer = if (version == 4 && (flags and 0x10) != 0) 10 else 0
        return min(bytes.size, 10 + size + footer)
    }

    private fun id3v2HeaderSize(tag: ByteArray): Int =
        ((tag[6].toInt() and 0x7F) shl 21) or
            ((tag[7].toInt() and 0x7F) shl 14) or
            ((tag[8].toInt() and 0x7F) shl 7) or
            (tag[9].toInt() and 0x7F)

    private fun rewriteMp3(bytes: ByteArray, plan: TagWriteValidator.WritePlan, cover: ByteArray?): ByteArray? {
        val start = id3v2End(bytes)
        if (start >= bytes.size) return null
        var end = bytes.size
        if (end - start >= 128) {
            val p = end - 128
            if (bytes[p] == 'T'.code.toByte() && bytes[p + 1] == 'A'.code.toByte() && bytes[p + 2] == 'G'.code.toByte()) {
                end = p // drop old ID3v1 so stale values do not shadow the new tag
            }
        }
        if (end <= start) return null
        val audio = bytes.copyOfRange(start, end)

        val frames = ByteArrayOutputStream()
        fun addTextFrame(id: String, value: String?) {
            if (value.isNullOrBlank()) return
            val payload = ByteArrayOutputStream()
            payload.write(0x01) // UTF-16 with BOM
            payload.write(0xFE)
            payload.write(0xFF)
            payload.write(value.toByteArray(UTF16BE))
            addFrame(frames, id, payload.toByteArray())
        }
        addTextFrame("TIT2", plan.title)
        addTextFrame("TPE1", plan.artist)
        addTextFrame("TALB", plan.album)
        plan.year?.let { y ->
            val payload = ByteArrayOutputStream()
            payload.write(0x00)
            payload.write(y.toString().toByteArray(Charsets.US_ASCII))
            addFrame(frames, "TYER", payload.toByteArray())
        }
        addTextFrame("TCON", plan.genre)
        if (cover != null) {
            val payload = ByteArrayOutputStream()
            payload.write(0x00) // ISO-8859-1 description/mime
            payload.write(mimeOf(cover).toByteArray(Charsets.US_ASCII))
            payload.write(0)
            payload.write(0x03) // front cover
            payload.write(0) // empty description
            payload.write(cover)
            addFrame(frames, "APIC", payload.toByteArray())
        }

        val frameBytes = frames.toByteArray()
        val header = ByteArrayOutputStream()
        header.write("ID3".toByteArray(Charsets.US_ASCII))
        header.write(3) // v2.3
        header.write(0)
        header.write(0) // flags
        header.write(syncsafe(frameBytes.size))
        val total = ByteArrayOutputStream(header.size() + frameBytes.size + audio.size)
        total.write(header.toByteArray())
        total.write(frameBytes)
        total.write(audio)
        return total.toByteArray()
    }

    private fun addFrame(out: ByteArrayOutputStream, id: String, payload: ByteArray) {
        out.write(id.toByteArray(Charsets.US_ASCII))
        out.write(int32be(payload.size))
        out.write(0)
        out.write(0)
        out.write(payload)
    }

    private fun mimeOf(image: ByteArray): String = when {
        image.size >= 8 && image[0] == 0x89.toByte() && image[1] == 'P'.code.toByte() -> "image/png"
        image.size >= 12 && image[0] == 'R'.code.toByte() && image[8] == 'W'.code.toByte() -> "image/webp"
        else -> "image/jpeg"
    }

    private data class FlacBlock(val type: Int, val data: ByteArray)

    private fun rewriteFlac(bytes: ByteArray, plan: TagWriteValidator.WritePlan, cover: ByteArray?): ByteArray? {
        var offset = 4
        val blocks = ArrayList<FlacBlock>()
        var audioStart = -1
        while (offset + 4 <= bytes.size) {
            val first = bytes[offset].toInt() and 0xFF
            val type = first and 0x7F
            val last = (first and 0x80) != 0
            val len = ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
                ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
                (bytes[offset + 3].toInt() and 0xFF)
            val dataStart = offset + 4
            val dataEnd = dataStart + len
            if (dataEnd > bytes.size) return null
            blocks.add(FlacBlock(type, bytes.copyOfRange(dataStart, dataEnd)))
            offset = dataEnd
            if (last) {
                audioStart = offset
                break
            }
        }
        if (audioStart < 0 || blocks.none { it.type == 0 }) return null

        val out = ByteArrayOutputStream(bytes.size + 512)
        out.write("fLaC".toByteArray(Charsets.US_ASCII))

        val kept = blocks.filter { b ->
            if (b.type == 4) return@filter false // VORBIS_COMMENT replaced
            if (b.type == 6 && cover != null) return@filter false // PICTURE replaced
            true
        }
        val comments = buildVorbisComments(plan)
        val vorbis = FlacBlock(4, comments)
        val picture = cover?.let { FlacBlock(6, buildFlacPicture(it)) }
        val finalBlocks = ArrayList<FlacBlock>(kept.size + 2)
        // STREAMINFO must remain first.
        finalBlocks.addAll(kept)
        finalBlocks.add(vorbis)
        if (picture != null) finalBlocks.add(picture)

        for (i in finalBlocks.indices) {
            val b = finalBlocks[i]
            val last = i == finalBlocks.size - 1
            val len = b.data.size
            out.write((if (last) 0x80 else 0) or (b.type and 0x7F))
            out.write((len ushr 16) and 0xFF)
            out.write((len ushr 8) and 0xFF)
            out.write(len and 0xFF)
            out.write(b.data)
        }
        out.write(bytes, audioStart, bytes.size - audioStart)
        return out.toByteArray()
    }

    private fun buildVorbisComments(plan: TagWriteValidator.WritePlan): ByteArray {
        val vendor = "MusMusik".toByteArray(UTF8)
        val comments = ArrayList<ByteArray>()
        fun add(key: String, value: String?) {
            if (value.isNullOrBlank()) return
            comments.add("$key=$value".toByteArray(UTF8))
        }
        add("TITLE", plan.title)
        add("ARTIST", plan.artist)
        add("ALBUM", plan.album)
        add("DATE", plan.year?.toString())
        add("GENRE", plan.genre)
        val out = ByteArrayOutputStream()
        out.write(int32le(vendor.size))
        out.write(vendor)
        out.write(int32le(comments.size))
        for (c in comments) {
            out.write(int32le(c.size))
            out.write(c)
        }
        return out.toByteArray()
    }

    private fun buildFlacPicture(image: ByteArray): ByteArray {
        val mime = mimeOf(image).toByteArray(Charsets.US_ASCII)
        val out = ByteArrayOutputStream(image.size + 64)
        out.write(int32be(3)) // picture type: front cover
        out.write(int32be(mime.size))
        out.write(mime)
        out.write(int32be(0)) // description
        out.write(int32be(0)) // width (unknown)
        out.write(int32be(0)) // height
        out.write(int32be(0)) // color depth
        out.write(int32be(0)) // indexed colors
        out.write(int32be(image.size))
        out.write(image)
        return out.toByteArray()
    }

    /** Extracts the audio payload from an MP3/FLAC for sanity checks and tests. */
    fun audioPayload(bytes: ByteArray): ByteArray? {
        if (isFlac(bytes)) {
            var offset = 4
            while (offset + 4 <= bytes.size) {
                val first = bytes[offset].toInt() and 0xFF
                val len = ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
                    ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
                    (bytes[offset + 3].toInt() and 0xFF)
                offset += 4 + len
                if ((first and 0x80) != 0) return bytes.copyOfRange(offset.coerceAtMost(bytes.size), bytes.size)
            }
            return null
        }
        if (isMp3(bytes)) {
            val start = id3v2End(bytes)
            var end = bytes.size
            if (end - start >= 128) {
                val p = end - 128
                if (bytes[p] == 'T'.code.toByte() && bytes[p + 1] == 'A'.code.toByte() && bytes[p + 2] == 'G'.code.toByte()) end = p
            }
            return bytes.copyOfRange(start.coerceAtMost(end), end)
        }
        return null
    }
}
