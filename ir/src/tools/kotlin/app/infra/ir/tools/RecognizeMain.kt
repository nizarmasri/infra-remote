package app.infra.ir.tools

import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 * `./gw :ir:recognize -Pin=/abs/in.jsonl -Pout=/abs/out.jsonl`
 *
 * Input: JSON Lines `{"id": "...", "carrierHz": 38000, "pattern": [us, ...]}`.
 * Output, one line per input line, same order:
 * `{"id": "...", "protocol": "NEC1", "params": {"D": 4, "S": 251, "F": 8}, "press": 0,
 *   "split": {"firstEntries": 68, "repeatEntries": 4, "repeats": 2, "unmatchedEntries": 0}}`
 * or `{"id": "...", "protocol": null}` (plus `"error"` if the line could not be read).
 */
fun main(args: Array<String>) {
    require(args.size == 2) { "usage: recognize <in.jsonl> <out.jsonl>" }
    val input = File(args[0])
    val output = File(args[1])
    val recognizer = Recognizer()
    if (recognizer.unsupported.isNotEmpty()) System.err.println("recognizer: no model for ${recognizer.unsupported}")
    val threads = maxOf(1, Runtime.getRuntime().availableProcessors() - 1)
    val pool = Executors.newFixedThreadPool(threads)
    val started = System.nanoTime()
    var total = 0
    var recognised = 0
    try {
        input.bufferedReader().use { reader ->
            output.bufferedWriter().use { writer ->
                while (true) {
                    val batch = ArrayList<String>(4096)
                    while (batch.size < 4096) {
                        val line = reader.readLine() ?: break
                        if (line.isNotBlank()) batch += line
                    }
                    if (batch.isEmpty()) break
                    val futures = batch.chunked(256).map { chunk -> pool.submit(Callable { chunk.map { processLine(recognizer, it) } }) }
                    for (f in futures) for ((json, ok) in f.get()) {
                        writer.write(json)
                        writer.newLine()
                        total++
                        if (ok) recognised++
                    }
                }
            }
        }
    } finally {
        pool.shutdown()
    }
    val secs = (System.nanoTime() - started) / 1e9
    System.err.println("recognize: $recognised of $total recognised in ${"%.1f".format(secs)} s -> ${output.absolutePath}")
}

internal fun processLine(recognizer: Recognizer, line: String): Pair<String, Boolean> {
    var id: Any? = null
    return try {
        @Suppress("UNCHECKED_CAST")
        val obj = MiniJson.parse(line) as Map<String, Any?>
        id = obj["id"]
        val carrier = (obj["carrierHz"] as? Number)?.toInt() ?: 0
        val pattern = (obj["pattern"] as List<*>).map { (it as Number).toInt() }.toIntArray()
        val r = recognizer.recognize(carrier, pattern)
        if (r == null) {
            MiniJson.write(linkedMapOf("id" to id, "protocol" to null)) to false
        } else {
            MiniJson.write(
                linkedMapOf(
                    "id" to id,
                    "protocol" to r.protocol,
                    "params" to r.params,
                    "press" to r.press,
                    "split" to linkedMapOf(
                        "firstEntries" to r.firstEntries,
                        "repeatEntries" to r.repeatEntries,
                        "repeats" to r.repeats,
                        "unmatchedEntries" to r.unmatchedEntries,
                    ),
                ),
            ) to true
        }
    } catch (e: Exception) {
        MiniJson.write(linkedMapOf("id" to id, "protocol" to null, "error" to (e.message ?: e.toString()))) to false
    }
}
