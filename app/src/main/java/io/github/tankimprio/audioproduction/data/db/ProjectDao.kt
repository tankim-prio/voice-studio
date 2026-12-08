package io.github.tankimprio.audioproduction.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {

    // ---- Projects ----

    @Query(
        """
        SELECT p.id, p.name, p.type, p.description, p.created_at, p.updated_at,
            (SELECT COUNT(*) FROM characters c WHERE c.project_id = p.id) AS character_count,
            (SELECT COUNT(*) FROM scenes s WHERE s.project_id = p.id) AS scene_count,
            (SELECT COUNT(*) FROM dialogues d JOIN scenes s2 ON d.scene_id = s2.id
                WHERE s2.project_id = p.id) AS dialogue_count,
            (SELECT COUNT(*) FROM scenes s3 WHERE s3.project_id = p.id AND s3.confirmed = 1) AS confirmed_scene_count
        FROM projects p
        """,
    )
    fun observeProjectSummaries(): Flow<List<ProjectSummaryRow>>

    @Query("SELECT * FROM projects WHERE id = :id")
    fun observeProject(id: String): Flow<ProjectEntity?>

    @Query("SELECT * FROM projects WHERE id = :id")
    suspend fun getProject(id: String): ProjectEntity?

    @Insert
    suspend fun insertProject(project: ProjectEntity)

    @Update
    suspend fun updateProject(project: ProjectEntity)

    @Query("UPDATE projects SET updated_at = :now WHERE id = :id")
    suspend fun touchProject(id: String, now: Long)

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun deleteProject(id: String)

    // ---- Characters ----

    @Query("SELECT * FROM characters WHERE project_id = :projectId ORDER BY sort_order, created_at")
    fun observeCharacters(projectId: String): Flow<List<CharacterEntity>>

    @Query("SELECT * FROM characters WHERE project_id = :projectId ORDER BY sort_order, created_at")
    suspend fun getCharacters(projectId: String): List<CharacterEntity>

    @Query("SELECT * FROM characters WHERE id = :id")
    suspend fun getCharacter(id: String): CharacterEntity?

    @Query(
        """
        SELECT ds.character_id AS character_id, COUNT(DISTINCT ds.dialogue_id) AS dialogue_count
        FROM dialogue_speakers ds JOIN characters c ON c.id = ds.character_id
        WHERE c.project_id = :projectId
        GROUP BY ds.character_id
        """,
    )
    fun observeCharacterUsage(projectId: String): Flow<List<CharacterUsageRow>>

    @Query("SELECT COUNT(*) FROM dialogue_speakers WHERE character_id = :characterId")
    suspend fun countCharacterUses(characterId: String): Int

    @Query("SELECT COALESCE(MAX(sort_order), -1) FROM characters WHERE project_id = :projectId")
    suspend fun maxCharacterOrder(projectId: String): Int

    @Insert
    suspend fun insertCharacter(character: CharacterEntity)

    @Insert
    suspend fun insertCharacters(characters: List<CharacterEntity>)

    @Update
    suspend fun updateCharacter(character: CharacterEntity)

    @Query("DELETE FROM characters WHERE id = :id")
    suspend fun deleteCharacter(id: String)

    // ---- Scenes ----

    @Query(
        """
        SELECT s.id, s.project_id, s.title, s.sort_order, s.confirmed,
            (SELECT COUNT(*) FROM dialogues d WHERE d.scene_id = s.id) AS dialogue_count
        FROM scenes s WHERE s.project_id = :projectId
        ORDER BY s.sort_order, s.created_at
        """,
    )
    fun observeSceneSummaries(projectId: String): Flow<List<SceneSummaryRow>>

    @Query("SELECT * FROM scenes WHERE id = :id")
    fun observeScene(id: String): Flow<SceneEntity?>

    @Query("SELECT * FROM scenes WHERE id = :id")
    suspend fun getScene(id: String): SceneEntity?

    @Query("SELECT * FROM scenes WHERE project_id = :projectId ORDER BY sort_order, created_at")
    suspend fun getScenes(projectId: String): List<SceneEntity>

    @Query("SELECT COALESCE(MAX(sort_order), -1) FROM scenes WHERE project_id = :projectId")
    suspend fun maxSceneOrder(projectId: String): Int

    @Insert
    suspend fun insertScene(scene: SceneEntity)

    @Insert
    suspend fun insertScenes(scenes: List<SceneEntity>)

    @Update
    suspend fun updateScene(scene: SceneEntity)

    @Query("UPDATE scenes SET sort_order = :order WHERE id = :id")
    suspend fun setSceneOrder(id: String, order: Int)

    @Query("DELETE FROM scenes WHERE id = :id")
    suspend fun deleteScene(id: String)

    // ---- Dialogues ----

    @Query("SELECT * FROM dialogues WHERE scene_id = :sceneId ORDER BY sort_order, created_at")
    fun observeDialogues(sceneId: String): Flow<List<DialogueEntity>>

    @Query("SELECT * FROM dialogues WHERE scene_id = :sceneId ORDER BY sort_order, created_at")
    suspend fun getDialogues(sceneId: String): List<DialogueEntity>

    @Query("SELECT * FROM dialogues WHERE id = :id")
    suspend fun getDialogue(id: String): DialogueEntity?

    @Query("SELECT COALESCE(MAX(sort_order), -1) FROM dialogues WHERE scene_id = :sceneId")
    suspend fun maxDialogueOrder(sceneId: String): Int

    @Insert
    suspend fun insertDialogue(dialogue: DialogueEntity)

    @Insert
    suspend fun insertDialogues(dialogues: List<DialogueEntity>)

    @Update
    suspend fun updateDialogue(dialogue: DialogueEntity)

    @Query("UPDATE dialogues SET sort_order = :order WHERE id = :id")
    suspend fun setDialogueOrder(id: String, order: Int)

    @Query("DELETE FROM dialogues WHERE id = :id")
    suspend fun deleteDialogue(id: String)

    // ---- Dialogue speakers ----

    @Query(
        """
        SELECT ds.* FROM dialogue_speakers ds JOIN dialogues d ON d.id = ds.dialogue_id
        WHERE d.scene_id = :sceneId ORDER BY ds.position
        """,
    )
    fun observeSpeakersForScene(sceneId: String): Flow<List<DialogueSpeakerEntity>>

    @Query(
        """
        SELECT ds.* FROM dialogue_speakers ds JOIN dialogues d ON d.id = ds.dialogue_id
        WHERE d.scene_id = :sceneId ORDER BY ds.position
        """,
    )
    suspend fun getSpeakersForScene(sceneId: String): List<DialogueSpeakerEntity>

    @Insert
    suspend fun insertSpeakers(speakers: List<DialogueSpeakerEntity>)

    @Query("DELETE FROM dialogue_speakers WHERE dialogue_id = :dialogueId")
    suspend fun deleteSpeakers(dialogueId: String)
}
