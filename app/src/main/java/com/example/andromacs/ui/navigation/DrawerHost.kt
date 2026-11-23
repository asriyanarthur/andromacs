package com.example.andromacs.ui.navigation

import android.content.res.Configuration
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

/**
 * `true` when the drawer must be permanent: the Material3 "expanded" width
 * class **in portrait only** (S-020 FR-A6/OQ-038; amend S-043 FR-2, T-252).
 *
 * Landscape phones are 800–900 dp wide, so a width-only rule froze the panel
 * open on every landscape screen. Landscape (phone **and** tablet) always gets
 * the modal drawer — hamburger/edge swipe open it, Back/tap-outside close it,
 * exactly like portrait. Pure function so the rule is covered by a JVM test.
 */
fun isExpandedDrawer(widthDp: Int, orientation: Int): Boolean =
    orientation == Configuration.ORIENTATION_PORTRAIT &&
        widthDp >= EXPANDED_DRAWER_MIN_WIDTH_DP

/** Reads the current configuration; recomposes on rotation (T-252). */
@Composable
fun isExpandedDrawer(): Boolean {
    val configuration = LocalConfiguration.current
    return isExpandedDrawer(configuration.screenWidthDp, configuration.orientation)
}

/**
 * Host of the file drawer (S-020 FR-A1/FR-A5/FR-A6, T-114; S-022 FR-C).
 *
 * Narrow screens get a [ModalNavigationDrawer] (hamburger or an edge swipe);
 * wide **portrait** screens get a [PermanentNavigationDrawer] (T-252: every
 * landscape layout stays modal). The state is hoisted by the caller so it is
 * shared by every drawer-enabled screen.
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
