package io.github.tankimprio.audioproduction.ui.screens.record

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.data.SceneRoomTone
import io.github.tankimprio.audioproduction.domain.audio.WavFileReader
import io.github.tankimprio.audioproduction.domain.dsp.Spectrum
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow

/** The room tone's average spectrum: level per frequency band, measured from the recording itself. */
internal class NoiseBands(val db: DoubleArray) {
    /** Centre frequency of band [i] (bands are log-spaced from [LOW_HZ] to [HIGH_HZ]). */
    fun centreHz(i: Int): Double = LOW_HZ * (HIGH_HZ / LOW_HZ).pow((i + 0.5) / db.size)

    val strongestHz: Double get() = centreHz(db.indices.maxByOrNull { db[it] } ?: 0)

    companion object {
        const val LOW_HZ = 20.0
        const val HIGH_HZ = 20_000.0
        private const val BANDS = 48

        /** Reads the room tone (at most 30 s) and measures it; null when there is no readable room tone. */
        fun measure(tone: SceneRoomTone): NoiseBands? {
            val file = tone.file ?: return null
            return WavFileReader.open(file)?.use { reader ->
                val spectrum = Spectrum()
                val buf = FloatArray(8192)
                val end = minOf(reader.length, 30L * reader.info.sampleRate)
                var pos = 0L
                while (pos < end) {
                    val n = reader.read(pos, buf, minOf(buf.size.toLong(), end - pos).toInt())
                    if (n <= 0) break
                    spectrum.add(buf, n)
                    pos += n
                }
                NoiseBands(spectrum.bandsDb(reader.info.sampleRate, BANDS, HIGH_HZ))
            }
        }
    }
}

/**
 * "What noise was in the room": a bar graph of the room tone's frequencies (low hum on the left, hiss on the
 * right) and the frequency where it is strongest. Measured on a background thread from the real recording.
 */
@Composable
internal fun NoiseSpectrum(tone: SceneRoomTone, modifier: Modifier = Modifier) {
    val bands by produceState<NoiseBands?>(null, tone.file?.path, tone.recordedAt) {
        value = withContext(Dispatchers.Default) { runCatching { NoiseBands.measure(tone) }.getOrNull() }
    }
    val current = bands
    Column(modifier.fillMaxWidth()) {
        Text(stringResource(R.string.noise_spectrum_title), style = MaterialTheme.typography.labelLarge)
        if (current == null) {
            Text(
                stringResource(R.string.meter_measuring),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        } else {
            SpectrumGraph(current)
        }
    }
}

@Composable
private fun SpectrumGraph(current: NoiseBands) {
    Column(Modifier.fillMaxWidth()) {
        val strongest = hzText(current.strongestHz)
        val description = stringResource(R.string.noise_spectrum_strongest, strongest)
        val barColor = MaterialTheme.colorScheme.primary
        val gridColor = MaterialTheme.colorScheme.outlineVariant
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(96.dp)
                .padding(top = 6.dp)
                .semantics { contentDescription = description },
        ) {
            val db = current.db
            // Scaled to the loudest band: the shape matters here, not the absolute level.
            val top = (db.maxOrNull() ?: 0.0) + 3.0
            val range = 48.0
            val gap = 1.dp.toPx()
            val barWidth = (size.width - gap * (db.size - 1)) / db.size
            for (x in listOf(100.0, 1_000.0, 10_000.0)) {
                val px = (ln(x / NoiseBands.LOW_HZ) / ln(NoiseBands.HIGH_HZ / NoiseBands.LOW_HZ)).toFloat() * size.width
                drawLine(gridColor, Offset(px, 0f), Offset(px, size.height), strokeWidth = 1.dp.toPx())
            }
            db.forEachIndexed { i, v ->
                val fraction = ((v - (top - range)) / range).coerceIn(0.02, 1.0).toFloat()
                val h = fraction * size.height
                drawRoundRect(
                    color = barColor.copy(alpha = 0.35f + 0.65f * fraction),
                    topLeft = Offset(i * (barWidth + gap), size.height - h),
                    size = Size(barWidth, h),
                    cornerRadius = CornerRadius(barWidth / 3),
                )
            }
        }
        FrequencyAxis()
        Text(
            description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

/** "100 Hz", "1 kHz", "10 kHz" under their grid lines. */
@Composable
private fun FrequencyAxis() {
    val labels = listOf(100.0, 1_000.0, 10_000.0)
    val style = MaterialTheme.typography.labelSmall
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Layout(
        content = { labels.forEach { Box { Text(hzText(it), style = style, color = color) } } },
        modifier = Modifier.fillMaxWidth(),
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0)) }
        val height = placeables.maxOfOrNull { it.height } ?: 0
        layout(constraints.maxWidth, height) {
            placeables.forEachIndexed { i, p ->
                val centre = (ln(labels[i] / NoiseBands.LOW_HZ) / ln(NoiseBands.HIGH_HZ / NoiseBands.LOW_HZ)) * constraints.maxWidth
                p.place((centre - p.width / 2).toInt().coerceIn(0, constraints.maxWidth - p.width), 0)
            }
        }
    }
}

private fun hzText(hz: Double): String {
    // Rounded to a readable value: 52 Hz, 180 Hz, 1.2 kHz, 8 kHz.
    return if (hz < 1_000) {
        val step = if (hz < 100) 1.0 else 10.0
        String.format(Locale.ROOT, "%.0f Hz", (hz / step).let { kotlin.math.round(it) } * step)
    } else {
        val k = hz / 1_000
        if (k < 10) String.format(Locale.ROOT, "%.1f kHz", k) else String.format(Locale.ROOT, "%.0f kHz", k)
    }
}
