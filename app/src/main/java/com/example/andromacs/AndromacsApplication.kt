package com.example.andromacs

import android.app.Application
import com.example.andromacs.app.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Application-level manual DI container (OQ-009), shared by the activity and
 * [com.example.andromacs.core.mirror.MirrorSyncWorker] (T-020).
 */
class AndromacsApplication : Application() {

    val container: AppContainer by lazy { AppContainer(this) }

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        // Optional engine (ADR-0005): load `emacs_engine_enabled` in the
        // background; the app keeps using Noop until it is turned on (T-046).
        applicationScope.launch { container.refreshEmacsEngine() }
    }
}
