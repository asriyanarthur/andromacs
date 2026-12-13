package com.example.andromacs.feature.editor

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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.test.performKeyInput as composeKeyInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.SourceRange
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.keys.KeyCode
import com.example.andromacs.ui.keys.performKeyInput
import com.example.andromacs.ui.theme.AndromacsTheme
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import android.view.KeyEvent as AndroidKeyEvent

/** Real Android IME/a11y matrix of the production State adapter (T-387). */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class EditorStateProjectionImeTest : EditorStateProjectionTestBase() {

    private val instrumentation: Instrumentation = InstrumentationRegistry.getInstrumentation()
    private val automation = instrumentation.getUiAutomation(
        android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES,
    )
    private var previousAccessibilityServices: String? = null
    private var accessibilityWasEnabled = false
    private var previousInputMethodSubtype: Int? = null
    private val compositionObservationLog = mutableListOf<TextRange?>()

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
            // Do not leak the Korean composing subtype into subsequent classes.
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

    private fun prepareAccessibility() {
        val accessibilityInfo = automation.serviceInfo
        accessibilityInfo.flags = accessibilityInfo.flags or
            android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
            android.accessibilityservice.AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
        automation.setServiceInfo(accessibilityInfo)
        dismissPermissionPrompt()
    }

    private fun showAndFocus(selection: Int = 8, withFocusTarget: Boolean = false): InputConnection {
        prepareAccessibility()
        show(
            text = INITIAL_SOURCE,
            initialRanges = listOf(SourceRange(0, 7), SourceRange(14, 26)),
            withFocusTarget = withFocusTarget,
        )
        dismissPermissionPrompt()
        val connection = inputConnection()
        composeRule.runOnUiThread {
            connection.setSelection(selection, selection)
            adapter.sync()
            val imm = composeRule.activity.getSystemService(InputMethodManager::class.java)
            composeRule.activity.currentFocus?.let {
                imm.showSoftInput(it, InputMethodManager.SHOW_IMPLICIT)
            }
        }
        composeRule.waitForIdle()
        dismissPermissionPrompt()
        return connection
    }

    private fun showWholeAndFocus(source: String, selection: Int): InputConnection {
        // Whole-document tests need the same real IME windows as the folded helper;
        // otherwise mInputShown=true but only the app window is visible to a11y.
        prepareAccessibility()
        show(source)
        dismissPermissionPrompt()
        val connection = inputConnection()
        composeRule.runOnUiThread {
            connection.setSelection(selection, selection)
            adapter.sync()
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
        recordComposition()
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
        recordComposition()
    }

    private fun recordComposition() {
        if (projectionReady()) {
            val current = adapter.composition
            if (compositionObservationLog.lastOrNull() != current || current != null) {
                compositionObservationLog += current
            }
        }
    }

    private fun waitForComposition(message: String) {
        val deadline = SystemClock.elapsedRealtime() + 4000
        while (SystemClock.elapsedRealtime() < deadline) {
            composeRule.waitForIdle()
            recordComposition()
            if (adapter.composition != null) return
            SystemClock.sleep(50)
        }
        throw AssertionError(
            "$message; source=${host.source}; state=${adapter.text}; " +
                "compositionLog=$compositionObservationLog",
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
        recordComposition()
    }

    private fun swipeUnexpectedKeyboardApostrophe() {
        val start = unexpectedKeyboardPoint(8.0f, 2)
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
        recordComposition()
    }

    private fun tapUnexpectedCompose() = tapUnexpectedKeyboardAt(7.75f, 3)

    private fun tapUnexpectedE() = tapUnexpectedKeyboardAt(2.5f, 0)

    private fun assertUnexpectedComposePendingWithoutAndroidComposition() {
        assertEquals(INITIAL_SOURCE, host.source.toString())
        assertEquals(0, host.applied.size)
        assertFalse(host.buffer.isDirty)
        assertTrue(compositionObservationLog.none { it != null })
    }

    private fun waitForCompositionEnd(message: String) {
        val deadline = SystemClock.elapsedRealtime() + 4000
        while (SystemClock.elapsedRealtime() < deadline) {
            composeRule.waitForIdle()
            recordComposition()
            if (adapter.composition == null) return
            SystemClock.sleep(50)
        }
        throw AssertionError("$message; state=${adapter.text}; log=$compositionObservationLog")
    }

    private data class KoreanCompositionBaseline(
        val source: String,
        val editCount: Long,
        val undoCount: Int,
        val dirty: Boolean,
    )

    private fun beginKoreanSyllable(expectedFragment: String = "바ody"): KoreanCompositionBaseline {
        val baseline = KoreanCompositionBaseline(
            host.source.toString(),
            host.editCount,
            host.applied.size,
            host.buffer.isDirty,
        )
        tapKeyRaw("q", "ㅂ", "비읍")
        waitForComposition("Gboard Korean ㅂ did not start a real composing session")
        assertEquals(baseline.source, host.source.toString())
        assertEquals(0, host.applied.size)
        assertFalse(host.buffer.isDirty)
        tapKeyRaw("k", "ㅏ", "아")
        composeRule.waitUntil(4000) { adapter.text.contains(expectedFragment) }
        recordComposition()
        assertEquals(baseline.source, host.source.toString())
        assertEquals(baseline.editCount, host.editCount)
        assertEquals(baseline.undoCount, host.applied.size)
        assertEquals(baseline.dirty, host.buffer.isDirty)
        return baseline
    }

    private fun restoreFoldedBodyAndSelectStart() {
        val source = host.source.toString()
        val bodyStart = source.indexOf("b", 14)
        val tailStart = source.indexOf("* Tail", bodyStart)
        assertTrue(bodyStart >= 14 && tailStart > bodyStart)
        requestVisibility(listOf(SourceRange(0, 7), SourceRange(bodyStart, tailStart)))
        selectVisible(TextRange(8))
        assertEquals("next-key precondition: caret after the visible b", TextRange(8), adapter.selection)
    }

    private fun typeNextLiveKeyAndCommitIfNeeded() {
        tapKeyRaw("z", "ㅋ", "키읔")
        SystemClock.sleep(250)
        composeRule.waitForIdle()
        recordComposition()
        if (adapter.composition != null) {
            tapKeyRaw("Space", "스페이스")
            waitForCompositionEnd("next live key did not commit")
        }
        composeRule.waitForIdle()
    }

    @Test
    fun gboardRealKey_commitUsesVisibleCoordinates() {
        setGboardEnglish()
        showAndFocus()
        clickNode(waitForKey("q", "q key"))
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbqody\n* Tail\n", host.source.toString())
        assertTrue(host.source.contains("SECRET"))
        assertEquals(1, host.applied.size)
        assertEquals(16, adapter.absoluteSelection.end)
    }

    @Test
    fun unexpectedKeyboardRealKey_commitUsesVisibleCoordinates() {
        setIme(UNEXPECTED)
        showAndFocus()
        clickUnexpectedKeyboardQ()
        composeRule.waitForIdle()
        SystemClock.sleep(250)
        clickUnexpectedKeyboardQ()
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbqqody\n* Tail\n", host.source.toString())
        assertTrue(host.source.contains("SECRET"))
        assertEquals(2, host.applied.size)
        assertTrue(compositionObservationLog.none { it != null })
    }

    @Test
    fun unexpectedKeyboardComposeSequence_commitOnlyPathPreservesHiddenSource() {
        setIme(UNEXPECTED)
        showAndFocus()
        tapUnexpectedCompose()
        assertUnexpectedComposePendingWithoutAndroidComposition()
        tapUnexpectedE()
        assertUnexpectedComposePendingWithoutAndroidComposition()
        swipeUnexpectedKeyboardApostrophe()
        assertEquals("* Head\nSECRET\nbéody\n* Tail\n", host.source.toString())
        assertEquals(1, host.applied.size)
        assertTrue(host.source.contains("SECRET"))
        assertTrue(compositionObservationLog.none { it != null })
    }

    @Test
    fun unexpectedKeyboardComposeSequence_cancelMakesNoSourceEdit() {
        setIme(UNEXPECTED)
        showAndFocus()
        tapUnexpectedCompose()
        tapUnexpectedE()
        assertUnexpectedComposePendingWithoutAndroidComposition()
        tapUnexpectedCompose()
        assertUnexpectedComposePendingWithoutAndroidComposition()
        clickUnexpectedKeyboardQ()
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbqody\n* Tail\n", host.source.toString())
        assertEquals(1, host.applied.size)
        assertTrue(host.source.contains("SECRET"))
    }

    @Test
    fun gboardRealDelete_cancelsLastCommitWithoutHiddenInput() {
        setGboardEnglish()
        showAndFocus()
        clickNode(waitForKey("q"))
        // Compose idle does not include the external IME process. Wait for the
        // exact committed byte, then keep the original exact-source assertion.
        composeRule.waitUntil(4000) { host.source.toString() == "* Head\nSECRET\nbqody\n* Tail\n" }
        assertEquals("* Head\nSECRET\nbqody\n* Tail\n", host.source.toString())
        SystemClock.sleep(150)
        clickNode(waitForKey("Delete", "Backspace"))
        composeRule.waitForIdle()
        assertEquals(INITIAL_SOURCE, host.source.toString())
        assertFalse(adapter.text.contains("q"))
        assertTrue(host.source.contains("SECRET"))
    }

    @Test
    fun gboardRealKey_virtualDocumentEnd_preservesFinalNewline() {
        setGboardEnglish()
        showWholeAndFocus("a\n", selection = 2)
        clickNode(waitForKey("q", "q key"))
        composeRule.waitForIdle()
        assertEquals("a\nq\n", host.source.toString())
        assertEquals("a\nq\n", adapter.text)
        assertEquals(listOf(EditorBuffer.RangeEdit(2, 2, "q")), host.applied)
        assertEquals(3, adapter.absoluteSelection.end)
    }

    @Test
    fun gboardRealComposing_virtualDocumentEnd_commitsAndPreservesFinalNewline() {
        setGboardKorean()
        showWholeAndFocus("a\n", selection = 2)
        val baseline = beginKoreanSyllable(expectedFragment = "바")
        tapKeyRaw("r", "ㄱ", "기역")
        composeRule.waitUntil(4000) { adapter.text.contains("박") }
        tapKeyRaw("Space", "스페이스")
        waitForCompositionEnd("Gboard Korean commit at virtual EOF did not finish")
        composeRule.waitForIdle()
        assertEquals("a\n박 \n", host.source.toString())
        assertEquals("a\n박 \n", adapter.text)
        // Gboard may bundle Space into the terminal composition edit or deliver it
        // after the commit as a separate direct command. Both wire forms have an
        // exact source-edit oracle; the latter is not a second composition edit.
        when (host.applied) {
            listOf(EditorBuffer.RangeEdit(2, 2, "박 ")) -> Unit
            listOf(
                EditorBuffer.RangeEdit(2, 2, "박"),
                EditorBuffer.RangeEdit(3, 3, " "),
            ) -> Unit
            else -> fail("Unexpected Gboard EOF edit sequence: ${host.applied}")
        }
        assertEquals(4, adapter.absoluteSelection.end)
    }

    @Test
    fun gboardRealComposing_atFoldJoint_revealRejectsWholeWordThenRetries() {
        setGboardKorean()
        showWholeAndFocus(INITIAL_SOURCE, selection = 8)
        assertEquals("source caret before folding", point(8), adapter.absoluteSelection)
        requestVisibility(listOf(SourceRange(0, 7), SourceRange(14, 26)))
        assertTrue("visibility must clamp the caret hidden inside SECRET", adapter.caretClamped)
        assertEquals(TextRange(7), adapter.selection)
        val baseline = beginKoreanSyllable(expectedFragment = "바body")
        tapKeyRaw("r", "ㄱ", "기역")
        composeRule.waitUntil(4000) { adapter.text.contains("박body") }
        println(
            "PROBE T387 FOLD beforeSpace source=${host.source}; field=${adapter.text}; " +
                "selection=${adapter.absoluteSelection}; clamped=${adapter.caretClamped}; composing=${adapter.composing}",
        )
        tapKeyRaw("Space", "스페이스")
        waitForCompositionEnd("Gboard Korean fold-joint commit did not finish")
        composeRule.waitForIdle()
        // OQ-S066-2: the whole tentative word disappears, no hidden byte changes.
        // OQ-S066-4: a Space bundled into that ambiguous terminal candidate is
        // rejected too; one delivered after the reveal is a new accepted edit.
        val directSpace = host.applied.singleOrNull()?.takeIf {
            it.start == 8 && it.end == 8 && it.replacement == " "
        }
        assertTrue("only a separate direct Space may survive: ${host.applied}", host.applied.isEmpty() || directSpace != null)
        val expected = if (directSpace == null) baseline.source else baseline.source.replaceRange(8, 8, " ")
        assertEquals(expected, host.source.toString())
        assertEquals(expected, adapter.text)
        assertEquals(baseline.undoCount + if (directSpace == null) 0 else 1, host.applied.size)
        assertEquals(1, adapter.revealRejectCount)
        assertEquals(1, host.reveals)
        assertEquals(point(if (directSpace == null) 8 else 9), adapter.absoluteSelection)
        println("PROBE T387 FOLD outcome: separateDirectSpace=${directSpace != null}")

        val beforeRetry = host.applied.size
        typeNextLiveKeyAndCommitIfNeeded()
        val expectedRetry = if (directSpace == null) "Sㅋ ECRET" else "S ㅋ ECRET"
        assertTrue("retry source=${host.source}", host.source.contains(expectedRetry))
        assertTrue(host.applied.size > beforeRetry)
    }

    @Test
    fun gboardRealComposing_updatesDeferThenCommitAndRejectLateCandidate() {
        setGboardKorean()
        showAndFocus()
        val late = precomputeCandidate("LATE")
        val initialRanges = adapter.visibleRanges
        val baseline = beginKoreanSyllable()
        tapKeyRaw("r", "ㄱ", "기역")
        composeRule.waitUntil(4000) { adapter.text.contains("박ody") }
        assertEquals(baseline.undoCount, host.applied.size)
        requestVisibility(listOf(SourceRange(0, 7)))
        assertTrue(adapter.composing)
        assertEquals("deferred visibility must not rewrite the composing field", initialRanges, adapter.visibleRanges)
        tapKeyRaw("Space", "스페이스")
        waitForCompositionEnd("Gboard Korean composing commit did not finish")
        SystemClock.sleep(300)
        composeRule.waitForIdle()
        val committed = host.applied.drop(baseline.undoCount).single()
        assertTrue(committed.replacement.contains("박"))
        val expectedCommittedSource = baseline.source.replaceRange(
            committed.start,
            committed.end,
            committed.replacement,
        )
        assertEquals(expectedCommittedSource, host.source.toString())
        assertEquals(baseline.undoCount + 1, host.applied.size)
        assertTrue(host.buffer.isDirty)
        assertTrue("deferred visibility was not applied", adapter.visibleRanges != initialRanges)
        if (adapter.revealRejectCount == 0) {
            assertEquals("* Head\n", adapter.text)
        } else {
            assertEquals(1, adapter.revealRejectCount)
            assertEquals(host.source.toString(), adapter.text)
        }
        assertTrue(compositionObservationLog.any { it != null })
        val staleBefore = adapter.staleCount
        assertFalse(deliverPrecomputed(late))
        assertTrue(adapter.staleCount > staleBefore)
        assertEquals(expectedCommittedSource, host.source.toString())

        restoreFoldedBodyAndSelectStart()
        val undoBeforeNextKey = host.applied.size
        typeNextLiveKeyAndCommitIfNeeded()
        assertTrue("next live key source=${host.source}; selection=${adapter.absoluteSelection}", host.source.contains("bㅋ"))
        assertTrue(host.applied.size > undoBeforeNextKey)
        assertTrue(host.source.contains("SECRET"))
    }

    @Test
    fun gboardRealComposing_cancelRestoresBaseAndAppliesDeferredVisibility() {
        setGboardKorean()
        showAndFocus()
        val late = precomputeCandidate("LATE")
        val initialRanges = adapter.visibleRanges
        val baseline = beginKoreanSyllable()
        requestVisibility(listOf(SourceRange(0, 7)))
        assertTrue(adapter.composing)
        assertEquals(initialRanges, adapter.visibleRanges)
        tapKeyRaw("Delete", "Backspace", "삭제")
        composeRule.waitUntil(4000) {
            adapter.composition == null || adapter.text.contains("ㅂody")
        }
        recordComposition()
        if (adapter.composition != null) {
            assertTrue(adapter.text.contains("ㅂody"))
            tapKeyRaw("Delete", "Backspace", "삭제")
        }
        waitForCompositionEnd("Gboard Korean deleting the composing syllable did not cancel it")
        assertEquals(baseline.source, host.source.toString())
        assertEquals(baseline.editCount, host.editCount)
        assertEquals(baseline.undoCount, host.applied.size)
        assertEquals(baseline.dirty, host.buffer.isDirty)
        assertTrue(adapter.visibleRanges != initialRanges)
        assertEquals("* Head\n", adapter.text)
        assertTrue(host.source.contains("SECRET"))
        val staleBefore = adapter.staleCount
        assertFalse(deliverPrecomputed(late))
        assertTrue(adapter.staleCount > staleBefore)

        restoreFoldedBodyAndSelectStart()
        val undoBeforeNextKey = host.applied.size
        typeNextLiveKeyAndCommitIfNeeded()
        assertTrue("next live key source=${host.source}; selection=${adapter.absoluteSelection}", host.source.contains("bㅋ"))
        assertTrue(host.applied.size > undoBeforeNextKey)
        assertTrue(host.source.contains("SECRET"))
    }

    @Test
    fun gboardRealComposing_focusLoss_commitsOnceWithoutHiddenInput() {
        setGboardKorean()
        showAndFocus(withFocusTarget = true)
        val baseline = beginKoreanSyllable()
        composeRule.onNodeWithTag(EDITOR_STATE_PROJECTION_OTHER_FOCUS_TAG).performClick()
        waitForCompositionEnd("Gboard Korean focus loss did not terminate composition")
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nb바ody\n* Tail\n", host.source.toString())
        assertEquals(baseline.undoCount + 1, host.applied.size)
        assertEquals(16, adapter.absoluteSelection.end)
        assertTrue(host.source.contains("SECRET"))
    }

    @Test
    fun selectionStorm_realComposeInputDoesNotRestartServedConnection() {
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
                adapter.sync()
            }
        }
        SystemClock.sleep(300)
        composeRule.waitForIdle()
        assertEquals("selection-only commands must not restart input", before, served())
        assertEquals(0, host.editCount)
    }

    @Test
    fun explicitRestartInput_changesServedConnection_positiveControl() {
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
    fun talkBackAccessibilityTree_hasNoHiddenTextAndSetTextIsRejected() {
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
        assertEquals(INITIAL_SOURCE, host.source.toString())
        assertEquals(1, adapter.revealRejectCount)
        assertEquals(0, host.applied.size)
    }

    @Test
    fun handwritingInsertGesture_usesVisibleLayoutAndPreservesHiddenText() {
        setGboardEnglish()
        val connection = showAndFocus()
        val box = checkNotNull(layout).getBoundingBox(8)
        val node = composeRule.onNodeWithTag(EDITOR_STATE_PROJECTION_TEST_TAG).fetchSemanticsNode()
        val location = IntArray(2)
        composeRule.activity.window.decorView.getLocationOnScreen(location)
        val pad = with(composeRule.density) { EDITOR_STATE_PROJECTION_TEST_PAD.toPx() }
        val point = PointF(
            location[0] + node.boundsInRoot.left + pad + box.left + 1f,
            location[1] + node.boundsInRoot.top + pad + box.center.y,
        )
        val gesture = InsertGesture.Builder()
            .setInsertionPoint(point)
            .setTextToInsert("H")
            .setFallbackText("H")
            .build()
        performGesture(connection, gesture)
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbHody\n* Tail\n", host.source.toString())
        assertTrue(host.source.contains("SECRET"))
    }

    @Test
    fun handwritingDeleteAtFoldJoint_previewThenRevealReject() {
        setGboardEnglish()
        val connection = showAndFocus(selection = 7)
        val box = checkNotNull(layout).getBoundingBox(7)
        val node = composeRule.onNodeWithTag(EDITOR_STATE_PROJECTION_TEST_TAG).fetchSemanticsNode()
        val location = IntArray(2)
        composeRule.activity.window.decorView.getLocationOnScreen(location)
        val pad = with(composeRule.density) { EDITOR_STATE_PROJECTION_TEST_PAD.toPx() }
        val area = RectF(
            location[0] + node.boundsInRoot.left + pad + box.left,
            location[1] + node.boundsInRoot.top + pad + box.top,
            location[0] + node.boundsInRoot.left + pad + box.right,
            location[1] + node.boundsInRoot.top + pad + box.bottom,
        )
        val gesture = DeleteGesture.Builder()
            .setDeletionArea(area)
            .setGranularity(HandwritingGesture.GRANULARITY_CHARACTER)
            .setFallbackText("")
            .build()
        val before = host.source.toString()
        val projectionBefore = adapter.visibleRanges
        composeRule.runOnUiThread { assertTrue(connection.previewHandwritingGesture(gesture, CancellationSignal())) }
        composeRule.waitForIdle()
        assertEquals(before, host.source.toString())
        assertEquals(projectionBefore, adapter.visibleRanges)
        assertEquals(0, adapter.revealRejectCount)
        assertEquals(0, host.reveals)
        assertEquals(0, host.applied.size)
        assertFalse(host.buffer.isDirty)
        performGesture(connection, gesture)
        composeRule.waitForIdle()
        assertEquals(before, host.source.toString())
        assertEquals(1, adapter.revealRejectCount)
        assertEquals(1, host.reveals)
        assertEquals(0, host.applied.size)
        assertFalse(host.buffer.isDirty)
    }

    /** End-to-end production route: real IME → VM write path → explicit save. */
    @Test
    fun editorRoute_gboardCommitThenSave_writesExactSourceBytes() {
        setGboardEnglish()
        prepareAccessibility()
        val save = CapturingSaveRepository()
        composeRule.setContent {
            AndromacsTheme {
                EditorRoute(
                    relativePath = "state-projection-real-ime.org",
                    repository = object : EditorDocumentRepository {
                        override suspend fun load(relativePath: String): EditorLoadResult =
                            EditorLoadResult.Loaded(EditorBuffer.fromText(INITIAL_SOURCE))
                    },
                    saveRepository = save,
                    onBack = {},
                )
            }
        }
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("editor-text").performClick()
        composeRule.waitForIdle()
        val connection = composeRule.runOnUiThread {
            composeRule.activity.currentFocus!!.onCreateInputConnection(EditorInfo())
        }
        composeRule.runOnUiThread {
            connection.setSelection(15, 15) // after b in the whole, unfolded source
            val imm = composeRule.activity.getSystemService(InputMethodManager::class.java)
            composeRule.activity.currentFocus?.let { imm.showSoftInput(it, InputMethodManager.SHOW_IMPLICIT) }
        }
        composeRule.waitForIdle()
        clickNode(waitForKey("q", "q key"))
        SystemClock.sleep(250)
        composeRule.waitForIdle()
        assertEquals(
            "point before save",
            TextRange(16, 16),
            composeRule.onNodeWithTag("editor-text").fetchSemanticsNode()
                .config[SemanticsProperties.TextSelectionRange],
        )
        repeat(2) { key ->
            composeRule.onNodeWithTag("editor-text").performKeyPress(
                KeyEvent(
                    AndroidKeyEvent(
                        0L,
                        0L,
                        AndroidKeyEvent.ACTION_DOWN,
                        if (key == 0) AndroidKeyEvent.KEYCODE_X else AndroidKeyEvent.KEYCODE_S,
                        0,
                        AndroidKeyEvent.META_CTRL_ON,
                    ),
                ),
            )
            composeRule.waitForIdle()
        }
        composeRule.waitUntil(5000) { save.lastBytes != null }
        assertEquals(
            "point after save",
            TextRange(16, 16),
            composeRule.onNodeWithTag("editor-text").fetchSemanticsNode()
                .config[SemanticsProperties.TextSelectionRange],
        )
        assertEquals(
            "* Head\nSECRET\nbqody\n* Tail\n",
            save.lastBytes!!.toString(Charsets.UTF_8),
        )
    }

    private fun showMcFrameEditor(): InputConnection {
        setGboardEnglish()
        prepareAccessibility()
        composeRule.setContent {
            AndromacsTheme {
                EditorRoute(
                    relativePath = "state-projection-mc-frame.org",
                    repository = object : EditorDocumentRepository {
                        override suspend fun load(relativePath: String): EditorLoadResult =
                            EditorLoadResult.Loaded(EditorBuffer.fromText("* A\n* B\nbody\n* C\n"))
                    },
                    saveRepository = CapturingSaveRepository(),
                    onBack = {},
                )
            }
        }
        composeRule.onNodeWithTag("editor-text").performClick()
        val connection = composeRule.runOnUiThread {
            checkNotNull(composeRule.activity.currentFocus).onCreateInputConnection(EditorInfo())
        }
        composeRule.runOnUiThread { connection.setSelection(8, 8) } // body
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-mx-fab").performClick()
        composeRule.onNodeWithTag("mx-input").performTextInput("mark-next-lines")
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("mx-item-mc/mark-next-lines", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("mx-item-mc/mark-next-lines", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-mc-modeline").assertTextEquals("mc:2")
        return composeRule.runOnUiThread {
            checkNotNull(composeRule.activity.currentFocus).onCreateInputConnection(EditorInfo())
        }
    }

    @Test
    fun retThenOrdinaryCommit_sameFrame_exitsMcBeforeSingleMasterEdit() {
        val connection = showMcFrameEditor()
        composeRule.runOnUiThread {
            // Two public transformations in one UI task, without batchEdit:
            // batchEdit would coalesce them into one ambiguous text candidate.
            connection.commitText("\n", 1) // consumed RET: exit MC, no newline
            connection.commitText("x", 1) // same-frame live command after RET
        }
        composeRule.waitForIdle()

        assertTrue(
            "RET must leave MC before x",
            composeRule.onAllNodesWithTag("editor-mc-modeline").fetchSemanticsNodes().isEmpty(),
        )
        composeRule.onNodeWithTag("editor-text").assertTextEquals("* A\n* B\nxbody\n* C\n")
        composeRule.onNodeWithTag("editor-undo").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-text").assertTextEquals("* A\n* B\nbody\n* C\n")
    }

    @Test
    fun retThenRetCommit_sameFrame_secondNewlineIsOrdinaryAfterMcExit() {
        val connection = showMcFrameEditor()
        composeRule.runOnUiThread {
            connection.commitText("\n", 1) // consumed: leave MC
            connection.commitText("\n", 1) // ordinary after that state transition
        }
        composeRule.waitForIdle()

        assertTrue(
            "two RET commands must not toggle MC back on",
            composeRule.onAllNodesWithTag("editor-mc-modeline").fetchSemanticsNodes().isEmpty(),
        )
        composeRule.onNodeWithTag("editor-text").assertTextEquals("* A\n* B\n\nbody\n* C\n")
        composeRule.onNodeWithTag("editor-undo").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-text").assertTextEquals("* A\n* B\nbody\n* C\n")
    }

    @Test
    fun ordinaryThenRetCommit_sameFrame_fansOutBeforeLeavingMc() {
        val connection = showMcFrameEditor()
        composeRule.runOnUiThread {
            connection.commitText("x", 1) // ordinary while MC is still active
            connection.commitText("\n", 1) // consumed RET after the ordinary edit
        }
        composeRule.waitForIdle()

        assertTrue(
            "RET must leave MC after x",
            composeRule.onAllNodesWithTag("editor-mc-modeline").fetchSemanticsNodes().isEmpty(),
        )
        composeRule.onNodeWithTag("editor-text").assertTextEquals("* A\n* B\nxbody\nx* C\n")
        composeRule.onNodeWithTag("editor-undo").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor-text").assertTextEquals("* A\n* B\nbody\n* C\n")
    }

    @Test
    fun twoCtrlPrefixCommits_sameFrame_resolveSecondAfterFirst() {
        // Two consumed candidates in one UI task: the second C-S-c is a
        // command only after the first one armed its prefix.
        setGboardEnglish()
        prepareAccessibility()
        composeRule.setContent {
            AndromacsTheme {
                EditorRoute(
                    relativePath = "state-projection-prefix-frame.org",
                    repository = object : EditorDocumentRepository {
                        override suspend fun load(relativePath: String): EditorLoadResult =
                            EditorLoadResult.Loaded(EditorBuffer.fromText("aaa\nbbb\n"))
                    },
                    saveRepository = CapturingSaveRepository(),
                    onBack = {},
                )
            }
        }
        composeRule.onNodeWithTag("editor-text").performClick()
        performKeyInput(KeyCode.COMMA, alt = true, shift = true) // M-<
        performKeyInput(KeyCode.SPACE, ctrl = true) // mark 0
        performKeyInput(KeyCode.N, ctrl = true) // point 4, active region
        composeRule.waitForIdle()
        val connection = composeRule.runOnUiThread {
            checkNotNull(composeRule.activity.currentFocus).onCreateInputConnection(EditorInfo())
        }
        composeRule.onNodeWithTag("editor-text").composeKeyInput { keyDown(Key.CtrlLeft) }
        composeRule.runOnUiThread {
            connection.commitText("С", 1)
            connection.commitText("С", 1)
        }
        composeRule.onNodeWithTag("editor-text").composeKeyInput { keyUp(Key.CtrlLeft) }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("editor-mc-modeline").assertTextEquals("mc:2")
        composeRule.onNodeWithTag("editor-text").assertTextEquals("aaa\nbbb\n")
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

    private class CapturingSaveRepository : EditorSaveRepository {
        var lastBytes: ByteArray? = null
        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome {
            lastBytes = bytes
            return SaveOutcome.Saved(
                SaveSuccess(relativePath, FileFingerprint.of(bytes), revision = 1L, usedFallback = false),
            )
        }
    }

    companion object {
        private const val INITIAL_SOURCE = "* Head\nSECRET\nbody\n* Tail\n"
        private const val GBOARD = "com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME"
        private const val UNEXPECTED = "juloo.keyboard2/.Keyboard2"
        private const val TALKBACK = "com.google.android.marvin.talkback/.TalkBackService"
        private const val GBOARD_ENGLISH_SUBTYPE = 1594443099
        private const val GBOARD_SETTINGS =
            "com.google.android.inputmethod.latin/com.google.android.apps.inputmethod.latin.preference.SettingsActivity"
    }
}
