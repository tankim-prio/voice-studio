package io.github.tankimprio.audioproduction.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {

    // ---- Projects ----

    @Query(
        """
        SELECT p.id, p.name, p.type, p.description, p.created_at, p.updated_at, p.cover_file,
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

    @Query(
        """
        SELECT c.*, p.name AS project_name FROM characters c JOIN projects p ON p.id = c.project_id
        WHERE c.project_id != :projectId ORDER BY p.updated_at DESC, c.sort_order
        """,
    )
    fun observeLibraryCharacters(projectId: String): Flow<List<LibraryCharacterRow>>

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
        SELECT s.id, s.project_id, s.title, s.sort_order, s.confirmed, s.gap_ms, s.trim_silence, s.render_samples,
            (SELECT COUNT(*) FROM dialogues d WHERE d.scene_id = s.id) AS dialogue_count,
            (SELECT COUNT(*) FROM dialogue_speakers ds JOIN dialogues d2 ON d2.id = ds.dialogue_id
                WHERE d2.scene_id = s.id) AS required_takes,
            (SELECT COUNT(*) FROM dialogue_speakers ds2 JOIN dialogues d3 ON d3.id = ds2.dialogue_id
                WHERE d3.scene_id = s.id AND EXISTS (SELECT 1 FROM takes t WHERE t.dialogue_id = ds2.dialogue_id
                    AND t.character_id = ds2.character_id AND t.selected = 1)) AS recorded_takes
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

    @Query("SELECT * FROM dialogue_speakers WHERE dialogue_id = :dialogueId ORDER BY position")
    suspend fun getSpeakers(dialogueId: String): List<DialogueSpeakerEntity>

    @Query("DELETE FROM dialogue_speakers WHERE dialogue_id = :dialogueId AND character_id = :characterId")
    suspend fun deleteSpeaker(dialogueId: String, characterId: String)

    @Query("UPDATE dialogue_speakers SET position = :position WHERE dialogue_id = :dialogueId AND character_id = :characterId")
    suspend fun setSpeakerPosition(dialogueId: String, characterId: String, position: Int)

    @Query(
        """
        UPDATE dialogue_speakers SET volume_db = :volumeDb, pan = :pan, offset_ms = :offsetMs
        WHERE dialogue_id = :dialogueId AND character_id = :characterId
        """,
    )
    suspend fun updateSpeakerClip(dialogueId: String, characterId: String, volumeDb: Double, pan: Double, offsetMs: Long)

    // ---- Takes ----

    @Query(
        """
        SELECT t.* FROM takes t JOIN dialogues d ON d.id = t.dialogue_id
        WHERE d.scene_id = :sceneId ORDER BY t.number
        """,
    )
    fun observeTakesForScene(sceneId: String): Flow<List<TakeEntity>>

    @Query(
        """
        SELECT t.* FROM takes t JOIN dialogues d ON d.id = t.dialogue_id
        WHERE d.scene_id = :sceneId ORDER BY t.number
        """,
    )
    suspend fun getTakesForScene(sceneId: String): List<TakeEntity>

    @Query("SELECT * FROM takes WHERE dialogue_id = :dialogueId ORDER BY number")
    suspend fun getTakesForDialogue(dialogueId: String): List<TakeEntity>

    @Query("SELECT * FROM takes WHERE dialogue_id = :dialogueId AND character_id = :characterId ORDER BY number")
    suspend fun getTakesForSpeaker(dialogueId: String, characterId: String): List<TakeEntity>

    @Query("SELECT * FROM takes WHERE id = :id")
    suspend fun getTake(id: String): TakeEntity?

    @Query(
        """
        SELECT t.*, d.scene_id AS scene_id, s.project_id AS project_id FROM takes t
        JOIN dialogues d ON d.id = t.dialogue_id JOIN scenes s ON s.id = d.scene_id
        WHERE t.character_id = :characterId ORDER BY t.selected DESC, t.created_at DESC LIMIT 1
        """,
    )
    suspend fun getPreviewTake(characterId: String): TakeLocationRow?

    @Query(
        """
        SELECT t.*, d.scene_id AS scene_id, s.project_id AS project_id FROM takes t
        JOIN dialogues d ON d.id = t.dialogue_id JOIN scenes s ON s.id = d.scene_id
        """,
    )
    suspend fun getAllTakeLocations(): List<TakeLocationRow>

    @Query(
        """
        SELECT t.*, d.scene_id AS scene_id, s.project_id AS project_id FROM takes t
        JOIN dialogues d ON d.id = t.dialogue_id JOIN scenes s ON s.id = d.scene_id
        WHERE s.project_id = :projectId AND t.selected = 1
        """,
    )
    fun observeSelectedTakesForProject(projectId: String): Flow<List<TakeLocationRow>>

    @Query("SELECT COALESCE(MAX(number), 0) FROM takes WHERE dialogue_id = :dialogueId AND character_id = :characterId")
    suspend fun maxTakeNumber(dialogueId: String, characterId: String): Int

    @Insert
    suspend fun insertTake(take: TakeEntity)

    @Insert
    suspend fun insertTakes(takes: List<TakeEntity>)

    @Query("DELETE FROM takes WHERE id = :id")
    suspend fun deleteTake(id: String)

    /** Hands a speaker's takes to another speaker of the same dialogue (the files stay as they are). */
    @Query("UPDATE takes SET character_id = :to WHERE dialogue_id = :dialogueId AND character_id = :from")
    suspend fun moveTakes(dialogueId: String, from: String, to: String)

    @Query("UPDATE takes SET selected = (id = :takeId) WHERE dialogue_id = :dialogueId AND character_id = :characterId")
    suspend fun selectTake(dialogueId: String, characterId: String, takeId: String)

    // ---- Voice profiles ----

    @Query("SELECT * FROM voice_profiles WHERE character_id = :characterId")
    fun observeVoiceProfile(characterId: String): Flow<VoiceProfileEntity?>

    @Query(
        """
        SELECT v.* FROM voice_profiles v JOIN characters c ON c.id = v.character_id
        WHERE c.project_id = :projectId
        """,
    )
    suspend fun getVoiceProfilesForProject(projectId: String): List<VoiceProfileEntity>

    @Query("SELECT * FROM voice_profiles WHERE character_id = :characterId")
    suspend fun getVoiceProfile(characterId: String): VoiceProfileEntity?

    @Query(
        """
        SELECT v.* FROM voice_profiles v JOIN characters c ON c.id = v.character_id
        WHERE c.project_id = :projectId
        """,
    )
    fun observeVoiceProfilesForProject(projectId: String): Flow<List<VoiceProfileEntity>>

    @Query(
        """
        UPDATE scenes SET confirmed = 0 WHERE id IN (SELECT d.scene_id FROM dialogues d
            JOIN dialogue_speakers ds ON ds.dialogue_id = d.id WHERE ds.character_id = :characterId)
        """,
    )
    suspend fun unconfirmScenesWithCharacter(characterId: String)

    @Upsert
    suspend fun upsertVoiceProfile(profile: VoiceProfileEntity)

    @Upsert
    suspend fun upsertVoiceProfiles(profiles: List<VoiceProfileEntity>)

    // ---- Scene state ----

    @Query("UPDATE scenes SET confirmed = 0 WHERE id = :sceneId")
    suspend fun unconfirmScene(sceneId: String)

    @Query("SELECT * FROM projects")
    suspend fun getProjects(): List<ProjectEntity>
}
