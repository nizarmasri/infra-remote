package app.infra.remote.ui.manage

import app.infra.core.DeviceCategory
import app.infra.remote.data.SavedRemote
import app.infra.remote.debug.Fixtures
import app.infra.remote.debug.HarnessArgs
import app.infra.remote.debug.HarnessTarget
import app.infra.remote.ui.nav.Screen

/**
 * Debug-harness hook for Manage. Screens:
 *
 *   manage                                   the list (default fixture remotes)
 *   manage-edit  [--es remote fx_ac] [--ez focus true]   Edit sheet open (not focused unless asked)
 *   manage-lift  [--es remote fx_ac]         a row shown lifted (drag visuals)
 *   manage-undo                              "Kitchen fan deleted / Undo" snackbar (mockup state)
 *   manage-undo-lift                         both (the manage-dark mockup)
 */
object ManageHarness {

    class Preset(val edit: String?, val focus: Boolean, val lift: String?, val deleteFirst: String?)

    @Volatile
    private var pending: Preset? = null

    fun consume(): Preset? = pending.also { pending = null }

    fun resolve(args: HarnessArgs): HarnessTarget? {
        val e = args.extras
        val remote = e.getString("remote") ?: "fx_ac"
        val stack = listOf(Screen.Home, Screen.Manage)
        val kitchenFan: (app.infra.remote.data.FileRemoteStore) -> Unit = { store ->
            store.seed(
                SavedRemote(
                    id = "fx_kitchen_fan", name = "Kitchen fan", category = DeviceCategory.FAN, brandId = "dyson",
                    brandName = "Dyson", codesetRef = "fixture-fan", codesetTitle = "Dyson fixture", order = 50, lastUsed = 0L,
                ),
                Fixtures.fan,
            )
        }
        return when (args.screen) {
            "manage" -> {
                pending = null
                HarnessTarget(stack)
            }
            "manage-edit" -> {
                pending = Preset(edit = remote, focus = e.getBoolean("focus", false), lift = null, deleteFirst = null)
                HarnessTarget(stack)
            }
            "manage-lift" -> {
                pending = Preset(edit = null, focus = false, lift = remote, deleteFirst = null)
                HarnessTarget(stack)
            }
            "manage-undo", "manage-undo-lift" -> {
                pending = Preset(
                    edit = null, focus = false,
                    lift = if (args.screen == "manage-undo-lift") remote else null,
                    deleteFirst = "fx_kitchen_fan",
                )
                HarnessTarget(stack, seed = kitchenFan)
            }
            else -> null
        }
    }
}
