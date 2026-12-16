package io.github.tankimprio.audioproduction.data

import androidx.room.withTransaction
import io.github.tankimprio.audioproduction.audio.SceneCleaner
import io.github.tankimprio.audioproduction.data.db.StudioDatabase
import io.github.tankimprio.audioproduction.data.db.TakeEntity
import io.github.tankimprio.audioproduction.data.db.VoiceProfileEntity
import io.github.tankimprio.audioproduction.domain.audio.AutoArranger
import io.github.tankimprio.audioproduction.domain.audio.ClipTrim
import io.github.tankimprio.audioproduction.domain.audio.GapRules
import io.github.tankimprio.audioproduction.domain.audio.OffsetRules
import io.github.tankimprio.audioproduction.domain.audio.SampleFormat
import io.github.tankimprio.audioproduction.domain.audio.StudioAudio
import io.github.tankimprio.audioproduction.domain.audio.TakeReport
import io.github.tankimprio.audioproduction.domain.audio.VoicePreset
import io.github.tankimprio.audioproduction.domain.audio.VoiceProfile
import io.github.tankimprio.audioproduction.domain.audio.WavFileReader
import io.github.tankimprio.audioproduction.domain.audio.analyzeWav
import io.github.tankimprio.audioproduction.domain.project.DialogueMode
import io.github.tankimprio.audioproduction.domain.project.TakeNumbering
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Properties
import java.util.UUID

enum class TakeSource(val storageId: String) {
    RECORDED("recorded"), IMPORTED("imported"), RECOVERED("recovered");

    companion object {
        fun fromStorageId(id: String) = entries.firstOrNull { it.storageId == id } ?: RECORDED
    }
}

data class Take(
    val id: String,
    val dialogueId: String,
    val characterId: String,
    val number: Int,
    val file: File,
    val lengthSamples: Long,
    val peakDb: Double,
    val noiseDb: Double,
    val speechDb: Double,
    val clippedSamples: Long,
    val speechStart: Long,
    val speechEnd: Long,
    val selected: Boolean,
    val source: TakeSource,
    val inputSource: String,
    val createdAt: Long,
    /** The user's trim of this take on the timeline (none by default). */
    val trim: ClipTrim = ClipTrim(),
) {
    val report: TakeReport
        get() = TakeReport(lengthSamples, peakDb, clippedSamples, noiseDb, speechDb, speechStart, speechEnd)
}

/** One speaker's place in one dialogue, with its takes and timeline settings. */
data class SpeakerSlot(
    val dialogueId: String,
    val character: StudioCharacter,
    val volumeDb: Double,
    val pan: Double,
    val offsetMs: Long,
    val takes: List<Take>,
) {
    val selected: Take? get() = takes.firstOrNull { it.selected }
    val clipId: String get() = "$dialogueId/${character.id}"
}

data class TimelineDialogue(
    val id: String,
    val position: Int,
    val mode: DialogueMode,
    val script: String,
    val speakers: List<SpeakerSlot>,
)

/** Everything the scene dashboard, recording studio and timeline need about one scene. */
data class SceneTimeline(
    val scene: Scene,
    val projectName: String,
    val dialogues: List<TimelineDialogue>,
    val characters: List<StudioCharacter>,
    val voices: Map<String, VoiceProfile>,
    /** The scene's room tone and noise-removal strength (used by preview, Confirm and export). */
    val roomTone: SceneRoomTone = SceneRoomTone(),
) {
    val slots: List<SpeakerSlot> = dialogues.flatMap { it.speakers }
    val requiredTakes: Int get() = slots.size
    val recordedTakes: Int get() = slots.count { it.selected != null }
    val missing: List<SpeakerSlot> get() = slots.filter { it.selected == null }
    val isComplete: Boolean get() = slots.isNotEmpty() && missing.isEmpty()

    /** Characters in order of first appearance: one lane each on the timeline. */
    val lanes: List<StudioCharacter> = slots.map { it.character }.distinctBy { it.id }

    /** The automatic arrangement of the selected takes (blueprint Part 10). */
    val arrangement: AutoArranger.Result = AutoArranger.arrange(
        dialogues.map { dialogue ->
            dialogue.speakers.mapNotNull { slot ->
                slot.selected?.let { take ->
                    AutoArranger.ClipInput(
                        id = slot.clipId,
                        lengthSamples = ProjectRepositoryLengths.used(take, scene.trimSilence),
                        offsetSamples = if (dialogue.mode == DialogueMode.SIMULTANEOUS) StudioAudio.msToSamples(slot.offsetMs) else 0,
                    )
                }
            }
        },
        StudioAudio.msToSamples(scene.gapMs),
    )

    fun voiceOf(characterId: String): VoiceProfile = voices[characterId] ?: VoiceProfile()

    /** The same timeline with the user's clip trims (by take id) on its takes. */
    fun withTrims(trims: Map<String, ClipTrim>): SceneTimeline = copy(
        dialogues = dialogues.map { dialogue ->
            dialogue.copy(
                speakers = dialogue.speakers.map { slot ->
                    slot.copy(takes = slot.takes.map { take -> trims[take.id]?.let { take.copy(trim = it) } ?: take })
                },
            )
        },
    )
}

/** Clip trims of a scene, in the scene's folder (take id = "start,end" in samples). */
private const val TRIMS_NAME = "trims.properties"

/**
 * Shared length rule (trimming is applied on the timeline only; the file is untouched). A take the user
 * trimmed by hand uses that trim; otherwise the scene's automatic silence trimming applies when it is on.
 */
object ProjectRepositoryLengths {
    fun used(take: Take, trim: Boolean): Long = when {
        take.trim.isSet -> take.trim.keptLength(take.lengthSamples)
        trim -> (take.speechEnd - take.speechStart).coerceAtLeast(0)
        else -> take.lengthSamples
    }

    fun firstSample(take: Take, trim: Boolean): Long = when {
        take.trim.isSet -> take.trim.start
        trim -> take.speechStart
        else -> 0L
    }

    /** The trim the timeline shows for [take] now (the automatic one when the user has not trimmed it). */
    fun shownTrim(take: Take, trim: Boolean): ClipTrim = when {
        take.trim.isSet -> take.trim
        trim -> ClipTrim.coerce(take.speechStart, take.lengthSamples - take.speechEnd, take.lengthSamples)
        else -> ClipTrim()
    }
}

/** Where a new take is written while it is being recorded or imported. */
data class TakeTarget(
    val takeId: String,
    val projectId: String,
    val sceneId: String,
    val dialogueId: String,
    val characterId: String,
    val number: Int,
    val partFile: File,
    val metaFile: File,
    val finalFile: File,
)

/**
 * Takes, timeline settings, voice profiles and the confirmed scene render (blueprint Parts 09, 10, 17).
 * A take file is written once and never changed; deleting is always the user's explicit choice.
 */
class TakeRepository(
    private val database: StudioDatabase,
    private val files: StudioFiles,
    private val projects: ProjectRepository,
    private val roomTones: RoomToneRepository,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dao = database.projectDao()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun timeline(sceneId: String): Flow<SceneTimeline?> =
        dao.observeScene(sceneId).map { it?.projectId }.distinctUntilChanged().flatMapLatest { projectId ->
            if (projectId == null) {
                flowOf(null)
            } else {
                combine(
                    projects.scene(sceneId),
                    dao.observeDialogues(sceneId),
                    dao.observeSpeakersForScene(sceneId),
                    dao.observeTakesForScene(sceneId),
                    projects.characters(projectId),
                ) { scene, dialogues, speakers, takes, characters ->
                    if (scene == null) return@combine null
                    val byId = characters.associateBy { it.id }
                    val takesBySlot = takes.groupBy { it.dialogueId to it.characterId }
                    val speakersByDialogue = speakers.groupBy { it.dialogueId }
                    val timelineDialogues = dialogues.mapIndexed { index, dialogue ->
                        TimelineDialogue(
                            id = dialogue.id,
                            position = index,
                            mode = DialogueMode.fromStorageId(dialogue.mode),
                            script = dialogue.script,
                            speakers = speakersByDialogue[dialogue.id].orEmpty().sortedBy { it.position }.mapNotNull { speaker ->
                                val character = byId[speaker.characterId] ?: return@mapNotNull null
                                SpeakerSlot(
                                    dialogueId = dialogue.id,
                                    character = character,
                                    volumeDb = speaker.volumeDb,
                                    pan = speaker.pan,
                                    offsetMs = speaker.offsetMs,
                                    takes = takesBySlot[dialogue.id to speaker.characterId].orEmpty().map { it.toTake(scene) },
                                )
                            },
                        )
                    }
                    Triple(scene, timelineDialogues, characters)
                }.combine(dao.observeVoiceProfilesForProject(projectId)) { parts, profiles ->
                    parts?.let { it to profiles.associate { p -> p.characterId to p.toProfile() } }
                }.combine(dao.observeProject(projectId)) { parts, project ->
                    parts?.let { (triple, voices) ->
                        SceneTimeline(triple.first, project?.name.orEmpty(), triple.second, triple.third, voices)
                    }
                }.combine(roomTones.roomTone(projectId, sceneId)) { timeline, roomTone ->
                    timeline?.copy(roomTone = roomTone)
                }.combine(trims(projectId, sceneId)) { timeline, trims ->
                    if (timeline == null || trims.isEmpty()) timeline else timeline.withTrims(trims)
                }
            }
        }

    private fun TakeEntity.toTake(scene: Scene) = Take(
        id = id,
        dialogueId = dialogueId,
        characterId = characterId,
        number = number,
        file = files.take(scene.projectId, scene.id, fileName),
        lengthSamples = lengthSamples,
        peakDb = peakDb,
        noiseDb = noiseDb,
        speechDb = speechDb,
        clippedSamples = clippedSamples,
        speechStart = speechStart,
        speechEnd = speechEnd,
        selected = selected,
        source = TakeSource.fromStorageId(source),
        inputSource = inputSource,
        createdAt = createdAt,
    )

    // ---- New takes ----

    /** Reserves the next take number and file names for a recording or import. */
    suspend fun newTarget(sceneId: String, dialogueId: String, characterId: String): TakeTarget? {
        val scene = dao.getScene(sceneId) ?: return null
        val number = TakeNumbering.next(listOf(dao.maxTakeNumber(dialogueId, characterId)))
        val takeId = UUID.randomUUID().toString()
        val dir = files.takesDir(scene.projectId, sceneId)
        withContext(Dispatchers.IO) { dir.mkdirs() }
        return TakeTarget(
            takeId = takeId,
            projectId = scene.projectId,
            sceneId = sceneId,
            dialogueId = dialogueId,
            characterId = characterId,
            number = number,
            partFile = File(dir, "$takeId.wav${StudioFiles.PARTIAL_SUFFIX}"),
            metaFile = File(dir, "$takeId${StudioFiles.META_SUFFIX}"),
            finalFile = File(dir, "$takeId.wav"),
        )
    }

    /** Written before recording starts, so a take interrupted by a crash can be recovered on the next start. */
    suspend fun writeMeta(target: TakeTarget, format: SampleFormat, inputSource: String, source: TakeSource) =
        withContext(Dispatchers.IO) {
            val props = Properties().apply {
                setProperty("dialogueId", target.dialogueId)
                setProperty("characterId", target.characterId)
                setProperty("format", format.name)
                setProperty("inputSource", inputSource)
                setProperty("source", source.storageId)
            }
            target.metaFile.outputStream().use { props.store(it, null) }
        }

    /**
     * Finishes a take: the partial file becomes the final file and the take is saved and selected
     * (the newest take is the chosen one until the user picks another).
     */
    suspend fun saveTake(
        target: TakeTarget,
        report: TakeReport,
        format: SampleFormat,
        inputSource: String,
        source: TakeSource,
    ): Boolean {
        val moved = withContext(Dispatchers.IO) {
            target.partFile.renameTo(target.finalFile).also { if (it) target.metaFile.delete() }
        }
        if (!moved) return false
        val saved = database.withTransaction<Boolean> {
            if (dao.getDialogue(target.dialogueId) == null || dao.getCharacter(target.characterId) == null) {
                return@withTransaction false
            }
            dao.insertTake(
                TakeEntity(
                    id = target.takeId,
                    dialogueId = target.dialogueId,
                    characterId = target.characterId,
                    number = target.number,
                    fileName = target.finalFile.name,
                    sampleRate = StudioAudio.SAMPLE_RATE,
                    format = format.name,
                    lengthSamples = report.lengthSamples,
                    peakDb = report.peakDb,
                    noiseDb = report.noiseFloorDb,
                    speechDb = report.speechLevelDb,
                    clippedSamples = report.clippedSamples,
                    speechStart = report.speechStart,
                    speechEnd = report.speechEnd,
                    selected = false,
                    source = source.storageId,
                    inputSource = inputSource,
                    createdAt = clock(),
                ),
            )
            dao.selectTake(target.dialogueId, target.characterId, target.takeId)
            changed(target.sceneId)
            true
        }
        if (!saved) withContext(Dispatchers.IO) { target.finalFile.delete() }
        return saved
    }

    /** Throws away an unfinished take (recording cancelled or too short to keep). */
    suspend fun discard(target: TakeTarget) = withContext(Dispatchers.IO) {
        target.partFile.delete()
        target.metaFile.delete()
    }

    // ---- Choosing and deleting takes ----

    suspend fun selectTake(sceneId: String, take: Take) = database.withTransaction<Unit> {
        dao.selectTake(take.dialogueId, take.characterId, take.id)
        changed(sceneId)
    }

    /** Deletes a take and its file (the user confirmed). If it was the chosen take, the newest remaining one is chosen. */
    suspend fun deleteTake(sceneId: String, take: Take) {
        database.withTransaction<Unit> {
            dao.deleteTake(take.id)
            if (take.selected) {
                dao.getTakesForSpeaker(take.dialogueId, take.characterId).maxByOrNull { it.number }?.let {
                    dao.selectTake(take.dialogueId, take.characterId, it.id)
                }
            }
            changed(sceneId)
        }
        withContext(Dispatchers.IO) { take.file.delete() }
    }

    // ---- Timeline settings ----

    suspend fun updateClip(sceneId: String, dialogueId: String, characterId: String, volumeDb: Double, pan: Double, offsetMs: Long) =
        database.withTransaction<Unit> {
            dao.updateSpeakerClip(dialogueId, characterId, volumeDb.coerceIn(-24.0, 12.0), pan.coerceIn(-1.0, 1.0), OffsetRules.clamp(offsetMs))
            changed(sceneId)
        }

    suspend fun setGap(sceneId: String, gapMs: Long) = database.withTransaction<Unit> {
        val scene = dao.getScene(sceneId) ?: return@withTransaction
        dao.updateScene(scene.copy(gapMs = GapRules.clamp(gapMs)))
        changed(sceneId)
    }

    suspend fun setTrimSilence(sceneId: String, trim: Boolean) = database.withTransaction<Unit> {
        val scene = dao.getScene(sceneId) ?: return@withTransaction
        dao.updateScene(scene.copy(trimSilence = trim))
        changed(sceneId)
    }

    // ---- Clip trims (stored in a small file per scene, like the room tone: no database change) ----

    private val trimChanges = MutableStateFlow(0L)

    private fun trims(projectId: String, sceneId: String): Flow<Map<String, ClipTrim>> =
        trimChanges.map { readTrims(projectId, sceneId) }.distinctUntilChanged().flowOn(Dispatchers.IO)

    /** Sets the trim of one take on the timeline ([ClipTrim] with zeros = the whole take again). */
    suspend fun setTrim(sceneId: String, take: Take, trim: ClipTrim) {
        val scene = dao.getScene(sceneId) ?: return
        val valid = ClipTrim.coerce(trim.start, trim.end, take.lengthSamples)
        val changedTrim = withContext(Dispatchers.IO) {
            val all = readTrims(scene.projectId, sceneId).toMutableMap()
            val before = all[take.id] ?: ClipTrim()
            if (before == valid) return@withContext false
            if (valid.isSet) all[take.id] = valid else all.remove(take.id)
            writeTrims(scene.projectId, sceneId, all)
            true
        }
        if (!changedTrim) return
        database.withTransaction { changed(sceneId) }
        trimChanges.update { it + 1 }
    }

    private fun readTrims(projectId: String, sceneId: String): Map<String, ClipTrim> {
        val file = File(files.sceneDir(projectId, sceneId), TRIMS_NAME)
        if (!file.isFile) return emptyMap()
        val props = Properties()
        runCatching { file.inputStream().use { props.load(it) } }
        return props.stringPropertyNames().mapNotNull { id -> ClipTrim.parse(props.getProperty(id))?.let { id to it } }.toMap()
    }

    private fun writeTrims(projectId: String, sceneId: String, trims: Map<String, ClipTrim>) {
        val folder = files.sceneDir(projectId, sceneId).apply { mkdirs() }
        val props = Properties().apply { trims.forEach { (id, t) -> setProperty(id, t.format()) } }
        // Written to a temporary file first, so a crash never leaves half a file.
        val temp = File(folder, "$TRIMS_NAME.tmp")
        temp.outputStream().use { props.store(it, null) }
        val target = File(folder, TRIMS_NAME)
        if (!temp.renameTo(target)) {
            target.delete()
            temp.renameTo(target)
        }
    }

    /** Anything that changes the mix makes a confirmed scene "In progress" again until it is confirmed anew. */
    private suspend fun changed(sceneId: String) {
        dao.unconfirmScene(sceneId)
        dao.getScene(sceneId)?.let { dao.touchProject(it.projectId, clock()) }
    }

    // ---- Confirmed scene ----

    /** Stores the rendered scene file (blueprint Part 10 "Confirm-এ final scene render") and marks it Completed. */
    suspend fun confirmScene(sceneId: String, renderFile: File, samples: Long) {
        val old = database.withTransaction<String?> {
            val scene = dao.getScene(sceneId) ?: return@withTransaction null
            val now = clock()
            dao.updateScene(scene.copy(confirmed = true, renderFile = renderFile.name, renderSamples = samples, renderedAt = now, updatedAt = now))
            dao.touchProject(scene.projectId, now)
            scene.renderFile?.takeIf { it != renderFile.name }?.let { files.render(scene.projectId, sceneId, it) }?.path
        }
        old?.let { withContext(Dispatchers.IO) { File(it).delete() } }
    }

    // ---- Voice profiles ----

    fun voiceProfile(characterId: String): Flow<VoiceProfile> =
        dao.observeVoiceProfile(characterId).map { it?.toProfile() ?: VoiceProfile() }

    /** Every character's saved voice settings in a project (characters without any use Natural). */
    fun voiceProfiles(projectId: String): Flow<Map<String, VoiceProfile>> =
        dao.observeVoiceProfilesForProject(projectId).map { list -> list.associate { it.characterId to it.toProfile() } }

    suspend fun saveVoiceProfile(characterId: String, profile: VoiceProfile) = database.withTransaction<Unit> {
        val p = profile.clamped()
        dao.upsertVoiceProfile(
            VoiceProfileEntity(characterId, p.preset.storageId, p.gainDb, p.bassDb, p.midDb, p.trebleDb, clock()),
        )
        dao.unconfirmScenesWithCharacter(characterId)
        dao.getCharacter(characterId)?.let { dao.touchProject(it.projectId, clock()) }
    }

    /** The chosen (or newest) take of a character, to preview the voice settings on. */
    suspend fun previewTake(characterId: String): File? {
        val row = dao.getPreviewTake(characterId) ?: return null
        return files.take(row.projectId, row.sceneId, row.take.fileName).takeIf { it.isFile }
    }

    private fun VoiceProfileEntity.toProfile() =
        VoiceProfile(VoicePreset.fromStorageId(preset), gainDb, bassDb, midDb, trebleDb)

    // ---- Start-up housekeeping (blueprint Part 17 "Autosave & recovery") ----

    /**
     * Recovers takes interrupted by a crash or power loss (the file is valid up to the last saved second),
     * then removes files that no longer belong to anything. Never deletes a file that a take still uses.
     * @return how many takes were recovered.
     */
    suspend fun recoverAndClean(): Int = withContext(Dispatchers.IO) {
        var recovered = 0
        for (projectDir in files.allProjectDirs()) {
            val scenesDir = File(projectDir, "scenes")
            for (sceneDir in scenesDir.listFiles()?.filter { it.isDirectory }.orEmpty()) {
                val takesDir = File(sceneDir, "takes")
                // A take still being written (modified in the last 30 s) is left alone.
                val settled = System.currentTimeMillis() - 30_000
                for (part in takesDir.listFiles { f -> f.name.endsWith(StudioFiles.PARTIAL_SUFFIX) && f.lastModified() < settled }.orEmpty()) {
                    if (recoverPart(projectDir.name, sceneDir.name, part)) recovered++
                }
            }
        }
        cleanOrphans()
        recovered
    }

    private suspend fun recoverPart(projectId: String, sceneId: String, part: File): Boolean {
        val takeId = part.name.removeSuffix(StudioFiles.PARTIAL_SUFFIX).removeSuffix(".wav")
        val meta = File(part.parentFile, "$takeId${StudioFiles.META_SUFFIX}")
        val props = Properties()
        if (meta.isFile) meta.inputStream().use { props.load(it) }
        val dialogueId = props.getProperty("dialogueId")
        val characterId = props.getProperty("characterId")
        val report = WavFileReader.open(part)?.use { reader -> analyzeWav(reader).takeIf { reader.length > 0 } }
        if (dialogueId == null || characterId == null || report == null || report.lengthSamples < StudioAudio.SAMPLE_RATE / 4) {
            part.delete()
            meta.delete()
            return false
        }
        val format = runCatching { SampleFormat.valueOf(props.getProperty("format", "FLOAT_32")) }.getOrDefault(SampleFormat.FLOAT_32)
        val number = TakeNumbering.next(listOf(dao.maxTakeNumber(dialogueId, characterId)))
        val target = TakeTarget(
            takeId = takeId,
            projectId = projectId,
            sceneId = sceneId,
            dialogueId = dialogueId,
            characterId = characterId,
            number = number,
            partFile = part,
            metaFile = meta,
            finalFile = File(part.parentFile, "$takeId.wav"),
        )
        return saveTake(target, report, format, props.getProperty("inputSource", ""), TakeSource.RECOVERED)
    }

    private suspend fun cleanOrphans() {
        val projectIds = dao.getProjects().map { it.id }.toSet()
        val locations = dao.getAllTakeLocations()
        val takeFiles = locations.map { files.take(it.projectId, it.sceneId, it.take.fileName).path }.toSet()
        val takeIds = locations.map { it.take.id }.toSet()
        for (projectDir in files.allProjectDirs()) {
            if (projectDir.name !in projectIds) {
                projectDir.deleteRecursively()
                continue
            }
            val scenesDir = File(projectDir, "scenes")
            for (sceneDir in scenesDir.listFiles()?.filter { it.isDirectory }.orEmpty()) {
                val scene = dao.getScene(sceneDir.name)
                if (scene == null) {
                    sceneDir.deleteRecursively()
                    continue
                }
                val settled = System.currentTimeMillis() - 60_000
                File(sceneDir, "takes").listFiles { f -> f.name.endsWith(".wav") }.orEmpty()
                    .filter { it.path !in takeFiles && it.lastModified() < settled }
                    .forEach { it.delete() }
                File(sceneDir, "render").listFiles().orEmpty()
                    .filter { it.name != scene.renderFile }
                    .forEach { it.delete() }
                // Cleaned copies of deleted takes, and room tones whose recording was cut off.
                File(sceneDir, "clean").listFiles().orEmpty()
                    .filter { it.lastModified() < settled && SceneCleaner.takeIdOf(it.name) !in takeIds }
                    .forEach { it.delete() }
                File(sceneDir, "roomtone").listFiles { f -> f.name.endsWith(StudioFiles.PARTIAL_SUFFIX) || f.name.endsWith(".tmp") }.orEmpty()
                    .filter { it.lastModified() < settled }
                    .forEach { it.delete() }
            }
        }
        val settledCache = System.currentTimeMillis() - 10 * 60_000
        files.cacheDir.listFiles().orEmpty().filter { it.lastModified() < settledCache }.forEach { it.deleteRecursively() }
    }
}
