package io.github.tankimprio.audioproduction.audio

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import io.github.tankimprio.audioproduction.data.ProjectRepository
import io.github.tankimprio.audioproduction.data.SceneTimeline
import io.github.tankimprio.audioproduction.data.TakeRepository
import io.github.tankimprio.audioproduction.domain.audio.SafetyGain
import io.github.tankimprio.audioproduction.domain.audio.SampleFormat
import io.github.tankimprio.audioproduction.domain.audio.StudioAudio
import io.github.tankimprio.audioproduction.domain.project.WorkStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Export choices offered in V1 (blueprint Part 15). FLAC / AAC / MP3 arrive with the export step. */
/** A file format with its quality: [bits] for WAV / FLAC, [bitrateKbps] for MP3, M4A and Opus. */
data class FileChoice(val format: ExportFormat, val bits: Int = 24, val bitrateKbps: Int = 192)

data class ExportOptions(val sampleRate: Int = StudioAudio.SAMPLE_RATE, val bits: Int = 24, val stereo: Boolean = false) {
    val settings: SceneAudio.ExportSettings
        get() = SceneAudio.ExportSettings(sampleRate, if (bits == 16) SampleFormat.PCM_16 else SampleFormat.PCM_24, if (stereo) 2 else 1)
}

/**
 * Writes WAV files to places the user picks (Storage Access Framework, so no storage permission is needed).
 * Runs in the app scope: closing the sheet does not stop an export; its progress stays visible here.
 */
class Exporter(
    private val context: Context,
    private val scope: CoroutineScope,
    private val projects: ProjectRepository,
    private val takes: TakeRepository,
    private val cleaner: SceneCleaner,
) {
    sealed interface Status {
        data class Working(val fraction: Float) : Status
        data class Done(val files: Int) : Status
        data object Failed : Status
        data object NothingToExport : Status
    }

    private val _status = MutableStateFlow<Status?>(null)
    val status: StateFlow<Status?> = _status.asStateFlow()
    private var job: Job? = null

    val busy: Boolean get() = _status.value is Status.Working

    fun clear() {
        if (!busy) _status.value = null
    }

    fun cancel() {
        job?.cancel()
    }

    /**
     * The complete scene as one file in any format (the finished-scene screen): WAV and FLAC lossless,
     * MP3 / M4A (AAC) / Opus lossy. Always 48 kHz, the scene's own rate, so nothing is resampled.
     */
    fun exportSceneAs(timeline: SceneTimeline, uri: Uri, choice: FileChoice, title: String) = launchExport {
        val cleaned = cleaner.prepare(timeline) { report(it * 0.2f) }
        val channels = if (SceneAudio.needsStereo(cleaned)) 2 else 1
        SceneAudio.openScene(cleaned, channels).use { source ->
            val gain = SafetyGain.forPeak(SceneAudio.measurePeakDb(source) { report(0.2f + it * 0.2f) })
            encodeTo(uri, choice, channels, source.totalSamples, title) { sink ->
                SceneAudio.encode(source, gain, sink) { report(0.4f + 0.6f * it) }
            }
        }
        1
    }

    private suspend fun encodeTo(
        uri: Uri,
        choice: FileChoice,
        channels: Int,
        totalFrames: Long,
        title: String,
        body: suspend (AudioSink) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val rate = StudioAudio.SAMPLE_RATE
        val tags = mapOf("title" to title, "encoder" to "Voice Studio")
        // MediaCodec formats are written by MediaMuxer, which needs a real file first.
        val viaTemp = choice.format == ExportFormat.M4A || choice.format == ExportFormat.OPUS
        val temp = File(context.cacheDir, "scene-export.${choice.format.extension}")
        val out = if (viaTemp) null else context.contentResolver.openOutputStream(uri, "wt") ?: throw java.io.IOException("Cannot open $uri")
        try {
            val sink: AudioSink = when (choice.format) {
                ExportFormat.WAV -> WavSink(out!!, rate, channels, if (choice.bits == 16) SampleFormat.PCM_16 else SampleFormat.PCM_24, totalFrames)
                ExportFormat.FLAC -> FlacSink(out!!, rate, channels, if (choice.bits == 16) 16 else 24, totalFrames, tags)
                ExportFormat.MP3 -> Mp3Sink(out!!, rate, channels, choice.bitrateKbps, tags)
                ExportFormat.M4A, ExportFormat.OPUS -> MediaCodecSink(temp, choice.format, rate, channels, choice.bitrateKbps)
            }
            try {
                body(sink)
                sink.finish()
            } catch (e: Throwable) {
                sink.abort()
                throw e
            }
        } finally {
            runCatching {
                out?.flush()
                out?.close()
            }
        }
        if (viaTemp) {
            val dest = context.contentResolver.openOutputStream(uri, "wt") ?: throw java.io.IOException("Cannot open $uri")
            dest.use { o -> temp.inputStream().use { it.copyTo(o, 1 shl 16) } }
            temp.delete()
        }
    }

    /** The complete scene as one file. */
    fun exportScene(timeline: SceneTimeline, uri: Uri, options: ExportOptions) = launchExport {
        val cleaned = cleaner.prepare(timeline) { report(it * 0.2f) }
        val source = SceneAudio.openScene(cleaned, if (options.stereo) 2 else 1)
        source.use {
            val gain = SafetyGain.forPeak(SceneAudio.measurePeakDb(source) { report(0.2f + it * 0.2f) })
            write(uri) { out -> SceneAudio.exportWav(source, out, options.settings, gain) { report(0.4f + 0.6f * it) } }
        }
        1
    }

    /**
     * One file per character, all the same length and level, so they line up and add up to the scene mix
     * when placed together in another editor (blueprint Part 15 "Individual Tracks").
     */
    fun exportTracks(source: SceneTimeline, treeUri: Uri, baseName: String, options: ExportOptions) = launchExport {
        val timeline = cleaner.prepare(source)
        val channels = if (options.stereo) 2 else 1
        val lanes = timeline.lanes
        val steps = lanes.size * 2 + 1
        // One shared safety gain: the lowest any single track or the full mix needs.
        var gain = SceneAudio.openScene(timeline, channels).use { mix -> SafetyGain.forPeak(SceneAudio.measurePeakDb(mix) { report(it / steps) }) }
        lanes.forEachIndexed { i, character ->
            SceneAudio.openScene(timeline, channels, character.id).use { track ->
                gain = minOf(gain, SafetyGain.forPeak(SceneAudio.measurePeakDb(track) { report((1 + i + it) / steps) }))
            }
        }
        val parent = DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))
        lanes.forEachIndexed { i, character ->
            val name = fileName("$baseName - ${character.name}")
            val uri = withContext(Dispatchers.IO) {
                DocumentsContract.createDocument(context.contentResolver, parent, "audio/wav", name)
            } ?: throw java.io.IOException("Could not create $name")
            SceneAudio.openScene(timeline, channels, character.id).use { track ->
                write(uri) { out -> SceneAudio.exportWav(track, out, options.settings, gain) { report((1 + lanes.size + i + it) / steps) } }
            }
        }
        lanes.size
    }

    /** Every completed scene of a project, in order, with [sceneGapMs] of silence between them. */
    fun exportProject(projectId: String, uri: Uri, options: ExportOptions, sceneGapMs: Long) = launchExport {
        val channels = if (options.stereo) 2 else 1
        val sources = completedTimelines(projectId).map { SceneAudio.openScene(it, channels) }
        if (sources.isEmpty()) return@launchExport 0
        SequenceSource(sources, StudioAudio.msToSamples(sceneGapMs), channels).use { all ->
            val gain = SafetyGain.forPeak(SceneAudio.measurePeakDb(all) { report(it * 0.3f) })
            write(uri) { out -> SceneAudio.exportWav(all, out, options.settings, gain) { report(0.3f + 0.7f * it) } }
        }
        1
    }

    /**
     * Completed scenes of a project in order (used by export and whole-project playback), with the room
     * noise removed from their takes exactly as in each scene's own preview.
     */
    suspend fun completedTimelines(projectId: String): List<SceneTimeline> =
        projects.scenes(projectId).first()
            .filter { it.status == WorkStatus.COMPLETED }
            .mapNotNull { takes.timeline(it.id).filterNotNull().first().takeIf { t -> t.isComplete } }
            .map { cleaner.prepare(it) }

    private fun launchExport(block: suspend () -> Int) {
        if (busy) return
        _status.value = Status.Working(0f)
        job = scope.launch {
            _status.value = try {
                val count = block()
                if (count == 0) Status.NothingToExport else Status.Done(count)
            } catch (e: CancellationException) {
                null
            } catch (e: Exception) {
                Status.Failed
            }
        }
    }

    private fun report(fraction: Float) {
        _status.update { if (it is Status.Working) Status.Working(fraction.coerceIn(0f, 1f)) else it }
    }

    private suspend fun write(uri: Uri, body: suspend (java.io.OutputStream) -> Unit) = withContext(Dispatchers.IO) {
        val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw java.io.IOException("Cannot open $uri")
        out.use { body(it) }
    }

    companion object {
        /** A safe file name: no characters that file systems reject, and the .wav extension. */
        fun fileName(base: String): String =
            base.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().take(120).ifEmpty { "Voice Studio" } + ".wav"

        /** A safe file name with the extension of [format]. */
        fun fileName(base: String, format: ExportFormat): String = fileName(base).removeSuffix(".wav") + "." + format.extension
    }
}
