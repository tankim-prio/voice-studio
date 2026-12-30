package io.github.tankimprio.audioproduction.ui.screens.edit

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tankimprio.audioproduction.audio.EditImporter
import io.github.tankimprio.audioproduction.audio.LiveEditSource
import io.github.tankimprio.audioproduction.audio.StartResult
import io.github.tankimprio.audioproduction.audio.Waveforms
import io.github.tankimprio.audioproduction.data.AppContainer
import io.github.tankimprio.audioproduction.domain.audio.SampleFormat
import io.github.tankimprio.audioproduction.domain.audio.WavFileWriter
import io.github.tankimprio.audioproduction.domain.dsp.ChannelOp
import io.github.tankimprio.audioproduction.domain.dsp.EffectSpec
import io.github.tankimprio.audioproduction.domain.dsp.EffectType
import io.github.tankimprio.audioproduction.domain.dsp.Eq
import io.github.tankimprio.audioproduction.domain.dsp.NoiseReduction
import io.github.tankimprio.audioproduction.domain.dsp.Region
import io.github.tankimprio.audioproduction.domain.dsp.Spectrogram
import io.github.tankimprio.audioproduction.domain.dsp.Spectrum
import io.github.tankimprio.audioproduction.domain.dsp.bandKey
import io.github.tankimprio.audioproduction.domain.edit.EditClip
import io.github.tankimprio.audioproduction.domain.edit.EditHistory
import io.github.tankimprio.audioproduction.domain.edit.EditJobs
import io.github.tankimprio.audioproduction.domain.edit.EditOps
import io.github.tankimprio.audioproduction.domain.edit.EditProject
import io.github.tankimprio.audioproduction.domain.edit.EditSource
import io.github.tankimprio.audioproduction.domain.edit.EditTrack
import io.github.tankimprio.audioproduction.domain.edit.PlanarWavReader
import io.github.tankimprio.audioproduction.domain.edit.RandomAudio
import io.github.tankimprio.audioproduction.ui.components.StatusKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min

/** Tools: each opens one panel under the timeline. */
enum class Tool {
    EDIT, VOLUME, SPEED, CLEAN, EQ, DYNAMICS, EFFECTS, VOICE, CHAIN, SPECTRAL, STEREO,
    ADD, RECORD, GENERATE, TRACKS, MIXER, LABELS, SILENCE, ANALYZE, HISTORY, EXPORT, TIME,
}

/** Where an effect list lives. Clip effects are rendered; track and master effects run live. */
enum class FxTarget { CLIP, TRACK, MASTER }

/** History step names (shown in the History panel). */
enum class EditAction {
    OPEN, IMPORT, RECORD, GENERATE, SPLIT, DELETE, CUT, PASTE, DUPLICATE, MOVE, TRIM, JOIN, CROSSFADE, SILENCE, INSERT_SILENCE,
    KEEP, VOLUME, FADE, ENVELOPE, PAN, SPEED, PITCH, REVERSE, REPEAT, STEREO, EFFECTS, VOICE, SPECTRAL, TRACK, MIXER, MASTER,
    LABELS, ALIGN, TRUNCATE, RENDER, RENAME,
}

/** What the yellow / green / red status line says. */
enum class WorkKind { PROCESSING, IMPORTING, RECORDING, ANALYZING, MEASURING, SAVED, IMPORT_FAILED, NO_AUDIO, TOO_LONG, NO_SPACE, MIC_FAILED, NO_PERMISSION, MISSING_SOURCE, NOTHING_SELECTED, DONE }

data class Work(val kind: WorkKind, val status: StatusKind, val progress: Float? = null)

data class EditorUi(
    val loading: Boolean = true,
    val missing: Boolean = false,
    /** What is shown and played (the open panel's draft, or the saved edit). */
    val project: EditProject? = null,
    val selectedClipIds: Set<String> = emptySet(),
    /** Hold a clip to start: then each tap adds or removes a clip (owner's request, for Join). */
    val multiSelect: Boolean = false,
    val selectedTrackId: String? = null,
    val range: LongRange? = null,
    val playhead: Long = 0,
    val playing: Boolean = false,
    /** Timeline zoom: frames per dp. */
    val framesPerDp: Float = 480f,
    val tool: Tool? = null,
    val fxTarget: FxTarget = FxTarget.CLIP,
    val hasDraft: Boolean = false,
    /** A/B: true while the original (before the panel's changes) is being heard. */
    val hearingOriginal: Boolean = false,
    val ripple: Boolean = true,
    val snap: Boolean = true,
    val loop: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val history: List<EditAction> = emptyList(),
    val historyIndex: Int = 0,
    val work: Work? = null,
    val clipboard: Int = 0,
    val recording: Boolean = false,
    val overdub: Boolean = false,
    val peaks: Map<String, FloatArray> = emptyMap(),
    val report: EditJobs.Report? = null,
    val silences: List<Region> = emptyList(),
    val spectrogram: SpectrogramImage? = null,
    val meter: FloatArray = floatArrayOf(0f, 0f),
)

class SpectrogramImage(val clipId: String, val start: Long, val length: Long, val columns: Int, val rows: Int, val values: FloatArray)

class EditorViewModel(private val container: AppContainer, private val editId: String) : ViewModel() {
    private val store = container.edits
    private val audio = container.editAudio
    private val player = container.player
    private val _ui = MutableStateFlow(EditorUi())
    val ui: StateFlow<EditorUi> = _ui.asStateFlow()

    private var history: EditHistory? = null
    private var draft: EditProject? = null
    private var clipboard: List<Pair<Int, EditClip>> = emptyList()
    private var source: LiveEditSource? = null
    private var renderJob: Job? = null
    private var saveJob: Job? = null
    private var workJob: Job? = null
    private var recordStart = 0L
    private var recordFile: File? = null
    private var recordSourceId: String? = null
    private var recordTrackId: String? = null
    private var recordRange: LongRange? = null
    private val key = "edit:$editId"

    val saved: EditProject? get() = history?.current
    private val shown: EditProject? get() = draft ?: history?.current

    init {
        viewModelScope.launch {
            val p = store.load(editId)
            if (p == null) {
                _ui.update { it.copy(loading = false, missing = true) }
                return@launch
            }
            history = EditHistory(p)
            _ui.update { it.copy(loading = false, project = p, selectedTrackId = p.tracks.firstOrNull()?.id) }
            publishHistory()
            refreshPeaks(p)
            scheduleRender()
        }
        viewModelScope.launch {
            player.state.collect { st ->
                if (st.key == key) {
                    val r = _ui.value.range
                    if (st.playing && _ui.value.loop && r != null && st.positionSamples >= r.last) player.seek(r.first)
                    _ui.update { it.copy(playhead = st.positionSamples, playing = st.playing, meter = source?.lastPeak ?: it.meter) }
                } else if (_ui.value.playing) {
                    _ui.update { it.copy(playing = false) }
                }
            }
        }
    }

    // ---------------------------------------------------------------- history and saving

    private fun publishHistory() {
        val h = history ?: return
        _ui.update {
            it.copy(
                project = shown, canUndo = h.canUndo, canRedo = h.canRedo,
                history = h.entries.map { e -> runCatching { EditAction.valueOf(e.action) }.getOrDefault(EditAction.OPEN) },
                historyIndex = h.entries.size - 1, hasDraft = draft != null,
            )
        }
    }

    /** Saves [p] as a new undo step, plays it and renders what it needs. */
    fun commit(action: EditAction, p: EditProject) {
        val h = history ?: return
        val stamped = p.copy(updatedAt = System.currentTimeMillis())
        h.push(action.name, stamped)
        draft = null
        afterChange()
    }

    private fun afterChange() {
        val h = history ?: return
        val p = h.current
        // Drop selections that no longer exist.
        _ui.update { st ->
            st.copy(
                selectedClipIds = st.selectedClipIds.filter { id -> p.clip(id) != null }.toSet(),
                selectedTrackId = st.selectedTrackId?.takeIf { p.track(it) != null } ?: p.tracks.firstOrNull()?.id,
                hearingOriginal = false,
            )
        }
        publishHistory()
        updatePlayback()
        scheduleRender()
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(400)
            store.save(p)
        }
    }

    fun undo() { if (draft == null) history?.undo()?.let { afterChange() } }
    fun redo() { if (draft == null) history?.redo()?.let { afterChange() } }
    fun jumpTo(index: Int) { history?.jumpTo(index)?.let { afterChange() } }

    fun rename(name: String) {
        val p = saved ?: return
        if (name.isBlank()) return
        commit(EditAction.RENAME, p.copy(name = name.trim()))
    }

    // ---------------------------------------------------------------- drafts (open panels)

    fun openTool(tool: Tool?, forceTarget: FxTarget? = null) {
        if (draft != null) cancelDraft()
        val st = _ui.value
        val target = forceTarget ?: when (tool) {
            Tool.CLEAN, Tool.EQ, Tool.DYNAMICS, Tool.EFFECTS, Tool.CHAIN ->
                if (st.selectedClipIds.isNotEmpty()) FxTarget.CLIP else if (st.selectedTrackId != null) FxTarget.TRACK else FxTarget.MASTER
            Tool.VOICE, Tool.SPECTRAL -> FxTarget.CLIP
            Tool.MIXER -> FxTarget.MASTER
            else -> st.fxTarget
        }
        _ui.update { it.copy(tool = tool, fxTarget = target, report = if (tool == Tool.ANALYZE) it.report else null) }
        if (tool == Tool.SPECTRAL) computeSpectrogram()
    }

    fun setFxTarget(t: FxTarget) {
        if (draft != null) cancelDraft()
        _ui.update { it.copy(fxTarget = t) }
    }

    /** Changes the open panel's draft: heard straight away, saved only with [applyDraft]. */
    fun updateDraft(change: (EditProject) -> EditProject) {
        val base = draft ?: history?.current ?: return
        draft = change(base)
        _ui.update { it.copy(project = draft, hasDraft = true, hearingOriginal = false) }
        updatePlayback()
        scheduleRender()
    }

    fun applyDraft(action: EditAction) {
        val d = draft ?: return
        commit(action, d)
    }

    fun cancelDraft() {
        if (draft == null) return
        draft = null
        _ui.update { it.copy(project = history?.current, hasDraft = false, hearingOriginal = false) }
        updatePlayback()
    }

    /** A/B: hear the original or the panel's version. */
    fun hearOriginal(original: Boolean) {
        _ui.update { it.copy(hearingOriginal = original) }
        updatePlayback()
    }

    fun closeTool() {
        cancelDraft()
        _ui.update { it.copy(tool = null, spectrogram = null) }
    }

    // ---------------------------------------------------------------- playback

    private fun playProject(): EditProject? = if (_ui.value.hearingOriginal) history?.current else shown

    private fun updatePlayback() {
        val p = playProject() ?: return
        val src = source ?: return
        if (player.state.value.key != key) return
        viewModelScope.launch(Dispatchers.Default) {
            src.update(p)
            player.refreshTotal(key)
        }
    }

    fun togglePlay() {
        val p = playProject() ?: return
        val st = player.state.value
        if (st.key == key && source != null) {
            if (st.playing) {
                player.pause()
            } else {
                // The playhead may have moved while paused (scrubbing only moves the view).
                if (st.positionSamples != _ui.value.playhead) player.seek(_ui.value.playhead)
                player.resume()
            }
            return
        }
        viewModelScope.launch {
            val fresh = withContext(Dispatchers.Default) { LiveEditSource(audio, p) }
            source = fresh
            val start = _ui.value.range?.takeIf { _ui.value.loop }?.first ?: _ui.value.playhead
            player.play(key, fresh, if (start >= p.duration) 0 else start)
        }
    }

    fun stop() {
        if (player.state.value.key == key) player.pause()
    }

    fun seek(frame: Long) {
        val p = shown ?: return
        val f = frame.coerceIn(0, max(0, p.duration))
        _ui.update { it.copy(playhead = f) }
        // While paused only the view moves; playback starts from here when Play is pressed.
        if (player.state.value.key == key && player.state.value.playing) player.seek(f)
    }

    fun skipToStart() = seek(0)
    fun skipToEnd() = seek(shown?.duration ?: 0)
    fun nudge(frames: Long) = seek(_ui.value.playhead + frames)

    fun setZoom(framesPerDp: Float) {
        _ui.update { it.copy(framesPerDp = framesPerDp.coerceIn(MIN_ZOOM, MAX_ZOOM)) }
    }

    fun toggleLoop() = _ui.update { it.copy(loop = !it.loop) }
    fun toggleRipple() = _ui.update { it.copy(ripple = !it.ripple) }
    fun toggleSnap() = _ui.update { it.copy(snap = !it.snap) }

    // ---------------------------------------------------------------- selection

    fun selectClip(id: String?, add: Boolean = false) {
        val p = shown ?: return
        _ui.update { st ->
            val ids = when {
                id == null -> emptySet()
                add -> if (id in st.selectedClipIds) st.selectedClipIds - id else st.selectedClipIds + id
                else -> setOf(id)
            }
            st.copy(selectedClipIds = ids, multiSelect = st.multiSelect && ids.isNotEmpty(), selectedTrackId = id?.let { p.trackOf(it)?.id } ?: st.selectedTrackId)
        }
        if (_ui.value.tool == Tool.SPECTRAL) computeSpectrogram()
    }

    fun selectTrack(id: String) = _ui.update { it.copy(selectedTrackId = id) }

    /** A held clip: selection mode starts with it (taps then add more clips). */
    fun startMultiSelect(id: String) {
        val p = shown ?: return
        _ui.update { it.copy(multiSelect = true, selectedClipIds = it.selectedClipIds + id, selectedTrackId = p.trackOf(id)?.id ?: it.selectedTrackId) }
    }

    fun setRange(range: LongRange?) {
        _ui.update { it.copy(range = range?.takeIf { r -> r.last > r.first }) }
    }

    fun markIn() {
        val r = _ui.value.range
        val ph = _ui.value.playhead
        setRange(ph..max(ph + 1, r?.last ?: (shown?.duration ?: ph)))
    }

    fun markOut() {
        val r = _ui.value.range
        val ph = _ui.value.playhead
        setRange(min(r?.first ?: 0, ph - 1).coerceAtLeast(0)..ph)
    }

    fun selectAll() {
        val p = shown ?: return
        _ui.update { it.copy(selectedClipIds = p.tracks.flatMap { t -> t.clips.map { c -> c.id } }.toSet()) }
    }

    private fun selectedClip(): EditClip? = _ui.value.selectedClipIds.firstOrNull()?.let { shown?.clip(it) }

    private fun targetTracks(): Set<String>? =
        _ui.value.selectedClipIds.mapNotNull { shown?.trackOf(it)?.id }.toSet().ifEmpty { null }

    // ---------------------------------------------------------------- editing (each one is an undo step)

    fun splitAtPlayhead() {
        val p = saved ?: return
        val at = _ui.value.playhead
        val sel = _ui.value.selectedClipIds
        val out = if (sel.isNotEmpty()) sel.fold(p) { acc, id -> EditOps.split(acc, id, at) } else EditOps.splitAll(p, at)
        if (out != p) commit(EditAction.SPLIT, out) else notify(WorkKind.NOTHING_SELECTED, StatusKind.PROBLEM)
    }

    fun deleteSelection() {
        val p = saved ?: return
        val r = _ui.value.range
        val out = if (r != null) {
            EditOps.deleteRange(p, r.first, r.last, targetTracks(), _ui.value.ripple)
        } else {
            _ui.value.selectedClipIds.fold(p) { acc, id -> EditOps.removeClip(acc, id, _ui.value.ripple) }
        }
        if (out == p) { notify(WorkKind.NOTHING_SELECTED, StatusKind.PROBLEM); return }
        if (r != null) _ui.update { it.copy(range = null) }
        commit(EditAction.DELETE, out)
    }

    fun keepSelection() {
        val p = saved ?: return
        val r = _ui.value.range ?: selectedClip()?.let { it.position..it.end } ?: return
        commit(EditAction.KEEP, EditOps.keepRange(p, r.first, r.last, null))
        _ui.update { it.copy(range = null, playhead = 0) }
    }

    fun silenceSelection() {
        val p = saved ?: return
        val r = _ui.value.range ?: return notify(WorkKind.NOTHING_SELECTED, StatusKind.PROBLEM)
        commit(EditAction.SILENCE, EditOps.deleteRange(p, r.first, r.last, targetTracks(), ripple = false))
    }

    fun insertSilence(frames: Long) {
        val p = saved ?: return
        commit(EditAction.INSERT_SILENCE, EditOps.insertSilence(p, _ui.value.playhead, frames, targetTracks()))
    }

    fun copySelection(cut: Boolean) {
        val p = saved ?: return
        val r = _ui.value.range
        val ids = if (r != null) {
            // Copy exactly the selected time: split at both edges, then take the clips inside.
            var q = EditOps.splitAll(EditOps.splitAll(p, r.first, targetTracks()), r.last, targetTracks())
            val inside = q.tracks.flatMap { t -> t.clips.filter { it.position >= r.first && it.end <= r.last && (targetTracks()?.contains(t.id) ?: true) } }
            clipboard = EditOps.copyClips(q, inside.map { it.id }.toSet()).map { (i, c) -> i to c.copy(position = c.position - r.first) }
            if (cut) { q = EditOps.deleteRange(p, r.first, r.last, targetTracks(), _ui.value.ripple); commit(EditAction.CUT, q) }
            _ui.update { it.copy(clipboard = clipboard.size) }
            return
        } else _ui.value.selectedClipIds
        if (ids.isEmpty()) return notify(WorkKind.NOTHING_SELECTED, StatusKind.PROBLEM)
        val copied = EditOps.copyClips(p, ids)
        val first = copied.minOfOrNull { it.second.position } ?: 0
        clipboard = copied.map { (i, c) -> i to c.copy(position = c.position - first) }
        _ui.update { it.copy(clipboard = clipboard.size) }
        if (cut) commit(EditAction.CUT, ids.fold(p) { acc, id -> EditOps.removeClip(acc, id, _ui.value.ripple) })
    }

    fun paste() {
        val p = saved ?: return
        if (clipboard.isEmpty()) return
        val trackIndex = p.tracks.indexOfFirst { it.id == _ui.value.selectedTrackId }.coerceAtLeast(0)
        val base = clipboard.minOf { it.first }
        val shifted = clipboard.map { (i, c) -> (i - base) to c }
        commit(EditAction.PASTE, EditOps.paste(p, shifted, _ui.value.playhead, trackIndex) { "" })
    }

    fun duplicateClip() {
        val p = saved ?: return
        val id = _ui.value.selectedClipIds.firstOrNull() ?: return notify(WorkKind.NOTHING_SELECTED, StatusKind.PROBLEM)
        commit(EditAction.DUPLICATE, EditOps.duplicateClip(p, id))
    }

    fun joinSelected() {
        val p = saved ?: return
        val ids = _ui.value.selectedClipIds.toList()
        // Pieces of one recording that touch: joined without new audio.
        EditOps.join(p, ids)?.let { commit(EditAction.JOIN, it); return }
        // Otherwise (owner's request) the selected clips of one track are mixed into one new clip in time
        // order; gaps between them stay silent. The track's own volume, pan and effects still apply after.
        val track = ids.firstOrNull()?.let { p.trackOf(it) }
        val clips = track?.clips?.filter { it.id in ids }?.sortedBy { it.position }.orEmpty()
        if (track == null || clips.size < 2 || clips.size != ids.size) return notify(WorkKind.NOTHING_SELECTED, StatusKind.PROBLEM)
        val start = clips.first().position
        val length = clips.maxOf { it.end } - start
        runWork(WorkKind.PROCESSING) { progress ->
            val alone = p.copy(
                tracks = listOf(track.copy(clips = clips, muted = false, solo = false, volumeDb = 0.0, pan = 0.0, effects = emptyList(), duck = false)),
            )
            if (!audio.renderMissing(alone) { progress(it * 0.5f) }) return@runWork WorkKind.MISSING_SOURCE
            val (id, file) = newSourceFile(p)
            withContext(Dispatchers.Default) {
                audio.mixer(alone, applyMaster = false).use { mix ->
                    WavFileWriter(file, p.sampleRate, 2, SampleFormat.FLOAT_32).use { out ->
                        mix.seek(start)
                        val buf = FloatArray(JOIN_BLOCK * 2)
                        var done = 0L
                        while (done < length) {
                            val n = mix.read(buf, min(JOIN_BLOCK.toLong(), length - done).toInt())
                            if (n <= 0) break
                            out.write(buf, n * 2)
                            done += n
                            progress(0.5f + 0.5f * done / length)
                        }
                    }
                }
            }
            val current = saved ?: return@runWork null
            val name = clips.first().name
            var out = current.copy(sources = current.sources + EditSource(id, file.name, 2, length, name))
            clips.forEach { out = EditOps.removeClip(out, it.id, ripple = false) }
            val joined = EditClip(EditOps.newId(), id, name, start, 0, length)
            commit(EditAction.JOIN, EditOps.addClip(out, track.id, joined))
            _ui.update { it.copy(selectedClipIds = setOf(joined.id), multiSelect = false) }
            refreshPeaks(saved!!)
            WorkKind.DONE
        }
    }

    fun crossfade(frames: Long) {
        val p = saved ?: return
        val id = _ui.value.selectedClipIds.firstOrNull() ?: return
        commit(EditAction.CROSSFADE, EditOps.crossfade(p, id, frames))
    }

    /** Moves a clip on the timeline (drag); snapping to clip edges, labels and the playhead. */
    fun moveClip(id: String, newPosition: Long, toTrackId: String?, finished: Boolean) {
        moveClipIn(history?.current ?: return, id, newPosition, toTrackId, finished)
    }

    /** Drops a clip on the empty lane below the last track: a new track is made for it (one undo step). */
    fun moveClipToNewTrack(id: String, newPosition: Long) {
        val (withTrack, trackId) = EditOps.addTrack(history?.current ?: return, "")
        moveClipIn(withTrack, id, newPosition, trackId, finished = true)
        _ui.update { it.copy(selectedTrackId = trackId) }
    }

    private fun moveClipIn(base: EditProject, id: String, newPosition: Long, toTrackId: String?, finished: Boolean) {
        val clip = base.clip(id) ?: return
        var pos = max(0, newPosition)
        if (_ui.value.snap) {
            val pts = EditOps.snapPoints(base, id, _ui.value.playhead)
            val tol = (_ui.value.framesPerDp * SNAP_DP).toLong()
            val snappedStart = EditOps.snap(pos, pts, tol)
            val snappedEnd = EditOps.snap(pos + clip.length, pts, tol) - clip.length
            pos = if (snappedStart != pos) snappedStart else if (snappedEnd != pos) snappedEnd else pos
        }
        val moved = EditOps.moveClip(base, id, pos, toTrackId)
        if (finished) {
            draft = null
            commit(EditAction.MOVE, moved)
        } else {
            draft = moved
            _ui.update { it.copy(project = moved) }
        }
    }

    /** Drags a clip edge: trims the start or the end (the source audio is never changed). */
    fun trimClip(id: String, edgeFrame: Long, start: Boolean, finished: Boolean) {
        val base = history?.current ?: return
        val clip = base.clip(id) ?: return
        val frames = base.source(clip.sourceId)?.frames ?: return
        var at = edgeFrame
        if (_ui.value.snap) at = EditOps.snap(at, EditOps.snapPoints(base, id, _ui.value.playhead), (_ui.value.framesPerDp * SNAP_DP).toLong())
        val out = if (start) EditOps.trimStart(base, id, at, frames) else EditOps.trimEnd(base, id, at, frames)
        if (finished) {
            draft = null
            commit(EditAction.TRIM, out)
        } else {
            draft = out
            _ui.update { it.copy(project = out) }
        }
    }

    fun nudgeClip(frames: Long) {
        val p = saved ?: return
        val id = _ui.value.selectedClipIds.firstOrNull() ?: return
        val c = p.clip(id) ?: return
        commit(EditAction.MOVE, EditOps.moveClip(p, id, max(0, c.position + frames)))
    }

    fun reverseClip() = processClips(EditAction.REVERSE) { it.copy(reverse = !it.reverse) }

    fun setChannelOp(op: ChannelOp) = processClips(EditAction.STEREO) { it.copy(channelOp = op) }

    private fun processClips(action: EditAction, change: (io.github.tankimprio.audioproduction.domain.edit.ClipProcess) -> io.github.tankimprio.audioproduction.domain.edit.ClipProcess) {
        val p = saved ?: return
        val ids = _ui.value.selectedClipIds
        if (ids.isEmpty()) return notify(WorkKind.NOTHING_SELECTED, StatusKind.PROBLEM)
        commit(action, ids.fold(p) { acc, id -> EditOps.updateClip(acc, id) { c -> c.copy(process = change(c.process)) } })
    }

    fun deleteClipsOnly() {
        val p = saved ?: return
        val ids = _ui.value.selectedClipIds
        if (ids.isEmpty()) return
        commit(EditAction.DELETE, ids.fold(p) { acc, id -> EditOps.removeClip(acc, id, _ui.value.ripple) })
    }

    // ---------------------------------------------------------------- tracks

    fun addTrack(name: String) {
        val p = saved ?: return
        val (out, id) = EditOps.addTrack(p, name)
        commit(EditAction.TRACK, out)
        _ui.update { it.copy(selectedTrackId = id) }
    }

    fun updateTrack(id: String, live: Boolean = false, change: (EditTrack) -> EditTrack) {
        if (live) updateDraft { EditOps.updateTrack(it, id, change) } else saved?.let { commit(EditAction.TRACK, EditOps.updateTrack(it, id, change)) }
    }

    fun removeTrack(id: String) { saved?.let { commit(EditAction.TRACK, EditOps.removeTrack(it, id)) } }
    fun moveTrack(id: String, delta: Int) { saved?.let { commit(EditAction.TRACK, EditOps.moveTrack(it, id, delta)) } }
    fun duplicateTrack(id: String, name: String) { saved?.let { commit(EditAction.TRACK, EditOps.duplicateTrack(it, id, name)) } }
    fun splitStereo(id: String, left: String, right: String) { saved?.let { commit(EditAction.STEREO, EditOps.splitStereo(it, id, left, right)) } }
    fun trackChannelOp(id: String, op: ChannelOp) { saved?.let { commit(EditAction.STEREO, EditOps.setChannelOp(it, id, op)) } }

    fun align(mode: EditOps.Align) {
        val p = saved ?: return
        val ids = _ui.value.selectedClipIds.mapNotNull { p.trackOf(it)?.id }.toSet().ifEmpty { p.tracks.map { it.id }.toSet() }
        commit(EditAction.ALIGN, EditOps.align(p, ids, mode, _ui.value.playhead))
    }

    /** Mix & render: the selected tracks (or all) become one new audio track; the originals are kept but muted. */
    fun mixAndRender(name: String) {
        val p = saved ?: return
        runWork(WorkKind.PROCESSING) { progress ->
            if (!audio.renderMissing(p) { progress(it * 0.3f) }) return@runWork WorkKind.MISSING_SOURCE
            val (id, file) = newSourceFile(p)
            val ok = withContext(Dispatchers.Default) {
                audio.mixer(p).use { mixer ->
                    val writer = WavFileWriter(file, p.sampleRate, 2, SampleFormat.FLOAT_32)
                    val inter = FloatArray(EditJobs.BLOCK * 2)
                    try {
                        EditJobs.drain(EditJobs.pull(mixer), p.duration, { buf, n ->
                            for (i in 0 until n) { inter[2 * i] = buf[0][i]; inter[2 * i + 1] = buf[1][i] }
                            writer.write(inter, n * 2)
                        }, { progress(0.3f + it * 0.7f) })
                    } finally { writer.close() }
                }
            }
            if (!ok) return@runWork null
            val src = EditSource(id, file.name, 2, p.duration, name)
            val muted = p.copy(sources = p.sources + src, tracks = p.tracks.map { it.copy(muted = true, solo = false) })
            val (withTrack, trackId) = EditOps.addTrack(muted, name)
            commit(EditAction.RENDER, EditOps.addClip(withTrack, trackId, EditClip(EditOps.newId(), id, name, 0, 0, p.duration)))
            refreshPeaks(saved!!)
            WorkKind.DONE
        }
    }

    // ---------------------------------------------------------------- labels and silence

    fun addLabelAtSelection(text: String) {
        val p = saved ?: return
        val r = _ui.value.range
        val start = r?.first ?: _ui.value.playhead
        val end = r?.last ?: _ui.value.playhead
        commit(EditAction.LABELS, EditOps.addLabel(p, start, end, text))
    }

    fun updateLabel(id: String, text: String) { saved?.let { commit(EditAction.LABELS, EditOps.updateLabel(it, id) { l -> l.copy(text = text) }) } }
    fun removeLabel(id: String) { saved?.let { commit(EditAction.LABELS, EditOps.removeLabel(it, id)) } }

    fun regularLabels(intervalFrames: Long, prefix: (Int) -> String) {
        val p = saved ?: return
        val r = _ui.value.range ?: 0L..p.duration
        val points = io.github.tankimprio.audioproduction.domain.dsp.Measure.regularLabels(r.first, r.last, intervalFrames)
        commit(EditAction.LABELS, EditOps.addLabels(p, points.map { Region(it, it) }, prefix))
    }

    /** Finds silences in the mix (or the selection); the results can become labels, cuts or splits. */
    fun findSilences(thresholdDb: Double, minSilenceMs: Long, minSoundMs: Long) {
        val p = saved ?: return
        runWork(WorkKind.ANALYZING) { progress ->
            val r = _ui.value.range ?: 0L..p.duration
            val finder = withContext(Dispatchers.Default) {
                partPull(p, r.first, r.last - r.first) { pull ->
                    EditJobs.findSilences(pull, p.sampleRate, thresholdDb, ms(minSilenceMs), ms(minSoundMs), r.last - r.first, progress)
                }
            } ?: return@runWork null
            val regions = finder.silences().map { Region(it.start + r.first, it.end + r.first) }
            _ui.update { it.copy(silences = regions) }
            WorkKind.DONE
        }
    }

    fun labelSounds(prefix: (Int) -> String) {
        val p = saved ?: return
        val s = _ui.value.silences
        val r = _ui.value.range ?: 0L..p.duration
        val sounds = ArrayList<Region>()
        var pos = r.first
        for (sil in s.sortedBy { it.start }) { if (sil.start > pos) sounds.add(Region(pos, sil.start)); pos = max(pos, sil.end) }
        if (pos < r.last) sounds.add(Region(pos, r.last))
        commit(EditAction.LABELS, EditOps.addLabels(p, sounds, prefix))
    }

    fun labelSilences(prefix: (Int) -> String) {
        val p = saved ?: return
        commit(EditAction.LABELS, EditOps.addLabels(p, _ui.value.silences, prefix))
    }

    fun truncateSilences(keepMs: Long) {
        val p = saved ?: return
        commit(EditAction.TRUNCATE, EditOps.truncateSilences(p, _ui.value.silences, ms(keepMs), null))
        _ui.update { it.copy(silences = emptyList()) }
    }

    fun splitAtSilences(remove: Boolean) {
        val p = saved ?: return
        val id = _ui.value.selectedClipIds.firstOrNull()
        val out = if (id != null) EditOps.splitAtSilences(p, id, _ui.value.silences, remove)
        else p.tracks.flatMap { it.clips }.fold(p) { acc, c -> EditOps.splitAtSilences(acc, c.id, _ui.value.silences, remove) }
        commit(EditAction.SPLIT, out)
        _ui.update { it.copy(silences = emptyList()) }
    }

    fun findBeats(thresholdPercent: Double, prefix: (Int) -> String) {
        val p = saved ?: return
        runWork(WorkKind.ANALYZING) { progress ->
            val r = _ui.value.range ?: 0L..p.duration
            val beats = withContext(Dispatchers.Default) {
                partPull(p, r.first, r.last - r.first) { EditJobs.findBeats(it, p.sampleRate, thresholdPercent, r.last - r.first, progress) }
            } ?: return@runWork null
            commit(EditAction.LABELS, EditOps.addLabels(saved!!, beats.map { Region(it + r.first, it + r.first) }, prefix))
            WorkKind.DONE
        }
    }

    // ---------------------------------------------------------------- analysis

    enum class AnalyzeScope { MIX, SELECTION, CLIP }

    fun analyze(scope: AnalyzeScope) {
        val p = saved ?: return
        runWork(WorkKind.ANALYZING) { progress ->
            if (!audio.renderMissing(p) { progress(it * 0.2f) }) return@runWork WorkKind.MISSING_SOURCE
            val report = withContext(Dispatchers.Default) {
                when (scope) {
                    AnalyzeScope.CLIP -> {
                        val c = selectedClip() ?: return@withContext null
                        clipAudio(p, c)?.use { a ->
                            val start = if (c.process.needsRender) 0 else c.sourceStart
                            EditJobs.analyze(EditJobs.pull(a, start, c.length), p.sampleRate, c.length, { progress(0.2f + it * 0.8f) })
                        }
                    }
                    else -> {
                        val r = if (scope == AnalyzeScope.SELECTION) _ui.value.range ?: 0L..p.duration else 0L..p.duration
                        partPull(p, r.first, r.last - r.first) { EditJobs.analyze(it, p.sampleRate, r.last - r.first, { f -> progress(0.2f + f * 0.8f) }) }
                    }
                }
            } ?: return@runWork WorkKind.NOTHING_SELECTED
            _ui.update { it.copy(report = report) }
            WorkKind.DONE
        }
    }

    /** Measures the mix and sets the master gain that reaches [target] LUFS (the limiter keeps peaks safe). */
    fun measureMasterLoudness(target: Double?) {
        val p = saved ?: return
        if (target == null) {
            commit(EditAction.MASTER, p.copy(master = p.master.copy(loudnessTarget = null, appliedGainDb = 0.0)))
            return
        }
        runWork(WorkKind.MEASURING) { progress ->
            if (!audio.renderMissing(p) { progress(it * 0.2f) }) return@runWork WorkKind.MISSING_SOURCE
            val probe = p.copy(master = p.master.copy(loudnessTarget = null, appliedGainDb = 0.0, limiter = false))
            val report = withContext(Dispatchers.Default) {
                audio.mixer(probe).use { m -> EditJobs.analyze(EditJobs.pull(m), p.sampleRate, p.duration, { progress(0.2f + it * 0.8f) }) }
            } ?: return@runWork null
            val gain = EditJobs.masterGainFor(target, report.loudness.integratedLufs)
            commit(EditAction.MASTER, saved!!.copy(master = saved!!.master.copy(loudnessTarget = target, appliedGainDb = gain)))
            WorkKind.DONE
        }
    }

    /** Sets the gain of Normalize / Loudness effects in the open draft from the clip or track they process. */
    fun measureForEffects() {
        val p = draft ?: saved ?: return
        runWork(WorkKind.MEASURING) { progress ->
            val report = withContext(Dispatchers.Default) {
                when (_ui.value.fxTarget) {
                    FxTarget.CLIP -> {
                        val c = selectedClip() ?: return@withContext null
                        val base = c.copy(process = c.process.copy(effects = emptyList()))
                        val src = audio.sourceFile(p, c.sourceId)?.let { PlanarWavReader.open(it) } ?: return@withContext null
                        src.use { r ->
                            val pull = io.github.tankimprio.audioproduction.domain.edit.ClipRenderer.pipeline(base, r, p.sampleRate, io.github.tankimprio.audioproduction.domain.edit.ClipRenderer.channelsFor(base, r.channels))
                            EditJobs.analyze(pull, p.sampleRate, base.length, progress)
                        }
                    }
                    FxTarget.TRACK -> {
                        val id = _ui.value.selectedTrackId ?: return@withContext null
                        val solo = p.copy(tracks = p.tracks.map { t -> if (t.id == id) t.copy(effects = emptyList(), muted = false, solo = false) else t.copy(muted = true) },
                            master = p.master.copy(effects = emptyList(), loudnessTarget = null, limiter = false))
                        audio.mixer(solo).use { m -> EditJobs.analyze(EditJobs.pull(m), p.sampleRate, p.duration, progress) }
                    }
                    FxTarget.MASTER -> {
                        val probe = p.copy(master = p.master.copy(effects = emptyList(), loudnessTarget = null, limiter = false))
                        audio.mixer(probe).use { m -> EditJobs.analyze(EditJobs.pull(m), p.sampleRate, p.duration, progress) }
                    }
                }
            } ?: return@runWork WorkKind.NOTHING_SELECTED
            updateEffects { list -> EditJobs.applyMeasuredGain(list, report.peakDb, report.loudness.integratedLufs) }
            WorkKind.DONE
        }
    }

    /** Learns the background noise from the selected time of the selected clip (Noise reduction "profile"). */
    fun captureNoiseProfile(effectId: String) {
        val p = shown ?: return
        val c = selectedClip() ?: return notify(WorkKind.NOTHING_SELECTED, StatusKind.PROBLEM)
        val r = _ui.value.range ?: return notify(WorkKind.NOTHING_SELECTED, StatusKind.PROBLEM)
        runWork(WorkKind.ANALYZING) { _ ->
            val profile = withContext(Dispatchers.IO) {
                val src = audio.sourceFile(p, c.sourceId)?.let { PlanarWavReader.open(it) } ?: return@withContext null
                src.use { a ->
                    val from = c.sourceStart + (max(r.first, c.position) - c.position)
                    val to = c.sourceStart + (min(r.last, c.end) - c.position)
                    if (to <= from) null else NoiseReduction.captureProfile(EditJobs.readMono(a, from, to - from))
                }
            } ?: return@runWork WorkKind.NOTHING_SELECTED
            updateEffects { list -> list.map { e -> if (e.id == effectId) e.copy(data = profile.map { it.toDouble() }) else e } }
            WorkKind.DONE
        }
    }

    /**
     * Match EQ: makes the selected clip sound like [referenceClipId] (graphic EQ bands set from the
     * difference of their average spectra).
     */
    fun matchEq(referenceClipId: String, effectId: String) {
        val p = shown ?: return
        val target = selectedClip() ?: return
        val ref = p.clip(referenceClipId) ?: return
        runWork(WorkKind.ANALYZING) { _ ->
            val gains = withContext(Dispatchers.IO) {
                fun spectrumOf(c: EditClip): FloatArray? {
                    val src = audio.sourceFile(p, c.sourceId)?.let { PlanarWavReader.open(it) } ?: return null
                    return src.use { a ->
                        val s = Spectrum(4096)
                        val mono = EditJobs.readMono(a, c.sourceStart, c.sourceLength, 48_000 * 60)
                        s.add(mono, mono.size)
                        s.average()
                    }
                }
                val rs = spectrumOf(ref) ?: return@withContext null
                val ts = spectrumOf(target) ?: return@withContext null
                Eq.match(rs, ts, p.sampleRate, 4096)
            } ?: return@runWork WorkKind.MISSING_SOURCE
            updateEffects { list ->
                list.map { e ->
                    if (e.id != effectId) e else Eq.GRAPHIC_BANDS.foldIndexed(e) { i, acc, hz -> acc.with(bandKey(hz), gains[i].coerceIn(-12.0, 12.0)) }
                }
            }
            WorkKind.DONE
        }
    }

    // ---------------------------------------------------------------- effects (clip, track or master)

    /** The effect list the panel edits right now. */
    fun currentEffects(p: EditProject? = shown): List<EffectSpec> {
        p ?: return emptyList()
        return when (_ui.value.fxTarget) {
            FxTarget.CLIP -> selectedClip()?.let { c -> p.clip(c.id)?.process?.effects }.orEmpty()
            FxTarget.TRACK -> _ui.value.selectedTrackId?.let { p.track(it)?.effects }.orEmpty()
            FxTarget.MASTER -> p.master.effects
        }
    }

    fun updateEffects(change: (List<EffectSpec>) -> List<EffectSpec>) {
        val target = _ui.value.fxTarget
        val ids = _ui.value.selectedClipIds
        val trackId = _ui.value.selectedTrackId
        updateDraft { p ->
            when (target) {
                FxTarget.CLIP -> ids.fold(p) { acc, id -> EditOps.updateClip(acc, id) { c -> c.copy(process = c.process.copy(effects = change(c.process.effects))) } }
                FxTarget.TRACK -> trackId?.let { EditOps.updateTrack(p, it) { t -> t.copy(effects = change(t.effects)) } } ?: p
                FxTarget.MASTER -> p.copy(master = p.master.copy(effects = change(p.master.effects)))
            }
        }
    }

    /** Adds [type] (or returns the existing one of that type) and returns its id. */
    fun ensureEffect(type: EffectType): String {
        currentEffects().firstOrNull { it.type == type && !it.id.startsWith("voice:") }?.let { return it.id }
        val id = EditOps.newId()
        updateEffects { it + EffectSpec(id, type) }
        return id
    }

    fun setEffectParam(effectId: String, key: String, value: Double) =
        updateEffects { list -> list.map { if (it.id == effectId) it.with(key, value) else it } }

    fun setEffectEnabled(effectId: String, on: Boolean) =
        updateEffects { list -> list.map { if (it.id == effectId) it.copy(enabled = on) else it } }

    fun removeEffect(effectId: String) = updateEffects { list -> list.filterNot { it.id == effectId } }

    fun resetEffect(effectId: String) = updateEffects { list -> list.map { if (it.id == effectId) it.reset() else it } }

    fun moveEffect(effectId: String, delta: Int) = updateEffects { list ->
        val i = list.indexOfFirst { it.id == effectId }
        val j = i + delta
        if (i < 0 || j !in list.indices) list else list.toMutableList().apply { add(j, removeAt(i)) }
    }

    fun applyPreset(effects: List<EffectSpec>) = updateEffects { effects.map { it.copy(id = EditOps.newId()) } }

    /** Clip processing (volume, fades, speed, pitch…) on every selected clip, as a draft. */
    fun updateClipsDraft(change: (EditClip) -> EditClip) {
        val ids = _ui.value.selectedClipIds
        if (ids.isEmpty()) return
        updateDraft { p -> ids.fold(p) { acc, id -> EditOps.updateClip(acc, id, change) } }
    }

    // ---------------------------------------------------------------- spectral editing

    fun computeSpectrogram() {
        val p = shown ?: return
        val c = selectedClip() ?: run { _ui.update { it.copy(spectrogram = null) }; return }
        viewModelScope.launch {
            val img = withContext(Dispatchers.IO) {
                val src = audio.sourceFile(p, c.sourceId)?.let { PlanarWavReader.open(it) } ?: return@withContext null
                src.use { a ->
                    val buf = Array(a.channels) { FloatArray(0) }
                    val values = Spectrogram.compute({ pos, dest, n ->
                        for (ch in buf.indices) if (buf[ch].size < n) buf[ch] = FloatArray(n)
                        val got = a.read(pos, buf, n)
                        for (i in 0 until got) { var s = 0f; for (ch in buf.indices) s += buf[ch][i]; dest[i] = s / buf.size }
                        got
                    }, c.sourceStart, c.sourceLength, SPEC_COLUMNS, SPEC_ROWS, p.sampleRate)
                    SpectrogramImage(c.id, c.sourceStart, c.sourceLength, SPEC_COLUMNS, SPEC_ROWS, values)
                }
            }
            _ui.update { it.copy(spectrogram = img) }
        }
    }

    // ---------------------------------------------------------------- adding audio

    private fun newSourceFile(p: EditProject): Pair<String, File> {
        val id = EditOps.newId()
        val file = store.sourceFile(p.id, "$id.wav")
        file.parentFile?.mkdirs()
        return id to file
    }

    /** Where new audio goes: the selected track if it is free at [at] for [length], else a new track. */
    private fun place(p: EditProject, at: Long, length: Long, name: String, newTrackName: String): Pair<EditProject, String> {
        val sel = p.track(_ui.value.selectedTrackId ?: "") ?: p.tracks.firstOrNull()
        val free = sel != null && sel.clips.none { it.position < at + length && it.end > at }
        return if (free) p to sel!!.id else EditOps.addTrack(p, newTrackName.ifBlank { name })
    }

    fun importUris(context: Context, uris: List<Uri>, newTrackName: String) {
        if (uris.isEmpty()) return
        runWork(WorkKind.IMPORTING) { progress ->
            var result: WorkKind = WorkKind.DONE
            uris.forEachIndexed { i, uri ->
                val p = saved ?: return@runWork null
                if (store.freeBytes() < 200L * 1024 * 1024) return@runWork WorkKind.NO_SPACE
                val (id, file) = newSourceFile(p)
                val name = displayName(context, uri) ?: "Audio ${i + 1}"
                when (val r = container.editImporter.import(uri, file) { progress((i + it) / uris.size) }) {
                    is EditImporter.Result.Imported -> addSourceClip(EditAction.IMPORT, EditSource(id, file.name, r.channels, r.frames, name), _ui.value.playhead, newTrackName)
                    is EditImporter.Result.Failed -> result = when (r.reason) {
                        EditImporter.Reason.NO_AUDIO -> WorkKind.NO_AUDIO
                        EditImporter.Reason.TOO_LONG -> WorkKind.TOO_LONG
                        EditImporter.Reason.NO_SPACE -> WorkKind.NO_SPACE
                        else -> WorkKind.IMPORT_FAILED
                    }
                }
            }
            result
        }
    }

    /**
     * Brings a Project Studio scene in: each character's chosen takes on their own track, at the places
     * the automatic arrangement gave them, so the scene can be mixed and finished here.
     */
    fun importScene(scene: io.github.tankimprio.audioproduction.data.SceneTimeline) {
        runWork(WorkKind.IMPORTING) { progress ->
            var p = saved ?: return@runWork null
            // The takes as the scene sounds in Project Studio: room noise removed, automatic volume as clip gain.
            val share = if (scene.roomTone.cleans) 0.3f else 0f
            val timeline = container.cleaner.prepare(scene) { f -> progress(f * share) }
            val start = _ui.value.playhead
            val slots = timeline.slots.filter { it.selected != null }
            if (slots.isEmpty()) return@runWork WorkKind.NOTHING_SELECTED
            val trackFor = HashMap<String, String>()
            slots.forEachIndexed { i, slot ->
                val take = slot.selected!!
                val placed = timeline.arrangement.clip(slot.clipId) ?: return@forEachIndexed
                val (id, file) = newSourceFile(p)
                val r = container.editImporter.importWav(take.file, file) { f -> progress(share + (1 - share) * (i + f) / slots.size) }
                if (r !is EditImporter.Result.Imported) return@forEachIndexed
                p = p.copy(sources = p.sources + EditSource(id, file.name, r.channels, r.frames, slot.character.name))
                val tid = trackFor.getOrPut(slot.character.id) {
                    val (q, newId) = EditOps.addTrack(p, slot.character.name)
                    p = EditOps.updateTrack(q, newId) { t -> t.copy(pan = slot.pan) }
                    newId
                }
                val first = io.github.tankimprio.audioproduction.data.ProjectRepositoryLengths.firstSample(take, timeline.scene.trimSilence)
                val length = min(placed.length, r.frames - first).coerceAtLeast(1)
                p = EditOps.addClip(p, tid, EditClip(EditOps.newId(), id, slot.character.name, start + placed.start, first, length, gainDb = slot.volumeDb + io.github.tankimprio.audioproduction.audio.TakeLevels.gainDb(take.file)))
            }
            // Drop the empty first track a new edit starts with.
            p = p.copy(tracks = p.tracks.filter { it.clips.isNotEmpty() }.ifEmpty { p.tracks })
            commit(EditAction.IMPORT, p)
            refreshPeaks(saved!!)
            WorkKind.DONE
        }
    }

    /** Adds one of the app's own WAV files (a take or a confirmed scene). */
    fun importFile(file: File, name: String, newTrackName: String) {
        runWork(WorkKind.IMPORTING) { progress ->
            val p = saved ?: return@runWork null
            val (id, out) = newSourceFile(p)
            when (val r = container.editImporter.importWav(file, out, progress)) {
                is EditImporter.Result.Imported -> { addSourceClip(EditAction.IMPORT, EditSource(id, out.name, r.channels, r.frames, name), _ui.value.playhead, newTrackName); WorkKind.DONE }
                is EditImporter.Result.Failed -> WorkKind.IMPORT_FAILED
            }
        }
    }

    private suspend fun addSourceClip(action: EditAction, src: EditSource, at: Long, newTrackName: String, range: LongRange? = null, trackId: String? = null) {
        val p = saved ?: return
        val withSource = p.copy(sources = p.sources + src)
        val length = range?.let { min(src.frames, it.last - it.first) } ?: src.frames
        val position = range?.first ?: at
        val (placed, tid) = if (trackId != null && withSource.track(trackId) != null) withSource to trackId else place(withSource, position, length, src.name, newTrackName)
        // Punch-in: the recording replaces the selected time on its track.
        val cleared = if (range != null) EditOps.deleteRange(placed, range.first, range.last, setOf(tid), ripple = false) else placed
        val clip = EditClip(EditOps.newId(), src.id, src.name, position, 0, length)
        commit(action, EditOps.addClip(cleared, tid, clip))
        _ui.update { it.copy(selectedTrackId = tid, selectedClipIds = setOf(clip.id)) }
        refreshPeaks(saved!!)
    }

    /** Writes generated mono audio as a new source and places it at the playhead. */
    fun addGenerated(samples: FloatArray, name: String, newTrackName: String, replaceSelection: Boolean = false) {
        if (samples.isEmpty()) return
        runWork(WorkKind.PROCESSING) { _ ->
            val p = saved ?: return@runWork null
            val (id, file) = newSourceFile(p)
            withContext(Dispatchers.IO) {
                WavFileWriter(file, p.sampleRate, 1, SampleFormat.FLOAT_32).use { it.write(samples, samples.size) }
            }
            val r = _ui.value.range?.takeIf { replaceSelection }
            addSourceClip(EditAction.GENERATE, EditSource(id, file.name, 1, samples.size.toLong(), name), r?.first ?: _ui.value.playhead, newTrackName, r,
                if (replaceSelection) _ui.value.selectedTrackId else null)
            WorkKind.DONE
        }
    }

    /** Room tone: a stretch of background noise learned from the selected time, [frames] long. */
    fun roomToneSample(): FloatArray? {
        val p = shown ?: return null
        val r = _ui.value.range ?: return null
        val c = selectedClip() ?: p.tracks.flatMap { it.clips }.firstOrNull { it.position <= r.first && it.end >= r.last } ?: return null
        val src = audio.sourceFile(p, c.sourceId)?.let { PlanarWavReader.open(it) } ?: return null
        return src.use { a ->
            val from = c.sourceStart + (max(r.first, c.position) - c.position)
            val to = c.sourceStart + (min(r.last, c.end) - c.position)
            if (to <= from) null else EditJobs.readMono(a, from, to - from, 48_000 * 10)
        }
    }

    // ---------------------------------------------------------------- recording (and punch-in)

    fun setOverdub(on: Boolean) = _ui.update { it.copy(overdub = on) }

    /** Starts recording at the playhead; with a selected time, records over it (punch-in). */
    fun startRecording(punch: Boolean) {
        val p = saved ?: return
        if (container.recorder.isRecording) return
        viewModelScope.launch {
            val (id, file) = newSourceFile(p)
            val range = _ui.value.range?.takeIf { punch }
            recordStart = range?.first ?: _ui.value.playhead
            recordRange = range
            recordFile = file
            recordSourceId = id
            recordTrackId = if (punch) _ui.value.selectedTrackId else null
            when (val r = container.recorder.start(file, null)) {
                is StartResult.Started -> {
                    _ui.update { it.copy(recording = true, work = Work(WorkKind.RECORDING, StatusKind.WORKING)) }
                    if (_ui.value.overdub || punch) {
                        seek(max(0, recordStart))
                        if (!_ui.value.playing) togglePlay()
                    }
                }
                is StartResult.Failed -> {
                    file.delete()
                    notify(
                        when (r.reason) {
                            StartResult.Reason.NO_PERMISSION -> WorkKind.NO_PERMISSION
                            StartResult.Reason.NO_SPACE -> WorkKind.NO_SPACE
                            StartResult.Reason.MIC_UNAVAILABLE -> WorkKind.MIC_FAILED
                        },
                        StatusKind.PROBLEM,
                    )
                }
            }
        }
    }

    fun stopRecording(name: String, newTrackName: String) {
        viewModelScope.launch {
            val rec = container.recorder.stop()
            stop()
            _ui.update { it.copy(recording = false, work = null) }
            val file = rec?.file ?: recordFile ?: return@launch
            val frames = rec?.report?.lengthSamples ?: 0L
            if (frames <= 0 || !file.isFile) { file.delete(); return@launch }
            addSourceClip(EditAction.RECORD, EditSource(recordSourceId!!, file.name, 1, frames, name), recordStart, newTrackName, recordRange, recordTrackId)
            notify(WorkKind.DONE, StatusKind.DONE)
        }
    }

    val recorderLive get() = container.recorder.live

    // ---------------------------------------------------------------- background work and status

    private fun runWork(kind: WorkKind, block: suspend (progress: (Float) -> Unit) -> WorkKind?) {
        workJob?.cancel()
        _ui.update { it.copy(work = Work(kind, StatusKind.WORKING, 0f)) }
        workJob = viewModelScope.launch {
            val result = try {
                block { f -> _ui.update { st -> if (st.work?.kind == kind) st.copy(work = Work(kind, StatusKind.WORKING, f.coerceIn(0f, 1f))) else st } }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: java.io.IOException) {
                if (store.freeBytes() < 50L * 1024 * 1024) WorkKind.NO_SPACE else WorkKind.IMPORT_FAILED
            }
            if (result == null) _ui.update { it.copy(work = null) }
            else notify(result, if (result == WorkKind.DONE || result == WorkKind.SAVED) StatusKind.DONE else StatusKind.PROBLEM)
        }
    }

    fun cancelWork() {
        workJob?.cancel()
        _ui.update { it.copy(work = null) }
    }

    private fun notify(kind: WorkKind, status: StatusKind) {
        _ui.update { it.copy(work = Work(kind, status)) }
        viewModelScope.launch {
            delay(if (status == StatusKind.PROBLEM) 5000 else 2000)
            _ui.update { if (it.work?.kind == kind && it.work.status == status) it.copy(work = null) else it }
        }
    }

    fun dismissWork() = _ui.update { if (it.work?.status != StatusKind.WORKING) it.copy(work = null) else it }

    /** Renders clips with processing in the background (yellow status), then refreshes playback. */
    private fun scheduleRender() {
        renderJob?.cancel()
        renderJob = viewModelScope.launch {
            delay(350)
            val p = shown ?: return@launch
            if (audio.missingRenders(p).isEmpty()) return@launch
            _ui.update { it.copy(work = Work(WorkKind.PROCESSING, StatusKind.WORKING, 0f)) }
            val ok = audio.renderMissing(p) { f ->
                _ui.update { st -> if (st.work?.kind == WorkKind.PROCESSING) st.copy(work = Work(WorkKind.PROCESSING, StatusKind.WORKING, f)) else st }
            }
            refreshPeaks(p)
            updatePlayback()
            notify(if (ok) WorkKind.DONE else WorkKind.MISSING_SOURCE, if (ok) StatusKind.DONE else StatusKind.PROBLEM)
            // Rendered files no longer used by the saved edit or the draft can go.
            val keep = audio.usedRenderKeys(saved ?: p) + audio.usedRenderKeys(p)
            if (draft == null) store.cleanUp(saved ?: p, keep)
        }
    }

    private fun refreshPeaks(p: EditProject) {
        viewModelScope.launch {
            val map = HashMap(_ui.value.peaks)
            for (s in p.sources) {
                val k = "s:" + s.id
                if (k !in map) audio.sourceFile(p, s.id)?.let { f -> Waveforms.peaks(f)?.let { map[k] = it } }
            }
            for (c in p.tracks.flatMap { it.clips }.filter { it.process.needsRender }) {
                val k = "r:" + EditJobs.renderKey(c)
                if (k !in map) audio.renderFile(p, c).takeIf { it.isFile }?.let { f -> Waveforms.peaks(f)?.let { map[k] = it } }
            }
            _ui.update { it.copy(peaks = map) }
        }
    }

    private fun clipAudio(p: EditProject, c: EditClip): RandomAudio? {
        val f = if (c.process.needsRender) audio.renderFile(p, c) else audio.sourceFile(p, c.sourceId)
        return f?.let { PlanarWavReader.open(it) }
    }

    private inline fun <T> partPull(p: EditProject, start: Long, length: Long, body: (io.github.tankimprio.audioproduction.domain.dsp.PullSource) -> T): T {
        val mixer = audio.mixer(p)
        return mixer.use {
            mixer.seek(start)
            var left = length
            body(object : io.github.tankimprio.audioproduction.domain.dsp.PullSource {
                override val channels = 2
                override fun read(dest: Array<FloatArray>, frames: Int): Int {
                    if (left <= 0) return 0
                    val n = mixer.readPlanar(dest, min(frames.toLong(), left).toInt())
                    left -= n
                    return n
                }
            })
        }
    }

    private fun ms(v: Long) = v * 48L

    private fun displayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0)?.substringBeforeLast('.') else null
        }
    }.getOrNull()

    override fun onCleared() {
        if (player.state.value.key == key) player.stop()
        if (container.recorder.isRecording) {
            // Leaving while recording: keep what was recorded as a clip.
            container.appScope.launch { container.recorder.stop() }
        }
        history?.current?.let { p -> container.appScope.launch { store.save(p) } }
        super.onCleared()
    }

    companion object {
        const val MIN_ZOOM = 12f
        const val MAX_ZOOM = 48_000f
        const val SNAP_DP = 10f
        const val SPEC_COLUMNS = 240
        const val SPEC_ROWS = 96
    }
}

/** Frames per block when joining clips into one file. */
private const val JOIN_BLOCK = 8192
