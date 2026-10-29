package com.example.andromacs.core.emacs

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** A started sidecar process's stdio and a best-effort cleanup action. */
data class LaunchedEmacsProcess(
    val input: InputStream,
    val output: OutputStream,
    val close: () -> Unit = {},
)

/**
 * Starts a process from an already validated [ProcessSpec] (T-046).
 *
 * The launch itself is platform wiring: [JvmProcessLauncher] is a plain
 * `ProcessBuilder` implementation usable on the JVM and Android; a real
 * Android device run is still unverified (no SDK).
 */
fun interface EmacsProcessLauncher {
    fun launch(spec: ProcessSpec): LaunchedEmacsProcess
}

/**
 * JVM launcher built on [ProcessBuilder] with the argv list from
 * [ProcessSpec.commandLine] (T-045/T-046).
 *
 * No shell is involved: every list element becomes exactly one argv entry, so
 * `;`, `&&`, `|` or `$()` stay literal arguments. The environment is replaced
 * with the filtered [ProcessSpec.environment] (never inherited wholesale).
 * stderr is discarded so a chatty sidecar cannot block on a full pipe; stdout
 * is the NDJSON channel.
 */
class JvmProcessLauncher : EmacsProcessLauncher {

    override fun launch(spec: ProcessSpec): LaunchedEmacsProcess {
        val directory = spec.workingDirectory.toFile()
        if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) {
            throw IOException("Cannot create working directory: $directory")
        }
        val builder = ProcessBuilder(spec.commandLine())
            .directory(directory)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
        builder.environment().clear()
        builder.environment().putAll(spec.environment)
        val process = builder.start()
        return LaunchedEmacsProcess(
            input = process.inputStream,
            output = process.outputStream,
            close = { runCatching { process.destroy() } },
        )
    }
}
