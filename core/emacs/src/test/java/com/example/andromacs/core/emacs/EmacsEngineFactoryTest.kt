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

/** Factory decisions and safe fallbacks (T-046). */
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

    private fun config(
        enabled: Boolean = true,
        command: String? = "/usr/bin/emacs",
    ) = EmacsEngineConfig(
        enabled = enabled,
        command = command,
        workingDirectory = root,
        allowedRoot = root,
    )

    @Test
    fun `disabled engine is noop and never launches a process`() {
        val launcher = RecordingLauncher()

        val engine = EmacsEngineFactory.create(config(enabled = false), launcher)

        assertIs<NoopEmacsEngine>(engine)
        assertTrue(launcher.specs.isEmpty())
    }

    @Test
    fun `blank or null command is noop`() {
        val launcher = RecordingLauncher()

        assertIs<NoopEmacsEngine>(EmacsEngineFactory.create(config(command = null), launcher))
        assertIs<NoopEmacsEngine>(EmacsEngineFactory.create(config(command = "   "), launcher))
        assertTrue(launcher.specs.isEmpty())
    }

    @Test
    fun `enabled with command creates client from a validated spec`() = runBlocking<Unit> {
        val launcher = RecordingLauncher()

        val engine = EmacsEngineFactory.create(config(command = "/usr/bin/emacs"), launcher)

        assertIsNot<NoopEmacsEngine>(engine)
        assertEquals(EngineAvailability.STARTING, engine.availability.first())
        assertEquals(1, launcher.specs.size)
        val spec = launcher.specs.single()
        assertEquals(listOf("/usr/bin/emacs"), spec.commandLine())
        assertEquals(root, spec.workingDirectory)
    }

    @Test
    fun `unsafe command or working directory falls back to noop`() {
        val launcher = RecordingLauncher()

        assertIs<NoopEmacsEngine>(EmacsEngineFactory.create(config(command = "emacs"), launcher))
        assertIs<NoopEmacsEngine>(EmacsEngineFactory.create(config(command = "~/emacs"), launcher))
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
    fun `provider keeps engine when config is unchanged`() = runBlocking<Unit> {
        val launcher = RecordingLauncher()
        val config = config()
        val provider = EmacsEngineProvider(config) { EmacsEngineFactory.create(it, launcher) }

        val first = provider.engine.value
        assertEquals(false, provider.reconfigure(config))
        assertSame(first, provider.engine.value)
        assertEquals(1, launcher.specs.size)
        provider.close()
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
            provider.reconfigure(config(command = "/usr/bin/emacs-other")),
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
        assertTrue(provider.reconfigure(config(command = "/opt/emacs")))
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
