package com.example.andromacs.core.editor

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Date-picker planning rules (S-024 FR-D, T-136). */
class PlanningDateTest {

    private fun date(text: String) = LocalDate.parse(text)

    @Test
    fun `finds SCHEDULED and DEADLINE with parsed dates`() {
        val scheduled = PlanningDate.find("SCHEDULED: <2026-03-01 Sun>")
        assertEquals(1, scheduled.size)
        assertEquals(PlanningDate.Type.SCHEDULED, scheduled[0].type)
        assertEquals(date("2026-03-01"), scheduled[0].date)

        val deadline = PlanningDate.find("  DEADLINE: <2026-12-31 Thu 18:00>")
        assertEquals(1, deadline.size)
        assertEquals(PlanningDate.Type.DEADLINE, deadline[0].type)
        assertEquals(date("2026-12-31"), deadline[0].date)
    }

    @Test
    fun `finds both entries on one line`() {
        val targets = PlanningDate.find(
            "SCHEDULED: <2026-03-01 Sun> DEADLINE: <2026-03-05 Thu>",
        )
        assertEquals(2, targets.size)
        assertEquals(PlanningDate.Type.SCHEDULED, targets[0].type)
        assertEquals(PlanningDate.Type.DEADLINE, targets[1].type)
        assertTrue(targets[0].keywordStart < targets[1].keywordStart)
    }

    @Test
    fun `ignores CLOSED and body text`() {
        assertTrue(PlanningDate.find("CLOSED: [2026-03-01 Sun 10:00]").isEmpty())
        assertTrue(PlanningDate.find("Body mentions SCHEDULING only").isEmpty())
    }

    @Test
    fun `missing timestamp yields no date and null offsets`() {
        val target = PlanningDate.find("SCHEDULED:").single()
        assertNull(target.date)
        assertNull(target.timestampStart)
        assertNull(target.timestampEndExclusive)
    }

    @Test
    fun `replaces date keeping weekday and repeater`() {
        val line = "SCHEDULED: <2026-03-01 Sun +1w>"
        val target = PlanningDate.find(line).single()

        assertEquals(
            "SCHEDULED: <2026-03-15 Sun +1w>",
            PlanningDate.replaceDate(line, target, date("2026-03-15")),
        )
    }

    @Test
    fun `replaces date keeping time range`() {
        val line = "DEADLINE: <2026-03-01 Sun 10:00-11:30>"
        val target = PlanningDate.find(line).single()

        assertEquals(
            "DEADLINE: <2026-03-02 Mon 10:00-11:30>",
            PlanningDate.replaceDate(line, target, date("2026-03-02")),
        )
    }

    @Test
    fun `replaces date keeping time and repeater together`() {
        val line = "SCHEDULED: <2026-03-01 Sun 10:00-11:30 +1w>"
        val target = PlanningDate.find(line).single()

        assertEquals(
            "SCHEDULED: <2026-03-08 Sun 10:00-11:30 +1w>",
            PlanningDate.replaceDate(line, target, date("2026-03-08")),
        )
    }

    @Test
    fun `unparseable timestamp is replaced entirely`() {
        val line = "SCHEDULED: <next monday>"
        val target = PlanningDate.find(line).single()
        assertNull(target.date)

        assertEquals(
            "SCHEDULED: <2026-03-01 Sun>",
            PlanningDate.replaceDate(line, target, date("2026-03-01")),
        )
    }

    @Test
    fun `empty planning entry gets a timestamp`() {
        val line = "SCHEDULED:"
        val target = PlanningDate.find(line).single()

        assertEquals(
            "SCHEDULED: <2026-03-01 Sun>",
            PlanningDate.replaceDate(line, target, date("2026-03-01")),
        )
    }

    @Test
    fun `empty planning entry with trailing spaces normalises spacing`() {
        val line = "  DEADLINE:   "
        val target = PlanningDate.find(line).single()

        assertEquals(
            "  DEADLINE: <2026-03-01 Sun>",
            PlanningDate.replaceDate(line, target, date("2026-03-01")),
        )
    }

    @Test
    fun `replaces only the selected entry on a shared line`() {
        val line = "SCHEDULED: <2026-03-01 Sun> DEADLINE: <2026-03-05 Thu>"
        val deadline = PlanningDate.find(line)[1]

        assertEquals(
            "SCHEDULED: <2026-03-01 Sun> DEADLINE: <2026-04-10 Fri>",
            PlanningDate.replaceDate(line, deadline, date("2026-04-10")),
        )
    }

    @Test
    fun `nearest picks the entry under the tap`() {
        val line = "SCHEDULED: <2026-03-01 Sun> DEADLINE: <2026-03-05 Thu>"
        val targets = PlanningDate.find(line)

        assertEquals(PlanningDate.Type.SCHEDULED, PlanningDate.nearest(targets, 3)?.type)
        assertEquals(PlanningDate.Type.DEADLINE, PlanningDate.nearest(targets, 40)?.type)
    }

    @Test
    fun `formats English weekday abbreviation`() {
        assertEquals("2026-03-01 Sun", PlanningDate.formatDate(date("2026-03-01")))
        assertEquals("2026-03-02 Mon", PlanningDate.formatDate(date("2026-03-02")))
        assertEquals("2026-03-07 Sat", PlanningDate.formatDate(date("2026-03-07")))
    }

    // ------------------------------------------------------------------
    // Shift+swipe timestamp editing (S-024 FR-E3, T-137)
    // ------------------------------------------------------------------

    @Test
    fun `shift on year field changes the year and weekday`() {
        val line = "SCHEDULED: <2026-03-01 Sun 10:00-11:30 +1w>"
        val offset = line.indexOf("2026") + 1

        assertEquals(
            "SCHEDULED: <2027-03-01 Mon 10:00-11:30 +1w>",
            PlanningDate.adjustTimestampAt(line, offset, 1),
        )
    }

    @Test
    fun `shift on month field changes the month and weekday`() {
        val line = "SCHEDULED: <2026-03-01 Sun>"
        val offset = line.indexOf("2026-03") + 5 // month digits

        assertEquals(
            "SCHEDULED: <2026-04-01 Wed>",
            PlanningDate.adjustTimestampAt(line, offset, 1),
        )
    }

    @Test
    fun `shift on day field changes the day and weekday`() {
        val line = "SCHEDULED: <2026-03-01 Sun>"
        val offset = line.indexOf("2026-03-01") + 9 // day digits

        assertEquals(
            "SCHEDULED: <2026-03-02 Mon>",
            PlanningDate.adjustTimestampAt(line, offset, 1),
        )
        assertEquals(
            "SCHEDULED: <2026-02-28 Sat>",
            PlanningDate.adjustTimestampAt(line, offset, -1),
        )
    }

    @Test
    fun `shift on hour rolls over to the next day`() {
        val line = "SCHEDULED: <2026-03-01 Sun 23:30>"
        val offset = line.indexOf("23:30") + 1

        assertEquals(
            "SCHEDULED: <2026-03-02 Mon 00:30>",
            PlanningDate.adjustTimestampAt(line, offset, 1),
        )
    }

    @Test
    fun `shift on minute rolls over the hour`() {
        val line = "SCHEDULED: <2026-03-01 Sun 10:59>"
        val offset = line.indexOf("10:59") + 4

        assertEquals(
            "SCHEDULED: <2026-03-01 Sun 11:00>",
            PlanningDate.adjustTimestampAt(line, offset, 1),
        )
    }

    @Test
    fun `shift on a time range moves both ends`() {
        val line = "DEADLINE: <2026-03-01 Sun 10:00-11:30>"
        val offset = line.indexOf("10:00") + 1

        assertEquals(
            "DEADLINE: <2026-03-01 Sun 11:00-12:30>",
            PlanningDate.adjustTimestampAt(line, offset, 1),
        )
    }

    @Test
    fun `shift ignores weekday, separators and repeater`() {
        val line = "SCHEDULED: <2026-03-01 Sun 10:00 +1w>"

        assertNull(PlanningDate.adjustTimestampAt(line, line.indexOf("Sun") + 1, 1))
        assertNull(PlanningDate.adjustTimestampAt(line, line.indexOf("+1w") + 1, 1))
        assertNull(PlanningDate.adjustTimestampAt(line, line.indexOf("+1w") - 1, 1))
    }

    @Test
    fun `shift does nothing outside a timestamp`() {
        val line = "SCHEDULED: <2026-03-01 Sun>"
        assertNull(PlanningDate.adjustTimestampAt(line, 0, 1))
        assertNull(PlanningDate.adjustTimestampAt(line, line.length - 1, 1))
        assertNull(PlanningDate.adjustTimestampAt("Body text", 3, 1))
    }

    @Test
    fun `shift edits only the timestamp under the cursor`() {
        val line = "SCHEDULED: <2026-03-01 Sun> DEADLINE: <2026-03-05 Thu>"
        val offset = line.indexOf("2026-03-05") + 9

        assertEquals(
            "SCHEDULED: <2026-03-01 Sun> DEADLINE: <2026-03-06 Fri>",
            PlanningDate.adjustTimestampAt(line, offset, 1),
        )
    }
}
