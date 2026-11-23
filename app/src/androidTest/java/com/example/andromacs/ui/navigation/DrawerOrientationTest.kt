package com.example.andromacs.ui.navigation

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.andromacs.ui.theme.AndromacsTheme
import kotlinx.coroutines.launch
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Orientation rule of the file drawer (T-252, S-043 FR-2; amends S-020
 * FR-A6/OQ-038): the drawer is permanent only on an expanded-width **portrait**
 * screen; every landscape layout renders the modal drawer (hamburger/edge swipe
 * opens it).
 *
 * The configuration is provided through [LocalConfiguration] instead of
 * rotating the device: the assertion targets the production rule + host, and
 * the check stays deterministic regardless of the device orientation. A real
 * rotation of the installed app is verified separately (visual sanity, T-252).
 */
@RunWith(AndroidJUnit4::class)
class DrawerOrientationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun setHost(widthDp: Int, orientation: Int) {
        composeRule.setContent {
            val configuration = Configuration(LocalConfiguration.current).apply {
                screenWidthDp = widthDp
                this.orientation = orientation
            }
            CompositionLocalProvider(LocalConfiguration provides configuration) {
                AndromacsTheme {
                    val drawerState = rememberDrawerState(DrawerValue.Closed)
                    val scope = rememberCoroutineScope()
                    // `expanded` stays the production default (isExpandedDrawer()).
                    DrawerHost(
                        drawerState = drawerState,
                        drawerContent = {
                            // Sized content: a zero-size node is «not displayed»
                            // in both layouts and would make the check vacuous.
                            Text(
                                text = "drawer",
                                modifier = Modifier.testTag("drawer-panel"),
                            )
                        },
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            TextButton(
                                onClick = { scope.launch { drawerState.open() } },
                                modifier = Modifier.testTag("drawer-open"),
                            ) {
                                Text("☰")
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    fun widePortrait_isPermanent() {
        setHost(widthDp = 1000, orientation = Configuration.ORIENTATION_PORTRAIT)
        composeRule.onNodeWithTag("drawer-panel").assertIsDisplayed()
    }

    @Test
    fun wideLandscape_isModal_andOpensFromTheHamburger() {
        setHost(widthDp = 1000, orientation = Configuration.ORIENTATION_LANDSCAPE)
        composeRule.onNodeWithTag("drawer-panel").assertIsNotDisplayed()

        composeRule.onNodeWithTag("drawer-open").performClick()

        composeRule.onNodeWithTag("drawer-panel").assertIsDisplayed()
    }

    @Test
    fun landscapePhoneExpandedWidth_isModal() {
        // A landscape phone (Pixel-class, 891 dp wide) used to freeze permanent.
        setHost(widthDp = 891, orientation = Configuration.ORIENTATION_LANDSCAPE)
        composeRule.onNodeWithTag("drawer-panel").assertIsNotDisplayed()
    }

    @Test
    fun narrowPortrait_isModal() {
        setHost(widthDp = 411, orientation = Configuration.ORIENTATION_PORTRAIT)
        composeRule.onNodeWithTag("drawer-panel").assertIsNotDisplayed()
    }
}
