package com.example.andromacs.feature.editor

import androidx.compose.ui.text.input.TextFieldValue

/**
 * IME-diff классификатор mc-режима (S-064 FR-4, T-364; вердикт спайка T-361
 * OQ-S064-2). Чистая функция над [TextFieldValue] в координатах ПОЛЯ (окна):
 * общий префикс/суффикс → операция в master.Composition и правки не у курсора
 * — [McImeDiff.Other] (адаптер решает фолбэк только master, M-4 ревью).
 * Абсолютные LF-offset'ы — маппинг [toAbsolute] (T-157/T-158).
 */
sealed interface McImeDiff {
    /** Вставка [text] (символ/строка) в позицию [at]. */
    data class Insert(val at: Int, val text: String) : McImeDiff

    /** Удаление [count] символов ПЕРЕД позицией [at] (Backspace). */
    data class DeleteBackward(val at: Int, val count: Int) : McImeDiff

    /** Удаление [count] символов ПОСЛЕ позиции [at] (forward-delete). */
    data class DeleteForward(val at: Int, val count: Int) : McImeDiff

    /** Замена региона [start]..[end] на [text] (регион master). */
    data class Replace(val start: Int, val end: Int, val text: String) : McImeDiff

    /** Неклассифицируемый diff — фолбэк только master (M-4); несёт диапазон. */
    data class Other(val start: Int, val end: Int, val text: String) : McImeDiff

    /** Текст не изменился (selection-only эхо / отмена композиции). */
    object NoChange : McImeDiff
}

/**
 * Классификация одного `onValueChange` (до `submitText`). [old] — текст поля
 * ДО коммита (при композиции — baseline до её начала), [new] — коммит.
 */
fun classifyMcImeDiff(old: TextFieldValue, new: TextFieldValue): McImeDiff {
    val a = old.text
    val b = new.text
    if (a == b) return McImeDiff.NoChange
    val oldMid: String
    val newMid: String
    val p: Int
    if (old.composition != null || new.composition != null) {
        // Защита: адаптер классифицирует по baseline (composition == null);
        // сюда композиция не доходит — фолбэк диапазоном изменения.
        var prefix = 0
        val minLen = minOf(a.length, b.length)
        while (prefix < minLen && a[prefix] == b[prefix]) prefix++
        var suffix = 0
        while (suffix < minLen - prefix && a[a.length - 1 - suffix] == b[b.length - 1 - suffix]) suffix++
        p = prefix
        oldMid = a.substring(prefix, a.length - suffix)
        newMid = b.substring(prefix, b.length - suffix)
        return McImeDiff.Other(p, p + oldMid.length, newMid)
    }
    var prefix = 0
    val minLen = minOf(a.length, b.length)
    while (prefix < minLen && a[prefix] == b[prefix]) prefix++
    var suffix = 0
    while (suffix < minLen - prefix && a[a.length - 1 - suffix] == b[b.length - 1 - suffix]) suffix++
    p = prefix
    oldMid = a.substring(prefix, a.length - suffix)
    newMid = b.substring(prefix, b.length - suffix)
    val sel = old.selection
    return when {
        oldMid.isEmpty() && newMid.isNotEmpty() -> McImeDiff.Insert(p, newMid)
        // Регион master (тач/Mark) заменён или удалён — в т.ч. Backspace по
        // региону (newMid == ""): fan-out заменяет/удаляет регионы курсоров.
        !sel.collapsed && sel.min == p && sel.max == p + oldMid.length ->
            McImeDiff.Replace(p, p + oldMid.length, newMid)
        oldMid.isNotEmpty() && newMid.isEmpty() -> when {
            sel.collapsed && sel.start == p + oldMid.length ->
                McImeDiff.DeleteBackward(p + oldMid.length, oldMid.length)
            sel.collapsed && sel.start == p ->
                McImeDiff.DeleteForward(p, oldMid.length)
            else -> McImeDiff.Other(p, p + oldMid.length, "")
        }
        else -> McImeDiff.Other(p, p + oldMid.length, newMid)
    }
}

/** Операция IME в АБСОЛЮТНЫХ LF-offset'ах (вход VM, S-064 FR-4/M-5). */
sealed interface McImeEdit {
    data class Insert(val at: Int, val text: String) : McImeEdit
    data class DeleteBackward(val at: Int, val count: Int) : McImeEdit
    data class DeleteForward(val at: Int, val count: Int) : McImeEdit
    data class Replace(val start: Int, val end: Int, val text: String) : McImeEdit

    /** Фолбэк M-4: одна операция модели в месте diff, без fan-out. */
    data class Fallback(val start: Int, val end: Int, val text: String) : McImeEdit
}

/** Локальный diff → абсолютные offset'ы; `null` — текст не менялся. */
fun McImeDiff.toAbsolute(origin: Int): McImeEdit? = when (this) {
    is McImeDiff.Insert -> McImeEdit.Insert(origin + at, text)
    is McImeDiff.DeleteBackward -> McImeEdit.DeleteBackward(origin + at, count)
    is McImeDiff.DeleteForward -> McImeEdit.DeleteForward(origin + at, count)
    is McImeDiff.Replace -> McImeEdit.Replace(origin + start, origin + end, text)
    is McImeDiff.Other -> McImeEdit.Fallback(origin + start, origin + end, text)
    McImeDiff.NoChange -> null
}