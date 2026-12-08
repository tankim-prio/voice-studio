package io.github.tankimprio.audioproduction.data

import androidx.room.withTransaction
import io.github.tankimprio.audioproduction.data.db.CharacterEntity
import io.github.tankimprio.audioproduction.data.db.DialogueEntity
import io.github.tankimprio.audioproduction.data.db.DialogueSpeakerEntity
import io.github.tankimprio.audioproduction.data.db.ProjectEntity
import io.github.tankimprio.audioproduction.data.db.SceneEntity
import io.github.tankimprio.audioproduction.data.db.StudioDatabase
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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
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
) {
    val listItem: ProjectListItem get() = ProjectListItem(id, name, description, createdAt, updatedAt)
}

data class Project(val id: String, val name: String, val type: ProjectType, val description: String)

data class StudioCharacter(
    val id: String,
    val name: String,
    val gender: Gender,
    val ageGroup: AgeGroup,
    val role: CharacterRole,
    /** How many dialogues this character speaks in (a used character cannot be deleted). */
    val dialogueCount: Int,
)

data class SceneSummary(
    val id: String,
    val title: String,
    val position: Int,
    val dialogueCount: Int,
    val status: WorkStatus,
)

data class Scene(val id: String, val projectId: String, val title: String, val position: Int, val status: WorkStatus)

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
 * All Project Studio data operations. Every change that touches several rows runs in one transaction,
 * and every change refreshes the project's "last edited" time.
 */
class ProjectRepository(
    private val database: StudioDatabase,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dao = database.projectDao()

    private fun newId(): String = UUID.randomUUID().toString()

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
            )
        }
    }

    fun project(id: String): Flow<Project?> = dao.observeProject(id).map { entity ->
        entity?.let { Project(it.id, it.name, ProjectType.fromStorageId(it.type), it.description) }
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

    /** Copies the whole structure (characters, scenes, dialogues, speakers) under new IDs. */
    suspend fun duplicateProject(id: String, copySuffix: String): String? = database.withTransaction<String?> {
        val source = dao.getProject(id) ?: return@withTransaction null
        val now = clock()
        val newProjectId = newId()
        dao.insertProject(
            source.copy(id = newProjectId, name = NameRules.copyName(source.name, copySuffix), createdAt = now, updatedAt = now),
        )
        val characterIds = mutableMapOf<String, String>()
        dao.insertCharacters(
            dao.getCharacters(id).map { character ->
                val newCharacterId = newId()
                characterIds[character.id] = newCharacterId
                character.copy(id = newCharacterId, projectId = newProjectId, createdAt = now, updatedAt = now)
            },
        )
        dao.getScenes(id).forEach { scene ->
            copyScene(scene, newProjectId, scene.title, scene.sortOrder, characterIds, now)
        }
        newProjectId
    }

    suspend fun deleteProject(id: String) = dao.deleteProject(id)

    // ---- Characters ----

    fun characters(projectId: String): Flow<List<StudioCharacter>> =
        combine(dao.observeCharacters(projectId), dao.observeCharacterUsage(projectId)) { characters, usage ->
            val uses = usage.associate { it.characterId to it.dialogueCount }
            characters.map {
                StudioCharacter(
                    id = it.id,
                    name = it.name,
                    gender = Gender.fromStorageId(it.gender),
                    ageGroup = AgeGroup.fromStorageId(it.ageGroup),
                    role = CharacterRole.fromStorageId(it.role),
                    dialogueCount = uses[it.id] ?: 0,
                )
            }
        }

    /** The characters of the project that a scene belongs to (empty if the scene is gone). */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun charactersForScene(sceneId: String): Flow<List<StudioCharacter>> =
        dao.observeScene(sceneId).map { it?.projectId }.distinctUntilChanged().flatMapLatest { projectId ->
            if (projectId == null) flowOf(emptyList<StudioCharacter>()) else characters(projectId)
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

    /** Returns false (and deletes nothing) when the character still speaks in a dialogue. */
    suspend fun deleteCharacter(id: String): Boolean = database.withTransaction<Boolean> {
        val character = dao.getCharacter(id) ?: return@withTransaction true
        if (dao.countCharacterUses(id) > 0) return@withTransaction false
        dao.deleteCharacter(id)
        dao.touchProject(character.projectId, clock())
        true
    }

    // ---- Scenes ----

    fun scenes(projectId: String): Flow<List<SceneSummary>> = dao.observeSceneSummaries(projectId).map { rows ->
        rows.mapIndexed { index, row ->
            SceneSummary(
                id = row.id,
                title = row.title,
                position = index,
                dialogueCount = row.dialogueCount,
                status = StatusRules.sceneStatus(row.dialogueCount, row.confirmed),
            )
        }
    }

    /** The scene with its position among the project's scenes (for "Scene 03"). */
    fun scene(sceneId: String): Flow<Scene?> =
        dao.observeScene(sceneId).combine(dialogueCountFlow(sceneId)) { entity, dialogueCount -> entity to dialogueCount }
            .map { (entity, dialogueCount) ->
                entity?.let {
                    val position = dao.getScenes(it.projectId).indexOfFirst { scene -> scene.id == it.id }.coerceAtLeast(0)
                    Scene(it.id, it.projectId, it.title, position, StatusRules.sceneStatus(dialogueCount, it.confirmed))
                }
            }

    private fun dialogueCountFlow(sceneId: String): Flow<Int> = dao.observeDialogues(sceneId).map { it.size }

    /** The title is optional: an untitled scene is simply "Scene 04". */
    suspend fun createScene(projectId: String, title: String): String = database.withTransaction<String> {
        val now = clock()
        val scene = SceneEntity(
            id = newId(),
            projectId = projectId,
            title = NameRules.cleanOptional(NameRules.clean(title), NameRules.MAX_NAME_LENGTH),
            sortOrder = dao.maxSceneOrder(projectId) + 1,
            confirmed = false,
            createdAt = now,
            updatedAt = now,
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

    /** Copies the scene's dialogues and speakers; the copy is placed at the end of the project. */
    suspend fun duplicateScene(sceneId: String, copySuffix: String): String? = database.withTransaction<String?> {
        val scene = dao.getScene(sceneId) ?: return@withTransaction null
        val now = clock()
        val title = if (scene.title.isBlank()) "" else NameRules.copyName(scene.title, copySuffix)
        val newSceneId = copyScene(scene, scene.projectId, title, dao.maxSceneOrder(scene.projectId) + 1, null, now)
        dao.touchProject(scene.projectId, now)
        newSceneId
    }

    suspend fun deleteScene(sceneId: String) = database.withTransaction<Unit> {
        val scene = dao.getScene(sceneId) ?: return@withTransaction
        dao.deleteScene(sceneId)
        renumberScenes(scene.projectId, dao.getScenes(scene.projectId).map { it.id })
        dao.touchProject(scene.projectId, clock())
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
     * Inserts a copy of [scene] with all its dialogues. [characterIds] maps old to new character IDs when the
     * whole project is copied; null keeps the same characters (copy inside one project).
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
            scene.copy(id = newSceneId, projectId = projectId, title = title, sortOrder = order, confirmed = false, createdAt = now, updatedAt = now),
        )
        val speakers = dao.getSpeakersForScene(scene.id).groupBy { it.dialogueId }
        val newDialogues = mutableListOf<DialogueEntity>()
        val newSpeakers = mutableListOf<DialogueSpeakerEntity>()
        dao.getDialogues(scene.id).forEach { dialogue ->
            val newDialogueId = newId()
            newDialogues += dialogue.copy(id = newDialogueId, sceneId = newSceneId, createdAt = now, updatedAt = now)
            speakers[dialogue.id].orEmpty().forEach { speaker ->
                newSpeakers += speaker.copy(
                    dialogueId = newDialogueId,
                    characterId = characterIds?.get(speaker.characterId) ?: speaker.characterId,
                )
            }
        }
        dao.insertDialogues(newDialogues)
        dao.insertSpeakers(newSpeakers)
        return newSceneId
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

    /** Creates a dialogue at the end of the scene when [id] is null, otherwise updates it. */
    suspend fun saveDialogue(
        sceneId: String,
        id: String?,
        mode: DialogueMode,
        speakerIds: List<String>,
        script: String,
    ): SaveResult {
        val speakers = speakerIds.distinct()
        if (DialogueRules.problem(mode, speakers) != null) return SaveResult.Invalid
        return database.withTransaction<SaveResult> {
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
                dialogue.id
            } else {
                dao.updateDialogue(existing.copy(mode = mode.storageId, script = cleanScript, updatedAt = now))
                dao.deleteSpeakers(existing.id)
                existing.id
            }
            dao.insertSpeakers(speakers.mapIndexed { position, characterId -> DialogueSpeakerEntity(dialogueId, characterId, position) })
            dao.touchProject(scene.projectId, now)
            SaveResult.Saved(dialogueId)
        }
    }

    suspend fun deleteDialogue(dialogueId: String) = database.withTransaction<Unit> {
        val dialogue = dao.getDialogue(dialogueId) ?: return@withTransaction
        val scene = dao.getScene(dialogue.sceneId)
        dao.deleteDialogue(dialogueId)
        renumberDialogues(dao.getDialogues(dialogue.sceneId).map { it.id })
        if (scene != null) dao.touchProject(scene.projectId, clock())
    }

    suspend fun moveDialogue(sceneId: String, dialogueId: String, up: Boolean) = database.withTransaction<Unit> {
        val ids = dao.getDialogues(sceneId).map { it.id }
        val index = ids.indexOf(dialogueId)
        if (index < 0) return@withTransaction
        renumberDialogues(if (up) Ordering.moveUp(ids, index) else Ordering.moveDown(ids, index))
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
}
