package io.github.tankimprio.audioproduction.audio

import android.util.LruCache
import io.github.tankimprio.audioproduction.domain.audio.WavFileReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

/**
 * Waveform overviews for takes: the peak of every 10 ms (480 samples), 0…1. Read once per file and kept in
 * a small memory cache, so the timeline and take lists draw real audio without re-reading files.
 */
object Waveforms {
    const val SAMPLES_PER_PEAK = 480

    private val cache = object : LruCache<String, FloatArray>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: FloatArray): Int = value.size * 4
    }

    suspend fun peaks(file: File): FloatArray? {
        val key = "${file.path}:${file.lastModified()}"
        cache.get(key)?.let { return it }
        val peaks = withContext(Dispatchers.IO) {
            WavFileReader.open(file)?.use { reader ->
                val count = ((reader.length + SAMPLES_PER_PEAK - 1) / SAMPLES_PER_PEAK).toInt()
                val result = FloatArray(count)
                val buf = FloatArray(SAMPLES_PER_PEAK * 64)
                var pos = 0L
                while (true) {
                    val n = reader.read(pos, buf, buf.size)
                    if (n <= 0) break
                    for (i in 0 until n) {
                        val bucket = ((pos + i) / SAMPLES_PER_PEAK).toInt()
                        val a = abs(buf[i])
                        if (a > result[bucket]) result[bucket] = a
                    }
                    pos += n
                }
                // Square-root scale makes quiet speech visible without hiding loud parts.
                for (i in result.indices) result[i] = kotlin.math.sqrt(result[i].coerceIn(0f, 1f))
                result
            }
        } ?: return null
        cache.put(key, peaks)
        return peaks
    }
}
