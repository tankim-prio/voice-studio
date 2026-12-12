package io.github.tankimprio.audioproduction.domain.edit

import io.github.tankimprio.audioproduction.domain.dsp.ChannelOp
import io.github.tankimprio.audioproduction.domain.dsp.Region
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * Every edit as a pure function: old project in, new project out. That makes undo/redo exact and
 * the rules unit-testable. Nothing here touches audio files.
 */
object EditOps {
    fun newId(): String = UUID.randomUUID().toString()

    const val TRACK_COLORS = 6

    // ---------- tracks

    fun addTrack(p: EditProject, name: String): Pair<EditProject, String> {
        val id = newId()
        val track = EditTrack(id, name, p.tracks.size % TRACK_COLORS)
        return p.copy(tracks = p.tracks + track) to id
    }

    fun removeTrack(p: EditProject, trackId: String) = p.copy(tracks = p.tracks.filterNot { it.id == trackId })

    fun updateTrack(p: EditProject, trackId: String, change: (EditTrack) -> EditTrack) =
        p.copy(tracks = p.tracks.map { if (it.id == trackId) change(it) else it })

    fun moveTrack(p: EditProject, trackId: String, delta: Int): EditProject {
        val i = p.tracks.indexOfFirst { it.id == trackId }
        val j = i + delta
        if (i < 0 || j !in p.tracks.indices) return p
        val list = p.tracks.toMutableList()
        val t = list.removeAt(i)
        list.add(j, t)
        return p.copy(tracks = list)
    }

    fun duplicateTrack(p: EditProject, trackId: String, copyName: String): EditProject {
        val t = p.track(trackId) ?: return p
        val copy = t.copy(id = newId(), name = copyName, clips = t.clips.map { it.copy(id = newId()) }, solo = false)
        val i = p.tracks.indexOf(t)
        return p.copy(tracks = p.tracks.toMutableList().apply { add(i + 1, copy) })
    }

    // ---------- clips

    fun updateClip(p: EditProject, clipId: String, change: (EditClip) -> EditClip) =
        p.copy(tracks = p.tracks.map { t -> if (t.clips.none { it.id == clipId }) t else t.copy(clips = t.clips.map { if (it.id == clipId) change(it) else it }.sortedBy { it.position }) })

    fun addClip(p: EditProject, trackId: String, clip: EditClip) =
        updateTrack(p, trackId) { t -> t.copy(clips = (t.clips + clip).sortedBy { it.position }) }

    fun removeClip(p: EditProject, clipId: String, ripple: Boolean): EditProject {
        val track = p.trackOf(clipId) ?: return p
        val clip = track.clips.first { it.id == clipId }
        return updateTrack(p, track.id) { t ->
            t.copy(clips = t.clips.filterNot { it.id == clipId }.map { c ->
                if (ripple && c.position >= clip.end) c.copy(position = c.position - clip.length) else c
            })
        }
    }

    /** Splits [clip] at timeline time [at]; returns the left and right parts (null when [at] is not inside). */
    fun splitClip(clip: EditClip, at: Long): Pair<EditClip, EditClip>? {
        if (!clip.contains(at)) return null
        val offset = at - clip.position
        val srcOffset = if (clip.process.needsRender) clip.process.sourceFor(offset, clip.sourceLength) else offset
        if (srcOffset <= 0 || srcOffset >= clip.sourceLength) return null
        val reverse = clip.process.reverse
        // A reversed clip plays its source backwards, so the left part comes from the end of the source range.
        val leftSrcStart = if (reverse) clip.sourceStart + clip.sourceLength - srcOffset else clip.sourceStart
        val rightSrcStart = if (reverse) clip.sourceStart else clip.sourceStart + srcOffset
        val left = clip.copy(
            sourceStart = leftSrcStart,
            sourceLength = srcOffset,
            fadeOut = 0,
            envelope = clip.envelope.filter { it.offset <= offset },
            process = clip.process.copy(repeat = 0),
        )
        val right = clip.copy(
            id = newId(),
            position = at,
            sourceStart = rightSrcStart,
            sourceLength = clip.sourceLength - srcOffset,
            fadeIn = 0,
            envelope = clip.envelope.filter { it.offset >= offset }.map { it.copy(offset = it.offset - offset) },
            process = clip.process.copy(repeat = 0),
        )
        val (fixedLeft, fixedRight) = if (clip.process.speed != clip.process.speedEnd) {
            // Keep the speed curve continuous across the cut.
            val t = srcOffset.toDouble() / clip.sourceLength
            val mid = clip.process.speed + (clip.process.speedEnd - clip.process.speed) * t
            left.copy(process = left.process.copy(speedEndOrNull = mid)) to right.copy(process = right.process.copy(speed = mid, speedEndOrNull = clip.process.speedEnd))
        } else {
            left to right
        }
        return fixedLeft to fixedRight
    }

    fun split(p: EditProject, clipId: String, at: Long): EditProject {
        val track = p.trackOf(clipId) ?: return p
        val clip = track.clips.first { it.id == clipId }
        val (l, r) = splitClip(clip, at) ?: return p
        return updateTrack(p, track.id) { t -> t.copy(clips = (t.clips.filterNot { it.id == clipId } + l + r).sortedBy { it.position }) }
    }

    /** Splits every clip under [at] on the given tracks (all tracks when [trackIds] is null). */
    fun splitAll(p: EditProject, at: Long, trackIds: Set<String>? = null): EditProject {
        var result = p
        for (t in p.tracks) {
            if (trackIds != null && t.id !in trackIds) continue
            for (c in t.clips) if (c.contains(at)) result = split(result, c.id, at)
        }
        return result
    }

    /** Removes [start, end) from the given tracks. With [ripple] later audio moves left to close the gap. */
    fun deleteRange(p: EditProject, start: Long, end: Long, trackIds: Set<String>?, ripple: Boolean): EditProject {
        if (end <= start) return p
        var result = splitAll(splitAll(p, start, trackIds), end, trackIds)
        val len = end - start
        result = result.copy(tracks = result.tracks.map { t ->
            if (trackIds != null && t.id !in trackIds) return@map t
            t.copy(clips = t.clips.filterNot { it.position >= start && it.end <= end }.map { c ->
                if (ripple && c.position >= end) c.copy(position = c.position - len) else c
            })
        })
        if (ripple && trackIds == null) {
            result = result.copy(labels = result.labels.mapNotNull { l ->
                when {
                    l.start >= end -> l.copy(start = l.start - len, end = l.end - len)
                    l.start >= start -> null
                    else -> l
                }
            })
        }
        return result
    }

    /** Keeps only [start, end) and moves it to the timeline start (Audacity "Trim audio"). */
    fun keepRange(p: EditProject, start: Long, end: Long, trackIds: Set<String>?): EditProject {
        var result = deleteRange(p, end, Long.MAX_VALUE / 4, trackIds, ripple = false)
        result = deleteRange(result, 0, start, trackIds, ripple = true)
        return result
    }

    /** Inserts [length] samples of silence at [at]: everything after moves right. */
    fun insertSilence(p: EditProject, at: Long, length: Long, trackIds: Set<String>?): EditProject {
        if (length <= 0) return p
        val split = splitAll(p, at, trackIds)
        return split.copy(
            tracks = split.tracks.map { t ->
                if (trackIds != null && t.id !in trackIds) t
                else t.copy(clips = t.clips.map { c -> if (c.position >= at) c.copy(position = c.position + length) else c })
            },
            labels = if (trackIds == null) split.labels.map { if (it.start >= at) it.copy(start = it.start + length, end = it.end + length) else it } else split.labels,
        )
    }

    fun moveClip(p: EditProject, clipId: String, newPosition: Long, newTrackId: String? = null): EditProject {
        val track = p.trackOf(clipId) ?: return p
        val clip = track.clips.first { it.id == clipId }.copy(position = max(0, newPosition))
        val target = newTrackId ?: track.id
        val removed = updateTrack(p, track.id) { t -> t.copy(clips = t.clips.filterNot { it.id == clipId }) }
        return addClip(removed, target, clip)
    }

    /** Moves the clip's left edge to timeline time [newStart] (trims or un-trims the beginning). */
    fun trimStart(p: EditProject, clipId: String, newStart: Long, sourceFrames: Long): EditProject = updateClip(p, clipId) { c ->
        val minLen = 480L
        val deltaTimeline = clampRange(newStart, c.position - timelineFor(c, c.sourceStart), c.end - minLen) - c.position
        val deltaSrc = srcFor(c, deltaTimeline)
        if (c.process.reverse) {
            val newLen = clampRange(c.sourceLength - deltaSrc, 1, sourceFrames - c.sourceStart)
            c.copy(position = c.position + deltaTimeline, sourceLength = newLen, fadeIn = min(c.fadeIn, newLen))
        } else {
            val newSrcStart = clampRange(c.sourceStart + deltaSrc, 0, c.sourceStart + c.sourceLength - 1)
            val newLen = c.sourceLength - (newSrcStart - c.sourceStart)
            c.copy(position = c.position + deltaTimeline, sourceStart = newSrcStart, sourceLength = newLen,
                envelope = c.envelope.map { it.copy(offset = it.offset - deltaTimeline) }.filter { it.offset >= 0 })
        }
    }

    /** Moves the clip's right edge to timeline time [newEnd]. */
    fun trimEnd(p: EditProject, clipId: String, newEnd: Long, sourceFrames: Long): EditProject = updateClip(p, clipId) { c ->
        val minLen = 480L
        val wantedLen = max(minLen, newEnd - c.position)
        val srcLen = srcFor(c, wantedLen)
        val maxSrc = if (c.process.reverse) c.sourceStart + c.sourceLength else sourceFrames - c.sourceStart
        val newSrcLen = clampRange(srcLen, 1, maxSrc)
        if (c.process.reverse) {
            val newStart = c.sourceStart + c.sourceLength - newSrcLen
            c.copy(sourceStart = max(0, newStart), sourceLength = newSrcLen)
        } else {
            c.copy(sourceLength = newSrcLen)
        }
    }

    private fun srcFor(c: EditClip, timeline: Long): Long =
        if (c.process.needsRender) (timeline.toDouble() * c.sourceLength / c.length.coerceAtLeast(1)).roundToLong() else timeline

    private fun timelineFor(c: EditClip, src: Long): Long =
        if (c.process.needsRender) (src.toDouble() * c.length / c.sourceLength.coerceAtLeast(1)).roundToLong() else src

    /** Copies of [clipIds] with positions relative to the earliest one (the clipboard). */
    fun copyClips(p: EditProject, clipIds: Set<String>): List<Pair<Int, EditClip>> {
        val items = p.tracks.flatMapIndexed { ti, t -> t.clips.filter { it.id in clipIds }.map { ti to it } }
        val first = items.minOfOrNull { it.second.position } ?: return emptyList()
        return items.map { (ti, c) -> ti to c.copy(position = c.position - first) }
    }

    /** Pastes the clipboard at [at]; the first copied track goes to [trackIndex], others keep their spacing. */
    fun paste(p: EditProject, clipboard: List<Pair<Int, EditClip>>, at: Long, trackIndex: Int, newTrackName: (Int) -> String): EditProject {
        if (clipboard.isEmpty()) return p
        var result = p
        val base = clipboard.minOf { it.first }
        for ((ti, c) in clipboard) {
            val target = trackIndex + (ti - base)
            while (result.tracks.size <= target) result = addTrack(result, newTrackName(result.tracks.size + 1)).first
            result = addClip(result, result.tracks[target].id, c.copy(id = newId(), position = at + c.position))
        }
        return result
    }

    fun duplicateClip(p: EditProject, clipId: String): EditProject {
        val track = p.trackOf(clipId) ?: return p
        val c = track.clips.first { it.id == clipId }
        return addClip(p, track.id, c.copy(id = newId(), position = c.end))
    }

    /** Joins clips that continue each other in the same source with no change in between. Null if they cannot. */
    fun join(p: EditProject, clipIds: List<String>): EditProject? {
        val track = p.trackOf(clipIds.firstOrNull() ?: return null) ?: return null
        val clips = track.clips.filter { it.id in clipIds }.sortedBy { it.position }
        if (clips.size < 2 || clips.size != clipIds.size) return null
        for (i in 1 until clips.size) {
            val a = clips[i - 1]; val b = clips[i]
            if (a.sourceId != b.sourceId || a.process.needsRender || b.process.needsRender) return null
            if (b.sourceStart != a.sourceStart + a.sourceLength || b.position != a.end) return null
            if (a.gainDb != b.gainDb) return null
        }
        val first = clips.first(); val last = clips.last()
        val joined = first.copy(
            sourceLength = last.sourceStart + last.sourceLength - first.sourceStart,
            fadeOut = last.fadeOut,
            envelope = clips.flatMap { c -> c.envelope.map { it.copy(offset = it.offset + c.position - first.position) } },
        )
        return updateTrack(p, track.id) { t -> t.copy(clips = (t.clips.filterNot { it.id in clipIds } + joined).sortedBy { it.position }) }
    }

    /**
     * Cross-fade: [rightId] moves left over the end of the clip before it by [length] samples (later clips
     * on the track follow), and both get matching fades.
     */
    fun crossfade(p: EditProject, rightId: String, length: Long): EditProject {
        val track = p.trackOf(rightId) ?: return p
        val right = track.clips.first { it.id == rightId }
        val left = track.clips.filter { it.end <= right.position + 1 && it.id != rightId }.maxByOrNull { it.end } ?: return p
        val len = min(length, min(left.length, right.length) / 2)
        if (len <= 0) return p
        val shift = right.position - (left.end - len)
        return updateTrack(p, track.id) { t ->
            t.copy(clips = t.clips.map { c ->
                when {
                    c.id == left.id -> c.copy(fadeOut = len)
                    c.id == right.id -> c.copy(position = c.position - shift, fadeIn = len)
                    c.position >= right.position -> c.copy(position = c.position - shift)
                    else -> c
                }
            })
        }
    }

    // ---------- alignment (Audacity "Align Tracks")

    enum class Align { START_TO_ZERO, START_TO_PLAYHEAD, END_TO_PLAYHEAD, TOGETHER }

    fun align(p: EditProject, trackIds: Set<String>, mode: Align, playhead: Long): EditProject {
        val selected = p.tracks.filter { it.id in trackIds && it.clips.isNotEmpty() }
        if (selected.isEmpty()) return p
        val firstStart = selected.minOf { t -> t.clips.minOf { it.position } }
        return p.copy(tracks = p.tracks.map { t ->
            if (t !in selected) return@map t
            val start = t.clips.minOf { it.position }
            val shift = when (mode) {
                Align.START_TO_ZERO -> -start
                Align.START_TO_PLAYHEAD -> playhead - start
                Align.END_TO_PLAYHEAD -> playhead - t.end
                Align.TOGETHER -> firstStart - start
            }
            val minPos = t.clips.minOf { it.position }
            val safe = max(shift, -minPos)
            t.copy(clips = t.clips.map { it.copy(position = it.position + safe) })
        })
    }

    // ---------- stereo

    /** Splits a stereo track into a left and a right track (panned hard left / right). */
    fun splitStereo(p: EditProject, trackId: String, leftName: String, rightName: String): EditProject {
        val t = p.track(trackId) ?: return p
        val left = t.copy(name = leftName, pan = -1.0, clips = t.clips.map { it.copy(process = it.process.copy(channelOp = ChannelOp.LEFT_ONLY)) })
        val right = t.copy(id = newId(), name = rightName, pan = 1.0, solo = false,
            clips = t.clips.map { it.copy(id = newId(), process = it.process.copy(channelOp = ChannelOp.RIGHT_ONLY)) })
        val i = p.tracks.indexOf(t)
        return p.copy(tracks = p.tracks.toMutableList().apply { set(i, left); add(i + 1, right) })
    }

    fun setChannelOp(p: EditProject, trackId: String, op: ChannelOp) = updateTrack(p, trackId) { t ->
        t.copy(clips = t.clips.map { it.copy(process = it.process.copy(channelOp = op)) })
    }

    // ---------- silence

    /**
     * Shortens every silence in [silences] (timeline regions) to [keep] samples, closing the gaps on the
     * given tracks (Truncate Silence). Works from the end so earlier positions stay valid.
     */
    fun truncateSilences(p: EditProject, silences: List<Region>, keep: Long, trackIds: Set<String>?): EditProject {
        var result = p
        for (r in silences.sortedByDescending { it.start }) {
            if (r.length <= keep) continue
            val cutStart = r.start + keep / 2
            val cutEnd = r.end - (keep - keep / 2)
            result = deleteRange(result, cutStart, cutEnd, trackIds, ripple = true)
        }
        return result
    }

    /** Splits a clip at every silence and removes the silent parts (Split at Silence). */
    fun splitAtSilences(p: EditProject, clipId: String, silences: List<Region>, removeSilence: Boolean): EditProject {
        val track = p.trackOf(clipId) ?: return p
        var result = p
        for (r in silences.sortedByDescending { it.start }) {
            if (removeSilence) result = deleteRange(result, r.start, r.end, setOf(track.id), ripple = false)
            else result = splitAll(result, (r.start + r.end) / 2, setOf(track.id))
        }
        return result
    }

    // ---------- labels

    fun addLabel(p: EditProject, start: Long, end: Long, text: String) =
        p.copy(labels = (p.labels + EditLabel(newId(), start, max(start, end), text)).sortedBy { it.start })

    fun addLabels(p: EditProject, regions: List<Region>, text: (Int) -> String) =
        p.copy(labels = (p.labels + regions.mapIndexed { i, r -> EditLabel(newId(), r.start, r.end, text(i + 1)) }).sortedBy { it.start })

    fun updateLabel(p: EditProject, id: String, change: (EditLabel) -> EditLabel) =
        p.copy(labels = p.labels.map { if (it.id == id) change(it) else it }.sortedBy { it.start })

    fun removeLabel(p: EditProject, id: String) = p.copy(labels = p.labels.filterNot { it.id == id })

    // ---------- snapping

    /** Edges a dragged clip snaps to: zero, the playhead, other clips' edges, labels. */
    fun snapPoints(p: EditProject, excludeClipId: String?, playhead: Long): List<Long> = buildList {
        add(0L); add(playhead)
        for (t in p.tracks) for (c in t.clips) if (c.id != excludeClipId) { add(c.position); add(c.end) }
        for (l in p.labels) { add(l.start); add(l.end) }
    }

    fun snap(value: Long, points: List<Long>, tolerance: Long): Long {
        var best = value
        var bestDist = tolerance + 1
        for (pt in points) {
            val d = kotlin.math.abs(pt - value)
            if (d < bestDist) { bestDist = d; best = pt }
        }
        return best
    }
}

/** Undo / redo with a named history (shown in the History sheet). */
class EditHistory(initial: EditProject, private val limit: Int = 100) {
    data class Entry(val action: String, val project: EditProject)

    private val past = ArrayDeque<Entry>()
    private val future = ArrayDeque<Entry>()
    var present: Entry = Entry("open", initial)
        private set

    val current: EditProject get() = present.project
    val canUndo: Boolean get() = past.isNotEmpty()
    val canRedo: Boolean get() = future.isNotEmpty()

    /** Oldest first, the current state last. */
    val entries: List<Entry> get() = past.toList() + present

    fun push(action: String, project: EditProject) {
        if (project == present.project) return
        past.addLast(present)
        while (past.size > limit) past.removeFirst()
        present = Entry(action, project)
        future.clear()
    }

    /** Replaces the present state without a new history step (e.g. a measured value, or dragging). */
    fun replace(project: EditProject) {
        present = present.copy(project = project)
    }

    fun undo(): EditProject? {
        val prev = past.removeLastOrNull() ?: return null
        future.addFirst(present)
        present = prev
        return present.project
    }

    fun redo(): EditProject? {
        val next = future.removeFirstOrNull() ?: return null
        past.addLast(present)
        present = next
        return present.project
    }

    /** Jumps to entry [index] of [entries]. */
    fun jumpTo(index: Int): EditProject? {
        val all = entries
        if (index !in all.indices || index == all.size - 1) return null
        repeat(all.size - 1 - index) { undo() }
        return present.project
    }
}
