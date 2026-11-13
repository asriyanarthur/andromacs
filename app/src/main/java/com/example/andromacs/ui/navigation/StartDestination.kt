package com.example.andromacs.ui.navigation

import com.example.andromacs.feature.files.FolderSetupState

/**
 * Домашний экран приложения (S-022).
 *
 * Повестка — первый экран: с неё начинается работа в приложении (что сегодня,
 * что на неделе). Экран «Файлы .org» (папка, синхронизация, быстрая заметка)
 * остаётся доступен из панели слева и показывается сам, когда с папкой не
 * всё в порядке (её ещё не выбрали или она недоступна).
 */
enum class HomeScreen {
    /** Повестка — обычный домашний экран. */
    AGENDA,

    /** Экран «Файлы .org» — папка не выбрана или недоступна. */
    FILES,
}

/**
 * Куда ведёт «Назад» из повестки (S-022 FR-B2).
 *
 * Повестка — домашний экран, поэтому у неё не всегда есть «куда возвращаться»:
 * из домашнего состояния «Назад» выходит из приложения.
 */
enum class AgendaBack {
    /** Повестка — домашний экран: «Назад» выходит из приложения. */
    HOME,

    /** Повестка открыта с экрана «Файлы .org» — «Назад» возвращает туда. */
    FILES,

    /** Повестка открыта при открытом файле — «Назад» возвращает в outline. */
    FILE,
}

/**
 * Правила выбора домашнего экрана и цели «Назад» (S-022 FR-A1, FR-B2).
 *
 * Чистые функции без Android-зависимостей: правило проверяется JVM-тестом
 * (T-122), а не только глазами на устройстве.
 */
object StartDestination {

    /**
     * Домашний экран по состоянию папки.
     *
     * - папка выбрана и просканирована ([FolderSetupState.Loaded]) → повестка;
     * - папки нет ([FolderSetupState.NoFolder]) → экран «Файлы .org» (выбор
     *   папки);
     * - папка недоступна или скан упал ([FolderSetupState.FolderUnavailable],
     *   [FolderSetupState.Error]) → экран «Файлы .org» (объяснение и действия);
     * - восстановление/сканирование ([FolderSetupState.Loading]) → повестка,
     *   **но** если экран файлов уже показывался (проблема с папкой), он
     *   удерживается до конца сканирования: пользователь не должен улететь на
     *   пустую повестку посреди «Повторить» или первого скана.
     *
     * @param folderProblem показывался ли экран файлов из-за проблемы с
     *   папкой (до текущего состояния)
     */
    fun home(folderState: FolderSetupState, folderProblem: Boolean = false): HomeScreen =
        when (folderState) {
            is FolderSetupState.NoFolder -> HomeScreen.FILES
            is FolderSetupState.Error -> HomeScreen.FILES
            is FolderSetupState.FolderUnavailable -> HomeScreen.FILES
            is FolderSetupState.Loaded -> HomeScreen.AGENDA
            is FolderSetupState.Loading ->
                if (folderProblem) HomeScreen.FILES else HomeScreen.AGENDA
        }

    /**
     * Домашний экран по флагу «папка готова» — для мест, где состояние
     * папки недоступно, а достаточно признака «с папкой всё в порядке».
     */
    fun home(folderReady: Boolean): HomeScreen =
        if (folderReady) HomeScreen.AGENDA else HomeScreen.FILES

    /**
     * Цель «Назад» из повестки: куда повестка попала из домашнего состояния.
     *
     * @param fileOpen открыт ли сейчас файл (тогда «Назад» возвращает в
     *   outline, а не выходит из приложения)
     */
    fun agendaBack(fileOpen: Boolean): AgendaBack =
        if (fileOpen) AgendaBack.FILE else AgendaBack.HOME
}
