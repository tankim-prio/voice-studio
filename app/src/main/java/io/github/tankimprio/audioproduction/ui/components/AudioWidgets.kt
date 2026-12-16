package io.github.tankimprio.audioproduction.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.data.ImageStore
import io.github.tankimprio.audioproduction.domain.audio.Decibels
import io.github.tankimprio.audioproduction.domain.audio.LevelZone
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import io.github.tankimprio.audioproduction.ui.theme.StudioTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/** "−9.4 dB" (one decimal) or "—" for silence. */
fun dbText(db: Double): String =
    if (db <= -100) "—" else String.format(Locale.ROOT, "%.1f dB", db).replace('-', '−')

/** Colour for a level zone. Text labels always accompany it (never colour alone). */
@Composable
fun zoneColor(zone: LevelZone): Color = when (zone) {
    LevelZone.GOOD -> StudioTheme.colors.successText
    LevelZone.LOUD -> StudioTheme.colors.warningText
    LevelZone.CLIPPING -> StudioTheme.colors.dangerText
    else -> MaterialTheme.colorScheme.primary
}

/**
 * Peak meter from −60 to 0 dBFS. The target band (−12 to −6 dBFS, blueprint Part 09) is marked so a
 * beginner can aim for it; the bar colour and the label below say whether the level is right.
 */
@Composable
fun LevelMeter(peakDb: Double, modifier: Modifier = Modifier, height: Dp = 18.dp) {
    val zone = LevelZone.of(peakDb)
    val fill = zoneColor(zone)
    val track = MaterialTheme.colorScheme.surfaceVariant
    val band = StudioTheme.colors.successText.copy(alpha = 0.22f)
    val outline = MaterialTheme.colorScheme.outline
    val fraction = Decibels.meterFraction(peakDb)
    val description = stringResource(R.string.cd_level_meter, dbText(peakDb))
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .semantics { contentDescription = description },
    ) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = r)
        val bandStart = Decibels.meterFraction(-12.0) * size.width
        val bandEnd = Decibels.meterFraction(-6.0) * size.width
        drawRect(band, topLeft = Offset(bandStart, 0f), size = Size(bandEnd - bandStart, size.height))
        if (fraction > 0f) drawRoundRect(fill, size = Size(size.width * fraction, size.height), cornerRadius = r)
        listOf(-12.0, -6.0).forEach { db ->
            val x = Decibels.meterFraction(db) * size.width
            drawLine(outline, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2f)
        }
    }
}

/** Words for a level zone, shown under the meter. */
@Composable
fun zoneLabel(zone: LevelZone): String = stringResource(
    when (zone) {
        LevelZone.SILENT -> R.string.level_silent
        LevelZone.TOO_QUIET -> R.string.level_too_quiet
        LevelZone.LOW -> R.string.level_low
        LevelZone.GOOD -> R.string.level_good
        LevelZone.LOUD -> R.string.level_loud
        LevelZone.CLIPPING -> R.string.level_clipping
    },
)

/** Scrolling live waveform: one bar per recent block, mirrored around the centre line. */
@Composable
fun LiveWaveform(points: List<Float>, color: Color, modifier: Modifier = Modifier, capacity: Int = 160, height: Dp = 96.dp) {
    val baseline = MaterialTheme.colorScheme.outlineVariant
    val night = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Canvas(modifier = modifier.fillMaxWidth().height(height)) {
        val mid = size.height / 2
        drawLine(baseline, Offset(0f, mid), Offset(size.width, mid), strokeWidth = 2f)
        val step = size.width / capacity
        val startX = size.width - points.size * step
        points.forEachIndexed { i, p ->
            val h = (p * mid).coerceAtLeast(1.5f)
            val x = startX + i * step + step / 2
            drawLine(waveColor(p, night), Offset(x, mid - h), Offset(x, mid + h), strokeWidth = (step * 0.6f).coerceAtLeast(2f), cap = StrokeCap.Round)
        }
    }
}

private val WaveStops = listOf(
    0f to Color(0xFF5CC79A), // quiet: green
    0.45f to Color(0xFFF2C14E), // yellow
    0.68f to Color(0xFFF39C5A), // orange
    0.86f to Color(0xFFE5484D), // loud: red
    1f to Color(0xFFE83E8C), // at full scale: pink
)

/** Waveform colour by day: the dark text colour. */
private val DayWave = Color(0xFF172338)

/**
 * Waveform bar colour by loudness (owner's decision, modern rainbow look): [level] is a 0…1 peak, read on a
 * −40…0 dBFS scale so quiet speech is green and the loud parts turn orange, red and pink. By day every bar is
 * the dark text colour instead (owner's decision: easier to read on the light background).
 */
fun waveColor(level: Float, night: Boolean = true): Color {
    if (!night) return DayWave
    val db = if (level <= 0.0001f) -80f else 20f * kotlin.math.log10(level)
    val t = ((db + 40f) / 40f).coerceIn(0f, 1f)
    val i = WaveStops.indexOfFirst { it.first >= t }.coerceAtLeast(1)
    val (t0, c0) = WaveStops[i - 1]
    val (t1, c1) = WaveStops[i]
    return androidx.compose.ui.graphics.lerp(c0, c1, ((t - t0) / (t1 - t0)).coerceIn(0f, 1f))
}

/** Static waveform of a whole take or clip ([peaks] 0…1). [progress] (0…1) marks how much has played. */
@Composable
fun StaticWaveform(peaks: FloatArray?, color: Color, modifier: Modifier = Modifier, progress: Float? = null) {
    val head = MaterialTheme.colorScheme.onSurface
    val night = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Canvas(modifier = modifier) {
        val mid = size.height / 2
        if (peaks == null || peaks.isEmpty()) {
            drawLine(color.copy(alpha = 0.5f), Offset(0f, mid), Offset(size.width, mid), strokeWidth = 2f)
            return@Canvas
        }
        val bars = (size.width / 3f).toInt().coerceAtLeast(1)
        for (b in 0 until bars) {
            val from = b * peaks.size / bars
            val to = maxOf(from + 1, (b + 1) * peaks.size / bars)
            var peak = 0f
            for (i in from until minOf(to, peaks.size)) if (peaks[i] > peak) peak = peaks[i]
            val h = (peak * mid).coerceAtLeast(1f)
            val x = b * 3f + 1.5f
            // Coloured by loudness (owner's decision); the part still to play is dimmed.
            val ahead = progress != null && x > progress * size.width
            drawLine(waveColor(peak, night).copy(alpha = if (ahead) 0.45f else 1f), Offset(x, mid - h), Offset(x, mid + h), strokeWidth = 2f, cap = StrokeCap.Round)
        }
        if (progress != null) {
            val x = progress.coerceIn(0f, 1f) * size.width
            drawLine(head, Offset(x, 0f), Offset(x, size.height), strokeWidth = 3f)
        }
    }
}

/**
 * The big red record button (red is reserved for Record and Delete, blueprint Part 03).
 * Shows a stop square while recording, with a gentle pulse so the state is obvious.
 */
@Composable
fun RecordButton(recording: Boolean, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 88.dp) {
    val pulse = rememberInfiniteTransition(label = "record")
    val alpha by pulse.animateFloat(
        initialValue = 1f,
        targetValue = if (recording) 0.55f else 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "recordAlpha",
    )
    val description = stringResource(if (recording) R.string.cd_stop_recording else R.string.cd_start_recording)
    Box(
        modifier = modifier
            .size(size)
            .border(4.dp, StudioTheme.colors.record.copy(alpha = if (enabled) 0.35f else 0.15f), CircleShape)
            .padding(8.dp),
        contentAlignment = Alignment.Center,
    ) {
        FilledIconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier
                .size(size - 16.dp)
                .alpha(if (recording) alpha else 1f)
                .semantics { contentDescription = description },
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = StudioTheme.colors.record,
                contentColor = StudioTheme.colors.onRecord,
            ),
        ) {
            if (recording) {
                Box(Modifier.size(24.dp).background(StudioTheme.colors.onRecord, RoundedCornerShape(4.dp)))
            } else {
                Box(Modifier.size(28.dp).background(StudioTheme.colors.onRecord, CircleShape))
            }
        }
    }
}

/** Round play / pause button used for takes, clips and scenes. */
@Composable
fun PlayButton(playing: Boolean, onClick: () -> Unit, contentDescription: String, modifier: Modifier = Modifier, enabled: Boolean = true) {
    FilledIconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.size(44.dp),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    ) {
        Icon(if (playing) StudioIcons.Pause else StudioIcons.Play, contentDescription = contentDescription)
    }
}

/** Timer text in a monospace font so the digits do not jump. */
@Composable
fun TimerText(text: String, modifier: Modifier = Modifier, large: Boolean = true) {
    Text(
        text,
        modifier = modifier,
        style = if (large) MaterialTheme.typography.displaySmall else MaterialTheme.typography.titleMedium,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

/** A photo when there is one, otherwise the initials avatar (blueprint Part 06). */
@Composable
fun PhotoAvatar(photo: File?, initials: String, modifier: Modifier = Modifier, size: Int = 44, colorIndex: Int? = null) {
    val bitmap by produceState<android.graphics.Bitmap?>(null, photo) {
        value = photo?.let { withContext(Dispatchers.IO) { ImageStore.load(it) } }
    }
    val image = bitmap
    if (image != null) {
        Image(
            bitmap = image.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.size(size.dp).clip(CircleShape),
        )
    } else {
        InitialsAvatar(initials, modifier, size, colorIndex)
    }
}

/** Wide cover image for a project (or nothing). */
@Composable
fun CoverImage(photo: File?, modifier: Modifier = Modifier) {
    val bitmap by produceState<android.graphics.Bitmap?>(null, photo) {
        value = photo?.let { withContext(Dispatchers.IO) { ImageStore.load(it) } }
    }
    bitmap?.let {
        Image(
            bitmap = it.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.fillMaxWidth().height(140.dp).clip(MaterialTheme.shapes.large),
        )
    }
}

/** A small rounded label, e.g. "Take 02" or "Chosen". */
@Composable
fun Pill(text: String, modifier: Modifier = Modifier, emphasized: Boolean = false) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = if (emphasized) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        contentColor = if (emphasized) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp), maxLines = 1)
    }
}

/** Progress shown while something real is working (rendering, exporting, importing). */
@Composable
fun WorkProgress(title: String, fraction: Float?, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            if (fraction != null) Text("${(fraction * 100).toInt()} %", style = MaterialTheme.typography.labelLarge)
        }
        if (fraction != null) {
            LinearProgressIndicator(progress = { fraction.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}
