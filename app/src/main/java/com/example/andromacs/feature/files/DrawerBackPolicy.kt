package com.example.andromacs.feature.files

/**
 * Which handler takes the system "Back" press (S-020 FR-A5, T-114).
 *
 * The drawer has the highest priority: an open drawer is closed first, the
 * opened file and its narrowing stay untouched. The next press cancels the
 * outline narrowing (S-019 FR-7), and only then the file is left.
 */
enum class DrawerBackAction {
    CLOSE_DRAWER,
    CANCEL_NARROWING,
    LEAVE_FILE,
}

object DrawerBackPolicy {

    fun resolve(drawerOpen: Boolean, narrowingActive: Boolean): DrawerBackAction = when {
        drawerOpen -> DrawerBackAction.CLOSE_DRAWER
        narrowingActive -> DrawerBackAction.CANCEL_NARROWING
        else -> DrawerBackAction.LEAVE_FILE
    }

    /** `true` while the drawer must consume "Back" before any screen handler. */
    fun drawerHandlesBack(drawerOpen: Boolean): Boolean =
        resolve(drawerOpen, narrowingActive = false) == DrawerBackAction.CLOSE_DRAWER
}
