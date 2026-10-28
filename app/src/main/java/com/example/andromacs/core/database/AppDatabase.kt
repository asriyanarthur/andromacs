package com.example.andromacs.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Rebuildable local index of Org files/headlines (S-006, ADR-0004).
 *
 * **Not the source of truth:** deleting this database loses no user data; the
 * next index pass rebuilds it from the mirror. `exportSchema = false` is
 * deliberate: there are no hand-written migrations, and schema history is not a
 * product artifact for a disposable cache. An incompatible version falls back
 * to destructive recreation.
 */
@Database(
    entities = [OrgFileEntity::class, HeadlineEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun indexDao(): IndexDao

    companion object {
        const val NAME: String = "org-index.db"

        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                NAME,
            )
                // Cache only (ADR-0004): a schema change may drop and rebuild.
                .fallbackToDestructiveMigration()
                .build()
    }
}
