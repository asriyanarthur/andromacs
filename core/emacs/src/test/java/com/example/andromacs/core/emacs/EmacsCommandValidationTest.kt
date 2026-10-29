package com.example.andromacs.core.emacs

import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** Command path validation rules shared by the settings screen and factory (T-047). */
class EmacsCommandValidationTest {

    @Test
    fun `empty blank and null commands are rejected`() {
        listOf(null, "", "   ", "\t\n").forEach { command ->
            assertEquals(
                EmacsCommandValidation.Invalid(EmacsCommandValidation.Reason.EMPTY),
                EmacsCommandValidator.validate(command),
            )
        }
    }

    @Test
    fun `relative commands are rejected because there is no PATH lookup`() {
        assertEquals(
            EmacsCommandValidation.Invalid(EmacsCommandValidation.Reason.NOT_ABSOLUTE),
            EmacsCommandValidator.validate("emacs"),
        )
        assertEquals(
            EmacsCommandValidation.Invalid(EmacsCommandValidation.Reason.NOT_ABSOLUTE),
            EmacsCommandValidator.validate("bin/emacs"),
        )
    }

    @Test
    fun `home relative commands are rejected because tilde is never expanded`() {
        listOf("~", "~/emacs", "/home/~user/emacs").forEach { command ->
            assertEquals(
                EmacsCommandValidation.Invalid(EmacsCommandValidation.Reason.HOME_RELATIVE),
                EmacsCommandValidator.validate(command),
            )
        }
    }

    @Test
    fun `shell metacharacters are rejected`() {
        listOf(
            "/usr/bin/emacs;rm",
            "/usr/bin/emacs && rm",
            "/usr/bin/emacs|cat",
            "/usr/bin/$(id)",
            "/usr/bin/`id`",
            "/usr/bin/emacs>out",
            "\"/usr/bin/emacs\"",
            "/usr/bin/emacs*",
            "/usr/bin/emacs\t--batch",
        ).forEach { command ->
            assertEquals(
                EmacsCommandValidation.Invalid(EmacsCommandValidation.Reason.SHELL_METACHARACTER),
                EmacsCommandValidator.validate(command),
                command,
            )
        }
    }

    @Test
    fun `pasted command lines with arguments are rejected as whitespace`() {
        assertEquals(
            EmacsCommandValidation.Invalid(EmacsCommandValidation.Reason.WHITESPACE),
            EmacsCommandValidator.validate("/usr/bin/emacs --batch -l sidecar.el"),
        )
    }

    @Test
    fun `embedded nul is rejected`() {
        assertEquals(
            EmacsCommandValidation.Invalid(EmacsCommandValidation.Reason.NUL),
            EmacsCommandValidator.validate("/usr/bin/em\u0000acs"),
        )
    }

    @Test
    fun `absolute executable paths are accepted and trimmed`() {
        val expected = EmacsCommandValidation.Valid(Path.of("/usr/bin/emacs"))

        assertEquals(expected, EmacsCommandValidator.validate("/usr/bin/emacs"))
        assertEquals(expected, EmacsCommandValidator.validate("  /usr/bin/emacs  "))
        assertEquals(
            EmacsCommandValidation.Valid(Path.of("/data/data/termux/files/usr/bin/emacs")),
            EmacsCommandValidator.validate("/data/data/termux/files/usr/bin/emacs"),
        )
    }

    @Test
    fun `validation result is a typed reason for the UI`() {
        val invalid = assertIs<EmacsCommandValidation.Invalid>(
            EmacsCommandValidator.validate("emacs"),
        )

        assertEquals(EmacsCommandValidation.Reason.NOT_ABSOLUTE, invalid.reason)
    }
}
