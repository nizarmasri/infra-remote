package review

import app.infra.core.DeviceCategory
import app.infra.core.sample.SampleLibrary
import app.infra.remote.data.FileRemoteStore
import app.infra.remote.data.SnapshotCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.Collections
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

/** Reviewer's probes of FileRemoteStore persistence edge cases. */
class ReviewStoreProbeTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val sample = SampleLibrary()
    private val codec = SnapshotCodec { c, b -> sample.restore(c, b) }
    private fun snap(ref: String) = sample.snapshot(DeviceCategory.TV, ref)

    /** Runs [block] on [exec] after everything already queued, and waits for it. */
    private fun drain(exec: java.util.concurrent.ExecutorService) {
        val done = java.util.concurrent.CountDownLatch(1)
        exec.execute { done.countDown() }
        assertTrue(done.await(10, TimeUnit.SECONDS))
    }

    /**
     * With an executor like FileRemoteStore's default (single thread, `execute`), a failed write (disk
     * full, permission, rename failure) is thrown out of the task into the thread's uncaught exception
     * handler. On Android that default handler kills the process. Print only (review evidence): it does
     * not fail once the store catches its own write errors.
     */
    @Test
    fun printWhatAFailedWriteDoes() {
        val dir = tmp.newFolder()
        val exec = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "InfraStore") }
        val caught = Collections.synchronizedList(ArrayList<Pair<String, Throwable>>())
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        try {
            val store = FileRemoteStore(dir, codec, exec)
            val a = store.add("TV", DeviceCategory.TV, "samsung", "Samsung", "smp-samsung-1", "Samsung TV 1", snap("smp-samsung-1"))
            drain(exec)
            Thread.setDefaultUncaughtExceptionHandler { t, e -> caught += t.name to e }
            dir.setWritable(false) // stands in for ENOSPC / EROFS
            store.markUsed(a.id) // every remote switch does this
            drain(exec)
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2)
            while (caught.isEmpty() && System.nanoTime() < deadline) Thread.sleep(10)
        } finally {
            dir.setWritable(true)
            Thread.setDefaultUncaughtExceptionHandler(previous)
            exec.shutdownNow()
        }
        // Observed at review time: [(InfraStore, java.io.FileNotFoundException: …/remotes.json.tmp (Permission denied))]
        println("REVIEW-UNCAUGHT $caught")
    }

    /**
     * An unreadable index (corrupt JSON) loads as "no remotes" and the next mutation overwrites it, so
     * every previously saved remote is lost (their .snap files stay behind as orphans). Print only.
     */
    @Test
    fun printWhatACorruptIndexDoes() {
        val dir = tmp.newFolder()
        val direct = Executor { it.run() }
        val s1 = FileRemoteStore(dir, codec, direct)
        s1.add("A", DeviceCategory.TV, "samsung", "Samsung", "smp-samsung-1", "Samsung TV 1", snap("smp-samsung-1"))
        s1.add("B", DeviceCategory.TV, "lg", "LG", "smp-lg-1", "LG TV 1", snap("smp-lg-1"))
        val index = File(dir, FileRemoteStore.INDEX)
        index.writeText(index.readText().dropLast(7)) // torn / truncated
        val s2 = FileRemoteStore(dir, codec, direct)
        val loaded = s2.remotes.map { it.name }
        s2.add("C", DeviceCategory.TV, "sony", "Sony", "smp-sony-1", "Sony TV 1", snap("smp-sony-1"))
        val after = FileRemoteStore(dir, codec, direct).remotes.map { it.name }
        val snaps = File(dir, FileRemoteStore.SNAP_DIR).listFiles()!!.count { it.name.endsWith(".snap") }
        // Observed at review time: loaded=[] after=[C] snaps=3
        println("REVIEW-CORRUPT loaded=$loaded after=$after snaps=$snaps")
    }

    /** Delete + undo + delete + undo in quick succession with the real background writer. */
    @Test
    fun rapidDeleteUndoKeepsTheSnapshot() {
        val dir = tmp.newFolder()
        val exec = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "InfraStore") }
        val s = FileRemoteStore(dir, codec, exec)
        val a = s.add("A", DeviceCategory.TV, "samsung", "Samsung", "smp-samsung-1", "Samsung TV 1", snap("smp-samsung-1"))
        repeat(20) {
            val d = s.delete(a.id)!!
            s.undoDelete(d)
        }
        drain(exec)
        exec.shutdown()
        assertTrue(File(dir, "remotes/${a.id}.snap").isFile)
        val again = FileRemoteStore(dir, codec)
        assertEquals(listOf("A"), again.remotes.map { it.name })
        assertNotNull(again.definition(a.id))
    }

    /** Remote added and deleted before the writer ran; undo after the delete task ran. */
    @Test
    fun deleteBeforeFirstWriteThenUndo() {
        val dir = tmp.newFolder()
        val queue = ArrayList<Runnable>()
        val s = FileRemoteStore(dir, codec, Executor { queue += it })
        val a = s.add("A", DeviceCategory.TV, "samsung", "Samsung", "smp-samsung-1", "Samsung TV 1", snap("smp-samsung-1"))
        val d = s.delete(a.id)!!
        queue.forEach { it.run() }; queue.clear()
        assertTrue(!File(dir, "remotes/${a.id}.snap").exists())
        s.undoDelete(d)
        assertNotNull(s.definition(a.id)) // from memory before the write
        queue.forEach { it.run() }; queue.clear()
        assertNotNull(FileRemoteStore(dir, codec, Executor { it.run() }).definition(a.id))
    }
}
