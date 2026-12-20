package app.infra.ir

import app.infra.core.ProtocolCommand
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Encodes every row of the irdb snapshot the researchers downloaded (if it is still on disk), passing
 * the irdb protocol name unchanged as IMPORT_MAPPING.md section 1 says, and reports the share of
 * rows that render. Writes a per-protocol report to build/irdb-coverage.txt.
 */
class IrdbCoverageTest {

    @Test
    fun everyIrdbRowEncodes() {
        // irdb snapshot locations: ours (ir/build/irdb-cache, see the progress log), the TV pipeline
        // cache, or the researchers' old download folder.
        val candidates = listOf(File("build/irdb-cache/x"), File("../tools/pipeline/buttons/.cache"), File("../docs/research/_tmp/irdb"))
        val root = candidates.filter { it.isDirectory }.flatMap { dir ->
            dir.walkTopDown().maxDepth(3).filter { it.isDirectory && it.name == "codes" && File(it, "Sony").isDirectory }.toList()
        }.firstOrNull()
        assumeTrue("irdb snapshot not present", root != null)
        var rows = 0
        var ok = 0
        val failures = HashMap<String, MutableMap<String, Int>>()
        root!!.walkTopDown().filter { it.isFile && it.name.endsWith(".csv") }.forEach { f ->
            f.readLines().drop(1).forEach { line ->
                val cols = line.split(',')
                if (cols.size < 5) return@forEach
                // functionname may itself contain commas: the last four columns are fixed.
                val n = cols.size
                val protocol = cols[n - 4]
                val d = cols[n - 3].trim().toLongOrNull()
                val s = cols[n - 2].trim().toLongOrNull()
                val fn = cols[n - 1].trim().toLongOrNull()
                if (d == null || s == null || fn == null) return@forEach
                rows++
                val params = buildMap {
                    if (d >= 0) put("D", d)
                    if (s >= 0) put("S", s)
                    if (fn >= 0) put("F", fn)
                }
                try {
                    Encoders.default.encode(ProtocolCommand(protocol, params), 0)
                    ok++
                } catch (e: IllegalArgumentException) {
                    val reason = (e.message ?: "?").replace(Regex("=\\d+"), "=N")
                    failures.getOrPut(protocol) { HashMap() }.merge(reason, 1, Int::plus)
                }
            }
        }
        val report = StringBuilder()
        report.append("irdb rows: $rows, encoded: $ok (${"%.2f".format(100.0 * ok / rows)}%)\n")
        for ((p, reasons) in failures.entries.sortedByDescending { it.value.values.sum() }) {
            report.append("$p: ${reasons.values.sum()} rows\n")
            reasons.entries.sortedByDescending { it.value }.take(5).forEach { report.append("    ${it.value} x ${it.key}\n") }
        }
        File("build").mkdirs()
        File("build/irdb-coverage.txt").writeText(report.toString())
        println(report)
        assertTrue("only ${100.0 * ok / rows}% of irdb rows encode", ok >= rows * 0.98)
    }
}
