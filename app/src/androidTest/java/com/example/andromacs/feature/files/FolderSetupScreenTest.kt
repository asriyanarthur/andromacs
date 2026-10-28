package com.example.andromacs

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.andromacs.app.BuildInfo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented smoke test (emulator/device only): the app launches and shows
 * the M0 bootstrap screen. See docs/13-testing-strategy.md — instrumented
 * tests are a skeleton at M0 and become mandatory for UI flows from M1 on.
 */
@RunWith(AndroidJUnit4::class)
class MainActivityBootstrapTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun bootstrapScreen_isShown_onLaunch() {
        composeRule.onNodeWithText(BuildInfo.BOOTSTRAP_MESSAGE).assertIsDisplayed()
    }
}
