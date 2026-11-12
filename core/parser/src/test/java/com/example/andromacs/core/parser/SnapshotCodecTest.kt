package com.example.andromacs.core.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Tests for the snapshot encoder itself (T-023): exact formatting and escaping.
 */
class SnapshotCodecTest {

    @Test
    fun `encodes the empty document`() {
        val doc = OrgDocument(path = "empty.org", lines = 0, roots = emptyList())

        assertEquals(
            """
            {
              "lines": 0,
              "roots": [],
              "blocks": []
            }
            """.trimIndent() + "\n",
            SnapshotCodec.encode(doc),
        )
    }

    @Test
    fun `encodes headlines, planning, properties and blocks deterministically`() {
        val child = Headline(
            level = 2,
            title = "Child",
            body = "Тело ребёнка",
            startLine = 2,
            endLine = 4,
        )
        val parent = Headline(
            level = 1,
            title = "Parent",
            todoKeyword = "TODO",
            priority = 'A',
            tags = listOf("work"),
            planning = Planning(scheduled = "<2026-03-01 Sun>"),
            properties = linkedMapOf("ID" to "x"),
            body = "Тело родителя",
            startLine = 1,
            endLine = 5,
            children = listOf(child),
        )
        val doc = OrgDocument(
            path = "test.org",
            lines = 5,
            roots = listOf(parent),
            blocks = listOf(Block(3, 5, BlockKind.SRC)),
        )

        assertEquals(
            """
            {
              "lines": 5,
              "roots": [
                {
                  "level": 1,
                  "startLine": 1,
                  "endLine": 5,
                  "title": "Parent",
                  "todoKeyword": "TODO",
                  "priority": "A",
                  "tags": ["work"],
                  "planning": {
                    "scheduled": "<2026-03-01 Sun>",
                    "deadline": null,
                    "closed": null
                  },
                  "properties": {
                    "ID": "x"
                  },
                  "body": "Тело родителя",
                  "children": [
                    {
                      "level": 2,
                      "startLine": 2,
                      "endLine": 4,
                      "title": "Child",
                      "todoKeyword": null,
                      "priority": null,
                      "tags": [],
                      "planning": null,
                      "properties": {},
                      "body": "Тело ребёнка",
                      "children": []
                    }
                  ]
                }
              ],
              "blocks": [
                {
                  "kind": "SRC",
                  "startLine": 3,
                  "endLine": 5
                }
              ]
            }
            """.trimIndent() + "\n",
            SnapshotCodec.encode(doc),
        )
    }

    @Test
    fun `escapes quotes, backslashes, control characters and sorts property keys`() {
        val headline = Headline(
            level = 1,
            title = "Quote \" backslash \\ newline\n tab\t control\u0001",
            properties = linkedMapOf(
                "z" to "last",
                "a" to "first",
            ),
            startLine = 0,
            endLine = 1,
        )
        val encoded = SnapshotCodec.encode(OrgDocument("escaping.org", 1, listOf(headline)))

        assertTrue(
            encoded.contains(
                "\"title\": \"Quote \\\" backslash \\\\ newline\\n tab\\t control\\u0001\",",
            ),
            encoded,
        )
        assertTrue(encoded.indexOf("\"a\": \"first\"") < encoded.indexOf("\"z\": \"last\""), encoded)
    }
}
