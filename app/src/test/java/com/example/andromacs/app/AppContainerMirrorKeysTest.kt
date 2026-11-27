package com.example.andromacs.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * GC key space of the folding store is the STORE KEY space (root-relative
 * "notes.org", S-003 layout `mirror/<rootIdDir>/<key>` with a HASHED dir name
 * like `home-9f3a…`). The mirror walk must strip the FIRST path segment (the
 * root dir) — never the file's own name — otherwise every GC write deletes
 * the whole snapshot (T-264 review finding #6: the old walk returned
 * "home-9f3a…/notes.org", which never matched the "notes.org" store keys, so
 * filterKeys dropped everything → file deleted).
 */
class AppContainerMirrorKeysTest {

    @Test
    fun `hashed root dir names are stripped to root-relative keys`() {
        val mirror = File.createTempFile("mirror", "base").apply { delete(); mkdir() }
        val rootDir = File(mirror, "home-9f3c21a8b4d20e7f")
        rootDir.mkdirs()
        File(rootDir, "home.org").writeText("headlines")
        File(rootDir, "work.org").writeText("headlines")

        assertEquals(setOf("home.org", "work.org"), mirrorLiveKeys(mirror))
    }

    @Test
    fun `nested files keep their sub path after the root segment`() {
        val mirror = File.createTempFile("mirror", "base").apply { delete(); mkdir() }
        val rootDir = File(mirror, "notes-aabbccdd")
        rootDir.mkdirs()
        val projects = File(rootDir, "projects")
        projects.mkdirs()
        File(projects, "deep.org").writeText("x")

        assertEquals(setOf("projects/deep.org"), mirrorLiveKeys(mirror))
    }

    @Test
    fun `files directly in the mirror base are not keys and a missing base is empty`() {
        val mirror = File.createTempFile("mirror", "base").apply { delete(); mkdir() }
        File(mirror, "stray.org").writeText("x")
        assertTrue(mirrorLiveKeys(mirror).isEmpty())

        assertTrue(mirrorLiveKeys(File(mirror, "does-not-exist")).isEmpty())
    }
}
