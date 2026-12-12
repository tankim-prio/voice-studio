package io.github.tankimprio.audioproduction.data

import io.github.tankimprio.audioproduction.data.db.StudioDatabase
import io.github.tankimprio.audioproduction.domain.audio.Decibels
import io.github.tankimprio.audioproduction.domain.audio.NoiseCleanLevel
import io.github.tankimprio.audioproduction.domain.audio.StudioAudio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Properties

/** Whether a scene has its room tone. */
enum class RoomToneState(val storageId: String) {
    /** Not recorded yet: the user is asked for it before the first take of the scene. */
    NOT_RECORDED("none"),
    RECORDED("recorded"),

    /** The user chose to go on without it: no automatic noise removal for this scene. */
    SKIPPED("skipped"),
    ;

    companion object {
        fun fromStorageId(id: String?) = entries.firstOrNull { it.storageId == id } ?: NOT_RECORDED
    }
}

/** A scene's room tone and how strongly its background noise is removed from the takes. */
data class SceneRoomTone(
    val state: RoomToneState = RoomToneState.NOT_RECORDED,
    val file: File? = null,
    val lengthSamples: Long = 0,
    /** Average level of the room tone (how noisy the room is), dBFS. */
    val noiseDb: Double = Decibels.SILENCE_DB,
    val level: NoiseCleanLevel = NoiseCleanLevel.DEFAULT,
    /** When it was recorded: part of the cleaned takes' names, so a new room tone never reuses old ones. */
    val recordedAt: Long = 0,
) {
    val needsCapture: Boolean get() = state == RoomToneState.NOT_RECORDED
    val seconds: Int get() = ((lengthSamples + StudioAudio.SAMPLE_RATE / 2) / StudioAudio.SAMPLE_RATE).toInt()

    /** True when the takes of the scene are cleaned with this room tone. */
    val cleans: Boolean get() = state == RoomToneState.RECORDED && level != NoiseCleanLevel.OFF && file != null
}

/**
 * Stores each scene's room tone next to its takes (blueprint Part 17 folder layout):
 *
 *     scenes/<sceneId>/roomtone/room-tone.wav          (the recording, never changed)
 *     scenes/<sceneId>/roomtone/room-tone.properties   (state, level, noise level)
 *
 * Kept in files rather than the database, so no database migration is needed; deleting a scene deletes
 * its folder and with it the room tone. Any change makes a confirmed scene "In progress" again, because
 * the mix it would give is different.
 */
class RoomToneRepository(
    database: StudioDatabase,
    private val files: StudioFiles,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dao = database.projectDao()

    /** Bumped on every change, so every open screen reads the new state. */
    private val changes = MutableStateFlow(0L)

    fun roomTone(projectId: String, sceneId: String): Flow<SceneRoomTone> =
        changes.map { read(projectId, sceneId) }.distinctUntilChanged().flowOn(Dispatchers.IO)

    suspend fun get(sceneId: String): SceneRoomTone {
        val scene = dao.getScene(sceneId) ?: return SceneRoomTone()
        return withContext(Dispatchers.IO) { read(scene.projectId, sceneId) }
    }

    /** Where a new room tone is recorded; it only replaces the current one once it is complete. */
    suspend fun captureFile(sceneId: String): File? {
        val scene = dao.getScene(sceneId) ?: return null
        return withContext(Dispatchers.IO) {
            dir(scene.projectId, sceneId).apply { mkdirs() }.let { File(it, "$WAV_NAME${StudioFiles.PARTIAL_SUFFIX}") }
        }
    }

    /** Keeps a finished recording as the scene's room tone (the level setting is kept). */
    suspend fun save(sceneId: String, recorded: File, lengthSamples: Long, noiseDb: Double): Boolean {
        val scene = dao.getScene(sceneId) ?: return false
        val ok = withContext(Dispatchers.IO) {
            val target = File(dir(scene.projectId, sceneId), WAV_NAME)
            target.delete()
            if (!recorded.renameTo(target)) return@withContext false
            val old = read(scene.projectId, sceneId)
            write(scene.projectId, sceneId, old.copy(state = RoomToneState.RECORDED, lengthSamples = lengthSamples, noiseDb = noiseDb, recordedAt = clock()))
            true
        }
        if (ok) changed(sceneId, scene.projectId)
        return ok
    }

    /** The user goes on without a room tone. A room tone recorded earlier is kept. */
    suspend fun skip(sceneId: String) {
        val scene = dao.getScene(sceneId) ?: return
        withContext(Dispatchers.IO) {
            val current = read(scene.projectId, sceneId)
            if (current.state == RoomToneState.NOT_RECORDED) write(scene.projectId, sceneId, current.copy(state = RoomToneState.SKIPPED))
        }
        changes.update { it + 1 }
    }

    suspend fun setLevel(sceneId: String, level: NoiseCleanLevel) {
        val scene = dao.getScene(sceneId) ?: return
        val changedMix = withContext(Dispatchers.IO) {
            val current = read(scene.projectId, sceneId)
            if (current.level == level) return@withContext false
            write(scene.projectId, sceneId, current.copy(level = level))
            current.state == RoomToneState.RECORDED
        }
        if (changedMix) changed(sceneId, scene.projectId) else changes.update { it + 1 }
    }

    /** Throws away an unfinished recording. */
    suspend fun discard(file: File) = withContext(Dispatchers.IO) { file.delete() }

    private suspend fun changed(sceneId: String, projectId: String) {
        dao.unconfirmScene(sceneId)
        dao.touchProject(projectId, clock())
        changes.update { it + 1 }
    }

    private fun dir(projectId: String, sceneId: String) = files.roomToneDir(projectId, sceneId)

    private fun read(projectId: String, sceneId: String): SceneRoomTone {
        val folder = dir(projectId, sceneId)
        val propsFile = File(folder, PROPS_NAME)
        if (!propsFile.isFile) return SceneRoomTone()
        val props = Properties()
        runCatching { propsFile.inputStream().use { props.load(it) } }
        val state = RoomToneState.fromStorageId(props.getProperty(KEY_STATE))
        val wav = File(folder, WAV_NAME).takeIf { it.isFile }
        return SceneRoomTone(
            // A recorded room tone whose file is gone (should not happen) is treated as not recorded.
            state = if (state == RoomToneState.RECORDED && wav == null) RoomToneState.NOT_RECORDED else state,
            file = wav.takeIf { state == RoomToneState.RECORDED },
            lengthSamples = props.getProperty(KEY_LENGTH)?.toLongOrNull() ?: 0,
            noiseDb = props.getProperty(KEY_NOISE)?.toDoubleOrNull() ?: Decibels.SILENCE_DB,
            level = NoiseCleanLevel.fromStorageId(props.getProperty(KEY_LEVEL)),
            recordedAt = props.getProperty(KEY_AT)?.toLongOrNull() ?: 0,
        )
    }

    private fun write(projectId: String, sceneId: String, tone: SceneRoomTone) {
        val folder = dir(projectId, sceneId).apply { mkdirs() }
        val props = Properties().apply {
            setProperty(KEY_STATE, tone.state.storageId)
            setProperty(KEY_LENGTH, tone.lengthSamples.toString())
            setProperty(KEY_NOISE, tone.noiseDb.toString())
            setProperty(KEY_LEVEL, tone.level.storageId)
            setProperty(KEY_AT, tone.recordedAt.toString())
        }
        // Written to a temporary file first, so a crash never leaves half a settings file.
        val temp = File(folder, "$PROPS_NAME.tmp")
        temp.outputStream().use { props.store(it, null) }
        if (!temp.renameTo(File(folder, PROPS_NAME))) {
            File(folder, PROPS_NAME).delete()
            temp.renameTo(File(folder, PROPS_NAME))
        }
    }

    private companion object {
        const val WAV_NAME = "room-tone.wav"
        const val PROPS_NAME = "room-tone.properties"
        const val KEY_STATE = "state"
        const val KEY_LENGTH = "lengthSamples"
        const val KEY_NOISE = "noiseDb"
        const val KEY_LEVEL = "level"
        const val KEY_AT = "recordedAt"
    }
}
