package com.example.andromacs.feature.editor.spike

import android.app.Instrumentation
import android.graphics.PointF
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RealImeProjectionSpikeTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation: Instrumentation = InstrumentationRegistry.getInstrumentation()
    private val automation = instrumentation.getUiAutomation(
        android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES,
    )
    private lateinit var controller: VisibleProjectionSpikeController
    private var previousAccessibilityServices: String? = null
    private var accessibilityWasEnabled = false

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
        controller = VisibleProjectionSpikeController(
            initialSource = "* Head\nSECRET\nbody\n* Tail\n",
            initialRanges = listOf(0 to 7, 14 to 26),
        )
        composeRule.setContent { VisibleProjectionSpikeContent(controller) }
        dismissPermissionPrompt()
        composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).performClick()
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
            val imm = composeRule.activity.getSystemService(InputMethodManager::class.java)
            composeRule.activity.currentFocus?.let {
                val shown = imm.showSoftInput(it, InputMethodManager.SHOW_IMPLICIT)
                println("PROBE T385 showSoftInput=$shown active=${imm.isActive(it)}")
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
            val remaining = allAccessibilityNodes().any {
                it.text?.toString()?.equals("Don’t allow", ignoreCase = true) == true
            }
            assertFalse("TalkBack permission prompt is still visible", remaining)
        }
    }

    private fun setIme(id: String) {
        shell("ime enable $id")
        shell("ime set $id")
        assertEquals(id, Settings.Secure.getString(composeRule.activity.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD))
    }

    private fun enableTalkBack() {
        shell("pm grant com.google.android.marvin.talkback android.permission.POST_NOTIFICATIONS")
        if (previousAccessibilityServices == null) {
            previousAccessibilityServices = Settings.Secure.getString(
                composeRule.activity.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: ""
            accessibilityWasEnabled = Settings.Secure.getInt(
                composeRule.activity.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0,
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
            Thread.sleep(50)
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
        var nodes = emptyList<AccessibilityNodeInfo>()
        val deadline = SystemClock.elapsedRealtime() + 5000
        while (SystemClock.elapsedRealtime() < deadline) {
            nodes = allAccessibilityNodes().filter { node ->
                val values = listOfNotNull(node.text?.toString(), node.contentDescription?.toString())
                values.any { it.lowercase() in accepted }
            }
            if (nodes.isNotEmpty()) return nodes.last()
            Thread.sleep(50)
        }
        val dump = allAccessibilityNodes().mapNotNull {
            listOfNotNull(it.text, it.contentDescription).joinToString("/").takeIf(String::isNotEmpty)
        }
        val imeState = shell("dumpsys input_method").lines().filter {
            it.contains("mInputShown") || it.contains("mServedView") || it.contains("mCurRootView") ||
                it.contains("mImeWindowVis") || it.contains("mCurrentFocus")
        }
        val types = automation.windows.map { it.type }
        val geometry = allAccessibilityNodes().map { node ->
            val bounds = android.graphics.Rect()
            node.getBoundsInScreen(bounds)
            "${node.className}@${bounds} text=${node.text} desc=${node.contentDescription}"
        }
        runCatching { shell("screencap -p /data/local/tmp/t385-ime-$label.png") }
        throw AssertionError("IME key '$label' not found; labels=$dump; windowTypes=$types; ime=$imeState; geometry=$geometry")
    }

    private fun clickNode(node: AccessibilityNodeInfo) {
        var clickable = node
        while (!clickable.isClickable) {
            clickable = clickable.parent ?: break
        }
        if (clickable.isClickable && clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return
        val bounds = android.graphics.Rect()
        node.getBoundsInScreen(bounds)
        injectTap(bounds.centerX().toFloat(), bounds.centerY().toFloat())
    }

    private fun injectTap(x: Float, y: Float) {
        val time = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(time, time, MotionEvent.ACTION_DOWN, x, y, 0)
        val up = MotionEvent.obtain(time, time + 30, MotionEvent.ACTION_UP, x, y, 0)
        assertTrue(automation.injectInputEvent(down, true))
        assertTrue(automation.injectInputEvent(up, true))
        down.recycle()
        up.recycle()
    }

    private fun clickUnexpectedKeyboardQ() {
        val keyboard = allAccessibilityNodes().firstOrNull { node ->
            val bounds = android.graphics.Rect()
            node.getBoundsInScreen(bounds)
            node.packageName?.toString() == "juloo.keyboard2" &&
                node.className?.toString() == "android.view.View" && bounds.height() > 500
        }
        assertNotNull("Unexpected Keyboard custom view not found", keyboard)
        val keyboardBounds = android.graphics.Rect()
        keyboard!!.getBoundsInScreen(keyboardBounds)
        val back = allAccessibilityNodes().firstOrNull {
            it.contentDescription?.toString() == "Back" &&
                it.packageName?.toString() == "com.android.systemui"
        }
        val navBounds = android.graphics.Rect()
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

    @Test
    fun gboardRealKey_commitUsesVisibleCoordinates() {
        setIme(GBOARD)
        showAndFocus()
        clickNode(waitForKey("q", "q key"))
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbqody\n* Tail\n", controller.source)
        assertTrue(controller.source.contains("SECRET"))
        assertEquals(1, controller.undoCount)
    }

    @Test
    fun unexpectedKeyboardRealKey_commitUsesVisibleCoordinates() {
        setIme(UNEXPECTED)
        showAndFocus()
        clickUnexpectedKeyboardQ()
        composeRule.waitForIdle()
        SystemClock.sleep(250) // exceed double-tap timeout of the real IME
        clickUnexpectedKeyboardQ()
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbqqody\n* Tail\n", controller.source)
        assertTrue(controller.source.contains("SECRET"))
        assertEquals(2, controller.undoCount)
        assertTrue(controller.callbackLog.none { it.contains("composition=TextRange") })
    }

    @Test
    fun gboardRealKeySequence_commitAndSpaceUseVisibleCoordinates() {
        setIme(GBOARD)
        showAndFocus()
        clickNode(waitForKey("q"))
        composeRule.waitForIdle()
        SystemClock.sleep(150)
        clickNode(waitForKey("w"))
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbqwody\n* Tail\n", controller.source)
        assertTrue(controller.callbackLog.none { it.contains("composition=TextRange") })
        SystemClock.sleep(150)
        clickNode(waitForKey("Space"))
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbqw ody\n* Tail\n", controller.source)
        assertTrue(controller.source.contains("SECRET"))
    }

    @Test
    fun gboardRealDelete_cancelsLastCommitWithoutHiddenInput() {
        setIme(GBOARD)
        showAndFocus()
        clickNode(waitForKey("q"))
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbqody\n* Tail\n", controller.source)
        assertTrue(controller.callbackLog.none { it.contains("composition=TextRange") })
        SystemClock.sleep(150)
        clickNode(waitForKey("Delete", "Backspace"))
        composeRule.waitForIdle()
        assertEquals("* Head\nSECRET\nbody\n* Tail\n", controller.source)
        assertFalse(controller.field.text.contains("q"))
        assertTrue(controller.source.contains("SECRET"))
    }

    @Test
    fun selectionStorm_realComposeInputDoesNotRestartServedConnection() {
        setIme(GBOARD)
        var connection = showAndFocus()
        fun served(): String = shell("dumpsys input_method").lines()
            .firstOrNull { it.contains("mServedInputConnection=") }?.trim().orEmpty()
        val before = served()
        assertTrue(before.isNotEmpty())
        val imm = composeRule.activity.getSystemService(InputMethodManager::class.java)
        composeRule.runOnUiThread {
            composeRule.activity.currentFocus?.let { imm.restartInput(it) }
        }
        SystemClock.sleep(300) // wait for the external IME restart, not only Compose idle
        composeRule.waitForIdle()
        val afterPositiveControl = served()
        assertNotEquals("Observable must register explicit restartInput", before, afterPositiveControl)
        connection = composeRule.runOnUiThread {
            composeRule.activity.currentFocus!!.onCreateInputConnection(EditorInfo())
        }
        repeat(20) { index ->
            composeRule.runOnUiThread {
                val point = if (index % 2 == 0) 8 else 9
                connection.setSelection(point, point)
            }
        }
        SystemClock.sleep(300)
        composeRule.waitForIdle()
        assertEquals(afterPositiveControl, served())
        assertEquals(0, controller.editCount)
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
        assertEquals("* Head\nSECRET\nbody\n* Tail\n", controller.source)
        assertEquals(1, controller.rejectCount)
        assertEquals(0, controller.undoCount)
    }

    @Test
    fun handwritingInsertGesture_usesVisibleLayoutAndPreservesHiddenText() {
        setIme(GBOARD)
        val connection = showAndFocus()
        val box = controller.layoutResult!!.getBoundingBox(8)
        val node = composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).fetchSemanticsNode()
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
    fun handwritingDeleteAtFoldJoint_previewThenRevealReject() {
        setIme(GBOARD)
        val connection = showAndFocus(selection = 7)
        val box = controller.layoutResult!!.getBoundingBox(7)
        val node = composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).fetchSemanticsNode()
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
        assertTrue(controller.source.contains("SECRET"))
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
    }
}
