package com.example.andromacs.ui.keys

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.input.key.Key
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

/**
 * Клавиатурный хост read-only поверхности (S-058 FR-2, T-310).
 *
 * Read-only списки (outline, `*Occur*`, `*Clocktable*`, поиск, версия) не
 * имеют полей ввода, поэтому до S-058 они не получали ни аппаратных, ни
 * экранных клавиш. Хост даёт три вещи:
 *
 * 1. скрытое поле ввода ([imeField], 1 dp) — держатель фокуса для экранной
 *    клавиатуры (**по тапу** по контенту, не при входе, FR-2); аппаратные
 *    клавиши слушает [rootModifier] корня вдоль пути фокуса;
 * 2. единый диспетчер [EmacsScreenKeys] — одна семантика `C-v`/`M-v`/`Alt+x`/
 *    `C-s`/`C-r`/`C-g` на всех поверхностях;
 * 3. вход для клавиш самой поверхности ([surfaceKeys], S-059: движение строк,
 *    mark/копия, редакторский набор просмотра версии) — до общего resolve.
 *
 * Хостинг чисто адаптивный: состояние (фокус, IME) живёт в композиции, логика
 * — в [EmacsScreenKeys]; типичный экран:
 *
 * ```
 * val host = rememberEmacsKeyboardHost(
 *     ScreenSurface.OCCUR, panelOpen, dialogOpen,
 *     surfaceKeys = { raw -> /* клавиши поверхности; true — потреблена */ },
 * ) { key, src -> /* исполнить key; true — клавиша потреблена */ }
 * Box(modifier = modifier.then(host.rootModifier)) {
 *     host.imeField()          // в композиции ВСЕГДА (иначе слой мёртв)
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
 * @param surfaceKeys клавиши самой поверхности ([ScreenRawKey]): до общего
 *   resolve и только пока фокус у контента (панель/диалог владеют
 *   клавиатурой, FR-7); `true` — клавиша потреблена
 * @param onMetaSOccur `M-s o` = occur (S-058 FR-6, T-313): `null` — поверхность
 *   префикс `M-s` не принимает; иначе хост держит [MetaPrefix] между
 *   key-событием и IME-коммитом и вызывает колбэк на `M-s o`
 * @param onKey исполнение экранной команды: `(key, source) -> consumed`
 *   (последний параметр — экраны передают его trailing-лямбдой)
 */
@Composable
fun rememberEmacsKeyboardHost(
    surface: ScreenSurface,
    panelOpen: Boolean = false,
    dialogOpen: Boolean = false,
    surfaceKeys: ((ScreenRawKey) -> Boolean)? = null,
    onMetaSOccur: (() -> Unit)? = null,
    onKey: (EmacsScreenKey, String) -> Boolean,
): EmacsKeyboardHost {
    val imeFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val keyHandler by rememberUpdatedState(onKey)
    val surfaceHandler by rememberUpdatedState(surfaceKeys)
    val occurHandler by rememberUpdatedState(onMetaSOccur)
    // S-058 FR-6 (T-313): префикс M-s живёт в композиции экрана — смена экрана
    // убивает его; открытая панель/диалог сбрасывают (префикс не «протекает»
    // через навигацию).
    val metaPrefix = remember { MetaPrefix() }
    val panel by rememberUpdatedState(panelOpen)
    val dialog by rememberUpdatedState(dialogOpen)

    // Держатель ввода уже использовался (тап/поиск) — после закрытия панели
    // или диалога фокус возвращается ему, иначе экранный слой «умирал» до
    // следующего тапа (ревью D-10/D-14).
    var imeRequested by remember { mutableStateOf(false) }
    // С аппаратной клавиатурой держатель получает фокус на входе (без show()):
    // экранные клавиши работают без тапа, экранная клавиатура не навязывается.
    // Корень по-прежнему НЕ focusable (урок T-310: системный «Назад»).
    val hardwareKeyboard = LocalConfiguration.current.hardKeyboardHidden ==
        Configuration.HARDKEYBOARDHIDDEN_NO
    LaunchedEffect(Unit) {
        if (hardwareKeyboard) runCatching { imeFocus.requestFocus() }
    }
    var holderHadFocus by remember { mutableStateOf(false) }
    var hadPanel by remember { mutableStateOf(false) }
    LaunchedEffect(panel, dialog) {
        if (panel || dialog) {
            hadPanel = true
            metaPrefix.reset()
        } else if (hadPanel) {
            hadPanel = false
            if (imeRequested || hardwareKeyboard || holderHadFocus) {
                runCatching { imeFocus.requestFocus() }
                if ((imeRequested || holderHadFocus) && !hardwareKeyboard) keyboard?.show()
            }
        }
    }

    val showKeyboard: () -> Unit = {
        if (!dialog) {
            imeRequested = true
            runCatching { imeFocus.requestFocus() }
            keyboard?.show()
        }
    }
    val hideKeyboard: () -> Unit = {
        keyboard?.hide()
        // С аппаратной клавиатурой фокус остаётся держателю: C-g не должен
        // «убивать» слой до следующего тапа.
        if (hardwareKeyboard) runCatching { imeFocus.requestFocus() } else focusManager.clearFocus()
    }

    /**
     * Единственная воронка слоя: и key-события, и IME-коммиты проходят здесь.
     */
    fun handle(key: Key?, char: Char?, shift: Boolean, ctrl: Boolean, alt: Boolean, source: String): Boolean {
        val context = KeyContext(
            surface = surface,
            contentFocused = !panel && !dialog,
            panelOpen = panel,
            dialogOpen = dialog,
        )
        // S-058 FR-6 (T-313): `M-s` — префикс search-map; вторая клавиша
        // приходит сюда же — key-событием или IME-коммитом.
        val onOccur = occurHandler
        if (onOccur != null && !panel && !dialog) {
            if (MetaPrefix.isMetaS(key, char, ctrl, alt)) {
                metaPrefix.arm()
                return true
            }
            if (metaPrefix.isArmed) {
                when (metaPrefix.take(char)) {
                    MetaPrefix.Take.ABSORBED -> return true
                    MetaPrefix.Take.OCCUR -> {
                        onOccur()
                        return true
                    }
                    MetaPrefix.Take.PASS -> Unit
                }
            }
        }
        // Клавиши поверхности — первыми и только при фокусе у контента: панель/
        // диалог владеют клавиатурой (FR-7), в их полях буквы остаются буквами.
        if (!panel && !dialog) {
            val handler = surfaceHandler
            if (handler != null && handler(ScreenRawKey(key, char, shift, ctrl, alt, source))) {
                return true
            }
        }
        val resolved = EmacsScreenKeys.resolve(key, char, shift, ctrl, alt, context)
            ?: return false
        val consumed = keyHandler(resolved, source)
        // S-058 NFR: журнал исполненных экранных команд. M-x экран журналирует
        // сам (`ui.mx.open`, T-310) — здесь не дублируем.
        if (consumed && resolved != EmacsScreenKey.MX) {
            journalScreenKey(surface, resolved, source)
        }
        return consumed
    }

    // Корень НЕ focusable (S-058 FR-2, важный урок T-310): `focusable()` на
    // корне экрана перехватывает системный «Назад» — Compose снимает фокус с
    // focusable-узла по Back и потребляет событие, ломая «Назад»-диспетчер
    // экрана (регресс OutlineScreenTest.findClose_*/systemBack_*). Фокус
    // держит только скрытое поле IME (по тапу, FR-2).
    //
    // Слушатель — на корне (T-316): preview-события идут сверху вниз по пути
    // фокуса, так что клавиши доходят и когда фокус у скрытого поля, и когда
    // у другого узла экрана (поле поиска панели, текст просмотра версии).
    // Пока ни один узел экрана не в фокусе, событий нет — как задумано FR-2
    // (клавиатура по тапу); до тапа системный «Назад» работает как раньше.
    val rootModifier = Modifier.onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        // При Ctrl Android не отдаёт `utf16CodePoint` — физическая клавиша;
        // для остальных клавиш приходит и символ (S-047 FR-3).
        val code = event.utf16CodePoint
        handle(
            key = event.key,
            char = if (code == 0) null else code.toChar(),
            shift = event.isShiftPressed,
            ctrl = event.isCtrlPressed,
            alt = event.isAltPressed || event.isMetaPressed,
            source = "hardware",
        )
    }

    // Скрытый держатель IME: state-based поле (паттерн повестки, S-053
    // FR-9/FR-10): буфер очищается ЯВНО в том же проходе, что и разбор —
    // иначе повторный коммит того же символа не меняет состояние и нажатие
    // теряется («один шаг и тишина» на Unexpected Keyboard).
    val imeState = rememberTextFieldState()
    val imeHandler by rememberUpdatedState { text: String ->
        for (char in text) handle(null, char, false, false, false, "ime")
    }
    LaunchedEffect(imeState) {
        snapshotFlow { imeState.text.toString() }.collect { text ->
            if (text.isEmpty()) return@collect
            imeState.edit { replace(0, length, "") }
            imeHandler(text)
        }
    }

    val imeField: @Composable () -> Unit = {
        // Скрытый держатель IME: 1 dp, без автокоррекции, Enter не задействован
        // (паттерн повестки S-053 FR-9/T-289). Слушатель key-событий — на корне
        // ([rootModifier]): событие идёт по пути фокуса через этот узел.
        BasicTextField(
            state = imeState,
            modifier = Modifier
                .size(1.dp)
                .focusRequester(imeFocus)
                .onFocusChanged { if (it.isFocused) holderHadFocus = true }
                .testTag("emacs-ime-field"),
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
