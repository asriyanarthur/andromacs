package com.example.andromacs.core.keys

/**
 * Нормализатор: все каналы → [KeyInput] (S-060 FR-2). Не зависит от
 * Android — маппинг keyCode/metaState делает хост (T-327).
 *
 * Правила (по фактам спайка T-325):
 *  - модификаторы не эмитятся (обновляют окно [ModifierMachine]);
 *  - команды срабатывают на DOWN (Emacs), UP проглатывается;
 *  - коммит получает модификаторы окна (хорда ЙЦУКЕН) + Shift по регистру;
 *  - `deleteSurroundingText` → Backspace/DELETE;
 *  - контекстные действия → синтетические клавиши.
 */
class KeyNormalizer(private val machine: ModifierMachine = ModifierMachine()) {

    fun offer(event: RawEvent): List<KeyInput> = when (event) {
        is RawEvent.KeyEvent -> onKey(event)
        is RawEvent.Commit -> onCommit(event)
        is RawEvent.DeleteSurrounding -> onDelete(event)
        is RawEvent.ContextAction -> onContext(event)
    }

    /** Хост сбрасывает при смене экрана/открытии панели (S-060 FR-3). */
    fun reset() {
        machine.reset()
    }

    /** Модификаторы окна хорды сейчас (T-367: перехват коммита вне окна). */
    fun currentMods(): Mods = machine.currentMods()

    private fun onKey(e: RawEvent.KeyEvent): List<KeyInput> {
        if (e.key.isModifier) {
            machine.onKeyEvent(e.key, e.action, e.repeat)
            return emptyList()
        }
        if (e.action == KeyAction.UP) {
            return emptyList()
        }
        return listOf(
            KeyInput(
                key = e.key,
                char = null,
                mods = e.mods,
                source = e.source,
            ),
        )
    }

    private fun onCommit(e: RawEvent.Commit): List<KeyInput> {
        if (e.text.isEmpty()) return emptyList()
        val mods = machine.currentMods()
        return e.text.map { ch ->
            KeyInput(
                key = null,
                char = ch,
                // Shift коммита несёт регистр (UK не шлёт shift-окно).
                mods = mods.copy(shift = ch.isUpperCase()),
                source = InputSource.IME,
            )
        }
    }

    private fun onDelete(e: RawEvent.DeleteSurrounding): List<KeyInput> = when {
        e.beforeLength > 0 -> listOf(
            KeyInput(KeyCode.BACKSPACE, null, Mods.NONE, InputSource.IME),
        )
        e.afterLength > 0 -> listOf(
            KeyInput(KeyCode.DELETE, null, Mods.NONE, InputSource.IME),
        )
        else -> emptyList()
    }

    private fun onContext(e: RawEvent.ContextAction): List<KeyInput> {
        val key = when (e.id) {
            ContextActionId.COPY -> KeyCode.CONTEXT_COPY
            ContextActionId.PASTE -> KeyCode.CONTEXT_PASTE
            ContextActionId.SELECT_ALL -> KeyCode.CONTEXT_SELECT_ALL
            ContextActionId.SELECT_TEXT_MODE -> KeyCode.CONTEXT_SELECT_TEXT_MODE
            ContextActionId.UNKNOWN -> return emptyList()
        }
        return listOf(KeyInput(key, null, Mods.NONE, InputSource.CONTEXT))
    }
}
