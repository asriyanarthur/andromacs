package com.example.andromacs.feature.editor

import com.example.andromacs.core.editor.EmacsMotion
import com.example.andromacs.ui.edit.Region
import kotlinx.coroutines.flow.StateFlow

/**
 * Связка экрана с mc-командами VM (S-064, T-364): состояние + диспетчеры
 * одним параметром (паттерн mark/kill-ring колбэков EditorScreen, без
 * разрастания сигнатуры). `null` у экрана — mc недоступен (прямые вызовы/
 * тесты без VM): поведение редактора байт-в-байт прежнее (AC-4).
 *
 * Point маркирующих команд экран считает из markState VM (находка 3 спайка
 * T-361: при активном mark selection.start — mark-сторона региона, не point);
 * fan-out-команды исполняются от внутреннего point VM.
 */
class McBinding(
    val state: StateFlow<McUiState>,
    /** `mc/edit-lines`: курсоры на строках региона (mark обязателен). */
    val editLines: (point: Int) -> Boolean,
    /** `mc/mark-next-like-this`: регион master или тач-выделение поля. */
    val markNext: (point: Int, touchRegion: String?) -> Boolean,
    val markPrevious: (point: Int, touchRegion: String?) -> Boolean,
    val markAll: (point: Int, touchRegion: String?) -> Boolean,
    /** Только M-x: курсор на следующей/предыдущей строке (без региона). */
    val markNextLines: (point: Int) -> Boolean,
    val markPreviousLines: (point: Int) -> Boolean,
    /** Двухступенчатый `C-g`: снять mark'и → выход (без mark'ов — сразу). */
    val keyboardQuit: () -> Boolean,
    /** `RET`/M-x: выход; вне mc — no-op + подсказка (m-7 ревью). */
    val toggleMode: () -> Boolean,
    /** Fan-out движение (whitelist FR-7); возвращает новый point master. */
    val move: (EmacsMotion.Command, viewportLines: Int, source: String) -> Int?,
    /** `C-SPC` fan-out (S-059 FR-2 независимо на каждом курсоре). */
    val setMark: () -> Boolean,
    /** `M-w`: join регионов через `\n` одной записью; `null` — нет mark'ов. */
    val killRingSave: () -> String?,
    /** `C-y` fan-out (interprogram-paste — системный буфер). */
    val yank: (interprogramPaste: String?) -> Region?,
    /** `M-y` fan-out: якорь point − длина последнего yank. */
    val yankPop: () -> Region?,
    /** Fan-out вставки строки (self-insert/C-j через клавишу). */
    val insert: (text: String) -> Boolean,
    val newline: () -> Boolean,
    val deleteBackward: () -> Boolean,
    val deleteForward: () -> Boolean,
    /** IME-адаптер: классифицированный diff в абсолютных offset'ах. */
    val imeEdit: (McImeEdit) -> Boolean,
    /** Lifecycle-выход: смена экрана/буфера (FR-6). */
    val exit: () -> Unit,
)