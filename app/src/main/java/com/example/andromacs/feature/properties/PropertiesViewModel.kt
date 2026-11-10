package com.example.andromacs.feature.properties

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.andromacs.core.editor.PropertiesEditor
import com.example.andromacs.core.logging.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

/** UI state of the properties editor (T-051). */
data class PropertiesUiState(
    val loading: Boolean = true,
    val title: String = "",
    val rows: List<PropertyRow> = emptyList(),
    val originalRows: List<PropertyRow> = emptyList(),
    val raw: ByteArray? = null,
    val busy: Boolean = false,
    val invalidRows: Set<Int> = emptySet(),
    val failure: PropertiesFailure? = null,
    val saved: Boolean = false,
) {
    val dirty: Boolean get() = rows != originalRows

    val canSave: Boolean
        get() = !loading && !busy && !saved && dirty && invalidRows.isEmpty()
}

/**
 * Edits the `:PROPERTIES:` drawer of one headline (S-009 FR-2, T-051).
 *
 * Keys are validated live (empty/whitespace/colon/`END`; case-insensitive
 * duplicates mark both rows). Saving sends the row diff with the original
 * snapshot to [PropertiesRepository], which applies it and writes through the
 * existing save pipeline.
 */
class PropertiesViewModel(
    private val repository: PropertiesRepository,
    private val relativePath: String,
    private val startLine: Int,
) : ViewModel() {

    private val _state = MutableStateFlow(PropertiesUiState())

    val state: StateFlow<PropertiesUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, failure = null, saved = false) }
            when (val loaded = repository.load(relativePath, startLine)) {
                is PropertiesLoad.Failed -> _state.update {
                    it.copy(loading = false, failure = loaded.failure)
                }

                is PropertiesLoad.Loaded -> _state.update {
                    it.copy(
                        loading = false,
                        title = loaded.title,
                        rows = loaded.properties,
                        originalRows = loaded.properties,
                        raw = loaded.raw,
                        failure = null,
                    )
                }
            }
        }
    }

    fun onKeyChanged(index: Int, key: String) {
        _state.update { current ->
            if (index !in current.rows.indices) return@update current
            current.withRows(current.rows.toMutableList().also { it[index] = it[index].copy(key = key) })
        }
    }

    fun onValueChanged(index: Int, value: String) {
        _state.update { current ->
            if (index !in current.rows.indices) return@update current
            current.withRows(
                current.rows.toMutableList().also { it[index] = it[index].copy(value = value) },
            )
        }
    }

    fun addRow() {
        _state.update { current ->
            current.withRows(current.rows + PropertyRow(key = "", value = ""))
        }
    }

    fun removeRow(index: Int) {
        _state.update { current ->
            if (index !in current.rows.indices) return@update current
            current.withRows(current.rows.toMutableList().also { it.removeAt(index) })
        }
    }

    fun save() {
        AppLog.event("ui.properties.save")
        val current = _state.value
        if (!current.canSave) return
        val raw = current.raw ?: return

        val (invalid, problem) = validate(current.rows)
        if (invalid.isNotEmpty()) {
            _state.update { it.copy(invalidRows = invalid, failure = problem) }
            return
        }

        _state.update { it.copy(busy = true, failure = null, invalidRows = emptySet()) }
        viewModelScope.launch {
            val result = try {
                AppLog.measureSuspend(PERF_PROPERTIES_SAVE) {
                    repository.save(relativePath, startLine, raw, current.rows)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                PropertiesSave.Failed(PropertiesFailure.SAVE_ERROR)
            }
            _state.update {
                when (result) {
                    PropertiesSave.Saved -> it.copy(busy = false, saved = true)
                    is PropertiesSave.Failed -> it.copy(
                        busy = false,
                        failure = result.failure,
                    )
                }
            }
        }
    }

    private fun PropertiesUiState.withRows(rows: List<PropertyRow>): PropertiesUiState {
        val (invalid, problem) = validate(rows)
        return copy(rows = rows, invalidRows = invalid, failure = problem, saved = false)
    }

    private fun validate(rows: List<PropertyRow>): Pair<Set<Int>, PropertiesFailure?> {
        val invalid = mutableSetOf<Int>()
        var failure: PropertiesFailure? = null
        val seen = mutableMapOf<String, Int>()

        rows.forEachIndexed { index, row ->
            val key = row.key.trim()
            when {
                key.isEmpty() -> if (row.value.isNotBlank()) {
                    invalid += index
                    failure = PropertiesFailure.INVALID_KEY
                }

                !PropertiesEditor.isValidKey(key) -> {
                    invalid += index
                    failure = PropertiesFailure.INVALID_KEY
                }

                else -> {
                    val normalized = key.uppercase(Locale.ROOT)
                    val previous = seen.put(normalized, index)
                    if (previous != null) {
                        invalid += previous
                        invalid += index
                        failure = PropertiesFailure.DUPLICATE_KEY
                    }
                }
            }
        }
        return invalid to failure
    }

    companion object {
        private const val PERF_PROPERTIES_SAVE = "perf.properties.save"

        fun factory(
            repository: PropertiesRepository,
            relativePath: String,
            startLine: Int,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(PropertiesViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return PropertiesViewModel(repository, relativePath, startLine) as T
            }
        }
    }
}
