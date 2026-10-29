package com.example.andromacs.core.emacs

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** ProcessSpec/argv safety tests (T-045). */
class ProcessSpecTest {

    private val root: Path = Files.createTempDirectory("andromacs-process-spec")

    @Test
    fun `argv stays a literal list without shell interpretation`() {
        val arguments = listOf("--batch", ";", "&&", "|", "$(cat /etc/passwd)")
        val spec = ProcessSpecBuilder.build(
            executable = Path.of("/usr/bin/emacs"),
            arguments = arguments,
            workingDirectory = root.resolve("notes"),
            allowedRoot = root,
        )

        assertEquals(
            listOf("/usr/bin/emacs", "--batch", ";", "&&", "|", "$(cat /etc/passwd)"),
            spec.commandLine(),
        )
    }

    @Test
    fun `working directory must stay inside the mirror root`() {
        assertFailsWith<IllegalArgumentException> {
            ProcessSpecBuilder.build(
                executable = Path.of("/usr/bin/emacs"),
                arguments = emptyList(),
                workingDirectory = root.resolve(".."),
                allowedRoot = root,
            )
        }
    }

    @Test
    fun `environment is filtered by whitelist`() {
        val spec = ProcessSpecBuilder.build(
            executable = Path.of("/usr/bin/emacs"),
            arguments = emptyList(),
            workingDirectory = root,
            allowedRoot = root,
            environment = mapOf(
                "PATH" to "/usr/bin",
                "LANG" to "C.UTF-8",
                "SECRET_TOKEN" to "leak",
                "ANDROID_HOME" to "/secret",
            ),
        )

        assertEquals(mapOf("PATH" to "/usr/bin", "LANG" to "C.UTF-8"), spec.environment)
        assertFalse("SECRET_TOKEN" in spec.environment)
    }

    @Test
    fun `relative executable and NUL arguments are rejected`() {
        assertFailsWith<IllegalArgumentException> {
            ProcessSpecBuilder.build(
                executable = Path.of("emacs"),
                arguments = emptyList(),
                workingDirectory = root,
                allowedRoot = root,
            )
        }
        assertFailsWith<IllegalArgumentException> {
            ProcessSpecBuilder.build(
                executable = Path.of("/usr/bin/emacs"),
                arguments = listOf("a\u0000b"),
                workingDirectory = root,
                allowedRoot = root,
            )
        }
    }

    @Test
    fun `absolute path arguments require mirror or whitelist`() {
        val inside = root.resolve("notes/plan.org")
        val spec = ProcessSpecBuilder.build(
            executable = Path.of("/usr/bin/emacs"),
            arguments = listOf(inside.toString(), "--batch"),
            workingDirectory = root,
            allowedRoot = root,
        )
        assertEquals(inside.toString(), spec.arguments.first())

        assertFailsWith<IllegalArgumentException> {
            ProcessSpecBuilder.build(
                executable = Path.of("/usr/bin/emacs"),
                arguments = listOf("/etc/passwd"),
                workingDirectory = root,
                allowedRoot = root,
            )
        }
        assertFailsWith<IllegalArgumentException> {
            ProcessSpecBuilder.build(
                executable = Path.of("/usr/bin/emacs"),
                arguments = listOf("~/secret.org"),
                workingDirectory = root,
                allowedRoot = root,
            )
        }
    }

    @Test
    fun `arguments preserve leading dashes and paths`() {
        val spec = ProcessSpecBuilder.build(
            executable = Path.of("/opt/emacs/bin/emacs"),
            arguments = listOf("--eval", "(org-agenda)", "notes/plan.org"),
            workingDirectory = root.resolve("mirror"),
            allowedRoot = root,
        )

        assertTrue(spec.commandLine().contains("notes/plan.org"))
        assertTrue(spec.commandLine().contains("--eval"))
    }
}
