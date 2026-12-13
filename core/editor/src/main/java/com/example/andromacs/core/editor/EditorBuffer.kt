package com.example.andromacs.core.editor

import java.nio.charset.StandardCharsets

/** Line-ending style detected from the first newline in a document (OQ-007). */
enum class LineEnding(val text: String) {
    LF("\n"),
    CRLF("\r\n"),
}

/**
 * Editable, byte-faithful line buffer (S-005 FR-1, T-027).
 *
 * The buffer keeps lines and their **original separators**, so loading and
 * serializing an unchanged document is byte-for-byte identical — including
 * mixed line endings, BOM, and a missing final newline. New/changed lines use
 * [lineEndingStyle] (detected from the first `\n`, LF when there is none); an
 * existing BOM is preserved, a missing one is never added (OQ-007).
 *
 * The buffer is immutable: edit operations return a new instance. Dirty state
 * compares the serialized bytes with the last saved snapshot, so editing back
 * to the original content (including a future undo) becomes clean again.
 *
 * Line operations accept single-line strings; embedded `\n`/`\r` are rejected.
 * The buffer stores the document as a list of lines (no parser model); the UI
 * may use lazy ranges later without changing this API.
 */
class EditorBuffer private constructor(
    lines: List<String>,
    endings: List<LineEnding?>,
    val lineEndingStyle: LineEnding,
    val hadBom: Boolean,
    private val savedBytes: ByteArray,
) {

    val lines: List<String> = PackedLineList.of(lines)
    private val endings: List<LineEnding?> = PackedLineEndings.of(endings)

    // T-152: per-instance caches; the buffer is immutable, so a computed value
    // can never go stale. Volatile because composition and the ViewModel may
    // touch them from different threads; a race only recomputes the same value.
    @Volatile
    private var editableTextCache: String? = null

    @Volatile
    private var editableTextViewCache: CharSequence? = null

    @Volatile
    private var serializedSizeCache: Int = -1

    @Volatile
    private var maxLineBytesCache: Int = -1

    @Volatile
    private var dirtyCache: Boolean? = null

    // T-156 test seam: window operations are required to be O(window) and must
    // never serialize the whole document. Counting [text] builds on this
    // instance lets tests prove that without touching the public API.
    @Volatile
    private var textBuilds: Int = 0

    /** Number of [text] builds on this instance (internal test seam, T-156). */
    internal val textBuildCount: Int get() = textBuilds

    init {
        require(this.endings.size == this.lines.size) {
            "endings (${this.endings.size}) must match lines (${this.lines.size})"
        }
        require(this.lines.none { line -> line.contains('\n') }) {
            "line content must not contain LF; use range operations"
        }
        for (index in this.endings.indices) {
            if (index != this.endings.lastIndex) {
                require(this.endings[index] != null) {
                    "only the last line may lack a line ending (index $index)"
                }
            }
        }
    }

    val lineCount: Int get() = lines.size

    /** `true` when the serialized document ends with a line break. */
    val endsWithNewline: Boolean get() = lines.isNotEmpty() && endings.last() != null

    /**
     * Number of bytes [toBytes] would produce (BOM + UTF-8 of every line and
     * its separator), computed without building the serialized document.
     *
     * Cached per instance (T-152): the buffer is immutable, so the size never
     * changes. Used by [isDirty] (a size mismatch already proves a difference,
     * so the bytes need not be serialized) and by [EditHistory] accounting,
     * which no longer serialises every snapshot just to learn its size.
     */
    val serializedSize: Int
        get() {
            val cached = serializedSizeCache
            if (cached >= 0) return cached
            val computed = computeSerializedSize()
            serializedSizeCache = computed
            return computed
        }

    /**
     * Length in UTF-8 bytes of the longest line (no separators, no BOM).
     *
     * The guard switch T-164 (S-029 AC-5, ADR-0020 §9) needs "is there a
     * pathological line" rather than "is the file big": the windowed editor
     * bounds the field by lines, but one huge line would still be sent whole
     * through the autofill binder. Computed in one O(lines) pass and cached per
     * immutable instance (same rule as [serializedSize]), so composition never
     * repeats the pass for the same buffer.
     *
     * `0` for an empty document; never negative ("unknown" is the caller's
     * `null`, e.g. before the buffer loads).
     */
    val maxLineBytes: Int
        get() {
            val cached = maxLineBytesCache
            if (cached >= 0) return cached
            var max = 0
            for (index in lines.indices) {
                val bytes = lineUtf8Length(index)
                if (bytes > max) max = bytes
            }
            maxLineBytesCache = max
            return max
        }

    /**
     * Compares current serialized bytes with the last [markSaved] snapshot.
     *
     * Content-based (editing back to the saved content is clean), but computed
     * **once per buffer instance** (T-152): the result is cached, so composition
     * calling it from two places serialises at most one time, and a size
     * mismatch (the usual keystroke) is decided without serialising at all.
     */
    val isDirty: Boolean
        get() {
            dirtyCache?.let { return it }
            val computed = serializedSize != savedBytes.size ||
                !toBytes().contentEquals(savedBytes)
            dirtyCache = computed
            return computed
        }

    operator fun get(index: Int): String = lines[index]

    fun range(start: Int, endExclusive: Int): List<String> {
        require(start in 0..lines.size) { "start out of range: $start" }
        require(endExclusive in start..lines.size) { "end out of range: $endExclusive" }
        return lines.subList(start, endExclusive).toList()
    }

    /** Serializes lines with their original/BOM-free text. */
    fun text(): String {
        textBuilds++
        return buildString {
            for (index in lines.indices) {
                appendLineContent(this, index)
                endings[index]?.let { ending -> append(ending.text) }
            }
        }
    }

    /** Serializes to UTF-8, re-adding the BOM when the loaded document had one. */
    fun toBytes(): ByteArray = encode(text(), hadBom)

    /** Marks the current content as saved; dirty becomes `false`. */
    fun markSaved(): EditorBuffer = withState(savedBytes = toBytes())

    /**
     * Replaces the dirty baseline without changing content (T-031).
     *
     * Used when the user saves: history snapshots must compare against the
     * newly saved bytes, otherwise undoing to an older snapshot would report a
     * stale dirty state. Kept internal to `:core:editor`.
     */
    internal fun withSavedBaseline(savedBytes: ByteArray): EditorBuffer =
        withState(savedBytes = savedBytes.copyOf())

    /**
     * LF-normalized text for a text editor widget (T-028).
     *
     * The editor UI works with `\n` regardless of the document's line-ending
     * style/BOM; those are metadata restored by [withEditableText]/[toBytes].
     *
     * Cached per buffer instance (T-152): the string is rebuilt only when the
     * content changes (a new instance), not on every recomposition — e.g. a
     * keybar modifier tap (S-024) no longer allocates a full document string.
     */
    fun editableText(): String {
        editableTextCache?.let { return it }
        val result = buildString {
            for (index in lines.indices) {
                appendLineContent(this, index)
                if (index < lines.lastIndex || endsWithNewline) append('\n')
            }
        }
        editableTextCache = result
        return result
    }

    /**
     * LF-normalized editor text without materializing the whole document (T-387).
     * The view shares the immutable [lines]; [CharSequence.subSequence] copies only
     * the requested range. If [editableText] already exists, its cached String is
     * reused instead. Used by visible projection, whose ordinary reads are O(visible).
     */
    fun editableTextView(): CharSequence {
        editableTextCache?.let { return it }
        editableTextViewCache?.let { return it }
        val result = EditorBufferText(lines, endsWithNewline)
        editableTextViewCache = result
        return result
    }

    /**
     * Replaces the whole content from LF-normalized editor text (T-028).
     *
     * BOM, [lineEndingStyle] and the dirty baseline are preserved; the final
     * newline follows [text]. Existing mixed line endings are normalized to
     * [lineEndingStyle] on the first edit (unchanged text returns `this`).
     *
     * T-152: the unchanged-text check parses [text] once and compares the line
     * lists, instead of building a second full document string via
     * [editableText]; CRLF normalization is skipped when the text has no `\r`.
     */
    fun withEditableText(text: String): EditorBuffer {
        val normalized = if (text.indexOf('\r') >= 0) normalizeNewlines(text) else text
        val parsed = parseEditedText(normalized)
        if (sameEditableText(parsed)) return this

        val newEndings = ArrayList<LineEnding?>(parsed.lines.size)
        for (index in parsed.lines.indices) {
            newEndings += when {
                index != parsed.lines.lastIndex -> lineEndingStyle
                parsed.endsWithNewline -> lineEndingStyle
                else -> null
            }
        }
        return withState(lines = parsed.lines, endings = newEndings)
    }

    /**
     * Compares a parsed editor text with this buffer by **rendered** equality
     * (as `normalized == editableText()` did), without building the document
     * string (T-152). A trailing empty line without a final newline renders
     * exactly like the same line terminated by one (`"a\n"`), so the
     * representations are compared modulo that ambiguity.
     */
    private fun sameEditableText(parsed: EditedText): Boolean {
        if (parsed.endsWithNewline == endsWithNewline && parsed.lines == lines) return true
        if (!parsed.endsWithNewline && parsed.lines.lastOrNull() == "") {
            val shortened = parsed.lines.subList(0, parsed.lines.size - 1)
            if (endsWithNewline && shortened == lines) return true
        }
        if (!endsWithNewline && lines.lastOrNull() == "") {
            val shortened = lines.subList(0, lines.size - 1)
            if (parsed.endsWithNewline && parsed.lines == shortened) return true
        }
        return false
    }

    /**
     * Text of [window] in LF-normalized editor form (S-017 FR-4, T-102).
     *
     * Mirrors [editableText]: embedded separators are returned as `\n`; BOM and
     * the document's line-ending style are metadata restored by
     * [replaceWindow]. The range's trailing separator is included when present
     * (always for a range that does not reach the end of the document).
     *
     * O(window) (T-156): only the lines of the range are appended, so moving
     * the window of a large document no longer allocates the whole document
     * (`text().substring(...)` before). The result is byte-identical to the
     * previous implementation, including a lone `\r` inside line content.
     */
    fun windowText(window: EditorWindow): String {
        require(window.endExclusive <= lines.size) {
            "window end out of range: ${window.endExclusive} (lines=${lines.size})"
        }
        if (window.startLine == window.endExclusive) return ""
        val builder = StringBuilder()
        for (index in window.startLine until window.endExclusive) {
            builder.append(lines[index])
            endings[index]?.let { builder.append('\n') }
        }
        val result = builder.toString()
        // `\n` is rejected by the constructor; a lone `\r` can only live inside
        // line content and is normalized to `\n` like the rest of the editor text.
        return if (result.indexOf('\r') >= 0) normalizeNewlines(result) else result
    }

    /**
     * Replaces the lines of [window] with [text] (S-017 FR-5, T-102).
     *
     * Only the lines of the range are touched; BOM, line endings of untouched
     * lines, the document's final-newline state (unless the range reaches the
     * end of the document) and every byte outside the range stay
     * byte-for-byte identical. Line breaks *inside* [text] are normalized to
     * [lineEndingStyle] (as [withEditableText] does); line breaks outside the
     * range are never changed. The separator after the replacement stays
     * present when the range is followed by more lines, so a narrowed edit can
     * never silently merge into invisible content.
     *
     * An empty range (`startLine == endExclusive`) inserts [text] at that line
     * boundary; when the range reaches the end of the document the document's
     * final newline follows [text] (as [withEditableText]).
     *
     * Normalized [text] equal to [windowText] returns `this` (no-op).
     */
    fun replaceWindow(window: EditorWindow, text: String): EditorBuffer =
        replaceWindowEdit(window, text).buffer

    /**
     * Replaces the lines of [window] with [text] and returns the window that now
     * covers the typed text (S-017 FR-5, T-103).
     *
     * This is the single implementation of the range write: [replaceWindow] is a
     * thin wrapper returning only the buffer. [WindowEdit.window] starts at the
     * same line and spans exactly as many lines as [text] unfolds into — so a
     * UI holding the window keeps showing the whole typed text after it grows or
     * shrinks. The end is clamped to the new document length (an empty range at
     * the end of a file without a final newline appends inline).
     *
     * Byte semantics are those of [replaceWindow]: only the range is touched.
     */
    fun replaceWindowEdit(window: EditorWindow, text: String): WindowEdit {
        require(window.endExclusive <= lines.size) {
            "window end out of range: ${window.endExclusive} (lines=${lines.size})"
        }
        val normalized = normalizeNewlines(text)
        if (normalized == windowText(window)) return WindowEdit(this, window)

        val start = window.startLine
        val end = window.endExclusive
        val block = parseEditedText(normalized)

        // Empty range: insert at the line boundary, never rewriting bytes of
        // the lines around it.
        if (start == end) {
            val document = text()
            val offset = lineStartOffset(start)
            val encodedBlock = normalized.replace("\n", lineEndingStyle.text)
            val newText = document.substring(0, offset) + encodedBlock + document.substring(offset)
            val parsed = parse(newText)
            val inserted = withState(lines = parsed.lines, endings = parsed.endings)
            return WindowEdit(inserted, grownWindow(start, block.lines.size, inserted.lineCount))
        }

        val newTexts = ArrayList<String>(start + block.lines.size + (lines.size - end))
        for (index in 0 until start) newTexts += lines[index]
        newTexts += block.lines
        for (index in end until lines.size) newTexts += lines[index]

        val newEndings = ArrayList<LineEnding?>(newTexts.size)
        for (index in 0 until start) newEndings += endings[index]
        for (index in block.lines.indices) {
            val last = index == block.lines.lastIndex
            newEndings += when {
                !last -> lineEndingStyle
                // A following line exists: keep a separator using document style.
                end < lines.size -> lineEndingStyle
                // Range reaches EOF: the final newline follows the text.
                block.endsWithNewline -> lineEndingStyle
                else -> null
            }
        }
        for (index in end until lines.size) newEndings += endings[index]

        val updated = withState(lines = newTexts, endings = newEndings)
        return WindowEdit(updated, grownWindow(start, block.lines.size, updated.lineCount))
    }

    /**
     * Additive range write that keeps the **original separators of unchanged
     * lines inside the window** (T-156, S-029 FR-2, ADR-0020 §3).
     *
     * Byte semantics are those of [replaceWindowEdit] for everything else: only
     * the lines of the range are touched, every byte outside it (and the BOM)
     * stays identical, the document's final-newline state is preserved unless
     * the range reaches EOF, and an empty range inserts [text] at that line
     * boundary (appending inline to an unterminated last line at EOF).
     *
     * The difference is separators: the lines of [text] that are unchanged
     * relative to [windowText] (a line-level common prefix/suffix of old and
     * new window content) keep their **original** separators, so mixed line
     * endings inside the window survive a no-touch edit. Changed and newly
     * inserted lines, and every separator that has no unchanged owner, use
     * [lineEndingStyle]. At EOF the final newline follows [text], exactly as in
     * [replaceWindowEdit].
     *
     * [windowText] equal to the normalized [text] returns `this`.
     */
    fun replaceWindowEditPreservingEndings(window: EditorWindow, text: String): WindowEdit {
        require(window.endExclusive <= lines.size) {
            "window end out of range: ${window.endExclusive} (lines=${lines.size})"
        }
        val normalized = normalizeNewlines(text)
        if (normalized == windowText(window)) return WindowEdit(this, window)

        val start = window.startLine
        val end = window.endExclusive
        // Empty range: a pure insertion between lines (T-156 — no `text()`).
        if (start == end) return insertAtBoundary(start, normalized)

        val block = parseEditedText(normalized)
        val blockLines = block.lines
        val blockSize = blockLines.size
        val oldSize = end - start

        // Line-level alignment: the unchanged leading/trailing lines of the
        // window keep their separators; everything between them is new content.
        val limit = minOf(oldSize, blockSize)
        var prefix = 0
        while (prefix < limit && lines[start + prefix] == blockLines[prefix]) prefix++
        var suffix = 0
        while (prefix + suffix < limit &&
            lines[end - 1 - suffix] == blockLines[blockSize - 1 - suffix]
        ) {
            suffix++
        }

        val newLines = ArrayList<String>(lines.size - oldSize + blockSize)
        for (index in 0 until start) newLines += lines[index]
        newLines += blockLines
        for (index in end until lines.size) newLines += lines[index]

        val newEndings = ArrayList<LineEnding?>(newLines.size)
        for (index in 0 until start) newEndings += endings[index]
        for (index in 0 until blockSize) {
            newEndings += when {
                index == blockSize - 1 -> when {
                    // The range reaches EOF: the final newline follows the text.
                    end == lines.size -> if (block.endsWithNewline) lineEndingStyle else null
                    // An unchanged last line keeps its own separator.
                    index < prefix -> endings[start + index]
                    suffix > 0 -> endings[end - 1]
                    else -> lineEndingStyle
                }

                // Internal separator of an unchanged leading line.
                index < prefix -> endings[start + index]
                // Internal separator of an unchanged trailing line.
                index >= blockSize - suffix -> endings[end - (blockSize - index)]
                else -> lineEndingStyle
            }
        }
        for (index in end until lines.size) newEndings += endings[index]

        val updated = withState(lines = newLines, endings = newEndings)
        return WindowEdit(updated, grownWindow(start, blockSize, updated.lineCount))
    }

    /**
     * Inserts already-normalized [normalized] at the line boundary [start]
     * without serializing the document (T-156).
     *
     * Mirrors the old empty-range path byte-for-byte: the inserted lines use
     * [lineEndingStyle], a text without a trailing newline merges inline with
     * the following line (or with the unterminated last line at EOF), and every
     * byte of the surrounding lines is untouched.
     */
    private fun insertAtBoundary(start: Int, normalized: String): WindowEdit {
        val block = parseEditedText(normalized)
        val blockLines = block.lines
        val blockSize = blockLines.size

        // Appending at EOF onto a line without a final newline continues it
        // inline (the old implementation concatenated the raw text).
        val mergeTail = start == lines.size && lines.isNotEmpty() && !endsWithNewline
        val prefixEnd = if (mergeTail) lines.size - 1 else start

        val newLines = ArrayList<String>(lines.size + blockSize)
        val newEndings = ArrayList<LineEnding?>(lines.size + blockSize)
        for (index in 0 until prefixEnd) {
            newLines += lines[index]
            newEndings += endings[index]
        }

        var suffixFrom = start
        if (blockSize > 0) {
            if (block.endsWithNewline) {
                var first = 0
                if (mergeTail) {
                    newLines += lines.last() + blockLines[0]
                    newEndings += lineEndingStyle
                    first = 1
                }
                for (index in first until blockSize) {
                    newLines += blockLines[index]
                    newEndings += lineEndingStyle
                }
            } else {
                for (index in 0 until blockSize - 1) {
                    newLines += blockLines[index]
                    newEndings += lineEndingStyle
                }
                val lastBlock = blockLines[blockSize - 1]
                when {
                    mergeTail -> {
                        newLines += lines.last() + lastBlock
                        newEndings += null
                    }

                    start < lines.size -> {
                        newLines += lastBlock + lines[start]
                        newEndings += endings[start]
                        suffixFrom = start + 1
                    }

                    else -> {
                        newLines += lastBlock
                        newEndings += null
                    }
                }
            }
        }

        for (index in suffixFrom until lines.size) {
            newLines += lines[index]
            newEndings += endings[index]
        }

        val inserted = withState(lines = newLines, endings = newEndings)
        return WindowEdit(inserted, grownWindow(start, blockSize, inserted.lineCount))
    }

    /** Window spanning [lineCount] lines from [start], clamped to the document. */
    private fun grownWindow(start: Int, lineCount: Int, documentLines: Int): EditorWindow =
        EditorWindow(start, maxOf(start, minOf(start + lineCount, documentLines)))

    private fun lineStartOffset(index: Int): Int {
        var offset = 0
        for (lineIndex in 0 until index) {
            offset += lines[lineIndex].length + (endings[lineIndex]?.text?.length ?: 0)
        }
        return offset
    }

    private fun normalizeNewlines(text: String): String =
        text.replace("\r\n", "\n").replace('\r', '\n')

    /**
     * Byte length of what [toBytes] would encode, without allocating the
     * document string or byte array (T-152). Mirrors
     * `text().toByteArray(UTF_8)` exactly, including the BOM and lone
     * surrogates (which the JDK UTF-8 encoder replaces with `?`, one byte).
     */
    private fun computeSerializedSize(): Int {
        var total = if (hadBom) BOM.size else 0
        for (index in lines.indices) {
            total += lineUtf8Length(index)
            endings[index]?.let { ending -> total += ending.text.length }
        }
        return total
    }

    private fun appendLineContent(out: StringBuilder, index: Int) {
        val packed = lines as? PackedLineList
        if (packed != null) {
            packed.appendRange(out, index, 0, packed.contentLength(index))
        } else {
            out.append(lines[index])
        }
    }

    private fun lineUtf8Length(index: Int): Int {
        val packed = lines as? PackedLineList
        return if (packed != null) {
            utf8Length(packed.content, packed.contentStart(index), packed.contentEnd(index))
        } else {
            utf8Length(lines[index])
        }
    }

    private fun utf8Length(text: String, start: Int = 0, end: Int = text.length): Int {
        var bytes = 0
        var index = start
        while (index < end) {
            val char = text[index]
            when {
                char.code < 0x80 -> bytes += 1
                char.code < 0x800 -> bytes += 2
                char.isHighSurrogate() && index + 1 < end &&
                    text[index + 1].isLowSurrogate() -> {
                    bytes += 4
                    index++
                }

                char.isSurrogate() -> bytes += 1 // encoder substitutes '?'
                else -> bytes += 3
            }
            index++
        }
        return bytes
    }

    private fun parseEditedText(text: String): EditedText {
        if (text.isEmpty()) return EditedText(emptyList(), endsWithNewline = false)
        return if (text.endsWith('\n')) {
            val body = text.dropLast(1)
            val lines = if (body.isEmpty()) listOf("") else body.split('\n')
            EditedText(lines, endsWithNewline = true)
        } else {
            EditedText(text.split('\n'), endsWithNewline = false)
        }
    }

    fun replaceLine(index: Int, text: String): EditorBuffer =
        replaceRange(index, index + 1, listOf(text))

    fun insertLine(index: Int, text: String): EditorBuffer {
        require(index in 0..lines.size) { "index out of range: $index" }
        return replaceRange(index, index, listOf(text))
    }

    fun deleteLine(index: Int): EditorBuffer {
        require(index in lines.indices) { "index out of range: $index" }
        return replaceRange(index, index + 1, emptyList())
    }

    /**
     * Replaces lines `[start, endExclusive)` with [newLines].
     *
     * Existing boundary separators are preserved; inserted lines use
     * [lineEndingStyle]. The final newline / BOM of the original document is
     * preserved across edits.
     */
    fun replaceRange(
        start: Int,
        endExclusive: Int,
        newLines: List<String>,
    ): EditorBuffer {
        require(start in 0..lines.size) { "start out of range: $start" }
        require(endExclusive in start..lines.size) { "end out of range: $endExclusive" }
        require(newLines.all { line -> !line.contains('\n') && !line.contains('\r') }) {
            "new lines must not contain CR/LF"
        }

        val sources = ArrayList<Int?>(start + newLines.size + (lines.size - endExclusive))
        for (index in 0 until start) sources += index
        repeat(newLines.size) { sources += null }
        for (index in endExclusive until lines.size) sources += index

        val newTexts = ArrayList<String>(sources.size)
        for (index in 0 until start) newTexts += lines[index]
        newTexts += newLines
        for (index in endExclusive until lines.size) newTexts += lines[index]

        val newEndings = ArrayList<LineEnding?>(sources.size)
        for (index in sources.indices) {
            if (index == sources.lastIndex) {
                // Preserve the document's final-newline state and its exact style.
                newEndings += endings.lastOrNull()
            } else {
                val source = sources[index]
                newEndings += if (source == null) {
                    lineEndingStyle
                } else {
                    endings[source] ?: lineEndingStyle
                }
            }
        }

        return withState(lines = newTexts, endings = newEndings)
    }

    /**
     * Batch range edit in absolute LF offsets (`editableText` coordinates,
     * S-064 FR-2 / ADR-0025). [replacement] may span lines; its newlines are
     * normalized to [lineEndingStyle]. `start == end` — insertion;
     * empty [replacement] — deletion.
     */
    data class RangeEdit(val start: Int, val end: Int, val replacement: String)

    /**
     * Applies non-overlapping [edits] in ONE pass over the lines (S-064 FR-2,
     * T-362): separators of untouched lines, BOM, mixed line endings and the
     * final-newline state are preserved byte-for-byte (ADR-0020 §3).
     *
     * Preconditions (caller contract): edits sorted by [RangeEdit.start],
     * non-overlapping (adjacent allowed), identical ranges deduplicated by the
     * caller; violation throws [IllegalArgumentException] (programming error,
     * not user input). Empty list returns `this`.
     *
     * O(document + edits): no serialized text is built (the [textBuildCount]
     * seam proves it); N sequential [replaceRange] calls are O(N×document)
     * and rejected by ADR-0025.
     */
    fun replaceRanges(edits: List<RangeEdit>): EditorBuffer {
        // Zero-width empty edits are identity (M-7 review M85): C-d at EOF
        // must not materialize the phantom line; filtering keeps the
        // sorted/non-overlap preconditions intact.
        val effective = edits.filter { it.start != it.end || it.replacement.isNotEmpty() }
        if (effective.isEmpty()) return this
        // A trailing empty line without an ending only says that the line
        // before it is terminated — the same bytes as the terminated form
        // (`sameEditableText`) — and the line API can leave it behind. Edits
        // go through the terminated form, so that the result never depends
        // on how the text got here (T-386): only in that form does a
        // document that renders with a final newline also have one.
        if (!endsWithNewline && lines.size > 1 && lines.last().isEmpty()) {
            return withState(lines = lines.dropLast(1), endings = endings.dropLast(1)).replaceRanges(edits)
        }
        val starts = IntArray(lines.size + 1)
        var acc = 0
        for (index in lines.indices) {
            starts[index] = acc
            acc += lines[index].length + 1
        }
        starts[lines.size] = acc
        val total = if (lines.isEmpty()) 0 else acc - 1 + if (endsWithNewline) 1 else 0

        for (index in effective.indices) {
            val edit = effective[index]
            require(edit.start in 0..total && edit.end in edit.start..total) {
                "range out of bounds: ${edit.start}..${edit.end} (length $total)"
            }
            if (index > 0) {
                val prev = effective[index - 1]
                require(prev.end <= edit.start) {
                    "ranges must be sorted and non-overlapping: $prev then $edit"
                }
                require(prev.start != edit.start || prev.end != edit.end) {
                    "identical ranges must be deduplicated by the caller: $edit"
                }
            }
        }

        // LF offset → (line, column); `total` past the final newline is the
        // virtual append position (lineCount, 0).
        fun locate(offset: Int): Pair<Int, Int> {
            if (lines.isEmpty()) return 0 to 0
            if (offset == total && endsWithNewline) return lines.size to 0
            var low = 0
            var high = lines.size - 1
            while (low < high) {
                val mid = (low + high + 1) / 2
                if (starts[mid] <= offset) low = mid else high = mid - 1
            }
            return low to (offset - starts[low])
        }

        // Merge adjacent edits sharing a line into one composite edit so the
        // emit pass advances monotonically (non-overlap guarantees the gap is
        // a single-line substring; bytes of the gap are preserved verbatim).
        val merged = ArrayList<RangeEdit>()
        for (edit in effective) {
            val last = merged.lastOrNull()
            if (last != null) {
                val (lastEl, lastEc) = locate(last.end)
                val (sl, sc) = locate(edit.start)
                if (sl == lastEl && sl < lines.size) {
                    val gap = lines[sl].substring(lastEc, sc)
                    merged[merged.lastIndex] =
                        RangeEdit(last.start, edit.end, last.replacement + gap + edit.replacement)
                    continue
                }
            }
            merged += edit
        }

        // m-1 (review M85): an edit COVERING the final newline deletes it
        // (parity with single-cursor DEL / withEditableText "final newline
        // follows text"); edits not covering it preserve the state (TC-2).
        // A document without lines has no final-newline state to preserve:
        // there the inserted text decides as well (T-386 — Enter on an empty
        // document used to be swallowed).
        val coversFinalNewline = lines.isEmpty() || endsWithNewline &&
            merged.last().end == total && merged.last().start < total
        var tailEndsWithNewline = false

        val newTexts = ArrayList<String>()
        val sources = ArrayList<Int?>()
        var cursor = 0
        for (edit in merged) {
            val (sl, sc) = locate(edit.start)
            val (el, ec) = locate(edit.end)
            while (cursor < sl) {
                newTexts += lines[cursor]
                sources += cursor
                cursor++
            }
            val repl = normalizeNewlines(edit.replacement)
            val prefix = if (sl == lines.size) "" else lines[sl].substring(0, sc)
            val suffix = if (el == lines.size) "" else lines[el].substring(ec)
            val splitLines = (prefix + repl + suffix).split('\n')
            // At the virtual EOF the trailing empty split element IS the final
            // newline (newEndings.last carries it) — emitting it as a line
            // would double the newline (m-1/M-7 review M85).
            val atEof = el == lines.size
            val blockLines =
                if (atEof && splitLines.size > 1 && splitLines.last().isEmpty()) {
                    splitLines.dropLast(1)
                } else {
                    splitLines
                }
            for ((blockIndex, blockLine) in blockLines.withIndex()) {
                newTexts += blockLine
                // The block's last line inherits the end boundary's separator;
                // created lines use the document style (assigned below).
                sources += if (blockIndex == blockLines.lastIndex && el < lines.size) el else null
            }
            if (atEof) {
                tailEndsWithNewline = splitLines.size > 1 && splitLines.last().isEmpty()
            }
            cursor = if (el == lines.size) lines.size else el + 1
        }
        while (cursor < lines.size) {
            newTexts += lines[cursor]
            sources += cursor
            cursor++
        }

        val newEndings = ArrayList<LineEnding?>(newTexts.size)
        for (index in newTexts.indices) {
            if (index == newTexts.lastIndex) {
                // Preserve the document's final-newline state and exact style,
                // unless an edit covered it (m-1): then it follows the text.
                newEndings += if (coversFinalNewline) {
                    if (tailEndsWithNewline) endings.lastOrNull() ?: lineEndingStyle else null
                } else {
                    endings.lastOrNull()
                }
            } else {
                val source = sources[index]
                newEndings += if (source == null) lineEndingStyle else endings[source] ?: lineEndingStyle
            }
        }
        // A trailing empty line without an ending only says that the line
        // before it is terminated — the bytes are identical (see
        // `sameEditableText`). Keep the terminated form (T-386): the
        // final-newline flag then matches the bytes, as it does after a
        // reload, and inserting at the virtual end behaves the same after
        // every edit instead of depending on how the text got there.
        val trailingPhantom = newTexts.size > 1 && newTexts.last().isEmpty() && newEndings.last() == null
        return withState(
            lines = if (trailingPhantom) newTexts.dropLast(1) else newTexts,
            endings = if (trailingPhantom) newEndings.dropLast(1) else newEndings,
        )
    }

    private fun withState(
        lines: List<String> = this.lines,
        endings: List<LineEnding?> = this.endings,
        savedBytes: ByteArray = this.savedBytes,
    ): EditorBuffer = EditorBuffer(
        lines = lines,
        endings = endings,
        lineEndingStyle = lineEndingStyle,
        hadBom = hadBom,
        savedBytes = savedBytes,
    )

    companion object {

        /** Loads UTF-8 bytes; BOM and line endings are detected and preserved. */
        fun fromBytes(bytes: ByteArray): EditorBuffer {
            val hasBom = bytes.size >= BOM.size &&
                bytes[0] == BOM[0] &&
                bytes[1] == BOM[1] &&
                bytes[2] == BOM[2]
            val payload = if (hasBom) bytes.copyOfRange(BOM.size, bytes.size) else bytes
            val text = String(payload, StandardCharsets.UTF_8)
            val parsed = parse(text)
            return EditorBuffer(
                lines = parsed.lines,
                endings = parsed.endings,
                lineEndingStyle = detectLineEnding(text),
                hadBom = hasBom,
                savedBytes = bytes.copyOf(),
            )
        }

        /**
         * Creates a buffer from already decoded text.
         *
         * A leading U+FEFF is treated as a BOM (unless [hadBom] is already
         * set); the buffer's [text] never includes it, [toBytes] re-adds it.
         */
        fun fromText(text: String, hadBom: Boolean = false): EditorBuffer {
            val startsWithBom = text.startsWith('\uFEFF')
            val content = if (startsWithBom) text.substring(1) else text
            val parsed = parse(content)
            return EditorBuffer(
                lines = parsed.lines,
                endings = parsed.endings,
                lineEndingStyle = detectLineEnding(content),
                hadBom = hadBom || startsWithBom,
                savedBytes = encode(content, hadBom || startsWithBom),
            )
        }

        private fun detectLineEnding(text: String): LineEnding {
            val firstLf = text.indexOf('\n')
            return if (firstLf > 0 && text[firstLf - 1] == '\r') LineEnding.CRLF else LineEnding.LF
        }

        private fun parse(text: String): Parsed {
            val lines = ArrayList<String>()
            val endings = ArrayList<LineEnding?>()
            var lineStart = 0
            var index = 0
            while (index < text.length) {
                if (text[index] == '\n') {
                    val crlf = index > lineStart && text[index - 1] == '\r'
                    val lineEnd = if (crlf) index - 1 else index
                    lines += text.substring(lineStart, lineEnd)
                    endings += if (crlf) LineEnding.CRLF else LineEnding.LF
                    lineStart = index + 1
                }
                index++
            }
            if (lineStart < text.length) {
                lines += text.substring(lineStart)
                endings += null
            }
            return Parsed(lines, endings)
        }

        private fun encode(text: String, hadBom: Boolean): ByteArray {
            val content = text.toByteArray(StandardCharsets.UTF_8)
            if (!hadBom) return content
            val result = ByteArray(BOM.size + content.size)
            System.arraycopy(BOM, 0, result, 0, BOM.size)
            System.arraycopy(content, 0, result, BOM.size, content.size)
            return result
        }

        private val BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
    }

    private data class Parsed(
        val lines: List<String>,
        val endings: List<LineEnding?>,
    )

    private data class EditedText(
        val lines: List<String>,
        val endsWithNewline: Boolean,
    )
}

/** Uniform large-document separators without one reference array entry per line. */
private class PackedLineEndings private constructor(
    private val body: LineEnding,
    private val last: LineEnding?,
    override val size: Int,
) : AbstractList<LineEnding?>() {
    override fun get(index: Int): LineEnding? {
        if (index !in 0 until size) throw IndexOutOfBoundsException("index=$index size=$size")
        return if (index == lastIndex) last else body
    }

    companion object {
        fun of(endings: List<LineEnding?>): List<LineEnding?> {
            if (endings is PackedLineEndings) return endings
            if (endings.size < 1024) return endings.toList()
            val body = endings.first() ?: return endings.toList()
            val last = endings.last()
            val uniform = (0 until endings.lastIndex).all { endings[it] == body }
            return if (uniform) PackedLineEndings(body, last, endings.size) else endings.toList()
        }
    }
}

/**
 * Immutable large-buffer line list without one retained String object per line.
 * Small buffers keep the ordinary list; the public List contract is unchanged.
 */
private class PackedLineList private constructor(
    val content: String,
    override val size: Int,
    /** Joined offsets of every eighth line, not another full per-line array. */
    private val checkpoints: IntArray,
) : AbstractList<String>() {
    val joinedLength: Int get() = content.length

    fun contentStart(index: Int): Int {
        var result = checkpoints[index / CHECKPOINT_STRIDE]
        repeat(index % CHECKPOINT_STRIDE) {
            result = content.indexOf('\n', result) + 1
        }
        return result
    }

    fun contentEnd(index: Int): Int {
        val start = contentStart(index)
        return content.indexOf('\n', start).let { if (it < 0) content.length else it }
    }

    fun contentLength(index: Int): Int = contentEnd(index) - contentStart(index)

    override fun get(index: Int): String {
        if (index !in 0 until size) throw IndexOutOfBoundsException("index=$index size=$size")
        return content.substring(contentStart(index), contentEnd(index))
    }

    fun charAt(line: Int, column: Int): Char = content[contentStart(line) + column]

    fun appendRange(out: StringBuilder, line: Int, from: Int, end: Int) {
        val start = contentStart(line)
        out.append(content, start + from, start + end)
    }

    fun lineAt(offset: Int): Int {
        var low = 0
        var high = checkpoints.lastIndex
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (checkpoints[mid] <= offset) low = mid else high = mid - 1
        }
        var line = low * CHECKPOINT_STRIDE
        var start = checkpoints[low]
        while (line < lastIndex) {
            val next = content.indexOf('\n', start) + 1
            if (next <= offset) {
                line++
                start = next
            } else {
                break
            }
        }
        return line
    }

    companion object {
        private const val PACK_THRESHOLD = 1024
        private const val CHECKPOINT_STRIDE = 8

        fun of(lines: List<String>): List<String> = when {
            lines is PackedLineList -> lines
            lines.size < PACK_THRESHOLD -> lines.toList()
            else -> {
                val checkpoints = IntArray((lines.size + CHECKPOINT_STRIDE - 1) / CHECKPOINT_STRIDE)
                var offset = 0
                for (index in lines.indices) {
                    if (index % CHECKPOINT_STRIDE == 0) checkpoints[index / CHECKPOINT_STRIDE] = offset
                    offset += lines[index].length + 1
                }
                val joined = buildString(offset - 1) {
                    lines.forEachIndexed { index, line ->
                        append(line)
                        if (index < lines.lastIndex) append('\n')
                    }
                }
                PackedLineList(joined, lines.size, checkpoints)
            }
        }
    }
}

/** Immutable, line-backed LF view; only a requested subsequence is copied. */
private class EditorBufferText(
    private val lines: List<String>,
    private val endsWithNewline: Boolean,
) : CharSequence {
    private val starts: IntArray?
    private val totalLength: Int

    init {
        if (lines is PackedLineList) {
            starts = null
            totalLength = lines.joinedLength + if (endsWithNewline) 1 else 0
        } else {
            val offsets = IntArray(lines.size + 1)
            var offset = 0
            for (index in lines.indices) {
                offsets[index] = offset
                offset += lines[index].length + 1
            }
            offsets[lines.size] = offset
            starts = offsets
            totalLength = if (lines.isEmpty()) 0 else offset - 1 + if (endsWithNewline) 1 else 0
        }
    }

    override val length: Int get() = totalLength

    override fun get(index: Int): Char {
        if (index !in 0 until totalLength) throw IndexOutOfBoundsException("index=$index length=$totalLength")
        val line = lineAt(index)
        val start = contentStart(line)
        val contentEnd = contentEnd(line)
        return if (index < contentEnd) {
            val column = index - start
            if (lines is PackedLineList) lines.charAt(line, column) else lines[line][column]
        } else {
            '\n'
        }
    }

    override fun subSequence(startIndex: Int, endIndex: Int): CharSequence {
        if (startIndex < 0 || endIndex < startIndex || endIndex > totalLength) {
            throw IndexOutOfBoundsException("range=$startIndex..$endIndex length=$totalLength")
        }
        if (startIndex == endIndex) return ""
        var line = lineAt(startIndex)
        var position = startIndex
        return buildString(endIndex - startIndex) {
            while (position < endIndex) {
                val start = contentStart(line)
                val contentEnd = contentEnd(line)
                if (position < contentEnd) {
                    val end = minOf(contentEnd, endIndex)
                    val from = position - start
                    if (lines is PackedLineList) {
                        lines.appendRange(this, line, from, from + (end - position))
                    } else {
                        append(lines[line], from, from + (end - position))
                    }
                    position = end
                }
                if (position < endIndex) {
                    check(position == contentEnd) { "invalid line-backed position $position after $contentEnd" }
                    append('\n')
                    position++
                    line++
                }
            }
        }
    }

    override fun toString(): String = subSequence(0, totalLength).toString()

    private fun contentStart(line: Int): Int =
        if (lines is PackedLineList) lines.contentStart(line) else starts!![line]

    private fun contentEnd(line: Int): Int =
        if (lines is PackedLineList) lines.contentEnd(line) else starts!![line] + lines[line].length

    private fun lineAt(offset: Int): Int {
        if (lines is PackedLineList) return lines.lineAt(offset)
        val offsets = checkNotNull(starts)
        var low = 0
        var high = lines.lastIndex
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (offsets[mid] <= offset) low = mid else high = mid - 1
        }
        return low
    }
}
