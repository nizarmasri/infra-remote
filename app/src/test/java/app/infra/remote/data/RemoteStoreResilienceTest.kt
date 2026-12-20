package app.infra.remote.data

import app.infra.core.ButtonRemote
import app.infra.core.DeviceCategory
import app.infra.core.ProtocolCommand
import app.infra.core.RemoteButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.Executor

/** Regression tests for review findings M1 (failed writes) and m4 (unreadable index). */
class RemoteStoreResilienceTest {

    @get:Rule val tmp = TemporaryFolder()

    private val definition = ButtonRemote(listOf(RemoteButton("POWER", "Power", ProtocolCommand("NEC1", 4, -1, 8))))
    private val codec = SnapshotCodec { _, bytes -> if (bytes.contentEquals(SNAP)) definition else error("bad snapshot") }
    private val errors = ArrayList<String>()
    private val thrown = ArrayList<Throwable>()

    /** Runs tasks inline and records anything that escapes one (on Android that kills the process). */
    private val guarded = Executor { r -> try { r.run() } catch (t: Throwable) { thrown += t } }

    private fun store(dir: File) = FileRemoteStore(dir, codec, guarded, onError = { m, _ -> errors += m })

    private fun FileRemoteStore.addTv(name: String) =
        add(name, DeviceCategory.TV, "samsung", "Samsung", "ref1", "Samsung TV 1", SNAP)

    @Test
    fun failedWritesNeverEscapeAndAreRetriedOnTheNextChange() {
        val dir = tmp.newFolder("store")
        File(dir, FileRemoteStore.SNAP_DIR).mkdirs()
        // A read-only directory stands in for a full disk (ENOSPC): every write fails.
        assumeTrue(dir.setWritable(false) && File(dir, FileRemoteStore.SNAP_DIR).setWritable(false))
        assumeTrue("running as a user that ignores permissions", !File(dir, "probe").let { runCatching { it.createNewFile() }.getOrDefault(false) })

        val s = store(dir)
        val a = s.addTv("Living room TV")
        s.markUsed(a.id)
        s.setUi(a.id, "k", "v")

        assertTrue("an exception escaped a store task: $thrown", thrown.isEmpty())
        assertTrue(errors.isNotEmpty())
        // Memory stays authoritative: the remote and its definition still work in this process.
        assertEquals(listOf("Living room TV"), s.remotes.map { it.name })
        assertNotNull(s.definition(a.id))
        assertFalse(File(dir, FileRemoteStore.INDEX).exists())
        assertTrue("no temp files left behind", dir.walk().none { it.name.endsWith(".tmp") })

        // Space comes back: the next change writes the index and retries the snapshot.
        dir.setWritable(true); File(dir, FileRemoteStore.SNAP_DIR).setWritable(true)
        s.rename(a.id, "Den TV")
        assertTrue(thrown.isEmpty())
        val reloaded = store(dir)
        assertEquals(listOf("Den TV"), reloaded.remotes.map { it.name })
        assertNotNull("snapshot was retried and written", reloaded.definition(a.id))
    }

    @Test
    fun unreadableIndexIsMovedAsideAndTheBackupIsLoaded() {
        val dir = tmp.newFolder("store")
        val s = store(dir)
        s.addTv("A"); s.addTv("B")
        assertTrue(File(dir, FileRemoteStore.BACKUP).isFile)

        File(dir, FileRemoteStore.INDEX).writeText("{ not json")
        val recovered = store(dir)
        assertEquals(listOf("A", "B"), recovered.remotes.map { it.name })
        assertEquals("{ not json", File(dir, FileRemoteStore.BAD).readText())
        // The index was restored from the backup, and later changes never touch the bad copy.
        assertEquals(listOf("A", "B"), FileRemoteStore.decode(File(dir, FileRemoteStore.INDEX).readText()).first.map { it.name })
        recovered.addTv("C")
        assertEquals("{ not json", File(dir, FileRemoteStore.BAD).readText())
        assertEquals(listOf("A", "B", "C"), store(dir).remotes.map { it.name })
        assertTrue(thrown.isEmpty())
    }

    @Test
    fun indexAndBackupBothUnreadableStartsEmptyButKeepsTheBadFile() {
        val dir = tmp.newFolder("store")
        File(dir, FileRemoteStore.INDEX).writeText("garbage")
        File(dir, FileRemoteStore.BACKUP).writeText("also garbage")
        val s = store(dir)
        assertTrue(s.remotes.isEmpty())
        s.addTv("New")
        assertEquals("garbage", File(dir, FileRemoteStore.BAD).readText())
        assertEquals(listOf("New"), store(dir).remotes.map { it.name })
    }

    @Test
    fun aSecondCorruptionDoesNotOverwriteTheFirstBadFile() {
        val dir = tmp.newFolder("store")
        File(dir, FileRemoteStore.BAD).writeText("first")
        File(dir, FileRemoteStore.INDEX).writeText("second")
        store(dir)
        assertEquals("first", File(dir, FileRemoteStore.BAD).readText())
        assertTrue(dir.listFiles()!!.any { it.name.startsWith(FileRemoteStore.BAD + "-") && it.readText() == "second" })
    }

    @Test
    fun entriesWithAnUnknownCategoryAreKeptVerbatim() {
        val dir = tmp.newFolder("store")
        val future = """{"id":"rfuture","name":"Robot","category":"robot_vacuum","order":5}"""
        File(dir, FileRemoteStore.INDEX).writeText("""{"v":1,"last":null,"remotes":[$future]}""")
        val s = store(dir)
        assertTrue(s.remotes.isEmpty())
        s.addTv("TV")
        val text = File(dir, FileRemoteStore.INDEX).readText()
        assertTrue("unknown entry dropped: $text", text.contains("robot_vacuum") && text.contains("rfuture"))
    }

    private companion object {
        val SNAP = byteArrayOf(1, 2, 3)
    }
}
