package com.example.andromacs.ui.theme

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guard for S-056 FR-2 (T-306, review D-1/D-2/D-4): every non-ASCII character
 * the interface can draw must either exist in the bundled Roboto Mono faces or
 * be deliberately routed to the system family.
 *
 * The rule exists because the app draws its icons as **text**, and Roboto Mono
 * has no arrows/pictographs: such a glyph silently falls back to whatever the
 * device provides, which is exactly the uneven-metrics bug ADR-0021 removes.
 *
 * The scan covers `strings.xml` and Kotlin string literals in `app/src/main`,
 * so a new icon glyph cannot be added without being noticed. When a glyph is
 * genuinely missing from the font, add it to [SYSTEM_FAMILY_GLYPHS] **and** give
 * its `Text` an explicit `FontFamily.Default` at the call site.
 */
class IconGlyphCoverageTest {

    /**
     * Glyphs that are intentionally painted with the **system** family because
     * Roboto Mono has no such code point (each call site sets
     * `fontFamily = FontFamily.Default`).
     */
    private val systemFamilyGlyphs = setOf(
        '\u2630', // ☰ menu
        '\u2715', // ✕ close
        '\u2315', // ⌕ search
        '\u2328', // ⌨ keyboard (T-378)
        '\u2190', // ← back
        '\u270E', // ✎ edit
        '\u2922', // ⤢ widen
        '\u21B6', // ↶ undo
        '\u21B7', // ↷ redo
        '\u25B8', // ▸ collapsed
        '\u25BE', // ▾ expanded
        '\u25CF', // ● unsaved marker
        '\u2192', // → "before → after" in the replace bar
    )

    @Test
    fun `every non-ascii glyph is either in the bundled font or system-routed`() {
        val font = File("src/main/res/font/roboto_mono_regular.ttf")
        if (!font.exists()) return // resource-only check outside the app module
        val codePoints = readCmapFormat4(font.readBytes())

        val missing = LinkedHashMap<Char, String>()
        for ((char, where) in scannedGlyphs()) {
            if (char.code < 0x80) continue
            if (char in systemFamilyGlyphs) continue
            if (char.code in codePoints) continue
            missing[char] = where
        }

        assertTrue(
            "Глифы вне Roboto Mono без FontFamily.Default: " +
                missing.entries.joinToString { (c, w) -> "U+${c.code.toString(16)} '$c' ($w)" },
            missing.isEmpty(),
        )
    }

    @Test
    fun `the system-routed glyphs really are absent from the font`() {
        val font = File("src/main/res/font/roboto_mono_regular.ttf")
        if (!font.exists()) return
        val codePoints = readCmapFormat4(font.readBytes())

        // If the font ever gains one of these, the call-site override becomes
        // pointless and the list should shrink.
        val present = systemFamilyGlyphs.filter { it.code in codePoints }
        assertTrue("Эти глифы уже есть в шрифте, уберите их из списка: $present", present.isEmpty())
    }

    // ---------------------------------------------------------------------

    /** Non-ASCII characters of `strings.xml` plus Kotlin string literals. */
    private fun scannedGlyphs(): List<Pair<Char, String>> {
        val result = ArrayList<Pair<Char, String>>()

        val strings = File("src/main/res/values/strings.xml")
        if (strings.exists()) {
            Regex(">([^<]+)<").findAll(strings.readText()).forEach { match ->
                match.groupValues[1].forEach { char ->
                    if (char.code > 0x7F) result += char to "strings.xml"
                }
            }
        }

        File("src/main/java").walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                Regex("\"([^\"\\n]*)\"").findAll(file.readText()).forEach { match ->
                    match.groupValues[1].forEach { char ->
                        if (char.code > 0x7F) {
                            result += char to file.name
                        }
                    }
                }
            }
        return result
    }

    /** Code points of a TrueType `cmap` subtable in format 4. */
    private fun readCmapFormat4(bytes: ByteArray): Set<Int> {
        fun u8(at: Int): Int = bytes[at].toInt() and 0xFF
        fun u16(at: Int): Int = (u8(at) shl 8) or u8(at + 1)
        fun i16(at: Int): Int = u16(at).let { if (it >= 0x8000) it - 0x10000 else it }
        fun u32(at: Int): Long =
            (u16(at).toLong() shl 16) or u16(at + 2).toLong()

        val tableCount = u16(4)
        var cmapOffset = -1
        for (i in 0 until tableCount) {
            val record = 12 + i * 16
            val tag = String(bytes, record, 4, Charsets.ISO_8859_1)
            if (tag == "cmap") cmapOffset = u32(record + 8).toInt()
        }
        if (cmapOffset < 0) return emptySet()

        val subtableCount = u16(cmapOffset + 2)
        var format4 = -1
        for (i in 0 until subtableCount) {
            val record = cmapOffset + 4 + i * 8
            val subtable = cmapOffset + u32(record + 4).toInt()
            if (u16(subtable) == 4) format4 = subtable
        }
        if (format4 < 0) return emptySet()

        val segCount = u16(format4 + 6) / 2
        val endCodes = format4 + 14
        val startCodes = endCodes + segCount * 2 + 2
        val deltas = startCodes + segCount * 2
        val rangeOffsets = deltas + segCount * 2

        val codePoints = HashSet<Int>()
        for (segment in 0 until segCount) {
            val end = u16(endCodes + segment * 2)
            val start = u16(startCodes + segment * 2)
            val delta = i16(deltas + segment * 2)
            val rangeOffsetAt = rangeOffsets + segment * 2
            val rangeOffset = u16(rangeOffsetAt)
            for (code in start..end) {
                if (code == 0xFFFF) continue
                val glyph = if (rangeOffset == 0) {
                    (code + delta) and 0xFFFF
                } else {
                    val address = rangeOffsetAt + rangeOffset + (code - start) * 2
                    u16(address)
                }
                if (glyph != 0) codePoints += code
            }
        }
        return codePoints
    }
}
