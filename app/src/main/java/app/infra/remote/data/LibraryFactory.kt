package app.infra.remote.data

import android.content.Context
import app.infra.core.CompositeLibrary
import app.infra.core.DeviceCategory
import app.infra.core.IrLibrary
import app.infra.core.sample.SampleLibrary
import app.infra.remote.BuildConfig
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * The one file that decides what backs [IrLibrary].
 *
 * Real data: `assets/irdb/buttons.pack` (`:lib-buttons`, every category except stateful ACs) and
 * `assets/irdb/ac.pack` (`:lib-ac`, [DeviceCategory.AC]), memory-mapped (stored uncompressed) and
 * combined with [CompositeLibrary]. [SampleLibrary] stays only as a debug fallback for a missing pack.
 */
object LibraryFactory {

    // Real packs are wired (readers exist and `:lib-buttons:test` / `:lib-ac:test` pass).
    private const val USE_BUTTONS_PACK = true
    private const val USE_AC_PACK = true

    /** Builds the full library. Blocks (maps files): call off the main thread. */
    fun create(context: Context): IrLibrary {
        val parts = ArrayList<IrLibrary>()
        if (USE_BUTTONS_PACK) mapAsset(context, "irdb/buttons.pack")?.let { parts += buttons(it) }
        if (USE_AC_PACK) mapAsset(context, "irdb/ac.pack")?.let { parts += ac(it) }
        // SampleLibrary only as a debug fallback for a missing pack.
        if (BuildConfig.HARNESS) {
            val sample = SampleLibrary()
            val missing = sample.categories.filter { c -> parts.none { c in it.categories } }
            if (missing.isNotEmpty()) parts += sample
        }
        if (parts.isEmpty()) parts += SampleLibrary()
        return if (parts.size == 1) parts[0] else CompositeLibrary(parts)
    }

    /**
     * Restores saved remotes without building the library index (cold-start path). Each reader's
     * restore() must not touch the pack; the pack-backed instance is only constructed on first use.
     */
    fun codec(context: Context): SnapshotCodec {
        val app = context.applicationContext
        // Each part is constructed (mmap + header parse only) on the first restore of its category. A failed
        // mapping is retried on the next restore instead of being cached as null (review S4).
        val buttonsPart = RetryingPart { if (USE_BUTTONS_PACK) mapAsset(app, "irdb/buttons.pack")?.let { buttons(it) } else null }
        val acPart = RetryingPart { if (USE_AC_PACK) mapAsset(app, "irdb/ac.pack")?.let { ac(it) } else null }
        val sample by lazy { SampleLibrary() }
        var timed = !BuildConfig.HARNESS
        return SnapshotCodec { category, bytes ->
            val t0 = System.nanoTime()
            val part = if (category == DeviceCategory.AC) acPart.get() else buttonsPart.get()
            val t1 = System.nanoTime()
            try {
                (part ?: sample).restore(category, bytes)
            } catch (e: Exception) {
                // Debug builds may still hold remotes saved from the sample library.
                if (part != null && BuildConfig.HARNESS) sample.restore(category, bytes) else throw e
            }.also {
                if (!timed) {
                    timed = true
                    android.util.Log.i("InfraStart", "first restore: reader ${(t1 - t0) / 1000}us, decode ${(System.nanoTime() - t1) / 1000}us")
                }
            }
        }
    }

    /** Lazily built value that is cached only once it is non-null. */
    private class RetryingPart(private val make: () -> IrLibrary?) {
        @Volatile private var value: IrLibrary? = null

        @Synchronized
        fun get(): IrLibrary? = value ?: runCatching { make() }.getOrNull()?.also { value = it }
    }

    private fun buttons(buffer: ByteBuffer): IrLibrary = app.infra.lib.buttons.ButtonLibrary(buffer)

    private fun ac(buffer: ByteBuffer): IrLibrary = app.infra.lib.ac.AcLibrary(buffer)

    /** Memory-maps an uncompressed asset; null if it is missing or compressed. */
    fun mapAsset(context: Context, name: String): ByteBuffer? = try {
        context.assets.openFd(name).use { fd ->
            FileInputStream(fd.fileDescriptor).use { input ->
                input.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
            }
        }
    } catch (_: Exception) {
        null
    }

    /** Which categories are served by real data (for diagnostics). */
    fun realCategories(): Set<DeviceCategory> = buildSet {
        if (USE_BUTTONS_PACK) addAll(DeviceCategory.entries.filter { it != DeviceCategory.AC })
        if (USE_AC_PACK) add(DeviceCategory.AC)
    }
}
