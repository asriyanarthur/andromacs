package com.example.andromacs.feature.diagnostics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.andromacs.app.AppVersion
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventLog
import com.example.andromacs.core.logging.LogFormatter
import com.example.andromacs.core.logging.LogRecord
import com.example.andromacs.core.logging.TimingStat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Snapshot shown on the diagnostics screen (T-073 / S-013 FR-6). */
data class DiagnosticsUiState(
    val stats: List<TimingStat> = emptyList(),
    val recent: List<LogRecord> = emptyList(),
    val logPath: String? = null,
    val appVersion: AppVersion = AppVersion.current,
)

/**
 * Reads the in-memory journal for the diagnostics screen (T-073).
 *
 * Everything shown here already lives in [EventLog]; the ViewModel only takes
 * snapshots, so refreshing never touches the disk. Stats are sorted by total
 * time because the point of the screen is "where does it slow down".
 */
class DiagnosticsViewModel(
    private val eventLog: EventLog = AppLog.log,
    private val logPath: String? = null,
    private val appVersion: AppVersion = AppVersion.current,
) : ViewModel() {

    private val _state = MutableStateFlow(
        DiagnosticsUiState(logPath = logPath, appVersion = appVersion),
    )

    val state: StateFlow<DiagnosticsUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        _state.value = DiagnosticsUiState(
            stats = eventLog.stats().sortedByDescending { it.totalMillis },
            recent = eventLog.recentRecords(),
            logPath = logPath,
            appVersion = appVersion,
        )
    }

    /** Clears the in-memory ring and the duration/counter aggregates. */
    fun clear() {
        eventLog.clearRecent()
        eventLog.resetCounters()
        refresh()
    }

    /** Plain-text report for the clipboard (S-013 US-17). */
    fun report(): String {
        val stats = eventLog.stats().sortedByDescending { it.totalMillis }
        val recent = eventLog.recentRecords()
        return buildString {
            appendLine("Диагностика andromacs")
            appendLine("Версия: ${appVersion.release}, сборка: ${appVersion.buildLabel}")
            appendLine("Файл журнала: ${logPath ?: "недоступен"}")
            appendLine()
            appendLine("Производительность:")
            if (stats.isEmpty()) {
                appendLine("  нет данных")
            } else {
                for (stat in stats) {
                    appendLine(
                        "  ${stat.name}: вызовов ${stat.count}, " +
                            "среднее ${stat.averageMillis} мс, " +
                            "макс ${stat.maxMillis} мс",
                    )
                }
            }
            appendLine()
            appendLine("Последние события:")
            if (recent.isEmpty()) {
                appendLine("  нет данных")
            } else {
                for (record in recent) appendLine(LogFormatter.format(record))
            }
        }
    }

    companion object {
        fun factory(eventLog: EventLog, logPath: String?): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(DiagnosticsViewModel::class.java)) {
                        "Unknown ViewModel class: ${modelClass.name}"
                    }
                    return DiagnosticsViewModel(eventLog = eventLog, logPath = logPath) as T
                }
            }
    }
}
