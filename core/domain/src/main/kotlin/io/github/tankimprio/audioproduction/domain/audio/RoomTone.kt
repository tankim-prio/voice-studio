package io.github.tankimprio.audioproduction.domain.audio

import io.github.tankimprio.audioproduction.domain.dsp.NoiseReduction

/** How strongly the room's background noise is removed from a scene's takes. */
enum class NoiseCleanLevel(val storageId: String, val reductionDb: Double) {
    OFF("off", 0.0),
    LIGHT("light", 6.0),
    MEDIUM("medium", 12.0),
    STRONG("strong", 18.0),
    ;

    companion object {
        /** Gentle by default (CLAUDE.md §4): strong reduction can make a voice sound processed. */
        val DEFAULT = MEDIUM

        fun fromStorageId(id: String?): NoiseCleanLevel = entries.firstOrNull { it.storageId == id } ?: DEFAULT
    }
}

/**
 * Room tone: 15 seconds of the room (owner's decision; 20 felt too long) with nobody speaking, recorded once at the start of a scene.
 * Its spectrum (the noise profile) tells the noise reduction exactly what to remove from every take of
 * the scene, which works better than guessing the noise from the takes themselves.
 */
object RoomTone {
    /** Length of the room-tone recording. */
    const val CAPTURE_SECONDS = 15

    /** A shorter room tone is not trusted (e.g. stopped after a second). */
    const val MIN_SECONDS = 3

    /** The first and last part are skipped: they often hold the tap on the screen or a breath. */
    private const val EDGE_SECONDS = 0.5

    /** How noisy the room is, from the room tone's average (RMS) level. Same limits as the microphone test. */
    fun classify(noiseDb: Double): MicCheck.Room = MicCheck.evaluate(noiseDb, -12.0, false).room

    /** The room's noise level: the average (RMS) level of the room tone, without its edges, in dBFS. */
    fun levelDb(samples: FloatArray, sampleRate: Int): Double {
        val edge = (EDGE_SECONDS * sampleRate).toInt().takeIf { samples.size > 4 * it } ?: 0
        var sum = 0.0
        for (i in edge until samples.size - edge) sum += samples[i].toDouble() * samples[i]
        val count = samples.size - 2 * edge
        return if (count <= 0) Decibels.SILENCE_DB else Decibels.fromAmplitude(kotlin.math.sqrt(sum / count))
    }

    /** The noise profile of a room-tone recording, or null when it is too short to be useful. */
    fun profile(samples: FloatArray, sampleRate: Int): FloatArray? {
        if (samples.size < MIN_SECONDS * sampleRate) return null
        val edge = (EDGE_SECONDS * sampleRate).toInt()
        return NoiseReduction.captureProfile(samples.copyOfRange(edge, samples.size - edge))
    }

    /**
     * Removes the room's noise from one mono take. Reads [source] from start to end and hands the cleaned
     * samples to [sink] in order: exactly [SampleSource.length] samples, aligned with the original (the
     * noise reduction's look-ahead is compensated), so the cleaned take can replace the original anywhere.
     * Returns false when [cancelled] stopped it.
     */
    fun clean(
        source: SampleSource,
        profile: FloatArray,
        level: NoiseCleanLevel,
        sink: (FloatArray, Int) -> Unit,
        progress: (Float) -> Unit = {},
        cancelled: () -> Boolean = { false },
    ): Boolean {
        val reducer = NoiseReduction(1, level.reductionDb, SENSITIVITY_DB, SMOOTHING_BANDS, profile)
        val latency = reducer.latency.toLong()
        val total = source.length
        val block = FloatArray(BLOCK)
        val planar = arrayOf(block)
        var read = 0L
        var skipped = 0L
        var written = 0L
        while (written < total) {
            if (cancelled()) return false
            // After the take ends, silence pushes the last samples out of the look-ahead buffer.
            val n = BLOCK
            val got = if (read < total) source.read(read, block, minOf(n.toLong(), total - read).toInt()) else 0
            if (got < n) java.util.Arrays.fill(block, got.coerceAtLeast(0), n, 0f)
            read += got.coerceAtLeast(0)
            reducer.process(planar, n)
            var from = 0
            if (skipped < latency) {
                val skip = minOf(latency - skipped, n.toLong()).toInt()
                skipped += skip
                from = skip
            }
            val count = minOf((n - from).toLong(), total - written).toInt()
            if (count > 0) {
                if (from == 0) {
                    sink(block, count)
                } else {
                    sink(block.copyOfRange(from, from + count), count)
                }
                written += count
            }
            progress(written.toFloat() / total.coerceAtLeast(1))
        }
        return true
    }

    /** How far above the room's noise a sound must be to count as voice (the default of the Clean tool). */
    private const val SENSITIVITY_DB = 6.0
    private const val SMOOTHING_BANDS = 3
    private const val BLOCK = 4096
}
