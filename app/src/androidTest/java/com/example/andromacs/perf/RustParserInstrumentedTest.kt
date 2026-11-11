package com.example.andromacs.perf

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.core.parser.OrgParser
import com.example.andromacs.core.parser.OrgParseConfig
import com.example.andromacs.core.parser.RustOrgParserEngine
import com.example.andromacs.core.parser.RustParseCache
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Замер на устройстве: Kotlin-парсер против Rust-ядра и кэша разбора
 * (S-015 §10, T-089). Файл — реальный `home.org` (412 KiB, 10 831 строка),
 * тот же, что в пробах T-077/T-078; проба пропускает себя без файла.
 */
@RunWith(AndroidJUnit4::class)
class RustParserInstrumentedTest {

    @Test
    fun rustVsKotlinOnDevice() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.getExternalFilesDir(null), "home.org")
        assumeTrue("fixture missing at ${file.absolutePath}", file.isFile)
        val content = file.readText()
        val bytes = file.readBytes()
        val lines = file.readLines()
        println("PROBE: lines=${lines.size} bytes=${bytes.size}")

        // The native core must be present in the instrumented run — the APK
        // carries liborg_parser.so for the device ABI.
        assumeTrue(
            "the Rust core is not available (${com.example.andromacs.core.parser.NativeOrgParser.loadFailure})",
            RustOrgParserEngine.isAvailable,
        )

        repeat(4) { round ->
            val kotlin = timedMs { OrgParser.parse(lines, "home.org") }
            val rust = timedMs { RustOrgParserEngine.parseText(content, "home.org", OrgParseConfig.DEFAULT) }
            println("PROBE round $round: kotlin=$kotlin ms | rust=$rust ms | ratio=x${kotlin.toDouble() / rust.coerceAtLeast(1)}")
        }

        // The parse cache: a cold miss (parse + write), then a warm hit.
        val cacheDir = File(context.cacheDir, "probe-parser-cache")
        val cache = RustParseCache(cacheDir)
        cacheDir.mkdirs()
        val cold = timedMs {
            RustOrgParserEngine.parseCached(cache, bytes, "home.org", OrgParseConfig.DEFAULT)
        }
        val warm = timedMs {
            RustOrgParserEngine.parseCached(cache, bytes, "home.org", OrgParseConfig.DEFAULT)
        }
        val cacheFile = cache.fileFor("home.org")
        println("PROBE cache: cold=$cold ms | warm=$warm ms | file=${cacheFile.length()} bytes")
        check(cacheFile.isFile) { "the cache file must be written" }
        cacheFile.delete()
    }

    private fun timedMs(block: () -> Unit): Long {
        val start = System.nanoTime()
        block()
        return (System.nanoTime() - start) / 1_000_000
    }
}
