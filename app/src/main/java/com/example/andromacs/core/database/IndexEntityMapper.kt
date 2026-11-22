package com.example.andromacs.core.database

import com.example.andromacs.core.parser.HeadlineIndexRow
import com.example.andromacs.core.parser.OrgFileIndexRow
import com.example.andromacs.core.parser.OrgIndexRows
/**
 * Pure row → Room entity mapping (T-033).
 *
 * The parser owns the Org → row mapping (JVM-tested); this adapter keeps Room
 * annotations in `:app` and adds no logic beyond copying fields.
 */
internal fun OrgFileIndexRow.toEntity(): OrgFileEntity = OrgFileEntity(
    relativePath = relativePath,
    sha256Hex = sha256Hex,
    sizeBytes = sizeBytes,
    mtimeMillis = mtimeMillis,
    syncedAtMillis = syncedAtMillis,
)

internal fun HeadlineIndexRow.toEntity(): HeadlineEntity = HeadlineEntity(
    filePath = filePath,
    headlineIndex = headlineIndex,
    level = level,
    todoKeyword = todoKeyword,
    priority = priority,
    title = title,
    tags = tagsJson,
    startLine = startLine,
    endLine = endLine,
    plannedDate = plannedDate,
    plannedKind = plannedKind,
    isDone = isDone,
    orgId = orgId,
)

internal data class IndexEntities(
    val file: OrgFileEntity,
    val headlines: List<HeadlineEntity>,
)

internal fun OrgIndexRows.toEntities(): IndexEntities = IndexEntities(
    file = file.toEntity(),
    headlines = headlines.map(HeadlineIndexRow::toEntity),
)

internal fun OrgFileEntity.toRow(): OrgFileIndexRow = OrgFileIndexRow(
    relativePath = relativePath,
    sha256Hex = sha256Hex,
    sizeBytes = sizeBytes,
    mtimeMillis = mtimeMillis,
    syncedAtMillis = syncedAtMillis,
)

internal fun HeadlineEntity.toRow(): HeadlineIndexRow = HeadlineIndexRow(
    filePath = filePath,
    headlineIndex = headlineIndex,
    level = level,
    todoKeyword = todoKeyword,
    priority = priority,
    title = title,
    tagsJson = tags,
    startLine = startLine,
    endLine = endLine,
    plannedDate = plannedDate,
    plannedKind = plannedKind,
    isDone = isDone,
    orgId = orgId,
)
