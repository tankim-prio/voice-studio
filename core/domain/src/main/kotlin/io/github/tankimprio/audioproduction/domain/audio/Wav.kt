package io.github.tankimprio.audioproduction.domain.audio

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Sample formats Voice Studio writes and reads. */
enum class SampleFormat(val bytesPerSample: Int) {
    PCM_16(2), PCM_24(3), PCM_32(4), FLOAT_32(4);

    val bitsPerSample: Int get() = bytesPerSample * 8
}

/** Description of a WAV file's audio data. */
data class WavInfo(
    val sampleRate: Int,
    val channels: Int,
    val format: SampleFormat,
    val dataOffset: Long,
    val dataBytes: Long,
) {
    val frameBytes: Int get() = channels * format.bytesPerSample
    val frames: Long get() = dataBytes / frameBytes
}

/**
 * WAV (RIFF) header writing and reading, in plain Kotlin so it is unit-tested.
 * Float files use WAVE_FORMAT_IEEE_FLOAT with a `fact` chunk, as the format requires.
 */
object WavCodec {
    private const val FORMAT_PCM = 1
    private const val FORMAT_FLOAT = 3
    private const val FORMAT_EXTENSIBLE = 0xFFFE

    fun headerSize(format: SampleFormat): Int = if (format == SampleFormat.FLOAT_32) 58 else 44

    /** Byte position of the RIFF size, data size and (float only) fact sample count, for later updates. */
    data class SizeFields(val riffSizeAt: Int, val dataSizeAt: Int, val factFramesAt: Int?)

    fun sizeFields(format: SampleFormat): SizeFields =
        if (format == SampleFormat.FLOAT_32) SizeFields(4, 54, 46) else SizeFields(4, 40, null)

    fun header(sampleRate: Int, channels: Int, format: SampleFormat, dataBytes: Long): ByteArray {
        val size = headerSize(format)
        val b = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
        val frameBytes = channels * format.bytesPerSample
        b.put("RIFF".toByteArray(Charsets.US_ASCII))
        b.putInt(clampSize(size - 8 + dataBytes))
        b.put("WAVE".toByteArray(Charsets.US_ASCII))
        b.put("fmt ".toByteArray(Charsets.US_ASCII))
        if (format == SampleFormat.FLOAT_32) {
            b.putInt(18)
            b.putShort(FORMAT_FLOAT.toShort())
        } else {
            b.putInt(16)
            b.putShort(FORMAT_PCM.toShort())
        }
        b.putShort(channels.toShort())
        b.putInt(sampleRate)
        b.putInt(sampleRate * frameBytes)
        b.putShort(frameBytes.toShort())
        b.putShort(format.bitsPerSample.toShort())
        if (format == SampleFormat.FLOAT_32) {
            b.putShort(0) // cbSize
            b.put("fact".toByteArray(Charsets.US_ASCII))
            b.putInt(4)
            b.putInt(clampSize(dataBytes / frameBytes))
        }
        b.put("data".toByteArray(Charsets.US_ASCII))
        b.putInt(clampSize(dataBytes))
        return b.array()
    }

    private fun clampSize(value: Long): Int = value.coerceIn(0L, 0xFFFFFFFFL).toInt()

    /**
     * Parses the header. [fileLength] is used when the data size is missing or wrong (a recording that was
     * interrupted before its header was finished), so such files can be recovered.
     * Returns null when the file is not a WAV this app can read.
     */
    fun parse(head: ByteArray, fileLength: Long): WavInfo? {
        if (head.size < 12) return null
        val b = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN)
        if (tag(head, 0) != "RIFF" || tag(head, 8) != "WAVE") return null
        var pos = 12
        var sampleRate = 0
        var channels = 0
        var format: SampleFormat? = null
        while (pos + 8 <= head.size) {
            val id = tag(head, pos)
            val chunkSize = b.getInt(pos + 4).toLong() and 0xFFFFFFFFL
            val body = pos + 8
            when (id) {
                "fmt " -> {
                    if (body + 16 > head.size) return null
                    var code = b.getShort(body).toInt() and 0xFFFF
                    channels = b.getShort(body + 2).toInt()
                    sampleRate = b.getInt(body + 4)
                    val bits = b.getShort(body + 14).toInt()
                    if (code == FORMAT_EXTENSIBLE && chunkSize >= 40 && body + 26 <= head.size) {
                        code = b.getShort(body + 24).toInt() and 0xFFFF // first two bytes of the sub-format GUID
                    }
                    format = when {
                        code == FORMAT_FLOAT && bits == 32 -> SampleFormat.FLOAT_32
                        code == FORMAT_PCM && bits == 16 -> SampleFormat.PCM_16
                        code == FORMAT_PCM && bits == 24 -> SampleFormat.PCM_24
                        code == FORMAT_PCM && bits == 32 -> SampleFormat.PCM_32
                        else -> return null
                    }
                }
                "data" -> {
                    val fmt = format ?: return null
                    if (channels <= 0 || sampleRate <= 0) return null
                    val available = (fileLength - body).coerceAtLeast(0)
                    val frameBytes = channels * fmt.bytesPerSample
                    var bytes = if (chunkSize == 0L || chunkSize > available) available else chunkSize
                    bytes -= bytes % frameBytes
                    return WavInfo(sampleRate, channels, fmt, body.toLong(), bytes)
                }
            }
            pos = body + chunkSize.toInt() + (chunkSize.toInt() and 1)
            if (chunkSize > Int.MAX_VALUE / 2) return null
        }
        return null
    }

    private fun tag(bytes: ByteArray, at: Int): String =
        if (at + 4 > bytes.size) "" else String(bytes, at, 4, Charsets.US_ASCII)
}

/** Converts between float samples and integer PCM bytes. Dither is TPDF and only used when reducing to 16-bit. */
class SampleConverter(seed: Long = 0x5EED_1234L) {
    private var state = if (seed == 0L) 1L else seed

    private fun nextUniform(): Float {
        // xorshift64*: fast, deterministic (so exports are reproducible and testable).
        state = state xor (state ushr 12)
        state = state xor (state shl 25)
        state = state xor (state ushr 27)
        val value = (state * 2685821657736338717L) ushr 40
        return value.toFloat() / (1 shl 24).toFloat()
    }

    /** Writes [count] samples from [src] into [dst] (little-endian) and returns how many were clipped. */
    fun encode(src: FloatArray, count: Int, format: SampleFormat, dst: ByteBuffer, dither: Boolean): Int {
        var clipped = 0
        for (i in 0 until count) {
            var s = src[i]
            if (s > 1f) { s = 1f; clipped++ } else if (s < -1f) { s = -1f; clipped++ }
            when (format) {
                SampleFormat.FLOAT_32 -> dst.putFloat(s)
                SampleFormat.PCM_16 -> {
                    var v = s * 32767f
                    if (dither) v += nextUniform() - nextUniform()
                    dst.putShort(Math.round(v).coerceIn(-32768, 32767).toShort())
                }
                SampleFormat.PCM_24 -> {
                    val v = Math.round(s * 8388607f).coerceIn(-8388608, 8388607)
                    dst.put((v and 0xFF).toByte())
                    dst.put(((v shr 8) and 0xFF).toByte())
                    dst.put(((v shr 16) and 0xFF).toByte())
                }
                SampleFormat.PCM_32 -> dst.putInt((s.toDouble() * 2147483647.0).toLong().coerceIn(-2147483648L, 2147483647L).toInt())
            }
        }
        return clipped
    }

    companion object {
        /** Reads [count] samples of [format] from [src] into [dst]. */
        fun decode(src: ByteBuffer, format: SampleFormat, dst: FloatArray, count: Int) {
            for (i in 0 until count) {
                dst[i] = when (format) {
                    SampleFormat.FLOAT_32 -> src.float
                    SampleFormat.PCM_16 -> src.short / 32768f
                    SampleFormat.PCM_24 -> {
                        val b0 = src.get().toInt() and 0xFF
                        val b1 = src.get().toInt() and 0xFF
                        val b2 = src.get().toInt()
                        ((b2 shl 16) or (b1 shl 8) or b0) / 8388608f
                    }
                    SampleFormat.PCM_32 -> (src.int / 2147483648.0).toFloat()
                }
            }
        }
    }
}
