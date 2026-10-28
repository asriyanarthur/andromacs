package com.example.andromacs.core.parser

import java.nio.file.Files
import kotlin.test.Test

/**
 * Golden outline snapshots for the meaningful fixtures (S-004 AC-1, T-023).
 *
 * Each fixture is parsed twice: the normalized JSON outline is compared with
 * `src/test/resources/snapshots/<name>.snap`. Snapshots are **deliberately**
 * updated (see [SnapshotFiles]) and committed together with parser/fixture
 * changes. `large.org` is covered by [LargeFixtureTest] invariants instead of a
 * huge snapshot.
 */
class GoldenSnapshotTest {

    private val snapshots = listOf(
        "simple.org",
        "todo.org",
        "properties.org",
        "nested.org",
        "planning.org",
        "unicode.org",
        "links-and-blocks.org",
    )

    @Test
    fun `fixtures match their golden snapshots`() {
        for (fixture in snapshots) {
            val doc = OrgParser.parse(
                lines = Files.readAllLines(FixturePaths.org(fixture)),
                path = fixture,
            )
            SnapshotFiles.assertMatches(
                name = fixture.removeSuffix(".org"),
                actual = SnapshotCodec.encode(doc),
            )
        }
    }
}
