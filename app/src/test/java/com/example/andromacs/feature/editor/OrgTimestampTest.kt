package com.example.andromacs.feature.editor

import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests of the active Org timestamp formatter (S-043 FR-12, T-255).
 *
 * [OrgTimestamp.active] must produce `<YYYY-MM-DD Day>` with the English
 * three-letter weekday (Mon…Sun) regardless of the device locale — the same
 * form Org/Emacs writes for an active timestamp without a time component.
 */
class OrgTimestampTest {

    @Test
    fun `active wraps a known Monday as an org active timestamp`() {
        // 2024-01-01 — понедельник.
        assertEquals("<2024-01-01 Mon>", OrgTimestamp.active(LocalDate.of(2024, 1, 1)))
    }

    @Test
    fun `active wraps a known Sunday as an org active timestamp`() {
        // 2026-03-01 — воскресенье (фикстура outline «SCHEDULED: <2026-03-01 Sun>»).
        assertEquals("<2026-03-01 Sun>", OrgTimestamp.active(LocalDate.of(2026, 3, 1)))
    }

    @Test
    fun `active has the org active timestamp shape`() {
        val shape = Regex("<\\d{4}-\\d{2}-\\d{2} (Mon|Tue|Wed|Thu|Fri|Sat|Sun)>")
        assertTrue(shape.matches(OrgTimestamp.active(LocalDate.of(2026, 11, 24))))
        assertTrue(shape.matches(OrgTimestamp.active(LocalDate.of(2000, 2, 29))))
    }

    @Test
    fun `the weekday is correct for every day of a week`() {
        val expected = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        val monday = LocalDate.of(2024, 1, 1)
        for (index in 0 until 7) {
            val date = monday.plusDays(index.toLong())
            assertEquals("<$date ${expected[index]}>", OrgTimestamp.active(date))
        }
    }

    @Test
    fun `the weekday is English regardless of the default locale`() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ru"))
            assertEquals("<2024-01-01 Mon>", OrgTimestamp.active(LocalDate.of(2024, 1, 1)))
            Locale.setDefault(Locale.forLanguageTag("de"))
            assertEquals("<2026-03-01 Sun>", OrgTimestamp.active(LocalDate.of(2026, 3, 1)))
        } finally {
            Locale.setDefault(original)
        }
    }
}