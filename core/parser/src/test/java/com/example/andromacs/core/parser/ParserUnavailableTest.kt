package com.example.andromacs.core.parser

import java.io.ByteArrayInputStream
import java.io.StringReader
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Деградация без падения: нативная библиотека недоступна (NFR-14, ADR-0017).
 *
 * Отката на Kotlin-парсер больше нет, поэтому единственная безопасная реакция —
 * понятное [ParserUnavailableException] вместо `UnsatisfiedLinkError`. Вызывающий
 * код (outline/индексатор) перехватывает его и показывает сообщение.
 */
class ParserUnavailableTest {

    @Test
    fun `the unavailable engine reports itself as unavailable`() {
        assertEquals("unavailable", UnavailableOrgParserEngine.name)
        assertFalse(UnavailableOrgParserEngine.isAvailable)
    }

    @Test
    fun `the unavailable engine throws a readable exception`() {
        val error = assertFailsWith<ParserUnavailableException> {
            UnavailableOrgParserEngine.parseText("* A\n", "a.org", OrgParseConfig.DEFAULT)
        }
        assertTrue(
            error.message.orEmpty().contains("не загрузилась нативная библиотека"),
            "unexpected message: ${error.message}",
        )
    }

    @Test
    fun `the reader propagates the unavailable engine as ParserUnavailableException`() {
        val previous = OrgDocumentReader.engine
        try {
            OrgDocumentReader.engine = UnavailableOrgParserEngine

            assertFailsWith<ParserUnavailableException> {
                OrgDocumentReader.read(ByteArrayInputStream("* A\n".toByteArray()), path = "a.org")
            }
            assertFailsWith<ParserUnavailableException> {
                OrgDocumentReader.read(StringReader("* A\n").buffered(), path = "a.org")
            }
            assertFailsWith<ParserUnavailableException> {
                LinesOrgDocumentSource(listOf("* A"), "a.org").readDocument()
            }
            assertFailsWith<ParserUnavailableException> {
                OrgDocumentReader.readCached(
                    input = ByteArrayInputStream("* A\n".toByteArray()),
                    path = "a.org",
                    cache = RustParseCache(Files.createTempDirectory("andromacs-cache").toFile()),
                )
            }
        } finally {
            OrgDocumentReader.engine = previous
        }
    }
}
