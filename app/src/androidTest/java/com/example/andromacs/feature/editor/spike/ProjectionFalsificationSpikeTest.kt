package com.example.andromacs.feature.editor.spike

import android.view.KeyEvent as AndroidKeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Candidate B is deliberately unsafe control, never a production fallback. */
@RunWith(AndroidJUnit4::class)
class ProjectionFalsificationSpikeTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @After
    fun closeSoftKeyboard() {
        runCatching { androidx.test.espresso.Espresso.closeSoftKeyboard() }
    }

    private val raw = "* Head\nSECRET\nbody\n* Tail\n"
    private val visible = "* Head\nbody\n* Tail\n"
    private var value by mutableStateOf(TextFieldValue(raw, TextRange(7)))

    private val mapping = object : OffsetMapping {
        override fun originalToTransformed(offset: Int): Int = when {
            offset <= 7 -> offset
            offset <= 14 -> 7
            else -> offset - 7
        }

        override fun transformedToOriginal(offset: Int): Int =
            if (offset <= 7) offset else offset + 7
    }

    private val transformation = VisualTransformation { original ->
        val text = original.text
        TransformedText(AnnotatedString(text.removeRange(7, 14)), mapping)
    }

    private fun show() {
        value = TextFieldValue(raw, TextRange(7))
        composeRule.setContent {
            BasicTextField(
                value = value,
                onValueChange = { value = it },
                visualTransformation = transformation,
                modifier = Modifier.fillMaxWidth().height(220.dp).testTag("projection-raw-control"),
            )
        }
        composeRule.waitForIdle()
    }

    private fun inputConnection(): InputConnection {
        composeRule.onNodeWithTag("projection-raw-control").performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle { value = value.copy(selection = TextRange(7)) }
        val connection = composeRule.runOnUiThread {
            val view = composeRule.activity.currentFocus
                ?: composeRule.activity.window.decorView.findFocus()
            val created = view?.onCreateInputConnection(EditorInfo())
            assertNotNull("No real InputConnection; focus=$view", created)
            created!!
        }
        composeRule.runOnUiThread { connection.setSelection(7, 7) }
        composeRule.waitForIdle()
        return connection
    }

    @Test
    fun semanticsAndAutofill_keepRawHiddenTextDespiteVisibleEditableText() {
        show()
        val config = composeRule.onNodeWithTag("projection-raw-control").fetchSemanticsNode().config
        assertEquals(visible, config[SemanticsProperties.EditableText].text)
        assertEquals(raw, config[SemanticsProperties.InputText].text)
        assertTrue(config[SemanticsProperties.InputText].text.contains("SECRET"))
        assertFalse(config[SemanticsProperties.EditableText].text.contains("SECRET"))
    }

    @Test
    fun realInputConnection_readsAndComposesHiddenRawTextAtVisibleJoint() {
        show()
        val connection = inputConnection()
        composeRule.runOnUiThread {
            assertEquals("SECRET\nbody\n* Tail\n", connection.getTextAfterCursor(100, 0)?.toString())
            // Non-empty transformed selection avoids the separately recorded
            // zero-width cursor-anchor crash; raw [6,8) still contains hidden 'S'.
            connection.setSelection(6, 8)
        }
        composeRule.waitForIdle()
        composeRule.runOnUiThread { assertTrue(connection.setComposingText("X", 1)) }
        composeRule.waitForIdle()
        assertEquals("* HeadXECRET\nbody\n* Tail\n", value.text)
        assertFalse(value.text.contains("SECRET"))
    }

    @Test
    fun hardwareDeleteAtVisibleJoint_deletesHiddenRawCharacter() {
        show()
        inputConnection()
        composeRule.onNodeWithTag("projection-raw-control").performKeyPress(
            KeyEvent(AndroidKeyEvent(0L, 0L, AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_FORWARD_DEL, 0)),
        )
        composeRule.waitForIdle()
        assertEquals("* Head\nECRET\nbody\n* Tail\n", value.text)
    }

    @Test
    fun rawSelectionInsideFold_isAnInvisibleCaretAtTheSameTransformedOffset() {
        show()
        composeRule.runOnIdle { value = value.copy(selection = TextRange(10)) }
        composeRule.waitForIdle()
        val config = composeRule.onNodeWithTag("projection-raw-control").fetchSemanticsNode().config
        assertEquals(TextRange(10), config[SemanticsProperties.TextSelectionRange])
        assertEquals(7, mapping.originalToTransformed(config[SemanticsProperties.TextSelectionRange].start))
        assertEquals(7, mapping.originalToTransformed(7))
        assertEquals(7, mapping.originalToTransformed(14))
    }
}
