package io.github.tankimprio.audioproduction.domain.audio

import kotlin.math.sqrt

/**
 * Measures a take while it is recorded (or read back): peak, clipping, an estimated noise floor
 * and where speech starts and ends. Works in 20 ms windows, so memory stays small even for long takes.
 */
class TakeAnalyzer(sampleRate: Int = StudioAudio.SAMPLE_RATE) {
    private val windowSize = sampleRate / 50
    private val windowDb = FloatList()
    private var windowSum = 0.0
    private var windowFill = 0
    private var peak = 0f
    private var clipped = 0L
    private var total = 0L

    fun add(samples: FloatArray, offset: Int = 0, count: Int = samples.size - offset) {
        for (i in offset until offset + count) {
            val s = samples[i]
            val a = if (s < 0) -s else s
            if (a > peak) peak = a
            if (a >= StudioAudio.CLIP_LEVEL) clipped++
            windowSum += s.toDouble() * s
            windowFill++
            if (windowFill == windowSize) closeWindow()
        }
        total += count
    }

    private fun closeWindow() {
        windowDb.add(Decibels.fromAmplitude(sqrt(windowSum / windowFill)).toFloat())
        windowSum = 0.0
        windowFill = 0
    }

    fun result(): TakeReport {
        if (windowFill > 0) closeWindow()
        val sorted = windowDb.toArray().sortedArray()
        fun percentile(p: Double): Double =
            if (sorted.isEmpty()) Decibels.SILENCE_DB else sorted[((sorted.size - 1) * p).toInt()].toDouble()
        val noiseFloor = percentile(0.10)
        val speechLevel = percentile(0.95)
        val trim = SilenceRules.findSpeech(windowDb.toArray(), windowSize, total, noiseFloor)
        return TakeReport(
            lengthSamples = total,
            peakDb = Decibels.fromAmplitude(peak.toDouble()),
            clippedSamples = clipped,
            noiseFloorDb = noiseFloor,
            speechLevelDb = speechLevel,
            speechStart = trim.first,
            speechEnd = trim.second,
        )
    }
}

/** Measured facts about one take. Estimates only: the owner still has to listen (blueprint Part 28). */
data class TakeReport(
    val lengthSamples: Long,
    val peakDb: Double,
    val clippedSamples: Long,
    val noiseFloorDb: Double,
    val speechLevelDb: Double,
    /** First sample to keep if leading silence is trimmed. */
    val speechStart: Long,
    /** End (exclusive) if trailing silence is trimmed. */
    val speechEnd: Long,
) {
    val findings: List<TakeFinding>
        get() = buildList {
            if (lengthSamples < StudioAudio.SAMPLE_RATE / 4) add(TakeFinding.VERY_SHORT)
            if (clippedSamples > 0) add(TakeFinding.CLIPPED)
            else if (peakDb > -3.0) add(TakeFinding.VERY_LOUD)
            if (peakDb < -24.0) add(TakeFinding.TOO_QUIET)
            if (noiseFloorDb > -45.0) add(TakeFinding.NOISY)
            else if (noiseFloorDb > -55.0) add(TakeFinding.SOME_NOISE)
            if (isEmpty()) add(TakeFinding.GOOD_LEVEL)
        }
}

enum class TakeFinding { GOOD_LEVEL, VERY_SHORT, CLIPPED, VERY_LOUD, TOO_QUIET, SOME_NOISE, NOISY }

/** Leading/trailing silence detection. Pauses inside the performance are never touched (blueprint Part 10). */
object SilenceRules {
    /** Speech starts this much earlier than detected, so soft breaths and consonants are kept. */
    const val PAD_BEFORE_MS = 120L
    const val PAD_AFTER_MS = 200L

    /**
     * @param windowDb RMS level of consecutive windows of [windowSize] samples.
     * @return (start, end) samples to keep; the whole take when nothing clearly louder than the noise is found.
     */
    fun findSpeech(windowDb: FloatArray, windowSize: Int, totalSamples: Long, noiseFloorDb: Double): Pair<Long, Long> {
        if (windowDb.isEmpty() || totalSamples <= 0) return 0L to totalSamples
        val threshold = (noiseFloorDb + 12.0).coerceIn(-60.0, -35.0)
        // Two consecutive loud windows (40 ms) count as speech, so a single click does not.
        var first = -1
        for (i in 0 until windowDb.size - 1) {
            if (windowDb[i] > threshold && windowDb[i + 1] > threshold) { first = i; break }
        }
        if (first < 0) return 0L to totalSamples
        var last = first
        for (i in windowDb.size - 1 downTo 1) {
            if (windowDb[i] > threshold && windowDb[i - 1] > threshold) { last = i; break }
        }
        val sampleRate = windowSize * 50L
        val start = (first.toLong() * windowSize - PAD_BEFORE_MS * sampleRate / 1000).coerceAtLeast(0L)
        val end = ((last + 1L) * windowSize + PAD_AFTER_MS * sampleRate / 1000).coerceAtMost(totalSamples)
        return if (end - start < sampleRate / 10) 0L to totalSamples else start to end
    }
}

/** Small growable float list (avoids boxing thousands of Floats). */
internal class FloatList {
    private var data = FloatArray(256)
    var size = 0
        private set

    fun add(value: Float) {
        if (size == data.size) data = data.copyOf(size * 2)
        data[size++] = value
    }

    fun toArray(): FloatArray = data.copyOf(size)
}

/** Microphone and room check (blueprint Part 28): a quiet part, then normal speech. */
object MicCheck {
    enum class Room { QUIET, SOME_NOISE, NOISY }
    enum class Level { TOO_QUIET, GOOD, TOO_LOUD }

    data class Result(val room: Room, val level: Level, val noiseFloorDb: Double, val speechPeakDb: Double)

    fun evaluate(noiseFloorDb: Double, speechPeakDb: Double, clipped: Boolean): Result {
        val room = when {
            noiseFloorDb > -45.0 -> Room.NOISY
            noiseFloorDb > -55.0 -> Room.SOME_NOISE
            else -> Room.QUIET
        }
        val level = when {
            clipped || speechPeakDb > -3.0 -> Level.TOO_LOUD
            speechPeakDb < -20.0 -> Level.TOO_QUIET
            else -> Level.GOOD
        }
        return Result(room, level, noiseFloorDb, speechPeakDb)
    }
}
