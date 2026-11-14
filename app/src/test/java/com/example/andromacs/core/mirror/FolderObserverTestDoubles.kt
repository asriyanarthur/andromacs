package com.example.andromacs.core.mirror

import android.database.ContentObserver
import android.net.Uri
import com.example.andromacs.core.io.FolderAccess
import com.example.andromacs.core.io.FolderAccessCheck
import com.example.andromacs.core.io.FolderAccessProblem

/** Records registrations instead of talking to a SAF provider (T-148). */
class RecordingRegistrar : ContentObserverRegistrar {

    val registered = mutableListOf<Pair<Uri, ContentObserver>>()

    val unregistered = mutableListOf<ContentObserver>()

    var registerError: RuntimeException? = null

    var unregisterError: RuntimeException? = null

    override fun register(uri: Uri, observer: ContentObserver) {
        registerError?.let { throw it }
        registered += uri to observer
    }

    override fun unregister(observer: ContentObserver) {
        unregisterError?.let { throw it }
        unregistered += observer
    }

    /** The observer of the last successful registration. */
    fun lastObserver(): ContentObserver = registered.last().second
}

/** Access stub of the observer tests: the test decides the answer. */
class MutableFolderAccess(
    var check: FolderAccessCheck = FolderAccessCheck.Accessible,
) : FolderAccess {

    override suspend fun treeDocumentId(uri: String): String? = null

    override suspend fun persistPermission(uri: String): Boolean = false

    override suspend fun checkAccess(uri: String): FolderAccessCheck = check
}

fun deniedAccess(): FolderAccessCheck =
    FolderAccessCheck.Inaccessible(FolderAccessProblem.PERMISSION_DENIED)
