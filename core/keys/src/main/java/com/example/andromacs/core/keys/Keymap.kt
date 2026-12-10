package com.example.andromacs.core.keys

/**
 * Аккорд: клавиша + модификаторы (S-060 FR-5). Сдвиг — часть аккорда
 * (`M-<` = alt+shift+comma), как в Emacs.
 */
data class Chord(
    val key: KeyCode,
    val ctrl: Boolean = false,
    val alt: Boolean = false,
    val shift: Boolean = false,
)

/** Режим поверхности (S-060 FR-5); PANEL — форвардер полей панелей (FR-6).
 *  MC — потомок EDITOR на время multiple-cursors-mode (S-064 FR-3, T-363).
 *  OCCUR_EDIT — редактирование строк *Occur* (S-065 FR-1/FR-3, T-367):
 *  голые символы — self-insert, движения-хорды наследуются от root. */
enum class KeyMode { AGENDA, OUTLINE, OCCUR, CLOCKTABLE, SEARCH, VERSION, EDITOR, PANEL, MC, OCCUR_EDIT }

/** Что привязано к аккорду: команда, префиксная карта или поглощение. */
sealed interface Binding {
    data class Command(val name: String) : Binding
    data class Prefix(val map: PrefixMap) : Binding

    /** Поглотить и ничего не исполнять: поверхность гасит наследованный
     *  от root биндинг (например, повестка не наследует `M-s o`). */
    object Absorb : Binding
}

/** Префиксная карта (`C-x`, `M-s`): вторая клавиша после префикса (T-313). */
class PrefixMap(
    val id: String,
    internal val bindings: Map<Chord, Binding>,
)

/** Результат резолва входа по карте. */
sealed interface Resolution {
    data class Command(val name: String) : Resolution
    data class Prefix(val map: PrefixMap) : Resolution
    object Unbound : Resolution
}

/**
 * Ожидание второй клавиши префикса. Протокол вызывающего (хост):
 * `resolve(...)` вернул [Resolution.Prefix] → сохранить новый
 * [PendingPrefix] (или продлить); любой другой результат → сбросить
 * (`Unbound` внутри префикса = «undefined key»: символ поглощается,
 * префикс умирает — T-313).
 */
data class PendingPrefix(val map: PrefixMap, val startedAtMs: Long) {
    fun active(now: Long): Boolean = now - startedAtMs <= Keymaps.PREFIX_TIMEOUT_MS
}

/**
 * Одна карта клавиш с наследованием режимов (S-060 FR-5): поиск идёт
 * от режима к родителю; общий родитель — [Keymaps.root].
 */
class Keymap internal constructor(
    val mode: KeyMode?,
    internal val parent: Keymap? = null,
) {
    private val bindings = LinkedHashMap<Chord, Binding>()

    fun bind(chord: Chord, binding: Binding) {
        bindings[chord] = binding
    }

    fun resolve(
        input: KeyInput,
        pending: PendingPrefix? = null,
        now: Long = 0L,
    ): Resolution {
        // S-064 FR-3 (T-363, ред. M-1 ревью): двухступенчатый резолв
        // ctrl-коммита — сначала shift-вариант (символ/регистр значим),
        // не связан → прежний регистронезависимый аккорд (Caps Lock/
        // автозаглавные не ломают ctrl-команды). Без Ctrl поведение прежнее.
        val shiftVariant = chordForShiftVariant(input)
        if (shiftVariant != null) {
            val res = resolveChord(shiftVariant, pending, now)
            if (res !is Resolution.Unbound) return res
        }
        val chord = chordFor(input) ?: return Resolution.Unbound
        return resolveChord(chord, pending, now)
    }

    private fun resolveChord(
        chord: Chord,
        pending: PendingPrefix?,
        now: Long,
    ): Resolution {
        // Активный префикс владеет вводом; C-g глобален и префикс обходит —
        // `M-s C-g` исполняет keyboard-quit, как в Emacs.
        if (pending != null && pending.active(now) && chord != QUIT) {
            return when (val bound = pending.map.bindings[chord]) {
                is Binding.Command -> Resolution.Command(bound.name)
                is Binding.Prefix -> Resolution.Prefix(bound.map)
                // Absorb/Unbound внутри префикса = «undefined key» (T-313).
                else -> Resolution.Unbound
            }
        }
        var map: Keymap? = this
        while (map != null) {
            when (val bound = map.bindings[chord]) {
                is Binding.Command -> return Resolution.Command(bound.name)
                is Binding.Prefix -> return Resolution.Prefix(bound.map)
                // Поглощение терминально: родитель не спросится — так
                // поверхность гасит наследованные биндинги (T-328: M-s).
                Binding.Absorb -> return Resolution.Unbound
                null -> Unit
            }
            map = map.parent
        }
        return Resolution.Unbound
    }

    companion object {
        /** `C-g` — глобальная отмена (S-058 FR-5, T-313). */
        internal val QUIT = Chord(KeyCode.G, ctrl = true)

        /**
         * KeyInput → аккорд: key-событие даёт клавишу; коммит переводится
         * таблицей раскладок (ЙЦУКЕН → позиция QWERTY — хорда `Ctrl+а`
         * резолвится как `C-f`, спайк T-325). Регистр коммита — шум
         * раскладки (caps/авто-заглавные), НЕ Shift-аккорд: командные буквы
         * регистронезависимы, как в org-agenda (dogfood-ревизия 2026-12-03);
         * настоящие Shift-аккорды (`M-<`) приходят key-событиями с metaState.
         */
        internal fun chordFor(input: KeyInput): Chord? {
            val key = input.key
                ?: input.char?.let(Layouts::keyFor)
                ?: return null
            val mods = if (input.key != null) input.mods else input.mods.copy(shift = false)
            return Chord(
                key = key,
                ctrl = mods.ctrl,
                alt = mods.alt,
                shift = mods.shift,
            )
        }

        /**
         * Shift-вариант ctrl-коммита (S-064 FR-3, T-363; вердикт спайка T-361:
         * ЙЦУКЕН коммитит заглавный `'Ю'` в окне Ctrl+Shift). Символьная
         * таблица `'>'`/`'<'` (Layouts их не маппит) + заглавная буква →
         * shift+буква. Без Ctrl — null (поведение не меняется); key-события
         * несут metaState сами — вариант не нужен. Резолв пробует его первым,
         * при Unbound откатывается к [chordFor] (caps/автозаглавные).
         */
        internal fun chordForShiftVariant(input: KeyInput): Chord? {
            if (input.key != null) return null
            val ch = input.char ?: return null
            if (!input.mods.ctrl) return null
            return when {
                ch == '>' -> Chord(KeyCode.PERIOD, ctrl = true, shift = true)
                ch == '<' -> Chord(KeyCode.COMMA, ctrl = true, shift = true)
                ch.isUpperCase() -> Layouts.keyFor(ch)?.let {
                    Chord(it, ctrl = true, shift = true)
                }
                else -> null
            }
        }
    }
}

/**
 * Фабрика карт (S-060 FR-5). Имена команд = реестр M-x (S-049), где
 * команда там есть (`isearch-forward`, `occur`); совпадение сверяется
 * тестом в `:app` (AC-3 T-326). Состав биндингов режимов добавляют
 * миграции поверхностей (T-328…T-330).
 */
object Keymaps {

    const val CMD_SCROLL_UP = "scroll-up-command"
    const val CMD_SCROLL_DOWN = "scroll-down-command"
    const val CMD_ISEARCH_FORWARD = "isearch-forward"
    const val CMD_ISEARCH_BACKWARD = "isearch-backward"
    const val CMD_KEYBOARD_QUIT = "keyboard-quit"
    const val CMD_MX = "mx"
    const val CMD_OCCUR = "occur"

    const val PREFIX_C_X = "C-x"
    const val PREFIX_M_S = "M-s"

    /** Таймаут префикса — 2 с, граница включительно (T-313). */
    const val PREFIX_TIMEOUT_MS = 2000L

    /**
     * Общий родитель всех режимов: страницы `C-v`/`M-v`, isearch
     * `C-s`/`C-r`, отмена `C-g`, палитра `M-x`, префиксы `C-x`/`M-s`
     * (S-058 FR-3…FR-7).
     */
    fun root(): Keymap = Keymap(null).apply {
        bind(Chord(KeyCode.V, ctrl = true), Binding.Command(CMD_SCROLL_UP))
        bind(Chord(KeyCode.V, alt = true), Binding.Command(CMD_SCROLL_DOWN))
        bind(Chord(KeyCode.S, ctrl = true), Binding.Command(CMD_ISEARCH_FORWARD))
        bind(Chord(KeyCode.R, ctrl = true), Binding.Command(CMD_ISEARCH_BACKWARD))
        bind(Chord(KeyCode.G, ctrl = true), Binding.Command(CMD_KEYBOARD_QUIT))
        bind(Chord(KeyCode.X, alt = true), Binding.Command(CMD_MX))
        bind(Chord(KeyCode.S, alt = true), Binding.Prefix(metaSPrefix()))
        bind(Chord(KeyCode.X, ctrl = true), Binding.Prefix(PrefixMap(PREFIX_C_X, emptyMap())))
    }

    /** `M-s o` = occur — тот же диалог, что M-x (T-313); прочее —
     *  «undefined key» (поглощение). */
    private fun metaSPrefix() = PrefixMap(
        id = PREFIX_M_S,
        bindings = mapOf(
            Chord(KeyCode.O) to Binding.Command(CMD_OCCUR),
        ),
    )

    /** Режим поверхности: родитель — [root], свои биндинги добавляет миграция. */
    fun mode(mode: KeyMode, parent: Keymap = root()): Keymap = Keymap(mode, parent)
}
