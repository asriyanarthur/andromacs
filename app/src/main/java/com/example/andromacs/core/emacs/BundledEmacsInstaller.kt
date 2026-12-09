package com.example.andromacs.core.emacs

import android.content.Context
import android.util.Log
import com.example.andromacs.BuildConfig
import java.io.File
import java.io.IOException
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Installs the Emacs data tree bundled into the APK (ADR-0012, S-010).
 *
 * The executable needs no work at runtime: `jniLibs/<abi>/libemacs.so` is
 * extracted by Android into `nativeLibraryDir` at install time (the build sets
 * `useLegacyPackaging = true` for exactly this reason).  The Lisp/`etc` tree is
 * a single zip asset; it is unpacked once into `filesDir/emacs/<version>/` and
 * stamped, so later starts only compare the stamp.
 *
 * Nothing here touches user data or the mirror; extraction failures leave the
 * bundled engine unavailable and the app fully usable (ADR-0024, OQ-049).
 */
class BundledEmacsInstaller(
    context: Context,
    private val version: String = BuildConfig.EMACS_DIST_VERSION,
    private val bundledInBuild: Boolean = BuildConfig.EMACS_DIST_BUNDLED,
) {

    private val appContext: Context = context.applicationContext
    private val root: File = File(appContext.filesDir, DIRECTORY)
    private val dataDirectory: File = File(root, version)
    private val stampFile: File = File(root, STAMP_FILE)
    private val nativeLibraryDir: File? = appContext.applicationInfo?.nativeLibraryDir?.let(::File)

    private val mutex = Mutex()

    /** Asset name produced by `scripts/emacs-dist.py`. */
    private val dataAsset: String = "emacs/emacs-$version-data.zip"

    private val bridgeAsset: String = "emacs/${BundledEmacs.INIT_FILE_NAME}"

    /**
     * Cheap status for the settings screen: no extraction, no asset reads.
     * `installed` means the stamp version matches this build.
     */
    fun status(): BundledEmacsStatus {
        val executable = nativeLibraryDir?.let { File(it, BundledEmacs.EXECUTABLE_NAME) }
        val installed = runCatching {
            stampFile.isFile &&
                stampFile.readText().trim() == version &&
                File(dataDirectory, BundledEmacs.INIT_FILE_NAME).isFile
        }.getOrDefault(false)
        return BundledEmacsStatus(
            bundledInBuild = bundledInBuild,
            version = version,
            installed = installed,
            executablePresent = executable?.isFile == true,
        )
    }

    /**
     * Unpacks the data asset if needed and resolves the bundled install.
     *
     * @return the install, or `null` when this build or installation has no
     *   bundled engine, or extraction failed
     */
    suspend fun ensureInstalled(): BundledEmacsInstall? {
        if (!bundledInBuild) return null
        // The data tree alone cannot run the engine: when the executable is not
        // in this installation there is nothing to unpack (ADR-0024: the engine
        // is then unavailable, not an error).
        val libraryDir = nativeLibraryDir ?: return null
        if (!File(libraryDir, BundledEmacs.EXECUTABLE_NAME).isFile) return null
        return withContext(Dispatchers.IO) {
            mutex.withLock {
                try {
                    if (!isCurrent()) {
                        extract()
                    } else {
                        // The bridge is a normal asset (not part of the pinned
                        // distribution zip), so an app update must refresh it
                        // even when the data version is unchanged.
                        copyBridge()
                    }
                    BundledEmacs.resolve(nativeLibraryDir, dataDirectory).also { install ->
                        if (install == null) {
                            Log.w(
                                TAG,
                                "bundled Emacs is unusable: executable=$nativeLibraryDir/" +
                                    "${BundledEmacs.EXECUTABLE_NAME}, data=$dataDirectory",
                            )
                        }
                    }
                } catch (error: Exception) {
                    // Never crash the app because the optional engine is broken.
                    Log.w(TAG, "cannot install bundled Emacs data", error)
                    null
                }
            }
        }
    }

    private fun isCurrent(): Boolean =
        stampFile.isFile &&
            stampFile.readText().trim() == version &&
            File(dataDirectory, BundledEmacs.LISP_DIRECTORY).isDirectory &&
            File(dataDirectory, BundledEmacs.ETC_DIRECTORY).isDirectory &&
            File(dataDirectory, BundledEmacs.INIT_FILE_NAME).isFile

    /**
     * Replaces the data tree for this version.  A different (older or newer)
     * distribution is removed first so no stale `.elc` files survive an update.
     */
    private fun extract() {
        if (root.exists()) root.deleteRecursively()
        if (!dataDirectory.mkdirs()) throw IOException("Cannot create $dataDirectory")

        appContext.assets.open(dataAsset).use { stream ->
            ZipInputStream(stream.buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    // Entries are produced by our own build script, but a zip
                    // slip would write outside filesDir: reject it anyway.
                    val target = File(dataDirectory, entry.name)
                    if (!target.canonicalPath.startsWith(dataDirectory.canonicalPath + File.separator)) {
                        throw IOException("Refusing entry outside ${dataDirectory.name}: ${entry.name}")
                    }
                    if (entry.isDirectory) {
                        target.mkdirs()
                    } else {
                        target.parentFile?.mkdirs()
                        target.outputStream().use { output -> zip.copyTo(output, BUFFER_SIZE) }
                    }
                    zip.closeEntry()
                }
            }
        }

        copyBridge()
        stampFile.writeText(version)
    }

    /** Installs (or refreshes) the bridge module next to the data tree. */
    private fun copyBridge() {
        appContext.assets.open(bridgeAsset).use { input ->
            File(dataDirectory, BundledEmacs.INIT_FILE_NAME).outputStream().use { output ->
                input.copyTo(output, BUFFER_SIZE)
            }
        }
    }

    companion object {
        private const val TAG = "AndromacsEmacs"
        private const val DIRECTORY = "emacs"
        private const val STAMP_FILE = "installed.version"
        private const val BUFFER_SIZE = 64 * 1024
    }
}
