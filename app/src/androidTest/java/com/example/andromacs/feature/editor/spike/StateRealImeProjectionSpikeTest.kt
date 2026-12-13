package com.example.andromacs.feature.editor.spike

import android.app.Instrumentation
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.Settings
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.DeleteGesture
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.HandwritingGesture
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InsertGesture
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextRange
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StateRealImeProjectionSpikeTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation: Instrumentation = InstrumentationRegistry.getInstrumentation()
    private val automation = instrumentation.getUiAutomation(
        android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES,
    )
    private lateinit var controller: StateVisibleProjectionSpikeController
    private var previousAccessibilityServices: String? = null
    private var accessibilityWasEnabled = false
    private var previousInputMethodSubtype: Int? = null

    @After
    fun restoreSystemInput() {
        runCatching {
            if (previousAccessibilityServices != null) {
                val previous = previousAccessibilityServices!!.trim('"')
                if (previous.isBlank()) {
                    shell("settings delete secure enabled_accessibility_services")
                } else {
                    shell("settings put secure enabled_accessibility_services $previous")
                }
                shell("settings put secure accessibility_enabled ${if (accessibilityWasEnabled) 1 else 0}")
            }
            shell("ime set $GBOARD")
            previousInputMethodSubtype?.let {
                shell("settings put secure selected_input_method_subtype $it")
            }
            // Do not leak the Korean composing subtype into legacy or subsequent spike classes.
            shell("settings put secure selected_input_method_subtype $GBOARD_ENGLISH_SUBTYPE")
            val imm = composeRule.activity.getSystemService(InputMethodManager::class.java)
            composeRule.runOnUiThread {
                composeRule.activity.currentFocus?.clearFocus()
                imm.hideSoftInputFromWindow(composeRule.activity.window.decorView.windowToken, 0)
            }
            composeRule.waitForIdle()
            automation.waitForIdle(100, 2000)
        }
    }

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command))
            .use { it.bufferedReader().readText() }

    private fun showAndFocus(selection: Int = 8): InputConnection {
        val accessibilityInfo = automation.serviceInfo
        accessibilityInfo.flags = accessibilityInfo.flags or
            android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
            android.accessibilityservice.AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
        automation.setServiceInfo(accessibilityInfo)
        dismissPermissionPrompt()
        controller = StateVisibleProjectionSpikeController(
            initialSource = "* Head\nSECRET\nbody\n* Tail\n",
            initialRanges = listOf(0 to 7, 14 to 26),
        )
        composeRule.setContent { StateVisibleProjectionSpikeContent(controller) }
        dismissPermissionPrompt()
        composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).performClick()
        composeRule.waitForIdle()
        val connection = composeRule.runOnUiThread {
            val view = composeRule.activity.currentFocus
                ?: composeRule.activity.window.decorView.findFocus()
            val created = view?.onCreateInputConnection(EditorInfo())
            assertNotNull(created)
            created!!
        }
        composeRule.runOnUiThread {
            connection.setSelection(selection, selection)
            controller.syncPublicState()
            val imm = composeRule.activity.getSystemService(InputMethodManager::class.java)
            composeRule.activity.currentFocus?.let {
                imm.showSoftInput(it, InputMethodManager.SHOW_IMPLICIT)
            }
        }
        composeRule.waitForIdle()
        dismissPermissionPrompt()
        return connection
    }

    private fun dismissPermissionPrompt() {
        val deny = allAccessibilityNodes().firstOrNull { node ->
            val text = node.text?.toString()?.lowercase()
            text == "don’t allow" || text == "don't allow"
        }
        if (deny != null) {
            clickNode(deny)
            automation.waitForIdle(100, 2000)
        }
    }

    private fun setIme(id: String) {
        if (previousInputMethodSubtype == null) {
            previousInputMethodSubtype = Settings.Secure.getInt(
                composeRule.activity.contentResolver,
                "selected_input_method_subtype",
                -1,
            )
        }
        shell("ime enable $id")
        shell("ime set $id")
        assertEquals(id, Settings.Secure.getString(composeRule.activity.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD))
    }

    private fun setGboardEnglish() {
        setIme(GBOARD)
        shell("settings put secure selected_input_method_subtype $GBOARD_ENGLISH_SUBTYPE")
    }

    private fun setGboardKorean() {
        setGboardEnglish()
        val subtype = installedGboardKoreanSubtype() ?: installGboardKoreanThroughSettings()
        shell("ime set $GBOARD")
        shell("settings put secure selected_input_method_subtype $subtype")
    }

    private fun installedGboardKoreanSubtype(): Int? {
        val enabled = shell("dumpsys input_method").lines().firstOrNull { line ->
            line.contains("mSubtypeNameOverride=한국어") && line.contains("mSubtypeLocale=ko_KR")
        } ?: return null
        return Regex("mSubtypeId=(-?\\d+)").find(enabled)?.groupValues?.get(1)?.toInt()
    }

    /** Idempotent one-time provisioning on the disposable test AVD; no project dependency. */
    private fun installGboardKoreanThroughSettings(): Int {
        val info = automation.serviceInfo
        info.flags = info.flags or
            android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
            android.accessibilityservice.AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
        automation.setServiceInfo(info)
        // Fresh Korean setup downloads its HMM pack asynchronously; clear stale pack logs so
        // readiness below belongs to this provisioning run, not an earlier keyboard session.
        shell("logcat -c")
        shell("am start -n $GBOARD_SETTINGS")
        clickNode(waitForKey("Languages"))
        clickNode(waitForKey("Add keyboard"))
        clickNode(waitForKey("Search language"))
        shell("input text Korean")
        clickNode(waitForKey("한국어"))
        clickNode(waitForKey("Done"))
        val deadline = SystemClock.elapsedRealtime() + 5000
        while (SystemClock.elapsedRealtime() < deadline) {
            installedGboardKoreanSubtype()?.let { subtype ->
                waitForKoreanInputPack()
                // Done returns to Languages; two backs restore this test's activity, not finish it.
                shell("input keyevent KEYCODE_BACK")
                SystemClock.sleep(200)
                shell("input keyevent KEYCODE_BACK")
                SystemClock.sleep(300)
                return subtype
            }
            SystemClock.sleep(50)
        }
        throw AssertionError("Gboard Korean subtype was not enabled through Settings")
    }

    private fun waitForKoreanInputPack() {
        val deadline = SystemClock.elapsedRealtime() + 45_000
        var lastLog = ""
        while (SystemClock.elapsedRealtime() < deadline) {
            lastLog = shell("logcat -d -s HmmDataFacilitator:I SP:I").lines()
                .filter { it.contains("HmmDataFacilitator") || it.contains("hmmdictionary:ko_") }
                .joinToString("\n")
            if (lastLog.contains("Opening pack for language ko")) return
            SystemClock.sleep(100)
        }
        throw AssertionError("Gboard Korean HMM pack was not opened; log=$lastLog")
    }

    private fun enableTalkBack() {
        shell("pm grant com.google.android.marvin.talkback android.permission.POST_NOTIFICATIONS")
        if (previousAccessibilityServices == null) {
            previousAccessibilityServices = Settings.Secure.getString(
                composeRule.activity.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: ""
            accessibilityWasEnabled = Settings.Secure.getInt(
                composeRule.activity.contentResolver,
                Settings.Secure.ACCESSIBILITY_ENABLED,
                0,
            ) == 1
        }
        shell("settings put secure enabled_accessibility_services $TALKBACK")
        shell("settings put secure accessibility_enabled 1")
        val deadline = SystemClock.elapsedRealtime() + 5000
        while (SystemClock.elapsedRealtime() < deadline) {
            val bound = shell("dumpsys accessibility").lines().any {
                it.contains("Bound services:") && it.contains("TalkBack")
            }
            if (bound) return
            SystemClock.sleep(50)
        }
        throw AssertionError("TalkBack service was not bound")
    }

    private fun allAccessibilityNodes(): List<AccessibilityNodeInfo> {
        val result = mutableListOf<AccessibilityNodeInfo>()
        fun walk(node: AccessibilityNodeInfo?) {
            if (node == null) return
            result += node
            for (index in 0 until node.childCount) walk(node.getChild(index))
        }
        automation.windows.forEach { walk(it.root) }
        if (result.isEmpty()) walk(automation.rootInActiveWindow)
        return result
    }

    private fun waitForKey(label: String, vararg aliases: String): AccessibilityNodeInfo {
        val accepted = (listOf(label) + aliases).map { it.lowercase() }.toSet()
        val deadline = SystemClock.elapsedRealtime() + 5000
        while (SystemClock.elapsedRealtime() < deadline) {
            val nodes = allAccessibilityNodes().filter { node ->
                val values = listOfNotNull(node.text?.toString(), node.contentDescription?.toString())
                values.any { it.lowercase() in accepted }
            }
            if (nodes.isNotEmpty()) return nodes.last()
            SystemClock.sleep(50)
        }
        val dump = allAccessibilityNodes().mapNotNull {
            listOfNotNull(it.text, it.contentDescription).joinToString("/").takeIf(String::isNotEmpty)
        }
        val imeState = shell("dumpsys input_method").lines().filter {
            it.contains("mInputShown") || it.contains("mServedView") || it.contains("mCurRootView") ||
                it.contains("mImeWindowVis") || it.contains("mCurrentFocus")
        }
        throw AssertionError("IME key '$label' not found; labels=$dump; ime=$imeState")
    }

    private fun clickNode(node: AccessibilityNodeInfo) {
        var clickable = node
        while (!clickable.isClickable) {
            clickable = clickable.parent ?: break
        }
        if (clickable.isClickable && clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        injectTap(bounds.centerX().toFloat(), bounds.centerY().toFloat())
    }

    private fun tapKeyRaw(label: String, vararg aliases: String) {
        val node = waitForKey(label, *aliases)
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        injectTap(bounds.centerX().toFloat(), bounds.centerY().toFloat())
    }

    private fun injectTap(x: Float, y: Float) {
        val time = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(time, time, MotionEvent.ACTION_DOWN, x, y, 0)
        val up = MotionEvent.obtain(time, time + 30, MotionEvent.ACTION_UP, x, y, 0)
        assertTrue(automation.injectInputEvent(down, true))
        SystemClock.sleep(40)
        assertTrue(automation.injectInputEvent(up, true))
        down.recycle()
        up.recycle()
    }

    private fun clickUnexpectedKeyboardQ() {
        val keyboard = allAccessibilityNodes().firstOrNull { node ->
            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            node.packageName?.toString() == "juloo.keyboard2" &&
                node.className?.toString() == "android.view.View" && bounds.height() > 500
        }
        assertNotNull("Unexpected Keyboard custom view not found", keyboard)
        val keyboardBounds = Rect()
        keyboard!!.getBoundsInScreen(keyboardBounds)
        val back = allAccessibilityNodes().firstOrNull {
            it.contentDescription?.toString() == "Back" &&
                it.packageName?.toString() == "com.android.systemui"
        }
        val navBounds = Rect()
        back?.getBoundsInScreen(navBounds)
        val keyAreaBottom = if (back != null && navBounds.top > keyboardBounds.top) {
            navBounds.top
        } else {
            keyboardBounds.bottom
        }
        val rowHeight = (keyAreaBottom - keyboardBounds.top).toFloat() / 4f
        assertTrue("keyboard=$keyboardBounds bottom=$keyAreaBottom", rowHeight > 0)
        injectTap(keyboardBounds.width() / 20f, keyboardBounds.top + rowHeight / 2f)
    }

    private fun waitForComposition(message: String) {
        val deadline = SystemClock.elapsedRealtime() + 4000
        while (SystemClock.elapsedRealtime() < deadline) {
            composeRule.waitForIdle()
            if (controller.state.composition != null) return
            SystemClock.sleep(50)
        }
        throw AssertionError(
            "$message; source=${controller.source}; state=${controller.state.text}; " +
                "compositionLog=${controller.compositionObservationLog}; callbacks=${controller.callbackLog}",
        )
    }

    private fun unexpectedKeyboardPoint(xUnits: Float, row: Int): PointF {
        val keyboard = allAccessibilityNodes().firstOrNull { node ->
            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            node.packageName?.toString() == "juloo.keyboard2" &&
                node.className?.toString() == "android.view.View" && bounds.height() > 500
        }
        assertNotNull("Unexpected Keyboard custom view not found", keyboard)
        val bounds = Rect()
        keyboard!!.getBoundsInScreen(bounds)
        val back = allAccessibilityNodes().firstOrNull {
            it.contentDescription?.toString() == "Back" &&
                it.packageName?.toString() == "com.android.systemui"
        }
        val navBounds = Rect()
        back?.getBoundsInScreen(navBounds)
        val navInset = composeRule.activity.window.decorView.rootWindowInsets
            ?.getInsets(android.view.WindowInsets.Type.navigationBars())?.bottom ?: 0
        val insetBottom = bounds.bottom - navInset
        val keyAreaBottom = when {
            navInset > 0 && insetBottom > bounds.top -> insetBottom
            back != null && navBounds.top > bounds.top -> navBounds.top
            else -> bounds.bottom
        }
        val rowHeight = (keyAreaBottom - bounds.top).toFloat() / 4f
        return PointF(
            bounds.left + bounds.width() * xUnits / 10f,
            bounds.top + (row + 0.5f) * rowHeight,
        )
    }

    private fun tapUnexpectedKeyboardAt(xUnits: Float, row: Int) {
        val point = unexpectedKeyboardPoint(xUnits, row)
        injectTap(point.x, point.y)
        SystemClock.sleep(200)
        composeRule.waitForIdle()
    }

    private fun swipeUnexpectedKeyboardApostrophe() {
        val start = unexpectedKeyboardPoint(8.0f, 2) // m, apostrophe is its south-west corner.
        // Stay inside the m key, but clear the default corner-swipe threshold
        // decisively: the old 30×30 px diagonal was borderline on a fresh AVD.
        val end = PointF(start.x - 60f, start.y + 60f)
        // Let the platform generate the complete time-separated touchscreen gesture.
        shell(
            "input touchscreen swipe ${start.x.toInt()} ${start.y.toInt()} " +
                "${end.x.toInt()} ${end.y.toInt()} 300",
        )
        SystemClock.sleep(250)
        composeRule.waitForIdle()
    }

    private fun tapUnexpectedCompose() = tapUnexpectedKeyboardAt(7.75f, 3)

    private fun tapUnexpectedE() = tapUnexpectedKeyboardAt(2.5f, 0)

    private fun assertUnexpectedComposePendingWithoutAndroidComposition() {
        assertEquals("* Head\nSECRET\nbody\n* Tail\n", controller.source)
        assertEquals(0, controller.undoCount)
        assertFalse(controller.dirty)
        assertTrue(controller.compositionObservationLog.none { it != null })
    }

    private fun waitForCompositionEnd(message: String) {
        val deadline = SystemClock.elapsedRealtime() + 4000
        while (SystemClock.elapsedRealtime() < deadline) {
            composeRule.waitForIdle()
            if (controller.state.composition == null) return
            SystemClock.sleep(50)
        }
        throw AssertionError("$message; state=${controller.state.text}; log=${controller.compositionObservationLog}")
    }

    private data class KoreanCompositionBaseline(
        val source: String,
        val editCount: Int,
        val undoCount: Int,
        val dirty: Boolean,
    )

    private fun beginKoreanSyllable(): KoreanCompositionBaseline {
        val baseline = KoreanCompositionBaseline(
            controller.source,
            controller.editCount,
            controller.undoCount,
            controller.dirty,
        )
        tapKeyRaw("q", "ㅂ", "비읍")
        waitForComposition("Gboard Korean ㅂ did not start a real composing session")
        assertEquals(baseline.source, controller.source)
        assertEquals(0, controller.undoCount)
        assertFalse(controller.dirty)
        tapKeyRaw("k", "ㅏ", "아")
        composeRule.waitUntil(4000) { controller.state.text.contains("바ody") }
        assertEquals(baseline.source, controller.source)
        assertEquals(baseline.editCount, controller.editCount)
        assertEquals(baseline.undoCount, controller.undoCount)
        assertEquals(baseline.dirty, controller.dirty)
        return baseline
    }

    private fun restoreFoldedBodyAndSelectStart() {
        val bodyStart = controller.source.indexOf("b", 14)
        val tailStart = controller.source.indexOf("* Tail", bodyStart)
        assertTrue(bodyStart >= 14 && tailStart > bodyStart)
        composeRule.runOnUiThread {
            controller.requestVisibility(listOf(0 to 7, bodyStart to tailStart))
            controller.selectVisible(TextRange(8), SpikeAffinity.START)
        }
        composeRule.waitForIdle()
    }

    private fun typeNextLiveKeyAndCommitIfNeeded() {
        tapKeyRaw("z", "ㅋ", "키읔")
        SystemClock.sleep(250)
        composeRule.waitForIdle()
        if (controller.state.composition != null) {
            tapKeyRaw("Space", "스페이스")
            waitForCompositionEnd("next live key did not commit")
        }
        composeRule.waitForIdle()
    }

    @Test
    fun stateGboardRealKey_commitUsesVisibleCoordinates() {
        setGboardEnglish()
        showAndFocus()
        clickNode(waitForKey("q", "q key"))
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbqody\n* Tail\n", controller.source)
        assertTrue(controller.source.contains("SECRET"))
        assertEquals(1, controller.undoCount)
    }

    @Test
    fun stateUnexpectedKeyboardRealKey_commitUsesVisibleCoordinates() {
        setIme(UNEXPECTED)
        showAndFocus()
        clickUnexpectedKeyboardQ()
        composeRule.waitForIdle()
        SystemClock.sleep(250)
        clickUnexpectedKeyboardQ()
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbqqody\n* Tail\n", controller.source)
        assertTrue(controller.source.contains("SECRET"))
        assertEquals(2, controller.undoCount)
        assertTrue(controller.compositionObservationLog.none { it != null })
    }

    @Test
    fun stateUnexpectedKeyboardComposeSequence_commitOnlyPathPreservesHiddenSource() {
        setIme(UNEXPECTED)
        showAndFocus()
        tapUnexpectedCompose()
        assertUnexpectedComposePendingWithoutAndroidComposition()
        tapUnexpectedE()
        assertUnexpectedComposePendingWithoutAndroidComposition()
        swipeUnexpectedKeyboardApostrophe()
        assertEquals("* Head\nSECRET\nbéody\n* Tail\n", controller.source)
        assertEquals(1, controller.undoCount)
        assertTrue(controller.source.contains("SECRET"))
        // UK compose state is internal to the IME and its final result is commitText-only.
        assertTrue(controller.compositionObservationLog.none { it != null })
    }

    @Test
    fun stateUnexpectedKeyboardComposeSequence_cancelMakesNoSourceEdit() {
        setIme(UNEXPECTED)
        showAndFocus()
        tapUnexpectedCompose()
        tapUnexpectedE()
        assertUnexpectedComposePendingWithoutAndroidComposition()
        tapUnexpectedCompose() // Compose pending + Compose cancels the IME-internal sequence.
        assertUnexpectedComposePendingWithoutAndroidComposition()
        clickUnexpectedKeyboardQ()
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbqody\n* Tail\n", controller.source)
        assertEquals(1, controller.undoCount)
        assertTrue(controller.source.contains("SECRET"))
    }

    @Test
    fun stateGboardRealDelete_cancelsLastCommitWithoutHiddenInput() {
        setGboardEnglish()
        showAndFocus()
        clickNode(waitForKey("q"))
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbqody\n* Tail\n", controller.source)
        SystemClock.sleep(150)
        clickNode(waitForKey("Delete", "Backspace"))
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbody\n* Tail\n", controller.source)
        assertFalse(controller.state.text.contains("q"))
        assertTrue(controller.source.contains("SECRET"))
    }

    @Test
    fun stateGboardRealComposing_updatesDeferThenCommitAndRejectLateCandidate() {
        setGboardKorean()
        showAndFocus()
        val late = controller.precomputeCandidate("LATE")
        val baseline = beginKoreanSyllable()
        tapKeyRaw("r", "ㄱ", "기역")
        composeRule.waitUntil(4000) { controller.state.text.contains("박ody") }
        assertEquals(baseline.undoCount, controller.undoCount)
        composeRule.runOnUiThread { controller.requestVisibility(listOf(0 to 7)) }
        assertNotNull(controller.pendingVisibility)
        tapKeyRaw("Space", "스페이스")
        waitForCompositionEnd("Gboard Korean composing commit did not finish")
        SystemClock.sleep(300) // Space may arrive as a second live IME command after composition commit.
        composeRule.waitForIdle()
        val committedVisible = controller.traces.last {
            it.decision == StateSpikeDecision.Accept && it.base.text != it.candidate.text
        }.candidate.text
        assertTrue(committedVisible.contains("박"))
        val expectedCommittedSource = "* Head\nSECRET\n" + committedVisible.substring(7)
        assertEquals(controller.traces.toString(), expectedCommittedSource, controller.source)
        assertEquals(baseline.undoCount + 1, controller.undoCount)
        assertTrue(controller.dirty)
        assertNull(controller.pendingVisibility)
        if (controller.rejectCount == 0) {
            assertEquals("* Head\n", controller.state.text.toString())
        } else {
            assertEquals(1, controller.rejectCount)
            assertEquals(controller.source, controller.state.text.toString())
        }
        assertTrue(controller.compositionObservationLog.any { it != null })
        assertEquals(StateSpikeDecision.RejectStale, controller.deliverPrecomputed(late))
        assertEquals(expectedCommittedSource, controller.source)

        restoreFoldedBodyAndSelectStart()
        val undoBeforeNextKey = controller.undoCount
        typeNextLiveKeyAndCommitIfNeeded()
        assertTrue(controller.source.contains("bㅋ"))
        assertTrue(controller.undoCount > undoBeforeNextKey)
        assertTrue(controller.source.contains("SECRET"))
    }

    @Test
    fun stateGboardRealComposing_cancelRestoresBaseAndAppliesDeferredVisibility() {
        setGboardKorean()
        showAndFocus()
        val late = controller.precomputeCandidate("LATE")
        val baseline = beginKoreanSyllable()
        composeRule.runOnUiThread { controller.requestVisibility(listOf(0 to 7)) }
        assertNotNull(controller.pendingVisibility)
        tapKeyRaw("Delete", "Backspace", "삭제")
        composeRule.waitUntil(4000) {
            controller.state.composition == null || controller.state.text.contains("ㅂody")
        }
        if (controller.state.composition != null) {
            assertTrue(controller.state.text.contains("ㅂody"))
            tapKeyRaw("Delete", "Backspace", "삭제")
        }
        waitForCompositionEnd("Gboard Korean deleting the composing syllable did not cancel it")
        assertEquals(baseline.source, controller.source)
        assertEquals(baseline.editCount, controller.editCount)
        assertEquals(baseline.undoCount, controller.undoCount)
        assertEquals(baseline.dirty, controller.dirty)
        assertNull(controller.pendingVisibility)
        assertEquals("* Head\n", controller.state.text.toString())
        assertTrue(controller.source.contains("SECRET"))
        assertEquals(StateSpikeDecision.RejectStale, controller.deliverPrecomputed(late))

        restoreFoldedBodyAndSelectStart()
        val undoBeforeNextKey = controller.undoCount
        typeNextLiveKeyAndCommitIfNeeded()
        assertTrue(controller.source.contains("bㅋ"))
        assertTrue(controller.undoCount > undoBeforeNextKey)
        assertTrue(controller.source.contains("SECRET"))
    }

    @Test
    fun stateSelectionStorm_realComposeInputDoesNotRestartServedConnection() {
        setGboardEnglish()
        val connection = showAndFocus()
        fun served(): String = shell("dumpsys input_method").lines()
            .firstOrNull { it.contains("mServedInputConnection=") }?.trim().orEmpty()
        val before = served()
        assertTrue(before.isNotEmpty())
        repeat(20) { index ->
            composeRule.runOnUiThread {
                val point = if (index % 2 == 0) 8 else 9
                connection.setSelection(point, point)
                controller.syncPublicState()
            }
        }
        SystemClock.sleep(300)
        composeRule.waitForIdle()
        assertEquals("selection-only commands must not restart input", before, served())
        assertEquals(0, controller.editCount)
    }

    @Test
    fun stateExplicitRestartInput_changesServedConnection_positiveControl() {
        setGboardEnglish()
        showAndFocus()
        fun served(): String = shell("dumpsys input_method").lines()
            .firstOrNull { it.contains("mServedInputConnection=") }?.trim().orEmpty()
        val before = served()
        assertTrue(before.isNotEmpty())
        val imm = composeRule.activity.getSystemService(InputMethodManager::class.java)
        composeRule.runOnUiThread {
            composeRule.activity.currentFocus?.let { imm.restartInput(it) }
        }
        SystemClock.sleep(300)
        composeRule.waitForIdle()
        assertNotEquals("Observable must register explicit restartInput", before, served())
    }

    @Test
    fun stateTalkBackAccessibilityTree_hasNoHiddenTextAndSetTextIsRejected() {
        enableTalkBack()
        showAndFocus()
        val field = allAccessibilityNodes().firstOrNull { node ->
            node.text?.contains("body") == true && node.actionList.any {
                it.id == AccessibilityNodeInfo.ACTION_SET_TEXT
            }
        }
        val dump = allAccessibilityNodes().map {
            "class=${it.className} text=${it.text} desc=${it.contentDescription}"
        }
        assertNotNull(dump.toString(), field)
        assertFalse(field!!.text.toString().contains("SECRET"))
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "a11y")
        }
        assertTrue(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args))
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbody\n* Tail\n", controller.source)
        assertEquals(1, controller.rejectCount)
        assertEquals(0, controller.undoCount)
    }

    @Test
    fun stateHandwritingInsertGesture_usesVisibleLayoutAndPreservesHiddenText() {
        setGboardEnglish()
        val connection = showAndFocus()
        val box = controller.layoutResult!!.getBoundingBox(8)
        val node = composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).fetchSemanticsNode()
        val location = IntArray(2)
        composeRule.activity.window.decorView.getLocationOnScreen(location)
        val point = PointF(
            location[0] + node.boundsInRoot.left + box.left + 1f,
            location[1] + node.boundsInRoot.top + box.center.y,
        )
        val gesture = InsertGesture.Builder()
            .setInsertionPoint(point)
            .setTextToInsert("H")
            .setFallbackText("H")
            .build()
        performGesture(connection, gesture)
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbHody\n* Tail\n", controller.source)
        assertTrue(controller.source.contains("SECRET"))
    }

    @Test
    fun stateHandwritingDeleteAtFoldJoint_previewThenRevealReject() {
        setGboardEnglish()
        val connection = showAndFocus(selection = 7)
        val box = controller.layoutResult!!.getBoundingBox(7)
        val node = composeRule.onNodeWithTag(STATE_PROJECTION_SPIKE_TAG).fetchSemanticsNode()
        val location = IntArray(2)
        composeRule.activity.window.decorView.getLocationOnScreen(location)
        val area = RectF(
            location[0] + node.boundsInRoot.left + box.left,
            location[1] + node.boundsInRoot.top + box.top,
            location[0] + node.boundsInRoot.left + box.right,
            location[1] + node.boundsInRoot.top + box.bottom,
        )
        val gesture = DeleteGesture.Builder()
            .setDeletionArea(area)
            .setGranularity(HandwritingGesture.GRANULARITY_CHARACTER)
            .setFallbackText("")
            .build()
        val before = controller.source
        val projectionBefore = controller.projection
        composeRule.runOnUiThread { assertTrue(connection.previewHandwritingGesture(gesture, CancellationSignal())) }
        composeRule.waitForIdle()
        assertEquals(before, controller.source)
        assertEquals(projectionBefore, controller.projection)
        assertEquals(0, controller.rejectCount)
        assertEquals(0, controller.revealCount)
        assertEquals(0, controller.undoCount)
        assertFalse(controller.dirty)
        performGesture(connection, gesture)
        composeRule.waitForIdle()
        assertEquals(before, controller.source)
        assertEquals(1, controller.rejectCount)
        assertEquals(1, controller.revealCount)
        assertEquals(0, controller.undoCount)
        assertFalse(controller.dirty)
    }

    private fun performGesture(connection: InputConnection, gesture: HandwritingGesture) {
        val latch = CountDownLatch(1)
        val result = AtomicInteger(-1)
        composeRule.runOnUiThread {
            connection.performHandwritingGesture(gesture, { it.run() }, { code ->
                result.set(code)
                latch.countDown()
            })
        }
        assertTrue("handwriting result=${result.get()}", latch.await(3, TimeUnit.SECONDS))
        assertEquals(InputConnection.HANDWRITING_GESTURE_RESULT_SUCCESS, result.get())
        // SUCCESS can precede the platform's delete transition. Compose idle does
        // not cover that window; do not destroy this Activity in the middle of it.
        SystemClock.sleep(300)
    }

    companion object {
        private const val GBOARD = "com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME"
        private const val UNEXPECTED = "juloo.keyboard2/.Keyboard2"
        private const val TALKBACK = "com.google.android.marvin.talkback/.TalkBackService"
        private const val GBOARD_ENGLISH_SUBTYPE = 1594443099
        private const val GBOARD_SETTINGS =
            "com.google.android.inputmethod.latin/com.google.android.apps.inputmethod.latin.preference.SettingsActivity"
    }
}
