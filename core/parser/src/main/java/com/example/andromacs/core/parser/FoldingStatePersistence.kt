package com.example.andromacs.core.parser

/**
 * Persistence of per-file folding state **between sessions** in a restricted
 * elisp subset (S-046 FR-4/FR-6/FR-7; реализация — T-264, круг 1).
 *
 * The store is one app-private text file (`filesDir/andromacs-folding.el`).
 * Only this exact form is readable; anything else is ignored — never throws,
 * never evaluates elisp (the parser reads only the subset this class emits):
 *
 * ```el
 * ;; andromacs folding state — -*- mode: emacs-lisp; -*-
 * ;; version: 2
 * (("mirror/root/notes.org" (0 1 "Alpha") (3 2 "Nested"))
 *  ("mirror/root/home.org" (5 1)))
 * ```
 *
 * Top level: alist — string key (mirror-relative path) → list of `(startLine level)`
 * pairs, exactly the [FoldingKey] components. Version 2 adds an optional quoted
 * title after those numbers, so a clean restore can reject a different headline
 * that reused the key; v1 pairs stay readable, but are ambiguous at restore and
 * therefore fail open. A key whose list is empty is meaningful: "user touched
 * folding, everything expanded" (FR-4) — it beats `#+STARTUP:` on reopen. A key
 * with a malformed pair is skipped entirely
 * (FR-7); a broken file / wrong version / unbalanced parens yields an empty
 * map (fallback = S-040 in-session behaviour).
 *
 * Round 1 is the pure core component: no file I/O, no Android, no coroutines.
 * File-backed store + VM wiring live in `:app` (round 2).
 */
object FoldingStatePersistence {

    const val STORE_VERSION = 2
    private const val LEGACY_STORE_VERSION = 1

    /**
     * Reads the restricted alist into `path → FoldingState` (insertion order
     * preserved — [write] relies on it for a stable round-trip). Never throws:
     * malformed input → empty map (FR-7), including a `;; version:` other than
     * [STORE_VERSION].
     */
    fun read(lines: List<String>): Map<String, FoldingState> {
        val versionLine = lines.firstOrNull { it.trimStart().startsWith(";; version:") }
        if (versionLine != null) {
            val version = versionLine.trimStart().removePrefix(";;").trim().removePrefix("version:").trim().toIntOrNull()
            if (version != STORE_VERSION && version != LEGACY_STORE_VERSION) return emptyMap()
        }
        val tokens = tokenize(lines) ?: return emptyMap()
        return parseAlist(tokens) ?: emptyMap()
    }

    /**
     * Canonical snapshot lines for [map]. Empty map → empty list: the caller
     * does not write the file at all (FR-6). Keys in map order; each entry on
     * its own line. Round-trip stable: `read(write(m)) == m` and
     * `write(read(w)) == w` for files this class produced.
     */
    fun write(map: Map<String, FoldingState>): List<String> {
        if (map.isEmpty()) return emptyList()
        val header = listOf(
            ";; andromacs folding state — -*- mode: emacs-lisp; -*-",
            ";; version: $STORE_VERSION",
        )
        val escaped: (String) -> String = { p -> p.replace("\\", "\\\\").replace("\"", "\\\"") }
        val entries = map.map { (path, state) ->
            val pairs = state.collapsed.joinToString(" ") { key ->
                val coordinates = "${key.startLine} ${key.level}"
                val title = state.titles[key]
                if (title == null) {
                    "($coordinates)"
                } else {
                    "($coordinates \"${escaped(title)}\")"
                }
            }
            val body = if (pairs.isEmpty()) "" else " $pairs"
            "(\"${escaped(path)}\"$body)"
        }
        return header + listOf("(" + entries.joinToString("\n") + ")")
    }

    // ---------- internals ----------

    private sealed class Token {
        data object Open : Token()
        data object Close : Token()
        data class Str(val value: String) : Token()
        data class Num(val value: Int) : Token()
        data class Atom(val text: String) : Token()
    }

    /** Tokenizes the restricted grammar; bare words become [Token.Atom] (an
     * entry containing one is skipped, FR-7), unbalanced structure is caught
     * later in parsing. Only an unterminated string is truly fatal (null). */
    private fun tokenize(lines: List<String>): List<Token>? {
        val code = lines.filterNot { it.trimStart().startsWith(";") }.joinToString("\n")
        val tokens = mutableListOf<Token>()
        var i = 0
        while (i < code.length) {
            when (val c = code[i]) {
                '(' -> { tokens += Token.Open; i++ }
                ')' -> { tokens += Token.Close; i++ }
                '"' -> {
                    val sb = StringBuilder()
                    i++
                    while (i < code.length) {
                        when (val q = code[i]) {
                            '\\' -> {
                                if (i + 1 >= code.length) return null
                                val next = code[i + 1]
                                sb.append(if (next == '"' || next == '\\') next else q.toString() + next.toString())
                                i += 2
                            }
                            '"' -> { i++; break }
                            else -> { sb.append(q); i++ }
                        }
                    }
                    tokens += Token.Str(sb.toString())
                }
                '-', in '0'..'9' -> {
                    val start = i
                    if (c == '-') i++
                    var digits = 0
                    while (i < code.length && code[i].isDigit()) { i++; digits++ }
                    if (digits == 0) {
                        // lone '-' is an atom, e.g. a path fragment
                        i = scanAtom(code, i, start, tokens)
                        continue
                    }
                    tokens += Token.Num(code.substring(start, i).toInt())
                }
                else -> {
                    if (c.isWhitespace()) { i++; continue }
                    i = scanAtom(code, i, i, tokens)
                }
            }
        }
        return tokens
    }

    private fun scanAtom(code: String, from: Int, start: Int, tokens: MutableList<Token>): Int {
        var i = from
        while (i < code.length && !code[i].isWhitespace() && code[i] != '(' && code[i] != ')' && code[i] != '"') i++
        tokens += Token.Atom(code.substring(start, i))
        return i
    }

    /** Top level: `(` entry* `)` with nothing else; null on structural break (FR-7). */
    private fun parseAlist(tokens: List<Token>): Map<String, FoldingState>? {
        if (tokens.firstOrNull() != Token.Open) return null
        var pos = 1
        val map = linkedMapOf<String, FoldingState>()
        while (pos < tokens.size && tokens[pos] != Token.Close) {
            val entry = tokens[pos]
            if (entry != Token.Open) return null
            val (collapsed, nextPos) = parseEntry(tokens, pos) ?: return null
            pos = nextPos
            if (collapsed != null) map.putAll(collapsed)
        }
        if (pos >= tokens.size || tokens[pos] != Token.Close) return null
        pos++
        if (pos != tokens.size) return null
        return map
    }

    /**
     * One alist entry: `(` string pair* `)`. Malformed list → entry skipped
     * (FR-7, other entries survive). Returns (entriesToAdd, positionAfterEntry)
     * or null when the stream itself is broken (whole file unusable).
     */
    private fun parseEntry(
        tokens: List<Token>,
        start: Int,
    ): Pair<Map<String, FoldingState>?, Int>? {
        var pos = start + 1 // after entry's Open
        if (pos >= tokens.size) return null
        val key = (tokens[pos] as? Token.Str) ?: return skipToClose(tokens, pos)
        pos++
        val collapsed = mutableSetOf<FoldingKey>()
        val titles = mutableMapOf<FoldingKey, String>()
        while (pos < tokens.size && tokens[pos] != Token.Close) {
            val pair = tokens[pos]
            if (pair != Token.Open) return skipToClose(tokens, pos)
            if (pos + 3 >= tokens.size) return null
            val a = tokens[pos + 1]
            val b = tokens[pos + 2]
            if (a !is Token.Num || b !is Token.Num) {
                return skipToClose(tokens, pos) // malformed pair → entry skipped (FR-7)
            }
            val keyOk = runCatching { FoldingKey(startLine = a.value, level = b.value) }.getOrNull()
            if (keyOk == null) return skipToClose(tokens, pos) // require() failed → skip entry
            when {
                // v1 and v2-without-title remain readable, but applyLoaded treats
                // the missing title as ambiguous and leaves that node expanded.
                tokens[pos + 3] == Token.Close -> pos += 4
                pos + 4 < tokens.size &&
                    tokens[pos + 3] is Token.Str &&
                    tokens[pos + 4] == Token.Close -> {
                    titles[keyOk] = (tokens[pos + 3] as Token.Str).value
                    pos += 5
                }
                else -> return skipToClose(tokens, pos)
            }
            collapsed += keyOk
        }
        if (pos >= tokens.size || tokens[pos] != Token.Close) return null
        return Pair(mapOf(key.value to FoldingState(collapsed = collapsed, titles = titles)), pos + 1)
    }

    /** Advances past the current list's closing `)`; null if the stream breaks. */
    private fun skipToClose(tokens: List<Token>, from: Int): Pair<Map<String, FoldingState>?, Int>? {
        var depth = 1
        var pos = from
        while (pos < tokens.size && depth > 0) {
            when (tokens[pos]) {
                Token.Open -> depth++
                Token.Close -> depth--
                else -> {}
            }
            pos++
        }
        if (depth != 0) return null
        return Pair(null, pos)
    }
}
