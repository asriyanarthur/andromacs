package com.example.andromacs.ui.keys

import android.content.Context
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import com.example.andromacs.core.keys.InputSource
import com.example.andromacs.core.keys.KeyAction
import com.example.andromacs.core.keys.KeyInput
import com.example.andromacs.core.keys.KeyNormalizer
import com.example.andromacs.core.keys.RawEvent

/**
 * Хост ввода (S-060 FR-1, T-327): focusable View со своим InputConnection;
 * все каналы — key DOWN/UP, `commitText`, `deleteSurroundingText`,
 * `performContextMenuAction` — идут в один нормализатор `:core:keys`.
 *
 * Факты спайка T-325 (устройство владельца):
 *  - привязка IME — программным фокусом (`IMM[entry] active(view)=true`);
 *  - хорды латиницы — key-события с metaState (`sendKeyEvent`);
 *  - ЙЦУКЕН — коммит ВНУТРИ окна DOWN→UP (`DOWN Ctrl → commitText[а] → UP`);
 *  - Back не потребляется (KEYCODE_BACK/HOME пропускаются — OQ-S060-2);
 *  - `TYPE_NULL` не нужен (OQ-S060-3).
 */
class KeyHostView(
    context: Context,
    private val onKeyInput: (KeyInput) -> Unit,
) : View(context) {

    private val normalizer = KeyNormalizer()

    init {
        isFocusable = true
        isFocusableInTouchMode = true
    }

    /** Подъём одним вызовом; `false` — IME не принял запрос (окно ещё не
     *  взяло фокус при старте приложения — вызывающий решает, ретраить ли).
     *  [wantsSoftInput] — хост ЗАПРОСИЛ клавиатуру (тап/явный show):
     *  insets-наблюдатель KeyHost гасит НЕЗАПРОШЕННЫЕ подъёмы (перевязка
     *  после закрытия панелей/палитры, гейт M81). */
    var wantsSoftInput = false
        private set

    fun showKeyboard(): Boolean {
        wantsSoftInput = true
        return imm().showSoftInput(this, 0)
    }

    fun hideKeyboard() {
        wantsSoftInput = false
        imm().hideSoftInputFromWindow(windowToken, 0)
    }

    /** Смена экрана/панель: окно хорды умирает (S-060 FR-3). */
    fun resetInputState() {
        normalizer.reset()
    }

    /**
     * Перехват ЦЕЛОГО IME-коммита (S-065 FR-2, T-367): occur-edit обрезает
     * вставку по первый `\n` на целом коммите, а не посимвольно. `true` —
     * коммит обработан поверхностью, нормализатор не вызывается. Хост
     * вызывает перехват ТОЛЬКО вне окна модификаторов (хорды ЙЦУКЕН идут
     * прежним путём); контроллер дополнительно гасит его при активном
     * префиксе/панели. `null` — поведение прежних поверхностей не меняется.
     */
    var onRawCommit: ((CharSequence) -> Boolean)? = null

    // --- аппаратный путь ----------------------------------------------------

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        offerKeyEvent(
            keyCode,
            KeyAction.DOWN,
            event?.metaState ?: 0,
            event?.repeatCount ?: 0,
            InputSource.HARDWARE,
        )
        return consumes(keyCode)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        offerKeyEvent(
            keyCode,
            KeyAction.UP,
            event?.metaState ?: 0,
            event?.repeatCount ?: 0,
            InputSource.HARDWARE,
        )
        return consumes(keyCode)
    }

    /** Back/Home не потребляются — хост не создаёт регресс «Назад» (урок T-310
     *  к View не относится, подтверждено спайком T-325). */
    private fun consumes(keyCode: Int): Boolean =
        keyCode != KeyEvent.KEYCODE_BACK && keyCode != KeyEvent.KEYCODE_HOME

    internal fun offerKeyEvent(
        keyCode: Int,
        action: KeyAction,
        metaState: Int,
        repeat: Int,
        source: InputSource,
    ) {
        val key = AndroidKeys.toKeyCode(keyCode) ?: return
        emit(
            normalizer.offer(
                RawEvent.KeyEvent(
                    key = key,
                    action = action,
                    mods = AndroidKeys.toMods(metaState),
                    repeat = repeat,
                    source = source,
                ),
            ),
        )
    }

    // --- IME ----------------------------------------------------------------

    override fun onCheckIsTextEditor(): Boolean = true

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        // TYPE_NULL не включаем (OQ-S060-3); предсказания выключены флагом.
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        outAttrs.imeOptions =
            EditorInfo.IME_FLAG_NO_EXTRACT_UI or
                EditorInfo.IME_FLAG_NO_FULLSCREEN or
                EditorInfo.IME_ACTION_NONE
        // Гейт M81 (флоу 30b/40/100/101): перевязка к хосту после закрытия
        // панели/палитры поднимает клавиатуру ПОВТОРНО (новое подключение
        // text-editor-хоста). Ранние hide отклоняются IMM (сессия умирающего
        // поля ещё активна), insets при этом НЕ анимируются (IME непрерывно
        // видим) — событие перевязки живёт ЗДЕСЬ: сессия устанавливается →
        // served-вид уже хост → отложенный hide принимается. Не срабатывает,
        // когда клавиатуру запросили явно (тап/повестка) — wantsSoftInput.
        if (!wantsSoftInput) {
            post {
                runCatching { imm().hideSoftInputFromWindow(windowToken, 0) }
            }
        }
        return object : BaseInputConnection(this, false) {

            override fun commitText(text: CharSequence, newCursorPosition: Int): Boolean {
                offerImeCommit(text)
                return true
            }

            /** Командные клавиши не компонуются: композиция — для текстовых
             *  полей панелей (S-060 FR-6), у хоста её глотаем. */
            override fun setComposingText(text: CharSequence, newCursorPosition: Int): Boolean = true

            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                offerDelete(beforeLength, afterLength)
                return true
            }

            override fun sendKeyEvent(event: KeyEvent): Boolean {
                offerKeyEvent(
                    keyCode = event.keyCode,
                    action = if (event.action == KeyEvent.ACTION_DOWN) KeyAction.DOWN else KeyAction.UP,
                    metaState = event.metaState,
                    repeat = event.repeatCount,
                    source = InputSource.IME,
                )
                return true
            }

            override fun performContextMenuAction(id: Int): Boolean {
                offerContextAction(id)
                return true
            }
        }
    }

    internal fun offerCommit(text: CharSequence) {
        emit(normalizer.offer(RawEvent.Commit(text)))
    }

    /** Путь `commitText` (T-367): перехват целого коммита вне окна хорды. */
    internal fun offerImeCommit(text: CharSequence) {
        val intercept = onRawCommit
        if (intercept != null) {
            val mods = normalizer.currentMods()
            if (!mods.ctrl && !mods.alt && !mods.meta && intercept(text)) return
        }
        offerCommit(text)
    }

    internal fun offerDelete(beforeLength: Int, afterLength: Int) {
        emit(normalizer.offer(RawEvent.DeleteSurrounding(beforeLength, afterLength)))
    }

    internal fun offerContextAction(id: Int) {
        emit(normalizer.offer(RawEvent.ContextAction(AndroidKeys.toContextAction(id))))
    }

    private fun emit(inputs: List<KeyInput>) {
        inputs.forEach(onKeyInput)
    }

    private fun imm(): InputMethodManager =
        context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
}
