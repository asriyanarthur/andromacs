package com.example.andromacs.core.emacs

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Collections

/** A started sidecar process's stdio and a best-effort cleanup action. */
data class LaunchedEmacsProcess(
    val input: InputStream,
    val output: OutputStream,
    val close: () -> Unit = {},
    /** Last stderr lines for diagnostics (bounded, never blocks the sidecar). */
    val stderrTail: () -> String = { "" },
)

/**
 * Starts a process from an already validated [ProcessSpec] (T-046).
 *
 * The launch itself is platform wiring: [JvmProcessLauncher] is a plain
 * `ProcessBuilder` implementation usable on the JVM and Android.
 */
fun interface EmacsProcessLauncher {
    fun launch(spec: ProcessSpec): LaunchedEmacsProcess
}

/**
 * JVM/Android launcher built on [ProcessBuilder] with the argv list from
 * [ProcessSpec.commandLine] (T-045/T-046).
 *
 * No shell is involved: every list element becomes exactly one argv entry, so
 * `;`, `&&`, `|` or `$()` stay literal arguments. The environment is replaced
 * with the filtered [ProcessSpec.environment] (never inherited wholesale).
 *
 * stderr is drained by a daemon thread and only the last few lines are kept
 * (see [LaunchedEmacsProcess.stderrTail]): a chatty sidecar must never block on
 * a full pipe, and `ProcessBuilder.Redirect.DISCARD` is not available on
 * Android (verified on an emulator: `NoSuchFieldError` on API 35).
 */
class JvmProcessLauncher : EmacsProcessLauncher {

    override fun launch(spec: ProcessSpec): LaunchedEmacsProcess {
        val directory = spec.workingDirectory.toFile()
        if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) {
            throw IOException("Cannot create working directory: $directory")
        }
        val builder = ProcessBuilder(spec.commandLine()).directory(directory)
        builder.environment().clear()
        builder.environment().putAll(spec.environment)
        val process = builder.start()

        val tail = Collections.synchronizedList(mutableListOf<String>())
        val drain = Thread({
            try {
                process.errorStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        synchronized(tail) {
                            tail += line
                            while (tail.size > STDERR_TAIL_LINES) tail.removeAt(0)
                        }
                    }
                }
            } catch (_: IOException) {
                // The process is gone; nothing to drain.
            }
        }, "emacs-stderr")
        drain.isDaemon = true
        drain.start()

        return LaunchedEmacsProcess(
            input = process.inputStream,
            output = process.outputStream,
            close = {
                runCatching { process.destroy() }
                runCatching { drain.join(STDERR_JOIN_MILLIS) }
            },
            stderrTail = { synchronized(tail) { tail.joinToString("\n") } },
        )
    }

    private companion object {
        private const val STDERR_TAIL_LINES = 20
        private const val STDERR_JOIN_MILLIS = 500L
    }
}
