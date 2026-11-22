package com.example.andromacs.core.emacs

import com.example.andromacs.core.parser.AgendaEntry
import com.example.andromacs.core.parser.AgendaGroups
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlin.time.Duration.Companion.milliseconds

/** Engine agenda mapping and native fallback strategy (T-048). */
class EmacsAgendaTest {

    private val today = LocalDate.of(2026, 10, 29)
    private val weekEnd = today.plusDays(7)

    private fun item(
        title: String,
        date: String?,
        path: String = "notes/plan.org",
        line: Int = 1,
        todo: String? = "TODO",
    ) = AgendaItem(
        path = path,
        startLine = line,
        title = title,
        date = date,
        todo = todo,
    )

    @Test
    fun `engine entries are grouped like the native agenda`() {
        val result = AgendaBuildResult(
            entries = listOf(
                item("Future", "2026-11-02"),
                item("No date", null),
                item("Today", "2026-10-29"),
                item("Overdue", "2026-10-20"),
                item("Later", "2026-12-01"),
            ),
        )

        val groups = EmacsAgendaMapper.toGroups(result, today, weekEnd)

        assertEquals(listOf("Overdue"), groups.overdue.map { it.headline })
        assertEquals(listOf("Today"), groups.today.map { it.headline })
        assertEquals(listOf("Future"), groups.thisWeek.map { it.headline })
        assertEquals(listOf("No date"), groups.noDate.map { it.headline })
        assertEquals(4, groups.totalCount)
    }

    @Test
    fun `grouping keeps due order path and start line`() {
        val result = AgendaBuildResult(
            entries = listOf(
                item("B second file", "2026-10-20", path = "b.org", line = 9),
                item("A first file", "2026-10-20", path = "a.org", line = 3),
                item("Same file later line", "2026-10-20", path = "a.org", line = 7),
                item("Older", "2026-10-10", path = "c.org", line = 1),
            ),
        )

        val groups = EmacsAgendaMapper.toGroups(result, today, weekEnd)

        assertEquals(
            listOf("Older", "A first file", "Same file later line", "B second file"),
            groups.overdue.map { it.headline },
        )
        assertEquals(listOf("c.org", "a.org", "a.org", "b.org"), groups.overdue.map { it.filePath })
        assertEquals(listOf(1, 3, 7, 9), groups.overdue.map { it.startLine })
    }

    /**
     * T-232 (S-021 FR-5 ред. M50): `agenda/build` returns **active entries
     * only** — the bridge drops done states per the file's own `#+TODO:`
     * workflow (`andromacs-bridge--active-p`). The mapper therefore keeps every
     * entry that has a keyword (no global set here) and maps it as active;
     * keyword-less/blank entries are no agenda candidates.
     */
    @Test
    fun `keyword-less entries are excluded, engine entries are active by contract`() {
        val result = AgendaBuildResult(
            entries = listOf(
                item("No keyword", "2026-10-29", todo = null),
                item("Blank keyword", "2026-10-29", todo = "  "),
                item("Active", "2026-10-29", todo = "TODO"),
                item("Custom workflow", "2026-10-29", todo = "CANCELLED"),
            ),
        )

        val groups = EmacsAgendaMapper.toGroups(result, today, weekEnd)

        assertEquals(listOf("Active", "Custom workflow"), groups.today.map { it.headline })
        assertTrue(groups.today.all { !it.isDone })
    }

    @Test
    fun `active and inactive org dates are parsed without time and weekday`() {
        val result = AgendaBuildResult(
            entries = listOf(
                item("Active", "<2026-10-29 Thu 18:00 +1w>"),
                item("Inactive", "[2026-10-29 Thu]"),
                item("Malformed", "tomorrow"),
            ),
        )

        val groups = EmacsAgendaMapper.toGroups(result, today, weekEnd)

        assertEquals(listOf("Active", "Inactive"), groups.today.map { it.headline })
        assertEquals(listOf("Malformed"), groups.noDate.map { it.headline })
    }

    @Test
    fun `unsafe mirror paths are dropped`() {
        val result = AgendaBuildResult(
            entries = listOf(
                item("Traversal", "2026-10-29", path = "../secret.org"),
                item("Absolute", "2026-10-29", path = "/etc/passwd"),
                item("Home", "2026-10-29", path = "~/notes.org"),
                item("Safe", "2026-10-29", path = "notes/plan.org"),
            ),
        )

        val groups = EmacsAgendaMapper.toGroups(result, today, weekEnd)

        assertEquals(listOf("Safe"), groups.today.map { it.headline })
    }

    @Test
    fun `engine request payload carries only the query`() {
        val request = EmacsCall.AgendaBuild(AgendaBuildParams("")).toRequest(id = 7)
        val encoded = JsonRpcCodec.encodeNdjson(request)

        assertTrue(encoded.contains("\"query\""), encoded)
        assertTrue(!encoded.contains("content"), encoded)
        assertTrue(!encoded.contains("body"), encoded)
        assertTrue(!encoded.contains("path"), encoded)
    }

    @Test
    fun `available engine result wins and native is not called`() = runBlocking {
        val engine = FakeEmacsEngine()
        engine.enqueueSuccess(
            AgendaBuildResult(entries = listOf(item("From Emacs", "2026-10-29"))),
        )
        var nativeCalls = 0

        val result = loader(engine) { nativeCalls++ ; groupsOf("Native") }.load(today)

        assertEquals(AgendaSource.EMACS, result.source)
        assertEquals(listOf("From Emacs"), result.groups.today.map { it.headline })
        assertNull(result.engineError)
        assertEquals(0, nativeCalls)
    }

    @Test
    fun `unavailable engine falls back to native without a request`() = runBlocking {
        val engine = FakeEmacsEngine(initialAvailability = EngineAvailability.UNAVAILABLE)
        var nativeCalls = 0

        val result = loader(engine) { nativeCalls++; groupsOf("Native") }.load(today)

        assertEquals(AgendaSource.NATIVE, result.source)
        assertEquals(listOf("Native"), result.groups.today.map { it.headline })
        assertNull(result.engineError)
        assertEquals(1, nativeCalls)
    }

    @Test
    fun `starting engine falls back to native`() = runBlocking {
        val engine = FakeEmacsEngine(initialAvailability = EngineAvailability.STARTING)
        var nativeCalls = 0

        val result = loader(engine) { nativeCalls++; groupsOf("Native") }.load(today)

        assertEquals(AgendaSource.NATIVE, result.source)
        assertEquals(1, nativeCalls)
    }

    @Test
    fun `stale mirror skips the engine and falls back`() = runBlocking {
        val engine = FakeEmacsEngine()
        var nativeCalls = 0
        val source = EmacsAgendaSource(
            engine = { engine },
            timeout = 1_000.milliseconds,
            freshness = { false },
        )

        val result = AgendaLoader(
            native = { nativeCalls++; groupsOf("Native") },
            engine = source,
        ).load(today)

        assertEquals(AgendaSource.NATIVE, result.source)
        assertTrue(result.engineStale)
        assertNull(result.engineError)
        assertEquals(1, nativeCalls)
    }

    @Test
    fun `fresh mirror still uses the engine`() = runBlocking {
        val engine = FakeEmacsEngine()
        engine.enqueueSuccess(
            AgendaBuildResult(entries = listOf(item("From Emacs", "2026-10-29"))),
        )
        var nativeCalls = 0
        val source = EmacsAgendaSource(
            engine = { engine },
            timeout = 1_000.milliseconds,
            freshness = { true },
        )

        val result = AgendaLoader(
            native = { nativeCalls++; groupsOf("Native") },
            engine = source,
        ).load(today)

        assertEquals(AgendaSource.EMACS, result.source)
        assertFalse(result.engineStale)
        assertEquals(0, nativeCalls)
    }

    @Test
    fun `custom query is sent as-is and mapped`() = runBlocking {
        val delegate = FakeEmacsEngine()
        delegate.enqueueSuccess(
            AgendaBuildResult(
                entries = listOf(item("Queried", "2026-10-29")),
            ),
        )
        val queries = mutableListOf<String>()
        val recording = object : EmacsEngine by delegate {
            override suspend fun agendaBuild(
                request: AgendaBuildParams,
                timeout: kotlin.time.Duration,
            ): EngineResult<AgendaBuildResult> {
                queries += request.query
                return delegate.agendaBuild(request, timeout)
            }
        }
        val source = EmacsAgendaSource(engine = { recording })

        val result = source.loadQuery("TODO=\"work\"", today)

        assertEquals(listOf("TODO=\"work\""), queries)
        val loaded = assertIs<EmacsAgendaLoad.Loaded>(result)
        assertEquals(listOf("Queried"), loaded.groups.today.map { it.headline })
    }

    @Test
    fun `query reports unavailable stale and failure separately`() = runBlocking {
        val unavailable = EmacsAgendaSource(
            engine = { FakeEmacsEngine(initialAvailability = EngineAvailability.UNAVAILABLE) },
        )
        assertEquals(
            EmacsAgendaLoad.Unavailable,
            unavailable.loadQuery("x", today),
        )

        val stale = EmacsAgendaSource(
            engine = { FakeEmacsEngine() },
            freshness = { false },
        )
        assertEquals(EmacsAgendaLoad.Stale, stale.loadQuery("x", today))

        val failing = FakeEmacsEngine()
        failing.enqueueError(RpcError.of(EmacsErrorCode.PARSE, "bad query"))
        val failed = EmacsAgendaSource(engine = { failing }).loadQuery("x", today)
        assertEquals("bad query", assertIs<EmacsAgendaLoad.Failed>(failed).reason)
    }

    @Test
    fun `engine error falls back to native and is reported`() = runBlocking {
        val engine = FakeEmacsEngine()
        engine.enqueueError(RpcError.of(EmacsErrorCode.PARSE, "Bad agenda"))
        var nativeCalls = 0

        val result = loader(engine) { nativeCalls++; groupsOf("Native") }.load(today)

        assertEquals(AgendaSource.NATIVE, result.source)
        assertEquals("Bad agenda", result.engineError)
        assertEquals(1, nativeCalls)
    }

    @Test
    fun `engine timeout falls back to native quickly`() = runBlocking {
        val engine = FakeEmacsEngine(delayMillis = 5_000)
        engine.enqueueSuccess(AgendaBuildResult(entries = emptyList()))
        var nativeCalls = 0
        val started = System.nanoTime()

        val result = loader(engine, timeoutMillis = 30) {
            nativeCalls++
            groupsOf("Native")
        }.load(today)

        val elapsedMillis = (System.nanoTime() - started) / 1_000_000
        assertEquals(AgendaSource.NATIVE, result.source)
        assertEquals(1, nativeCalls)
        assertTrue(result.engineError != null, "timeout should be reported")
        assertTrue(elapsedMillis < 2_000, "fallback took ${elapsedMillis}ms")
    }

    @Test
    fun `truncated engine answer is marked and still used`() = runBlocking {
        val engine = FakeEmacsEngine()
        engine.enqueueSuccess(
            AgendaBuildResult(
                entries = listOf(item("From Emacs", "2026-10-29")),
                truncated = true,
            ),
        )

        val result = loader(engine) { groupsOf("Native") }.load(today)

        assertEquals(AgendaSource.EMACS, result.source)
        assertTrue(result.truncated, "engine truncation must reach the UI")
        assertNull(result.engineError)
    }

    @Test
    fun `agenda codec reads the additive truncated field and defaults to false`() {
        val base = """{"entries":[{"path":"a.org","startLine":1,"title":"T","todo":"TODO"}]}"""
        val truncated =
            """{"entries":[{"path":"a.org","startLine":1,"title":"T","todo":"TODO"}],"truncated":true}"""
        val legacy = """{"entries":[]}"""

        assertEquals(false, agendaResult(base)?.truncated)
        assertEquals(true, agendaResult(truncated)?.truncated)
        assertEquals(false, agendaResult(legacy)?.truncated)
    }

    @Test
    fun `agenda timeout defaults to three seconds (OQ-016)`() {
        assertEquals(3_000, EmacsAgendaSource.DEFAULT_TIMEOUT.inWholeMilliseconds)
        assertEquals(3_000, EmacsClientConfig().agendaTimeout.inWholeMilliseconds)
    }

    @Test
    fun `no engine configured uses the native path only`() = runBlocking {
        val result = AgendaLoader(native = { groupsOf("Native") }, engine = null).load(today)

        assertEquals(AgendaSource.NATIVE, result.source)
        assertNull(result.engineError)
    }

    private fun loader(
        engine: EmacsEngine,
        timeoutMillis: Long = 1_000,
        native: suspend (LocalDate) -> AgendaGroups,
    ): AgendaLoader = AgendaLoader(
        native = native,
        engine = EmacsAgendaSource(
            engine = { engine },
            timeout = timeoutMillis.milliseconds,
        ),
    )

    private fun agendaResult(json: String): AgendaBuildResult? {
        val decoded = JsonRpcCodec.decode("""{"jsonrpc":"2.0","id":1,"result":$json}""")
        val message = (decoded as DecodeResult.Success).message as JsonRpcMessage.Response
        return EmacsResultCodec.agendaBuild(message.response.result)
    }

    private fun groupsOf(title: String): AgendaGroups = AgendaGroups(
        today = listOf(
            AgendaEntry(
                headline = title,
                filePath = "native.org",
                startLine = 1,
                dueDate = today,
                todoKeyword = "TODO",
                isOverdue = false,
                isToday = true,
                isThisWeek = true,
            ),
        ),
    )
}
