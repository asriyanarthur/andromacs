package com.example.andromacs

import android.app.Application
import com.example.andromacs.app.AppContainer
import com.example.andromacs.core.logging.AppLog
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

    /** Absolute path of the diagnostics file, or `null` when there is no log. */
    var diagnosticsLogPath: String? = null
        private set

    override fun onCreate() {
        super.onCreate()
        installDiagnostics()
        // Logged after the journal is installed so the file/logcat sink sees it.
        AppLog.event("lifecycle.app.start", EventKind.LIFECYCLE)
        // Optional engine (ADR-0005): load `emacs_engine_enabled` in the
        // background; the app keeps using Noop until it is turned on (T-046).
        container.applicationScope.launch { container.refreshEmacsEngine() }
    }

    /**
     * Single owner of the [EventLog] instance: [AppContainer] reads it back via
     * [AppLog.log], so UI and DI see exactly the same journal.
     */
    private fun installDiagnostics() {
        val eventLog = EventLog()
        val logDirectory = getExternalFilesDir(null) ?: filesDir
        val logFile = File(logDirectory, DIAGNOSTICS_LOG_NAME)
        eventLog.addSink(LogcatSink(statOf = eventLog::stat))
        eventLog.addSink(FileLogSink(logFile))
        AppLog.install(eventLog)
        diagnosticsLogPath = logFile.absolutePath
    }

    private companion object {
        const val DIAGNOSTICS_LOG_NAME = "diagnostics.log"
    }
}
