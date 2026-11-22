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
 *
 * v2 (T-172, S-031 FR-A3) adds `headlines.plannedKind`; no hand-written
 * migration: the schema change drops the cache and the regular index pass
 * (S-025) refills it, because the source of truth is the mirrored `.org` files.
 *
 * v3 (T-232, S-021 FR-5 ред. M50) adds `headlines.isDone` — the per-file done
 * flag. Same destructive fallback: the recreated cache is empty, so the next
 * index pass (onStart sync → `IndexScheduling`, S-025) reindexes every file
 * with its effective keyword set; no row without `isDone` survives (AC-9).
 *
 * v4 (T-234, S-009 §18 FR-ID1) adds `headlines.orgId` (+ its index) — the
 * `:ID:` property for `[[id:…]]` link resolution. Same destructive fallback:
 * the recreated cache is empty until the next index pass refills it with
 * `orgId` populated; id lookups find nothing before that (the «не найден»
 * dialog, FR-ID5), never stale rows without the column.
 */
@Database(
    entities = [OrgFileEntity::class, HeadlineEntity::class],
    version = 4,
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
