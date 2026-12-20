package app.infra.remote.ui.settings

import app.infra.remote.debug.HarnessArgs
import app.infra.remote.debug.HarnessTarget
import app.infra.remote.ui.nav.Screen

/** Debug-harness hook for this package (owned by its engineer). See docs/agents/app-architecture.md. */
object SettingsHarness {
    fun resolve(args: HarnessArgs): HarnessTarget? = when (args.screen) {
        "settings" -> HarnessTarget(listOf(Screen.Home, Screen.Settings))
        "sources" -> HarnessTarget(listOf(Screen.Home, Screen.Settings, Screen.Sources))
        "licences" -> HarnessTarget(listOf(Screen.Home, Screen.Settings, Screen.Licences))
        else -> null
    }
}
