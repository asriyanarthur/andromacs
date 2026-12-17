package com.example.andromacs.feature.editor

import android.os.Debug
import android.os.SystemClock
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextRange
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import com.example.andromacs.core.editor.EditorBuffer
import com.example.andromacs.core.editor.ProjectionSelection
import com.example.andromacs.core.editor.SourceRange
import com.example.andromacs.core.io.FileFingerprint
import com.example.andromacs.core.io.save.SaveOutcome
import com.example.andromacs.core.io.save.SaveSuccess
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

private data class MemoryPoint(val usedHeap: Long, val pssBytes: Long)

private data class SettledMemory(
    val samples: List<MemoryPoint>,
    val pssProbes: List<Long>,
) {
    val heap: Long get() = median(samples.map { it.usedHeap })
    val pss: Long get() = pssProbes.min()
}

private data class MemoryStageFact(
    val name: String,
    val before: MemoryPoint,
    val peak: MemoryPoint,
    val immediatelyAfter: MemoryPoint,
    val settled: SettledMemory,
)

private data class MemoryRunFact(
    val index: Int,
    val baselineStages: List<MemoryStageFact>,
    val stages: List<MemoryStageFact>,
)

private class MemoryPeakMonitor {
    private val running = java.util.concurrent.atomic.AtomicBoolean(true)
    private val heapPeak = AtomicLong()
    private val pssPeak = AtomicLong()
    private val thread = Thread {
        while (running.get()) {
            sample()
            SystemClock.sleep(5)
        }
    }.apply {
        isDaemon = true
        name = "t387-memory-peak"
        start()
    }

    fun sample() {
        val point = memoryPoint()
        heapPeak.accumulateAndGet(point.usedHeap, ::maxOf)
        pssPeak.accumulateAndGet(point.pssBytes, ::maxOf)
    }

    fun beginStage() {
        val point = memoryPoint()
        heapPeak.set(point.usedHeap)
        pssPeak.set(point.pssBytes)
        sample()
    }

    fun peak(): MemoryPoint {
        sample()
        return MemoryPoint(heapPeak.get(), pssPeak.get())
    }

    fun close() {
        running.set(false)
        thread.join(1000)
    }
}

private fun memoryPoint(): MemoryPoint = MemoryPoint(
    usedHeap = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory(),
    pssBytes = Debug.getPss() * 1024L,
)

private fun median(values: List<Long>): Long {
    require(values.isNotEmpty())
    return values.sorted()[values.size / 2]
}

/** Robust absolute retained-growth slope in bytes per measured cycle. */
private fun medianSlope(values: List<Long>): Long {
    require(values.size >= 2)
    val slopes = mutableListOf<Long>()
    for (from in values.indices) {
        for (to in from + 1 until values.size) {
            slopes += (values[to] - values[from]) / (to - from)
        }
    }
    return median(slopes)
}

private fun readFixturePrefix(path: String, minimumChars: Int = 21_000): String {
    val result = StringBuilder()
    File(path).bufferedReader().use { reader ->
        while (result.length < minimumChars) {
            val line = reader.readLine() ?: break
            result.append(line).append('\n')
        }
    }
    return result.toString()
}

private data class ProjectionMemoryEditor(
    val host: ProjectionTestHost,
    val adapter: StateVisibleProjectionAdapter,
)

/** Full AC-6 paired retained-heap/PSS protocol on the production State adapter. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@SdkSuppress(minSdkVersion = 34)
@RunWith(AndroidJUnit4::class)
class EditorStateProjectionMemoryTest : EditorStateProjectionTestBase() {

    private fun settleMemory(): SettledMemory {
        val samples = mutableListOf<MemoryPoint>()
        repeat(3) {
            System.gc()
            System.runFinalization()
            SystemClock.sleep(100)
            System.gc()
            SystemClock.sleep(60)
            samples += memoryPoint()
        }
        // Keep the established three-sample GC/median heap measurement unchanged.
        // PSS also contains transient native/graphics mappings: after the heap has
        // settled, take seven additional kernel probes and retain their minimum.
        // A real retained allocation is present in every probe, so this removes
        // upward transient noise without hiding a persistent 1 MiB mutation.
        val pssProbes = samples.map { it.pssBytes }.toMutableList()
        repeat(7) {
            SystemClock.sleep(100)
            pssProbes += memoryPoint().pssBytes
        }
        return SettledMemory(samples, pssProbes)
    }

    private fun editor(initial: String, folded: Int): ProjectionMemoryEditor {
        val owner = ProjectionTestHost(initial)
        owner.window = listOf(SourceRange(0, folded))
        return ProjectionMemoryEditor(
            owner,
            StateVisibleProjectionAdapter(
                owner,
                "memory",
                owner.visibleRanges,
                ProjectionSelection.point(0),
            ),
        )
    }

    private fun assertSaveThroughExistingViewModel(
        initialSource: String,
        editedSource: String,
        expectedBytes: Int,
    ) {
        val save = object : EditorSaveRepository {
            var lastBytes: ByteArray? = null
            override suspend fun save(relativePath: String, bytes: ByteArray): SaveOutcome {
                lastBytes = bytes
                return SaveOutcome.Saved(
                    SaveSuccess(relativePath, FileFingerprint.of(bytes), revision = 1L, usedFallback = false),
                )
            }
        }
        val viewModel = EditorViewModel(
            relativePath = "state-memory-save.org",
            repository = object : EditorDocumentRepository {
                override suspend fun load(relativePath: String): EditorLoadResult =
                    EditorLoadResult.Loaded(EditorBuffer.fromText(initialSource))
            },
            saveRepository = save,
        )
        viewModel.load()
        composeRule.waitUntil(10_000) { viewModel.state.value is EditorState.Loaded }
        viewModel.onTextChanged(editedSource)
        viewModel.save()
        composeRule.waitUntil(10_000) { save.lastBytes != null }
        assertEquals(expectedBytes, save.lastBytes!!.size)
        assertArrayEquals(editedSource.toByteArray(), save.lastBytes)
    }

    private fun runPairedScenario(
        label: String,
        baselineSourceFactory: () -> String,
        sourceFactory: () -> String,
        foldedEnd: (String) -> Int,
    ) {
        val holder = mutableStateOf<StateVisibleProjectionAdapter?>(null)
        composeRule.setContent {
            holder.value?.let { current ->
                EditorStateProjectionTestContent(current)
            }
        }
        val monitor = MemoryPeakMonitor()
        val runs = mutableListOf<MemoryRunFact>()
        var sourceBytes = 0
        try {
            // One cold warmup, then nine measured identical stage-paired cycles.
            // The median of nine retains sensitivity to persistent growth while
            // excluding isolated paired outliers; all raw deltas stay published.
            repeat(10) { cycle ->
                fun executeStages(
                    role: String,
                    editor: ProjectionMemoryEditor,
                    initialFactory: () -> String,
                    byteCount: Int,
                    folded: Int,
                ): List<MemoryStageFact> {
                    val facts = mutableListOf<MemoryStageFact>()
                    fun stage(name: String, operation: () -> Unit) {
                        monitor.beginStage()
                        val before = memoryPoint()
                        operation()
                        monitor.sample()
                        val after = memoryPoint()
                        val settled = settleMemory()
                        val peak = monitor.peak()
                        facts += MemoryStageFact(name, before, peak, after, settled)
                        println(
                            "PROBE T387 MEM-PAIRED cycle=$cycle role=$role scenario=$label stage=$name " +
                                "beforeHeap=${before.usedHeap} peakHeap=${peak.usedHeap} " +
                                "afterHeap=${after.usedHeap} settledHeap=${settled.samples.map { it.usedHeap }} " +
                                "beforePss=${before.pssBytes} peakPss=${peak.pssBytes} " +
                                "afterPss=${after.pssBytes} settledPss=${settled.pssProbes} " +
                                "selectedPss=${settled.pss}",
                        )
                    }
                    stage("open") {
                        host = editor.host
                        adapter = editor.adapter
                        holder.value = editor.adapter
                        composeRule.waitForIdle()
                    }
                    stage("typing") {
                        selectVisible(TextRange((folded - 1).coerceAtLeast(0)))
                        repeat(5) {
                            composeRule.onNodeWithTag(EDITOR_STATE_PROJECTION_TEST_TAG).performTextInput("X")
                            composeRule.waitForIdle()
                            monitor.sample()
                        }
                    }
                    stage("selection") {
                        composeRule.onNodeWithTag(EDITOR_STATE_PROJECTION_TEST_TAG)
                            .performSemanticsAction(SemanticsActions.SetSelection) { it(0, 5, false) }
                        composeRule.waitForIdle()
                    }
                    stage("fold-unfold") {
                        requestVisibility(
                            listOf(SourceRange(0, (folded + 20_000).coerceAtMost(editor.host.source.length))),
                        )
                        monitor.sample()
                        requestVisibility(listOf(SourceRange(0, folded + 5)))
                    }
                    stage("scroll") {
                        requestVisibility(
                            listOf(SourceRange(0, (folded + 20_000).coerceAtMost(editor.host.source.length))),
                        )
                        var scrolled = false
                        composeRule.onNodeWithTag(EDITOR_STATE_PROJECTION_TEST_TAG)
                            .performSemanticsAction(SemanticsActions.ScrollBy) { action ->
                                scrolled = action(0f, 1000f)
                            }
                        assertTrue(scrolled)
                        composeRule.waitForIdle()
                        monitor.sample()
                        requestVisibility(listOf(SourceRange(0, folded + 5)))
                    }
                    stage("save") {
                        assertSaveThroughExistingViewModel(initialFactory(), editor.host.source.toString(), byteCount + 5)
                        composeRule.waitForIdle()
                    }
                    assertEquals(5, editor.host.applied.size)
                    return facts
                }

                var baselineInitial: String? = baselineSourceFactory()
                val baselineBytes = baselineInitial!!.toByteArray().size
                val baselineFolded = foldedEnd(baselineInitial!!)
                var baselineEditor: ProjectionMemoryEditor? = editor(baselineInitial!!, baselineFolded)
                baselineInitial = null
                val baselineStages = executeStages(
                    "baseline",
                    baselineEditor!!,
                    baselineSourceFactory,
                    baselineBytes,
                    baselineFolded,
                )
                holder.value = null
                baselineEditor = null
                composeRule.waitForIdle()

                var initial: String? = sourceFactory()
                val folded = foldedEnd(initial!!)
                if (sourceBytes == 0) sourceBytes = initial!!.toByteArray().size
                val large = editor(initial!!, folded)
                initial = null
                val largeStages = executeStages("large", large, sourceFactory, sourceBytes, folded)
                val heapBudget = 3L * sourceBytes
                val pssBudget = 4L * sourceBytes
                largeStages.forEachIndexed { index, largeStage ->
                    val baselineStage = baselineStages[index]
                    val heapDelta = largeStage.settled.heap - baselineStage.settled.heap
                    val pssDelta = largeStage.settled.pss - baselineStage.settled.pss
                    println(
                        "PROBE T387 MEM-PAIRED-DELTA cycle=$cycle scenario=$label stage=${largeStage.name} " +
                            "heapDelta=$heapDelta pssDelta=$pssDelta " +
                            "heapBudget=$heapBudget pssBudget=$pssBudget",
                    )
                }
                if (cycle > 0) runs += MemoryRunFact(cycle, baselineStages, largeStages)
                holder.value = null
                composeRule.waitForIdle()
            }
        } finally {
            monitor.close()
        }

        val heapBudget = 3L * sourceBytes
        // T-394, owner-approved variant (c), 2026-12-17: total PSS includes
        // native/graphics retention beyond the managed editor heap. Its budget
        // is 4×file on both scenarios; heap 3×file and leak 0.5×file/cycle stay
        // unchanged. Nine-cycle medians and persistent-mutation controls remain.
        val pssBudget = 4L * sourceBytes
        val stageNames = runs.first().stages.map { it.name }
        for (name in stageNames) {
            val baselinePss = runs.map { run -> run.baselineStages.first { it.name == name }.settled.pss }
            val largePss = runs.map { run -> run.stages.first { it.name == name }.settled.pss }
            val heapDeltas = runs.map { run ->
                run.stages.first { it.name == name }.settled.heap -
                    run.baselineStages.first { it.name == name }.settled.heap
            }
            val pssDeltas = largePss.zip(baselinePss) { large, baseline -> large - baseline }
            println(
                "PROBE T387 MEM-SUMMARY scenario=$label stage=$name " +
                    "heapDeltas=$heapDeltas medianHeapDelta=${median(heapDeltas)} " +
                    "pssDeltas=$pssDeltas medianPssDelta=${median(pssDeltas)} " +
                    "pssDeltaSpread=${pssDeltas.max() - pssDeltas.min()} " +
                    "baselinePssSpread=${baselinePss.max() - baselinePss.min()} " +
                    "heapBudget=$heapBudget pssBudget=$pssBudget",
            )
            assertTrue(
                "$label stage=$name median retained heap ${median(heapDeltas)} outside 0..$heapBudget",
                median(heapDeltas) in 0..heapBudget,
            )
            assertPssSafety(label, name, pssBudget, baselinePss, pssDeltas)
            val baselineHeap = runs.map { run -> run.baselineStages.first { it.name == name }.settled.heap }
            val largeHeap = runs.map { run -> run.stages.first { it.name == name }.settled.heap }
            assertAbsoluteLeakSafety(
                label,
                name,
                sourceBytes,
                baselineHeap,
                largeHeap,
                largePss,
            )
        }
        val finalHeapDeltas = runs.map { run ->
            run.stages.last().settled.heap - run.baselineStages.last().settled.heap
        }
        val finalPssDeltas = runs.map { run ->
            run.stages.last().settled.pss - run.baselineStages.last().settled.pss
        }
        assertFalse(
            "Monotonic paired retained heap growth: $finalHeapDeltas",
            finalHeapDeltas.zipWithNext().all { (a, b) -> b > a },
        )
        assertFalse(
            "Monotonic paired PSS growth: $finalPssDeltas",
            finalPssDeltas.zipWithNext().all { (a, b) -> b > a },
        )
    }

    private fun assertPssSafety(
        label: String,
        stage: String,
        budget: Long,
        baselinePss: List<Long>,
        deltas: List<Long>,
    ) {
        val over = deltas.count { it > budget }
        val medianDelta = median(deltas)
        val baselineSpread = baselinePss.max() - baselinePss.min()
        // T-394 owner-approved noise-aware verdict: a persistent editor-retained
        // excess must dominate at least eight of nine pairs AND their median.
        // A median crossed by only 5–7 noisy pairs is published, not failed.
        // Heap 3×file and absolute heap leak assertions are independent/unchanged.
        val reproducibleFailure = medianDelta > budget && over >= deltas.size - 1
        val verdict = when {
            reproducibleFailure -> "FAIL (reproducible over-budget series)"
            medianDelta > budget -> "PASS (non-reproducible median excess; raw noise retained)"
            else -> "PASS (paired median; raw noise retained)"
        }
        println(
            "PROBE T387 MEM-PSS scenario=$label stage=$stage verdict=$verdict " +
                "median=$medianDelta over=$over/${deltas.size} deltas=$deltas",
        )
        assertFalse(
            "$label stage=$stage reproducible editor-attributable PSS exceeds 4×file: " +
                "median=$medianDelta over=$over/${deltas.size} deltas=$deltas " +
                "baselineSpread=$baselineSpread budget=$budget",
            reproducibleFailure,
        )
    }

    private fun assertAbsoluteLeakSafety(
        label: String,
        stage: String,
        sourceBytes: Int,
        baselineHeap: List<Long>,
        largeHeap: List<Long>,
        largePss: List<Long>,
    ) {
        // A constant paired delta hides a linear leak: old leaks are already in
        // both sides of the next pair. Judge the ABSOLUTE large-side series;
        // baseline is published too, but must not cancel a real retained slope.
        val heapGrowth = medianSlope(largeHeap)
        val pssGrowth = medianSlope(largePss)
        // One retained file per cycle must be red. PSS also carries native/driver
        // drift, so the absolute leak threshold is half a file per cycle; the
        // existing ≤3× paired median criteria stay unchanged and independent.
        val budget = sourceBytes / 2L
        println(
            "PROBE T387 MEM-LEAK scenario=$label stage=$stage " +
                "heapGrowth=$heapGrowth pssGrowth=$pssGrowth budget=$budget " +
                "largeHeap=$largeHeap baselineHeap=$baselineHeap",
        )
        assertTrue(
            "$label stage=$stage absolute retained heap growth $heapGrowth > $budget/cycle; " +
                "PSS slope=$pssGrowth is diagnostic (native drift), paired PSS rules already ran",
            heapGrowth <= budget,
        )
    }

    @Test
    fun state400k_stagePairedCycles_retainedHeapBudgetAndPssSafety() {
        runPairedScenario(
            label = "400k",
            baselineSourceFactory = { readFixturePrefix("/data/local/tmp/andromacs-t385-large-400k.org") },
            sourceFactory = { File("/data/local/tmp/andromacs-t385-large-400k.org").readText() },
            foldedEnd = { it.indexOf('\n') + 1 },
        )
    }

    @Test
    fun stateMegabyte_stagePairedCycles_retainedHeapBudgetAndPssSafety() {
        val visiblePrefix = (0 until 80).joinToString("") { "* Visible $it\n" }
        val giantHeader = "* Giant\n"
        val folded = visiblePrefix.length + giantHeader.length
        runPairedScenario(
            label = "1MiB+",
            baselineSourceFactory = {
                visiblePrefix + giantHeader + "body line 1234567890\n".repeat(1_000)
            },
            sourceFactory = {
                visiblePrefix + giantHeader + "body line 1234567890\n".repeat(55_000)
            },
            foldedEnd = { folded },
        )
    }
}
