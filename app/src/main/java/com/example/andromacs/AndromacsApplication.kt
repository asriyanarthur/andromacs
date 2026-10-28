package com.example.andromacs

import android.app.Application
import com.example.andromacs.app.AppContainer

/**
 * Application-level manual DI container (OQ-009), shared by the activity and
 * [com.example.andromacs.core.mirror.MirrorSyncWorker] (T-020).
 */
class AndromacsApplication : Application() {

    val container: AppContainer by lazy { AppContainer(this) }
}
