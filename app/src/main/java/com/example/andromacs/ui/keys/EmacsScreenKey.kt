package com.example.andromacs.ui.keys

import androidx.compose.ui.input.key.Key
import com.example.andromacs.core.logging.AppLog

/**
 * Emacs-клавиши, общие для всех поверхностей приложения (S-058 FR-1, T-310).
 *
 * Отличаются от редакторских [com.example.andromacs.feature.editor.EmacsKey]
 * и повестки [com.example.andromacs.feature.agenda.AgendaKey] тем, что это
 * **уровень экрана**, а не буфера: страницы, M-x, isearch, quit. Движение по
 * строкам живёт в `ui/list/ListKey` (T-315); регион — там же.
 */
enum class EmacsScreenKey(val logName: String) {
    /** `C-v` — `scroll-up-command`: окно/курсор на страницу вперёд. */
    PAGE_DOWN("scroll-up-command"),

    /** `M-v` — `scroll-down-command`: страница назад. */
    PAGE_UP("scroll-down-command"),

    /** `M-x` — палитра команд (та же, что FAB). */
    MX("execute-extended-command"),

    /** `C-s` — `isearch-forward`: панель «Найти», следующий матч. */
    ISEARCH_FORWARD("isearch-forward"),

    /** `C-r` — `isearch-backward`: панель «Найти», предыдущий матч. */
    ISEARCH_BACKWARD("isearch-backward"),

    /** `C-g` — `keyboard-quit`: снять панель/подсказку/липкие модификаторы. */
    KEYBOARD_QUIT("keyboard-quit"),
}

/**
 * Поверхность, где действует клавиатурный слой (S-058 FR-1/FR-8, T-310).
 * [id] — значение журнала `screen` и ключ режима M-x ([MxModeLike]).
 */
enum class ScreenSurface(val journalName: String) {
    OUTLINE("outline"),
    EDITOR("editor"),
    AGENDA("agenda"),
    OCCUR("occur"),
    CLOCKTABLE("clocktable"),
    SEARCH("search"),
    VERSION("version"),
}

/**
 * Сырая клавиша, пришедшая в клавиатурный слой поверхности (S-059, T-316):
 * физическая клавиша Compose и/или символ IME-коммита. Экранный слой
 * (`rememberEmacsKeyboardHost(surfaceKeys = …)`) отдаёт её клавишам самой
 * поверхности — движению строк, mark/копии, редакторскому набору просмотра
 * версии — до общего [EmacsScreenKeys.resolve].
 *
 * @property key физическая клавиша (`null` для чисто-символьного пути IME)
 * @property char символ (`null`, если Android не отдал его — Ctrl-комбинации,
 *   служебные клавиши)
 * @property source `hardware` (key-событие, в т.ч. Ctrl/Alt-комбинации
 *   Unexpected Keyboard) или `ime` (коммит текста экранной клавиатурой)
 */
class ScreenRawKey(
    val key: Key?,
    val char: Char?,
    val shift: Boolean,
    val ctrl: Boolean,
    val alt: Boolean,
    val source: String,
)

/**
 * Контекст нажатия (S-058 FR-1/FR-7): кто владеет клавиатурой сейчас.
 *
 * [contentFocused] — фокус у контента поверхности (не в поле панели/диалога);
 * [panelOpen] — открыта панель «Найти»/фильтра/диалог; [dialogOpen] — открыт
 * модальный диалог (DatePicker, подтверждение). Панели/диалоги владеют
 * клавиатурой, кроме `C-s`/`C-r`/`C-g` уровня экрана (FR-7).
 */
data class KeyContext(
    val surface: ScreenSurface,
    val contentFocused: Boolean = true,
    val panelOpen: Boolean = false,
    val dialogOpen: Boolean = false,
)

/**
 * Разрешение Emacs-клавиши в [EmacsScreenKey] или `null` (S-058 FR-1, T-310).
 *
 * Чистая функция: физическая клавиша + модификаторы + символьный fallback
 * (Android под Ctrl не отдаёт `utf16CodePoint`, а IME присылает символ, не
 * код клавиши — S-047 FR-3/FR-3a). Значения берут только те комбинации, что
 * описаны спекой:
 *
 * - `C-v`/`M-v` — страницы;
 * - `Alt+x` (или `x` с Meta) — M-x, **кроме** редактора, где `Alt+x` тоже M-x
 *   (в S-058 FR-4 — M-x везде; в редакторе `x` просто не вставляется);
 * - `C-s`/`C-r` — isearch; при открытой панели — следующий/предыдущий матч
 *   (потому не глушатся [KeyContext.panelOpen]);
 * - `C-g` — quit, тоже проходит при открытой панели;
 * - при открытом диалоге иная клавиша — `null` (FR-7); `C-s`/`C-r`/`C-g`
 *   остаются экранными.
 */
object EmacsScreenKeys {

    /**
     * @param key физическая клавиша Compose (`null` для чисто-символьного
     *   пути IME)
     * @param char символ IME-коммита (`'\u0000'`/`null`, если нет)
     */
    fun resolve(
        key: Key?,
        char: Char?,
        shift: Boolean,
        ctrl: Boolean,
        alt: Boolean,
        context: KeyContext,
    ): EmacsScreenKey? {
        // Диалоги владеют клавиатурой целиком (FR-7).
        if (context.dialogOpen) return null
        val lower = char?.lowercaseChar()
        // Панель владеет клавиатурой, кроме экранных команд (FR-7): страницы
        // и M-x при открытой панели инертны, isearch/quit — нет.
        val panelBlocksContentKeys = context.panelOpen || !context.contentFocused
        if (ctrl) {
            return when {
                key == Key.V || lower == 'v' ->
                    if (panelBlocksContentKeys) null else EmacsScreenKey.PAGE_DOWN
                key == Key.S || lower == 's' -> EmacsScreenKey.ISEARCH_FORWARD
                key == Key.R || lower == 'r' -> EmacsScreenKey.ISEARCH_BACKWARD
                key == Key.G || lower == 'g' -> EmacsScreenKey.KEYBOARD_QUIT
                else -> null
            }
        }
        if (alt) {
            return when {
                key == Key.V || lower == 'v' ->
                    if (panelBlocksContentKeys) null else EmacsScreenKey.PAGE_UP
                key == Key.X || lower == 'x' ->
                    if (panelBlocksContentKeys) null else EmacsScreenKey.MX
                else -> null
            }
        }
        return null
    }

    /**
     * Один ли `C-s`/`C-r`/`C-g` из уровня экрана (S-058 FR-7): эти команды
     * инертны только при диалоге, но при открытой панели они же листают
     * матчи и закрывают панель. Экран проверяет этим, можно ли обработать
     * клавишу при `panelOpen` / пока фокус у поля панели.
     */
    fun isScreenLevelAtPanel(key: EmacsScreenKey): Boolean = when (key) {
        EmacsScreenKey.ISEARCH_FORWARD,
        EmacsScreenKey.ISEARCH_BACKWARD,
        EmacsScreenKey.KEYBOARD_QUIT,
        -> true
        else -> false
    }

    /**
     * Страницы и `M-x` не работают, пока фокус не у контента: иначе `C-v` в
     * поле запроса перехватывался бы вместо системной вставки (FR-7).
     */
    fun requiresContentFocus(key: EmacsScreenKey): Boolean = when (key) {
        EmacsScreenKey.PAGE_DOWN,
        EmacsScreenKey.PAGE_UP,
        EmacsScreenKey.MX,
        -> true
        else -> false
    }
}

/**
 * Журнал исполненной экранной клавиши (S-058 NFR, T-311):
 * `ui.<screen>.key command=<emacs-имя> source=hardware|ime`. Журналируются
 * только команды — не клавиши и не текст (FR-9 S-059).
 */
internal fun journalScreenKey(surface: ScreenSurface, key: EmacsScreenKey, source: String) {
    AppLog.event(
        "ui.${surface.journalName}.key",
        attributes = mapOf("command" to key.logName, "source" to source),
    )
}
