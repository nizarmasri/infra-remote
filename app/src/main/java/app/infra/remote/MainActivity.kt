package app.infra.remote

import android.app.UiModeManager
import android.content.Intent
import android.os.PowerManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.Settings as SystemSettings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.infra.remote.data.ShortcutLaunch
import app.infra.remote.data.ThemeMode
import app.infra.remote.debug.Harness
import app.infra.remote.ir.HoldGuard
import app.infra.remote.ui.nav.InfraRoot
import app.infra.remote.ui.nav.NavCodec
import app.infra.remote.ui.nav.Navigator
import app.infra.remote.ui.nav.Screen
import app.infra.remote.ui.remote.HomeSession

class MainActivity : ComponentActivity() {

    private lateinit var services: Services
    private lateinit var navigator: Navigator
    private val session = HomeSession()
    private var appliedDark: Boolean? = null
    private var appliedMode: ThemeMode? = null
    private var harnessActive = false

    override fun onCreate(savedInstanceState: Bundle?) {
        val setup = if (BuildConfig.HARNESS) Harness.setup(this, intent) else null
        harnessActive = setup != null
        services = setup?.services ?: (application as InfraApp).services
        // Recreation / process death: restore the back stack (nothing is saved while it is Home only).
        val restored = savedInstanceState?.getString(KEY_STACK)?.let { saved ->
            NavCodec.decode(saved) { id -> services.store.get(id) != null }
        }
        if (restored != null && BuildConfig.HARNESS) android.util.Log.i("InfraNav", "restored stack ${restored.size}: ${NavCodec.encode(restored)}")
        navigator = Navigator(restored ?: setup?.stack ?: listOf(Screen.Home))
        if (savedInstanceState == null) session.pendingSheet = setup?.sheet
        openShortcutRemote(intent, restoring = savedInstanceState != null)

        // Screen off: the device stops being interactive at once, while onPause trails by up to
        // seconds; the send controller checks this during holds (QA m1).
        // From the application context: an Activity-bound PowerManager stored in the process-wide
        // HoldGuard would keep this Activity alive after it is destroyed (review 3, R3-K3).
        applicationContext.getSystemService(PowerManager::class.java)?.let { pm -> HoldGuard.interactive = { pm.isInteractive } }
        applySystemBars(isNight())
        super.onCreate(savedInstanceState)
        if (BuildConfig.HARNESS && setup == null) {
            // Harness "real" launches still get a predictable theme when asked for one.
            intent?.getStringExtra("theme")?.let { t ->
                services.settings.theme = if (t == "dark") ThemeMode.DARK else if (t == "light") ThemeMode.LIGHT else ThemeMode.AUTO
            }
        }
        val reduceMotion = SystemSettings.Global.getFloat(contentResolver, SystemSettings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        setContent {
            InfraRoot(services, navigator, session, reduceMotion, onThemeResolved = ::onThemeResolved)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (openShortcutRemote(intent, restoring = false)) {
            navigator.popToHome()
            session.closeSheets() // the opened remote shows, not a sheet left open on top (QA p12)
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        // A uiMode change (our own setApplicationNightMode after a theme pick, or the system flipping
        // dark mode under Auto) leaves the bars with the old appearance: dark icons on a dark app
        // (QA m4). Re-apply once the framework has handled the change.
        window.decorView.post { applySystemBars(isNight()) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (navigator.canPop) outState.putString(KEY_STACK, NavCodec.encode(navigator.screens))
    }

    // A held key must never outlive the user's view of the app (QA m1): every way out ends it.
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) hidden("focus") // Recents, notification shade, system dialogs
    }

    // Android 10+: fires as the Recents animation starts, a few hundred milliseconds before window focus is lost.
    override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {
        super.onTopResumedActivityChanged(isTopResumedActivity)
        if (!isTopResumedActivity) hidden("top")
    }

    override fun onPause() {
        super.onPause()
        hidden("pause")
    }

    override fun onStop() {
        super.onStop()
        hidden("stop")
    }

    private fun hidden(reason: String) {
        if (BuildConfig.HARNESS) android.util.Log.i("InfraHold", "host hidden: $reason")
        services.send.onHostHidden()
    }

    /** Launcher shortcut: `remote_id` extra opens that remote, once (see [ShortcutLaunch]). */
    private fun openShortcutRemote(intent: Intent?, restoring: Boolean): Boolean {
        if (intent == null) return false
        val id = ShortcutLaunch.take(
            read = { intent.getStringExtra(EXTRA_REMOTE_ID) },
            remove = { intent.removeExtra(EXTRA_REMOTE_ID) },
            restoring = restoring,
        ) ?: return false
        if (services.store.get(id) == null) return false
        services.store.markUsed(id)
        return true
    }

    private fun isNight(): Boolean = when (services.settings.theme) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.AUTO -> (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
    }

    private fun onThemeResolved(dark: Boolean) {
        if (appliedDark != dark) applySystemBars(dark)
        // Android 12+: make the system (splash, window background) use the in-app theme next launch.
        if (Build.VERSION.SDK_INT >= 31 && !harnessActive && appliedMode != services.settings.theme) {
            appliedMode = services.settings.theme
            val mode = when (services.settings.theme) {
                ThemeMode.AUTO -> UiModeManager.MODE_NIGHT_AUTO
                ThemeMode.DARK -> UiModeManager.MODE_NIGHT_YES
                ThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
            }
            val ui = getSystemService(UiModeManager::class.java)
            if (ui != null) runCatching { ui.setApplicationNightMode(mode) }
        }
    }

    private fun applySystemBars(dark: Boolean) {
        appliedDark = dark
        val status = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        val navigation = when (SystemBarLook.navigation(Build.VERSION.SDK_INT, dark)) {
            SystemBarLook.Nav.LIGHT_ICONS_CLEAR -> SystemBarStyle.dark(Color.TRANSPARENT)
            SystemBarLook.Nav.DARK_ICONS_CLEAR -> SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            SystemBarLook.Nav.LIGHT_ICONS_SCRIM -> SystemBarStyle.dark(SystemBarLook.LEGACY_NAV_SCRIM)
        }
        enableEdgeToEdge(statusBarStyle = status, navigationBarStyle = navigation)
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(if (dark) 0xFF0B0B0C.toInt() else 0xFFF4F3EF.toInt()))
    }

    companion object {
        const val EXTRA_REMOTE_ID = "remote_id"
        private const val KEY_STACK = "infra:stack"
    }
}

/**
 * Navigation bar look for (API level, app theme). Dark navigation-bar buttons are only reliable from
 * API 27 (`windowLightNavigationBar`), so on API 24-26 a light theme gets a translucent black scrim
 * behind the system's white buttons instead of a clear bar (they were invisible on the light body).
 */
internal object SystemBarLook {
    const val LEGACY_NAV_SCRIM = 0x66000000

    enum class Nav { LIGHT_ICONS_CLEAR, DARK_ICONS_CLEAR, LIGHT_ICONS_SCRIM }

    fun navigation(sdk: Int, dark: Boolean): Nav = when {
        dark -> Nav.LIGHT_ICONS_CLEAR
        sdk >= 27 -> Nav.DARK_ICONS_CLEAR
        else -> Nav.LIGHT_ICONS_SCRIM
    }
}
