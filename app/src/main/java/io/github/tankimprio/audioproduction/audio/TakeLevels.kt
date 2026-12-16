package io.github.tankimprio.audioproduction.audio

import io.github.tankimprio.audioproduction.domain.audio.AutoLevel
import io.github.tankimprio.audioproduction.domain.audio.WavFileReader
import java.io.File

/**
 * The automatic volume of each take file ([AutoLevel]), measured once and remembered while the app runs.
 * Used by every take and scene playback, Confirm and export, so what you hear is what you export.
 * Switched in Settings (on by default); the original files are never changed.
 */
object TakeLevels {
    /** Mirrors the "Automatic volume" setting (kept up to date by the app container). */
    @Volatile
    var enabled: Boolean = true

    private val cache = object : LinkedHashMap<String, Double>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Double>?) = size > MAX_ENTRIES
    }

    /** The gain in dB for [file]; 0 when automatic volume is off or the file cannot be read. */
    fun gainDb(file: File): Double {
        if (!enabled) return 0.0
        // A changed file (same path, new length or time) is measured again.
        val key = "${file.path}:${file.length()}:${file.lastModified()}"
        synchronized(cache) { cache[key]?.let { return it } }
        val gain = runCatching {
            WavFileReader.open(file)?.use { reader -> AutoLevel.gainDb(AutoLevel.measure(reader, reader.info.sampleRate)) }
        }.getOrNull() ?: 0.0
        synchronized(cache) { cache[key] = gain }
        return gain
    }

    private const val MAX_ENTRIES = 1_000
}
