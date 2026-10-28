package com.example.andromacs.app

/**
 * App-level constants shared between UI and tests.
 *
 * The bootstrap message is asserted verbatim by `BuildInfoTest` (S-001 AC-1).
 * Since M1 (T-011) it is no longer the launch screen: MainActivity shows the
 * folder setup flow instead, but the constant is kept for the S-001 regression
 * test.
 */
object BuildInfo {
    const val APP_NAME = "andromacs"
    const val PACKAGE_NAME = "com.example.andromacs"
    const val VERSION_NAME = "0.1.0"

    const val BOOTSTRAP_MESSAGE = "$APP_NAME: SDD bootstrap successful"
}
