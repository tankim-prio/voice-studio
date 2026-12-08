package io.github.tankimprio.audioproduction.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Local database for project metadata. Audio files will live in app storage, not in the database.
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
    ],
    version = 1,
    exportSchema = true,
)
abstract class StudioDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao

    companion object {
        fun create(context: Context): StudioDatabase =
            Room.databaseBuilder(context.applicationContext, StudioDatabase::class.java, "voice_studio.db")
                .build()
    }
}
