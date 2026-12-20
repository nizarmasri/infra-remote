package app.infra.remote.ui.nav

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.staticCompositionLocalOf
import app.infra.core.DeviceCategory

/** Destinations. The bottom of the back stack is always [Home]. */
@Immutable
sealed interface Screen {
    /**
     * The launch surface: the last-used remote, the empty state (no remotes) or the No-IR screen (no
     * blaster and no remotes). Resolved live from the store, so it never points at a deleted remote.
     */
    data object Home : Screen

    /** Add-device flow (ui/add). */
    data class Add(val start: AddStart = AddStart.Type) : Screen

    /** Manage remotes (ui/manage). */
    data object Manage : Screen

    /** Settings (ui/settings). */
    data object Settings : Screen

    /** "Where the codes come from" (ui/settings). */
    data object Sources : Screen

    /** "Open-source licences" (ui/settings). */
    data object Licences : Screen
}

/** Where the add flow starts. */
@Immutable
sealed interface AddStart {
    /** Step 1, Type ("1 of 4"). */
    data object Type : AddStart

    /** Step 2, Brand, type preselected (empty-state tiles; the counter reads "2 of 4"). */
    data class Brand(val category: DeviceCategory) : AddStart {
        // Stable across processes (an enum's own hashCode is identity-based). The screen is a key of the
        // root AnimatedContent, so this keeps rememberSaveable state restorable after process death.
        override fun hashCode(): Int = category.id.hashCode()
    }

    /**
     * "Test buttons again" from the Edit sheet: Test step for the remote's brand, starting after its
     * current code set; on success replace the code set of [remoteId] (store.replaceCodeset).
     */
    data class Retest(val remoteId: String) : AddStart
}

/** Sheets of the remote screen (the harness can open them directly). */
enum class RemoteSheet { Remotes, Numbers, More, MoreApps }

/**
 * A tiny back stack. Main thread. [push] / [pop] animate with the flow-step motion in the root.
 * Get it with [LocalNavigator].
 */
@Stable
class Navigator(initial: List<Screen> = listOf(Screen.Home)) {
    private val stack = mutableStateListOf<Screen>().apply { addAll(initial.ifEmpty { listOf(Screen.Home) }) }

    val current: Screen get() = stack.last()

    /** The whole stack, bottom ([Screen.Home]) first. */
    val screens: List<Screen> get() = stack.toList()
    val depth: Int get() = stack.size
    val canPop: Boolean get() = stack.size > 1

    /** True for the last transition being a pop (drives the mirrored motion). */
    var lastWasPop: Boolean = false
        private set

    fun push(screen: Screen) {
        lastWasPop = false
        stack.add(screen)
    }

    /** Returns false when already at [Screen.Home] (the activity should then finish). */
    fun pop(): Boolean {
        if (stack.size <= 1) return false
        lastWasPop = true
        stack.removeAt(stack.lastIndex)
        return true
    }

    /** Back to [Screen.Home] (e.g. after a remote was saved). */
    fun popToHome() {
        lastWasPop = true
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    /** Replaces the top screen (no back entry). */
    fun replace(screen: Screen) {
        lastWasPop = false
        if (stack.size <= 1 && stack.lastOrNull() == Screen.Home) stack.add(screen) else stack[stack.lastIndex] = screen
    }
}

val LocalNavigator = staticCompositionLocalOf<Navigator> { error("Navigator not provided") }

/**
 * Compact, process-safe form of the back stack for `onSaveInstanceState`, so activity recreation and
 * process death keep the user where they were (review flows-and-ac m4). Home is implicit at the
 * bottom; tokens are `|`-separated: `add`, `add.brand.<category>`, `add.retest.<remoteId>`, `manage`,
 * `settings`, `sources`, `licences`. Unknown tokens are dropped, so a newer or damaged form degrades to
 * a shorter stack, never a crash.
 */
object NavCodec {
    fun encode(stack: List<Screen>): String = stack.filter { it != Screen.Home }.joinToString("|", transform = ::token)

    /** [remoteExists] drops a Retest entry whose remote was deleted meanwhile. */
    fun decode(text: String?, remoteExists: (String) -> Boolean = { true }): List<Screen> {
        val out = mutableListOf<Screen>(Screen.Home)
        if (!text.isNullOrEmpty()) for (t in text.split('|')) parse(t, remoteExists)?.let { out += it }
        return out
    }

    private fun token(s: Screen): String = when (s) {
        Screen.Home -> "home"
        is Screen.Add -> when (val start = s.start) {
            AddStart.Type -> "add"
            is AddStart.Brand -> "add.brand." + start.category.id
            is AddStart.Retest -> "add.retest." + escape(start.remoteId)
        }
        Screen.Manage -> "manage"
        Screen.Settings -> "settings"
        Screen.Sources -> "sources"
        Screen.Licences -> "licences"
    }

    private fun parse(t: String, remoteExists: (String) -> Boolean): Screen? = when {
        t == "add" -> Screen.Add(AddStart.Type)
        t.startsWith("add.brand.") -> DeviceCategory.fromId(t.removePrefix("add.brand."))?.let { Screen.Add(AddStart.Brand(it)) }
        t.startsWith("add.retest.") -> unescape(t.removePrefix("add.retest."))
            .takeIf { it.isNotEmpty() && remoteExists(it) }?.let { Screen.Add(AddStart.Retest(it)) }
        t == "manage" -> Screen.Manage
        t == "settings" -> Screen.Settings
        t == "sources" -> Screen.Sources
        t == "licences" -> Screen.Licences
        else -> null
    }

    private fun escape(v: String) = v.replace("%", "%25").replace("|", "%7C")
    private fun unescape(v: String) = v.replace("%7C", "|").replace("%25", "%")
}
