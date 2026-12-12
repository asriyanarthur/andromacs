package com.example.andromacs.feature.editor.spike

import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Selection popup is a separate system/Compose root; keep it apart from clipboard/IME tests. */
@RunWith(AndroidJUnit4::class)
class SelectionHandleProjectionSpikeTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @After
    fun closeSoftKeyboard() {
        runCatching { androidx.test.espresso.Espresso.closeSoftKeyboard() }
    }

    @Test
    fun selectionHandleDrag_usesVisibleProjectionOffsets() {
        val controller = VisibleProjectionSpikeController(
            initialSource = "* Head\nSECRET\nbody\n* Tail\n",
            initialRanges = listOf(0 to 7, 14 to 26),
        )
        composeRule.setContent { VisibleProjectionSpikeContent(controller) }
        composeRule.waitForIdle()
        SystemClock.sleep(500) // real IME/insets transition is outside Compose idle
        composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).performTouchInput {
            longClick(charCenter(controller, 8))
        }
        composeRule.waitForIdle()
        SystemClock.sleep(200) // selection popup window layout
        val before = controller.field.selection
        assertFalse(before.collapsed)
        val cursor = controller.layoutResult!!.getCursorRect(before.end)
        val radius = composeRule.density.run { 12.dp.toPx() }
        val handle = Offset(cursor.center.x + radius, cursor.bottom + radius)
        ParcelFileDescriptor.AutoCloseInputStream(
            InstrumentationRegistry.getInstrumentation().uiAutomation
                .executeShellCommand("screencap -p /data/local/tmp/t385-handles-current.png"),
        ).use { it.readBytes() }
        dragGlobal(controller, handle, charCenter(controller, 8))
        composeRule.waitForIdle()
        assertNotEquals(controller.callbackLog.toString(), before, controller.field.selection)
        assertFalse(controller.field.text.contains("SECRET"))
        assertEquals(0, controller.editCount)
    }

    private fun charCenter(controller: VisibleProjectionSpikeController, offset: Int): Offset =
        controller.layoutResult!!.getBoundingBox(offset).center

    private fun dragGlobal(controller: VisibleProjectionSpikeController, start: Offset, end: Offset) {
        val node = composeRule.onNodeWithTag(PROJECTION_SPIKE_TAG).fetchSemanticsNode()
        val location = IntArray(2)
        composeRule.activity.window.decorView.getLocationOnScreen(location)
        val textOrigin = Offset(
            location[0] + node.boundsInRoot.left,
            location[1] + node.boundsInRoot.top,
        )
        val downAt = textOrigin + start
        val upAt = textOrigin + end
        val command = "input touchscreen swipe ${downAt.x.toInt()} ${downAt.y.toInt()} " +
            "${upAt.x.toInt()} ${upAt.y.toInt()} 500"
        ParcelFileDescriptor.AutoCloseInputStream(
            InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command),
        ).use { it.readBytes() }
    }
}
