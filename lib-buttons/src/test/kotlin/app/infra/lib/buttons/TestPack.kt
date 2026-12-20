package app.infra.lib.buttons

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/** The real pack, memory-mapped read-only like the app does with the asset. */
object TestPack {
    val file: File = File("../app/src/main/assets/irdb/buttons.pack")

    val buffer: ByteBuffer by lazy {
        RandomAccessFile(file, "r").use { raf ->
            raf.channel.map(FileChannel.MapMode.READ_ONLY, 0, raf.length())
        }
    }

    val bytes: ByteArray by lazy { file.readBytes() }

    val library: ButtonLibrary by lazy { ButtonLibrary(buffer) }

    /** name -> (min, max, has default) for each parameter, from the encoder's generated table. */
    val parameters: Map<String, Map<String, Triple<Long, Long, Boolean>>> by lazy {
        val f = File("../ir/PROTOCOL_PARAMETERS.txt")
        if (!f.exists()) return@lazy emptyMap()
        f.readLines().filter { it.isNotBlank() && !it.startsWith("#") }.associate { line ->
            val parts = line.split("\t")
            val specs = parts.getOrElse(3) { "" }.split(" ").mapNotNull { tok ->
                val m = Regex("""^(\w+):(-?\d+)\.\.(-?\d+)(?:=(\S+))?$""").find(tok) ?: return@mapNotNull null
                if (m.groupValues[4] == "toggle") return@mapNotNull null
                m.groupValues[1] to Triple(m.groupValues[2].toLong(), m.groupValues[3].toLong(), m.groupValues[4].isNotEmpty())
            }.toMap()
            parts[0] to specs
        }
    }

    val supported: Set<String> by lazy {
        val f = File("../ir/SUPPORTED_PROTOCOLS.txt")
        if (f.exists()) f.readLines().filter { it.isNotBlank() }.toSet() else emptySet()
    }
}
