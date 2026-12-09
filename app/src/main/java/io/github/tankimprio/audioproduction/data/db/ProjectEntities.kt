package io.github.tankimprio.audioproduction.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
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
    /** Optional cover photo, a file name inside the project's folder (added in version 2). */
    @ColumnInfo(name = "cover_file") val coverFile: String? = null,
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
    /** Optional photo, a file name inside the project's folder (added in version 2). */
    @ColumnInfo(name = "photo_file") val photoFile: String? = null,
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
    /** Silence between dialogues in the automatic arrangement (default 0.00 s). */
    @ColumnInfo(name = "gap_ms", defaultValue = "0") val gapMs: Long = 0,
    /** Opt-in: skip detected silence at the start and end of each take (the take file is untouched). */
    @ColumnInfo(name = "trim_silence", defaultValue = "0") val trimSilence: Boolean = false,
    /** The rendered scene WAV made when the scene was confirmed. */
    @ColumnInfo(name = "render_file") val renderFile: String? = null,
    @ColumnInfo(name = "render_samples", defaultValue = "0") val renderSamples: Long = 0,
    @ColumnInfo(name = "rendered_at", defaultValue = "0") val renderedAt: Long = 0,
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
    /** Clip volume on the scene timeline, in dB. */
    @ColumnInfo(name = "volume_db", defaultValue = "0") val volumeDb: Double = 0.0,
    /** −1 left … +1 right (stereo export only). */
    @ColumnInfo(defaultValue = "0") val pan: Double = 0.0,
    /** Small delay after the dialogue start (simultaneous dialogues), in milliseconds. */
    @ColumnInfo(name = "offset_ms", defaultValue = "0") val offsetMs: Long = 0,
)

/**
 * One recorded (or imported) take of one speaker in one dialogue (blueprint Part 09).
 * The WAV file is never modified; retakes add new rows, and exactly one take per speaker can be selected.
 */
@Entity(
    tableName = "takes",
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
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["dialogue_id"]), Index(value = ["character_id"])],
)
data class TakeEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "dialogue_id") val dialogueId: String,
    @ColumnInfo(name = "character_id") val characterId: String,
    /** Take 01, 02 … never reused. */
    val number: Int,
    /** File name inside the scene's takes folder. */
    @ColumnInfo(name = "file_name") val fileName: String,
    @ColumnInfo(name = "sample_rate") val sampleRate: Int,
    /** SampleFormat name: FLOAT_32 or PCM_16. */
    val format: String,
    @ColumnInfo(name = "length_samples") val lengthSamples: Long,
    @ColumnInfo(name = "peak_db") val peakDb: Double,
    @ColumnInfo(name = "noise_db") val noiseDb: Double,
    @ColumnInfo(name = "speech_db") val speechDb: Double,
    @ColumnInfo(name = "clipped_samples") val clippedSamples: Long,
    @ColumnInfo(name = "speech_start") val speechStart: Long,
    @ColumnInfo(name = "speech_end") val speechEnd: Long,
    val selected: Boolean,
    /** recorded, imported or recovered. */
    val source: String,
    /** Microphone source actually used, e.g. unprocessed or mic (shown in the take details). */
    @ColumnInfo(name = "input_source") val inputSource: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

/** A character's voice settings (blueprint Part 06); the same settings apply in every scene. */
@Entity(
    tableName = "voice_profiles",
    foreignKeys = [
        ForeignKey(
            entity = CharacterEntity::class,
            parentColumns = ["id"],
            childColumns = ["character_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class VoiceProfileEntity(
    @PrimaryKey @ColumnInfo(name = "character_id") val characterId: String,
    val preset: String,
    @ColumnInfo(name = "gain_db") val gainDb: Double,
    @ColumnInfo(name = "bass_db") val bassDb: Double,
    @ColumnInfo(name = "mid_db") val midDb: Double,
    @ColumnInfo(name = "treble_db") val trebleDb: Double,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** Counts for project rows (list and home screen). */
data class ProjectSummaryRow(
    val id: String,
    val name: String,
    val type: String,
    val description: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "cover_file") val coverFile: String?,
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
    @ColumnInfo(name = "gap_ms") val gapMs: Long,
    @ColumnInfo(name = "trim_silence") val trimSilence: Boolean,
    @ColumnInfo(name = "render_samples") val renderSamples: Long,
    @ColumnInfo(name = "dialogue_count") val dialogueCount: Int,
    /** Speaker slots that need a take, and how many of them have a selected take. */
    @ColumnInfo(name = "required_takes") val requiredTakes: Int,
    @ColumnInfo(name = "recorded_takes") val recordedTakes: Int,
)

/** A take together with where its file lives. */
data class TakeLocationRow(
    @Embedded val take: TakeEntity,
    @ColumnInfo(name = "scene_id") val sceneId: String,
    @ColumnInfo(name = "project_id") val projectId: String,
)

/** Character row with how many dialogues use it. */
data class CharacterUsageRow(
    @ColumnInfo(name = "character_id") val characterId: String,
    @ColumnInfo(name = "dialogue_count") val dialogueCount: Int,
)

/** A character with the name of the project it belongs to (character library). */
data class LibraryCharacterRow(
    @Embedded val character: CharacterEntity,
    @ColumnInfo(name = "project_name") val projectName: String,
)
