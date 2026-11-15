package com.example.andromacs.core.editor

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Setting/removing SCHEDULED/DEADLINE by heading (S-038 FR-P1, TC-2, T-208). */
class PlanningEditTest {

    private fun buffer(text: String) = EditorBuffer.fromText(text)

    private fun success(result: PlanningEditResult): EditorBuffer {
        assertIs<PlanningEditResult.Success>(result, "expected Success, got $result")
        return result.buffer
    }

    private fun date(text: String): LocalDate = LocalDate.parse(text)

    private fun setScheduled(
        text: String,
        headline: Int = 0,
        value: String = "2026-11-20",
    ): String = success(
        PlanningEdit.set(buffer(text), headline, PlanningDate.Type.SCHEDULED, date(value)),
    ).text()

    private fun setDeadline(
        text: String,
        headline: Int = 0,
        value: String = "2026-11-25",
    ): String = success(
        PlanningEdit.set(buffer(text), headline, PlanningDate.Type.DEADLINE, date(value)),
    ).text()

    private fun remove(
        text: String,
        headline: Int = 0,
        type: PlanningDate.Type = PlanningDate.Type.SCHEDULED,
    ): String = success(PlanningEdit.remove(buffer(text), headline, type)).text()

    @Test
    fun `inserts a planning line right after the heading`() {
        assertEquals(
            "* TODO Task\nSCHEDULED: <2026-11-20 Fri>\nbody text\n",
            setScheduled("* TODO Task\nbody text\n"),
        )
    }

    @Test
    fun `inserts a deadline on a last line without a trailing newline`() {
        assertEquals(
            "* Task\nDEADLINE: <2026-11-25 Wed>",
            setDeadline("* Task"),
        )
    }

    @Test
    fun `replaces an existing date in place`() {
        assertEquals(
            "* T\nSCHEDULED: <2026-11-20 Fri>\nbody\n",
            setScheduled("* T\nSCHEDULED: <2026-11-18 Wed>\nbody\n"),
        )
    }

    @Test
    fun `replacing a date keeps the time of day`() {
        assertEquals(
            "* T\nSCHEDULED: <2026-11-27 Fri 10:00>\n",
            setScheduled("* T\nSCHEDULED: <2026-11-20 Fri 10:00>\n", value = "2026-11-27"),
        )
    }

    @Test
    fun `two types on one line are edited independently`() {
        val text = "* T\nSCHEDULED: <2026-11-18 Wed> DEADLINE: <2026-11-25 Wed>\n"

        assertEquals(
            "* T\nSCHEDULED: <2026-11-20 Fri> DEADLINE: <2026-11-25 Wed>\n",
            setScheduled(text),
        )
        assertEquals(
            "* T\nSCHEDULED: <2026-11-18 Wed> DEADLINE: <2026-12-01 Tue>\n",
            setDeadline(text, value = "2026-12-01"),
        )
    }

    @Test
    fun `appends another type to the existing planning line`() {
        assertEquals(
            "* T\nSCHEDULED: <2026-11-20 Fri> DEADLINE: <2026-11-25 Wed>\n",
            setDeadline("* T\nSCHEDULED: <2026-11-20 Fri>\n"),
        )
    }

    @Test
    fun `a CLOSED line hosts the new entry and stays untouched`() {
        assertEquals(
            "* T\nCLOSED: [2026-11-10 Tue] SCHEDULED: <2026-11-20 Fri>\n",
            setScheduled("* T\nCLOSED: [2026-11-10 Tue]\n"),
        )
    }

    @Test
    fun `removing one of two entries keeps the line and the other entry`() {
        val text = "* T\nSCHEDULED: <2026-11-20 Fri> DEADLINE: <2026-11-25 Wed>\n"

        assertEquals(
            "* T\nSCHEDULED: <2026-11-20 Fri>\n",
            remove(text, type = PlanningDate.Type.DEADLINE),
        )
        assertEquals(
            "* T\nDEADLINE: <2026-11-25 Wed>\n",
            remove(text, type = PlanningDate.Type.SCHEDULED),
        )
    }

    @Test
    fun `removing cleans up the extra spaces around the entry`() {
        assertEquals(
            "* T\nDEADLINE: <2026-11-25 Wed>\n",
            remove("* T\nSCHEDULED: <2026-11-20 Fri>   DEADLINE: <2026-11-25 Wed>\n"),
        )
    }

    @Test
    fun `removing the only entry deletes the line`() {
        assertEquals(
            "* T\nbody\n",
            remove("* T\nSCHEDULED: <2026-11-20 Fri>\nbody\n"),
        )
    }

    @Test
    fun `removing a type that is absent leaves the buffer unchanged`() {
        val text = "* T\nSCHEDULED: <2026-11-20 Fri>\nbody\n"

        assertEquals(
            text,
            remove(text, type = PlanningDate.Type.DEADLINE),
        )
    }

    @Test
    fun `a headline outside the buffer or without a star is missing`() {
        val source = buffer("* A\nbody\n")

        assertIs<PlanningEditResult.HeadlineMissing>(
            PlanningEdit.set(source, 1, PlanningDate.Type.SCHEDULED, date("2026-11-20")),
        )
        assertIs<PlanningEditResult.HeadlineMissing>(
            PlanningEdit.set(source, -1, PlanningDate.Type.SCHEDULED, date("2026-11-20")),
        )
        assertIs<PlanningEditResult.HeadlineMissing>(
            PlanningEdit.set(source, 2, PlanningDate.Type.SCHEDULED, date("2026-11-20")),
        )
        assertIs<PlanningEditResult.HeadlineMissing>(
            PlanningEdit.remove(source, 1, PlanningDate.Type.SCHEDULED),
        )
        assertIs<PlanningEditResult.HeadlineMissing>(
            PlanningEdit.remove(EditorBuffer.fromText(""), 0, PlanningDate.Type.SCHEDULED),
        )
    }

    @Test
    fun `editing a heading leaves every other line byte-for-byte identical`() {
        val before = "* One\nSCHEDULED: <2026-11-18 Wed>\n:PROPERTIES:\n:ID: a-1\n:END:\n" +
            "* Two\nbody keeps  double  spaces\n"
        val after = setScheduled(before)

        assertEquals(
            "* One\nSCHEDULED: <2026-11-20 Fri>\n:PROPERTIES:\n:ID: a-1\n:END:\n" +
                "* Two\nbody keeps  double  spaces\n",
            after,
        )
        assertTrue(after.startsWith("* One\nSCHEDULED: <2026-11-20 Fri>\n:PROPERTIES:"))
    }

    @Test
    fun `CRLF documents keep their line endings`() {
        assertEquals(
            "* A\r\nSCHEDULED: <2026-11-20 Fri>\r\nbody\r\n",
            setScheduled("* A\r\nbody\r\n"),
        )
        assertEquals(
            "* A\r\nSCHEDULED: <2026-11-20 Fri>\r\nbody\r\n",
            setScheduled("* A\r\nSCHEDULED: <2026-11-18 Wed>\r\nbody\r\n"),
        )
    }

    @Test
    fun `a sub-heading at a later line is edited in place`() {
        val text = "* One\nbody\n** Two\nDEADLINE: <2026-11-25 Wed>\n"

        assertEquals(
            "* One\nbody\n** Two\nDEADLINE: <2026-12-01 Tue>\n",
            setDeadline(text, headline = 2, value = "2026-12-01"),
        )
    }
}
