package io.github.tankimprio.audioproduction.audio

import io.github.tankimprio.audioproduction.data.EditStore
import io.github.tankimprio.audioproduction.domain.audio.SampleFormat
import io.github.tankimprio.audioproduction.domain.audio.WavFileWriter
import io.github.tankimprio.audioproduction.domain.dsp.EffectSpec
import io.github.tankimprio.audioproduction.domain.edit.ClipRenderer
import io.github.tankimprio.audioproduction.domain.edit.EditClip
import io.github.tankimprio.audioproduction.domain.edit.EditJobs
import io.github.tankimprio.audioproduction.domain.edit.EditMixer
import io.github.tankimprio.audioproduction.domain.edit.EditProject
import io.github.tankimprio.audioproduction.domain.edit.PlanarWavReader
import io.github.tankimprio.audioproduction.domain.edit.RandomAudio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext

/**
 * The Edit Studio's audio files: source readers, the cache of rendered clips (clips with speed, pitch,
 * reverse or clip effects are rendered once, then mixed like plain audio) and mixers for playback and export.
 */
class EditAudio(private val store: EditStore) {
    fun sourceFile(project: EditProject, sourceId: String): File? =
        project.source(sourceId)?.let { store.sourceFile(project.id, it.fileName) }

    fun renderFile(project: EditProject, clip: EditClip): File = store.clipCache(project.id, EditJobs.renderKey(clip))

    /**
     * Opens clip audio for one mixer. Sources are shared inside that mixer (one file handle each), never
     * between mixers, because each reader keeps its own buffers.
     */
    fun opener(project: EditProject): (EditClip) -> RandomAudio? {
        val readers = HashMap<String, PlanarWavReader?>()
        return { clip ->
            val file = if (clip.process.needsRender) renderFile(project, clip) else sourceFile(project, clip.sourceId)
            file?.let { f -> readers.getOrPut(f.path) { PlanarWavReader.open(f) } }
        }
    }

    fun mixer(project: EditProject, applyMaster: Boolean = true, masterOverride: List<EffectSpec>? = null): EditMixer =
        EditMixer(project, opener(project), applyMaster, masterOverride)

    /** Clips whose processed audio still has to be rendered. */
    fun missingRenders(project: EditProject): List<EditClip> =
        project.tracks.flatMap { it.clips }.filter { it.process.needsRender }.distinctBy { EditJobs.renderKey(it) }
            .filter { !renderFile(project, it).isFile }

    /** Renders every missing clip; [progress] runs 0…1 over all of them. Returns false when a source is missing. */
    suspend fun renderMissing(project: EditProject, progress: (Float) -> Unit): Boolean = withContext(Dispatchers.Default) {
        val job = coroutineContext[Job]
        val todo = missingRenders(project)
        val total = todo.sumOf { it.length }.coerceAtLeast(1)
        var done = 0L
        var ok = true
        for (clip in todo) {
            coroutineContext.ensureActive()
            val src = sourceFile(project, clip.sourceId)?.let { PlanarWavReader.open(it) }
            if (src == null) { ok = false; continue }
            val target = renderFile(project, clip)
            target.parentFile?.mkdirs()
            val tmp = File(target.path + ".part")
            src.use { reader ->
                val pull = ClipRenderer.pipeline(clip, reader, project.sampleRate, ClipRenderer.channelsFor(clip, reader.channels))
                val writer = WavFileWriter(tmp, project.sampleRate, pull.channels, SampleFormat.FLOAT_32)
                var inter = FloatArray(0)
                val finished = try {
                    EditJobs.drain(pull, clip.length, { buf, n ->
                        if (pull.channels == 1) writer.write(buf[0], n) else {
                            if (inter.size < n * 2) inter = FloatArray(n * 2)
                            for (i in 0 until n) { inter[2 * i] = buf[0][i]; inter[2 * i + 1] = buf[1][i] }
                            writer.write(inter, n * 2)
                        }
                    }, { f -> progress(((done + f * clip.length) / total).toFloat()) }, { job?.isActive == false })
                } finally {
                    writer.close()
                }
                if (finished) tmp.renameTo(target) else tmp.delete()
            }
            done += clip.length
        }
        progress(1f)
        ok
    }

    /** Render keys still used by [project] (everything else in the cache can go). */
    fun usedRenderKeys(project: EditProject): Set<String> =
        project.tracks.flatMap { it.clips }.filter { it.process.needsRender }.map { EditJobs.renderKey(it) }.toSet()
}

/**
 * Plays an edit. The mix is rebuilt whenever the edit changes ([update]) and continues from the same
 * position, so changes are heard straight away while playing.
 */
class LiveEditSource(private val audio: EditAudio, project: EditProject) : PlaybackSource {
    private val lock = Any()
    private var mixer: EditMixer = audio.mixer(project)
    override val channels = 2
    override val totalSamples: Long get() = synchronized(lock) { mixer.totalFrames }

    /** Level of the last block, left and right (for the master meter). */
    val lastPeak: FloatArray get() = mixer.lastPeak

    fun update(project: EditProject, masterOverride: List<EffectSpec>? = null) {
        val fresh = audio.mixer(project, masterOverride = masterOverride)
        val old = synchronized(lock) {
            val pos = mixer.currentPosition
            fresh.seek(pos)
            val previous = mixer
            mixer = fresh
            previous
        }
        runCatching { old.close() }
    }

    override fun seek(samples: Long) = synchronized(lock) { mixer.seek(samples) }

    override fun read(dest: FloatArray, frames: Int): Int = synchronized(lock) { mixer.read(dest, frames) }

    override fun close() = synchronized(lock) { mixer.close() }
}
