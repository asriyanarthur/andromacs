package com.example.andromacs.core.mirror

import android.content.Context
import com.example.andromacs.core.io.mirror.MirrorStore
import java.io.File

/**
 * Android wiring for the pure [MirrorStore] (S-003, ADR-0009).
 *
 * The store itself lives in `:core:io` and is unit-tested on the JVM; this
 * object only supplies the private `filesDir/mirror` base directory.
 */
object AndroidMirrorStore {

    const val MIRROR_DIR_NAME = "mirror"

    fun create(context: Context): MirrorStore = MirrorStore(
        File(context.applicationContext.filesDir, MIRROR_DIR_NAME),
    )
}
