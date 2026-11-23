package com.example.andromacs.feature.mx

import android.content.ContentValues
import android.graphics.Bitmap
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.feature.buffer.BufferEntry
import com.example.andromacs.feature.buffer.BufferListModel
import com.example.andromacs.feature.buffer.BufferView
import com.example.andromacs.ui.theme.AndromacsTheme
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Visual sanity captures of the M-x buffer UI (S-041 §7, T-240, docs/15
 * §Режимы п.2): the REAL [MxBufferSheet] and [MxPaletteSheet] render on the
 * emulator in light and dark themes; full-screen PNGs are written for the
 * executor to READ (фон/читаемость/маркеры).
 *
 * The T-239 [com.example.andromacs.feature.occur.OccurVisualTest] pattern:
 * MediaStore publication (Gradle uninstalls the app after the connected run,
 * filesDir dies with it); NO uiautomator dump (testing-flaky.md п.19); the
 * sheet is a separate window — its position below the status bar is verified
 * by reading the screenshot, not by boundsInWindow (п.18).
 *
 * Artifacts (pulled by the executor, not committed):
 * /sdcard/Pictures/t240-{light,dark}-{buffer-sheet,palette}.png,
 * /sdcard/Pictures/t240-light-buffer-sheet-empty.png.
 */
@RunWith(AndroidJUnit4::class)
class MxVisualTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private val buffers = listOf(
        BufferEntry("second.org", BufferView.EDITOR),
        BufferEntry("demo.org", BufferView.OUTLINE),
        BufferEntry(BufferListModel.OCCUR_PATH, BufferView.OUTLINE),
        BufferEntry("notes/nested.org", BufferView.OUTLINE),
    )

    private fun capture(name: String) {
        composeRule.waitForIdle()
        Thread.sleep(700)
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val bitmap = automation.takeScreenshot()
        val file = File(context.filesDir, "$name.png")
        FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$name.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES)
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        requireNotNull(uri) { "MediaStore insert failed" }
        context.contentResolver.openOutputStream(uri)!!.use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bitmap.recycle()
        assertTrue("screenshot must not be empty", file.length() > 0)
    }

    private fun setBufferSheet(dark: Boolean, empty: Boolean = false) {
        composeRule.setContent {
            AndromacsTheme(darkTheme = dark) {
                MxBufferSheet(
                    buffers = if (empty) emptyList() else buffers,
                    dirtyPaths = if (empty) emptySet() else setOf("second.org"),
                    currentPath = if (empty) null else "second.org",
                    onDismiss = {},
                    onBufferClick = {},
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun bufferSheet_light() {
        setBufferSheet(dark = false)
        capture("t240-light-buffer-sheet")
    }

    @Test
    fun bufferSheet_dark() {
        setBufferSheet(dark = true)
        capture("t240-dark-buffer-sheet")
    }

    @Test
    fun bufferSheet_empty_light() {
        setBufferSheet(dark = false, empty = true)
        capture("t240-light-buffer-sheet-empty")
    }

    /** The outline palette filtered to the new buffer commands (22 total). */
    private fun setPalette(dark: Boolean) {
        composeRule.setContent {
            AndromacsTheme(darkTheme = dark) {
                MxPaletteSheet(
                    commands = MxCommands.ALL,
                    onDismiss = {},
                    onCommand = {},
                )
            }
        }
        composeRule.waitForIdle()
        // Фильтр до захвата: новые команды видны в кадре (паттерн реального
        // использования; длинный список над IME композит только видимые строки).
        composeRule.onNodeWithTag("mx-input").performTextInput("буфер")
        composeRule.waitForIdle()
    }

    @Test
    fun palette_light() {
        setPalette(dark = false)
        capture("t240-light-palette")
    }

    @Test
    fun palette_dark() {
        setPalette(dark = true)
        capture("t240-dark-palette")
    }
}