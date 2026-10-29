package com.example.andromacs.core.emacs

import java.nio.file.Path

/**
 * Safe process-launch specification for an external Emacs sidecar (T-045).
 *
 * This is data only: `:core:emacs` never starts a process (Android launcher is
 * T-046). The caller passes the list to `ProcessBuilder` **without a shell**, so
 * shell metacharacters remain literal arguments.
 */
data class ProcessSpec(
    val executable: Path,
    val arguments: List<String>,
    val workingDirectory: Path,
    val environment: Map<String, String>,
) {
    /** argv as an OS-level list; never concatenate into a shell string. */
    fun commandLine(): List<String> = listOf(executable.toString()) + arguments
}

object ProcessSpecBuilder {

    /** Small environment allowlist; avoids leaking app/system secrets. */
    val ENVIRONMENT_WHITELIST: Set<String> = setOf(
        "PATH",
        "HOME",
        "LANG",
        "LC_ALL",
        "TMPDIR",
        // Bundled Emacs (ADR-0012) was configured for the Termux prefix; these
        // two point it at the extracted Lisp/`etc` tree in filesDir.  The
        // binary itself finds its shared libraries through DT_RUNPATH=$ORIGIN.
        "EMACSLOADPATH",
        "EMACSDATA",
    )

    fun build(
        executable: Path,
        arguments: List<String>,
        workingDirectory: Path,
        allowedRoot: Path,
        environment: Map<String, String> = emptyMap(),
        allowedArgumentPaths: Set<Path> = emptySet(),
    ): ProcessSpec {
        require(executable.isAbsolute) { "executable must be absolute: $executable" }
        requireNoNul(executable.toString(), "executable")

        val root = allowedRoot.toAbsolutePath().normalize()
        val working = workingDirectory.toAbsolutePath().normalize()
        require(working.startsWith(root)) {
            "workingDirectory must be inside mirror root: $working"
        }

        val allowedPaths = allowedArgumentPaths.map { it.toAbsolutePath().normalize() }.toSet()
        for (argument in arguments) {
            requireNoNul(argument, "argument")
            if (argument.startsWith("~")) {
                throw IllegalArgumentException("Home-relative path argument is not allowed: $argument")
            }
            if (argument.startsWith("/")) {
                val path = try {
                    Path.of(argument).toAbsolutePath().normalize()
                } catch (error: Exception) {
                    throw IllegalArgumentException("Unsafe path argument: $argument", error)
                }
                require(path.startsWith(root) || path in allowedPaths) {
                    "Path argument is outside mirror/whitelist: $argument"
                }
            }
        }

        val filteredEnvironment = buildMap {
            for ((key, value) in environment) {
                if (key in ENVIRONMENT_WHITELIST) {
                    requireNoNul(key, "environment key")
                    requireNoNul(value, "environment value")
                    put(key, value)
                }
            }
        }

        return ProcessSpec(
            executable = executable,
            arguments = arguments.toList(),
            workingDirectory = working,
            environment = filteredEnvironment,
        )
    }

    private fun requireNoNul(value: String, label: String) {
        require('\u0000' !in value) { "$label must not contain NUL" }
    }
}
