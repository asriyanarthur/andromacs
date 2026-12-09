package com.example.andromacs.feature.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.andromacs.R
import com.example.andromacs.core.io.FileListFilter
import com.example.andromacs.core.io.FolderAccessProblem
import com.example.andromacs.core.io.OrgFileSorting
import com.example.andromacs.core.io.OrgFileSummary
import com.example.andromacs.core.io.ScanProgress
import com.example.andromacs.feature.buffer.BufferEntry
import com.example.andromacs.feature.buffer.BufferListFilter
import com.example.andromacs.feature.buffer.BufferListModel
import com.example.andromacs.ui.theme.AppMono

/**
 * Contents of the file drawer (S-020 FR-A3/FR-A7/FR-A8, T-114; S-022 FR-C2).
 *
 * The list comes from the activity-scoped [FolderSetupViewModel] — the same
 * source as the files screen (FR-A7), so no second scan is started here.
 * The filter is the pure [FileListFilter] from T-112 (FR-A9); rows are sorted
 * exactly like the files screen ([OrgFileSorting]) and keyed by
 * [OrgFileSummary.relativePath].
 *
 * S-041 FR-B2 ред. M54 dogfood (T-242): the single filter field sits ABOVE both
 * sections (under the header) and filters the buffers too ([BufferListFilter],
 * the same name-or-path predicate); a buffer section with no matches is hidden.
 * The files section behaviour (filter/reset/empty) is unchanged (S-020).
 *
 * The current file (if any) is highlighted via [NavigationDrawerItem]'s
 * `selected` state.
 *
 * The navigation section has the item «Папка» ([onFolderScreen]): the agenda
 * is the home screen of the app (S-022), so the full files screen (folder,
 * sync status, quick note) is reachable from the drawer.
 */
@Composable
fun FileDrawerContent(
    state: FolderSetupState,
    currentPath: String?,
    onFileClick: (String) -> Unit,
    onRefresh: () -> Unit,
    onChooseFolder: () -> Unit,
    onFolderScreen: () -> Unit,
    onSearch: () -> Unit,
    onAgenda: () -> Unit,
    onSettings: () -> Unit,
    /**
     * Session buffers in MRU order (S-041 FR-B2, T-238): the «Буферы» section
     * ABOVE the folder files. Empty list — the section is hidden (the drawer
     * keeps its pre-M54 look). The files section below is unchanged (S-020).
     */
    buffers: List<BufferEntry> = emptyList(),
    /** Paths with unsaved editor changes — the `*` marker (FR-B6). */
    dirtyPaths: Set<String> = emptySet(),
    /** Tap on a buffer row: switch to it (FR-B3); current — close the panel. */
    onBufferClick: (String) -> Unit = {},
    /** ✕ on a buffer row: kill (FR-B4); dirty — the caller shows the dialog. */
    onBufferKill: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // S-041 FR-B2 ред. M54 dogfood (T-242): the filter is hoisted to the drawer
    // level and filters BOTH sections — the query is rememberSaveable here (one
    // field above the buffers and the files), the buffers use the same pure
    // name-or-path predicate as the files (BufferListFilter/FileListFilter).
    var query by rememberSaveable { mutableStateOf("") }
    val filteredBuffers = remember(buffers, query) { BufferListFilter.filter(buffers, query) }
    // The field shows whenever there is something to filter: a non-empty buffer
    // section OR the loaded folder files (the pre-M54 files-section rule, S-020
    // FR-A9 — empty folder/NoFolder/Error keep their look). It stays visible
    // even when the query hides every buffer, so the user can clear it.
    val showFilter = buffers.isNotEmpty() ||
        (state is FolderSetupState.Loaded && state.files.isNotEmpty())
    Column(modifier = modifier.fillMaxSize()) {
        DrawerHeader(state = state)
        if (showFilter) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("drawer-filter"),
                placeholder = { Text(stringResource(R.string.drawer_filter_hint)) },
                singleLine = true,
            )
        }
        if (filteredBuffers.isNotEmpty()) {
            DrawerBuffers(
                buffers = filteredBuffers,
                dirtyPaths = dirtyPaths,
                currentPath = currentPath,
                onBufferClick = onBufferClick,
                onBufferKill = onBufferKill,
            )
            HorizontalDivider()
        }
        when (state) {
            is FolderSetupState.Loading -> DrawerLoading(state.progress)
            is FolderSetupState.NoFolder -> DrawerNoFolder(
                accessFailed = state.accessFailed,
                onChooseFolder = onChooseFolder,
            )

            is FolderSetupState.Error -> DrawerProblem(
                title = stringResource(R.string.folder_scan_error_title),
                explanation = state.message
                    ?: stringResource(R.string.folder_scan_error_explanation),
                onRefresh = onRefresh,
                onChooseFolder = onChooseFolder,
            )

            is FolderSetupState.FolderUnavailable -> DrawerProblem(
                title = stringResource(R.string.folder_unavailable_title),
                explanation = stringResource(
                    when (state.problem) {
                        FolderAccessProblem.PERMISSION_DENIED ->
                            R.string.folder_unavailable_permission_denied

                        FolderAccessProblem.FOLDER_MISSING -> R.string.folder_unavailable_missing
                        FolderAccessProblem.PROVIDER_ERROR ->
                            R.string.folder_unavailable_provider_error
                    },
                ),
                onRefresh = onRefresh,
                onChooseFolder = onChooseFolder,
            )

            is FolderSetupState.Loaded -> DrawerFiles(
                files = state.files,
                currentPath = currentPath,
                onFileClick = onFileClick,
                query = query,
                onResetFilter = { query = "" },
            )
        }
        HorizontalDivider()
        DrawerNavigation(
            onRefresh = onRefresh,
            onFolderScreen = onFolderScreen,
            onSearch = onSearch,
            onAgenda = onAgenda,
            onSettings = onSettings,
        )
    }
}

@Composable
private fun DrawerHeader(state: FolderSetupState) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(
            text = stringResource(R.string.files_title),
            style = MaterialTheme.typography.titleLarge,
        )
        if (state is FolderSetupState.Loaded) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = state.folderUri,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.files_count, state.files.size),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag("drawer-files-count"),
            )
        }
    }
}

@Composable
private fun DrawerLoading(progress: ScanProgress?) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Spacer(Modifier.height(12.dp))
            Text(
                text = if (progress == null) {
                    stringResource(R.string.folder_loading)
                } else {
                    stringResource(
                        R.string.folder_scanning_progress,
                        progress.directoriesVisited,
                        progress.filesFound,
                    )
                },
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun DrawerNoFolder(
    accessFailed: Boolean,
    onChooseFolder: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(
            text = stringResource(R.string.folder_picker_title),
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.folder_picker_explanation),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (accessFailed) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.folder_access_failed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = onChooseFolder,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("drawer-choose-folder"),
        ) {
            Text(stringResource(R.string.folder_picker_choose))
        }
    }
}

@Composable
private fun DrawerProblem(
    title: String,
    explanation: String,
    onRefresh: () -> Unit,
    onChooseFolder: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(text = title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            text = explanation,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = onRefresh,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("drawer-retry"),
        ) {
            Text(stringResource(R.string.folder_unavailable_retry))
        }
        Spacer(Modifier.height(8.dp))
        TextButton(
            onClick = onChooseFolder,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("drawer-choose-folder"),
        ) {
            Text(stringResource(R.string.files_choose_another))
        }
    }
}

/**
 * The «Буферы» section (S-041 FR-B2, T-238): MRU rows above the folder files.
 * Markers at the row start: `*` — unsaved editor changes (error colour),
 * `.` — the current buffer (also highlighted via `selected`, the S-020
 * pattern); ✕ kills the buffer (the dirty dialog belongs to the caller).
 * `*Occur*` is a special monospace row (T-239 fills the slot; until then the
 * registry never lists it). The list is height-capped and scrolls so twenty
 * buffers cannot push the files section off the screen.
 */
@Composable
private fun DrawerBuffers(
    buffers: List<BufferEntry>,
    dirtyPaths: Set<String>,
    currentPath: String?,
    onBufferClick: (String) -> Unit,
    onBufferKill: (String) -> Unit,
) {
    val closeLabel = stringResource(R.string.drawer_buffer_close)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("drawer-buffers"),
    ) {
        Text(
            text = stringResource(R.string.drawer_buffers_title),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        // T-358: an inner scrollable here breaks the files list fling (nested
        // scroll, pre-existing defect exposed by fixture growth): only cap and
        // scroll when the buffers actually overflow the cap.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 280.dp)
                .then(
                    if (buffers.size > 4) Modifier.verticalScroll(rememberScrollState())
                    else Modifier,
                ),
        ) {
            buffers.forEach { entry ->
                val isOccur = entry.path == BufferListModel.OCCUR_PATH
                // S-045 FR-C2.2 (T-258): *Clocktable* — такой же специальный
                // слот (моноширинное имя, без вторичной строки пути).
                val isSpecial = BufferListModel.isSpecial(entry.path)
                // S-041 FR-O9 ред. M54 dogfood (T-242): on the Occur screen the
                // caller passes currentPath = OCCUR_PATH, so the special row is
                // highlighted as the current buffer just like a file row.
                val isCurrent = entry.path == currentPath
                val isDirty = entry.path in dirtyPaths
                val displayName = entry.path.substringAfterLast('/')
                NavigationDrawerItem(
                    label = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = buildString {
                                    append(if (isDirty) '*' else ' ')
                                    append(if (isCurrent) '.' else ' ')
                                },
                                fontFamily = AppMono,
                                color = if (isDirty) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = if (isSpecial) entry.path else displayName,
                                    fontFamily = if (isSpecial) AppMono else null,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (!isSpecial && entry.path != displayName) {
                                    Text(
                                        text = entry.path,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    },
                    selected = isCurrent,
                    onClick = { onBufferClick(entry.path) },
                    badge = {
                        IconButton(
                            onClick = { onBufferKill(entry.path) },
                            modifier = Modifier
                                .testTag("drawer-buffer-kill:${entry.path}")
                                .semantics { contentDescription = closeLabel },
                        ) {
                            Text("✕", fontFamily = FontFamily.Default)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .testTag(
                            if (isOccur) "drawer-buffer-occur" else "drawer-buffer:${entry.path}",
                        ),
                )
            }
        }
    }
}

@Composable
private fun ColumnScope.DrawerFiles(
    files: List<OrgFileSummary>,
    currentPath: String?,
    onFileClick: (String) -> Unit,
    /** Hoisted drawer-level query (S-041 FR-B2 ред., T-242); the field is above. */
    query: String,
    onResetFilter: () -> Unit,
) {
    val sorted = remember(files) { OrgFileSorting.sorted(files) }
    val filtered = remember(sorted, query) { FileListFilter.filter(sorted, query) }

    Column(modifier = Modifier.weight(1f)) {
        if (files.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(R.string.files_empty_title),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.files_empty_explanation),
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            return@Column
        }

        if (filtered.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.drawer_filter_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("drawer-empty"),
                )
                TextButton(
                    onClick = onResetFilter,
                    modifier = Modifier.testTag("drawer-filter-reset"),
                ) {
                    Text(stringResource(R.string.drawer_filter_reset))
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                items(items = filtered, key = { file -> file.relativePath }) { file ->
                    NavigationDrawerItem(
                        label = {
                            Column {
                                Text(
                                    text = file.displayName,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (file.relativePath != file.displayName) {
                                    Text(
                                        text = file.relativePath,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        },
                        selected = file.relativePath == currentPath,
                        onClick = { onFileClick(file.relativePath) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp)
                            .testTag("drawer-file:${file.relativePath}"),
                    )
                }
            }
        }
    }
}

@Composable
private fun DrawerNavigation(
    onRefresh: () -> Unit,
    onFolderScreen: () -> Unit,
    onSearch: () -> Unit,
    onAgenda: () -> Unit,
    onSettings: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        NavigationDrawerItem(
            label = { Text(stringResource(R.string.drawer_folder)) },
            selected = false,
            onClick = onFolderScreen,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .testTag("drawer-folder"),
        )
        NavigationDrawerItem(
            label = { Text(stringResource(R.string.drawer_update)) },
            selected = false,
            onClick = onRefresh,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .testTag("drawer-refresh"),
        )
        NavigationDrawerItem(
            label = { Text(stringResource(R.string.files_search)) },
            selected = false,
            onClick = onSearch,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .testTag("drawer-search"),
        )
        NavigationDrawerItem(
            label = { Text(stringResource(R.string.files_agenda)) },
            selected = false,
            onClick = onAgenda,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .testTag("drawer-agenda"),
        )
        NavigationDrawerItem(
            label = { Text(stringResource(R.string.files_settings)) },
            selected = false,
            onClick = onSettings,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .testTag("drawer-settings"),
        )
    }
}
