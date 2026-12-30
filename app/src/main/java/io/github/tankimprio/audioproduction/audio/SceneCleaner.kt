package io.github.tankimprio.audioproduction.audio

import io.github.tankimprio.audioproduction.data.SceneRoomTone
import io.github.tankimprio.audioproduction.data.SceneTimeline
import io.github.tankimprio.audioproduction.data.StudioFiles
import io.github.tankimprio.audioproduction.data.Take
import io.github.tankimprio.audioproduction.domain.audio.RoomTone
import io.github.tankimprio.audioproduction.domain.audio.SampleFormat
import io.github.tankimprio.audioproduction.domain.audio.StudioAudio
import io.github.tankimprio.audioproduction.domain.audio.WavFileReader
import io.github.tankimprio.audioproduction.domain.audio.WavFileWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext

/**
 * Removes the room's background noise from a scene's chosen takes, using the scene's room tone.
 *
 * The original takes are never touched (CLAUDE.md §4): each cleaned take is a separate file in the scene's
 * `clean/` folder, named after the take, the room tone and the strength, so it is made once and reused by
 * preview, Confirm and export alike ("what you hear is what you export"). A new room tone or strength
 * gives new names; the old files are removed.
 */
class SceneCleaner(private val files: StudioFiles) {
    private val lock = Mutex()

    /** The last noise profile read, so it is not read again for every take and every preview. */
    private var cachedProfile: Pair<String, FloatArray>? = null

    /**
     * The [timeline] with every chosen take replaced by its cleaned copy (made now where missing), with the
     * automatic volume of each measured. Takes stay as they are when the scene has no room tone or noise
     * removal is off. A take that cannot be
     * cleaned keeps its original file, so a problem here never loses audio.
     *
     * @param progress 0…1 while takes are being cleaned (not called when all are ready).
     */
    suspend fun prepare(timeline: SceneTimeline, progress: (Float) -> Unit = {}): SceneTimeline {
        val ready = clean(timeline, progress)
        // Measured here, away from the main thread, so opening the scene for playback is instant.
        withContext(Dispatchers.Default) {
            ready.slots.mapNotNull { it.selected }.forEach {
                coroutineContext.ensureActive()
                TakeLevels.gainDb(it.file)
            }
        }
        return ready
    }

    private suspend fun clean(timeline: SceneTimeline, progress: (Float) -> Unit): SceneTimeline {
        val tone = timeline.roomTone
        if (!tone.cleans) return timeline
        val scene = timeline.scene
        val cleaned: Map<String, File> = lock.withLock {
            withContext(Dispatchers.IO) {
                val profile = profileOf(tone) ?: return@withContext emptyMap<String, File>()
                val dir = files.cleanDir(scene.projectId, scene.id).apply { mkdirs() }
                val key = keyOf(tone)
                val chosen = timeline.slots.mapNotNull { it.selected }
                val missing = chosen.filter { !cleanFile(dir, it, key).isFile }
                val done = HashMap<String, File>()
                var finished = 0
                for (take in chosen) {
                    coroutineContext.ensureActive()
                    val target = cleanFile(dir, take, key)
                    if (!target.isFile) {
                        val share = 1f / missing.size
                        val start = finished * share
                        if (cleanTake(take.file, target, profile, tone) { progress(start + it * share) }) finished++
                    }
                    if (target.isFile) done[take.id] = target
                }
                removeStale(dir, key)
                done
            }
        }
        if (cleaned.isEmpty()) return timeline
        return timeline.copy(
            dialogues = timeline.dialogues.map { dialogue ->
                dialogue.copy(
                    speakers = dialogue.speakers.map { slot ->
                        slot.copy(takes = slot.takes.map { take -> cleaned[take.id]?.let { take.copy(file = it) } ?: take })
                    },
                )
            },
        )
    }

    private suspend fun cleanTake(source: File, target: File, profile: FloatArray, tone: SceneRoomTone, progress: (Float) -> Unit): Boolean {
        val reader = WavFileReader.open(source) ?: return false
        val part = File(target.parentFile, target.name + StudioFiles.PARTIAL_SUFFIX)
        val context = coroutineContext
        val ok = runCatching {
            reader.use {
                WavFileWriter(part, StudioAudio.SAMPLE_RATE, 1, SampleFormat.FLOAT_32).use { writer ->
                    RoomTone.clean(
                        source = reader,
                        profile = profile,
                        level = tone.level,
                        sink = { buf, n -> writer.write(buf, n) },
                        progress = progress,
                        cancelled = { !context.isActive },
                    )
                }
            }
        }.getOrDefault(false)
        return if (ok && part.renameTo(target)) {
            true
        } else {
            part.delete()
            false
        }
    }

    private fun profileOf(tone: SceneRoomTone): FloatArray? {
        val file = tone.file ?: return null
        val id = "${file.path}@${tone.recordedAt}"
        cachedProfile?.takeIf { it.first == id }?.let { return it.second }
        val samples = WavFileReader.open(file)?.use { reader ->
            val n = reader.length.coerceAtMost(MAX_ROOM_TONE_SAMPLES).toInt()
            FloatArray(n).also { reader.read(0, it, n) }
        } ?: return null
        val profile = RoomTone.profile(samples, StudioAudio.SAMPLE_RATE) ?: return null
        cachedProfile = id to profile
        return profile
    }

    /** Cleaned files made with another room tone or strength are no longer used. */
    private fun removeStale(dir: File, key: String) {
        dir.listFiles().orEmpty().filter { !it.name.endsWith("_$key.wav") }.forEach { it.delete() }
    }

    private fun cleanFile(dir: File, take: Take, key: String) = File(dir, "${take.id}_$key.wav")

    private fun keyOf(tone: SceneRoomTone) = "${tone.recordedAt}-${tone.level.storageId}"

    companion object {
        /** A room tone longer than this (one minute) is only read up to here. */
        private const val MAX_ROOM_TONE_SAMPLES = 60L * StudioAudio.SAMPLE_RATE

        /** The take id a cleaned file belongs to (for housekeeping). */
        fun takeIdOf(cleanFileName: String): String = cleanFileName.substringBefore('_')
    }
}
