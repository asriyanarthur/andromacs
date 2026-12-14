package com.example.andromacs.feature.diagnostics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.andromacs.app.AppVersion
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.EventLog
import com.example.andromacs.core.logging.LogFormatter
import com.example.andromacs.core.logging.LogRecord
import com.example.andromacs.core.logging.TimingStat
import com.example.andromacs.feature.editor.EditorKeystrokeDiagnostics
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
    private val crashLogPath: String? = null,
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

    /**
     * Tail of the crash log (T-323 file, exposed T-335): the stack of the
     * last uncaught exception + the journal head it captured. `null` when
     * the file is missing (no crash since the last rotation) or unreadable —
     * the report must never fail because of it.
     *
     * One crash ≈ an EVENT line + a stack + 50 journal records; the cap keeps
     * a pathological file (a crash loop overwriting `.1`) bounded in the
     * clipboard payload.
     */
    private fun crashLogTail(): String? {
        val path = crashLogPath ?: return null
        return try {
            val lines = java.io.File(path).readLines()
            if (lines.isEmpty()) return null
            val tail = lines.takeLast(CRASH_LOG_REPORT_LINE_CAP)
            if (lines.size > CRASH_LOG_REPORT_LINE_CAP) {
                "…(показаны последние ${CRASH_LOG_REPORT_LINE_CAP} из ${lines.size} строк)\n" + tail.joinToString("\n")
            } else {
                tail.joinToString("\n")
            }
        } catch (_: java.io.IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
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
            typingTotals(recent)?.let { appendLine(it) }
            appendLine()
            appendLine("Последние события:")
            if (recent.isEmpty()) {
                appendLine("  нет данных")
            } else {
                for (record in recent) appendLine(LogFormatter.format(record))
            }
            // T-335: краш-лог — единственный след упавшего процесса (стек
            // живёт в logcat, которого у владельца нет): приложить целиком.
            val crash = crashLogTail()
            if (crash != null) {
                appendLine()
                appendLine("Краш-лог ($crashLogPath):")
                appendLine(crash)
            }
        }
    }

    /**
     * T-393, круг 3: куда ушли набранные символы — итоги сессии набора из
     * последней записи `perf.editor.keystroke` (счётчики накопительные, одной
     * записи достаточно). `null` — в журнале печати не было.
     */
    private fun typingTotals(recent: List<LogRecord>): String? {
        val record = recent.lastOrNull { it.name == EditorKeystrokeDiagnostics.PERF_KEYSTROKE }
            as? LogRecord.Timing ?: return null
        fun number(attribute: String): String = record.attributes[attribute] ?: "?"
        return "Набор текста (с открытия файла): " +
            "клавиш аппаратных ${number(EditorKeystrokeDiagnostics.ATTR_KEYS)}, " +
            "команд поля ${number(EditorKeystrokeDiagnostics.ATTR_COMMANDS)}, " +
            "отказов ${number(EditorKeystrokeDiagnostics.ATTR_STALE)}, " +
            "перезаписей поля ${number(EditorKeystrokeDiagnostics.ATTR_REWRITES)}"
    }

    companion object {
        /** Bound of the crash-log tail in the report (see [crashLogTail]). */
        private const val CRASH_LOG_REPORT_LINE_CAP = 400

        fun factory(eventLog: EventLog, logPath: String?, crashLogPath: String? = null): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(DiagnosticsViewModel::class.java)) {
                        "Unknown ViewModel class: ${modelClass.name}"
                    }
                    return DiagnosticsViewModel(
                        eventLog = eventLog,
                        logPath = logPath,
                        crashLogPath = crashLogPath,
                    ) as T
                }
            }
    }
}
