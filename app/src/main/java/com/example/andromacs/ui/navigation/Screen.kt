package com.example.andromacs.ui.navigation

/**
 * Typed-цель навигации `:app` (S-026 FR-1, ADR-0019).
 *
 * Каждая цель — `data`-класс/`data object` с параметрами-примитивами и
 * `String`, поэтому цель можно сериализовать штатным [NavStateSaver] и
 * восстановить после смены конфигурации или смерти процесса.
 *
 * Полный перечень инвентаризирован из текущего `MainActivity` (T-145):
 * - [Agenda] — повестка (домашний экран и явная цель из панели);
 * - [Files] — экран «Файлы .org» (домашний при проблеме с папкой и явная
 *   цель из панели/повестки);
 * - [Outline] — outline открытого `.org`-файла (с автофокусом на строке);
 * - [Editor] — редактор открытого файла;
 * - [Search] — поиск с запоминанием экрана-источника;
 * - [Settings] — настройки;
 * - [Capture] — быстрая заметка;
 * - [CaptureTemplates] — шаблоны быстрой заметки;
 * - [Diagnostics] — диагностика;
 * - [Properties] — свойства заголовка;
 * - [Refile] — перенос заголовка;
 * - [AgendaHelp] — справка повестки;
 * - [FileVersions] — история версий файла;
 * - [VersionView] — текст выбранной версии файла;
 * - [Occur] — специальный буфер `*Occur*` (результаты `M-x occur`);
 * - [Clocktable] — специальный буфер `*Clocktable*` (отчёт `M-x org-clocktable`).
 *
 * Модель чистая: не зависит от Compose/UI и подключается в T-146.
 */
sealed interface Screen {

    /** Повестка (S-022). Домашний экран, если с папкой всё в порядке. */
    data object Agenda : Screen

    /** Экран «Файлы .org»: папка, синхронизация, быстрая заметка. */
    data object Files : Screen

    /**
     * Outline файла.
     *
     * @param path путь файла относительно выбранной папки
     * @param initialStartLine строка автофокуса (открытие из повестки/поиска),
     *   `null` — обычное открытие (S-012 FR-9)
     * @param initialFocus `true` — стартовый якорь сужает дерево до заголовка;
     *   `false` — только прокрутка к строке, файл открывается целиком (S-032
     *   FR-A1)
     */
    data class Outline(
        val path: String,
        val initialStartLine: Int? = null,
        val initialFocus: Boolean = true,
    ) : Screen

    /**
     * Редактор файла.
     *
     * @param path путь файла относительно выбранной папки
     * @param initialStartLine строка, вокруг которой центрируется стартовое
     *   окно редактора (S-029 §4, S-012 FR-9); `null` — обычное открытие
     * @param initialReplaceRegex одноразовый вход из M-x outline (S-044
     *   FR-R4, T-265): `null` — обычный вход, `false`/`true` — сразу открыть
     *   диалог замены в literal/regexp-режиме. В [ScreenCodec] НЕ пишется:
     *   после смерти процесса цель восстанавливается как обычный редактор
     *   (FR-R4.4).
     */
    data class Editor(
        val path: String,
        val initialStartLine: Int? = null,
        val initialReplaceRegex: Boolean? = null,
    ) : Screen

    /**
     * Поиск по файлам/содержимому.
     *
     * @param origin экран, с которого открыт поиск: по нему «Назад» и
     *   открытие результата возвращаются туда же (M22)
     * @param returnPath путь файла, открытого в момент запуска поиска
     *   (значим для [SearchOrigin.FILE])
     */
    data class Search(
        val origin: SearchOrigin,
        val returnPath: String? = null,
    ) : Screen

    /** Настройки. */
    data object Settings : Screen

    /** Диагностика (открывается из настроек либо из экрана файлов). */
    data object Diagnostics : Screen

    /** Шаблоны быстрой заметки (открываются из настроек). */
    data object CaptureTemplates : Screen

    /**
     * Быстрая заметка.
     *
     * @param session счётчик открытий: уникальный ключ ViewModel
     *   (в текущем коде `capture:$captureSession`)
     */
    data class Capture(val session: Int = 0) : Screen

    /**
     * Свойства заголовка.
     *
     * @param path путь файла
     * @param startLine строка заголовка
     * @param session счётчик открытий для ключа ViewModel (`properties:$session`)
     */
    data class Properties(
        val path: String,
        val startLine: Int = 0,
        val session: Int = 0,
    ) : Screen

    /**
     * Перенос заголовка в другой файл.
     *
     * @param path путь файла-источника
     * @param startLine строка заголовка
     * @param session счётчик открытий для ключа ViewModel (`refile:$session`)
     */
    data class Refile(
        val path: String,
        val startLine: Int = 0,
        val session: Int = 0,
    ) : Screen

    /** Справка повестки. */
    data object AgendaHelp : Screen

    /**
     * История версий файла (S-035 FR-E, T-194): список коммитов, из которого
     * открывается [VersionView]. «Назад» возвращает в outline.
     *
     * @param path путь файла относительно выбранной папки
     */
    data class FileVersions(val path: String) : Screen

    /**
     * Текст одной версии файла (S-035 FR-F, T-194), read-only. «Назад»
     * возвращает в [FileVersions].
     *
     * @param path путь файла относительно выбранной папки
     * @param hash полный hash коммита версии
     */
    data class VersionView(val path: String, val hash: String) : Screen

    /**
     * Специальный буфер `*Occur*` — список совпадений `M-x occur` (S-041
     * FR-O3/FR-N1, T-239). Параметров нет: результаты живут в слоте
     * [com.example.andromacs.feature.buffer.BufferRegistry.occur] (не в
     * стеке), поэтому цель остаётся saveable-примитивом. После смерти
     * процесса снапшот не восстанавливается — экран показывает «результаты
     * недоступны» (FR-O5/B8).
     */
    data object Occur : Screen

    /**
     * Специальный буфер `*Clocktable*` — ASCII-отчёт org-clocktable
     * (S-045 FR-C2.2, T-258). Параметров нет: таблица живёт в слоте
     * [com.example.andromacs.feature.buffer.BufferRegistry.clocktable] (не в
     * стеке), поэтому цель остаётся saveable-примитивом. После смерти
     * процесса снапшот не восстанавливается — экран показывает «результаты
     * недоступны» (паттерн [Occur], FR-B8).
     */
    data object Clocktable : Screen
}

/** Экран-источник, с которого открыт поиск (S-026 FR-1). */
enum class SearchOrigin {
    /** Поиск открыт с повестки. */
    AGENDA,

    /** Поиск открыт с экрана «Файлы .org». */
    FILES,

    /** Поиск открыт из outline файла. */
    FILE,
}

/**
 * Сериализация [Screen] в saveable-список (S-026 FR-2/AC-6).
 *
 * Формат — `ArrayList<Any>` из примитивов/`String`: это единственный вид,
 * который `rememberSaveable`/`Bundle` гарантированно сохраняет после смерти
 * процесса. Кодирование внутреннее: снаружи доступен только [NavStateSaver].
 */
internal object ScreenCodec {

    private const val AGENDA = "agenda"
    private const val FILES = "files"
    private const val OUTLINE = "outline"
    private const val EDITOR = "editor"
    private const val SEARCH = "search"
    private const val SETTINGS = "settings"
    private const val DIAGNOSTICS = "diagnostics"
    private const val CAPTURE_TEMPLATES = "capture_templates"
    private const val CAPTURE = "capture"
    private const val PROPERTIES = "properties"
    private const val REFILE = "refile"
    private const val AGENDA_HELP = "agenda_help"
    private const val FILE_VERSIONS = "file_versions"
    private const val VERSION_VIEW = "version_view"
    private const val OCCUR = "occur"
    private const val CLOCKTABLE = "clocktable"

    /** Строка автофокуса «нет» — `Bundle` не хранит `null` в списке надёжно. */
    private const val NO_LINE = -1

    fun encode(screen: Screen): ArrayList<Any> = when (screen) {
        Screen.Agenda -> arrayListOf(AGENDA)
        Screen.Files -> arrayListOf(FILES)
        is Screen.Outline -> arrayListOf(
            OUTLINE,
            screen.path,
            screen.initialStartLine ?: NO_LINE,
            if (screen.initialFocus) 1 else 0,
        )
        // T-265 (S-044 FR-R4): `initialReplaceRegex` is deliberately NOT
        // encoded — a restored process opens the ordinary editor (FR-R4.4).
        is Screen.Editor -> arrayListOf(
            EDITOR,
            screen.path,
            screen.initialStartLine ?: NO_LINE,
        )
        is Screen.Search -> arrayListOf(
            SEARCH,
            screen.origin.name,
            screen.returnPath ?: "",
        )
        Screen.Settings -> arrayListOf(SETTINGS)
        Screen.Diagnostics -> arrayListOf(DIAGNOSTICS)
        Screen.CaptureTemplates -> arrayListOf(CAPTURE_TEMPLATES)
        is Screen.Capture -> arrayListOf(CAPTURE, screen.session)
        is Screen.Properties -> arrayListOf(
            PROPERTIES,
            screen.path,
            screen.startLine,
            screen.session,
        )
        is Screen.Refile -> arrayListOf(
            REFILE,
            screen.path,
            screen.startLine,
            screen.session,
        )
        Screen.AgendaHelp -> arrayListOf(AGENDA_HELP)
        is Screen.FileVersions -> arrayListOf(FILE_VERSIONS, screen.path)
        is Screen.VersionView -> arrayListOf(VERSION_VIEW, screen.path, screen.hash)
        Screen.Occur -> arrayListOf(OCCUR)
        Screen.Clocktable -> arrayListOf(CLOCKTABLE)
    }

    /** Восстанавливает цель; `null` — повреждённые/неизвестные данные. */
    fun decode(raw: Any?): Screen? {
        val list = raw as? List<*> ?: return null
        val tag = list.getOrNull(0) as? String ?: return null
        return when (tag) {
            AGENDA -> Screen.Agenda
            FILES -> Screen.Files
            OUTLINE -> {
                val path = list.getOrNull(1) as? String ?: return null
                val line = list.getOrNull(2) as? Int ?: NO_LINE
                // Legacy 3-element lists (before S-032) always narrowed.
                val focus = (list.getOrNull(3) as? Int ?: 1) != 0
                Screen.Outline(path, line.takeIf { it >= 0 }, focus)
            }
            EDITOR -> {
                val path = list.getOrNull(1) as? String ?: return null
                val line = list.getOrNull(2) as? Int ?: NO_LINE
                Screen.Editor(path, line.takeIf { it >= 0 })
            }
            SEARCH -> {
                val name = list.getOrNull(1) as? String ?: return null
                val origin = SearchOrigin.entries.firstOrNull { it.name == name }
                    ?: return null
                val returnPath = (list.getOrNull(2) as? String)?.takeIf { it.isNotEmpty() }
                Screen.Search(origin, returnPath)
            }
            SETTINGS -> Screen.Settings
            DIAGNOSTICS -> Screen.Diagnostics
            CAPTURE_TEMPLATES -> Screen.CaptureTemplates
            CAPTURE -> Screen.Capture(list.getOrNull(1) as? Int ?: 0)
            PROPERTIES -> {
                val path = list.getOrNull(1) as? String ?: return null
                Screen.Properties(
                    path = path,
                    startLine = list.getOrNull(2) as? Int ?: 0,
                    session = list.getOrNull(3) as? Int ?: 0,
                )
            }
            REFILE -> {
                val path = list.getOrNull(1) as? String ?: return null
                Screen.Refile(
                    path = path,
                    startLine = list.getOrNull(2) as? Int ?: 0,
                    session = list.getOrNull(3) as? Int ?: 0,
                )
            }
            AGENDA_HELP -> Screen.AgendaHelp
            FILE_VERSIONS -> {
                val path = list.getOrNull(1) as? String ?: return null
                Screen.FileVersions(path)
            }
            VERSION_VIEW -> {
                val path = list.getOrNull(1) as? String ?: return null
                val hash = list.getOrNull(2) as? String ?: return null
                Screen.VersionView(path, hash)
            }
            OCCUR -> Screen.Occur
            CLOCKTABLE -> Screen.Clocktable
            else -> null
        }
    }
}
