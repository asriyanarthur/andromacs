package com.example.andromacs.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.PermanentDrawerSheet
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalConfiguration
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.feature.files.DrawerBackPolicy
import kotlinx.coroutines.launch

/** Material3 "expanded" width class (S-020 FR-A6/OQ-038). */
const val EXPANDED_DRAWER_MIN_WIDTH_DP = 840

/** `true` when the drawer must be permanent (≥ 840 dp, S-020 FR-A6). */
@Composable
fun isExpandedDrawer(): Boolean =
    LocalConfiguration.current.screenWidthDp >= EXPANDED_DRAWER_MIN_WIDTH_DP

/**
 * Host of the file drawer (S-020 FR-A1/FR-A5/FR-A6, T-114).
 *
 * Narrow screens get a [ModalNavigationDrawer] (hamburger or an edge swipe);
 * wide screens get a [PermanentNavigationDrawer]. The state is hoisted by the
 * caller so it is shared by every drawer-enabled screen.
 *
 * The drawer's own [BackHandler] is registered *after* [content], so an open
 * drawer consumes "Back" before the outline's narrowing/leave handlers
 * (FR-A5): the drawer closes, the file stays open and narrowing is untouched.
 *
 * Every open/close transition is logged (`ui.drawer.open`/`ui.drawer.close`,
 * FR-B9); file contents are never logged (ADR-0013). Programmatic transitions
 * are logged by the caller (`MainActivity`); a gesture-driven close through
 * "Back" is logged here.
 */
@Composable
fun DrawerHost(
    drawerState: DrawerState,
    drawerContent: @Composable ColumnScope.() -> Unit,
    expanded: Boolean = isExpandedDrawer(),
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()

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
            BackHandler(
                enabled = DrawerBackPolicy.drawerHandlesBack(
                    drawerOpen = drawerState.targetValue == DrawerValue.Open,
                ),
            ) {
                AppLog.event("ui.drawer.close")
                scope.launch { drawerState.close() }
            }
        }
    }
}
