package com.example.andromacs.feature.editor

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Debug
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.KeyEvent as AndroidKeyEvent
import android.view.Window
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import com.example.andromacs.core.logging.AppLog
import com.example.andromacs.core.logging.LogRecord
import com.example.andromacs.ui.theme.AndromacsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * Перф-проба пути клавиши (T-393, AC-10): цена одного коммита `performTextInput`
 * в оконном редакторе как функция от размера документа. Канон — эмулятор
 * (ADR-0014: «где», не «сколько»); числа — PROBE-строки logcat и
 * docs/11-performance.md (гейт-базы).
 *
 * Что меряется на 14 коммитов после 60 разогревочных:
 * - кадры окна (`FrameMetrics`): число, сумма `TOTAL_DURATION` и работа
 *   UI-потока (input+animation+layout+draw) на клавишу, самый длинный кадр —
 *   без накладных `waitForIdle`;
 * - мусор и число GC на клавишу (`Debug.getRuntimeStats`);
 * - журнал: `perf.editor.keystroke` — среднее и максимум sync.
 *
 * Ассерты — только корректность (введённый текст в поле); времени стражи
 * этой пробы не держат: стражи регресса — счётчик материализаций и аллокации
 * в JVM-тестах (`EditorBufferPackedKeystrokeTest`, `EditorViewModelPackedKeystrokeTest`).
 *
 * Порядок методов фиксирован по имени: вариант `T1` первым даёт цену мелкого
 * файла в холодном процессе, `T2` — в разогретом, после остальных вариантов
 * набора; с ним сравнивают варианты набора. `U-yank`/`T3` — то же для `C-y`
 * (review круга 1, M-1): запись yank на большом файле против мелкого; в окно
 * измерения попадают только они — поле обязано вырасти ровно на 14 вставок.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class EditorTypingPerfProbeTest : EditorScreenTestBase() {

    private class NoopSaveRepository : EditorSaveRepository {
        override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome =
            SaveOutcome.Saved(
                SaveSuccess(relativePath, FileFingerprint.of(bytes), revision = 6L, usedFallback = false),
            )
    }

    /** Длинные строки: окно режется по байтовому лимиту (65 КиБ). */
    private fun wide(lines: Int): String =
        (0 until lines).joinToString("") { "line %04d %s %s\n".format(it, "filler", "x".repeat(160)) }

    /**
     * Форма домашнего файла владельца: заголовок с TODO и тегами, SCHEDULED,
     * drawer с ID, две строки текста — 7 строк на запись, ~38 байт на строку.
     * Каждая запись кончается переводом строки (ревью круга 3: записи были
     * склеены, и заголовки со второго стояли внутри строки).
     */
    private fun homeLike(entries: Int): String =
        (0 until entries).joinToString("") {
            """
            * TODO Заголовок задачи номер ${"%05d".format(it)} :work:home:
            SCHEDULED: <2026-12-${"%02d".format(it % 28 + 1)} Mon 09:00>
            :PROPERTIES:
            :ID: probe-${"%08d".format(it)}
            :END:
            Какой-то текст заметки, достаточно длинный, чтобы быть похожим на реальный.
            Ещё строка с [[id:probe-x][ссылкой]] и *жирным* текстом заметки.
            """.trimIndent() + "\n"
        }

    private fun stat(key: String): Long =
        Debug.getRuntimeStats()?.get(key)?.toLongOrNull() ?: -1L

    private class Frames {
        var count = 0
        var totalNanos = 0L
        var workNanos = 0L
        var longestNanos = 0L
        var inputNanos = 0L
        var animationNanos = 0L
        var layoutNanos = 0L
        var drawNanos = 0L
        var syncNanos = 0L
        var commandNanos = 0L
        var swapNanos = 0L
        var delayNanos = 0L

        /** `TOTAL_DURATION` minus the four measured phases (T-395, circle 1). */
        val otherNanos: Long get() = maxOf(0L, totalNanos - workNanos)
    }

    private fun type(ch: Char) {
        composeRule.onNodeWithTag("editor-text").performTextInput(ch.toString())
        composeRule.waitForIdle()
    }

    /** `C-x C-s`, как их даёт аппаратная клавиатура. */
    private fun saveWithEmacsKeys() {
        for (key in intArrayOf(AndroidKeyEvent.KEYCODE_X, AndroidKeyEvent.KEYCODE_S)) {
            composeRule.onNodeWithTag("editor-text").performKeyPress(
                KeyEvent(AndroidKeyEvent(0L, 0L, AndroidKeyEvent.ACTION_DOWN, key, 0, AndroidKeyEvent.META_CTRL_ON)),
            )
            composeRule.waitForIdle()
        }
    }

    /** Системный буфер с внешней копией: `C-y` импортирует его в ring (T-324). */
    private fun setClipboard(text: String) {
        val manager = InstrumentationRegistry.getInstrumentation().targetContext
            .getSystemService(ClipboardManager::class.java)
        manager.setPrimaryClip(ClipData.newPlainText("test", text))
    }

    /** `C-y`, как его даёт аппаратная клавиатура (review T-393 M-1: запись yank). */
    private fun yankWithEmacsKeys() {
        composeRule.onNodeWithTag("editor-text").performKeyPress(
            KeyEvent(AndroidKeyEvent(0L, 0L, AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_Y, 0, AndroidKeyEvent.META_CTRL_ON)),
        )
        composeRule.waitForIdle()
    }

    /**
     * Печатает цену команды на документе [text]: [typed] коммитов [commit]
     * после разогрева (60 букв, и ещё [warm] тех же коммитов впустую — для
     * команды, которая не печать) — числа не должны зависеть от того, каким
     * по счёту в процессе идёт вариант.
     *
     * Корректность и только: [expected] обязано оказаться в поле, и поле
     * обязано вырасти за измеряемые коммиты ровно на [typed] × [growth] знаков
     * — так измеренные коммиты отличимы от разогревочных (ревью круга 2, N-1:
     * ассерт по одному тексту подтверждал только разогрев).
     */
    private fun probe(
        label: String,
        text: String,
        typed: Int = 14,
        saveAfter: Int? = null,
        warm: Int = 0,
        growth: Int = 1,
        commit: (Int) -> Unit = { type(('a' + it % 26)) },
        expected: String = "abcdefghijklmnopqrstuvwxyz".take(typed.coerceAtMost(26)),
        unit: String = "key",
        highlight: Boolean = true,
        warmUp: Int = 60,
    ) {
        EditorHighlightSwitch.set(highlight)
        // Журнал — тот же экземпляр, что держит экран (AppLog.reset() его подменил бы);
        // записи прежних вариантов и классов не должны попасть в строку highlight.
        AppLog.log.clearRecent()
        composeRule.setContent {
            AndromacsTheme {
                EditorRoute(
                    relativePath = "todo.org",
                    repository = FakeRouteRepository(text),
                    saveRepository = NoopSaveRepository(),
                    onBack = {},
                    initialStartLine = null,
                    narrowingSession = NarrowingSession(),
                )
            }
        }
        composeRule.waitUntil(60_000) {
            composeRule.onAllNodesWithTag("editor-text").fetchSemanticsNodes().isNotEmpty()
        }
        emacsFocusAndHome()
        // Разогрев: JIT, кэши, первые раскладки. Числа не должны зависеть от того,
        // каким по счёту в процессе идёт вариант.
        repeat(warmUp) { type('w') }
        repeat(warm) { commit(it) }
        composeRule.waitForIdle()

        val geometry = fieldGeometry()
        val frames = Frames()
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        val listener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
            if (metrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 0L) {
                frames.count++
                frames.totalNanos += metrics.getMetric(FrameMetrics.TOTAL_DURATION)
                frames.inputNanos += metrics.getMetric(FrameMetrics.INPUT_HANDLING_DURATION)
                frames.animationNanos += metrics.getMetric(FrameMetrics.ANIMATION_DURATION)
                frames.layoutNanos += metrics.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION)
                frames.drawNanos += metrics.getMetric(FrameMetrics.DRAW_DURATION)
                frames.workNanos += metrics.getMetric(FrameMetrics.INPUT_HANDLING_DURATION) +
                    metrics.getMetric(FrameMetrics.ANIMATION_DURATION) +
                    metrics.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION) +
                    metrics.getMetric(FrameMetrics.DRAW_DURATION)
                frames.syncNanos += metrics.getMetric(FrameMetrics.SYNC_DURATION)
                frames.commandNanos += metrics.getMetric(FrameMetrics.COMMAND_ISSUE_DURATION)
                frames.swapNanos += metrics.getMetric(FrameMetrics.SWAP_BUFFERS_DURATION)
                frames.delayNanos += metrics.getMetric(FrameMetrics.UNKNOWN_DELAY_DURATION)
                frames.longestNanos = maxOf(frames.longestNanos, metrics.getMetric(FrameMetrics.TOTAL_DURATION))
            }
        }
        val window = (composeRule as AndroidComposeTestRule<*, *>).activity.window
        window.addOnFrameMetricsAvailableListener(listener, handler)

        // T-395: время полосного скана на этом устройстве — записи этого варианта
        // от старта (одна запись на 20 сканов: мс / строк полосы / спанов).
        println(
            "PROBE highlight [$label] " +
                AppLog.log.recentRecords().filter { it.name == HighlightDiagnostics.PERF_HIGHLIGHT }
                    .joinToString(",") { record ->
                        val timing = record as LogRecord.Timing
                        "${timing.durationMillis}ms/${timing.attributes[HighlightDiagnostics.ATTR_LINES]}lines/" +
                            "${timing.attributes[HighlightDiagnostics.ATTR_SPANS]}spans"
                    },
        )
        // Тот же экземпляр журнала, что держит экран (AppLog.reset() его подменил бы).
        AppLog.log.clearRecent()
        AppLog.log.resetCounters()
        val alloc0 = stat("art.gc.bytes-allocated")
        val gc0 = stat("art.gc.gc-count")
        for (index in 0 until typed) {
            if (saveAfter == index) saveWithEmacsKeys()
            commit(index)
        }
        composeRule.waitForIdle()
        Thread.sleep(400)
        composeRule.waitForIdle()
        window.removeOnFrameMetricsAvailableListener(listener)
        val alloc1 = stat("art.gc.bytes-allocated")
        val gc1 = stat("art.gc.gc-count")
        val keystroke = AppLog.log.stat(EditorKeystrokeDiagnostics.PERF_KEYSTROKE)

        // Корректность и только: все считанные коммиты дошли до поля.
        composeRule.onNodeWithTag("editor-text").assertTextContains(expected, substring = true)
        val grown = fieldGeometry().text.length - geometry.text.length
        assertEquals(
            "$label: the measured commits put $grown chars into the field",
            typed * growth,
            grown,
        )
        val perKey = { nanos: Long -> nanos / 1e6 / typed }
        println(
            "PROBE typing [$label] doc=${text.length / 1024}KiB/${text.count { it == '\n' }} lines, " +
                "field=${geometry.text.length} chars/${geometry.text.count { it == '\n' } + 1} lines | " +
                "frames ${frames.count} (x${"%.1f".format(frames.count / typed.toDouble())}/$unit), " +
                "total frame ${"%.0f".format(perKey(frames.totalNanos))} ms/$unit, " +
                "UI work ${"%.0f".format(perKey(frames.workNanos))} ms/$unit, " +
                "longest frame ${"%.0f".format(frames.longestNanos / 1e6)} ms | " +
                "phases input/anim/layout/draw/other " +
                "${"%.1f".format(perKey(frames.inputNanos))}/" +
                "${"%.1f".format(perKey(frames.animationNanos))}/" +
                "${"%.1f".format(perKey(frames.layoutNanos))}/" +
                "${"%.1f".format(perKey(frames.drawNanos))}/" +
                "${"%.1f".format(perKey(frames.otherNanos))} ms/$unit | " +
                "render sync/cmd/swap " +
                "${"%.1f".format(perKey(frames.syncNanos))}/" +
                "${"%.1f".format(perKey(frames.commandNanos))}/" +
                "${"%.1f".format(perKey(frames.swapNanos))} ms/$unit, " +
                "unknown-delay ${"%.1f".format(perKey(frames.delayNanos))} ms/$unit | " +
                "alloc ${(alloc1 - alloc0) / 1024 / typed} KiB/$unit, gcs=${gc1 - gc0} | " +
                "journal sync avg=${keystroke?.averageMillis}ms max=${keystroke?.maxMillis}ms " +
                "(n=${keystroke?.count})",
        )
        println(
            "PROBE sync   [$label] durationMs=" +
                AppLog.log.recentRecords().filter { it.name == EditorKeystrokeDiagnostics.PERF_KEYSTROKE }
                    .joinToString(",") { (it as LogRecord.Timing).durationMillis.toString() } +
                " editMs=" +
                AppLog.log.recentRecords().filter { it.name == EditorKeystrokeDiagnostics.PERF_KEYSTROKE }
                    .joinToString(",") { it.attributes[EditorKeystrokeDiagnostics.ATTR_EDIT_MS].orEmpty() },
        )
    }

    @Test
    fun a_smallFileFirst() = probe("T1 small: 420 lines x ~38B, first in the process", homeLike(60))

    @Test
    fun b_homeLike() = probe("U  home-like 10.8k lines x ~38B", homeLike(1_543))

    @Test
    fun c_wideShort() = probe("A  2300 x 177B, one window 65 KiB", wide(2_300))

    @Test
    fun d_wideLong() = probe("L  10000 x 177B, the same window", wide(10_000))

    @Test
    fun e_longSessionWithSave() {
        // 60 коммитов, save на 25-м: растёт ли цена клавиши с глубиной истории undo.
        probe("U-long  home-like, 60 commits, save at 25", homeLike(1_543), typed = 60, saveAfter = 25)
    }

    @Test
    fun f_smallFileAgain() = probe("T2 small: 420 lines, after the typing variants", homeLike(60))

    /** Строка, насыщенная ссылками, длины [length]: худший вход инлайн-скана (ревью круга 2, M-2). */
    private fun denseLine(length: Int): String =
        "<https://a.co> ".repeat(length / 15) + "x".repeat(length % 15)

    @Test
    fun i_denseLinesUnderTheInlineLimit() {
        // Строки по 10 000 знаков, ровно под пределом FR-C4: инлайн-скан идёт по всем,
        // и раскладка поля с тысячами спанов стоят секунды (T-395: известный остаток,
        // не подсветка — то же было и до круга 2). Здесь важно время скана в записях
        // `perf.editor.highlight`; поэтому мало клавиш.
        val line = denseLine(10_000)
        probe("P  10 x 10,000 B link-dense, the inline limit", (0 until 10).joinToString("\n") { line } + "\n", typed = 4, warmUp = 8)
    }

    @Test
    fun j_denseLinesOverTheInlineLimit() {
        // Строки по 62 000 знаков: выше предела FR-C4, инлайн-скан пропускается.
        val line = denseLine(62_000)
        probe("Q  5 x 62,000 B link-dense, over the inline limit", (0 until 5).joinToString("\n") { line } + "\n", typed = 4, warmUp = 8)
    }

    /** Что лежит в системном буфере для `C-y`: две строки, как убитые строки. */
    private val yanked = "* TODO вставленная строка заметки :probe:\nтекст вставки,\n"

    @Test
    fun g_yankOnHomeLike() {
        // Review M-1: `C-y` писал документ целиком; теперь — одна правка диапазона.
        setClipboard(yanked)
        probe(
            "U-yank  home-like 10.8k lines, 14 x C-y",
            homeLike(1_543),
            warm = 14,
            growth = yanked.length,
            commit = { yankWithEmacsKeys() },
            expected = yanked.repeat(28),
            unit = "cmd",
        )
    }

    @Test
    fun h_yankOnSmallFile() {
        setClipboard(yanked)
        probe(
            "T3 small: 420 lines, 14 x C-y",
            homeLike(60),
            warm = 14,
            growth = yanked.length,
            commit = { yankWithEmacsKeys() },
            expected = yanked.repeat(28),
            unit = "cmd",
        )
    }

    /** Эталон «поля без transformation» на устройстве: один кадр на клавишу. */
    @Test
    fun k_wideShortWithoutHighlight() {
        probe("A-off  2300 x 177B, highlight off", wide(2_300), highlight = false)
    }

    @Test
    fun l_homeLikeWithoutHighlight() {
        probe("U-off  home-like 10.8k lines, highlight off", homeLike(1_543), highlight = false)
    }

    @After
    fun highlightBackOn() {
        EditorHighlightSwitch.set(true)
    }
}
