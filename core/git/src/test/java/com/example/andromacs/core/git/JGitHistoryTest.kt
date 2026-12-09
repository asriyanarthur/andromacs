package com.example.andromacs.core.git

import java.nio.file.Files
import java.nio.file.Path
import java.util.Comparator
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * JVM tests for the JGit history layer with real repositories in temp dirs
 * (S-035 TC-1, T-192). The gitdir is intentionally outside the work tree, as
 * in production (ADR-0022).
 */
class JGitHistoryTest {

    private lateinit var root: Path
    private lateinit var gitDir: Path
    private lateinit var workTree: Path

    @BeforeTest
    fun setUp() {
        root = Files.createTempDirectory("andromacs-git-test")
        gitDir = root.resolve("git")
        workTree = root.resolve("mirror")
        Files.createDirectories(workTree)
    }

    @AfterTest
    fun tearDown() {
        deleteRecursively(root)
    }

    @Test
    fun `open creates repository and info exclude and is idempotent`() {
        JGitHistory.open(gitDir, workTree).close()

        assertTrue(Files.exists(gitDir.resolve("HEAD")), "HEAD must exist in a fresh repository")
        assertEquals(
            JGitHistory.EXCLUDE_CONTENT,
            Files.readString(gitDir.resolve("info/exclude")),
            "info/exclude must ignore everything except *.org",
        )

        // Re-opening an existing repository keeps working and rewrites exclude.
        JGitHistory.open(gitDir, workTree).use { history ->
            val result = assertIs<HistoryResult.Success>(history.history("notes.org"))
            assertTrue(result.commits.isEmpty())
        }
        assertEquals(JGitHistory.EXCLUDE_CONTENT, Files.readString(gitDir.resolve("info/exclude")))
    }

    @Test
    fun `commitAll stages org files at root and in nested directories`() {
        write("a.org", "* a\n")
        write("sub/b.org", "* b\n")
        write("deep/x/y/c.org", "* c\n")

        JGitHistory.open(gitDir, workTree).use { history ->
            val committed = assertIs<CommitResult.Committed>(history.commitAll("save: 3 files"))

            assertEquals(listOf("a.org", "deep/x/y/c.org", "sub/b.org"), committed.changed)
            assertEquals(40, committed.hash.length)
        }
    }

    @Test
    fun `commitAll never stages mirror metadata or non-org files`() {
        write("notes.org", "* notes\n")
        write("state.tsv", "notes.org\t1\n")
        write(".conflict-backups/foo.org", "* backup\n")
        write(".notes.org.tmp-123", "* temp\n")
        write("image.png", "png")

        JGitHistory.open(gitDir, workTree).use { history ->
            val committed = assertIs<CommitResult.Committed>(history.commitAll("sync"))
            assertEquals(listOf("notes.org"), committed.changed)

            // Touching only metadata produces no commit at all.
            write("state.tsv", "notes.org\t2\n")
            write(".conflict-backups/foo.org", "* backup v2\n")
            assertEquals(CommitResult.NothingToCommit, history.commitAll("sync"))
        }
    }

    @Test
    fun `commitAll without changes does not move HEAD`() {
        write("notes.org", "* v1\n")

        JGitHistory.open(gitDir, workTree).use { history ->
            val first = assertIs<CommitResult.Committed>(history.commitAll("save: notes.org"))
            assertEquals(CommitResult.NothingToCommit, history.commitAll("sync"))

            val commits = assertIs<HistoryResult.Success>(history.history("notes.org")).commits
            assertEquals(1, commits.size)
            assertEquals(first.hash, commits.single().hash)
            assertEquals("save: notes.org", commits.single().message)
        }
    }

    @Test
    fun `modified org file is committed with its path`() {
        write("notes.org", "* v1\n")

        JGitHistory.open(gitDir, workTree).use { history ->
            val first = assertIs<CommitResult.Committed>(history.commitAll("save: notes.org"))
            write("notes.org", "* v2\n")
            val second = assertIs<CommitResult.Committed>(history.commitAll("save: notes.org"))

            assertEquals(listOf("notes.org"), second.changed)
            assertTrue(second.hash != first.hash)

            val commits = assertIs<HistoryResult.Success>(history.history("notes.org")).commits
            assertEquals(listOf(second.hash, first.hash), commits.map { it.hash })
        }
    }

    @Test
    fun `deleted org file is recorded as a commit`() {
        write("a.org", "* a\n")
        write("b.org", "* b\n")

        JGitHistory.open(gitDir, workTree).use { history ->
            assertIs<CommitResult.Committed>(history.commitAll("sync"))
            Files.delete(workTree.resolve("a.org"))

            val removal = assertIs<CommitResult.Committed>(history.commitAll("sync"))
            assertEquals(listOf("a.org"), removal.changed)
            assertIs<ContentResult.Missing>(history.content("a.org", removal.hash))

            val historyA = assertIs<HistoryResult.Success>(history.history("a.org")).commits
            assertEquals(2, historyA.size)
        }
    }

    @Test
    fun `history is newest first, honours limit and filters by path`() {
        JGitHistory.open(gitDir, workTree).use { history ->
            write("a.org", "* a1\n")
            assertIs<CommitResult.Committed>(history.commitAll("a1"))
            write("b.org", "* b1\n")
            assertIs<CommitResult.Committed>(history.commitAll("b1"))
            write("a.org", "* a2\n")
            assertIs<CommitResult.Committed>(history.commitAll("a2"))
            write("a.org", "* a3\n")
            assertIs<CommitResult.Committed>(history.commitAll("a3"))

            val all = assertIs<HistoryResult.Success>(history.history("a.org", 10)).commits
            assertEquals(listOf("a3", "a2", "a1"), all.map { it.message })
            assertEquals(7, all.first().shortHash.length)
            assertTrue(all.first().hash.startsWith(all.first().shortHash))
            assertTrue(all.first().timeMillis > 0L)

            val limited = assertIs<HistoryResult.Success>(history.history("a.org", 1)).commits
            assertEquals(listOf("a3"), limited.map { it.message })

            val onlyB = assertIs<HistoryResult.Success>(history.history("b.org", 10)).commits
            assertEquals(listOf("b1"), onlyB.map { it.message })
        }
    }

    @Test
    fun `content returns the bytes of an older version`() {
        val v1 = "* v1\nold\n".toByteArray(Charsets.UTF_8)
        val v2 = "* v2\nnew\n".toByteArray(Charsets.UTF_8)

        JGitHistory.open(gitDir, workTree).use { history ->
            Files.write(workTree.resolve("notes.org"), v1)
            val first = assertIs<CommitResult.Committed>(history.commitAll("save: v1"))
            Files.write(workTree.resolve("notes.org"), v2)
            val second = assertIs<CommitResult.Committed>(history.commitAll("save: v2"))

            val old = assertIs<ContentResult.Success>(history.content("notes.org", first.hash))
            assertContentEquals(v1, old.bytes)

            val current = assertIs<ContentResult.Success>(history.content("notes.org", second.hash))
            assertContentEquals(v2, current.bytes)

            assertIs<ContentResult.Missing>(history.content("missing.org", second.hash))
        }
    }

    @Test
    fun `reset drops the history and baselines the current work tree`() {
        JGitHistory.open(gitDir, workTree).use { history ->
            write("notes.org", "* v1\n")
            assertIs<CommitResult.Committed>(history.commitAll("save: v1"))
            write("notes.org", "* v2\n")
            assertIs<CommitResult.Committed>(history.commitAll("save: v2"))
            assertEquals(2, assertIs<HistoryResult.Success>(history.history("notes.org")).commits.size)

            val baseline = assertIs<CommitResult.Committed>(history.reset())

            val commits = assertIs<HistoryResult.Success>(history.history("notes.org")).commits
            assertEquals(1, commits.size)
            assertEquals(baseline.hash, commits.single().hash)
            assertEquals("init: baseline", commits.single().message)

            val content = assertIs<ContentResult.Success>(history.content("notes.org", baseline.hash))
            assertContentEquals("* v2\n".toByteArray(Charsets.UTF_8), content.bytes)
            // The work tree is never modified by reset.
            assertEquals("* v2\n", Files.readString(workTree.resolve("notes.org")))
        }
    }

    @Test
    fun `corrupt HEAD is reported instead of thrown and reset recovers`() {
        JGitHistory.open(gitDir, workTree).use { history ->
            write("notes.org", "* v1\n")
            assertIs<CommitResult.Committed>(history.commitAll("save: v1"))
        }
        Files.writeString(gitDir.resolve("HEAD"), "garbage\n")

        val broken = JGitHistory.open(gitDir, workTree)
        broken.use {
            assertIs<CommitResult.Corrupt>(broken.commitAll("sync"))
            assertIs<HistoryResult.Corrupt>(broken.history("notes.org", 10))

            val baseline = assertIs<CommitResult.Committed>(broken.reset())
            val commits = assertIs<HistoryResult.Success>(broken.history("notes.org", 10)).commits
            assertEquals(1, commits.size)
            assertEquals("init: baseline", commits.single().message)
            assertIs<ContentResult.Success>(broken.content("notes.org", baseline.hash))
        }
    }

    @Test
    fun `missing object database is reported as corrupt and reset recovers`() {
        JGitHistory.open(gitDir, workTree).use { history ->
            write("notes.org", "* v1\n")
            assertIs<CommitResult.Committed>(history.commitAll("save: v1"))
        }
        deleteRecursively(gitDir.resolve("objects"))

        val broken = JGitHistory.open(gitDir, workTree)
        broken.use {
            assertIs<CommitResult.Corrupt>(broken.commitAll("sync"))
            assertIs<HistoryResult.Corrupt>(broken.history("notes.org", 10))
            assertIs<ContentResult.Corrupt>(broken.content("notes.org", "HEAD"))

            assertIs<CommitResult.Committed>(broken.reset())
            assertEquals(1, assertIs<HistoryResult.Success>(broken.history("notes.org", 10)).commits.size)
        }
    }

    @Test
    fun `repository survives close and reopen with its history`() {
        write("notes.org", "* v1\n")
        JGitHistory.open(gitDir, workTree).use { history ->
            assertIs<CommitResult.Committed>(history.commitAll("save: v1"))
        }

        write("notes.org", "* v2\n")
        JGitHistory.open(gitDir, workTree).use { history ->
            val second = assertIs<CommitResult.Committed>(history.commitAll("save: v2"))
            assertEquals(listOf("notes.org"), second.changed)
            assertEquals(2, assertIs<HistoryResult.Success>(history.history("notes.org", 10)).commits.size)
        }
    }

    @Test
    fun `commitAll recovers an orphaned index lock left by a dead process`() {
        write("a.org", "* a\n")

        JGitHistory.open(gitDir, workTree).use { history ->
            assertIs<CommitResult.Committed>(history.commitAll("init: baseline"))

            // T-345: a process death mid-commit (force-stop / low-memory kill)
            // leaves the DirCache lock on disk; every later add used to fail
            // with JGitInternalException forever (Maestro flow 95).
            Files.createFile(gitDir.resolve("index.lock"))
            write("a.org", "* a edited\n")

            val second = assertIs<CommitResult.Committed>(history.commitAll("sync"))
            assertEquals(listOf("a.org"), second.changed)
            assertTrue(!Files.exists(gitDir.resolve("index.lock")), "stale lock must be removed")
            assertEquals(2, assertIs<HistoryResult.Success>(history.history("a.org", 10)).commits.size)
        }
    }

    @Test
    fun `commitAll recovers an orphaned ref lock left by a dead process`() {
        write("a.org", "* a\n")

        JGitHistory.open(gitDir, workTree).use { history ->
            assertIs<CommitResult.Committed>(history.commitAll("init: baseline"))

            // T-346 (m-7): a process death between `add` and the end of
            // `commit()` leaves the branch ref lock on disk; every later
            // commit then fails with a ref lock error forever.
            val refLock = gitDir.resolve("refs/heads/master.lock")
            Files.createFile(refLock)
            write("a.org", "* a edited\n")

            val second = assertIs<CommitResult.Committed>(history.commitAll("sync"))
            assertEquals(listOf("a.org"), second.changed)
            assertTrue(!Files.exists(refLock), "stale ref lock must be removed")
            assertEquals(2, assertIs<HistoryResult.Success>(history.history("a.org", 10)).commits.size)
        }
    }

    @Test
    fun `open recovers lock files a dead process left in the gitdir`() {
        write("notes.org", "* v1\n")
        JGitHistory.open(gitDir, workTree).use { history ->
            assertIs<CommitResult.Committed>(history.commitAll("save: v1"))
        }

        // T-346: death during the next open — the baseline config is saved
        // under `config.lock` on every open; `HEAD.lock` and a ref lock come
        // from `create()` / `commit()`.
        val locks = listOf("config.lock", "HEAD.lock", "refs/heads/master.lock")
        locks.forEach { Files.createFile(gitDir.resolve(it)) }

        JGitHistory.open(gitDir, workTree).use { history ->
            assertEquals(1, assertIs<HistoryResult.Success>(history.history("notes.org", 10)).commits.size)
            write("notes.org", "* v2\n")
            assertIs<CommitResult.Committed>(history.commitAll("save: v2"))
        }
        locks.forEach { assertTrue(!Files.exists(gitDir.resolve(it)), "$it must be removed") }
    }

    @Test
    fun `open recovers a HEAD lock left by a death during repository creation`() {
        // T-346: the process died inside `create()`, after the HEAD lock was
        // taken but before HEAD itself was written.
        Files.createDirectories(gitDir)
        Files.createFile(gitDir.resolve("HEAD.lock"))

        JGitHistory.open(gitDir, workTree).use { history ->
            assertTrue(Files.exists(gitDir.resolve("HEAD")), "HEAD must exist after open")
            write("notes.org", "* v1\n")
            assertIs<CommitResult.Committed>(history.commitAll("save: v1"))
        }
    }

    // --- helpers -----------------------------------------------------------

    private fun write(relativePath: String, text: String) {
        val target = workTree.resolve(relativePath)
        target.parent?.let { Files.createDirectories(it) }
        Files.writeString(target, text)
    }

    private fun deleteRecursively(path: Path) {
        if (!Files.exists(path)) return
        Files.walk(path).use { stream ->
            stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
        }
    }
}
