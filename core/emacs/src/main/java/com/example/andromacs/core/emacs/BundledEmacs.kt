package com.example.andromacs.core.emacs

import java.io.File
import java.nio.file.Files
import java.nio.file.Path

/**
 * Resolved locations of the Emacs distribution bundled into the APK (ADR-0012).
 *
 * The executable is the Termux/bionic ELF shipped as `jniLibs/<abi>/libemacs.so`
 * and therefore extracted by the installer into `nativeLibraryDir` (Android
 * refuses to `exec` files from the writable app directory, but allows
 * `nativeLibraryDir`, which is read-only and ABI-filtered).  Its Lisp/`etc`
 * tree is plain data and lives in the app's `filesDir`; the bridge module is
 * loaded with `-l` at startup.
 *
 * The sidecar needs to know where its data is because the binary was built for
 * the Termux prefix; [environment] carries that mapping for the child process.
 */
data class BundledEmacsInstall(
    val executable: Path,
    val dataDirectory: Path,
    val initFile: Path,
    val environment: Map<String, String>,
) {
    /** argv for `emacs -Q --batch -l <bridge>`; no shell, one entry per token. */
    fun arguments(): List<String> = listOf("-Q", "--batch", "-l", initFile.toString())
}

/**
 * Locates the bundled distribution (S-010). Pure JVM: every check is a file
 * existence check, so it is unit-testable and cheap enough for the settings UI.
 *
 * A missing binary/data tree is a normal state (ADR-0024, OQ-049): callers fall back to
 * [NoopEmacsEngine] and the UI reports the bundled engine as unavailable.
 */
object BundledEmacs {

    /** Name the ELF is packed under (Android only packages `lib*.so`). */
    const val EXECUTABLE_NAME = "libemacs.so"

    /** Bridge module installed next to the Lisp tree. */
    const val INIT_FILE_NAME = "andromacs-bridge.el"

    /** Emacs' arch-independent data, extracted from the bundled zip asset. */
    const val LISP_DIRECTORY = "lisp"
    const val ETC_DIRECTORY = "etc"

    /**
     * Returns the install description when the bundled distribution is present,
     * `null` otherwise.
     *
     * @param nativeLibraryDir `ApplicationInfo.nativeLibraryDir`
     * @param dataDirectory extracted data root (`filesDir/emacs/<version>`)
     */
    fun resolve(nativeLibraryDir: Path?, dataDirectory: Path): BundledEmacsInstall? {
        if (nativeLibraryDir == null) return null
        val executable = nativeLibraryDir.resolve(EXECUTABLE_NAME)
        val lisp = dataDirectory.resolve(LISP_DIRECTORY)
        val etc = dataDirectory.resolve(ETC_DIRECTORY)
        val init = dataDirectory.resolve(INIT_FILE_NAME)
        if (!Files.isRegularFile(executable) || !Files.isRegularFile(init)) return null
        if (!Files.isDirectory(lisp) || !Files.isDirectory(etc)) return null
        return BundledEmacsInstall(
            executable = executable,
            dataDirectory = dataDirectory,
            initFile = init,
            environment = mapOf(
                "EMACSLOADPATH" to lisp.toString(),
                "EMACSDATA" to etc.toString(),
            ),
        )
    }

    /** Convenience overload for Android callers that only have a [File]. */
    fun resolve(nativeLibraryDir: File?, dataDirectory: File): BundledEmacsInstall? =
        resolve(nativeLibraryDir?.toPath(), dataDirectory.toPath())
}

/** Cheap, allocation-free view of the bundled engine for the settings screen. */
data class BundledEmacsStatus(
    val bundledInBuild: Boolean = false,
    val version: String = "",
    val installed: Boolean = false,
    val executablePresent: Boolean = false,
) {
    /** The engine can be started from this build right now. */
    val available: Boolean get() = bundledInBuild && installed && executablePresent
}
