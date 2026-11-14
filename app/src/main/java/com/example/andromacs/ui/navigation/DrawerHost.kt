package com.example.andromacs.ui.navigation

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.DrawerState
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.PermanentDrawerSheet
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration

/** Material3 "expanded" width class (S-020 FR-A6/OQ-038). */
const val EXPANDED_DRAWER_MIN_WIDTH_DP = 840

/** `true` when the drawer must be permanent (≥ 840 dp, S-020 FR-A6). */
@Composable
fun isExpandedDrawer(): Boolean =
    LocalConfiguration.current.screenWidthDp >= EXPANDED_DRAWER_MIN_WIDTH_DP

/**
 * Host of the file drawer (S-020 FR-A1/FR-A5/FR-A6, T-114; S-022 FR-C).
 *
 * Narrow screens get a [ModalNavigationDrawer] (hamburger or an edge swipe);
 * wide screens get a [PermanentNavigationDrawer]. The state is hoisted by the
 * caller so it is shared by every drawer-enabled screen.
 *
 * The drawer no longer installs its own "Back" handler: the single dispatcher
 * in the root (`NavigationBackHandler`, S-026 FR-3) closes an open drawer
 * before the screen-level handling, so the opened file and its narrowing stay
 * untouched (FR-A5).
 */
@Composable
fun DrawerHost(
    drawerState: DrawerState,
    drawerContent: @Composable ColumnScope.() -> Unit,
    expanded: Boolean = isExpandedDrawer(),
    content: @Composable () -> Unit,
) {
    if (expanded) {
        PermanentNavigationDrawer(
            drawerContent = { PermanentDrawerSheet { drawerContent() } },
        ) {
            content()
        }
    } else {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = { ModalDrawerSheet { drawerContent() } },
        ) {
            content()
        }
    }
}
