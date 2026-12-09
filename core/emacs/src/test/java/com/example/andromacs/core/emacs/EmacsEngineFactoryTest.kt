package com.example.andromacs.core.emacs

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertIsNot
import kotlin.test.assertNotSame
import kotlin.test.assertSame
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
    fun `provider keeps a running engine when config is unchanged`() = runBlocking<Unit> {
        val launcher = RecordingLauncher()
        val config = config()
        val provider = EmacsEngineProvider(config) { EmacsEngineFactory.create(it, launcher) }
        provider.reconfigure(config)

        val running = provider.engine.value
        assertEquals(false, provider.reconfigure(config))
        assertSame(running, provider.engine.value)
        assertEquals(1, launcher.specs.size)
        provider.close()
    }

    @Test
    fun `provider starts an engine that is not running even with an unchanged config`() = runBlocking<Unit> {
        var fail = true
        val launcher = RecordingLauncher()
        val config = config()
        // The first attempt failed, like a start before the data tree is ready.
        val provider = EmacsEngineProvider(config) {
            if (fail) throw IllegalStateException("not unpacked yet")
            EmacsEngineFactory.create(it, launcher)
        }
        assertIs<NoopEmacsEngine>(provider.engine.value)
        fail = false

        assertEquals(true, provider.reconfigure(config))

        assertIsNot<NoopEmacsEngine>(provider.engine.value)
        assertEquals(1, launcher.specs.size)
    }

    @Test
    fun `provider replaces and shuts down the previous engine on change`() = runBlocking<Unit> {
        val created = mutableListOf<RecordingEngine>()
        val provider = EmacsEngineProvider(config()) {
            RecordingEngine("engine-${created.size + 1}").also(created::add)
        }

        val first = created.single()
        assertEquals(
            true,
            provider.reconfigure(config().copy(clientConfig = EmacsClientConfig(maxPending = 5))),
        )

        assertEquals(2, created.size)
        assertNotSame(first, provider.engine.value)
        assertSame(created[1], provider.engine.value)
        assertEquals(1, first.shutdowns)

        provider.close()
        assertEquals(1, created[1].shutdowns)
        assertIs<NoopEmacsEngine>(provider.engine.value)
    }

    @Test
    fun `provider restart recreates the engine even with an unchanged config`() = runBlocking<Unit> {
        val created = mutableListOf<RecordingEngine>()
        val provider = EmacsEngineProvider(config()) {
            RecordingEngine("engine-${created.size + 1}").also(created::add)
        }

        val first = provider.engine.value
        assertEquals(true, provider.restart())

        assertEquals(2, created.size)
        assertNotSame(first, provider.engine.value)
        assertSame(created[1], provider.engine.value)
        assertEquals(1, created[0].shutdowns)
        provider.close()
    }

    @Test
    fun `provider creation failure exposes noop instead of throwing`() = runBlocking<Unit> {
        val provider = EmacsEngineProvider(config()) {
            throw IllegalStateException("boom")
        }

        assertIs<NoopEmacsEngine>(provider.engine.value)
        assertTrue(provider.reconfigure(config().copy(allowedRoot = root.resolve("mirror"))))
        assertIs<NoopEmacsEngine>(provider.engine.value)
    }

    private class RecordingEngine(
        private val name: String,
        private val delegate: EmacsEngine = NoopEmacsEngine(),
    ) : EmacsEngine by delegate {

        var shutdowns = 0

        override suspend fun shutdown(timeout: Duration): EngineResult<AckResult> {
            shutdowns++
            return delegate.shutdown(timeout)
        }

        override fun toString(): String = name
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
