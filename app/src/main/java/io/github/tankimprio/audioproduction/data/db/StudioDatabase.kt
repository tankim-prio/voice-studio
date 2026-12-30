package io.github.tankimprio.audioproduction.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Local database for project metadata. Audio files live in app storage (StudioFiles), not in the database.
 * The version only ever grows, with a tested migration for every change, so user projects survive
 * app updates — never use destructive migration.
 */
@Database(
    entities = [
        ProjectEntity::class,
        CharacterEntity::class,
        SceneEntity::class,
        DialogueEntity::class,
        DialogueSpeakerEntity::class,
        TakeEntity::class,
        VoiceProfileEntity::class,
    ],
    version = 2, // Keep BackupManager.DB_VERSION in step.
    exportSchema = true,
    autoMigrations = [
        // 1 → 2: takes, voice profiles, timeline settings, photos. Only adds tables and columns,
        // so every existing project, character, scene and dialogue is kept.
        AutoMigration(from = 1, to = 2),
    ],
)
abstract class StudioDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao

    companion object {
        fun create(context: Context): StudioDatabase =
            Room.databaseBuilder(context.applicationContext, StudioDatabase::class.java, "voice_studio.db")
                .build()
    }
}
