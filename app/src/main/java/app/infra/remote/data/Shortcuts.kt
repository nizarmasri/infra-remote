package app.infra.remote.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import app.infra.core.DeviceCategory
import app.infra.remote.MainActivity
import app.infra.remote.R
import java.util.concurrent.Executors

/**
 * Launcher app shortcuts (long-press the icon, DESIGN.md 6.0): one per most recently used remote, up
 * to 4, icon = device-type glyph on a key-coloured adaptive tile, opening straight into that remote.
 * Kept in sync with the store ([schedule] after every change; debounced, built off the main thread).
 */
class Shortcuts(context: Context) {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "InfraShortcuts").apply { isDaemon = true } }
    private var pending: List<SavedRemote>? = null
    private var lastPublished: List<Triple<String, String, DeviceCategory>>? = null
    private val icons = HashMap<DeviceCategory, IconCompat>()

    private val flush = Runnable {
        val remotes = pending ?: return@Runnable
        pending = null
        worker.execute { publish(remotes) }
    }

    fun schedule(remotes: List<SavedRemote>) {
        pending = remotes
        main.removeCallbacks(flush)
        main.postDelayed(flush, 600)
    }

    private fun publish(remotes: List<SavedRemote>) {
        try {
            val max = ShortcutManagerCompat.getMaxShortcutCountPerActivity(app).coerceIn(1, 4)
            val recent = remotes.sortedByDescending { it.lastUsed }.take(max)
            val key = recent.map { Triple(it.id, it.name, it.category) }
            if (key == lastPublished) return
            val shortcuts = recent.mapIndexed { rank, r ->
                ShortcutInfoCompat.Builder(app, r.id)
                    .setShortLabel(r.name.take(25).ifEmpty { "Remote" })
                    .setLongLabel(r.name.ifEmpty { "Remote" })
                    .setIcon(icon(r.category))
                    .setRank(rank)
                    .setIntent(
                        Intent(Intent.ACTION_VIEW).setClass(app, MainActivity::class.java)
                            .putExtra(MainActivity.EXTRA_REMOTE_ID, r.id)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                    )
                    .build()
            }
            ShortcutManagerCompat.setDynamicShortcuts(app, shortcuts)
            lastPublished = key
        } catch (_: Throwable) {
            // Launchers may rate-limit or refuse; shortcuts are a convenience only.
        }
    }

    private fun icon(category: DeviceCategory): IconCompat = icons.getOrPut(category) {
        val density = app.resources.displayMetrics.density
        val size = (108 * density).toInt()
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFF222225.toInt()) // --c-key (dark): the tile
        val glyph = ContextCompat.getDrawable(app, glyphFor(category))!!.mutate()
        glyph.colorFilter = PorterDuffColorFilter(0xFFF3F2EE.toInt(), PorterDuff.Mode.SRC_IN) // --c-ink (dark)
        val g = (40 * density).toInt()
        val o = (size - g) / 2
        glyph.setBounds(o, o, o + g, o + g)
        glyph.draw(canvas)
        IconCompat.createWithAdaptiveBitmap(bitmap)
    }

    private fun glyphFor(c: DeviceCategory): Int = when (c) {
        DeviceCategory.TV -> R.drawable.ic_device_tv
        DeviceCategory.AC -> R.drawable.ic_device_ac
        DeviceCategory.MEDIA_BOX -> R.drawable.ic_device_box
        DeviceCategory.PROJECTOR -> R.drawable.ic_device_projector
        DeviceCategory.AUDIO -> R.drawable.ic_device_soundbar
        DeviceCategory.FAN -> R.drawable.ic_device_fan
    }
}

/**
 * Launcher-shortcut launches are consumed once (review m6). A recreated activity (process death,
 * return from recents) still carries the original intent; it must not switch the remote back.
 * [read]/[remove] access the intent's `remote_id` extra; [restoring] = savedInstanceState != null.
 * The extra is removed in every case so a later recreation in this process cannot re-apply it.
 */
internal object ShortcutLaunch {
    fun take(read: () -> String?, remove: () -> Unit, restoring: Boolean): String? {
        val id = read()
        if (id != null) remove()
        return if (restoring) null else id?.takeIf { it.isNotBlank() }
    }
}
