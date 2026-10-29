package com.example.andromacs.feature.properties

/**
 * One editable `:KEY: value` row (T-051). Values are trimmed for display and
 * stored verbatim on save.
 */
data class PropertyRow(
    val key: String,
    val value: String,
)

enum class PropertiesFailure {
    LOAD_FAILED,
    NOT_FOUND,
    INVALID_KEY,
    DUPLICATE_KEY,
    MALFORMED_BLOCK,
    MIRROR_STALE,
    CONFLICT,
    FILE_MISSING,
    SAVE_ERROR,
}

sealed interface PropertiesLoad {
    data class Loaded(
        val title: String,
        val properties: List<PropertyRow>,
        val raw: ByteArray,
    ) : PropertiesLoad

    data class Failed(val failure: PropertiesFailure) : PropertiesLoad
}

sealed interface PropertiesSave {
    data object Saved : PropertiesSave

    data class Failed(
        val failure: PropertiesFailure,
        val key: String? = null,
    ) : PropertiesSave
}

/**
 * Properties editor boundary (S-009 FR-2, T-051).
 *
 * `raw` is the mirror file bytes the properties were read from; saving applies
 * the edits to that snapshot and writes through the existing save pipeline
 * (conflicts surface as [PropertiesFailure.CONFLICT]).
 */
interface PropertiesRepository {

    suspend fun load(relativePath: String, startLine: Int): PropertiesLoad

    suspend fun save(
        relativePath: String,
        startLine: Int,
        raw: ByteArray,
        properties: List<PropertyRow>,
    ): PropertiesSave
}
