package com.example.andromacs.core.emacs

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertIsNot
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * Factory decisions and safe fallbacks for the bundled engine (T-046; the
 * bundled distribution is the only engine source since ADR-0024, S-063).
 */
class EmacsEngineFactoryTest {

    private val root: Path = Files.createTempDirectory("andromacs-engine-factory")

    private class RecordingLauncher : EmacsProcessLauncher {
        val specs = mutableListOf<ProcessSpec>()
        var failure: Exception? = null

        override fun launch(spec: ProcessSpec): LaunchedEmacsProcess {
            failure?.let { throw it }
            specs += spec
            return LaunchedEmacsProcess(
                input = ByteArrayInputStream(ByteArray(0)),
                output = ByteArrayOutputStream(),
            )
        }
    }

    private val install = BundledEmacsInstall(
        executable = root.resolve("native/libemacs.so"),
        dataDirectory = root.resolve("emacs"),
        initFile = root.resolve("emacs/andromacs-bridge.el"),
        environment = mapOf("EMACSLOADPATH" to "/emacs/lisp", "EMACSDATA" to "/emacs/etc"),
    )

    private fun config(bundled: BundledEmacsInstall? = install) = EmacsEngineConfig(
        workingDirectory = root,
        allowedRoot = root,
        bundled = bundled,
    )

    @Test
    fun `no bundled distribution is noop and never launches a process`() {
        val launcher = RecordingLauncher()

        val engine = EmacsEngineFactory.create(config(bundled = null), launcher)

        assertIs<NoopEmacsEngine>(engine)
        assertTrue(launcher.specs.isEmpty())
    }

    @Test
    fun `bundled distribution creates a client launched with the bridge module`() = runBlocking<Unit> {
        val launcher = RecordingLauncher()

        val engine = EmacsEngineFactory.create(config(), launcher)

        assertIsNot<NoopEmacsEngine>(engine)
        assertEquals(EngineAvailability.STARTING, engine.availability.first())
        val spec = launcher.specs.single()
        assertEquals(
            listOf(
                install.executable.toString(),
                "-Q",
                "--batch",
                "-l",
                install.initFile.toString(),
            ),
            spec.commandLine(),
        )
        assertEquals(root, spec.workingDirectory)
        // Only the data-tree mapping of the bundled engine reaches the process.
        assertEquals(install.environment, spec.environment)
    }

    @Test
    fun `working directory outside the mirror root falls back to noop`() {
        val launcher = RecordingLauncher()

        assertIs<NoopEmacsEngine>(
            EmacsEngineFactory.create(
                config().copy(workingDirectory = root.resolve("..")),
                launcher,
            ),
        )
        assertTrue(launcher.specs.isEmpty())
    }

    @Test
    fun `launcher failure falls back to noop`() {
        val launcher = RecordingLauncher().apply {
            failure = IllegalStateException("no exec")
        }

        assertIs<NoopEmacsEngine>(EmacsEngineFactory.create(config(), launcher))
    }

    @Test
    fun `closing a factory engine closes the launched process`() = runBlocking<Unit> {
        var closed = false
        val launcher = EmacsProcessLauncher {
            LaunchedEmacsProcess(
                input = ByteArrayInputStream(ByteArray(0)),
                output = ByteArrayOutputStream(),
                close = { closed = true },
            )
        }
        val engine = EmacsEngineFactory.create(config(), launcher)

        engine.shutdown(50.milliseconds)

        assertTrue(closed)
    }
}
