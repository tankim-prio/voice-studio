package io.github.tankimprio.audioproduction.audio

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import io.github.tankimprio.audioproduction.data.EditStore
import io.github.tankimprio.audioproduction.domain.audio.SampleFormat
import io.github.tankimprio.audioproduction.domain.dsp.Limiter
import io.github.tankimprio.audioproduction.domain.dsp.ProcessedPull
import io.github.tankimprio.audioproduction.domain.dsp.PullSource
import io.github.tankimprio.audioproduction.domain.edit.EditJobs
import io.github.tankimprio.audioproduction.domain.edit.EditMixer
import io.github.tankimprio.audioproduction.domain.dsp.EffectSpec
import io.github.tankimprio.audioproduction.domain.dsp.EffectType
import io.github.tankimprio.audioproduction.domain.edit.EditClip
import io.github.tankimprio.audioproduction.domain.edit.EditOps
import io.github.tankimprio.audioproduction.domain.edit.EditProject
import io.github.tankimprio.audioproduction.domain.edit.EditSource
import io.github.tankimprio.audioproduction.domain.edit.EditTrack
import io.github.tankimprio.audioproduction.domain.edit.MasterSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext

/** What to export from an edit. */
enum class EditExportScope { MIX, SELECTION, TRACKS, LABELS }

data class EditExportOptions(
    val format: ExportFormat = ExportFormat.WAV,
    val sampleRate: Int = 48_000,
    /** 16, 24 or 32 (32 = 32-bit float WAV). */
    val bits: Int = 24,
    val stereo: Boolean = true,
    val bitrateKbps: Int = 192,
    /** Integrated loudness to reach (LUFS), or null to keep the mix level. */
    val loudnessTarget: Double? = null,
    /** True-peak ceiling of the final safety limiter. */
    val ceilingDb: Double = -1.0,
    val title: String = "",
    val artist: String = "",
)

/**
 * Exports edits (blueprint Part 15): WAV 16/24-bit or 32-bit float, FLAC, AAC (.m4a), MP3 (LAME) and
 * Opus (.ogg, Android 10+). The export uses the same mixer as playback, so it sounds like the preview.
 * Runs in the app scope, so leaving the editor does not stop it.
 */
class EditExporter(
    private val context: Context,
    private val scope: CoroutineScope,
    private val store: EditStore,
    private val audio: EditAudio,
) {
    sealed interface Status {
        data class Working(val fraction: Float, val step: Step) : Status
        data class Done(val files: Int, val lastUri: Uri?, val failed: Int = 0) : Status
        data object Failed : Status
        data object NothingToExport : Status
        data object NoSpace : Status
    }

    enum class Step { RENDERING, MEASURING, WRITING }

    private val _status = MutableStateFlow<Status?>(null)
    val status: StateFlow<Status?> = _status.asStateFlow()
    private var job: Job? = null

    val busy: Boolean get() = _status.value is Status.Working

    fun clear() { if (!busy) _status.value = null }

    fun cancel() { job?.cancel() }

    /** Exports [scope] of [project]: one file to [uri] (mix, selection) or several into the folder [treeUri]. */
    fun export(project: EditProject, scope: EditExportScope, options: EditExportOptions, uri: Uri, selection: LongRange? = null) {
        if (busy) return
        _status.value = Status.Working(0f, Step.RENDERING)
        job = this.scope.launch {
            _status.value = try {
                withContext(Dispatchers.Default) { run(project, scope, options, uri, selection) }
            } catch (e: CancellationException) {
                null
            } catch (e: java.io.IOException) {
                if (store.freeBytes() < 20L * 1024 * 1024) Status.NoSpace else Status.Failed
            } catch (e: Exception) {
                Status.Failed
            }
        }
    }

    /**
     * Batch processing: each file in [inputs] is imported, run through [effects] (as master effects, after
     * any loudness target in [options]) and written into the folder [treeUri] under its own name.
     * Nothing is added to the edit list; the temporary copies are deleted afterwards.
     */
    fun exportBatch(inputs: List<Pair<Uri, String>>, importer: EditImporter, effects: List<EffectSpec>, options: EditExportOptions, treeUri: Uri) {
        if (busy || inputs.isEmpty()) return
        _status.value = Status.Working(0f, Step.RENDERING)
        job = this.scope.launch {
            _status.value = try {
                withContext(Dispatchers.Default) { runBatch(inputs, importer, effects, options, treeUri) }
            } catch (e: CancellationException) {
                null
            } catch (e: java.io.IOException) {
                if (store.freeBytes() < 20L * 1024 * 1024) Status.NoSpace else Status.Failed
            } catch (e: Exception) {
                Status.Failed
            } finally {
                withContext(kotlinx.coroutines.NonCancellable) { runCatching { store.delete(BATCH_ID) } }
            }
        }
    }

    private suspend fun runBatch(inputs: List<Pair<Uri, String>>, importer: EditImporter, effects: List<EffectSpec>, options: EditExportOptions, treeUri: Uri): Status {
        // Normalize/Loudness need a measured gain; in a batch the export's loudness target does that job.
        val chain = effects.filter { it.type != EffectType.LOUDNESS && it.type != EffectType.NORMALIZE }
        var ok = 0
        var failed = 0
        var last: Uri? = null
        inputs.forEachIndexed { i, (uri, name) ->
            coroutineContext.ensureActive()
            val share = 1f / inputs.size
            val from = share * i
            val sourceId = EditOps.newId()
            val file = store.sourceFile(BATCH_ID, "$sourceId.wav").also { it.parentFile?.mkdirs() }
            val r = importer.import(uri, file) { report(from + share * 0.3f * it, Step.RENDERING) }
            if (r !is EditImporter.Result.Imported) {
                failed++
                return@forEachIndexed
            }
            val clip = EditClip(EditOps.newId(), sourceId, name, 0, 0, r.frames)
            val project = EditProject(
                id = BATCH_ID, name = name, createdAt = 0, updatedAt = 0,
                sources = listOf(EditSource(sourceId, file.name, r.channels, r.frames, name)),
                tracks = listOf(EditTrack(EditOps.newId(), name, 0, clips = listOf(clip))),
                master = MasterSettings(effects = chain.map { it.copy(id = EditOps.newId()) }),
            )
            val target = createInFolder(treeUri, fileName(name, options.format), options.format.mime)
            val opts = options.copy(stereo = options.stereo && r.channels > 1, title = name)
            writeOne(project, 0, r.frames, opts, target, false) { f, step -> report(from + share * (0.3f + 0.7f * f), step) }
            file.delete()
            last = target
            ok++
        }
        return if (ok == 0) Status.Failed else Status.Done(ok, last, failed)
    }

    private suspend fun run(project: EditProject, scope: EditExportScope, options: EditExportOptions, uri: Uri, selection: LongRange?): Status {
        if (project.duration <= 0) return Status.NothingToExport
        if (!audio.renderMissing(project) { report(it * 0.2f, Step.RENDERING) }) return Status.Failed
        data class Piece(val name: String, val start: Long, val end: Long, val project: EditProject, val stem: Boolean)
        val base = project.name
        val jobs = when (scope) {
            EditExportScope.MIX -> listOf(Piece(base, 0, project.duration, project, false))
            EditExportScope.SELECTION -> {
                val r = selection ?: return Status.NothingToExport
                listOf(Piece(base, r.first, r.last, project, false))
            }
            EditExportScope.TRACKS -> project.tracks.filter { it.clips.isNotEmpty() }.mapIndexed { i, t ->
                Piece("$base - ${t.name.ifBlank { "${i + 1}" }}", 0, project.duration,
                    project.copy(tracks = project.tracks.map { it.copy(muted = it.id != t.id, solo = false) }), true)
            }
            EditExportScope.LABELS -> project.labels.filter { it.end > it.start }.mapIndexed { i, l ->
                Piece("${"%02d".format(i + 1)} ${l.text.ifBlank { base }}", l.start, l.end, project, false)
            }
        }.filter { it.end > it.start }
        if (jobs.isEmpty()) return Status.NothingToExport
        val single = scope == EditExportScope.MIX || scope == EditExportScope.SELECTION
        var last: Uri? = null
        jobs.forEachIndexed { i, j ->
            coroutineContext.ensureActive()
            val share = 0.8f / jobs.size
            val from = 0.2f + share * i
            val target = if (single) uri else createInFolder(uri, fileName(j.name, options.format), options.format.mime)
            writeOne(j.project, j.start, j.end, options, target, j.stem) { f, step -> report(from + share * f, step) }
            last = target
        }
        return Status.Done(jobs.size, last)
    }

    private suspend fun writeOne(
        project: EditProject,
        start: Long,
        end: Long,
        options: EditExportOptions,
        target: Uri,
        stem: Boolean,
        progress: (Float, Step) -> Unit,
    ) {
        val length = end - start
        val channels = if (options.stereo) 2 else 1
        var gainDb = 0.0
        val measure = options.loudnessTarget != null
        if (measure) {
            val report = openPart(project, start, length, stem, 0.0, options.ceilingDb, limit = false).use { part ->
                EditJobs.analyze(part.pull, project.sampleRate, length, { progress(it * 0.4f, Step.MEASURING) })
            } ?: return
            gainDb = EditJobs.masterGainFor(options.loudnessTarget!!, report.loudness.integratedLufs)
        }
        val rate = options.sampleRate
        val totalOut = if (rate == project.sampleRate) length else (length * rate + project.sampleRate - 1) / project.sampleRate
        val tags = buildMap {
            if (options.title.isNotBlank()) put("title", options.title)
            if (options.artist.isNotBlank()) put("artist", options.artist)
            put("encoder", "Voice Studio")
        }
        val temp = File(store.tempDir(project.id), "export.${options.format.extension}")
        val job = coroutineContext[Job]
        withContext(Dispatchers.IO) {
            val out = if (options.format == ExportFormat.M4A || options.format == ExportFormat.OPUS) null
            else context.contentResolver.openOutputStream(target, "wt") ?: throw java.io.IOException("Cannot open")
            try {
                val sink0: AudioSink = when (options.format) {
                    ExportFormat.WAV -> WavSink(out!!, rate, channels, wavFormat(options.bits), totalOut)
                    ExportFormat.FLAC -> FlacSink(out!!, rate, channels, if (options.bits == 16) 16 else 24, totalOut, tags)
                    ExportFormat.MP3 -> Mp3Sink(out!!, rate, channels, options.bitrateKbps, tags)
                    ExportFormat.M4A, ExportFormat.OPUS -> MediaCodecSink(temp, options.format, rate, channels, options.bitrateKbps)
                }
                val sink = if (rate == project.sampleRate) sink0 else ResamplingSink(sink0, project.sampleRate, rate, channels, totalOut)
                try {
                    openPart(project, start, length, stem, gainDb, options.ceilingDb, limit = true).use { part ->
                        val mono = FloatArray(EditJobs.BLOCK)
                        val ok = EditJobs.drain(part.pull, length, { buf, n ->
                            if (channels == 1) {
                                for (k in 0 until n) mono[k] = (buf[0][k] + buf[1][k]) * 0.5f
                                sink.write(arrayOf(mono), n)
                            } else {
                                sink.write(buf, n)
                            }
                        }, { f -> progress((if (measure) 0.4f else 0f) + f * (if (measure) 0.6f else 1f), Step.WRITING) },
                            { job?.isActive == false })
                        if (!ok) throw CancellationException()
                    }
                    sink.finish()
                } catch (e: Throwable) {
                    sink.abort()
                    throw e
                }
            } finally {
                runCatching { out?.flush(); out?.close() }
            }
            if (options.format == ExportFormat.M4A || options.format == ExportFormat.OPUS) {
                val dest = context.contentResolver.openOutputStream(target, "wt") ?: throw java.io.IOException("Cannot open")
                dest.use { o -> temp.inputStream().use { it.copyTo(o, 1 shl 16) } }
                temp.delete()
            }
        }
    }

    private class Part(val mixer: EditMixer, val pull: PullSource) : java.io.Closeable {
        override fun close() = mixer.close()
    }

    /**
     * The audio of [start, start+length): the full mix (or one track when [stem]) with the loudness gain
     * and a final true-peak safety limiter, delay-compensated so the file starts exactly at [start].
     */
    private fun openPart(project: EditProject, start: Long, length: Long, stem: Boolean, gainDb: Double, ceilingDb: Double, limit: Boolean): Part {
        val mixer = audio.mixer(if (stem) project.copy(master = project.master.copy(effects = emptyList(), loudnessTarget = null, appliedGainDb = 0.0)) else project)
        mixer.seek(start)
        var left = length
        val raw = object : PullSource {
            override val channels = 2
            override fun read(dest: Array<FloatArray>, frames: Int): Int {
                if (left <= 0) return 0
                val n = mixer.readPlanar(dest, minOf(frames.toLong(), left).toInt())
                left -= n
                return n
            }
        }
        val pull = if (limit && (gainDb != 0.0 || stem)) ProcessedPull(raw, Limiter(2, project.sampleRate, ceilingDb, 50.0, gainDb)) else raw
        return Part(mixer, pull)
    }

    private fun wavFormat(bits: Int) = when (bits) {
        16 -> SampleFormat.PCM_16
        32 -> SampleFormat.FLOAT_32
        else -> SampleFormat.PCM_24
    }

    private suspend fun createInFolder(treeUri: Uri, name: String, mime: String): Uri = withContext(Dispatchers.IO) {
        val parent = DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))
        DocumentsContract.createDocument(context.contentResolver, parent, mime, name) ?: throw java.io.IOException("Could not create $name")
    }

    private fun report(fraction: Float, step: Step) {
        val current = _status.value
        if (current is Status.Working) _status.value = Status.Working(fraction.coerceIn(0f, 1f), step)
    }

    companion object {
        /** Folder of the temporary edit used by batch processing (never listed). */
        const val BATCH_ID = "batch-temp"

        fun fileName(base: String, format: ExportFormat): String =
            base.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().take(120).ifEmpty { "Voice Studio" } + "." + format.extension
    }
}
