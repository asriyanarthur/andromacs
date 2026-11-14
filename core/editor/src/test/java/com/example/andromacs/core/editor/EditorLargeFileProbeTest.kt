package com.example.andromacs.core.editor

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

/**
 * Measuring probe for the editor hot path on a large document (T-150, ADR-0014).
 *
 * The editor keeps the whole file in one immutable [EditorBuffer] and shows it
 * in a single `BasicTextField`; every keystroke re-serialises the document in
 * several places. This probe prints the cost of each step so the numbers can be
 * compared with the budgets in `docs/11-performance.md`.
 *
 * Fixture: **synthetic** `test-fixtures/org/large-400k.org` — 399 KiB / 10 831
 * lines, committed to git (deterministic generator; mimics the shape of the
 * user's `home.org`: sections, TODO headlines, planning lines, properties
 * drawers, src blocks). A personal `test-fixtures/perf/home.org` is measured
 * too when present; otherwise that part is skipped.
 *
 * This is a **probe, not a benchmark**: assertions only check correctness, never
 * wall-clock time (emulator/CI are noisy). Numbers are printed as the
 * `perf.editor.*` table used in the task report and docs/11.
 *
 * T-152 adds the cache cases of S-028 (FR-1…FR-3): the editable string is one
 * instance per buffer, dirty reads after the first hit the per-buffer cache,
 * and the keystroke row is measured on the post-T-152 path (no per-keystroke
 * serialisation of the document).
 */
class EditorLargeFileProbeTest {

    private data class Measured(val millis: Double)

    /** Runs [block] a few times and returns the best (least noisy) run. */
    private fun measure(block: () -> Unit): Measured {
        block() // warm-up: JIT, class loading
        var best = Double.MAX_VALUE
        repeat(RUNS) {
            val started = System.nanoTime()
            block()
            val elapsed = (System.nanoTime() - started) / 1_000_000.0
            if (elapsed < best) best = elapsed
        }
        return Measured(best)
    }

    private fun row(name: String, ms: Double, comment: String): String =
        "%-42s %8.2f ms   %s".format(name, ms, comment)

    private fun allocRow(name: String, bytes: Long, comment: String): String =
        "%-42s %8.1f KiB  %s".format(name, bytes / 1024.0, comment)

    private val threadBean =
        java.lang.management.ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean

    /** Bytes allocated by the current thread while [block] runs (JVM counter). */
    private inline fun allocated(block: () -> Unit): Long {
        val before = threadBean.currentThreadAllocatedBytes
        block()
        return threadBean.currentThreadAllocatedBytes - before
    }

    private fun probeFile(label: String, path: Path) {
        val bytes = Files.readAllBytes(path)
        val sizeKb = bytes.size / 1024
        val sourceText = String(bytes, Charsets.UTF_8)

        // --- load path -------------------------------------------------------
        var buffer: EditorBuffer = EditorBuffer.fromBytes(bytes)
        val fromBytes = measure { buffer = EditorBuffer.fromBytes(bytes) }

        // --- opened document is shown: editableText per recomposition --------
        var editable = ""
        val normalizedSource = sourceText.replace("\r\n", "\n")
        val editableText = measure { editable = buffer.editableText() }
        assertEquals(normalizedSource, editable)

        // The screen compares the field value with the freshly built text.
        val textEquals = measure { check(editable == normalizedSource) }

        // --- dirty state: isDirty serialises the whole document --------------
        val isDirty = measure { check(!buffer.isDirty) }

        // --- save path -------------------------------------------------------
        val toBytes = measure { check(buffer.toBytes().contentEquals(bytes)) }
        assertTrue(buffer.lineCount > 10_000, "fixture must be a large document")
        val lineCount = buffer.lineCount

        // --- allocations per step (JVM thread allocation counter) ------------
        var held: EditorBuffer? = null
        val loadAlloc = allocated { held = EditorBuffer.fromBytes(bytes) }
        val editableAlloc = allocated { editable = buffer.editableText() }
        val dirtyAlloc = allocated { check(!buffer.isDirty) }
        val saveAlloc = allocated { check(buffer.toBytes().contentEquals(bytes)) }
        // Heap retained by the buffer itself (source bytes are alive on both sides).
        held = null
        val retainedBuffer = measureRetained { held = EditorBuffer.fromBytes(bytes) }
        check(held != null)
        // What a full 16 MiB undo budget would retain (≈40 snapshots of this file).
        var retainedSnapshots: List<EditorBuffer>? = null
        val undoBudgetSteps = EditHistory.DEFAULT_MAX_BYTES / buffer.toBytes().size
        val retainedBudget = measureRetained {
            retainedSnapshots = (1..undoBudgetSteps).map { buffer.replaceLine(0, "snapshot $it") }
        }
        check(retainedSnapshots != null)

        // --- keystroke: one character typed in the middle of the document ---
        val editedText = editable.substring(0, editable.length / 2) + "x" +
            editable.substring(editable.length / 2)
        var edited: EditorBuffer = buffer
        val withEditableText = measure { edited = buffer.withEditableText(editedText) }
        assertNotSame(buffer, edited)
        assertEquals(editedText, edited.editableText())
        // The app's `onTextChanged` also builds the history snapshot (toBytes).
        val recordOne = measure { EditHistory(buffer).record(edited) }
        // Whole per-keystroke path as the app runs it: rebuild buffer, snapshot,
        // then the dirty check the recomposition performs.
        val keystrokeAlloc = allocated {
            val next = buffer.withEditableText(editedText)
            EditHistory(buffer).record(next)
            check(next.isDirty)
        }

        // --- T-152: caches (S-028 TC-2/TC-3, FR-1/FR-2) ----------------------
        // Same buffer version → the same string instance, zero allocations.
        val editableFirst = buffer.editableText()
        check(buffer.editableText() === editableFirst) {
            "editableText must be cached per buffer instance"
        }
        val editableCachedAlloc = allocated { check(buffer.editableText() === editableFirst) }
        // Dirty: one computation per buffer; repeat reads allocate nothing.
        check(!buffer.isDirty)
        val dirtyCachedAlloc = allocated { check(!buffer.isDirty) }
        // After a keystroke the size already differs, so dirty is decided
        // without serialising the document.
        val editedForDirty = buffer.withEditableText(editedText)
        val dirtyAfterEditAlloc = allocated { check(editedForDirty.isDirty) }
        check(editedForDirty.serializedSize == editedForDirty.toBytes().size) {
            "serializedSize must match toBytes()"
        }

        // --- keystroke through the line API (outline/T-028 style) ------------
        var replaced = buffer
        val replaceLine = measure { replaced = buffer.replaceLine(lineCount / 2, "replaced line") }
        var inserted = buffer
        val insertLine = measure { inserted = buffer.insertLine(lineCount / 2, "inserted line") }
        assertEquals(lineCount, replaced.lineCount)
        assertEquals(lineCount + 1, inserted.lineCount)

        // --- narrowed mode: a 200-line window -------------------------------
        val window = EditorWindow(1_000, 1_200)
        val windowText = measure { buffer.windowText(window) }
        val windowTyped = buffer.windowText(window) + "y\n"
        var windowReplaced = buffer
        val replaceWindow = measure { windowReplaced = buffer.replaceWindow(window, windowTyped) }
        // The 200-line window is replaced by its 200 lines plus a new one.
        assertEquals(lineCount + 1, windowReplaced.lineCount)
        // Insert at a window boundary takes the "empty range" branch (full text()).
        val emptyWindow = EditorWindow(1_100, 1_100)
        val insertAtBoundary = measure { buffer.replaceWindow(emptyWindow, "new\n") }

        // --- undo history on the large document ------------------------------
        var history = EditHistory(buffer)
        val historyRecords = measure {
            history = EditHistory(buffer)
            var current = buffer
            repeat(HISTORY_RECORDS) { index ->
                current = history.record(
                    current.replaceLine(0, "edit $index of the first line"),
                )
            }
        }
        val undoCount = history.undoCount
        val retainedBytes = undoRetainedBytes(buffer, undoCount)
        // Undo still returns a consistent document.
        val undone = history.undo()
        assertTrue(undone != null)
        var restoredBytes = 0L
        val historyUndo = measure { restoredBytes = history.buffer.toBytes().size.toLong() }
        assertTrue(restoredBytes > 0)

        // --- memory: retained by the undo stack vs one document -------------
        // (Covered above: retainedBuffer and the 16 MiB-budget snapshot model.)

        println(
            """
            |
            |=== editor large-file probe: $label ===
            |файл: ${path.fileName} — $sizeKb KiB, $lineCount строк
            |${"-".repeat(96)}
            |${row("perf.editor.buffer (fromBytes)", fromBytes.millis, "открытие: байты → строки")}
            |${row("editor.editableText (кэш T-152)", editableText.millis, "строка поля: 1 раз на буфер, не на recomposition")}
            |${row("editor.text.equals", textEquals.millis, "сравнение поля с текстом буфера (LaunchedEffect)")}
            |${row("editor.isDirty (кэш T-152)", isDirty.millis, "dirty из кэша буфера; сериализация — только при равном размере")}
            |${row("perf.editor.serialize (toBytes)", toBytes.millis, "сохранение / dirty baseline")}
            |${row("editor.keystroke.withEditableText", withEditableText.millis, "один символ: split + сравнение списков (нормализация только при CR)")}
            |${row("editor.keystroke.history.record", recordOne.millis, "record → serializedSize (без сериализации)")}
            |${row("editor.edit.replaceLine", replaceLine.millis, "правка одной строки (списки 10k ссылок)")}
            |${row("editor.edit.insertLine", insertLine.millis, "вставка строки (списки 10k ссылок)")}
            |${row("editor.window.windowText", windowText.millis, "narrowed: text() всего файла + substring")}
            |${row("editor.window.replaceWindow", replaceWindow.millis, "narrowed: правка окна 200 строк")}
            |${row("editor.window.insertAtBoundary", insertAtBoundary.millis, "narrowed: вставка в границу (text() всего файла)")}
            |${row("editor.history.record x$HISTORY_RECORDS", historyRecords.millis, "снапшоты на 400 КиБ")}
            |${row("editor.history.undo", historyUndo.millis, "undo → toBytes() восстановленного буфера")}
            |${"-".repeat(96)}
            |выделено за вызов (JVM thread allocation counter):
            |${allocRow("perf.editor.buffer (fromBytes)", loadAlloc, "открытие: decode + split + списки + savedBytes")}
            |${allocRow("editor.editableText (кэш T-152)", editableAlloc, "повторная сборка строки поля — 0")}
            |${allocRow("editor.isDirty (кэш T-152)", dirtyAlloc, "повторный dirty — 0")}
            |${allocRow("perf.editor.serialize (toBytes)", saveAlloc, "одна сериализация")}
            |${allocRow("editor.keystroke (полный путь)", keystrokeAlloc, "withEditableText + record + isDirty")}
            |${allocRow("editor.keystroke: editableText 2-й раз", editableCachedAlloc, "кэш строки поля (T-152, FR-2)")}
            |${allocRow("editor.keystroke: isDirty 2-й раз", dirtyCachedAlloc, "кэш dirty без сериализации (TC-3)")}
            |${allocRow("editor.keystroke: isDirty после правки", dirtyAfterEditAlloc, "short-circuit по размеру (FR-3)")}
            |${allocRow("heap: буфер документа", retainedBuffer, "${"%.2f".format(retainedBuffer.toDouble() / bytes.size)}× файла")}
            |${allocRow("heap: $undoBudgetSteps снапшотов (бюджет 16 MiB)", retainedBudget, "${"%.2f".format(retainedBudget.toDouble() / bytes.size)}× файла")}
            |${"-".repeat(96)}
            |history: undoCount=$undoCount (cap=$HISTORY_RECORDS шагов), логически удерживается ≈ ${retainedBytes / 1024} KiB (${undoCount + 1} × $sizeKb KiB)
            |ожидание по бюджету 16 MiB: ≈ $undoBudgetSteps шагов по $sizeKb KiB — фактически меньше (см. отчёт)
            |T-152: keystroke в слое буфера = parse [text] (1 проход) + serializedSize (1 проход);
            |       сериализаций на символ — 0 (dirty решается сравнением размера, EditHistory берёт serializedSize)
            |""".trimMargin(),
        )
    }

    /** Serialized bytes a history with [undoCount] steps logically references. */
    private fun undoRetainedBytes(buffer: EditorBuffer, undoCount: Int): Long =
        (undoCount + 1).toLong() * buffer.toBytes().size

    /**
     * Rough retained-size estimate: used heap right after filling the undo
     * stack with [HISTORY_RECORDS] snapshots (GC forced on both sides).
     */
    private inline fun measureRetained(fill: () -> Unit): Long {
        val runtime = Runtime.getRuntime()
        System.gc()
        Thread.sleep(50)
        val before = runtime.totalMemory() - runtime.freeMemory()
        // Keep the history alive past the GC by storing it in a local that the
        // measurement reads afterwards.
        fill()
        System.gc()
        Thread.sleep(50)
        val after = runtime.totalMemory() - runtime.freeMemory()
        return (after - before).coerceAtLeast(0)
    }

    // --- tests ---------------------------------------------------------------

    @Test
    fun `synthetic large fixture probe`() {
        probeFile("синтетический large-400k.org", FixturePaths.org(SYNTHETIC_FIXTURE))
    }

    @Test
    fun `real home org probe (skipped when the personal file is absent)`() {
        val fixture = realFixture() ?: return
        probeFile("реальный home.org", fixture)
    }

    @Test
    fun `synthetic fixture keeps byte-exact round trip`() {
        val bytes = Files.readAllBytes(FixturePaths.org(SYNTHETIC_FIXTURE))
        val buffer = EditorBuffer.fromBytes(bytes)
        assertTrue(buffer.toBytes().contentEquals(bytes))
        assertEquals(10_831, buffer.lineCount)
    }

    private fun realFixture(): Path? {
        val candidates = buildList {
            System.getProperty("andromacs.perf.fixtures.dir")?.let { add(Paths.get(it)) }
            add(Paths.get("test-fixtures/perf/home.org"))
            add(Paths.get("../test-fixtures/perf/home.org"))
            add(Paths.get("../../test-fixtures/perf/home.org"))
        }
        return candidates
            .map { it.toAbsolutePath().normalize() }
            .firstOrNull { Files.isRegularFile(it) }
    }

    private companion object {
        const val SYNTHETIC_FIXTURE = "large-400k.org"

        /** Best-of-N: one warm-up run plus this many measured runs. */
        const val RUNS = 3

        /** 16 MiB / ~400 KiB ≈ 40 snapshots; 100 records exercise eviction. */
        const val HISTORY_RECORDS = 100
    }
}
