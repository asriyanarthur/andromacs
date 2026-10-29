package com.example.andromacs.core.emacs

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertIsNot
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Bundled distribution resolution and launch (ADR-0012, S-010). */
class BundledEmacsTest {

    private val root: Path = Files.createTempDirectory("andromacs-bundled")

    private fun nativeLibraryDir(): Path =
        Files.createTempDirectory("andromacs-bundled-native").also { dir ->
            Files.write(dir.resolve(BundledEmacs.EXECUTABLE_NAME), byteArrayOf(0x7f))
        }

    private fun dataDirectory(): Path =
        Files.createDirectories(root.resolve("emacs/31.1-3")).also { dir ->
            Files.createDirectories(dir.resolve(BundledEmacs.LISP_DIRECTORY))
            Files.createDirectories(dir.resolve(BundledEmacs.ETC_DIRECTORY))
            Files.write(dir.resolve(BundledEmacs.INIT_FILE_NAME), byteArrayOf(0x0a))
        }

    private class RecordingLauncher : EmacsProcessLauncher {
        val specs = mutableListOf<ProcessSpec>()

        override fun launch(spec: ProcessSpec): LaunchedEmacsProcess {
            specs += spec
            return LaunchedEmacsProcess(
                input = ByteArrayInputStream(ByteArray(0)),
                output = ByteArrayOutputStream(),
            )
        }
    }

    @Test
    fun `resolve returns null without a native library directory`() {
        assertNull(BundledEmacs.resolve(null as Path?, dataDirectory()))
    }

    @Test
    fun `resolve returns null when the executable is missing`() {
        val emptyNative = Files.createTempDirectory("andromacs-bundled-empty")
        assertNull(BundledEmacs.resolve(emptyNative, dataDirectory()))
    }

    @Test
    fun `resolve returns null when the data tree is incomplete`() {
        val data = Files.createDirectories(root.resolve("emacs/31.1-3"))
        assertNull(BundledEmacs.resolve(nativeLibraryDir(), data))
    }

    @Test
    fun `resolve points at nativeLibraryDir and the extracted data tree`() {
        val native = nativeLibraryDir()
        val data = dataDirectory()

        val install = BundledEmacs.resolve(native, data)!!

        assertEquals(native.resolve(BundledEmacs.EXECUTABLE_NAME), install.executable)
        assertEquals(data.resolve(BundledEmacs.INIT_FILE_NAME), install.initFile)
        assertEquals(
            listOf("-Q", "--batch", "-l", install.initFile.toString()),
            install.arguments(),
        )
        assertEquals(data.resolve("lisp").toString(), install.environment["EMACSLOADPATH"])
        assertEquals(data.resolve("etc").toString(), install.environment["EMACSDATA"])
    }

    @Test
    fun `factory launches the bundled binary when no command is configured`() {
        val launcher = RecordingLauncher()
        val install = BundledEmacs.resolve(nativeLibraryDir(), dataDirectory())!!

        val engine = EmacsEngineFactory.create(
            EmacsEngineConfig(
                enabled = true,
                command = null,
                workingDirectory = root,
                allowedRoot = root,
                environment = mapOf("PATH" to "/system/bin"),
                bundled = install,
            ),
            launcher,
        )

        assertIsNot<NoopEmacsEngine>(engine)
        val spec = launcher.specs.single()
        assertEquals(
            listOf(install.executable.toString()) + install.arguments(),
            spec.commandLine(),
        )
        assertEquals(install.environment["EMACSLOADPATH"], spec.environment["EMACSLOADPATH"])
        assertEquals(install.environment["EMACSDATA"], spec.environment["EMACSDATA"])
        // The launcher gets no secret environment: only the allowlist survives.
        assertEquals("/system/bin", spec.environment["PATH"])
    }

    @Test
    fun `an explicit command wins over the bundled distribution`() {
        val launcher = RecordingLauncher()
        val install = BundledEmacs.resolve(nativeLibraryDir(), dataDirectory())!!

        EmacsEngineFactory.create(
            EmacsEngineConfig(
                enabled = true,
                command = "/usr/bin/emacs",
                workingDirectory = root,
                allowedRoot = root,
                bundled = install,
            ),
            launcher,
        )

        assertEquals(listOf("/usr/bin/emacs"), launcher.specs.single().commandLine())
    }

    @Test
    fun `an invalid explicit command never silently falls back to the bundled engine`() {
        val launcher = RecordingLauncher()
        val install = BundledEmacs.resolve(nativeLibraryDir(), dataDirectory())!!

        val engine = EmacsEngineFactory.create(
            EmacsEngineConfig(
                enabled = true,
                command = "emacs",
                workingDirectory = root,
                allowedRoot = root,
                bundled = install,
            ),
            launcher,
        )

        assertIs<NoopEmacsEngine>(engine)
        assertTrue(launcher.specs.isEmpty())
    }

    @Test
    fun `enabled engine without command and without bundled data is noop`() {
        val launcher = RecordingLauncher()

        val engine = EmacsEngineFactory.create(
            EmacsEngineConfig(
                enabled = true,
                command = null,
                workingDirectory = root,
                allowedRoot = root,
            ),
            launcher,
        )

        assertIs<NoopEmacsEngine>(engine)
        assertTrue(launcher.specs.isEmpty())
    }

    @Test
    fun `status is only available when built, installed and executable exist`() {
        assertTrue(
            BundledEmacsStatus(
                bundledInBuild = true,
                version = "31.1-3",
                installed = true,
                executablePresent = true,
            ).available,
        )
        assertTrue(
            !BundledEmacsStatus(bundledInBuild = true, installed = false, executablePresent = true)
                .available,
        )
        assertTrue(
            !BundledEmacsStatus(bundledInBuild = false, installed = true, executablePresent = true)
                .available,
        )
    }
}
