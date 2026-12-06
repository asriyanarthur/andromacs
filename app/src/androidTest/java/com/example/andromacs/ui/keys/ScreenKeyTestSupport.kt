@file:OptIn(ExperimentalTestApi::class)

package com.example.andromacs.ui.keys

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput

/**
 * Аппаратная клавиша экранного слоя read-only поверхности (S-058, T-310/T-311):
 * `Ctrl`/`Alt` + [key] приходят в скрытое поле IME-хоста — тот же путь, что у
 * реальной клавиатуры и у Unexpected Keyboard (комбинации идут key-событиями).
 */
fun ComposeContentTestRule.pressScreenKey(
    key: Key,
    ctrl: Boolean = false,
    alt: Boolean = false,
    shift: Boolean = false,
) {
    onNodeWithTag("emacs-ime-field", useUnmergedTree = true).performKeyInput {
        if (ctrl) keyDown(Key.CtrlLeft)
        if (alt) keyDown(Key.AltLeft)
        if (shift) keyDown(Key.ShiftLeft)
        keyDown(key)
        keyUp(key)
        if (shift) keyUp(Key.ShiftLeft)
        if (alt) keyUp(Key.AltLeft)
        if (ctrl) keyUp(Key.CtrlLeft)
    }
    waitForIdle()
}

/**
 * Фокус скрытому полю IME-хоста — как тап по контенту (S-058 FR-2): до этого
 * клавиши идут мимо слоя (у поля нет фокуса — нет и слушателя на пути события).
 */
fun ComposeContentTestRule.focusScreenKeys() {
    onNodeWithTag("emacs-ime-field", useUnmergedTree = true).performClick()
    waitForIdle()
}

/** Позиция вертикального скролла узла с тегом [tag] (ось `LazyColumn`/`verticalScroll`). */
fun ComposeContentTestRule.verticalScrollValue(tag: String): Float =
    onNodeWithTag(tag, useUnmergedTree = true)
        .fetchSemanticsNode()
        .config[SemanticsProperties.VerticalScrollAxisRange]
        .value()

/** Позиция вертикального скролла единственного вертикально-скроллируемого узла экрана. */
fun ComposeContentTestRule.singleVerticalScrollValue(): Float =
    onNode(
        SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange),
        useUnmergedTree = true,
    )
        .fetchSemanticsNode()
        .config[SemanticsProperties.VerticalScrollAxisRange]
        .value()
