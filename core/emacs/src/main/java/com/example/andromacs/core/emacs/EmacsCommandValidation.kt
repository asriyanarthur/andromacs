package com.example.andromacs.core.emacs

import java.nio.file.InvalidPathException
import java.nio.file.Path

/**
 * Validation result for `emacs_engine_command` (T-047).
 *
 * The command is a **single executable path**, never a shell command line: the
 * sidecar is started with `ProcessBuilder(argv)` (T-046), so flags, `&&`, `;`,
 * `$()` and similar input would either be passed literally (silently wrong) or
 * mislead the user into thinking a shell is involved.
 */
sealed interface EmacsCommandValidation {

    data class Valid(val executable: Path) : EmacsCommandValidation

    data class Invalid(val reason: Reason) : EmacsCommandValidation

    enum class Reason {
        /** `null`, empty or whitespace-only input. */
        EMPTY,

        /** Relative names/PATH lookups are ambiguous for a child process. */
        NOT_ABSOLUTE,

        /** `~` is never expanded: neither the app nor `ProcessBuilder` does it. */
        HOME_RELATIVE,

        /** Contains shell metacharacters (`;`, `|`, `&`, `$`, quotes, globs …). */
        SHELL_METACHARACTER,

        /** Contains inner whitespace, e.g. a pasted `emacs --batch` line. */
        WHITESPACE,

        /** Embedded NUL cannot be passed through `exec`. */
        NUL,

        /** The platform rejects the path, e.g. malformed characters. */
        INVALID_PATH,
    }
}

/**
 * Pure validator shared by the settings screen and [EmacsEngineFactory].
 *
 * Rules (T-047):
 * - leading/trailing whitespace is trimmed; the rest must be non-empty;
 * - the path must be absolute: the app never uses a shell or `PATH` lookup, and
 *   the sidecar's working directory is the mirror, so a bare name would resolve
 *   unpredictably (`emacs` in PATH is not guaranteed on Android);
 * - `~` is rejected because no home expansion happens;
 * - shell metacharacters and inner whitespace are rejected with a visible
 *   reason instead of silently becoming one literal argv entry.
 */
object EmacsCommandValidator {

    private val SHELL_METACHARACTERS: Set<Char> = setOf(
        ';', '|', '&', '$', '`', '(', ')', '<', '>',
        '"', '\'', '\\', '*', '?', '!', '#', '{', '}', '[', ']',
        '\n', '\r', '\t',
    )

    fun validate(command: String?): EmacsCommandValidation {
        val text = command?.trim().orEmpty()
        if (text.isEmpty()) return invalid(EmacsCommandValidation.Reason.EMPTY)
        if ('\u0000' in text) return invalid(EmacsCommandValidation.Reason.NUL)
        if ('~' in text) return invalid(EmacsCommandValidation.Reason.HOME_RELATIVE)
        if (text.any { it in SHELL_METACHARACTERS }) {
            return invalid(EmacsCommandValidation.Reason.SHELL_METACHARACTER)
        }
        if (text.any { it.isWhitespace() }) {
            return invalid(EmacsCommandValidation.Reason.WHITESPACE)
        }

        val path = try {
            Path.of(text)
        } catch (error: InvalidPathException) {
            return invalid(EmacsCommandValidation.Reason.INVALID_PATH)
        } catch (error: RuntimeException) {
            return invalid(EmacsCommandValidation.Reason.INVALID_PATH)
        }
        if (!path.isAbsolute) return invalid(EmacsCommandValidation.Reason.NOT_ABSOLUTE)
        return EmacsCommandValidation.Valid(path)
    }

    private fun invalid(reason: EmacsCommandValidation.Reason): EmacsCommandValidation =
        EmacsCommandValidation.Invalid(reason)
}
