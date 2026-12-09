package com.example.andromacs.core.git

import org.eclipse.jgit.api.Git
import org.eclipse.jgit.errors.CorruptObjectException
import org.eclipse.jgit.errors.IncorrectObjectTypeException
import org.eclipse.jgit.errors.InvalidObjectIdException
import org.eclipse.jgit.errors.MissingObjectException
import org.eclipse.jgit.errors.RepositoryNotFoundException
import org.eclipse.jgit.lib.Constants
import org.eclipse.jgit.lib.FileMode
import org.eclipse.jgit.lib.PersonIdent
import org.eclipse.jgit.lib.Repository
import org.eclipse.jgit.storage.file.FileRepositoryBuilder
import org.eclipse.jgit.revwalk.RevCommit
import org.eclipse.jgit.revwalk.RevWalk
import org.eclipse.jgit.treewalk.TreeWalk
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.Comparator

/**
 * JGit-backed [GitHistory] (S-035 FR-A, ADR-0022).
 *
 * Layout: the gitdir lives **outside** the work tree
 * (`filesDir/git/<rootDir>` vs `filesDir/mirror/<rootDir>`) so the mirror can be
 * rebuilt and orphan-cleaned without touching history. Only `*.org` files are
 * tracked — `state.tsv`, `.conflict-backups/`, `*.tmp-*` and any other content
 * are excluded through `<gitDir>/info/exclude` (three lines: ignore all, keep
 * directories, keep the org suffix — see [EXCLUDE_CONTENT]).
 *
 * All methods are synchronous and never throw for working failures; the caller
 * (T-193) serialises calls under its own `gitMutex`. That serialisation is
 * also what makes stale-lock recovery safe ([recoverStaleLocks]): no operation
 * of this class is in flight when another one starts.
 */
class JGitHistory private constructor(
    private val gitDir: Path,
    private val workTree: Path,
    repo: Repository?,
    corruption: String?,
) : GitHistory {

    private var repo: Repository? = repo
    private var corruption: String? = corruption

    override fun commitAll(message: String): CommitResult {
        return try {
            val current = healthyOrCorrupt() ?: return CommitResult.Corrupt(corruptionMessage())
            recoverStaleLocks(gitDir)
            val git = Git.wrap(current)
            git.add().addFilepattern(".").call()
            git.add().addFilepattern(".").setUpdate(true).call()
            pruneIndex(current)
            val changed = stagedPaths(git)
            if (changed.isEmpty()) return CommitResult.NothingToCommit
            val commit = git.commit()
                .setMessage(message)
                .setAllowEmpty(false)
                .setAuthor(identity())
                .setCommitter(identity())
                .call()
            CommitResult.Committed(commit.name, changed)
        } catch (e: Exception) {
            failure(e, { CommitResult.Corrupt(it) }, { CommitResult.Failed(it) })
        }
    }

    override fun history(relativePath: String, limit: Int): HistoryResult {
        return try {
            val current = healthyOrCorrupt() ?: return HistoryResult.Corrupt(corruptionMessage())
            // Unborn branch (no commits yet): LogCommand would throw NoHeadException.
            if (current.resolve(Constants.HEAD) == null) return HistoryResult.Success(emptyList())
            val maxCount = if (limit <= 0) Int.MAX_VALUE else limit
            val commits = Git.wrap(current).log()
                .addPath(relativePath)
                .setMaxCount(maxCount)
                .call()
            HistoryResult.Success(commits.map { it.toCommitInfo() })
        } catch (e: Exception) {
            failure(e, { HistoryResult.Corrupt(it) }, { HistoryResult.Failed(it) })
        }
    }

    override fun content(relativePath: String, commitHash: String): ContentResult {
        return try {
            val current = healthyOrCorrupt() ?: return ContentResult.Corrupt(corruptionMessage())
            val objectId = current.resolve(commitHash)
                ?: return ContentResult.Failed("unknown commit: $commitHash")
            RevWalk(current).use { walk ->
                val commit = walk.parseCommit(objectId)
                val treeWalk = TreeWalk.forPath(current, relativePath, commit.tree)
                    ?: return ContentResult.Missing
                treeWalk.use { pathWalk ->
                    if (pathWalk.getFileMode(0) == FileMode.TREE) return ContentResult.Missing
                    ContentResult.Success(current.open(pathWalk.getObjectId(0)).bytes)
                }
            }
        } catch (e: Exception) {
            failure(e, { ContentResult.Corrupt(it) }, { ContentResult.Failed(it) })
        }
    }

    override fun reset(): CommitResult {
        return try {
            repo?.close()
            repo = null
            corruption = null
            deleteRecursively(gitDir)
            val fresh = openRepository(gitDir, workTree)
            configure(fresh, gitDir)
            repo = fresh
            commitAll(BASELINE_MESSAGE)
        } catch (e: Exception) {
            failure(e, { CommitResult.Corrupt(it) }, { CommitResult.Failed(it) })
        }
    }

    override fun close() {
        repo?.close()
        repo = null
    }

    // --- internals ---------------------------------------------------------

    /**
     * Paths that the pending commit would touch (adds, edits, deletions).
     *
     * `DiffCommand(cached = true)` cannot be used: it throws `NoHeadException`
     * on an unborn branch (the very first commit), and JGit's
     * `DirCacheIterator` is package-private. `status()` is the public API that
     * covers both cases; everything relevant is already staged at this point.
     */
    private fun stagedPaths(git: Git): List<String> {
        val status = git.status().call()
        return (status.added + status.changed + status.removed).sorted()
    }

    /**
     * Drops index entries that must never be versioned.
     *
     * `info/exclude` alone is not enough: the `*`, directory-negation and
     * `*.org` lines re-include directories (so git descends into subdirs),
     * which also re-includes `.conflict-backups/foo.org`. Metadata is therefore
     * filtered out of the index explicitly (AC-5, TC-1). Deletions need no
     * special case: an absent index entry is exactly how a deletion is staged.
     */
    private fun pruneIndex(repository: Repository) {
        val cache = repository.lockDirCache()
        try {
            val entries = (0 until cache.entryCount).map { cache.getEntry(it) }
            if (entries.all { isVersioned(it.pathString) }) return
            val builder = cache.builder()
            entries.filter { isVersioned(it.pathString) }.forEach { builder.add(it) }
            builder.commit()
        } finally {
            cache.unlock()
        }
    }

    private fun isVersioned(path: String): Boolean {
        if (!path.endsWith(ORG_SUFFIX)) return false
        val segments = path.split('/')
        if (segments.any { segment -> segment.startsWith(METADATA_DIR_PREFIX) }) return false
        if (segments.any { segment -> segment.contains(TEMP_MARKER) }) return false
        return true
    }

    private fun RevCommit.toCommitInfo(): CommitInfo =
        CommitInfo(
            hash = name,
            shortHash = name.take(SHORT_HASH_LENGTH),
            timeMillis = commitTime.toLong() * 1_000L,
            message = shortMessage.orEmpty(),
        )

    private fun identity(): PersonIdent = PersonIdent(IDENTITY_NAME, IDENTITY_EMAIL)

    /**
     * Returns the open repository only if it still looks healthy. Any detected
     * damage marks the instance corrupt (sticky until `reset()`), so every
     * subsequent call reports `Corrupt` instead of throwing.
     */
    private fun healthyOrCorrupt(): Repository? {
        val current = repo ?: return null
        if (corruption != null) return null
        return try {
            verify(current)
            current
        } catch (e: Exception) {
            markCorrupt(describe(e))
            null
        }
    }

    private fun markCorrupt(message: String) {
        corruption = message
        repo?.close()
        repo = null
    }

    private fun corruptionMessage(): String = corruption ?: "repository is not open"

    private fun <T> failure(
        e: Exception,
        corrupt: (String) -> T,
        failed: (String) -> T,
    ): T {
        val message = describe(e)
        return if (isCorruption(e)) {
            markCorrupt(message)
            corrupt(message)
        } else {
            failed(message)
        }
    }

    private fun isCorruption(e: Throwable): Boolean = when (e) {
        is CorruptRepositoryException,
        is MissingObjectException,
        is CorruptObjectException,
        is IncorrectObjectTypeException,
        is RepositoryNotFoundException,
        is InvalidObjectIdException,
        -> true

        else -> e.cause?.let { isCorruption(it) } ?: false
    }

    companion object {
        private const val IDENTITY_NAME = "Andromacs"
        private const val IDENTITY_EMAIL = "andromacs@localhost"
        private const val BASELINE_MESSAGE = "init: baseline"
        private const val SHORT_HASH_LENGTH = 7
        private const val ORG_SUFFIX = ".org"
        private const val METADATA_DIR_PREFIX = ".conflict-backups"
        private const val TEMP_MARKER = ".tmp-"

        /** Exactly three lines: ignore everything, keep directories, keep `*.org`. */
        internal const val EXCLUDE_CONTENT = "*\n!*/\n!*.org\n"

        /** JGit names every lock file `<locked file>.lock` (`LockFile`). */
        private const val LOCK_SUFFIX = ".lock"
        private const val REFS_DIR_NAME = "refs"

        /**
         * Removes the lock files a dead process leaves behind (T-345, T-346).
         *
         * A process death mid-operation (force-stop, low-memory kill) leaves a
         * JGit lock file on disk, and every later operation that needs the
         * same lock fails — the symptom is a "frozen" history:
         * - `index.lock` — death during `add` (`Repository.lockDirCache()`);
         *   Maestro flow 95 lost its post-edit "sync" commit;
         * - `refs/…​/name.lock` — death during `commit` (`RefUpdate.lock()`):
         *   the lock sits next to the branch ref, at any depth under `refs/`;
         * - `HEAD.lock`, `config.lock` — death during repository creation or
         *   open (the baseline config is saved on every open).
         *
         * All git work on one gitdir is serialised by the caller (class docs)
         * and no other process touches the app's private directory, so at the
         * start of an operation no live lock can exist: every `*.lock` file in
         * the gitdir and under `refs/` is stale by definition and is removed.
         * Interrupted loose objects (the `tmp_obj_` files under `objects/`)
         * are not locks and are left alone.
         */
        private fun recoverStaleLocks(gitDir: Path) {
            if (!Files.isDirectory(gitDir)) return
            Files.list(gitDir).use { entries ->
                entries.filter(::isLockFile).forEach { Files.deleteIfExists(it) }
            }
            val refs = gitDir.resolve(REFS_DIR_NAME)
            if (!Files.isDirectory(refs)) return
            Files.walk(refs).use { entries ->
                entries.filter(::isLockFile).forEach { Files.deleteIfExists(it) }
            }
        }

        private fun isLockFile(path: Path): Boolean =
            Files.isRegularFile(path) && path.fileName.toString().endsWith(LOCK_SUFFIX)

        /**
         * Opens (creates when missing) the repository at [gitDir] with
         * [workTree] as the work tree. Never throws: an unreadable/damaged
         * repository yields a [GitHistory] whose calls return `Corrupt`.
         */
        fun open(gitDir: Path, workTree: Path): GitHistory {
            val normalizedGitDir = gitDir.toAbsolutePath().normalize()
            val normalizedWorkTree = workTree.toAbsolutePath().normalize()
            var repository: Repository? = null
            return try {
                // A lock left by a dead process must not fail this open (the
                // instance would be born "corrupt" until a reset).
                recoverStaleLocks(normalizedGitDir)
                repository = openRepository(normalizedGitDir, normalizedWorkTree)
                configure(repository, normalizedGitDir)
                JGitHistory(normalizedGitDir, normalizedWorkTree, repository, null)
            } catch (e: Exception) {
                try {
                    repository?.close()
                } catch (_: Exception) {
                    // Closing a half-broken repository must not mask the reason.
                }
                JGitHistory(normalizedGitDir, normalizedWorkTree, null, describe(e))
            }
        }

        private fun openRepository(gitDir: Path, workTree: Path): Repository {
            Files.createDirectories(workTree)
            val looksLikeRepository =
                Files.exists(gitDir.resolve(Constants.HEAD)) || Files.exists(gitDir.resolve("objects"))
            val repository = FileRepositoryBuilder()
                .setGitDir(gitDir.toFile())
                .setWorkTree(workTree.toFile())
                .setMustExist(false)
                .build()
            if (!looksLikeRepository) repository.create()
            return repository
        }

        private fun configure(repository: Repository, gitDir: Path) {
            val config = repository.config
            config.setString("user", null, "name", IDENTITY_NAME)
            config.setString("user", null, "email", IDENTITY_EMAIL)
            config.save()

            val infoDir = gitDir.resolve("info")
            Files.createDirectories(infoDir)
            Files.write(
                infoDir.resolve("exclude"),
                EXCLUDE_CONTENT.toByteArray(Charsets.UTF_8),
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING,
                StandardOpenOption.WRITE,
            )

            verify(repository)
        }

        private fun verify(repository: Repository) {
            if (repository.exactRef(Constants.HEAD) == null) {
                throw CorruptRepositoryException("HEAD is missing in ${repository.directory}")
            }
            val head = repository.resolve(Constants.HEAD) ?: return // unborn branch
            if (!repository.objectDatabase.has(head)) {
                throw CorruptRepositoryException("HEAD object is missing: $head")
            }
        }

        private fun describe(e: Throwable): String {
            val name = e.javaClass.simpleName
            val message = e.message
            return if (message.isNullOrBlank()) name else "$name: $message"
        }

        private fun deleteRecursively(path: Path) {
            if (!Files.exists(path)) return
            Files.walk(path).use { stream ->
                stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
            }
        }
    }
}

/** Internal marker: the repository on disk is unusable and needs `reset()`. */
private class CorruptRepositoryException(message: String) : Exception(message)
