package com.example.andromacs.core.editor

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * A named capture template (S-009 FR-5, T-054).
 *
 * @property id stable id; the built-in inbox template uses [DEFAULT_ID]
 * @property targetFile mirror-relative Org file that receives the entry
 * @property headline headline template (text after `* `) with placeholders
 * @property todoKeyword optional TODO keyword prepended to the headline
 * @property tags tags appended as `:a:b:`
 * @property body optional body template
 */
data class CaptureTemplate(
    val id: String,
    val name: String,
    val targetFile: String,
    val headline: String,
    val todoKeyword: String? = null,
    val tags: List<String> = emptyList(),
    val body: String = "",
)

/** Rendered capture entry: heading text (after `* `) and body. */
data class RenderedCapture(
    val headline: String,
    val body: String,
)

sealed interface CaptureTemplateValidation {

    data object Valid : CaptureTemplateValidation

    data class Invalid(val reason: Reason) : CaptureTemplateValidation

    enum class Reason {
        EMPTY_ID,
        EMPTY_NAME,
        UNSAFE_TARGET,
        EMPTY_HEADLINE,
        INVALID_TAG,
    }
}

/**
 * Capture template model, validation and rendering (T-054).
 *
 * Placeholders (in [CaptureTemplate.headline] and [CaptureTemplate.body]):
 * - `%t` — ISO local timestamp `2026-10-29T14:05:33`;
 * - `%T` — date `2026-10-29`;
 * - `%U` — time `14:05`;
 * - `%?` — cursor marker; ignored for native rendering (removed);
 * - `%%` — literal percent.
 *
 * `%(...)` expressions are **not evaluated** in v1 and stay literal text
 * (documented limitation). Unknown `%x` also stays literal.
 *
 * Rendering composes `TODO + title` and ` :tag1:tag2:`, then joins the
 * template body and the user's note with a blank line. A headline that renders
 * empty falls back to the ISO timestamp so an entry is never heading-less.
 */
object CaptureTemplates {

    const val DEFAULT_ID: String = "inbox"

    private val ISO = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT)
    private val DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT)
    private val TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

    fun default(): CaptureTemplate = CaptureTemplate(
        id = DEFAULT_ID,
        name = "Inbox",
        targetFile = CaptureFormat.INBOX_RELATIVE_PATH,
        headline = "%t",
    )

    fun validate(template: CaptureTemplate): CaptureTemplateValidation {
        val reason = when {
            template.id.isBlank() -> CaptureTemplateValidation.Reason.EMPTY_ID
            template.name.isBlank() -> CaptureTemplateValidation.Reason.EMPTY_NAME
            !isSafeRelativePath(template.targetFile) ->
                CaptureTemplateValidation.Reason.UNSAFE_TARGET

            template.headline.isBlank() -> CaptureTemplateValidation.Reason.EMPTY_HEADLINE
            template.tags.any { tag -> !isValidTag(tag) } ->
                CaptureTemplateValidation.Reason.INVALID_TAG

            else -> null
        }
        return if (reason == null) {
            CaptureTemplateValidation.Valid
        } else {
            CaptureTemplateValidation.Invalid(reason)
        }
    }

    fun render(
        template: CaptureTemplate,
        timestamp: LocalDateTime,
        note: String = "",
    ): RenderedCapture {
        val expanded = expand(template.headline, timestamp).trim()
        val title = expanded.ifEmpty { expand("%t", timestamp) }

        val headline = buildString {
            template.todoKeyword?.trim()?.takeIf { it.isNotEmpty() }?.let {
                append(it)
                append(' ')
            }
            append(title)
            val tags = template.tags
                .map { tag -> tag.trim().trim(':') }
                .filter { it.isNotEmpty() }
            if (tags.isNotEmpty()) {
                append(" :")
                tags.forEach { tag ->
                    append(tag)
                    append(':')
                }
            }
        }

        val parts = buildList {
            expand(template.body, timestamp).trimEnd().takeIf { it.isNotBlank() }?.let(::add)
            note.replace("\r\n", "\n").replace('\r', '\n').trimEnd()
                .takeIf { it.isNotBlank() }?.let(::add)
        }
        return RenderedCapture(
            headline = headline,
            body = parts.joinToString("\n\n"),
        )
    }

    /** Expands placeholders; `%?` disappears, unknown/`%(` sequences stay. */
    fun expand(text: String, timestamp: LocalDateTime): String {
        if ('%' !in text) return text
        val out = StringBuilder(text.length)
        var index = 0
        while (index < text.length) {
            val char = text[index]
            if (char != '%' || index == text.lastIndex) {
                out.append(char)
                index++
                continue
            }
            when (val next = text[index + 1]) {
                't' -> {
                    out.append(timestamp.format(ISO))
                    index += 2
                }

                'T' -> {
                    out.append(timestamp.format(DATE))
                    index += 2
                }

                'U' -> {
                    out.append(timestamp.format(TIME))
                    index += 2
                }

                '?' -> index += 2
                '%' -> {
                    out.append('%')
                    index += 2
                }

                else -> {
                    out.append('%').append(next)
                    index += 2
                }
            }
        }
        return out.toString()
    }

    /**
     * Mirror-relative safe path: no absolute/`~`/`\`/NUL, no empty, `.` or `..`
     * segments. Kept local so `:core:editor` stays dependency-free.
     */
    fun isSafeRelativePath(path: String): Boolean {
        if (path.isEmpty() || path.startsWith("/") || path.startsWith("~")) return false
        if ('\\' in path || '\u0000' in path) return false
        return path.split('/').all { segment ->
            segment.isNotEmpty() && segment != "." && segment != ".."
        }
    }

    private fun isValidTag(tag: String): Boolean {
        val trimmed = tag.trim()
        return trimmed.isNotEmpty() && trimmed.none { char ->
            char.isWhitespace() || char == ':' || char == '\u0000'
        }
    }
}
