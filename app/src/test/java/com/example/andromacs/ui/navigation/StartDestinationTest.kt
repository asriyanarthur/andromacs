package com.example.andromacs.ui.navigation

import com.example.andromacs.feature.files.FolderSetupState
import com.example.andromacs.core.io.FolderAccessProblem
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Правила домашнего экрана (S-022 FR-A1, FR-B2).
 *
 * Повестка — домашний экран; экран «Файлы .org» показывается сам, только
 * если с папкой не всё в порядке (её не выбрали или она недоступна).
 */
class StartDestinationTest {

    @Test
    fun loadedFolder_homeIsAgenda() {
        assertEquals(
            HomeScreen.AGENDA,
            StartDestination.home(
                FolderSetupState.Loaded(
                    folderUri = "content://tree/primary%3AOrg",
                    files = emptyList(),
                ),
            ),
        )
    }

    @Test
    fun noFolder_homeIsFiles() {
        assertEquals(
            HomeScreen.FILES,
            StartDestination.home(FolderSetupState.NoFolder()),
        )
    }

    @Test
    fun unavailableFolder_homeIsFiles() {
        assertEquals(
            HomeScreen.FILES,
            StartDestination.home(
                FolderSetupState.FolderUnavailable(
                    folderUri = "content://tree/primary%3AOrg",
                    problem = FolderAccessProblem.PERMISSION_DENIED,
                ),
            ),
        )
    }

    @Test
    fun scanError_homeIsFiles() {
        assertEquals(
            HomeScreen.FILES,
            StartDestination.home(
                FolderSetupState.Error(
                    folderUri = "content://tree/primary%3AOrg",
                    message = "boom",
                ),
            ),
        )
    }

    @Test
    fun loading_homeIsAgenda() {
        // При старте домашний экран не должен мигать экраном файлов.
        assertEquals(
            HomeScreen.AGENDA,
            StartDestination.home(FolderSetupState.Loading()),
        )
    }

    @Test
    fun loading_afterFolderProblem_keepsFilesScreen() {
        // «Повторить» после недоступной папки: экран файлов удерживается, пока
        // идёт пересканирование, — пользователь не улетает на пустую
        // повестку.
        assertEquals(
            HomeScreen.FILES,
            StartDestination.home(FolderSetupState.Loading(), folderProblem = true),
        )
    }

    @Test
    fun loadedFolder_afterProblem_switchesToAgenda() {
        assertEquals(
            HomeScreen.AGENDA,
            StartDestination.home(
                FolderSetupState.Loaded(folderUri = "content://tree/primary%3AOrg"),
                folderProblem = true,
            ),
        )
    }

    @Test
    fun homeByFlag_followsTheFolderState() {
        assertEquals(HomeScreen.AGENDA, StartDestination.home(folderReady = true))
        assertEquals(HomeScreen.FILES, StartDestination.home(folderReady = false))
    }

    @Test
    fun agendaBack_targetDependsOnOpenFile() {
        assertEquals(AgendaBack.HOME, StartDestination.agendaBack(fileOpen = false))
        assertEquals(AgendaBack.FILE, StartDestination.agendaBack(fileOpen = true))
    }
}
