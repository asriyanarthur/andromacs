package com.example.andromacs.core.io.mirror

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Unit tests for the mirror root-id directory naming (T-016).
 */
class MirrorRootIdTest {

    @Test
    fun `same raw id always maps to the same directory name`() {
        val first = rootIdToDirName("primary:Org")
        val second = rootIdToDirName("primary:Org")

        assertEquals(first, second)
    }

    @Test
    fun `prefix stays readable while unsafe characters are sanitized`() {
        val name = rootIdToDirName("primary:Org")!!

        assertTrue(name.startsWith("primary_Org-"))
        assertFalse(name.contains(':'))
        assertFalse(name.contains('/'))
    }

    @Test
    fun `sanitized collisions are disambiguated by the hash`() {
        // Both sanitize to the same prefix (`primary_Org`) but are different ids.
        assertNotEquals(rootIdToDirName("primary:Org"), rootIdToDirName("primary/Org"))
        assertNotEquals(rootIdToDirName("primary:Org"), rootIdToDirName("primary:Org/Sub"))
    }

    @Test
    fun `result is a single safe path segment`() {
        val ids = listOf(
            "primary:Org",
            "primary:Org/Sub",
            "content://com.android.externalstorage.documents/tree/primary%3AOrg",
            "скачать:Дом",
            "a\\b",
            "a\u0000b",
            "..",
            ".",
            "  ",
        )

        for (id in ids) {
            val name = rootIdToDirName(id) ?: continue
            assertFalse("name must not contain /: $name", name.contains('/'))
            assertFalse("name must not contain \\: $name", name.contains('\\'))
            assertFalse("name must not contain NUL: $name", name.contains('\u0000'))
            assertNotEquals(".", name)
            assertNotEquals("..", name)
            assertFalse("name must not be hidden: $name", name.startsWith("."))
            assertTrue("name is too long: $name", name.length <= 65)
            assertEquals("must be one segment: $name", name, File(name).name)
        }
    }

    @Test
    fun `blank ids have no directory name`() {
        assertNull(rootIdToDirName(""))
        assertNull(rootIdToDirName("   \n\t"))
    }

    @Test
    fun `long unicode ids stay safe and short`() {
        val name = rootIdToDirName("😀".repeat(1_000))!!

        assertTrue(name.length <= 65)
        assertTrue(name.all { char -> char.code < 128 })
        assertFalse(name.contains('\u0000'))
    }

    @Test
    fun `leading dots are removed from the prefix`() {
        val name = rootIdToDirName("...hidden")!!

        assertFalse(name.startsWith("."))
    }
}
