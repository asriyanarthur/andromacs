package com.example.andromacs.feature.buffer

import com.example.andromacs.ui.navigation.HomeScreen
import com.example.andromacs.ui.navigation.NavState
import com.example.andromacs.ui.navigation.Screen

/**
 * Pure navigation rules of buffer switching/kill (S-041 FR-B3/B4, T-238).
 * AppRoot dispatches through these; JVM-tested without Compose.
 */
object BufferNavigation {

    /** The screen a buffer opens in — its last view (FR-B3); `*Occur*` opens
     * the occur screen (FR-B3, T-239), `*Clocktable*` the clocktable screen
     * (S-045 FR-C2.2, T-258). */
    fun screenOf(entry: BufferEntry): Screen =
        when {
            entry.path == BufferListModel.OCCUR_PATH -> Screen.Occur
            entry.path == BufferListModel.CLOCKTABLE_PATH -> Screen.Clocktable
            entry.lastView == BufferView.EDITOR -> Screen.Editor(entry.path)
            else -> Screen.Outline(entry.path)
        }

    /**
     * FR-B3 (ред. M54 dogfood, T-242): switch to [entry] — REPLACE the top on a
     * buffer screen (Emacs switch-to-buffer substitutes the window content, the
     * stack does not grow), PUSH from any other screen (agenda/search/…).
     * `*Occur*`/`*Clocktable*` are buffer screens too: their snapshots live in
     * the registry, so replacing the top never loses the results.
     */
    fun switchTo(navState: NavState, entry: BufferEntry): NavState {
        val target = screenOf(entry)
        val top = navState.top
        return if (top is Screen.Outline || top is Screen.Editor ||
            top is Screen.Occur || top is Screen.Clocktable
        ) {
            navState.replace(target)
        } else {
            navState.push(target)
        }
    }

    /**
     * FR-B4: navigation after killing [path]. When the killed buffer was the
     * current file screen, switch to the next MRU file buffer of [remaining]
     * (the post-kill registry list; special slots are skipped) — or go HOME
     * when no buffer is left. Killing a non-current buffer keeps the stack.
     */
    fun afterKill(
        navState: NavState,
        path: String,
        remaining: List<BufferEntry>,
        home: HomeScreen,
    ): NavState {
        // S-041 FR-O5 (T-239): killing `*Occur*` while its screen is on top
        // pops to the previous screen — no MRU switch (the slot is special).
        // S-045 FR-C2.2 (T-258): `*Clocktable*` follows the same rule.
        if (path == BufferListModel.OCCUR_PATH) {
            return if (navState.top is Screen.Occur) navState.pop() else navState
        }
        if (path == BufferListModel.CLOCKTABLE_PATH) {
            return if (navState.top is Screen.Clocktable) navState.pop() else navState
        }
        val top = navState.top
        val wasCurrent = (top is Screen.Outline && top.path == path) ||
            (top is Screen.Editor && top.path == path)
        if (!wasCurrent) return navState
        val next = remaining.firstOrNull { !BufferListModel.isSpecial(it.path) }
            ?: return NavState.initial(home)
        return switchTo(navState, next)
    }
}