package com.example.andromacs.ui.keys

import androidx.compose.ui.input.key.Key
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests of the shared Emacs screen-key resolver (S-058 AC-1, T-310): the
 * same key resolves to the same command on every surface, panels keep only the
 * screen-level keys, dialogs own the keyboard, and both the physical and the
 * IME-character paths work.
 */
class EmacsScreenKeyTest {

    private fun ctx(
        surface: ScreenSurface = ScreenSurface.OUTLINE,
        contentFocused: Boolean = true,
        panelOpen: Boolean = false,
        dialogOpen: Boolean = false,
    ) = KeyContext(surface, contentFocused, panelOpen, dialogOpen)

    private fun resolve(
        key: Key? = null,
        char: Char? = null,
        shift: Boolean = false,
        ctrl: Boolean = false,
        alt: Boolean = false,
        context: KeyContext = ctx(),
    ) = EmacsScreenKeys.resolve(key, char, shift, ctrl, alt, context)

    // --- Alt+x opens M-x on every surface (AC-1) ---------------------------

    @Test
    fun altXResolvesToMxOnEverySurface() {
        for (surface in ScreenSurface.entries) {
            assertEquals(
                "Alt+x must open M-x on $surface",
                EmacsScreenKey.MX,
                resolve(key = Key.X, alt = true, context = ctx(surface)),
            )
            // The IME character path (Alt is reported by the keyboard, the
            // character is committed by the input method).
            assertEquals(
                EmacsScreenKey.MX,
                resolve(char = 'x', alt = true, context = ctx(surface)),
            )
        }
    }

    @Test
    fun ctrlDecidesPagesOnBothPaths() {
        assertEquals(EmacsScreenKey.PAGE_DOWN, resolve(key = Key.V, ctrl = true))
        assertEquals(EmacsScreenKey.PAGE_UP, resolve(key = Key.V, alt = true))
    }

    @Test
    fun plainVAndPlainXStayNull() {
        // With no modifier the character goes to whatever input field is there.
        assertNull(resolve(key = Key.V))
        assertNull(resolve(key = Key.X))
        assertNull(resolve(char = 'v'))
        assertNull(resolve(char = 'x'))
    }

    @Test
    fun ctrlWinsOverAlt() {
        assertEquals(
            EmacsScreenKey.PAGE_DOWN,
            resolve(key = Key.V, ctrl = true, alt = true),
        )
    }

    // --- isearch / quit (FR-5) ---------------------------------------------

    @Test
    fun ctrlSRAndGResolveOnBothPaths() {
        assertEquals(EmacsScreenKey.ISEARCH_FORWARD, resolve(key = Key.S, ctrl = true))
        assertEquals(EmacsScreenKey.ISEARCH_BACKWARD, resolve(key = Key.R, ctrl = true))
        assertEquals(EmacsScreenKey.KEYBOARD_QUIT, resolve(key = Key.G, ctrl = true))
        assertEquals(EmacsScreenKey.ISEARCH_FORWARD, resolve(char = 's', ctrl = true))
        assertEquals(EmacsScreenKey.ISEARCH_BACKWARD, resolve(char = 'r', ctrl = true))
        assertEquals(EmacsScreenKey.KEYBOARD_QUIT, resolve(char = 'g', ctrl = true))
    }

    // --- panel ownership (FR-7) --------------------------------------------

    @Test
    fun panelKeepsOnlyScreenLevelKeys() {
        val panel = ctx(panelOpen = true, contentFocused = false)
        // Pages / M-x are inert while a panel owns the keyboard...
        assertNull(resolve(key = Key.V, ctrl = true, context = panel))
        assertNull(resolve(key = Key.X, alt = true, context = panel))
        // ...but the find keys still drive the panel (next/previous match).
        assertEquals(
            EmacsScreenKey.ISEARCH_FORWARD,
            resolve(key = Key.S, ctrl = true, context = panel),
        )
        assertEquals(
            EmacsScreenKey.KEYBOARD_QUIT,
            resolve(key = Key.G, ctrl = true, context = panel),
        )
    }

    @Test
    fun dialogOwnsTheKeyboardCompletely() {
        val dialog = ctx(dialogOpen = true)
        assertNull(resolve(key = Key.V, ctrl = true, context = dialog))
        assertNull(resolve(key = Key.S, ctrl = true, context = dialog))
        assertNull(resolve(key = Key.G, ctrl = true, context = dialog))
        assertNull(resolve(key = Key.X, alt = true, context = dialog))
    }

    // --- helper predicates --------------------------------------------------

    @Test
    fun screenLevelAtPanelCoversFindAndQuitOnly() {
        assertTrue(EmacsScreenKeys.isScreenLevelAtPanel(EmacsScreenKey.ISEARCH_FORWARD))
        assertTrue(EmacsScreenKeys.isScreenLevelAtPanel(EmacsScreenKey.ISEARCH_BACKWARD))
        assertTrue(EmacsScreenKeys.isScreenLevelAtPanel(EmacsScreenKey.KEYBOARD_QUIT))
        assertFalse(EmacsScreenKeys.isScreenLevelAtPanel(EmacsScreenKey.PAGE_DOWN))
        assertFalse(EmacsScreenKeys.isScreenLevelAtPanel(EmacsScreenKey.MX))
    }

    @Test
    fun contentFocusIsRequiredByPagesAndMx() {
        assertTrue(EmacsScreenKeys.requiresContentFocus(EmacsScreenKey.PAGE_DOWN))
        assertTrue(EmacsScreenKeys.requiresContentFocus(EmacsScreenKey.PAGE_UP))
        assertTrue(EmacsScreenKeys.requiresContentFocus(EmacsScreenKey.MX))
        assertFalse(EmacsScreenKeys.requiresContentFocus(EmacsScreenKey.ISEARCH_FORWARD))
        assertFalse(EmacsScreenKeys.requiresContentFocus(EmacsScreenKey.KEYBOARD_QUIT))
    }

    @Test
    fun journalNamesAreEmacsCommandNames() {
        assertEquals("execute-extended-command", EmacsScreenKey.MX.logName)
        assertEquals("scroll-up-command", EmacsScreenKey.PAGE_DOWN.logName)
        assertEquals("scroll-down-command", EmacsScreenKey.PAGE_UP.logName)
        assertEquals("isearch-forward", EmacsScreenKey.ISEARCH_FORWARD.logName)
        assertEquals("keyboard-quit", EmacsScreenKey.KEYBOARD_QUIT.logName)
        assertEquals(7, ScreenSurface.entries.size)
    }
}
