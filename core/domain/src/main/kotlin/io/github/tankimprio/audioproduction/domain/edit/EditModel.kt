package io.github.tankimprio.audioproduction.domain.edit

import io.github.tankimprio.audioproduction.domain.dsp.ChannelOp
import io.github.tankimprio.audioproduction.domain.dsp.EffectSpec
import io.github.tankimprio.audioproduction.domain.dsp.EffectType
import io.github.tankimprio.audioproduction.domain.dsp.SpeedPull
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * The Edit Studio's data. Everything is non-destructive: imported audio ("sources") is never changed;
 * clips only point into it and carry settings. All positions are in samples at [EditProject.sampleRate].
 */
data class EditSource(
    val id: String,
    /** File name inside the edit's folder. */
    val fileName: String,
    val channels: Int,
    val frames: Long,
    /** What the user sees, e.g. the imported file's name. */
    val name: String,
)

enum class FadeCurve { LINEAR, SMOOTH, FAST, SLOW }

/** A volume point on a clip (key-frame): [offset] samples from the clip start, [gainDb] there. */
data class EnvelopePoint(val offset: Long, val gainDb: Double)

/**
 * Changes that need the clip to be rendered (yellow "working" status while it happens): speed, tempo,
 * pitch, Paulstretch, reverse, repeat, channel changes and the clip's effects.
 */
data class ClipProcess(
    val reverse: Boolean = false,
    /** Tape-style speed at the clip start (pitch follows). */
    val speed: Double = 1.0,
    /** Speed at the clip end for a speed curve; null = constant [speed]. */
    val speedEndOrNull: Double? = null,
    /** Tempo without pitch change (2.0 = twice as fast). */
    val tempo: Double = 1.0,
    val pitchSemis: Double = 0.0,
    val keepFormant: Boolean = true,
    val formantSemis: Double = 0.0,
    /** Paulstretch factor (1 = off). */
    val stretch: Double = 1.0,
    /** Extra copies played after the clip (Repeat). */
    val repeat: Int = 0,
    val channelOp: ChannelOp = ChannelOp.NONE,
    val effects: List<EffectSpec> = emptyList(),
) {
    /** Effective end speed (same as [speed] unless a speed curve is set). */
    val speedEnd: Double get() = speedEndOrNull ?: speed

    val needsRender: Boolean
        get() = reverse || speed != 1.0 || speedEnd != 1.0 || tempo != 1.0 || pitchSemis != 0.0 || formantSemis != 0.0 ||
            stretch != 1.0 || repeat > 0 || channelOp != ChannelOp.NONE || effects.any { it.enabled && !it.isNeutral }

    /** Output length for [sourceLength] input samples. */
    fun outputLength(sourceLength: Long): Long {
        var len = SpeedPull.outputLength(sourceLength, speed, speedEnd)
        if (tempo != 1.0) len = (len / tempo).roundToLong()
        if (stretch > 1.0) len = (len * stretch).roundToLong()
        return len * (repeat + 1)
    }

    /** Source samples needed for [length] output samples (inverse of [outputLength], used by trimming). */
    fun sourceFor(length: Long, sourceLength: Long): Long {
        val out = outputLength(sourceLength).coerceAtLeast(1)
        return (length.toDouble() * sourceLength / out).roundToLong()
    }
}

data class EditClip(
    val id: String,
    val sourceId: String,
    val name: String,
    /** Where the clip starts on the timeline. */
    val position: Long,
    val sourceStart: Long,
    val sourceLength: Long,
    val gainDb: Double = 0.0,
    val fadeIn: Long = 0,
    val fadeOut: Long = 0,
    val fadeCurve: FadeCurve = FadeCurve.SMOOTH,
    val envelope: List<EnvelopePoint> = emptyList(),
    val process: ClipProcess = ClipProcess(),
) {
    val length: Long get() = if (process.needsRender) process.outputLength(sourceLength) else sourceLength
    val end: Long get() = position + length

    fun contains(t: Long) = t > position && t < end
}

data class EditTrack(
    val id: String,
    val name: String,
    val colorIndex: Int,
    val clips: List<EditClip> = emptyList(),
    val muted: Boolean = false,
    val solo: Boolean = false,
    val volumeDb: Double = 0.0,
    /** −1 left … +1 right. */
    val pan: Double = 0.0,
    val effects: List<EffectSpec> = emptyList(),
    /** Auto-duck: this track (e.g. music) is turned down while the other tracks have sound. */
    val duck: Boolean = false,
    val duckAmountDb: Double = 12.0,
) {
    val end: Long get() = clips.maxOfOrNull { it.end } ?: 0
}

data class EditLabel(val id: String, val start: Long, val end: Long, val text: String)

/** Settings on the whole mix. [loudnessTarget] null = keep the level; [appliedGainDb] is what was measured for it. */
data class MasterSettings(
    val effects: List<EffectSpec> = emptyList(),
    val loudnessTarget: Double? = null,
    val appliedGainDb: Double = 0.0,
    val limiter: Boolean = true,
    val ceilingDb: Double = -1.0,
)

data class EditProject(
    val id: String,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
    val sampleRate: Int = 48_000,
    val sources: List<EditSource> = emptyList(),
    val tracks: List<EditTrack> = emptyList(),
    val labels: List<EditLabel> = emptyList(),
    val master: MasterSettings = MasterSettings(),
) {
    val duration: Long get() = max(tracks.maxOfOrNull { it.end } ?: 0, labels.maxOfOrNull { it.end } ?: 0)

    fun source(id: String): EditSource? = sources.firstOrNull { it.id == id }
    fun track(id: String): EditTrack? = tracks.firstOrNull { it.id == id }
    fun clip(id: String): EditClip? = tracks.firstNotNullOfOrNull { t -> t.clips.firstOrNull { it.id == id } }
    fun trackOf(clipId: String): EditTrack? = tracks.firstOrNull { t -> t.clips.any { it.id == clipId } }

    /** True when any audible clip is stereo or panned, so a stereo export makes sense. */
    val hasStereoContent: Boolean
        get() = tracks.any { t -> t.pan != 0.0 || t.clips.any { c -> (source(c.sourceId)?.channels ?: 1) > 1 } } ||
            tracks.any { t -> t.effects.any { it.type == EffectType.REVERB } }
}

/** Gain of a fade at position [t] (0…1) of its length, rising. */
fun fadeShape(curve: FadeCurve, t: Double): Double {
    val x = t.coerceIn(0.0, 1.0)
    return when (curve) {
        FadeCurve.LINEAR -> x
        FadeCurve.SMOOTH -> kotlin.math.sin(x * Math.PI / 2).let { it * it }
        FadeCurve.FAST -> kotlin.math.sqrt(x)
        FadeCurve.SLOW -> x * x
    }
}

/** Envelope value in dB at [offset] (linear in dB between points). */
fun envelopeDb(points: List<EnvelopePoint>, offset: Long): Double {
    if (points.isEmpty()) return 0.0
    if (offset <= points.first().offset) return points.first().gainDb
    if (offset >= points.last().offset) return points.last().gainDb
    for (i in 1 until points.size) {
        val b = points[i]
        if (offset <= b.offset) {
            val a = points[i - 1]
            val span = (b.offset - a.offset).coerceAtLeast(1)
            return a.gainDb + (b.gainDb - a.gainDb) * (offset - a.offset).toDouble() / span
        }
    }
    return points.last().gainDb
}

internal fun clampRange(v: Long, lo: Long, hi: Long) = min(hi, max(lo, v))
