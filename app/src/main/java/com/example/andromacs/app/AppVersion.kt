package com.example.andromacs.app

import com.example.andromacs.BuildConfig

/**
 * Build identity of the installed APK (T-106).
 *
 * `versionName`/`versionCode` change only at release time, so on their own
 * they do not answer the user's question «какая сейчас версия?» — they are
 * `0.1.0 (1)` for every build since M0. The short git commit does: it is
 * baked into `BuildConfig` at build time (see `app/build.gradle.kts`) and is
 * `unknown` outside a git checkout.
 *
 * Plain Kotlin without Android dependencies: the settings screen, the
 * diagnostics screen and the copied diagnostics report all read it, and unit
 * tests cover the formatting without a device.
 */
data class AppVersion(
    /** `versionName` from the manifest, e.g. `0.1.0`. */
    val versionName: String,
    /** `versionCode` from the manifest — the release build number. */
    val versionCode: Int,
    /** Build variant: `debug` or `release`. */
    val buildType: String,
    /** Short git commit of the source tree, `+dirty` for a modified tree. */
    val gitCommit: String,
) {

    /**
     * Release version and build number, e.g. `0.1.0 (1)`.
     *
     * Deliberately does *not* claim to identify the build — use [commitLabel]
     * for that.
     */
    val release: String
        get() = "$versionName ($versionCode)"

    /**
     * Source revision of this build, in a form fit for a user-facing line.
     *
     * - `f45587a` — clean checkout;
     * - `f45587a (незакоммиченные изменения)` — the tree had local edits, so
     *   the APK matches no commit;
     * - `неизвестно` — built outside a git checkout.
     */
    val commitLabel: String
        get() = when {
            gitCommit.isEmpty() || gitCommit == UNKNOWN_COMMIT -> UNKNOWN_COMMIT_LABEL
            gitCommit.endsWith(DIRTY_SUFFIX) ->
                "${gitCommit.removeSuffix(DIRTY_SUFFIX)} (незакоммиченные изменения)"
            else -> gitCommit
        }

    /** Build variant in a user-facing form: `отладочная` / `выпускная`. */
    val buildTypeLabel: String
        get() = when (buildType.lowercase()) {
            "debug" -> "отладочная"
            "release" -> "выпускная"
            else -> buildType
        }

    /**
     * One line for the settings screen: `f45587a, отладочная`.
     */
    val buildLabel: String
        get() = "$commitLabel, $buildTypeLabel"

    companion object {
        /** The version of the running APK. */
        val current: AppVersion = AppVersion(
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            buildType = BuildConfig.BUILD_TYPE,
            gitCommit = BuildConfig.GIT_COMMIT,
        )

        /** Suffix the build script adds to a commit of a modified tree. */
        const val DIRTY_SUFFIX = "+dirty"

        /** Value the build script writes when git is unavailable. */
        const val UNKNOWN_COMMIT = "unknown"

        /** Shown to the user when the commit is unknown. */
        const val UNKNOWN_COMMIT_LABEL = "неизвестно"
    }
}
