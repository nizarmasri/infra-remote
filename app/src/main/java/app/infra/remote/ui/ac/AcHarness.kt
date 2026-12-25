package app.infra.remote.ui.ac

import android.content.Context
import android.util.Log
import app.infra.core.AcMode
import app.infra.core.AcRemote
import app.infra.core.AcState
import app.infra.core.DeviceCategory
import app.infra.core.RemoteDefinition
import app.infra.lib.ac.AcLibrary
import app.infra.remote.data.LibraryFactory
import app.infra.remote.data.SavedRemote
import app.infra.remote.debug.HarnessArgs
import app.infra.remote.debug.HarnessTarget
import app.infra.remote.ui.nav.Screen

/**
 * Debug-harness hook for the AC screens (`--es screen ac`). Opens the AC remote directly with the
 * default fixture remotes in the switcher; the AC replaces "Bedroom AC" (id `fx_ac`) and is last used.
 *
 *   --es ac       gree (default, the mockup) | daikin | long | huge | fahrenheit | half | bare | holes |
 *                 lgswing | lgkey | simple | simplerich | simplelong
 *   --es acref    <ref>              a real code set from assets/irdb/ac.pack (e.g. gree/abcd1234)
 *   --es acbrand  <brand id> [--ei acidx N]   the N-th real code set of a brand (default 0)
 *   --ez acon     true|false         power (default true; simple ACs ignore it)
 *   --es acmode   cool|heat|dry|fan|auto, --ef actemp 24, --es acfan auto, --es acswing vertical
 *   --ez acfresh  true               no saved state (a newly added remote: defaults, power off)
 *   --es aclast   "Cool, high"       simple ACs: the "last sent" text
 *   --es unit     c|f                (shared harness option) temperature unit; default from the locale,
 *                                    which is °F on the en-US emulator: pass `--es unit c` to match the mockups
 *   --es name     "Bedroom AC"
 */
object AcHarness {

    /** [context] supplies the bundled pack for `acref` / `acbrand` (the caller's; no private API). */
    fun resolve(args: HarnessArgs, context: Context): HarnessTarget? {
        if (args.screen != "ac") return null
        val e = args.extras
        val fixture = e.getString("ac") ?: "gree"
        val def: RemoteDefinition = realDefinition(context, e.getString("acref"), e.getString("acbrand"), e.getInt("acidx", 0))
            ?: AcFixtures.byName[fixture] ?: AcFixtures.gree
        val simple = def !is AcRemote
        val name = args.name ?: if (simple) "Office AC" else "Bedroom AC"
        val ui = HashMap<String, String>()
        if (def is AcRemote && !e.getBoolean("acfresh", false)) {
            val d = def.defaultState
            val want = AcState(
                power = e.getBoolean("acon", true),
                mode = e.getString("acmode")?.let { AcMode.fromId(it) } ?: d.mode,
                temperature = if (e.containsKey("actemp")) e.getFloat("actemp") else d.temperature,
                fan = e.getString("acfan") ?: d.fan,
                swing = e.getString("acswing") ?: if ("vertical" in def.swings) "vertical" else d.swing,
            )
            AcCodec.encode(want)?.let { ui[AcSession.UI_KEY] = it }
        }
        e.getString("aclast")?.let { ui["acs_last"] = it }
        return HarnessTarget(
            stack = listOf(Screen.Home),
            withDefaultRemotes = true,
            seed = { store ->
                store.seed(
                    SavedRemote(
                        id = "fx_ac", name = name, category = DeviceCategory.AC, brandId = "gree", brandName = "Gree",
                        codesetRef = "fixture-ac-$fixture", codesetTitle = "AC fixture", order = 1, lastUsed = 0L, ui = ui,
                    ),
                    def,
                )
                store.markUsed("fx_ac")
            },
        )
    }

    /** Loads a real code set from the bundled pack (debug harness only; blocks briefly on the main thread). */
    private fun realDefinition(context: Context, ref: String?, brand: String?, index: Int): RemoteDefinition? {
        if (ref == null && brand == null) return null
        return try {
            val buffer = LibraryFactory.mapAsset(context.applicationContext, "irdb/ac.pack") ?: return null
            val lib = AcLibrary(buffer)
            val r = ref ?: lib.codesets(DeviceCategory.AC, brand!!).getOrNull(index)?.ref ?: return null
            lib.load(DeviceCategory.AC, r).also { Log.i("InfraHarness", "ac real code set $r: $it") }
        } catch (t: Throwable) {
            Log.w("InfraHarness", "ac real code set failed", t)
            null
        }
    }
}
