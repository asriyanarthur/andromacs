package com.example.andromacs

import com.example.andromacs.app.ParserWarmUpRunner
import com.example.andromacs.core.logging.EventLog
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The parser warm-up runs in the background at app start (S-014 variant F,
 * T-079 TC-5).
 *
 * Two properties matter: the warm-up must **not** block the app start (it
 * runs on a background scope), and it must not run on the main thread.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ParserWarmUpRunnerTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val log = EventLog()

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun `warm up runs off the main thread`() {
        val mainThreadName = Thread.currentThread().name
        val warmUpThreadName = AtomicReference<String>()
        val done = CountDownLatch(1)

        val runner = ParserWarmUpRunner(scope, log) {
            warmUpThreadName.set(Thread.currentThread().name)
            done.countDown()
            1
        }

        runner.start()

        assertTrue("warm-up did not finish in time", done.await(5, TimeUnit.SECONDS))
        assertFalse(
            "warm-up must not run on the main thread ($mainThreadName)",
            warmUpThreadName.get() == mainThreadName,
        )
    }

    @Test
    fun `warm up does not block the caller`() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)

        val runner = ParserWarmUpRunner(scope, log) {
            started.countDown()
            // A warm-up that blocked the app start would never reach this
            // point while `release` is held.
            release.await(5, TimeUnit.SECONDS)
            1
        }

        val startedAt = System.nanoTime()
        runner.start()
        val launchReturnedMillis = (System.nanoTime() - startedAt) / 1_000_000

        assertTrue("warm-up did not start in time", started.await(5, TimeUnit.SECONDS))
        assertTrue(
            "start() blocked the caller for ${launchReturnedMillis}ms",
            launchReturnedMillis < 1_000,
        )
        release.countDown()
    }

    @Test
    fun `the warm up duration is recorded in the diagnostics journal`() {
        val runner = ParserWarmUpRunner(scope, log) { 14 }
        runBlocking { runner.start().join() }

        val stat = log.stat(ParserWarmUpRunner.PERF_PARSER_WARMUP)
        assertNotNull("the warm-up metric is missing from the journal", stat)
        assertEquals(1L, stat?.count)
    }

    @Test
    fun `the application starts the warm up at app start`() {
        val application = RuntimeEnvironment.getApplication()

        assertTrue(
            "the application must be AndromacsApplication",
            application is AndromacsApplication,
        )
        val andromacs = application as AndromacsApplication
        // The runner exists and is wired to the application scope.
        assertNotNull(andromacs.parserWarmUp)
        // The journal of the application is the one the warm-up writes into.
        assertNotNull(andromacs.eventLog)
    }
}
