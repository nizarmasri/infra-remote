package app.infra.remote.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.infra.core.DeviceCategory
import app.infra.core.RemoteDefinition
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlin.random.Random

/**
 * A remote the user saved. [ui] is free-form per-remote UI state owned by the screen that shows it
 * (for example the AC screen stores its last state under "ac"); values are strings (use JSON or a
 * compact encoding of your own), keys are namespaced by the owning screen.
 */
data class SavedRemote(
    val id: String,
    val name: String,
    val category: DeviceCategory,
    val brandId: String,
    val brandName: String,
    val codesetRef: String,
    val codesetTitle: String,
    val order: Int,
    val lastUsed: Long,
    val ui: Map<String, String> = emptyMap(),
)

/** A deleted remote kept in memory so the "Undo" snackbar can bring it back. */
class DeletedRemote internal constructor(
    val remote: SavedRemote,
    internal val index: Int,
    internal val snapshot: ByteArray?,
    internal val wasLastUsed: Boolean,
)

/** Rebuilds a remote from snapshot bytes without touching the library packs (cold-start path). */
fun interface SnapshotCodec {
    fun restore(category: DeviceCategory, snapshot: ByteArray): RemoteDefinition
}

/**
 * Saved remotes. Reads ([remotes], [lastUsedId]) are Compose state. Mutations update memory
 * immediately and persist on a background thread (atomic writes), so every method is safe to call
 * from the main thread. Persisted as `files/remotes.json` (the small index) plus one
 * `files/remotes/<id>.snap` per remote holding [app.infra.core.IrLibrary.snapshot] bytes, so opening
 * a saved remote never needs the library index.
 */
interface RemoteStore {
    /** In user order. */
    val remotes: List<SavedRemote>

    /** The remote to open at launch (falls back to the first in order). */
    val lastUsedId: String?

    fun get(id: String): SavedRemote?

    /**
     * The restored definition (cached after the first call), or null when its snapshot can no longer
     * be restored: show the remote as needing to be re-added. Fast enough for the main thread.
     */
    fun definition(id: String): RemoteDefinition?

    /** Saves a new remote (appended to the end of the order) and makes it the last used one. */
    fun add(
        name: String, category: DeviceCategory, brandId: String, brandName: String,
        codesetRef: String, codesetTitle: String, snapshot: ByteArray,
    ): SavedRemote

    fun rename(id: String, name: String)

    /** Replaces the code set of an existing remote ("Test buttons again"). Keeps name, order, UI state. */
    fun replaceCodeset(id: String, codesetRef: String, codesetTitle: String, snapshot: ByteArray)

    /**
     * Counts replaced snapshots (Compose state). A remembered [definition] must be keyed on it as well as on the
     * remote's ref: [renewSnapshot] changes what a remote can do without changing its ref.
     */
    val snapshotEpoch: Int get() = 0

    /** The stored snapshot bytes of a remote, or null. May read a file: call it off the main thread (safe from any thread). */
    fun snapshotBytes(id: String): ByteArray? = null

    /**
     * Replaces the snapshot of a remote that still uses [codesetRef] with the library's current bytes for that same
     * code set ([SnapshotRefresh]). Everything else about the remote is kept. Returns false when the remote is gone
     * or uses another code set by now.
     */
    fun renewSnapshot(id: String, codesetRef: String, snapshot: ByteArray): Boolean = false

    /** New order: [ids] lists every remote id once. */
    fun reorder(ids: List<String>)

    fun markUsed(id: String)

    /** Sets (or with null removes) one per-remote UI value. */
    fun setUi(id: String, key: String, value: String?)

    fun delete(id: String): DeletedRemote?

    fun undoDelete(deleted: DeletedRemote)

    /** [base], or "[base] 2", "[base] 3"… if a remote already has that name (DESIGN.md 6.13). */
    fun uniqueName(base: String, exceptId: String? = null): String
}

/**
 * The [RemoteStore]. [dir] = null keeps everything in memory (harness, tests). [io] runs persistence
 * (a single background thread by default; tests pass a direct executor).
 *
 * Memory is authoritative. A failed write (storage full, rename refused) is reported to [onError] and
 * never thrown out of an [io] task, which on Android would kill the process: the index is simply
 * rewritten on the next change, and failed snapshot writes keep their bytes in memory and are retried
 * then. Each successful index write is copied to [BACKUP]; an unreadable index is moved aside to
 * [BAD] (never overwritten) and the backup is loaded instead.
 */
class FileRemoteStore(
    private val dir: File?,
    private val codec: SnapshotCodec,
    private val io: Executor = Executors.newSingleThreadExecutor { r -> Thread(r, "InfraStore").apply { isDaemon = true } },
    private val onError: (message: String, error: Throwable?) -> Unit = ::logStoreError,
    private val clock: () -> Long = System::currentTimeMillis,
) : RemoteStore {

    private var list by mutableStateOf<List<SavedRemote>>(emptyList())
    private var last by mutableStateOf<String?>(null)

    /** Snapshot bytes not yet written (or memory-only), by id. */
    private val pendingSnapshots = ConcurrentHashMap<String, ByteArray>()

    /** Ids whose snapshot write failed; retried (from [pendingSnapshots]) after the next index write. */
    private val unwrittenSnapshots: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Index entries this version cannot read (e.g. a newer category), kept verbatim across saves. */
    @Volatile private var unknownEntries: List<String> = emptyList()
    private val definitions = HashMap<String, RemoteDefinition>()
    private val failed = HashSet<String>()
    private var epoch by mutableIntStateOf(0)

    /** Called after every change (main thread), e.g. to refresh launcher shortcuts. */
    var onChanged: ((List<SavedRemote>) -> Unit)? = null

    init {
        if (dir != null) load()
    }

    override val remotes: List<SavedRemote> get() = list
    override val lastUsedId: String?
        get() = last?.takeIf { id -> list.any { it.id == id } } ?: list.firstOrNull()?.id

    override fun get(id: String): SavedRemote? = list.firstOrNull { it.id == id }

    override fun definition(id: String): RemoteDefinition? {
        definitions[id]?.let { return it }
        if (id in failed) return null
        val remote = get(id) ?: return null
        val bytes = pendingSnapshots[id] ?: dir?.let { readOrNull(snapFile(id)) }
        val def = bytes?.let { runCatching { codec.restore(remote.category, it) }.getOrNull() }
        if (def == null) failed += id else definitions[id] = def
        return def
    }

    /** Harness/tests: put a remote with an already-built definition (memory only). */
    fun seed(remote: SavedRemote, definition: RemoteDefinition) {
        definitions[remote.id] = definition
        list = (list.filter { it.id != remote.id } + remote).sortedBy { it.order }
    }

    override fun add(
        name: String, category: DeviceCategory, brandId: String, brandName: String,
        codesetRef: String, codesetTitle: String, snapshot: ByteArray,
    ): SavedRemote {
        val now = clock()
        val remote = SavedRemote(
            id = newId(now), name = name.trim(), category = category, brandId = brandId, brandName = brandName,
            codesetRef = codesetRef, codesetTitle = codesetTitle, order = (list.maxOfOrNull { it.order } ?: -1) + 1,
            lastUsed = now,
        )
        pendingSnapshots[remote.id] = snapshot
        writeSnapshot(remote.id, snapshot)
        list = list + remote
        last = remote.id
        persist()
        return remote
    }

    override fun rename(id: String, name: String) = update(id) { it.copy(name = name.trim()) }

    override fun replaceCodeset(id: String, codesetRef: String, codesetTitle: String, snapshot: ByteArray) {
        if (get(id) == null) return
        putSnapshot(id, snapshot)
        update(id) { it.copy(codesetRef = codesetRef, codesetTitle = codesetTitle) }
    }

    override val snapshotEpoch: Int get() = epoch

    override fun snapshotBytes(id: String): ByteArray? = pendingSnapshots[id] ?: dir?.let { readOrNull(snapFile(id)) }

    override fun renewSnapshot(id: String, codesetRef: String, snapshot: ByteArray): Boolean {
        if (get(id)?.codesetRef != codesetRef) return false
        putSnapshot(id, snapshot)
        return true
    }

    /** New snapshot bytes for an existing remote: the cached definition goes, readers of [snapshotEpoch] recompose. */
    private fun putSnapshot(id: String, snapshot: ByteArray) {
        definitions.remove(id); failed.remove(id)
        pendingSnapshots[id] = snapshot
        writeSnapshot(id, snapshot)
        epoch++
    }

    override fun reorder(ids: List<String>) {
        val byId = list.associateBy { it.id }
        val ordered = ids.mapNotNull { byId[it] } + list.filter { it.id !in ids }
        list = ordered.mapIndexed { i, r -> r.copy(order = i) }
        persist()
    }

    override fun markUsed(id: String) {
        if (get(id) == null) return
        last = id
        update(id) { it.copy(lastUsed = clock()) }
    }

    override fun setUi(id: String, key: String, value: String?) = update(id) {
        it.copy(ui = if (value == null) it.ui - key else it.ui + (key to value))
    }

    override fun delete(id: String): DeletedRemote? {
        val index = list.indexOfFirst { it.id == id }
        if (index < 0) return null
        val remote = list[index]
        val bytes = pendingSnapshots[id] ?: dir?.let { readOrNull(snapFile(id)) }
        val deleted = DeletedRemote(remote, index, bytes, last == id)
        list = list.filter { it.id != id }
        if (last == id) last = null
        definitions.remove(id); failed.remove(id); pendingSnapshots.remove(id); unwrittenSnapshots.remove(id)
        if (dir != null) io.execute { runCatching { snapFile(id).delete() } }
        persist()
        return deleted
    }

    override fun undoDelete(deleted: DeletedRemote) {
        if (get(deleted.remote.id) != null) return
        deleted.snapshot?.let {
            pendingSnapshots[deleted.remote.id] = it
            writeSnapshot(deleted.remote.id, it)
        }
        val l = list.toMutableList()
        l.add(deleted.index.coerceIn(0, l.size), deleted.remote)
        list = l.mapIndexed { i, r -> r.copy(order = i) }
        if (deleted.wasLastUsed) last = deleted.remote.id
        persist()
    }

    override fun uniqueName(base: String, exceptId: String?): String {
        val b = base.trim()
        val taken = list.filter { it.id != exceptId }.map { it.name.lowercase() }.toSet()
        if (b.lowercase() !in taken) return b
        var n = 2
        while ("$b $n".lowercase() in taken) n++
        return "$b $n"
    }

    // ------------------------------------------------------------------ persistence

    private fun update(id: String, f: (SavedRemote) -> SavedRemote) {
        var changed = false
        list = list.map { if (it.id == id) { changed = true; f(it) } else it }
        if (changed) persist()
    }

    private fun persist() {
        val snapshot = list
        val lastId = last
        onChanged?.invoke(snapshot)
        if (dir == null) return
        val json = encode(snapshot, lastId, unknownEntries)
        io.execute {
            writeIndex(json)
            retryUnwrittenSnapshots()
        }
    }

    /** Runs on [io]. Never throws: a failure is logged and the next change rewrites the index. */
    private fun writeIndex(json: String) {
        val bytes = json.toByteArray(Charsets.UTF_8)
        try {
            atomicWrite(File(dir, INDEX), bytes)
        } catch (e: Exception) {
            onError("index write failed; kept in memory, retried on the next change", e)
            return
        }
        try {
            atomicWrite(File(dir, BACKUP), bytes)
        } catch (e: Exception) {
            onError("index backup write failed", e)
        }
    }

    private fun writeSnapshot(id: String, bytes: ByteArray) {
        if (dir == null) return
        io.execute { writeSnapshotNow(id, bytes) }
    }

    /** Runs on [io]. On failure the bytes stay in [pendingSnapshots] (definitions still restore). */
    private fun writeSnapshotNow(id: String, bytes: ByteArray) {
        try {
            atomicWrite(snapFile(id), bytes)
            pendingSnapshots.remove(id, bytes)
            unwrittenSnapshots.remove(id)
        } catch (e: Exception) {
            unwrittenSnapshots += id
            onError("snapshot write failed for $id; kept in memory, retried on the next change", e)
        }
    }

    private fun retryUnwrittenSnapshots() {
        for (id in unwrittenSnapshots.toList()) {
            val bytes = pendingSnapshots[id]
            if (bytes == null) unwrittenSnapshots.remove(id) else writeSnapshotNow(id, bytes)
        }
    }

    private fun load() {
        val index = File(dir, INDEX)
        val main = readOrNull(index)
        if (main != null) {
            val decoded = runCatching { decodeFull(String(main, Charsets.UTF_8)) }.getOrNull()
            if (decoded != null) {
                apply(decoded)
                return
            }
            // Unreadable: move it aside so no later save can overwrite it, then try the backup.
            val bad = File(dir, BAD).let { if (it.exists()) File(dir, "$BAD-${clock()}") else it }
            if (!index.renameTo(bad)) runCatching { bad.writeBytes(main); index.delete() }
            onError("$INDEX unreadable; moved to ${bad.name}", null)
        }
        val backup = readOrNull(File(dir, BACKUP)) ?: return
        val decoded = runCatching { decodeFull(String(backup, Charsets.UTF_8)) }.getOrNull()
        if (decoded == null) {
            onError("$BACKUP unreadable too; starting empty", null)
            return
        }
        apply(decoded)
        // Restore the index from the backup straight away.
        val json = encode(list, last, unknownEntries)
        io.execute { writeIndex(json) }
    }

    private fun apply(d: Decoded) {
        list = d.remotes
        last = d.last
        unknownEntries = d.unknown
    }

    private fun snapFile(id: String) = File(File(dir, SNAP_DIR), "$id.snap")

    private fun newId(now: Long): String =
        "r" + now.toString(36) + Random.nextInt(0, 36 * 36 * 36).toString(36).padStart(3, '0')

    internal class Decoded(val remotes: List<SavedRemote>, val last: String?, val unknown: List<String>)

    companion object {
        const val INDEX = "remotes.json"
        const val BACKUP = "remotes.json.bak"
        const val BAD = "remotes.json.bad"
        const val SNAP_DIR = "remotes"
        private const val VERSION = 1

        internal fun encode(remotes: List<SavedRemote>, lastId: String?, unknown: List<String> = emptyList()): String {
            val arr = JSONArray()
            for (r in remotes) {
                val ui = JSONObject()
                r.ui.forEach { (k, v) -> ui.put(k, v) }
                arr.put(
                    JSONObject()
                        .put("id", r.id).put("name", r.name).put("category", r.category.id)
                        .put("brandId", r.brandId).put("brandName", r.brandName)
                        .put("ref", r.codesetRef).put("refTitle", r.codesetTitle)
                        .put("order", r.order).put("lastUsed", r.lastUsed).put("ui", ui),
                )
            }
            for (raw in unknown) runCatching { arr.put(JSONObject(raw)) }
            return JSONObject().put("v", VERSION).put("last", lastId ?: JSONObject.NULL).put("remotes", arr).toString()
        }

        internal fun decode(text: String): Pair<List<SavedRemote>, String?> =
            decodeFull(text).let { it.remotes to it.last }

        /** Throws on unparseable text. Entries with an unknown category are returned raw in `unknown`. */
        internal fun decodeFull(text: String): Decoded {
            val o = JSONObject(text)
            val arr = o.optJSONArray("remotes") ?: JSONArray()
            val out = ArrayList<SavedRemote>()
            val unknown = ArrayList<String>()
            for (i in 0 until arr.length()) {
                val r = arr.optJSONObject(i) ?: continue
                val id = r.optString("id")
                if (id.isEmpty()) continue
                val category = DeviceCategory.fromId(r.optString("category"))
                if (category == null) {
                    unknown += r.toString()
                    continue
                }
                val uiObj = r.optJSONObject("ui")
                val ui = HashMap<String, String>()
                uiObj?.keys()?.forEach { k -> ui[k] = uiObj.optString(k) }
                out += SavedRemote(
                    id = id,
                    name = r.optString("name"),
                    category = category,
                    brandId = r.optString("brandId"),
                    brandName = r.optString("brandName"),
                    codesetRef = r.optString("ref"),
                    codesetTitle = r.optString("refTitle"),
                    order = r.optInt("order", i),
                    lastUsed = r.optLong("lastUsed", 0L),
                    ui = ui,
                )
            }
            val last = if (o.isNull("last")) null else o.optString("last").ifEmpty { null }
            return Decoded(out.sortedBy { it.order }, last, unknown)
        }

        /** Temp file + fsync + rename. Throws on failure, leaving no temp file and the old target intact. */
        internal fun atomicWrite(target: File, bytes: ByteArray) {
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, target.name + ".tmp")
            try {
                FileOutputStream(tmp).use { out ->
                    out.write(bytes)
                    out.flush()
                    runCatching { out.fd.sync() }
                }
                // rename(2) replaces the target atomically; never delete the old target first.
                if (!tmp.renameTo(target)) throw java.io.IOException("rename failed for $target")
            } catch (e: Exception) {
                runCatching { tmp.delete() }
                throw e
            }
        }

        private fun readOrNull(f: File): ByteArray? = try {
            if (f.isFile) f.readBytes() else null
        } catch (_: Exception) {
            null
        }
    }
}

private fun logStoreError(message: String, error: Throwable?) {
    // runCatching: android.util.Log is a stub in JVM unit tests.
    runCatching { android.util.Log.w("InfraStore", message, error) }
}
