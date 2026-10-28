package com.example.orgdroid.app

/**
 * App-level constants shared between UI and tests.
 *
 * The bootstrap message is asserted verbatim by `BuildInfoTest` and by the
 * instrumented smoke test `MainActivityBootstrapTest` (S-001 AC-1).
 */
object BuildInfo {
    const val APP_NAME = "OrgDroid"
    const val PACKAGE_NAME = "com.example.orgdroid"
    const val VERSION_NAME = "0.1.0"

    const val BOOTSTRAP_MESSAGE = "$APP_NAME: SDD bootstrap successful"
}
