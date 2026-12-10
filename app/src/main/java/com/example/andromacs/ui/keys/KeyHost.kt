package com.example.andromacs.ui.keys

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import androidx.compose.ui.viewinterop.AndroidView
import com.example.andromacs.core.keys.InputSource
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.core.keys.KeyInput
import com.example.andromacs.core.keys.KeyMode
import com.example.andromacs.core.keys.Keymap
import com.example.andromacs.core.keys.Keymaps
import com.example.andromacs.core.keys.Mods
import com.example.andromacs.core.keys.PendingPrefix
import com.example.andromacs.core.keys.Resolution
import com.example.andromacs.core.logging.AppLog

/**
 * Фокус классического View не виден Compose-семантике; для тестов
 * (AgendaFocusRestoration и миграции T-329) хост публикует его сам.
 */
val KeyHostFocus = SemanticsPropertyKey<Boolean>("KeyHostFocus")

/**
 * Тест-хук инъекции (S-060 FR-11, T-327): активный хост экрана. Миграции
 * тестов (T-328/T-329/T-330) подают клавиши через [performKeyInput] —
 * вместо `performTextInput` по скрытым полям.
 */
object KeyHostRegistry {

    @Volatile
    private var controller: KeyHostController? = null

    internal fun install(controller: KeyHostController) {
        this.controller = controller
    }

    internal fun uninstall(controller: KeyHostController) {
        if (this.controller === controller) {
            this.controller = null
        }
    }

    /** Активный хост (для тестов контроллера/View — тот же инстанс). */
    internal fun current(): KeyHostController? = controller

    fun performKeyInput(input: KeyInput): Boolean {
        val host = controller ?: return false
        // Инструментальные тесты зовут хук с instr-потока; настоящие
        // key-события/коммиты приходят на main — команды поверхностей трогают
        // View-иерархию (FocusRequester), синхронно ждём main (урок
        // SearchScreenTest.ctrlS, T-329: CalledFromWrongThreadException).
        if (Looper.myLooper() == Looper.getMainLooper()) {
            host.inject(input)
        } else {
            val done = CountDownLatch(1)
            // Ревью M81 D-3 (гейт T-331): исключение обработчика НЕ глотаем —
            // пробрасываем после latch; таймаут — честный false (хук не
            // «ярлычит» успех, false-green риск FR-11 снят).
            var failure: Throwable? = null
            mainHandler.post {
                try {
                    host.inject(input)
                } catch (t: Throwable) {
                    failure = t
                }
                done.countDown()
            }
            if (!done.await(5, TimeUnit.SECONDS)) return false
            failure?.let { throw it }
        }
        return true
    }

    private val mainHandler = Handler(Looper.getMainLooper())
}

/**
 * Состояние хоста одного экрана: резолв KeyInput по карте, префиксы
 * `C-x`/`M-s`, журнал, переключение в режим «панель» (S-060 FR-5/FR-6).
 * Создаётся поверхностью (`remember`), передаётся в [KeyHost].
 *
 * Редактор (T-330, FR-7) — без [KeyHost]: `BasicTextField` остаётся
 * владельцем фокуса/InputConnection, контроллер используется только как
 * конвейер (Keymap EDITOR + префикс + тест-хук реестра; `view == null`),
 * а решение о потреблении события берёт у [injectConsuming].
 */
class KeyHostController(val screen: String, initialKeymap: Keymap) {

    var keymap: Keymap = initialKeymap

    /** Дополнительный слой для коммитов IME (source != HARDWARE):
     *  легаси-псевдонимы безмодификаторных клавиатур (T-328). */
    var imeKeymap: Keymap? = null
    var panelKeymap: Keymap = Keymaps.mode(KeyMode.PANEL)
    var panelOwned: Boolean = false

    /** `false` — журнал пишут сами обработчики поверхности (повестка). */
    var journalCommands: Boolean = true
    var onCommand: (name: String, source: InputSource) -> Unit = { _, _ -> }

    /**
     * Hook несвязанного ввода (S-065 FR-3, T-367): self-insert OCCUR_EDIT.
     * Вызывается на [Resolution.Unbound] ВНЕ активного префикса («undefined
     * key» префикса текст не вставляет) и вне panelOwned (панель владеет
     * вводом). `null` — поведение прежних поверхностей не меняется.
     */
    var onUnboundInput: ((KeyInput) -> Unit)? = null

    /**
     * Hook ЦЕЛОГО IME-коммита (S-065 FR-2, T-367): occur-edit вставляет коммит
     * одной операцией (обрезка по первый `\n` — на целом коммите). Вызывается
     * вне активного префикса и панели; окно модификаторов гасит перехват в
     * [KeyHostView] (хорды ЙЦУКЕН — прежний путь). `null` — путь прежний.
     */
    var onCommitText: ((String) -> Unit)? = null

    /** Перехват коммита из [KeyHostView]: `true` — коммит обработан hook'ом. */
    internal fun handleRawCommit(text: CharSequence): Boolean {
        val handler = onCommitText ?: return false
        if (panelOwned) return false
        if (pending?.active(SystemClock.elapsedRealtime()) == true) return false
        handler(text.toString())
        return true
    }
    var pending: PendingPrefix? = null
    var view: KeyHostView? = null

    /**
     * Экранная клавиатура поднималась тапом по контенту (P-003): после
     * закрытия диалога/панели поднять её снова, только если была до них —
     * паттерн T-328 (повестка поднимала по `imeRequested`). Читают
     * фокус-эффекты поверхностей (T-329).
     */
    var keyboardShownByTap: Boolean = false
        private set

    fun inject(input: KeyInput): Resolution {
        val now = SystemClock.elapsedRealtime()
        val prefixActive = pending?.active(now) == true
        val effective = when {
            panelOwned -> panelKeymap
            // Коммиты IME — через свой слой (легаси-псевдонимы T-328);
            // key-события с metaState идут аппаратным путём и псевдонимов
            // не видят.
            input.source != InputSource.HARDWARE -> imeKeymap ?: keymap
            else -> keymap
        }
        val resolution = effective.resolve(input, pending, now)
        when (resolution) {
            is Resolution.Command -> {
                pending = null
                journal(resolution.name, input.source)
                onCommand(resolution.name, input.source)
            }
            is Resolution.Prefix -> pending = PendingPrefix(resolution.map, now)
            Resolution.Unbound -> {
                pending = null
                // T-367: self-insert(edit) — только вне префикса/панели.
                if (!prefixActive && !panelOwned) onUnboundInput?.invoke(input)
            }
        }
        return resolution
    }

    /**
     * Инъекция с ответом «потреблено ли событие» (T-330): Command (исполнена)
     * и Prefix (взведён) потребляются, Unbound — нет (клавиша уходит в поле
     * редактора — набор текста, S-060 FR-7). KeyHostView-поверхности не
     * спрашивают (View гасит всё, кроме Back/Home); это путь адаптера
     * редактора.
     */
    fun injectConsuming(input: KeyInput): Boolean = when (inject(input)) {
        is Resolution.Command, is Resolution.Prefix -> true
        Resolution.Unbound -> false
    }

    private fun journal(name: String, source: InputSource) {
        // Alt+x — журнал палитры (S-058 FR-4, T-310): `ui.mx.open`,
        // не `ui.<screen>.key`.
        if (name == Keymaps.CMD_MX) {
            AppLog.event(
                "ui.mx.open",
                attributes = mapOf("screen" to screen, "source" to journalSource(source)),
            )
        } else if (journalCommands) {
            AppLog.event(
                "ui.$screen.key",
                attributes = mapOf("command" to name, "source" to journalSource(source)),
            )
        }
    }

    /** Панель/диалог открылись — окно и префикс умирают (T-313, S-060 FR-6). */
    fun onPanelOwnershipChanged(owned: Boolean) {
        if (panelOwned == owned) return
        panelOwned = owned
        if (owned) {
            pending = null
            view?.resetInputState()
        }
        // Хвост IME от закрывшейся панели гасят focus-эффекты поверхностей
        // ПОСЛЕ requestFocus (гейт M81, Maestro 30b/40/100): ранний hide из
        // SideEffect гоняется со смертью поля панели — IMM отклоняет
        // (PHASE_CLIENT_VIEW_SERVED), клавиатура остаётся видимой и первый
        // «Назад» уходит на неё (ImeTracker HIDE_SOFT_INPUT_BY_BACK_KEY).
    }

    /**
     * Тап по контенту read-only поверхности (P-003/S-058 FR-2): фокус у
     * хоста уже есть (взят на входе) — поднимаем клавиатуру одним вызовом.
     * На снимке версии тап фокусирует само read-only поле — фокус
     * возвращаем хосту явно, как прежний держатель (requestFocus + show).
     * Подъём запоминается ([keyboardShownByTap]) — для возврата клавиатуры
     * после диалога (T-329).
     */
    fun showKeyboardFromTap() {
        keyboardShownByTap = true
        view?.let { host ->
            runCatching { host.requestFocus() }
            host.showKeyboard()
        }
    }

    fun hideKeyboard() {
        view?.hideKeyboard()
    }

    /**
     * Выход с экрана в другой экран по тапу/команде (T-329, урок
     * editorScan): погасить фокус хоста ДО того, как экран уйдёт из
     * композиции — утилизация СФОКУСИРОВАННОГО View передаёт Android-фокус
     * корню, и Compose выдаёт «initial focus» первому фокусируемому узлу
     * следующего экрана (поле редактора): IME всплывает сам, а первый
     * «Назад» съедается клавиатурой. Вызывается из колбэков навигации,
     * покидающих host-экран (прыжки в строки, редактирование).
     */
    fun releaseFocusForNavigation() {
        view?.clearFocus()
    }
}

internal fun journalSource(source: InputSource): String = when (source) {
    InputSource.HARDWARE -> "hardware"
    InputSource.IME, InputSource.CONTEXT -> "ime"
}

/**
 * Экранные `C-s`/`C-r`/`C-g` при фокусе в поле панели read-only поверхности
 * (S-058 FR-7, T-329): аппаратные клавиши идут в KeyHostView напрямую, но
 * поле панели — Compose-узел: этот слушатель пересылает только экранные
 * клавиши в тот же контроллер (режим PANEL), буквы уходят в поле.
 *
 * [enabled] — панель открыта и диалог не поверх неё (диалог владеет всем).
 */
fun Modifier.panelKeysForward(controller: KeyHostController, enabled: Boolean): Modifier =
    onPreviewKeyEvent { event ->
        if (!enabled || event.type != KeyEventType.KeyDown || !event.isCtrlPressed) {
            return@onPreviewKeyEvent false
        }
        when (event.key) {
            Key.S -> {
                controller.inject(KeyInput.key(KeyCode.S, Mods(ctrl = true)))
                true
            }
            Key.R -> {
                controller.inject(KeyInput.key(KeyCode.R, Mods(ctrl = true)))
                true
            }
            Key.G -> {
                controller.inject(KeyInput.key(KeyCode.G, Mods(ctrl = true)))
                true
            }
            else -> false
        }
    }

/**
 * Compose-обёртка хоста (S-060 FR-1, T-327): невидимый (1 dp) focusable
 * View; фокус на входе — без `show()` (спайк T-325); поворот пересоздаёт
 * композицию — фокус берётся заново.
 *
 * @param controller состояние экрана (создаётся поверхностью, `remember`)
 * @param keymap карта экрана (`Keymaps.mode(...) + свои биндинги`)
 * @param panelOwned панель/диалог владеют вводом: резолв идёт по карте
 *   `PANEL` (только экранные `C-s`/`C-r`/`C-g`)
 * @param journalCommands `false` — журнал команд пишут обработчики
 *   поверхности (повестка: прежние `ui.agenda.key` из своих функций)
 * @param modifier поверхности — сюда вешается `testTag` для фокус-ассертов
 */
@Composable
fun KeyHost(
    controller: KeyHostController,
    keymap: Keymap,
    onCommand: (name: String, source: InputSource) -> Unit,
    panelOwned: Boolean = false,
    journalCommands: Boolean = true,
    imeKeymap: Keymap? = null,
    modifier: Modifier = Modifier,
) {
    val latestKeymap by rememberUpdatedState(keymap)
    val latestOnCommand by rememberUpdatedState(onCommand)
    val latestPanelOwned by rememberUpdatedState(panelOwned)
    val latestJournal by rememberUpdatedState(journalCommands)
    val latestImeKeymap by rememberUpdatedState(imeKeymap)

    SideEffect {
        controller.keymap = latestKeymap
        controller.onCommand = latestOnCommand
        controller.journalCommands = latestJournal
        controller.imeKeymap = latestImeKeymap
        controller.onPanelOwnershipChanged(latestPanelOwned)
    }

    DisposableEffect(Unit) {
        KeyHostRegistry.install(controller)
        onDispose {
            // Focus-гигиена (T-329, урок editorScan): погасить фокус ДО
            // отцепления View — иначе окно передаёт его корню
            // (AndroidComposeView), IMM держит fallback-коннект и съедает
            // первый «Назад» следующего экрана.
            val view = controller.view
            controller.view = null
            if (view?.hasFocus() == true) view.clearFocus()
            KeyHostRegistry.uninstall(controller)
        }
    }

    // Вход: фокус у хоста без show() — привязка IME (спайк T-325).
    LaunchedEffect(Unit) {
        controller.view?.requestFocus()
    }

    // Фокус классического View публикуем в семантике для тестов.
    var hostHasFocus by remember { mutableStateOf(false) }

    AndroidView(
        modifier = modifier
            .size(1.dp)
            .semantics { this[KeyHostFocus] = hostHasFocus },
        factory = { context ->
            KeyHostView(context) { input -> controller.inject(input) }
                .also { view ->
                    view.setOnFocusChangeListener { _, focused -> hostHasFocus = focused }
                    // T-367: перехват целого коммита (occur-edit FR-2).
                    view.onRawCommit = { text -> controller.handleRawCommit(text) }
                    controller.view = view
                }
        },
        onRelease = { view ->
            // Focus-гигиена (T-329, урок editorScan): View освобождается —
            // гасим фокус и фокусируемость ДО отцепления от окна: иначе
            // Android передаёт фокус корню (AndroidComposeView), IMM держит
            // fallback-коннект и первый «Назад» следующего экрана съедается.
            view.isFocusable = false
            view.isFocusableInTouchMode = false
            view.clearFocus()
        },
    )
}
