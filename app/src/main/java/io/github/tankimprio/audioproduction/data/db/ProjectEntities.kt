package io.github.tankimprio.audioproduction.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/*
 * Project Studio tables (blueprint Part 17 and Part 33). IDs are random UUID strings so rows can later be
 * copied between projects and backups without clashes. Enum columns hold stable storage IDs from core/domain.
 * Deleting a project removes its characters and scenes; deleting a scene removes its dialogues.
 */

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String,
    val description: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "characters",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["project_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["project_id"])],
)
data class CharacterEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "project_id") val projectId: String,
    val name: String,
    val gender: String,
    @ColumnInfo(name = "age_group") val ageGroup: String,
    val role: String,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "scenes",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["project_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["project_id"])],
)
data class SceneEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "project_id") val projectId: String,
    /** User-given name ("The Invitation"); the number (Scene 01) comes from sort_order. */
    val title: String,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
    /** True once the user confirms the finished scene (automatic timeline step). */
    val confirmed: Boolean,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "dialogues",
    foreignKeys = [
        ForeignKey(
            entity = SceneEntity::class,
            parentColumns = ["id"],
            childColumns = ["scene_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["scene_id"])],
)
data class DialogueEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "scene_id") val sceneId: String,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
    /** DialogueMode storage ID: single or simultaneous. */
    val mode: String,
    /** Optional script; recording never requires it. */
    val script: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/**
 * Which characters speak in a dialogue. A character that still speaks somewhere cannot be deleted
 * (RESTRICT), so a dialogue never silently loses a speaker.
 */
@Entity(
    tableName = "dialogue_speakers",
    primaryKeys = ["dialogue_id", "character_id"],
    foreignKeys = [
        ForeignKey(
            entity = DialogueEntity::class,
            parentColumns = ["id"],
            childColumns = ["dialogue_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = CharacterEntity::class,
            parentColumns = ["id"],
            childColumns = ["character_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [Index(value = ["character_id"])],
)
data class DialogueSpeakerEntity(
    @ColumnInfo(name = "dialogue_id") val dialogueId: String,
    @ColumnInfo(name = "character_id") val characterId: String,
    /** Order of speakers inside a simultaneous dialogue. */
    val position: Int,
)

/** Counts for project rows (list and home screen). */
data class ProjectSummaryRow(
    val id: String,
    val name: String,
    val type: String,
    val description: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "character_count") val characterCount: Int,
    @ColumnInfo(name = "scene_count") val sceneCount: Int,
    @ColumnInfo(name = "dialogue_count") val dialogueCount: Int,
    @ColumnInfo(name = "confirmed_scene_count") val confirmedSceneCount: Int,
)

/** Scene row with its dialogue count. */
data class SceneSummaryRow(
    val id: String,
    @ColumnInfo(name = "project_id") val projectId: String,
    val title: String,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
    val confirmed: Boolean,
    @ColumnInfo(name = "dialogue_count") val dialogueCount: Int,
)

/** Character row with how many dialogues use it. */
data class CharacterUsageRow(
    @ColumnInfo(name = "character_id") val characterId: String,
    @ColumnInfo(name = "dialogue_count") val dialogueCount: Int,
)
