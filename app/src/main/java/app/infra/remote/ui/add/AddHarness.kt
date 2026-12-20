package app.infra.remote.ui.add

import app.infra.core.DeviceCategory
import app.infra.remote.data.SavedRemote
import app.infra.remote.debug.Fixtures
import app.infra.remote.debug.HarnessArgs
import app.infra.remote.debug.HarnessTarget
import app.infra.remote.ui.nav.AddStart
import app.infra.remote.ui.nav.Screen

/**
 * Debug-harness hook for the add flow. Screens (all take `--es theme dark|light`, `--ez noir true`):
 *
 *   add | add-type                                   Type step
 *   add-brand   [--es category tv] [--es query sa] [--ez focus true]   Brand step (typing / no results)
 *   add-test    [--es category tv] [--es brand samsung] [--es state ready|asked|confirm|notall|exhausted|stop|longrun|sendfail] (no emitter: --ez noir true)
 *   add-name    [--es category tv] [--es brand samsung]
 *   add-retest  [--es category tv] [--es brand samsung]  (Edit → Test buttons again on a seeded sample remote)
 *   add-retest  --es lib_category tv --es lib_brand samsung [--ei lib_index 2]  (… on a real code set)
 *
 * Deep states are a one-shot [Preset] the flow consumes on its first composition.
 */
object AddHarness {

    class Preset(
        val step: String,
        val category: DeviceCategory,
        val brandId: String,
        val query: String,
        val focus: Boolean,
        val script: List<String>,
        val stopDialog: Boolean,
    )

    @Volatile
    private var pending: Preset? = null

    /** The preset for the next flow composition (debug and qa builds only), cleared on read. */
    fun consume(): Preset? = pending.also { pending = null }

    fun resolve(args: HarnessArgs): HarnessTarget? {
        val e = args.extras
        val category = DeviceCategory.fromId(e.getString("category") ?: "tv") ?: DeviceCategory.TV
        val brand = e.getString("brand") ?: if (category == DeviceCategory.AC) "daikin" else "samsung"
        fun preset(step: String, script: List<String> = emptyList(), stop: Boolean = false) {
            pending = Preset(step, category, brand, e.getString("query") ?: "", e.getBoolean("focus", false), script, stop)
        }
        val addType = listOf(Screen.Home, Screen.Add(AddStart.Type))
        return when (args.screen) {
            "add", "add-type" -> {
                pending = null
                HarnessTarget(addType)
            }
            "add-brand" -> {
                preset("brand")
                HarnessTarget(addType)
            }
            "add-test" -> {
                val no = List(200) { "no" }
                val script = when (e.getString("state")) {
                    "asked" -> listOf("press")
                    "confirm" -> listOf("press", "yes")
                    "notall" -> listOf("press", "yes", "notall")
                    "exhausted" -> no
                    "stop" -> listOf("press", "no", "press", "no", "press")
                    "longrun" -> List(10) { listOf("press", "no") }.flatten() + "press"
                    "sendfail" -> listOf("press", "sendfail")
                    else -> emptyList()
                }
                preset("test", script, stop = e.getString("state") == "stop")
                HarnessTarget(addType)
            }
            "add-name" -> {
                preset("name")
                HarnessTarget(addType)
            }
            "add-retest" -> {
                pending = null
                val libCategory = e.getString("lib_category")
                val libBrand = e.getString("lib_brand")
                if (libCategory != null && libBrand != null) {
                    // A real code set seeded by the harness (`real_<category>_<brand>`), e.g. --ei lib_index 2.
                    return HarnessTarget(listOf(Screen.Home, Screen.Manage, Screen.Add(AddStart.Retest("real_${libCategory}_$libBrand"))))
                }
                val ref = if (category == DeviceCategory.AC) "smp-daikin-1" else "smp-samsung-1"
                HarnessTarget(
                    listOf(Screen.Home, Screen.Manage, Screen.Add(AddStart.Retest("fx_retest"))),
                    seed = { store ->
                        store.seed(
                            SavedRemote(
                                id = "fx_retest", name = if (category == DeviceCategory.AC) "Office AC" else "Den TV",
                                category = category, brandId = brand, brandName = brand.replaceFirstChar { it.uppercase() },
                                codesetRef = ref, codesetTitle = ref, order = 99, lastUsed = 0L,
                            ),
                            Fixtures.sample(category, ref),
                        )
                    },
                )
            }
            else -> null
        }
    }
}
