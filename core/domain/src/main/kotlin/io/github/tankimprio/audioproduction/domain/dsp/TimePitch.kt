package io.github.tankimprio.audioproduction.domain.dsp

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A pull stream of planar audio: the clip renderer chains these (reverse → speed → stretch → pitch →
 * effects) so a long clip is processed piece by piece.
 */
interface PullSource {
    val channels: Int

    /** Fills up to [frames] frames into [dest] (one array per channel); returns 0 at the end. */
    fun read(dest: Array<FloatArray>, frames: Int): Int
}

/** Planar audio held in memory (tests, generated audio, previews). */
class ArrayPull(private val data: Array<FloatArray>) : PullSource {
    private var pos = 0
    override val channels: Int get() = data.size

    override fun read(dest: Array<FloatArray>, frames: Int): Int {
        val n = min(frames, data[0].size - pos)
        if (n <= 0) return 0
        for (c in data.indices) System.arraycopy(data[c], pos, dest[c], 0, n)
        pos += n
        return n
    }
}

/** Reads a source completely into memory (only for short material: previews, tests, analysis of a selection). */
fun PullSource.readAll(maxFrames: Int = Int.MAX_VALUE): Array<FloatArray> {
    val parts = ArrayList<Array<FloatArray>>()
    val sizes = ArrayList<Int>()
    var total = 0
    while (total < maxFrames) {
        val block = Array(channels) { FloatArray(8192) }
        val n = read(block, min(8192, maxFrames - total))
        if (n <= 0) break
        parts.add(block); sizes.add(n); total += n
    }
    val out = Array(channels) { FloatArray(total) }
    var at = 0
    for (p in parts.indices) {
        for (c in 0 until channels) System.arraycopy(parts[p][c], 0, out[c], at, sizes[p])
        at += sizes[p]
    }
    return out
}

/** Runs a [Processor] on a pull stream and removes its latency, so the output lines up with the input. */
class ProcessedPull(private val input: PullSource, private val processor: Processor) : PullSource {
    override val channels: Int get() = input.channels
    private var toSkip = processor.latency
    private var tailLeft = processor.latency
    private var inputDone = false
    private var temp = Array(input.channels) { FloatArray(0) }

    override fun read(dest: Array<FloatArray>, frames: Int): Int {
        while (true) {
            if (temp[0].size < frames) temp = Array(channels) { FloatArray(frames) }
            var n = if (inputDone) 0 else input.read(temp, frames)
            if (n <= 0) {
                inputDone = true
                // Push silence through so the delayed end comes out.
                if (tailLeft <= 0) return 0
                n = min(frames, tailLeft)
                for (c in 0 until channels) java.util.Arrays.fill(temp[c], 0, n, 0f)
                tailLeft -= n
            }
            processor.process(temp, n)
            val skip = min(toSkip, n)
            toSkip -= skip
            val out = n - skip
            if (out > 0) {
                for (c in 0 until channels) System.arraycopy(temp[c], skip, dest[c], 0, out)
                return out
            }
        }
    }
}

/**
 * Speed change like a tape (pitch follows speed). The speed may glide from [startSpeed] to [endSpeed]
 * across the clip (a speed curve). Cubic interpolation, with a low-pass first when speeding up so no
 * aliasing whistles appear.
 */
class SpeedPull(
    private val input: PullSource,
    sampleRate: Int,
    private val startSpeed: Double,
    private val endSpeed: Double,
    private val inputLength: Long,
) : PullSource {
    override val channels: Int get() = input.channels
    private val maxSpeed = max(startSpeed, endSpeed)
    private val antiAlias = if (maxSpeed > 1.0) List(channels) { BqCascade(Bq.butterworthQs(2).map { q -> Bq.lowPass(sampleRate, sampleRate * 0.45 / maxSpeed, q) }) } else null
    private val history = Array(channels) { FloatArray(BLOCK + 8) }
    private var histStart = -3L // absolute index of history[0]
    private var histLen = 0
    private var inputDone = false
    private var readPos = 0.0
    private val block = Array(channels) { FloatArray(BLOCK) }

    private fun speedAt(pos: Double): Double =
        if (inputLength <= 0) startSpeed else startSpeed + (endSpeed - startSpeed) * (pos / inputLength).coerceIn(0.0, 1.0)

    private fun ensure(upTo: Long): Boolean {
        while (histStart + histLen <= upTo) {
            if (inputDone) return false
            val n = input.read(block, BLOCK)
            if (n <= 0) {
                inputDone = true
                // Pad with zeros so the last samples can be interpolated.
                append(Array(channels) { FloatArray(4) }, 4)
                return histStart + histLen > upTo
            }
            antiAlias?.forEachIndexed { c, f -> f.process(block[c], n) }
            append(block, n)
        }
        return true
    }

    private fun append(src: Array<FloatArray>, n: Int) {
        // Keep the 4 newest samples plus the new block.
        val keep = min(histLen, 4)
        val drop = histLen - keep
        for (c in 0 until channels) {
            if (history[c].size < keep + n) {
                val bigger = FloatArray(keep + n + 8)
                System.arraycopy(history[c], drop, bigger, 0, keep)
                history[c] = bigger
            } else {
                System.arraycopy(history[c], drop, history[c], 0, keep)
            }
            System.arraycopy(src[c], 0, history[c], keep, n)
        }
        histStart += drop
        histLen = keep + n
    }

    override fun read(dest: Array<FloatArray>, frames: Int): Int {
        var produced = 0
        if (histLen == 0) { // three zeros before the first sample
            for (c in 0 until channels) java.util.Arrays.fill(history[c], 0, 3, 0f)
            histLen = 3
        }
        while (produced < frames) {
            if (readPos >= inputLength && inputLength > 0) break
            val i0 = floor(readPos).toLong()
            if (!ensure(i0 + 2)) break
            val t = (readPos - i0).toFloat()
            val base = (i0 - 1 - histStart).toInt()
            if (base < 0) { readPos += speedAt(readPos); continue }
            for (c in 0 until channels) {
                val h = history[c]
                val y0 = h[base]; val y1 = h[base + 1]; val y2 = h[base + 2]; val y3 = h[base + 3]
                // Catmull-Rom cubic.
                dest[c][produced] = y1 + 0.5f * t * (y2 - y0 + t * (2 * y0 - 5 * y1 + 4 * y2 - y3 + t * (3 * (y1 - y2) + y3 - y0)))
            }
            produced++
            readPos += speedAt(readPos)
        }
        return produced
    }

    companion object {
        private const val BLOCK = 4096

        /** Output length for a speed that glides linearly from [s0] to [s1] over [inputLength] samples. */
        fun outputLength(inputLength: Long, s0: Double, s1: Double): Long {
            if (inputLength <= 0) return 0
            if (kotlin.math.abs(s1 - s0) < 1e-9) return round(inputLength / s0).toLong()
            // dt/dx = 1/s(x), s linear in x → t = L/(s1−s0) · ln(s1/s0)
            return round(inputLength / (s1 - s0) * kotlin.math.ln(s1 / s0)).toLong()
        }
    }
}

/**
 * Tempo change without changing pitch (WSOLA): overlapping 30 ms pieces are re-spaced, each placed where it
 * fits the previous one best, which keeps speech natural. [tempo] 2.0 = twice as fast.
 */
class StretchPull(private val input: PullSource, sampleRate: Int, private val tempo: Double) : PullSource {
    override val channels: Int get() = input.channels
    private val frame = (sampleRate * 0.03).toInt() and 1.inv()
    private val overlap = frame / 2
    private val hopOut = frame - overlap
    private val search = (sampleRate * 0.012).toInt()
    private val window = DoubleArray(overlap) { 0.5 - 0.5 * cos(PI * it / overlap) }

    private var buffer = Array(channels) { FloatArray(0) }
    private var bufStart = 0L
    private var bufLen = 0
    private var inputDone = false
    private var inPos = 0.0 // ideal analysis position
    private val tail = Array(channels) { FloatArray(overlap) } // last overlap of the previous output piece
    private var first = true
    private val pending = Array(channels) { FloatArray(frame) }
    private var pendingLen = 0
    private var pendingPos = 0
    private val block = Array(channels) { FloatArray(4096) }

    private fun fill(upTo: Long): Boolean {
        while (bufStart + bufLen < upTo) {
            if (inputDone) return false
            val n = input.read(block, block[0].size)
            if (n <= 0) { inputDone = true; return false }
            if (buffer[0].size < bufLen + n) buffer = Array(channels) { c -> buffer[c].copyOf(max(buffer[c].size * 2, bufLen + n)) }
            for (c in 0 until channels) System.arraycopy(block[c], 0, buffer[c], bufLen, n)
            bufLen += n
        }
        return true
    }

    private fun discardBefore(abs: Long) {
        val drop = (abs - bufStart).toInt()
        if (drop <= 0) return
        val d = min(drop, bufLen)
        for (c in 0 until channels) System.arraycopy(buffer[c], d, buffer[c], 0, bufLen - d)
        bufLen -= d
        bufStart += d
    }

    private fun sample(c: Int, abs: Long): Float {
        val i = (abs - bufStart).toInt()
        return if (i in 0 until bufLen) buffer[c][i] else 0f
    }

    /** Makes the next output piece (hopOut samples) into [pending]. Returns false at the end. */
    private fun nextPiece(): Boolean {
        val ideal = round(inPos).toLong()
        val haveAll = fill(ideal + frame + search)
        if (!haveAll && ideal >= bufStart + bufLen) {
            // Flush the remaining tail once.
            if (first) return false
            for (c in 0 until channels) System.arraycopy(tail[c], 0, pending[c], 0, overlap)
            pendingLen = overlap; pendingPos = 0
            first = true
            return true
        }
        var best = ideal
        if (!first) {
            var bestScore = -Double.MAX_VALUE
            val lo = max(bufStart, ideal - search)
            val hi = ideal + search
            var cand = lo
            while (cand <= hi) {
                var score = 0.0
                var k = 0
                while (k < overlap) {
                    for (c in 0 until channels) score += tail[c][k] * sample(c, cand + k)
                    k += 4
                }
                if (score > bestScore) { bestScore = score; best = cand }
                cand += 2
            }
        }
        for (c in 0 until channels) {
            for (k in 0 until hopOut) {
                val s = sample(c, best + k)
                pending[c][k] = if (!first && k < overlap) (tail[c][k] * (1 - window[k]) + s * window[k]).toFloat() else s
            }
            for (k in 0 until overlap) tail[c][k] = sample(c, best + hopOut + k)
        }
        first = false
        pendingLen = hopOut; pendingPos = 0
        inPos += hopOut * tempo
        discardBefore(min(best, round(inPos).toLong()) - search - 4)
        return true
    }

    private var finished = false

    override fun read(dest: Array<FloatArray>, frames: Int): Int {
        var produced = 0
        while (produced < frames) {
            if (pendingPos >= pendingLen) {
                if (finished || !nextPiece()) { finished = true; break }
                if (first && pendingLen == overlap) finished = true // this was the tail flush
            }
            val n = min(frames - produced, pendingLen - pendingPos)
            for (c in 0 until channels) System.arraycopy(pending[c], pendingPos, dest[c], produced, n)
            pendingPos += n
            produced += n
        }
        return produced
    }
}

/**
 * Pitch shift without changing length (phase vocoder, 2048 points, 4× overlap). With [keepFormant] the
 * voice's own resonances stay in place (less "cartoon" sound); [formantShift] moves them on purpose
 * (child / giant voices). Latency is removed by [ProcessedPull].
 */
class PitchShifter(
    channels: Int,
    semitones: Double,
    private val keepFormant: Boolean,
    formantShiftSemis: Double = 0.0,
) : Processor {
    private val size = 2048
    private val hop = size / 4
    private val ratio = 2.0.pow(semitones / 12)
    private val formantRatio = 2.0.pow(formantShiftSemis / 12)
    override val latency: Int = size
    private val bins = size / 2 + 1
    private val expected = 2 * PI * hop / size
    private val units = List(channels) { Unit() }
    private val fftEnv = Fft(size)

    private inner class Unit {
        val lastPhase = DoubleArray(bins)
        val sumPhase = DoubleArray(bins)
        val mags = DoubleArray(bins)
        val freqs = DoubleArray(bins)
        val outMag = DoubleArray(bins)
        val outFreq = DoubleArray(bins)
        val stft = StftChannel(size) { re, im, _ -> frame(re, im) }

        fun frame(re: DoubleArray, im: DoubleArray) {
            for (k in 0 until bins) {
                val m = mag(re, im, k)
                val ph = atan2(im[k], re[k])
                var d = ph - lastPhase[k] - k * expected
                lastPhase[k] = ph
                d -= 2 * PI * round(d / (2 * PI))
                mags[k] = m
                freqs[k] = k + d / expected
            }
            outMag.fill(0.0); outFreq.fill(0.0)
            for (k in 0 until bins) {
                val t = round(k * ratio).toInt()
                if (t in 0 until bins && mags[k] > outMag[t]) {
                    outMag[t] = mags[k]
                    outFreq[t] = freqs[k] * ratio
                }
            }
            if (keepFormant || formantRatio != 1.0) {
                val envIn = envelope(mags)
                val envOut = envelope(outMag)
                for (k in 0 until bins) {
                    // Where the original resonance for this bin was (moved by formantRatio when asked).
                    val src = (k / formantRatio).coerceIn(0.0, bins - 1.0)
                    val i0 = src.toInt(); val f = src - i0
                    val wanted = envIn[i0] * (1 - f) + envIn[min(bins - 1, i0 + 1)] * f
                    val have = envOut[k]
                    if (have > 1e-9) outMag[k] *= (wanted / have).coerceIn(0.0, 30.0)
                }
            }
            for (k in 0 until bins) {
                sumPhase[k] += outFreq[k] * expected
                re[k] = outMag[k] * cos(sumPhase[k])
                im[k] = outMag[k] * sin(sumPhase[k])
                if (k in 1 until size / 2) { re[size - k] = re[k]; im[size - k] = -im[k] }
            }
        }
    }

    private val envRe = DoubleArray(size)
    private val envIm = DoubleArray(size)

    /** Smooth spectral envelope by cepstral liftering (keeps the first 40 quefrency bins). */
    private fun envelope(m: DoubleArray): DoubleArray {
        for (k in 0 until bins) {
            envRe[k] = safeLn(m[k]); envIm[k] = 0.0
            if (k in 1 until size / 2) { envRe[size - k] = envRe[k]; envIm[size - k] = 0.0 }
        }
        fftEnv.inverse(envRe, envIm)
        val lifter = 40
        for (q in 0 until size) {
            if (q in lifter until size - lifter) { envRe[q] = 0.0; envIm[q] = 0.0 }
        }
        fftEnv.forward(envRe, envIm)
        return DoubleArray(bins) { kotlin.math.exp(envRe[it]) }
    }

    override fun process(buf: Array<FloatArray>, frames: Int) {
        for (c in units.indices) units[c].stft.process(buf[c], frames)
    }

    override fun reset() = units.forEach { it.stft.reset(); it.lastPhase.fill(0.0); it.sumPhase.fill(0.0) }
}

/**
 * Paulstretch: extreme slow-down for ambient textures. Each 0.25 s window keeps its frequencies but gets
 * random phases. [factor] 1–50.
 */
class PaulStretchPull(private val input: PullSource, sampleRate: Int, private val factor: Double, windowSeconds: Double = 0.25) : PullSource {
    override val channels: Int get() = input.channels
    private val size = Integer.highestOneBit((sampleRate * windowSeconds).toInt().coerceAtLeast(256)) * 2
    private val half = size / 2
    private val fft = Fft(size)
    private val win = DoubleArray(size) { (1 - (2.0 * it / size - 1).pow(2)).pow(1.25) }
    private val inHop = max(1.0, half / factor)
    private var src = Array(channels) { FloatArray(0) }
    private var srcLen = 0
    private var srcStart = 0L
    private var inputDone = false
    private var pos = 0.0
    private val out = Array(channels) { DoubleArray(size) }
    private val ready = Array(channels) { FloatArray(half) }
    private var readyPos = half
    private var flushFrames = 2
    private val rnd = java.util.Random(7)
    private val re = DoubleArray(size)
    private val im = DoubleArray(size)
    private val block = Array(channels) { FloatArray(4096) }

    private fun have(upTo: Long): Boolean {
        while (srcStart + srcLen < upTo && !inputDone) {
            val n = input.read(block, block[0].size)
            if (n <= 0) { inputDone = true; break }
            if (src[0].size < srcLen + n) src = Array(channels) { c -> src[c].copyOf(max(src[c].size * 2, srcLen + n)) }
            for (c in 0 until channels) System.arraycopy(block[c], 0, src[c], srcLen, n)
            srcLen += n
        }
        return srcStart + srcLen > pos.toLong()
    }

    private fun step(): Boolean {
        val p = pos.toLong()
        if (!have(p + size)) {
            if (flushFrames-- <= 0) return false
        }
        val phases = DoubleArray(size / 2 + 1) { rnd.nextDouble() * 2 * PI }
        for (c in 0 until channels) {
            for (k in 0 until size) {
                val i = (p + k - srcStart).toInt()
                re[k] = (if (i in 0 until srcLen) src[c][i].toDouble() else 0.0) * win[k]
                im[k] = 0.0
            }
            fft.forward(re, im)
            for (k in 0..size / 2) {
                val m = sqrt(re[k] * re[k] + im[k] * im[k])
                re[k] = m * cos(phases[k]); im[k] = m * sin(phases[k])
                if (k in 1 until size / 2) { re[size - k] = re[k]; im[size - k] = -im[k] }
            }
            fft.inverse(re, im)
            val o = out[c]
            for (k in 0 until size) o[k] += re[k] * win[k] * 0.7
            for (k in 0 until half) ready[c][k] = o[k].toFloat()
            System.arraycopy(o, half, o, 0, half)
            java.util.Arrays.fill(o, half, size, 0.0)
        }
        pos += inHop
        val drop = (pos.toLong() - srcStart).toInt().coerceIn(0, srcLen)
        if (drop > 0) {
            for (c in 0 until channels) System.arraycopy(src[c], drop, src[c], 0, srcLen - drop)
            srcLen -= drop; srcStart += drop
        }
        readyPos = 0
        return true
    }

    override fun read(dest: Array<FloatArray>, frames: Int): Int {
        var produced = 0
        while (produced < frames) {
            if (readyPos >= half && !step()) break
            val n = min(frames - produced, half - readyPos)
            for (c in 0 until channels) System.arraycopy(ready[c], readyPos, dest[c], produced, n)
            readyPos += n; produced += n
        }
        return produced
    }
}

/** Channel changes for a clip (blueprint: mono ↔ stereo, split, swap). */
enum class ChannelOp { NONE, MONO_MIX, LEFT_ONLY, RIGHT_ONLY, SWAP }

/** Applies a [ChannelOp] and converts to [outChannels] (mono is copied to both sides). */
class ChannelPull(private val input: PullSource, private val op: ChannelOp, private val outChannels: Int) : PullSource {
    override val channels: Int get() = outChannels
    private var temp = Array(input.channels) { FloatArray(0) }

    override fun read(dest: Array<FloatArray>, frames: Int): Int {
        if (temp[0].size < frames) temp = Array(input.channels) { FloatArray(frames) }
        val n = input.read(temp, frames)
        if (n <= 0) return 0
        val stereoIn = input.channels == 2
        for (i in 0 until n) {
            val l = temp[0][i]
            val r = if (stereoIn) temp[1][i] else l
            val (ol, or) = when (op) {
                ChannelOp.NONE -> l to r
                ChannelOp.MONO_MIX -> ((l + r) * 0.5f).let { it to it }
                ChannelOp.LEFT_ONLY -> l to l
                ChannelOp.RIGHT_ONLY -> r to r
                ChannelOp.SWAP -> r to l
            }
            if (outChannels == 1) dest[0][i] = if (op == ChannelOp.NONE && stereoIn) (l + r) * 0.5f else ol
            else { dest[0][i] = ol; dest[1][i] = or }
        }
        return n
    }
}
