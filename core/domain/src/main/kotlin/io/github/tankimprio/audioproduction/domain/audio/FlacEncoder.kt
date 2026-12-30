package io.github.tankimprio.audioproduction.domain.audio

import java.io.OutputStream
import kotlin.math.abs
import kotlin.math.min

/**
 * Lossless FLAC writer in plain Kotlin (no library, no native code). Fixed linear predictors of order 0–4
 * with partitioned Rice coding, 4096-sample blocks, 16- or 24-bit. Streams straight to any output (the user's
 * chosen file); the total length must be known in advance because the header comes first.
 * Optional tags (title, artist…) are written as a Vorbis comment.
 */
class FlacEncoder(
    private val out: OutputStream,
    private val sampleRate: Int,
    private val channels: Int,
    private val bits: Int,
    private val totalFrames: Long,
    tags: Map<String, String> = emptyMap(),
) {
    private val block = BLOCK
    private val pending = Array(channels) { IntArray(block) }
    private var pendingCount = 0
    private var frameNumber = 0L
    private val writer = BitWriter(block * channels * 4 + 1024)
    private var ditherState = 0x2545F491L

    init {
        require(bits == 16 || bits == 24) { "FLAC export supports 16 or 24 bit" }
        require(channels in 1..2)
        out.write("fLaC".toByteArray(Charsets.US_ASCII))
        val hasTags = tags.isNotEmpty()
        // STREAMINFO
        val si = BitWriter(64)
        si.write(if (hasTags) 0 else 1, 1); si.write(0, 7); si.write(34, 24)
        si.write(block, 16); si.write(block, 16)
        si.write(0, 24); si.write(0, 24)
        si.write(sampleRate, 20); si.write(channels - 1, 3); si.write(bits - 1, 5)
        si.writeLong(totalFrames, 36)
        repeat(16) { si.write(0, 8) } // MD5 unknown (allowed by the format)
        out.write(si.bytes(), 0, si.byteLength())
        if (hasTags) writeTags(tags)
    }

    private fun writeTags(tags: Map<String, String>) {
        val body = java.io.ByteArrayOutputStream()
        fun le32(v: Int) { body.write(v and 0xFF); body.write((v shr 8) and 0xFF); body.write((v shr 16) and 0xFF); body.write((v ushr 24) and 0xFF) }
        val vendor = "Voice Studio".toByteArray(Charsets.UTF_8)
        le32(vendor.size); body.write(vendor)
        le32(tags.size)
        for ((k, v) in tags) {
            val entry = "${k.uppercase()}=$v".toByteArray(Charsets.UTF_8)
            le32(entry.size); body.write(entry)
        }
        val bytes = body.toByteArray()
        val header = BitWriter(8)
        header.write(1, 1); header.write(4, 7); header.write(bytes.size, 24)
        out.write(header.bytes(), 0, header.byteLength())
        out.write(bytes)
    }

    private fun dither(): Float {
        ditherState = ditherState xor (ditherState shl 13); ditherState = ditherState xor (ditherState ushr 7); ditherState = ditherState xor (ditherState shl 17)
        return ((ditherState ushr 40) and 0xFFFFFF).toFloat() / 16777216f
    }

    /** Adds [frames] frames of planar float audio (−1…1). */
    fun write(planar: Array<FloatArray>, frames: Int) {
        val scale = if (bits == 16) 32767f else 8388607f
        val maxV = if (bits == 16) 32767 else 8388607
        for (i in 0 until frames) {
            for (c in 0 until channels) {
                var v = planar[min(c, planar.size - 1)][i].coerceIn(-1f, 1f) * scale
                if (bits == 16) v += dither() - dither()
                pending[c][pendingCount] = Math.round(v).coerceIn(-maxV - 1, maxV)
            }
            if (++pendingCount == block) flushBlock()
        }
    }

    /** Writes the last partial block. Call once at the end. */
    fun finish() {
        if (pendingCount > 0) flushBlock()
        out.flush()
    }

    private fun flushBlock() {
        val n = pendingCount
        val w = writer
        w.reset()
        w.write(0x3FFE, 14); w.write(0, 1); w.write(0, 1)
        w.write(0b0111, 4) // block size: 16-bit value at the end of the header
        w.write(when (sampleRate) { 48_000 -> 0b1010; 44_100 -> 0b1001; 96_000 -> 0b1011; else -> 0 }, 4)
        w.write(if (channels == 1) 0 else 1, 4)
        w.write(if (bits == 16) 0b100 else 0b110, 3)
        w.write(0, 1)
        writeUtf8Number(w, frameNumber)
        w.write(n - 1, 16)
        w.write(crc8(w.bytes(), w.byteLength()), 8)
        for (c in 0 until channels) writeSubframe(w, pending[c], n)
        w.alignToByte()
        val crc = crc16(w.bytes(), w.byteLength())
        w.write(crc, 16)
        out.write(w.bytes(), 0, w.byteLength())
        frameNumber++
        pendingCount = 0
    }

    private val residual = IntArray(block)

    private fun writeSubframe(w: BitWriter, x: IntArray, n: Int) {
        // Constant block (e.g. digital silence).
        if ((1 until n).all { x[it] == x[0] }) {
            w.write(0, 1); w.write(0, 6); w.write(0, 1)
            w.writeSigned(x[0], bits)
            return
        }
        var bestOrder = 0
        var bestSum = Long.MAX_VALUE
        for (order in 0..min(4, n - 1)) {
            var sum = 0L
            for (i in order until n) sum += abs(predictResidual(x, i, order).toLong())
            if (sum < bestSum) { bestSum = sum; bestOrder = order }
        }
        for (i in bestOrder until n) residual[i] = predictResidual(x, i, bestOrder)
        val plan = planRice(residual, bestOrder, n)
        val verbatimBits = n.toLong() * bits
        val fixedBits = bestOrder.toLong() * bits + 6 + plan.bits
        if (fixedBits >= verbatimBits) {
            w.write(0, 1); w.write(1, 6); w.write(0, 1)
            for (i in 0 until n) w.writeSigned(x[i], bits)
            return
        }
        w.write(0, 1); w.write(0b001000 or bestOrder, 6); w.write(0, 1)
        for (i in 0 until bestOrder) w.writeSigned(x[i], bits)
        w.write(0, 2) // Rice, 4-bit parameters
        w.write(plan.partitionOrder, 4)
        val parts = 1 shl plan.partitionOrder
        val per = n shr plan.partitionOrder
        var idx = bestOrder
        for (p in 0 until parts) {
            val k = plan.params[p]
            w.write(k, 4)
            val end = (p + 1) * per
            while (idx < end) {
                val r = residual[idx++]
                val u = (r shl 1) xor (r shr 31)
                w.writeUnary(u ushr k)
                if (k > 0) w.write(u and ((1 shl k) - 1), k)
            }
        }
    }

    private fun predictResidual(x: IntArray, i: Int, order: Int): Int = when (order) {
        0 -> x[i]
        1 -> x[i] - x[i - 1]
        2 -> x[i] - 2 * x[i - 1] + x[i - 2]
        3 -> x[i] - 3 * x[i - 1] + 3 * x[i - 2] - x[i - 3]
        else -> x[i] - 4 * x[i - 1] + 6 * x[i - 2] - 4 * x[i - 3] + x[i - 4]
    }

    private class RicePlan(val partitionOrder: Int, val params: IntArray, val bits: Long)

    private fun planRice(r: IntArray, order: Int, n: Int): RicePlan {
        var best: RicePlan? = null
        var po = 0
        while (po <= 6 && (n shr po) > order && (n % (1 shl po)) == 0) {
            val parts = 1 shl po
            val per = n shr po
            val params = IntArray(parts)
            var total = 6L // coding method + partition order
            var start = order
            for (p in 0 until parts) {
                val end = (p + 1) * per
                var sum = 0L
                for (i in start until end) { val v = r[i]; sum += ((v shl 1) xor (v shr 31)).toLong() and 0xFFFFFFFFL }
                val count = (end - start).coerceAtLeast(1)
                var k = 0
                while (k < 14 && (count.toLong() shl (k + 1)) < sum) k++
                var bestK = k; var bestBits = Long.MAX_VALUE
                for (cand in maxOf(0, k - 1)..minOf(14, k + 1)) {
                    var b = 0L
                    for (i in start until end) { val v = r[i]; val u = ((v shl 1) xor (v shr 31)).toLong() and 0xFFFFFFFFL; b += (u ushr cand) + 1 + cand }
                    if (b < bestBits) { bestBits = b; bestK = cand }
                }
                params[p] = bestK
                total += 4 + bestBits
                start = end
            }
            if (best == null || total < best.bits) best = RicePlan(po, params, total)
            po++
        }
        return best ?: RicePlan(0, intArrayOf(0), Long.MAX_VALUE / 2)
    }

    private fun writeUtf8Number(w: BitWriter, value: Long) {
        when {
            value < 0x80 -> w.write(value.toInt(), 8)
            value < 0x800 -> { w.write(0xC0 or (value shr 6).toInt(), 8); w.write(0x80 or (value and 0x3F).toInt(), 8) }
            value < 0x10000 -> { w.write(0xE0 or (value shr 12).toInt(), 8); w.write(0x80 or ((value shr 6) and 0x3F).toInt(), 8); w.write(0x80 or (value and 0x3F).toInt(), 8) }
            value < 0x200000 -> {
                w.write(0xF0 or (value shr 18).toInt(), 8); w.write(0x80 or ((value shr 12) and 0x3F).toInt(), 8)
                w.write(0x80 or ((value shr 6) and 0x3F).toInt(), 8); w.write(0x80 or (value and 0x3F).toInt(), 8)
            }
            else -> {
                w.write(0xF8 or (value shr 24).toInt(), 8); w.write(0x80 or ((value shr 18) and 0x3F).toInt(), 8)
                w.write(0x80 or ((value shr 12) and 0x3F).toInt(), 8); w.write(0x80 or ((value shr 6) and 0x3F).toInt(), 8)
                w.write(0x80 or (value and 0x3F).toInt(), 8)
            }
        }
    }

    companion object {
        const val BLOCK = 4096

        fun crc8(data: ByteArray, len: Int): Int {
            var crc = 0
            for (i in 0 until len) {
                crc = crc xor (data[i].toInt() and 0xFF)
                repeat(8) { crc = if (crc and 0x80 != 0) ((crc shl 1) xor 0x07) and 0xFF else (crc shl 1) and 0xFF }
            }
            return crc
        }

        fun crc16(data: ByteArray, len: Int): Int {
            var crc = 0
            for (i in 0 until len) {
                crc = crc xor ((data[i].toInt() and 0xFF) shl 8)
                repeat(8) { crc = if (crc and 0x8000 != 0) ((crc shl 1) xor 0x8005) and 0xFFFF else (crc shl 1) and 0xFFFF }
            }
            return crc
        }
    }
}

/** MSB-first bit writer into a growing byte array. */
class BitWriter(initial: Int) {
    private var buf = ByteArray(initial)
    private var bitPos = 0L

    fun reset() { bitPos = 0; java.util.Arrays.fill(buf, 0.toByte()) }

    fun bytes(): ByteArray = buf
    fun byteLength(): Int = ((bitPos + 7) / 8).toInt()

    private fun ensure(extraBits: Int) {
        val need = ((bitPos + extraBits + 7) / 8).toInt() + 1
        if (need > buf.size) buf = buf.copyOf(maxOf(need, buf.size * 2))
    }

    fun write(value: Int, count: Int) {
        if (count == 0) return
        ensure(count)
        for (i in count - 1 downTo 0) {
            if ((value ushr i) and 1 != 0) {
                val byte = (bitPos / 8).toInt()
                buf[byte] = (buf[byte].toInt() or (0x80 ushr (bitPos % 8).toInt())).toByte()
            }
            bitPos++
        }
    }

    fun writeLong(value: Long, count: Int) {
        ensure(count)
        for (i in count - 1 downTo 0) write(((value ushr i) and 1L).toInt(), 1)
    }

    fun writeSigned(value: Int, count: Int) = write(value and ((1L shl count) - 1).toInt(), count)

    fun writeUnary(zeros: Int) {
        ensure(zeros + 1)
        bitPos += zeros // the buffer is zero-filled
        write(1, 1)
    }

    fun alignToByte() {
        val r = (bitPos % 8).toInt()
        if (r != 0) bitPos += 8 - r
    }
}
