package com.example.andromacs.ui.keys

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp

/**
 * Клавиатурный хост read-only поверхности (S-058 FR-2, T-310).
 *
 * Read-only списки (outline, `*Occur*`, `*Clocktable*`, поиск, версия) не
 * имеют полей ввода, поэтому до S-058 они не получали ни аппаратных, ни
 * экранных клавиш. Хост даёт три вещи:
 *
 * 1. focusable-корень — аппаратная клавиатура доставляет `onPreviewKeyEvent`;
 * 2. скрытое поле ввода ([imeField], 1 dp) — экранная клавиатура, поднимаемая
 *    **по тапу** по контенту (не при входе, FR-2);
 * 3. единый диспетчер [EmacsScreenKeys] — одна семантика `C-v`/`M-v`/`Alt+x`/
 *    `C-s`/`C-r`/`C-g` на всех поверхностях.
 *
 * Хостинг чисто адаптивный: состояние (фокус, IME) живёт в композиции, логика
 * — в [EmacsScreenKeys]; типичный экран:
 *
 * ```
 * val host = rememberEmacsKeyboardHost(ScreenSurface.OCCUR, panelOpen, dialogOpen) { key, src ->
 *     // исполнить key; true — клавиша потреблена
 * }
 * Box(modifier = modifier.then(host.rootModifier)) {
 *     host.imeField()          // в композиции всегда, размер 1 dp
 *     ...                      // контент
 * }
 * ```
 */
class EmacsKeyboardHost internal constructor(
    val rootModifier: Modifier,
    val imeField: @Composable () -> Unit,
    /** Показать экранную клавиатуру (тап по контенту, FR-2). */
    val showKeyboard: () -> Unit,
    /** Спрятать экранную клавиатуру и вернуть фокус корню. */
    val hideKeyboard: () -> Unit,
)

/**
 * Создаёт [EmacsKeyboardHost] (S-058 FR-2, T-310).
 *
 * @param surface журнальная поверхность
 * @param panelOpen открыта панель «Найти»/фильтра — владеет клавиатурой
 * @param dialogOpen открыт модальный диалог — владеет клавиатурой целиком
 * @param onKey исполнение команды: `(key, source) -> consumed`
 */
@Composable
fun rememberEmacsKeyboardHost(
    surface: ScreenSurface,
    panelOpen: Boolean = false,
    dialogOpen: Boolean = false,
    onKey: (EmacsScreenKey, String) -> Boolean,
): EmacsKeyboardHost {
    val imeFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    // Контент «владеет» клавиатурой, пока фокус не убран в поле панели/диалога.
    val contentFocused = !panelOpen && !dialogOpen
    var imeText by remember { mutableStateOf(TextFieldValue()) }

    val keyHandler by rememberUpdatedState(onKey)
    val panel by rememberUpdatedState(panelOpen)
    val dialog by rememberUpdatedState(dialogOpen)
    val focused by rememberUpdatedState(contentFocused)

    // Корень НЕ focusable (S-058 FR-2, важный урок T-310): `focusable()` на
    // корне экрана перехватывает системный «Назад» — Compose снимает фокус с
    // focusable-узла по Back и потребляет событие, ломая «Назад»-диспетчер
    // экрана (регресс OutlineScreenTest.findClose_*/systemBack_*). Корень лишь
    // слушает preview-события вдоль фокусного пути; фокус держит только
    // скрытое поле IME (по тапу, FR-2).

    val showKeyboard: () -> Unit = {
        if (!dialog) {
            runCatching { imeFocus.requestFocus() }
            keyboard?.show()
        }
    }
    val hideKeyboard: () -> Unit = {
        keyboard?.hide()
        focusManager.clearFocus()
    }

    fun handle(event: Char?, eventKey: androidx.compose.ui.input.key.Key?, shift: Boolean, ctrl: Boolean, alt: Boolean, source: String): Boolean {
        val context = KeyContext(
            surface = surface,
            contentFocused = focused,
            panelOpen = panel,
            dialogOpen = dialog,
        )
        val resolved = EmacsScreenKeys.resolve(eventKey, event, shift, ctrl, alt, context)
            ?: return false
        val consumed = keyHandler(resolved, source)
        // S-058 NFR: журнал исполненных экранных команд. M-x экран журналирует
        // сам (`ui.mx.open`, T-310) — здесь не дублируем.
        if (consumed && resolved != EmacsScreenKey.MX) {
            journalScreenKey(surface, resolved, source)
        }
        return consumed
    }

    // Клавиши слушает НЕ корень, а скрытое поле IME (единственный focusable-
    // узел слоя). Причина (урок T-310): focusable-корень экрана перехватывает
    // системный «Назад» (Compose снимает с него фокус и потребляет событие) —
    // регресс OutlineScreenTest.findClose_*/systemBack_*. Поле IME фокусируется
    // только по тапу по контенту (S-058 FR-2): до тапа «Назад» работает как
    // раньше, после тапа Back штатно закрывает клавиатуру.
    val rootModifier = Modifier

    val imeField: @Composable () -> Unit = {
        // Скрытый держатель IME: 1 dp, без автокоррекции, Enter не задействован
        // (паттерн повестки S-053 FR-9/T-289). Коммит символа — это `C-x`/`M-x`
        // и т.п. на экранной клавиатуре: модификатор приходит как залипший
        // (см. ниже запасной путь `Alt+x`).
        BasicTextField(
            value = imeText,
            onValueChange = { value ->
                val committed = value.text
                imeText = TextFieldValue()
                if (committed.isNotEmpty()) {
                    // Экранная клавиатура не передаёт модификаторы события
                    // клавиши: залипший Alt/Meta на устройстве приходит как
                    // обычный символ. Для MVP слоя экранный путь поддерживает
                    // только те команды, что различимы без модификатора, —
                    // распознавание отдаётся экрану через пустой проход.
                    for (char in committed) {
                        handle(
                            event = char,
                            eventKey = null,
                            shift = false,
                            ctrl = false,
                            alt = false,
                            source = "ime",
                        )
                    }
                }
            },
            modifier = Modifier
                .size(1.dp)
                .focusRequester(imeFocus)
                .testTag("emacs-ime-field")
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val ctrl = event.isCtrlPressed
                    val alt = event.isAltPressed || event.isMetaPressed
                    if (!ctrl && !alt) return@onPreviewKeyEvent false
                    handle(
                        event = null,
                        eventKey = event.key,
                        shift = event.isShiftPressed,
                        ctrl = ctrl,
                        alt = alt,
                        source = "hardware",
                    )
                },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.None,
                autoCorrectEnabled = false,
            ),
        )
    }

    return EmacsKeyboardHost(
        rootModifier = rootModifier,
        imeField = imeField,
        showKeyboard = showKeyboard,
        hideKeyboard = hideKeyboard,
    )
}
