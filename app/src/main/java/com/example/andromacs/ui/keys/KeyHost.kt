package com.example.andromacs.ui.keys

import android.os.SystemClock
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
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
 */
internal class KeyHostController(val screen: String, initialKeymap: Keymap) {

    var keymap: Keymap = initialKeymap
    var panelKeymap: Keymap = Keymaps.mode(KeyMode.PANEL)
    var panelOwned: Boolean = false
    var onCommand: (name: String, source: InputSource) -> Unit = { _, _ -> }
    var pending: PendingPrefix? = null
    var view: KeyHostView? = null

    fun inject(input: KeyInput) {
        val now = SystemClock.elapsedRealtime()
        val effective = if (panelOwned) panelKeymap else keymap
        when (val resolution = effective.resolve(input, pending, now)) {
            is Resolution.Command -> {
                pending = null
                AppLog.event(
                    "ui.$screen.key command=${resolution.name} source=${journalSource(input.source)}",
                )
                onCommand(resolution.name, input.source)
            }
            is Resolution.Prefix -> pending = PendingPrefix(resolution.map, now)
            Resolution.Unbound -> pending = null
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

private fun journalSource(source: InputSource): String = when (source) {
    InputSource.HARDWARE -> "hardware"
    InputSource.IME, InputSource.CONTEXT -> "ime"
}

/**
 * Compose-обёртка хоста (S-060 FR-1, T-327): невидимый (1 dp) focusable
 * View; фокус на входе — без `show()`; подъём клавиатуры — вызовом
 * [KeyHostView.showKeyboard] (поверхность решает, по тапу или на входе —
 * как сейчас в повестке); поворот пересоздаёт композицию — фокус
 * берётся заново (спайк T-325).
 *
 * @param screen имя для журнала `ui.<screen>.key`
 * @param keymap карта экрана (`Keymaps.mode(...) + свои биндинги`)
 * @param panelOwned панель/диалог владеют вводом: резолв идёт по карте
 *   `PANEL` (только экранные `C-s`/`C-r`/`C-g`)
 */
@Composable
fun KeyHost(
    screen: String,
    keymap: Keymap,
    onCommand: (name: String, source: InputSource) -> Unit,
    panelOwned: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val controller = remember(screen) { KeyHostController(screen, keymap) }
    val latestKeymap by rememberUpdatedState(keymap)
    val latestOnCommand by rememberUpdatedState(onCommand)
    val latestPanelOwned by rememberUpdatedState(panelOwned)

    SideEffect {
        controller.keymap = latestKeymap
        controller.onCommand = latestOnCommand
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

    AndroidView(
        modifier = modifier.size(1.dp),
        factory = { context ->
            KeyHostView(context) { input -> controller.inject(input) }
                .also { controller.view = it }
        },
    )
}
