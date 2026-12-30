package io.github.tankimprio.audioproduction.data

import androidx.room.withTransaction
import io.github.tankimprio.audioproduction.data.db.CharacterEntity
import io.github.tankimprio.audioproduction.data.db.DialogueEntity
import io.github.tankimprio.audioproduction.data.db.DialogueSpeakerEntity
import io.github.tankimprio.audioproduction.data.db.ProjectEntity
import io.github.tankimprio.audioproduction.data.db.SceneEntity
import io.github.tankimprio.audioproduction.data.db.StudioDatabase
import io.github.tankimprio.audioproduction.data.db.TakeEntity
import io.github.tankimprio.audioproduction.data.db.TakeLocationRow
import io.github.tankimprio.audioproduction.domain.audio.AutoArranger
import io.github.tankimprio.audioproduction.domain.audio.StudioAudio
import io.github.tankimprio.audioproduction.domain.project.AgeGroup
import io.github.tankimprio.audioproduction.domain.project.CharacterRole
import io.github.tankimprio.audioproduction.domain.project.DialogueMode
import io.github.tankimprio.audioproduction.domain.project.DialogueRules
import io.github.tankimprio.audioproduction.domain.project.Gender
import io.github.tankimprio.audioproduction.domain.project.NameRules
import io.github.tankimprio.audioproduction.domain.project.Ordering
import io.github.tankimprio.audioproduction.domain.project.ProjectListItem
import io.github.tankimprio.audioproduction.domain.project.ProjectType
import io.github.tankimprio.audioproduction.domain.project.StatusRules
import io.github.tankimprio.audioproduction.domain.project.WorkStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

// ---- Models the screens use (no Room types leak into the UI) ----

data class ProjectSummary(
    val id: String,
    val name: String,
    val type: ProjectType,
    val description: String,
    val createdAt: Long,
    val updatedAt: Long,
    val characterCount: Int,
    val sceneCount: Int,
    val dialogueCount: Int,
    val status: WorkStatus,
    val cover: File? = null,
) {
    val listItem: ProjectListItem get() = ProjectListItem(id, name, description, createdAt, updatedAt)
}

data class Project(val id: String, val name: String, val type: ProjectType, val description: String, val cover: File?)

data class StudioCharacter(
    val id: String,
    val name: String,
    val gender: Gender,
    val ageGroup: AgeGroup,
    val role: CharacterRole,
    /** How many dialogues this character speaks in (a used character cannot be deleted). */
    val dialogueCount: Int,
    val photo: File? = null,
    /** Place in the project's list; picks the character's colour, so each one keeps its own. */
    val order: Int = 0,
)

/** A character from another project, offered in the character library. */
data class LibraryCharacter(val character: StudioCharacter, val projectName: String)

data class SceneSummary(
    val id: String,
    val title: String,
    val position: Int,
    val dialogueCount: Int,
    val status: WorkStatus,
    /** Speaker takes needed, and how many have a chosen take (blueprint Part 31 "Progress"). */
    val requiredTakes: Int = 0,
    val recordedTakes: Int = 0,
    /** Length of the confirmed scene, or of the arrangement of the takes recorded so far. */
    val durationSamples: Long = 0,
)

data class Scene(
    val id: String,
    val projectId: String,
    val title: String,
    val position: Int,
    val status: WorkStatus,
    val gapMs: Long = 0,
    val trimSilence: Boolean = false,
    val confirmed: Boolean = false,
    val render: File? = null,
    val renderSamples: Long = 0,
)

data class Dialogue(
    val id: String,
    val position: Int,
    val mode: DialogueMode,
    val speakerIds: List<String>,
    val script: String,
)

/** Result of a save that the user's input can make invalid. */
sealed interface SaveResult {
    data class Saved(val id: String) : SaveResult
    data object Invalid : SaveResult
}

/**
 * All Project Studio structure operations. Every change that touches several rows runs in one transaction,
 * every change refreshes the project's "last edited" time, and deleting rows also deletes their audio files.
 */
class ProjectRepository(
    private val database: StudioDatabase,
    private val files: StudioFiles,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dao = database.projectDao()

    private fun newId(): String = UUID.randomUUID().toString()

    private fun image(projectId: String, fileName: String?): File? =
        fileName?.let { files.image(projectId, it) }?.takeIf { it.isFile }

    // ---- Projects ----

    val projectSummaries: Flow<List<ProjectSummary>> = dao.observeProjectSummaries().map { rows ->
        rows.map { row ->
            ProjectSummary(
                id = row.id,
                name = row.name,
                type = ProjectType.fromStorageId(row.type),
                description = row.description,
                createdAt = row.createdAt,
                updatedAt = row.updatedAt,
                characterCount = row.characterCount,
                sceneCount = row.sceneCount,
                dialogueCount = row.dialogueCount,
                status = projectStatus(row.sceneCount, row.confirmedSceneCount, row.dialogueCount, row.characterCount),
                cover = image(row.id, row.coverFile),
            )
        }
    }

    fun project(id: String): Flow<Project?> = dao.observeProject(id).map { entity ->
        entity?.let { Project(it.id, it.name, ProjectType.fromStorageId(it.type), it.description, image(it.id, it.coverFile)) }
    }

    suspend fun createProject(name: String, type: ProjectType, description: String): SaveResult {
        if (!NameRules.isValid(name)) return SaveResult.Invalid
        val now = clock()
        val id = newId()
        dao.insertProject(
            ProjectEntity(
                id = id,
                name = NameRules.clean(name),
                type = type.storageId,
                description = NameRules.cleanOptional(description, NameRules.MAX_DESCRIPTION_LENGTH),
                createdAt = now,
                updatedAt = now,
            ),
        )
        return SaveResult.Saved(id)
    }

    suspend fun updateProject(id: String, name: String, type: ProjectType, description: String): SaveResult {
        if (!NameRules.isValid(name)) return SaveResult.Invalid
        val existing = dao.getProject(id) ?: return SaveResult.Invalid
        dao.updateProject(
            existing.copy(
                name = NameRules.clean(name),
                type = type.storageId,
                description = NameRules.cleanOptional(description, NameRules.MAX_DESCRIPTION_LENGTH),
                updatedAt = clock(),
            ),
        )
        return SaveResult.Saved(id)
    }

    /** Sets (or with null removes) the cover photo. The image file must already be in the project's images folder. */
    suspend fun setProjectCover(projectId: String, fileName: String?) {
        val existing = dao.getProject(projectId) ?: return
        dao.updateProject(existing.copy(coverFile = fileName, updatedAt = clock()))
        existing.coverFile?.takeIf { it != fileName }?.let { deleteFile(files.image(projectId, it)) }
    }

    /**
     * Copies the whole project: characters with voice settings and photos, scenes, dialogues and every take
     * (blueprint Part 05 "Duplicate"). Files are copied, so the copy can be edited or deleted independently.
     */
    suspend fun duplicateProject(id: String, copySuffix: String): String? = withContext(Dispatchers.IO) {
        database.withTransaction<String?> {
            val source = dao.getProject(id) ?: return@withTransaction null
            val now = clock()
            val newProjectId = newId()
            dao.insertProject(
                source.copy(
                    id = newProjectId,
                    name = NameRules.copyName(source.name, copySuffix),
                    createdAt = now,
                    updatedAt = now,
                    coverFile = copyImage(id, newProjectId, source.coverFile),
                ),
            )
            val characterIds = mutableMapOf<String, String>()
            dao.insertCharacters(
                dao.getCharacters(id).map { character ->
                    val newCharacterId = newId()
                    characterIds[character.id] = newCharacterId
                    character.copy(
                        id = newCharacterId,
                        projectId = newProjectId,
                        createdAt = now,
                        updatedAt = now,
                        photoFile = copyImage(id, newProjectId, character.photoFile),
                    )
                },
            )
            dao.upsertVoiceProfiles(
                dao.getVoiceProfilesForProject(id).mapNotNull { profile ->
                    characterIds[profile.characterId]?.let { profile.copy(characterId = it, updatedAt = now) }
                },
            )
            dao.getScenes(id).forEach { scene ->
                copyScene(scene, newProjectId, scene.title, scene.sortOrder, characterIds, now)
            }
            newProjectId
        }
    }

    suspend fun deleteProject(id: String) {
        dao.deleteProject(id)
        withContext(Dispatchers.IO) { files.projectDir(id).deleteRecursively() }
    }

    // ---- Characters ----

    fun characters(projectId: String): Flow<List<StudioCharacter>> =
        combine(dao.observeCharacters(projectId), dao.observeCharacterUsage(projectId)) { characters, usage ->
            val uses = usage.associate { it.characterId to it.dialogueCount }
            characters.map { it.toModel(uses[it.id] ?: 0) }
        }

    private fun CharacterEntity.toModel(dialogueCount: Int) = StudioCharacter(
        id = id,
        name = name,
        gender = Gender.fromStorageId(gender),
        ageGroup = AgeGroup.fromStorageId(ageGroup),
        role = CharacterRole.fromStorageId(role),
        dialogueCount = dialogueCount,
        photo = image(projectId, photoFile),
        order = sortOrder,
    )

    /** The characters of the project that a scene belongs to (empty if the scene is gone). */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun charactersForScene(sceneId: String): Flow<List<StudioCharacter>> =
        dao.observeScene(sceneId).map { it?.projectId }.distinctUntilChanged().flatMapLatest { projectId ->
            if (projectId == null) flowOf(emptyList<StudioCharacter>()) else characters(projectId)
        }

    /** Characters of every other project, for reuse (blueprint Part 31 "Character library"). */
    fun libraryCharacters(excludeProjectId: String): Flow<List<LibraryCharacter>> =
        dao.observeLibraryCharacters(excludeProjectId).map { rows ->
            rows.map { LibraryCharacter(it.character.toModel(0), it.projectName) }
        }

    /** Copies characters (with voice settings and photo) from other projects into [projectId]. */
    suspend fun importCharacters(projectId: String, characterIds: List<String>) = withContext(Dispatchers.IO) {
        database.withTransaction<Unit> {
            val now = clock()
            var order = dao.maxCharacterOrder(projectId)
            characterIds.forEach { sourceId ->
                val source = dao.getCharacter(sourceId) ?: return@forEach
                val newIdValue = newId()
                order++
                dao.insertCharacter(
                    source.copy(
                        id = newIdValue,
                        projectId = projectId,
                        sortOrder = order,
                        createdAt = now,
                        updatedAt = now,
                        photoFile = copyImage(source.projectId, projectId, source.photoFile),
                    ),
                )
                dao.getVoiceProfile(sourceId)?.let { dao.upsertVoiceProfile(it.copy(characterId = newIdValue, updatedAt = now)) }
            }
            dao.touchProject(projectId, now)
        }
    }

    /** Creates a character when [id] is null, otherwise updates it. */
    suspend fun saveCharacter(
        projectId: String,
        id: String?,
        name: String,
        gender: Gender,
        ageGroup: AgeGroup,
        role: CharacterRole,
    ): SaveResult {
        if (!NameRules.isValid(name)) return SaveResult.Invalid
        return database.withTransaction<SaveResult> {
            val now = clock()
            val existing = id?.let { dao.getCharacter(it) }
            val savedId = if (existing == null) {
                val newCharacter = CharacterEntity(
                    id = newId(),
                    projectId = projectId,
                    name = NameRules.clean(name),
                    gender = gender.storageId,
                    ageGroup = ageGroup.storageId,
                    role = role.storageId,
                    sortOrder = dao.maxCharacterOrder(projectId) + 1,
                    createdAt = now,
                    updatedAt = now,
                )
                dao.insertCharacter(newCharacter)
                newCharacter.id
            } else {
                dao.updateCharacter(
                    existing.copy(
                        name = NameRules.clean(name),
                        gender = gender.storageId,
                        ageGroup = ageGroup.storageId,
                        role = role.storageId,
                        updatedAt = now,
                    ),
                )
                existing.id
            }
            dao.touchProject(projectId, now)
            SaveResult.Saved(savedId)
        }
    }

    suspend fun setCharacterPhoto(characterId: String, fileName: String?) {
        val existing = dao.getCharacter(characterId) ?: return
        dao.updateCharacter(existing.copy(photoFile = fileName, updatedAt = clock()))
        existing.photoFile?.takeIf { it != fileName }?.let { deleteFile(files.image(existing.projectId, it)) }
    }

    /** Returns false (and deletes nothing) when the character still speaks in a dialogue. */
    suspend fun deleteCharacter(id: String): Boolean {
        val deleted = database.withTransaction<CharacterEntity?> {
            val character = dao.getCharacter(id) ?: return@withTransaction null
            if (dao.countCharacterUses(id) > 0) return@withTransaction character.copy(id = "")
            dao.deleteCharacter(id)
            dao.touchProject(character.projectId, clock())
            character
        } ?: return true
        if (deleted.id.isEmpty()) return false
        deleted.photoFile?.let { deleteFile(files.image(deleted.projectId, it)) }
        return true
    }

    // ---- Scenes ----

    fun scenes(projectId: String): Flow<List<SceneSummary>> =
        combine(dao.observeSceneSummaries(projectId), dao.observeSelectedTakesForProject(projectId)) { rows, selected ->
            val bySceneDialogue = selected.groupBy { it.sceneId }
            rows.mapIndexed { index, row ->
                val duration = if (row.confirmed && row.renderSamples > 0) {
                    row.renderSamples
                } else {
                    estimateDuration(bySceneDialogue[row.id].orEmpty(), row.gapMs, row.trimSilence)
                }
                SceneSummary(
                    id = row.id,
                    title = row.title,
                    position = index,
                    dialogueCount = row.dialogueCount,
                    status = StatusRules.sceneStatus(row.dialogueCount, row.confirmed),
                    requiredTakes = row.requiredTakes,
                    recordedTakes = row.recordedTakes,
                    durationSamples = duration,
                )
            }
        }

    /** The total length does not depend on dialogue order, so the selected takes alone are enough. */
    private fun estimateDuration(takes: List<TakeLocationRow>, gapMs: Long, trim: Boolean): Long {
        val groups = takes.groupBy { it.take.dialogueId }.values.map { group ->
            group.map { AutoArranger.ClipInput(it.take.id, usedLength(it.take, trim)) }
        }
        return AutoArranger.arrange(groups, StudioAudio.msToSamples(gapMs)).totalSamples
    }

    /** The scene with its position among the project's scenes (for "Scene 03"). */
    fun scene(sceneId: String): Flow<Scene?> =
        dao.observeScene(sceneId).combine(dialogueCountFlow(sceneId)) { entity, dialogueCount -> entity to dialogueCount }
            .map { (entity, dialogueCount) ->
                entity?.let {
                    val position = dao.getScenes(it.projectId).indexOfFirst { scene -> scene.id == it.id }.coerceAtLeast(0)
                    Scene(
                        id = it.id,
                        projectId = it.projectId,
                        title = it.title,
                        position = position,
                        status = StatusRules.sceneStatus(dialogueCount, it.confirmed),
                        gapMs = it.gapMs,
                        trimSilence = it.trimSilence,
                        confirmed = it.confirmed,
                        render = it.renderFile?.let { name -> files.render(it.projectId, it.id, name) }?.takeIf { f -> f.isFile },
                        renderSamples = it.renderSamples,
                    )
                }
            }

    private fun dialogueCountFlow(sceneId: String): Flow<Int> = dao.observeDialogues(sceneId).map { it.size }

    /** The title is optional: an untitled scene is simply "Scene 04". */
    suspend fun createScene(projectId: String, title: String, gapMs: Long = 0, trimSilence: Boolean = false): String =
        database.withTransaction<String> {
            val now = clock()
            val scene = SceneEntity(
                id = newId(),
                projectId = projectId,
                title = NameRules.cleanOptional(NameRules.clean(title), NameRules.MAX_NAME_LENGTH),
                sortOrder = dao.maxSceneOrder(projectId) + 1,
                confirmed = false,
                createdAt = now,
                updatedAt = now,
                gapMs = gapMs,
                trimSilence = trimSilence,
            )
            dao.insertScene(scene)
            dao.touchProject(projectId, now)
            scene.id
        }

    suspend fun renameScene(sceneId: String, title: String) = database.withTransaction<Unit> {
        val scene = dao.getScene(sceneId) ?: return@withTransaction
        val now = clock()
        dao.updateScene(scene.copy(title = NameRules.cleanOptional(NameRules.clean(title), NameRules.MAX_NAME_LENGTH), updatedAt = now))
        dao.touchProject(scene.projectId, now)
    }

    /** Copies the scene's dialogues, speakers and takes (files included); the copy goes to the end of the project. */
    suspend fun duplicateScene(sceneId: String, copySuffix: String): String? = withContext(Dispatchers.IO) {
        database.withTransaction<String?> {
            val scene = dao.getScene(sceneId) ?: return@withTransaction null
            val now = clock()
            val title = if (scene.title.isBlank()) "" else NameRules.copyName(scene.title, copySuffix)
            val newSceneId = copyScene(scene, scene.projectId, title, dao.maxSceneOrder(scene.projectId) + 1, null, now)
            dao.touchProject(scene.projectId, now)
            newSceneId
        }
    }

    suspend fun deleteScene(sceneId: String) {
        val scene = database.withTransaction<SceneEntity?> {
            val scene = dao.getScene(sceneId) ?: return@withTransaction null
            dao.deleteScene(sceneId)
            renumberScenes(scene.projectId, dao.getScenes(scene.projectId).map { it.id })
            dao.touchProject(scene.projectId, clock())
            scene
        } ?: return
        withContext(Dispatchers.IO) { files.sceneDir(scene.projectId, scene.id).deleteRecursively() }
    }

    suspend fun moveScene(projectId: String, sceneId: String, up: Boolean) = database.withTransaction<Unit> {
        val ids = dao.getScenes(projectId).map { it.id }
        val index = ids.indexOf(sceneId)
        if (index < 0) return@withTransaction
        renumberScenes(projectId, if (up) Ordering.moveUp(ids, index) else Ordering.moveDown(ids, index))
        dao.touchProject(projectId, clock())
    }

    private suspend fun renumberScenes(projectId: String, orderedIds: List<String>) {
        orderedIds.forEachIndexed { order, id -> dao.setSceneOrder(id, order) }
    }

    /**
     * Inserts a copy of [scene] with all its dialogues, speakers (with timeline settings) and takes.
     * [characterIds] maps old to new character IDs when the whole project is copied; null keeps the same
     * characters (copy inside one project). The confirmed render is not copied: the copy starts In progress.
     */
    private suspend fun copyScene(
        scene: SceneEntity,
        projectId: String,
        title: String,
        order: Int,
        characterIds: Map<String, String>?,
        now: Long,
    ): String {
        val newSceneId = newId()
        dao.insertScene(
            scene.copy(
                id = newSceneId,
                projectId = projectId,
                title = title,
                sortOrder = order,
                confirmed = false,
                createdAt = now,
                updatedAt = now,
                renderFile = null,
                renderSamples = 0,
                renderedAt = 0,
            ),
        )
        val speakers = dao.getSpeakersForScene(scene.id).groupBy { it.dialogueId }
        val takes = dao.getTakesForScene(scene.id).groupBy { it.dialogueId }
        val newDialogues = mutableListOf<DialogueEntity>()
        val newSpeakers = mutableListOf<DialogueSpeakerEntity>()
        val newTakes = mutableListOf<TakeEntity>()
        dao.getDialogues(scene.id).forEach { dialogue ->
            val newDialogueId = newId()
            newDialogues += dialogue.copy(id = newDialogueId, sceneId = newSceneId, createdAt = now, updatedAt = now)
            speakers[dialogue.id].orEmpty().forEach { speaker ->
                newSpeakers += speaker.copy(
                    dialogueId = newDialogueId,
                    characterId = characterIds?.get(speaker.characterId) ?: speaker.characterId,
                )
            }
            takes[dialogue.id].orEmpty().forEach { take ->
                val newTakeId = newId()
                val fileName = "$newTakeId.wav"
                val from = files.take(scene.projectId, scene.id, take.fileName)
                val to = files.take(projectId, newSceneId, fileName)
                if (from.isFile) {
                    to.parentFile?.mkdirs()
                    from.copyTo(to, overwrite = true)
                    newTakes += take.copy(
                        id = newTakeId,
                        dialogueId = newDialogueId,
                        characterId = characterIds?.get(take.characterId) ?: take.characterId,
                        fileName = fileName,
                    )
                }
            }
        }
        dao.insertDialogues(newDialogues)
        dao.insertSpeakers(newSpeakers)
        dao.insertTakes(newTakes)
        return newSceneId
    }

    private fun copyImage(fromProject: String, toProject: String, fileName: String?): String? {
        if (fileName == null) return null
        val from = files.image(fromProject, fileName)
        if (!from.isFile) return null
        val newName = "${newId()}.jpg"
        val to = files.image(toProject, newName)
        to.parentFile?.mkdirs()
        from.copyTo(to, overwrite = true)
        return newName
    }

    // ---- Dialogues ----

    fun dialogues(sceneId: String): Flow<List<Dialogue>> =
        combine(dao.observeDialogues(sceneId), dao.observeSpeakersForScene(sceneId)) { dialogues, speakers ->
            val byDialogue = speakers.groupBy { it.dialogueId }
            dialogues.mapIndexed { index, dialogue ->
                Dialogue(
                    id = dialogue.id,
                    position = index,
                    mode = DialogueMode.fromStorageId(dialogue.mode),
                    speakerIds = byDialogue[dialogue.id].orEmpty().sortedBy { it.position }.map { it.characterId },
                    script = dialogue.script,
                )
            }
        }

    /** How many takes would be deleted if these speakers were removed from the dialogue (for the warning). */
    suspend fun takesLostBySaving(dialogueId: String, keptSpeakerIds: List<String>): Int {
        val handed = handOver(dao.getSpeakers(dialogueId).map { it.characterId }, keptSpeakerIds)
        return dao.getTakesForDialogue(dialogueId).count { it.characterId !in keptSpeakerIds && it.characterId !in handed }
    }

    /**
     * Owner's decision: changing a dialogue's speaker keeps the recorded audio. Each removed speaker hands its
     * takes and timeline settings to a newly added speaker, in order (e.g. Rakib → Prio). Only removed speakers
     * left without a new one lose their takes.
     */
    private fun handOver(oldSpeakers: List<String>, newSpeakers: List<String>): Map<String, String> =
        oldSpeakers.filter { it !in newSpeakers }.zip(newSpeakers.filter { it !in oldSpeakers }).toMap()

    /**
     * Creates a dialogue at the end of the scene when [id] is null, otherwise updates it. Speakers who stay
     * keep their takes and timeline settings; a removed speaker hands them to a new one ([handOver]), others are deleted (the UI warns first).
     */
    suspend fun saveDialogue(
        sceneId: String,
        id: String?,
        mode: DialogueMode,
        speakerIds: List<String>,
        script: String,
    ): SaveResult {
        val speakers = speakerIds.distinct()
        if (DialogueRules.problem(mode, speakers) != null) return SaveResult.Invalid
        val removedFiles = mutableListOf<File>()
        val result = database.withTransaction<SaveResult> {
            val scene = dao.getScene(sceneId) ?: return@withTransaction SaveResult.Invalid
            val now = clock()
            val cleanScript = NameRules.cleanOptional(script, NameRules.MAX_SCRIPT_LENGTH)
            val existing = id?.let { dao.getDialogue(it) }
            val dialogueId = if (existing == null) {
                val dialogue = DialogueEntity(
                    id = newId(),
                    sceneId = sceneId,
                    sortOrder = dao.maxDialogueOrder(sceneId) + 1,
                    mode = mode.storageId,
                    script = cleanScript,
                    createdAt = now,
                    updatedAt = now,
                )
                dao.insertDialogue(dialogue)
                dao.insertSpeakers(speakers.mapIndexed { position, characterId -> DialogueSpeakerEntity(dialogue.id, characterId, position) })
                dialogue.id
            } else {
                dao.updateDialogue(existing.copy(mode = mode.storageId, script = cleanScript, updatedAt = now))
                val ordered = dao.getSpeakers(existing.id)
                val current = ordered.associateBy { it.characterId }
                val handed = handOver(ordered.map { it.characterId }, speakers)
                val inheritedFrom = handed.entries.associate { (from, to) -> to to current.getValue(from) }
                current.keys.filter { it !in speakers }.forEach { removed ->
                    handed[removed]?.let { to -> dao.moveTakes(existing.id, removed, to) }
                    dao.getTakesForSpeaker(existing.id, removed).forEach { take ->
                        dao.deleteTake(take.id)
                        removedFiles += files.take(scene.projectId, sceneId, take.fileName)
                    }
                    dao.deleteSpeaker(existing.id, removed)
                }
                speakers.forEachIndexed { position, characterId ->
                    if (characterId in current) {
                        dao.setSpeakerPosition(existing.id, characterId, position)
                    } else {
                        val settings = inheritedFrom[characterId]
                        dao.insertSpeakers(
                            listOf(
                                settings?.copy(characterId = characterId, position = position)
                                    ?: DialogueSpeakerEntity(existing.id, characterId, position),
                            ),
                        )
                    }
                }
                if (current.keys != speakers.toSet()) dao.unconfirmScene(sceneId)
                existing.id
            }
            if (existing == null) dao.unconfirmScene(sceneId)
            dao.touchProject(scene.projectId, now)
            SaveResult.Saved(dialogueId)
        }
        removedFiles.forEach { deleteFile(it) }
        return result
    }

    suspend fun deleteDialogue(dialogueId: String) {
        val removedFiles = database.withTransaction<List<File>> {
            val dialogue = dao.getDialogue(dialogueId) ?: return@withTransaction emptyList()
            val scene = dao.getScene(dialogue.sceneId) ?: return@withTransaction emptyList()
            val takeFiles = dao.getTakesForDialogue(dialogueId).map { files.take(scene.projectId, scene.id, it.fileName) }
            dao.deleteDialogue(dialogueId)
            renumberDialogues(dao.getDialogues(dialogue.sceneId).map { it.id })
            dao.unconfirmScene(scene.id)
            dao.touchProject(scene.projectId, clock())
            takeFiles
        }
        removedFiles.forEach { deleteFile(it) }
    }

    suspend fun moveDialogue(sceneId: String, dialogueId: String, up: Boolean) = database.withTransaction<Unit> {
        val ids = dao.getDialogues(sceneId).map { it.id }
        val index = ids.indexOf(dialogueId)
        if (index < 0) return@withTransaction
        renumberDialogues(if (up) Ordering.moveUp(ids, index) else Ordering.moveDown(ids, index))
        dao.unconfirmScene(sceneId)
        val scene = dao.getScene(sceneId)
        if (scene != null) dao.touchProject(scene.projectId, clock())
    }

    private suspend fun renumberDialogues(orderedIds: List<String>) {
        orderedIds.forEachIndexed { order, id -> dao.setDialogueOrder(id, order) }
    }

    private fun projectStatus(sceneCount: Int, confirmedScenes: Int, dialogueCount: Int, characterCount: Int): WorkStatus {
        val statuses = List(sceneCount) { index ->
            when {
                index < confirmedScenes -> WorkStatus.COMPLETED
                dialogueCount > 0 -> WorkStatus.IN_PROGRESS
                else -> WorkStatus.DRAFT
            }
        }
        return StatusRules.projectStatus(statuses, characterCount)
    }

    private suspend fun deleteFile(file: File) = withContext(Dispatchers.IO) { file.delete() }

    companion object {
        /** Length of a take as used on the timeline (after optional silence trimming). */
        fun usedLength(take: TakeEntity, trim: Boolean): Long =
            if (trim) (take.speechEnd - take.speechStart).coerceAtLeast(0) else take.lengthSamples
    }
}
