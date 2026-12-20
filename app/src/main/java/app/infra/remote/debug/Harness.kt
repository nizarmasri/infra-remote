package app.infra.remote.debug

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import app.infra.core.DeviceCategory
import app.infra.core.RemoteDefinition
import app.infra.ir.Encoders
import app.infra.remote.Services
import app.infra.remote.data.FileRemoteStore
import app.infra.remote.data.LibraryFactory
import app.infra.remote.data.MemorySettings
import app.infra.remote.data.defaultUnit
import app.infra.remote.data.TempUnit
import app.infra.remote.data.SavedRemote
import app.infra.remote.data.ThemeMode
import app.infra.remote.ir.NoIrTransmitter
import app.infra.remote.ui.ac.AcHarness
import app.infra.remote.ui.add.AddHarness
import app.infra.remote.ui.manage.ManageHarness
import app.infra.remote.ui.nav.RemoteSheet
import app.infra.remote.ui.nav.Screen
import app.infra.remote.ui.settings.SettingsHarness

/**
 * Parsed harness extras (debug and qa builds only). See docs/agents/app-architecture.md, "Harness".
 *
 *   --es screen  tv | empty | noir | real | <feature screens: add, manage, settings, sources, licences, ac…>
 *   --es fixture samsung | three | sparse | soundbar | projector | fan | box | odd | minimal (Fixtures)
 *   --es theme   dark | light | auto
 *   --es sheet   remotes | numbers | more | moreapps
 *   --ez noir    true   (no IR emitter: keys REJECT + snackbar)
 *   --ez hint    true   (show the one-time "Tap the name…" caption)
 *   --es unit   c | f  (temperature unit; default from the locale, °F on the en-US emulator)
 *   --ez fail_tx true   (emitter present but every transmit throws: "Couldn't send" snackbar)
 *   --ei remotes N      (saved remotes in the switcher, default 4)
 *   --es name    "Remote name"
 *   --es lib_category tv|ac|box|projector|audio|fan  --es lib_brand samsung  [--es lib_ref REF] [--ei lib_index N]
 *                (open a REAL code set from the bundled packs as the current remote; without lib_ref the
 *                 brand's N-th code set, default the first)
 */
class HarnessArgs(
    val screen: String,
    val fixture: String?,
    val theme: ThemeMode?,
    val sheet: RemoteSheet?,
    val noIr: Boolean,
    val remotes: Int,
    val name: String?,
    /** All extras, for feature-specific options. */
    val extras: Bundle,
)

/**
 * What a harness hook opens: a back stack (bottom = [Screen.Home]), an optional remote sheet, whether
 * the default fixture remotes are saved, and an extra [seed] step for the in-memory store.
 */
class HarnessTarget(
    val stack: List<Screen>,
    val sheet: RemoteSheet? = null,
    val withDefaultRemotes: Boolean = true,
    val seed: (FileRemoteStore) -> Unit = {},
)

class HarnessSetup(val services: Services, val stack: List<Screen>, val sheet: RemoteSheet?)

object Harness {

    fun setup(context: Context, intent: Intent?): HarnessSetup? {
        val e = intent?.extras ?: return null
        if (e.getBoolean("persist", false)) {
            // Writes a real code set into the REAL store, then continues as the normal app.
            persistReal(context, e)
            return null
        }
        val fixture = e.getString("fixture")
        val screen = e.getString("screen") ?: if (fixture != null || e.containsKey("lib_category")) "tv" else return null
        if (screen == "real") return null
        val args = HarnessArgs(
            screen = screen,
            fixture = fixture,
            theme = when (e.getString("theme")) {
                "dark" -> ThemeMode.DARK
                "light" -> ThemeMode.LIGHT
                "auto" -> ThemeMode.AUTO
                else -> null
            },
            sheet = when (e.getString("sheet")) {
                "remotes" -> RemoteSheet.Remotes
                "numbers" -> RemoteSheet.Numbers
                "more" -> RemoteSheet.More
                "moreapps" -> RemoteSheet.MoreApps
                else -> null
            },
            noIr = e.getBoolean("noir", false) || screen == "noir",
            remotes = e.getInt("remotes", 4),
            name = e.getString("name"),
            extras = e,
        )

        val app = context.applicationContext
        // Same codec as the real app (real packs; falls back to the sample library in harness builds),
        // so a remote saved during a harness run of the add flow restores instead of "needs re-adding".
        val store = FileRemoteStore(dir = null, codec = LibraryFactory.codec(app))
        val services = Services(
            context = app,
            settings = MemorySettings(
                theme = args.theme ?: ThemeMode.AUTO,
                tempUnit = when (e.getString("unit")?.lowercase()) {
                    "c" -> TempUnit.CELSIUS
                    "f" -> TempUnit.FAHRENHEIT
                    else -> defaultUnit()
                },
                remotesHintSeen = !e.getBoolean("hint", false),
            ),
            store = store,
            transmitter = when {
                args.noIr -> NoIrTransmitter
                e.getBoolean("fail_tx", false) -> object : app.infra.core.IrTransmitter {
                    override val hasEmitter = true
                    override val carrierRanges = emptyList<IntRange>()
                    override fun transmit(carrierHz: Int, pattern: IntArray): Unit = throw IllegalStateException("harness: transmit failed")
                }
                else -> Services.defaultTransmitter(app)
            },
            encoder = Encoders.default,
            libraryProvider = { LibraryFactory.create(app) },
        )

        val target: HarnessTarget = when (screen) {
            "tv", "remote", "generic" -> HarnessTarget(listOf(Screen.Home), sheet = args.sheet)
            "empty", "noir" -> HarnessTarget(listOf(Screen.Home), withDefaultRemotes = false)
            else -> AddHarness.resolve(args) ?: AcHarness.resolve(args, app) ?: ManageHarness.resolve(args)
                ?: SettingsHarness.resolve(args) ?: run {
                    Log.w("InfraHarness", "unknown screen '$screen'")
                    HarnessTarget(listOf(Screen.Home))
                }
        }
        if (target.withDefaultRemotes) seedDefaults(store, args)
        target.seed(store)
        e.getString("lib_category")?.let { seedReal(app, store, it, e) }
        Log.i("InfraHarness", "screen=$screen fixture=$fixture theme=${args.theme} sheet=${target.sheet} noir=${args.noIr}")
        return HarnessSetup(services, target.stack, target.sheet)
    }

    /** Seeds a real code set from the packs (blocking: debug only) and makes it the current remote. */
    private fun seedReal(context: Context, store: FileRemoteStore, categoryId: String, e: Bundle) {
        val category = DeviceCategory.fromId(categoryId) ?: return
        val brandId = e.getString("lib_brand") ?: return
        try {
            val lib = LibraryFactory.create(context)
            val brand = lib.brands(category).firstOrNull { it.id == brandId } ?: run {
                Log.w("InfraHarness", "no brand $brandId in ${category.id}; first: ${lib.brands(category).take(10).map { it.id }}")
                return
            }
            val sets = lib.codesets(category, brandId)
            val info = e.getString("lib_ref")?.let { r -> sets.firstOrNull { it.ref == r } } ?: sets.getOrNull(e.getInt("lib_index", 0)) ?: return
            val snapshot = lib.snapshot(category, info.ref)
            val def = LibraryFactory.codec(context).restore(category, snapshot)
            val id = "real_${category.id}_${brandId}"
            store.seed(
                SavedRemote(
                    id = id, name = e.getString("name") ?: "${brand.name} ${category.label}", category = category,
                    brandId = brandId, brandName = brand.name, codesetRef = info.ref, codesetTitle = info.title,
                    order = -1, lastUsed = 0L,
                ),
                def,
            )
            store.markUsed(id)
            Log.i("InfraHarness", "real ${category.id}/$brandId ref=${info.ref} '${info.title}' keys=${info.keyCount} of ${sets.size} sets")
        } catch (t: Throwable) {
            Log.e("InfraHarness", "real code set failed", t)
        }
    }

    /** `--ez persist true --es lib_category tv --es lib_brand samsung`: save into the real store. */
    private fun persistReal(context: Context, e: Bundle) {
        val category = DeviceCategory.fromId(e.getString("lib_category") ?: return) ?: return
        val brandId = e.getString("lib_brand") ?: return
        val services = (context.applicationContext as app.infra.remote.InfraApp).services
        try {
            val lib = services.libraryBlocking()
            val brand = lib.brands(category).firstOrNull { it.id == brandId } ?: return
            val sets = lib.codesets(category, brandId)
            val info = e.getString("lib_ref")?.let { r -> sets.firstOrNull { it.ref == r } } ?: sets.getOrNull(e.getInt("lib_index", 0)) ?: return
            val name = services.store.uniqueName(e.getString("name") ?: "${brand.name} ${category.label}")
            val r = services.store.add(name, category, brandId, brand.name, info.ref, info.title, lib.snapshot(category, info.ref))
            Log.i("InfraHarness", "persisted ${r.id} '${r.name}' ref=${info.ref}")
        } catch (t: Throwable) {
            Log.e("InfraHarness", "persist failed", t)
        }
    }

    private data class Seed(val key: String, val name: String, val brand: String, val category: DeviceCategory, val def: RemoteDefinition)

    /** Saves the fixture remote (last used) plus the remotes-sheet mock's others. */
    fun seedDefaults(store: FileRemoteStore, args: HarnessArgs) {
        val main = args.fixture ?: "samsung"
        val (mainDef, mainCat) = Fixtures.buttonFixtures[main] ?: (Fixtures.samsung to DeviceCategory.TV)
        val (mainName, mainBrand) = when (main) {
            "sparse" -> "Kitchen TV" to "LG"
            "soundbar", "generic" -> "Soundbar" to "Yamaha"
            "projector" -> "Projector" to "Epson"
            "fan" -> "Kitchen fan" to "Dyson"
            "box" -> "TV box" to "Xiaomi"
            "odd" -> "Den TV" to "Hisense"
            "minimal" -> "Bedroom TV" to "Philips"
            else -> "Living room TV" to "Samsung"
        }
        val seeds = mutableListOf(Seed(main, args.name ?: mainName, mainBrand, mainCat, mainDef))
        val others = listOf(
            Seed("ac", "Bedroom AC", "Gree", DeviceCategory.AC, Fixtures.sample(DeviceCategory.AC, "smp-gree-1")),
            Seed("soundbar", "Soundbar", "Yamaha", DeviceCategory.AUDIO, Fixtures.soundbar),
            Seed("projector", "Projector", "Epson", DeviceCategory.PROJECTOR, Fixtures.projector),
        ).filter { it.key != main && !(main == "generic" && it.key == "soundbar") }
        seeds += others
        seeds.take(args.remotes.coerceAtLeast(1)).forEachIndexed { i, s ->
            store.seed(
                SavedRemote(
                    id = "fx_${s.key}", name = s.name, category = s.category, brandId = s.brand.lowercase(),
                    brandName = s.brand, codesetRef = "fixture-${s.key}", codesetTitle = "${s.brand} fixture",
                    order = i, lastUsed = 0L,
                ),
                s.def,
            )
        }
        store.markUsed("fx_$main")
    }
}
