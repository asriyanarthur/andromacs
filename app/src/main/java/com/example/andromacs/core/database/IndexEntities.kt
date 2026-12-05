package com.example.andromacs.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Cached metadata of one indexed Org file (S-006 FR-1, T-033).
 *
 * Room is a rebuildable cache; [relativePath] and [sha256Hex] are the keys used
 * to compare against the mirror/manifest (ADR-0004). No file content is stored
 * here.
 */
@Entity(tableName = "org_files")
data class OrgFileEntity(
    @PrimaryKey val relativePath: String,
    val sha256Hex: String,
    val sizeBytes: Long,
    val mtimeMillis: Long?,
    val syncedAtMillis: Long,
)

/**
 * Cached headline row (S-006 FR-1/FR-4, T-033).
 *
 * `(filePath, startLine)` is unique; `headlineIndex` preserves source order
 * (pre-order) for deterministic reads. [tags] is a JSON array string produced by
 * `TagJsonCodec` — tags are not searched in M5, so a separate join table is
 * unnecessary cache complexity. [plannedDate] keeps raw Org planning text
 * (deadline preferred) for M6 agenda; normalization is not part of M5.
 * [plannedKind] is the kind of that date — `"deadline"`/`"scheduled"`/`"body"`/`null`
 * (S-031 FR-A1/FR-A3, T-172; `"body"` — T-303). It is a derived cache value
 * like the rest of the table, so a schema change is covered by the destructive
 * fallback + reindex.
 * [isDone] is whether [todoKeyword] is done in the effective keyword set of
 * the row's file (T-232, S-021 FR-5 ред. M50) — derived the same way, schema
 * v3, destructive fallback + reindex.
 * [orgId] is the headline's `:ID:` property for `[[id:…]]` link resolution
 * (T-234, S-009 §18 FR-ID1) — derived the same way, schema v4, destructive
 * fallback + reindex; the column is indexed for the id lookup.
 */
@Entity(
    tableName = "headlines",
    indices = [
        Index(value = ["filePath", "startLine"], unique = true),
        Index(value = ["todoKeyword"]),
        Index(value = ["plannedDate"]),
        Index(value = ["orgId"]),
    ],
)
data class HeadlineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val filePath: String,
    val headlineIndex: Int,
    val level: Int,
    val todoKeyword: String?,
    val priority: String?,
    val title: String,
    val tags: String,
    val startLine: Int,
    val endLine: Int,
    val plannedDate: String?,
    val plannedKind: String? = null,
    val isDone: Boolean = false,
    val orgId: String? = null,
)
