package com.example.andromacs.ui.keys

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
import androidx.compose.ui.viewinterop.AndroidView
import com.example.andromacs.core.keys.InputSource
import com.example.andromacs.core.keys.KeyInput
import com.example.andromacs.core.keys.KeyMode
import com.example.andromacs.core.keys.Keymap
import com.example.andromacs.core.keys.Keymaps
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
        host.inject(input)
        return true
    }
}

/**
 * Состояние хоста одного экрана: резолв KeyInput по карте, префиксы
 * `C-x`/`M-s`, журнал, переключение в режим «панель» (S-060 FR-5/FR-6).
 * Создаётся поверхностью (`remember`), передаётся в [KeyHost].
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
    var pending: PendingPrefix? = null
    var view: KeyHostView? = null

    fun inject(input: KeyInput) {
        val now = SystemClock.elapsedRealtime()
        val effective = when {
            panelOwned -> panelKeymap
            // Коммиты IME — через свой слой (легаси-псевдонимы T-328);
            // key-события с metaState идут аппаратным путём и псевдонимов
            // не видят.
            input.source != InputSource.HARDWARE -> imeKeymap ?: keymap
            else -> keymap
        }
        when (val resolution = effective.resolve(input, pending, now)) {
            is Resolution.Command -> {
                pending = null
                journal(resolution.name, input.source)
                onCommand(resolution.name, input.source)
            }
            is Resolution.Prefix -> pending = PendingPrefix(resolution.map, now)
            Resolution.Unbound -> pending = null
        }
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
    }
}

internal fun journalSource(source: InputSource): String = when (source) {
    InputSource.HARDWARE -> "hardware"
    InputSource.IME, InputSource.CONTEXT -> "ime"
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
        onDispose { KeyHostRegistry.uninstall(controller) }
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
                    controller.view = view
                }
        },
    )
}
