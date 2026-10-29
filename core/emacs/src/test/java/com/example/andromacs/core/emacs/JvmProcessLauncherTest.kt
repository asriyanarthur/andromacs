package com.example.andromacs.core.emacs

import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import kotlin.time.Duration

/**
 * Real, shell-free process launch on the JVM (T-046).
 *
 * Uses `/bin/echo`, `/bin/cat` and `/usr/bin/env` as stand-ins for the Emacs
 * sidecar: no Emacs installation is required. The tests are skipped on systems
 * without these executables.
 */
class JvmProcessLauncherTest {

    private val root: Path = Files.createTempDirectory("andromacs-launcher")

    private fun requireExecutable(path: String) {
        assumeTrue("$path is required for this test", File(path).canExecute())
    }

    @Test
    fun `shell metacharacters stay literal arguments`() {
        requireExecutable("/bin/echo")
        val spec = ProcessSpecBuilder.build(
            executable = Path.of("/bin/echo"),
            arguments = listOf("a;b", "&&", "|", "\$(id)"),
            workingDirectory = root,
            allowedRoot = root,
        )

        val process = JvmProcessLauncher().launch(spec)
        val line = try {
            process.input.bufferedReader().readLine()
        } finally {
            process.close()
        }

        assertEquals("a;b && | \$(id)", line)
    }

    @Test
    fun `stdio transport round trips through a real process`() = runBlocking {
        requireExecutable("/bin/cat")
        val spec = ProcessSpecBuilder.build(
            executable = Path.of("/bin/cat"),
            arguments = emptyList(),
            workingDirectory = root,
            allowedRoot = root,
        )

        val process = JvmProcessLauncher().launch(spec)
        val transport = StdioEmacsTransport(process.input, process.output)
        try {
            transport.connect(Duration.ZERO)
            transport.send("""{"id":1,"result":"ok"}""")
            assertEquals("""{"id":1,"result":"ok"}""", transport.receive())
        } finally {
            transport.close()
            process.close()
        }
    }

    @Test
    fun `environment is replaced with the filtered spec`() {
        requireExecutable("/usr/bin/env")
        val spec = ProcessSpecBuilder.build(
            executable = Path.of("/usr/bin/env"),
            arguments = emptyList(),
            workingDirectory = root,
            allowedRoot = root,
            environment = mapOf(
                "PATH" to "/usr/bin:/bin",
                "ANDROMACS_SECRET_TOKEN" to "leak",
            ),
        )

        val process = JvmProcessLauncher().launch(spec)
        val output = try {
            process.input.bufferedReader().readText()
        } finally {
            process.close()
        }

        assertTrue(output.lineSequence().any { it == "PATH=/usr/bin:/bin" }, output)
        assertFalse(output.contains("ANDROMACS_SECRET_TOKEN"), output)
    }
}
