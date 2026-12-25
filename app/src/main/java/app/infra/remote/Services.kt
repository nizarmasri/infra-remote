package app.infra.remote

import java.util.concurrent.Executors
import app.infra.core.RemoteDefinition
import app.infra.core.IrCommand
import app.infra.core.ButtonRemote
import app.infra.core.AcRemote
import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import app.infra.core.IrEncoder
import app.infra.core.IrLibrary
import app.infra.core.IrSender
import app.infra.core.IrTransmitter
import app.infra.ir.Encoders
import app.infra.remote.data.FileRemoteStore
import app.infra.remote.data.LibraryFactory
import app.infra.remote.data.PrefsSettings
import app.infra.remote.data.RemoteStore
import app.infra.remote.data.Settings
import app.infra.remote.data.Shortcuts
import app.infra.remote.data.SnapshotRefresh
import app.infra.remote.ir.ConsumerIrTransmitter
import app.infra.remote.ir.LoggingIrTransmitter
import app.infra.remote.ir.SendController
import app.infra.remote.ir.SenderFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.concurrent.thread

/**
 * The manual service container (no DI framework). One instance per process, created lazily by
 * [InfraApp]; the debug harness builds its own with fixtures. Composables get it from
 * [LocalServices].
 *
 * Cold start touches only [settings], [store] (tiny index + one snapshot) and [transmitter]'s
 * `hasEmitter`. The library is built on first use, off the main thread.
 */
class Services(
    val context: Context,
    val settings: Settings,
    val store: RemoteStore,
    val transmitter: IrTransmitter,
    val encoder: IrEncoder,
    libraryProvider: () -> IrLibrary,
) {
    /** The press/hold engine. Never call it directly from UI and never set its listener: use [send]. */
    val sender: IrSender by lazy { SenderFactory.create(encoder, transmitter) }

    /** The send facade for every screen (LED state, errors, press ownership). Main thread. */
    val send: SendController by lazy { SendController(sender, transmitter) }

    private val libraryLazy = lazy(LazyThreadSafetyMode.SYNCHRONIZED, libraryProvider)

    /** The bundled code library. Suspends while it is built on first use (on [Dispatchers.IO]). */
    suspend fun library(): IrLibrary =
        if (libraryLazy.isInitialized()) libraryLazy.value else withContext(Dispatchers.IO) { libraryLazy.value }

    /** Blocking access: background threads only. */
    fun libraryBlocking(): IrLibrary = libraryLazy.value

    /** Starts building the library in the background (e.g. when the add flow opens). */
    fun prewarmLibrary() {
        if (!libraryLazy.isInitialized()) thread(name = "InfraLibrary", isDaemon = true) { libraryLazy.value }
    }

    private val warmer by lazy {
        Executors.newSingleThreadExecutor { r -> Thread(r, "InfraWarm").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    }
    @Volatile private var warmed: RemoteDefinition? = null

    /**
     * Pre-warms sending for a remote on a background thread: parses its protocols, runs the encoder
     * once and makes the emitter's carrier query, so the first key press costs the same as the rest
     * (review m5). Call after the remote's first frame is drawn, never on the cold-start path.
     */
    fun prewarmSend(definition: RemoteDefinition) {
        if (warmed === definition) return
        warmed = definition
        warmer.execute {
            runCatching {
                val commands: List<IrCommand> = when (definition) {
                    is ButtonRemote -> definition.buttons.map { it.command }
                    is AcRemote -> listOfNotNull(runCatching { definition.commandFor(definition.defaultState) }.getOrNull())
                    else -> emptyList()
                }
                Encoders.prewarmCommands(commands)
                commands.firstOrNull()?.let { runCatching { encoder.encode(it) } }
                transmitter.carrierRanges
            }
        }
    }

    private val renewing = java.util.concurrent.atomic.AtomicBoolean(false)

    /**
     * Once per install or update: renews the snapshots of saved air conditioners from the bundled library
     * ([SnapshotRefresh]), so a remote saved by an older version gains what the library has added to its code set.
     * The check runs on a background thread and opens the library only if an air conditioner is saved; a renewed
     * snapshot is stored on the main thread. Call after the first frame is drawn, never on the cold-start path.
     */
    fun renewSnapshots() {
        if (!renewing.compareAndSet(false, true)) return
        val stamp = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime }.getOrDefault(0L)
        if (stamp == 0L || settings.snapshotsRenewedFor == stamp) return
        val saved = store.remotes
        if (!SnapshotRefresh.applies(saved)) {
            settings.snapshotsRenewedFor = stamp
            return
        }
        thread(name = "InfraRenew", isDaemon = true, priority = Thread.MIN_PRIORITY) {
            val plan = runCatching { SnapshotRefresh.plan(saved, store::snapshotBytes, libraryBlocking()) }.getOrNull()
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                if (plan == null) {
                    renewing.set(false) // the library could not be read: try again on the next launch
                    return@post
                }
                val renewed = plan.count { store.renewSnapshot(it.id, it.codesetRef, it.snapshot) }
                settings.snapshotsRenewedFor = stamp
                if (renewed > 0) android.util.Log.i("InfraStore", "renewed $renewed saved remote(s) from the library")
            }
        }
    }

    companion object {
        fun create(app: Context): Services {
            val transmitter = defaultTransmitter(app)
            val store = FileRemoteStore(app.filesDir, LibraryFactory.codec(app))
            val shortcuts = Shortcuts(app)
            store.onChanged = { shortcuts.schedule(it) }
            return Services(
                context = app,
                settings = PrefsSettings(app),
                store = store,
                transmitter = transmitter,
                encoder = Encoders.default,
                libraryProvider = { LibraryFactory.create(app) },
            )
        }

        /** The phone's blaster; in harness builds without one (emulator) the logging stand-in. */
        fun defaultTransmitter(context: Context): IrTransmitter {
            val real = ConsumerIrTransmitter(context)
            return if (!real.hasEmitter && BuildConfig.HARNESS) LoggingIrTransmitter() else real
        }
    }
}

val LocalServices = staticCompositionLocalOf<Services> { error("Services not provided") }
