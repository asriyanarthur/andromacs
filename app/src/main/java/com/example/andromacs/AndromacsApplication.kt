package com.example.andromacs

import android.app.Application
import com.example.andromacs.app.AppContainer
import com.example.andromacs.app.ParserWarmUpRunner
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.CrashLogHandler
import com.example.andromacs.core.logging.EventKind
import com.example.andromacs.core.logging.EventLog
import com.example.andromacs.core.logging.FileLogSink
import com.example.andromacs.core.logging.LogcatSink
import java.io.File
import kotlinx.coroutines.launch

/**
 * Application-level manual DI container (OQ-009), shared by the activity and
 * [com.example.andromacs.core.mirror.MirrorSyncWorker] (T-020).
 *
 * Also installs the process-wide diagnostics journal (T-073 / S-013 FR-5) once
 * for the whole process: Logcat for live debugging plus a rotating file that
 * can be shared without adb.
 */
class AndromacsApplication : Application() {

    val container: AppContainer by lazy { AppContainer(this) }

    /**
     * The diagnostics journal of this process.
     *
     * It is also installed into the process-wide [AppLog] facade, so the UI and
     * the DI container see exactly the same journal.
     */
    val eventLog: EventLog = EventLog()

    /**
     * Warms the parser up in the background (S-014 variant F, T-079).
     *
     * The first parse in a process is far slower than the following ones
     * (class loading and JIT warm-up of ART). Parsing a small synthetic
     * document at app start loads the parser classes before the user opens
     * their own file. The work happens on [AppContainer.applicationScope] — off
     * the main thread and off the UI path — and touches no user data.
     */
    val parserWarmUp: ParserWarmUpRunner by lazy {
        ParserWarmUpRunner(container.applicationScope, eventLog)
    }

    /** Absolute path of the diagnostics file, or `null` when there is no log. */
    var diagnosticsLogPath: String? = null
        private set

    /**
     * Absolute path of the crash log (T-323 file, T-335 exposure): the
     * diagnostics report appends its tail so a crash stack reaches the owner
     * with one copy, without adb.
     */
    var crashLogPath: String? = null
        private set

    override fun onCreate() {
        super.onCreate()
        installDiagnostics()
        // Logged after the journal is installed so the file/logcat sink sees it.
        AppLog.event("lifecycle.app.start", EventKind.LIFECYCLE)
        // The Emacs engine is mandatory and always on (ADR-0024): start it in
        // the background — the Lisp tree is unpacked on first use (T-046).
        container.applicationScope.launch { container.refreshEmacsEngine() }
        // Parser warm-up (S-014 variant F, T-079): background, non-blocking.
        parserWarmUp.start()
    }

    /**
     * Single owner of the [EventLog] instance: [AppContainer] reads it back via
     * [AppLog.log], so UI and DI see exactly the same journal.
     */
    private fun installDiagnostics() {
        val logDirectory = getExternalFilesDir(null) ?: filesDir
        val logFile = File(logDirectory, DIAGNOSTICS_LOG_NAME)
        eventLog.addSink(LogcatSink(statOf = eventLog::stat))
        eventLog.addSink(FileLogSink(logFile))
        AppLog.install(eventLog)
        diagnosticsLogPath = logFile.absolutePath
        // T-323: краш без adb сам оставляет след — стек + хвост журнала
        // пишутся синхронно до делегирования системному обработчику.
        val crashFile = File(logDirectory, CRASH_LOG_NAME)
        // T-335: путь открыт экрану диагностики — отчёт (копия) прикладывает
        // хвост краш-лога: владелец шлёт стек одним тапом, без adb.
        crashLogPath = crashFile.absolutePath
        Thread.setDefaultUncaughtExceptionHandler(
            CrashLogHandler(
                crashFile = crashFile,
                recentRecords = eventLog::recentRecords,
                previous = Thread.getDefaultUncaughtExceptionHandler(),
            ),
        )
    }

    private companion object {
        const val DIAGNOSTICS_LOG_NAME = "diagnostics.log"
        const val CRASH_LOG_NAME = "diagnostics-crash.log"
    }
}
