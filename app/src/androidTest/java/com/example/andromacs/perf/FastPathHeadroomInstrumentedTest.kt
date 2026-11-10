package com.example.andromacs.perf

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.andromacs.core.parser.DrawerParser
import com.example.andromacs.core.parser.OrgParser
import com.example.andromacs.core.parser.PlanningParser
import com.example.andromacs.core.parser.SrcBlockParser
import java.io.File
import org.junit.Test
import org.junit.runner.RunWith

/** ВРЕМЕННЫЙ замер на устройстве: headroom быстрого пути (S-014). */
@RunWith(AndroidJUnit4::class)
class FastPathHeadroomInstrumentedTest {

    @Test
    fun headroomOnDevice() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.getExternalFilesDir(null), "home.org")
        if (!file.isFile) {
            println("PROBE: fixture missing at ${file.absolutePath}")
            return
        }
        val lines = file.readLines()
        println("PROBE: lines=${lines.size}")

        repeat(3) { round ->
            val t0 = System.nanoTime()
            OrgParser.parse(lines, "home.org")
            val full = (System.nanoTime() - t0) / 1_000_000

            val t1 = System.nanoTime()
            for (line in lines) {
                SrcBlockParser.parseOpen(line)
                DrawerParser.openName(line)
                DrawerParser.isClose(line)
                PlanningParser.parse(line)
            }
            val blind = (System.nanoTime() - t1) / 1_000_000

            val t2 = System.nanoTime()
            for (line in lines) {
                var i = 0
                while (i < line.length && (line[i] == ' ' || line[i] == '\t')) i++
                if (i >= line.length) continue
                when (line[i]) {
                    '#' -> SrcBlockParser.parseOpen(line)
                    ':' -> {
                        DrawerParser.openName(line)
                        DrawerParser.isClose(line)
                    }
                    in 'A'..'Z' -> PlanningParser.parse(line)
                }
            }
            val dispatched = (System.nanoTime() - t2) / 1_000_000

            println(
                "PROBE round $round: full=$full ms | blind=$blind ms | dispatched=$dispatched ms | " +
                    "saving=${blind - dispatched} ms (${100 * (blind - dispatched) / blind.coerceAtLeast(1)}%)",
            )
        }
    }
}
