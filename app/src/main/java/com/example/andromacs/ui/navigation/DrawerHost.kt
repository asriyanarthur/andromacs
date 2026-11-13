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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalConfiguration
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.feature.files.DrawerBackPolicy
import kotlinx.coroutines.launch

/** Material3 "expanded" width class (S-020 FR-A6/OQ-038). */
const val EXPANDED_DRAWER_MIN_WIDTH_DP = 840

/**
 * `true`, когда панель слева открыта.
 *
 * Экраны, у которых есть панель (outline, agenda, поиск), не обрабатывают
 * системную «Назад», пока панель открыта: «Назад» закрывает панель и только
 * потом снимает сужение или выходит из файла (S-020 FR-A5, S-019 FR-7).
 *
 * Порядок обработчиков «Назад» в Compose определяется порядком их
 * регистрации, а он меняется при смене экрана, поэтому приоритет задан явно,
 * а не «повезло, что панель собрана позже».
 */
val LocalDrawerOpen = compositionLocalOf { false }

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
 * The drawer consumes the system "Back" **before** the screen handlers
 * (FR-A5): an open drawer is closed first, the opened file and its narrowing
 * stay untouched. The screens learn that the drawer is open through
 * [LocalDrawerOpen] and step aside (see its doc).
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
    val drawerOpen = drawerState.targetValue == DrawerValue.Open

    CompositionLocalProvider(LocalDrawerOpen provides drawerOpen) {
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
                    enabled = DrawerBackPolicy.drawerHandlesBack(drawerOpen = drawerOpen),
                ) {
                    AppLog.event("ui.drawer.close")
                    scope.launch { drawerState.close() }
                }
            }
        }
    }
}
