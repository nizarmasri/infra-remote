package app.infra.remote.ui.remote.layout

import app.infra.core.ButtonRemote
import app.infra.core.DeviceCategory
import app.infra.core.Keys
import app.infra.core.RemoteButton
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/*
 * The remote layout system of DESIGN.md section 5 as a pure function:
 *   (ButtonRemote, category, body width, body height) -> RemotePlan
 * No Compose or Android imports: unit-tested on the JVM. Composables in ui/remote render the plan.
 * All sizes are dp. "Body" = the area under the 56dp header and above the navigation-bar inset.
 */

/**
 * Size tokens resolved for a body width (DESIGN.md 5.7). [tight] = shrink step 4 on short screens
 * (QA M2): 48dp round keys, shorter rockers, a smaller d-pad floor.
 */
data class Metrics(val width: Float, val tight: Boolean = false) {
    val compact: Boolean = width < 380f
    val margin: Float = if (compact) 16f else 20f
    val content: Float = width - 2 * margin
    val key: Float = if (tight) 48f else if (compact) 56f else 60f
    val rockerW: Float = if (compact) 60f else 64f
    val rockerH: Float = if (tight) (if (compact) 128f else 144f) else if (compact) 160f else 176f
    val appH: Float = if (compact) 48f else 52f
    val dpad: Float = (width - 172f).coerceIn(200f, 256f)
    val dpadMin: Float = if (tight) DPAD_MIN_TIGHT else DPAD_MIN
    val splitPowerW: Float = 2 * key - 4f
    /** Gap between the rail's centre keys (MUTE, keypad). */
    val railColGap: Float = if (tight) 16f else RAIL_COL_GAP

    /** Column centres relative to the content's left edge (5.2). */
    val colLeft: Float = rockerW / 2
    val colCentre: Float = content / 2
    val colRight: Float = content - rockerW / 2

    companion object {
        const val BOTTOM_PAD = 16f
        const val PAD_KEY_H = 56f
        const val PAD_GAP = 8f
        const val FEATURE_H = 52f
        const val GRID_GAP = 8f
        const val RAIL_COL_GAP = 24f
        const val SPILL_AIR = 24f
        const val DPAD_MIN = 184f
        const val DPAD_MIN_TIGHT = 168f
        const val LEFT_RIGHT_H = 64f
        const val SIMPLE_KEY_H = 52f
        const val SIMPLE_GAP = 12f
    }
}

enum class KeyStyle { ROUND, POWER, LABELLED }

/** One slot on the remote surface. */
sealed interface Cell {
    data class Key(val button: RemoteButton, val style: KeyStyle) : Cell
    data class SplitPower(val on: RemoteButton, val off: RemoteButton) : Cell
    data object More : Cell
    data object Keypad : Cell
}

/** A three-column row after the 3/2/1 placement rule (5.2). */
data class Row3(val left: Cell?, val centre: Cell?, val right: Cell?) {
    val count: Int get() = listOfNotNull(left, centre, right).size
}

data class AppCell(val button: RemoteButton?, val label: String, val swatch: KeyText.Swatch?, val moreApps: Boolean = false)

/** Rail side: a vertical rocker, or a single round key when only one half exists (5.5 rule 5). */
sealed interface RailSide {
    data class Rocker(val up: RemoteButton, val down: RemoteButton, val label: String) : RailSide
    data class Single(val button: RemoteButton) : RailSide
}

enum class RailMode {
    /**
     * Rockers at the outer columns, centre column in the middle. A missing side leaves its column
     * empty: learned positions never move (design QA D2).
     */
    SPREAD,

    /** Former rule (lone rocker grouped with the centre column). No longer produced. */
    GROUPED,
}

sealed interface Zone {
    val height: Float

    data class TopRow(val row: Row3, override val height: Float) : Zone
    /**
     * App keys. [rowSizes] = keys per row (each row's keys share its width equally); usually all
     * [columns], but five apps are 3 + 2 (design QA D3: never a hole).
     */
    data class Apps(
        val columns: Int, val cells: List<AppCell>, val keyHeight: Float, val shortLabels: Boolean,
        val rowSizes: List<Int> = cells.indices.chunked(columns).map { it.size },
    ) : Zone {
        val rows: Int get() = rowSizes.size
        override val height: Float get() = rows * keyHeight + (rows - 1) * Metrics.GRID_GAP
    }
    /** 12 cells: 1-9, then bottom-left, 0, bottom-right (null = empty). */
    data class NumberPad(val cells: List<RemoteButton?>) : Zone {
        override val height: Float get() = 4 * Metrics.PAD_KEY_H + 3 * Metrics.PAD_GAP
    }
    data class FeatureGrid(val cells: List<RemoteButton>) : Zone {
        val rows: Int get() = ceil(cells.size / 2f).toInt()
        override val height: Float get() = rows * Metrics.FEATURE_H + (rows - 1) * Metrics.GRID_GAP
    }
    data class DPad(
        val size: Float,
        val up: RemoteButton?, val down: RemoteButton?, val left: RemoteButton?, val right: RemoteButton?,
        val ok: RemoteButton?,
    ) : Zone {
        override val height: Float get() = size
    }
    /**
     * Transport keys in canonical slots (REW/PREV · PLAY · FF/NEXT). [bar]: drawn as one segmented bar
     * (design QA D6), only for all three or a symmetric pair (REW + FF, PREV + NEXT); otherwise round
     * keys in their columns (design QA N1).
     */
    data class MediaRow(val row: Row3, override val height: Float, val bar: Boolean = true) : Zone
    /**
     * Up and Down without Left/Right: a vertical rocker in the centre column (D7). [ok], when the
     * set has one, is a round key in the right column.
     */
    data class UpDown(val up: RemoteButton, val down: RemoteButton, override val height: Float, val ok: RemoteButton? = null) : Zone
    /** Left and Right only (no OK): a horizontal rocker across the content width (design QA N3). */
    data class LeftRight(val left: RemoteButton, val right: RemoteButton, override val height: Float) : Zone
    /**
     * One or two arrows (not a full pad) and/or OK: round keys in canonical columns, Left left,
     * Right right, OK (or Up/Down) centre (design QA N3).
     */
    data class PadRow(val row: Row3, override val height: Float) : Zone
    data class NavRow(val row: Row3, override val height: Float) : Zone
    data class Rail(
        val left: RailSide?, val centre: List<Cell>, val right: RailSide?, val mode: RailMode,
        override val height: Float,
    ) : Zone
    /** Rail without rockers: MUTE centre, keypad right (5.5 rule 4). */
    data class RailRow(val row: Row3, override val height: Float) : Zone
    /** ≤ 3 keys in total: a centred column of labelled keys (5.5 rule 6). */
    data class Simple(val buttons: List<RemoteButton>) : Zone {
        override val height: Float
            get() = buttons.size * Metrics.SIMPLE_KEY_H + (buttons.size - 1) * Metrics.SIMPLE_GAP
    }
}

data class PlacedZone(val zone: Zone, val gapAbove: Float)

enum class MoreSection { PLAYBACK, COLOURS, INPUTS, APPS, POWER, PICTURE_SOUND, MENUS, OTHER }

data class MoreGroup(val section: MoreSection, val keys: List<RemoteButton?>)

/**
 * Everything not on the remote surface (DESIGN.md 6.5). [COLOURS] has exactly four entries in
 * red/green/yellow/blue order (null = that colour is missing).
 */
data class MorePlan(val groups: List<MoreGroup>) {
    val keyCount: Int get() = groups.sumOf { g -> g.keys.count { it != null } }
    val isEmpty: Boolean get() = keyCount == 0

    /** The filter field shows from 12 keys (design QA D4). */
    val showFilter: Boolean get() = keyCount >= 12
}

/** The number pad's 12 cells (sheet or inline), or null when the code set has no digits. */
data class PadPlan(val cells: List<RemoteButton?>)

data class RemotePlan(
    val metrics: Metrics,
    val bodyHeight: Float,
    /** Zones top to bottom. The first zone's gap is 0: free space collects above it. */
    val zones: List<PlacedZone>,
    val more: MorePlan,
    /** Number pad contents (shown inline or in the Numbers sheet), null without digits. */
    val pad: PadPlan?,
    val padInline: Boolean,
    /**
     * 0 = no shrink; 1 = gaps; 2 = d-pad; 3 = apps one row (5.7); 4 = compact controls (48dp keys,
     * short rockers, tighter gaps, d-pad to 168); 5 = apps move to More (QA M2: fit 640dp screens);
     * 6 = the transport keys move to More (design QA N11).
     */
    val shrinkStep: Int,
    /**
     * Last resort: the body scrolls (rail at the bottom of the scroll content). Keys then send on
     * release and a drag never sends (`LocalScrollSafeKeys`, QA M2).
     */
    val scroll: Boolean,
    val contentHeight: Float,
    /**
     * Custom keys left out because they duplicate a control already on this plan's surface (e.g. a
     * custom "Keypad" next to the rail's keypad opener; design QA H1.6). Never shown.
     */
    val dropped: List<RemoteButton> = emptyList(),
) {
    /** One line for logcat (`InfraLayout`). */
    fun describe(): String = buildString {
        append("w=${metrics.width.toInt()} h=${bodyHeight.toInt()} used=${contentHeight.toInt()} ")
        append("shrink=$shrinkStep scroll=$scroll padInline=$padInline more=${more.keyCount} dropped=${dropped.size} zones=")
        append(zones.joinToString(",") { it.zone::class.simpleName + "@" + it.gapAbove.toInt() })
    }
}

object RemoteLayout {

    fun plan(remote: ButtonRemote, category: DeviceCategory, widthDp: Float, heightDp: Float): RemotePlan =
        Planner(remote, category, Metrics(widthDp), heightDp).run()

    // App priority (5.4): catalogue order, then other APP_* alphabetically.
    internal fun orderApps(apps: List<RemoteButton>): List<RemoteButton> =
        apps.sortedWith(compareBy<RemoteButton>({ KeyText.app(it.key)?.priority ?: Int.MAX_VALUE }, { KeyText.label(it) }))
}

private class Planner(
    private val remote: ButtonRemote,
    private val category: DeviceCategory,
    private var m: Metrics, // becomes tight at shrink step 4
    private val bodyHeight: Float,
) {
    private val all: List<RemoteButton> = remote.buttons
    private val used = HashSet<RemoteButton>() // identity of RemoteButton (no equals override)

    private fun k(key: String): RemoteButton? = remote[key]?.takeIf { it !in used }
    private fun take(key: String): RemoteButton? = k(key)?.also { used += it }
    private fun firstOf(vararg keys: String): RemoteButton? = keys.firstNotNullOfOrNull { k(it) }?.also { used += it }

    private val isTvLike = category == DeviceCategory.TV || category == DeviceCategory.MEDIA_BOX
    private val hasMediaRow = category == DeviceCategory.MEDIA_BOX || category == DeviceCategory.AUDIO
    private val hasAppsZone = isTvLike

    fun run(): RemotePlan {
        val distinct = all.size
        if (distinct <= 3) return simple()

        // ---- Top row: POWER · INPUT · MORE
        val power: Cell? = when {
            k(Keys.POWER) != null -> Cell.Key(take(Keys.POWER)!!, KeyStyle.POWER)
            k(Keys.POWER_ON) != null && k(Keys.POWER_OFF) != null ->
                Cell.SplitPower(take(Keys.POWER_ON)!!, take(Keys.POWER_OFF)!!)
            k(Keys.POWER_OFF) != null -> Cell.Key(take(Keys.POWER_OFF)!!, KeyStyle.POWER)
            k(Keys.POWER_ON) != null -> Cell.Key(take(Keys.POWER_ON)!!, KeyStyle.POWER)
            else -> null
        }
        var input: Cell? = take(Keys.INPUT)?.let { Cell.Key(it, KeyStyle.LABELLED) }
        // Fans: the empty top-centre slot takes Mode, the fan's equivalent of Input (design QA D10).
        if (input == null && category == DeviceCategory.FAN) {
            input = (take(Keys.FAN_MODE) ?: all.firstOrNull { it !in used && it.key.isEmpty() && KeyText.label(it).equals("Mode", true) }
                ?.also { used += it })?.let { Cell.Key(it, KeyStyle.LABELLED) }
        }

        // ---- Apps
        var appButtons: List<RemoteButton> = if (hasAppsZone) {
            val apps = all.filter { Keys.isApp(it.key) && it !in used }
            RemoteLayout.orderApps(apps)
        } else emptyList()
        var appsLauncher: RemoteButton? = null
        if (hasAppsZone && appButtons.isEmpty()) appsLauncher = take(Keys.APPS)

        // ---- D-pad
        val up = take(Keys.UP); val down = take(Keys.DOWN); val left = take(Keys.LEFT); val right = take(Keys.RIGHT)
        val arrows = listOfNotNull(up, down, left, right).size
        // Enter doubles as the number pad's bottom-right key, so it stands in for OK only next to arrows.
        val ok = if (arrows > 0) (take(Keys.OK) ?: take(Keys.ENTER)) else take(Keys.OK)
        // The circle only for three or four arrows; fewer get shapes their size (design QA D7, N3).
        val hasDpad = arrows >= 3
        val upDown = if (up != null && down != null && left == null && right == null) up to down else null
        val leftRight = if (left != null && right != null && up == null && down == null && ok == null) left to right else null
        val padRow: Row3? = if (!hasDpad && upDown == null && leftRight == null && (arrows > 0 || ok != null)) {
            fun round(b: RemoteButton?) = b?.let { Cell.Key(it, KeyStyle.ROUND) }
            val vertical = up ?: down
            var l = round(left); var c = round(ok ?: vertical); var r = round(right)
            if (ok != null && vertical != null) { if (l == null) l = round(vertical) else r = round(vertical) }
            Row3(l, c, r)
        } else null

        // ---- Media row (boxes, soundbars)
        var mediaKeys: List<RemoteButton> = emptyList()
        var mediaBar = true
        val media: Row3? = if (hasMediaRow) {
            val l = firstOf(Keys.REWIND, Keys.PREVIOUS)
            val c = firstOf(Keys.PLAY_PAUSE, Keys.PLAY)
            val r = firstOf(Keys.FAST_FORWARD, Keys.NEXT)
            mediaKeys = listOfNotNull(l, c, r)
            // One segment of a bar reads as a slider: a bar only for all three or a symmetric pair (N1).
            mediaBar = mediaKeys.size == 3 || (c == null && l != null && r != null &&
                ((l.key == Keys.REWIND && r.key == Keys.FAST_FORWARD) || (l.key == Keys.PREVIOUS && r.key == Keys.NEXT)))
            canonical(l, c, r)
        } else null
        var mediaInMore = false

        // ---- Nav row
        val navL = firstOf(Keys.BACK, Keys.EXIT)
        val navC = firstOf(Keys.HOME, Keys.APPS, Keys.GUIDE)
        val navR = firstOf(Keys.MENU, Keys.SETTINGS, Keys.OPTIONS)
        val nav = canonical(navL, navC, navR) // learned positions; an empty slot stays empty (D2)

        // ---- Rail
        var leftSide = railSide(leftRockers())
        var rightSide = railSide(rightRockers())
        if (!isTvLike && category != DeviceCategory.AC) {
            if (rightSide == null) rightSide = customRocker()
            if (leftSide == null) leftSide = customRocker()
        }
        val mute = take(Keys.MUTE)

        // ---- Digits / number pad
        val pad = padPlan()
        val hasPad = pad != null

        // ---- Build and fit
        var gapsShrunk = false
        var gapsTight = false
        var dpadSize = m.dpad
        var appsOneRow = false
        var appsInMore = false
        var padInline = false
        var features: List<RemoteButton> = emptyList()
        var moreAppsOverflow: List<RemoteButton> = emptyList()

        fun appsZone(): Zone.Apps? {
            if (appsInMore) return null
            if (appsLauncher != null) {
                return Zone.Apps(1, listOf(AppCell(appsLauncher, KeyText.label(appsLauncher), null)), m.appH, false)
            }
            if (appButtons.isEmpty()) return null
            val n = appButtons.size
            val (cols, shown, overflow) = when {
                // One row: three across on compact widths, so names never ellipsize ("Disne…", QA M2).
                appsOneRow && m.compact && n >= 3 -> Triple(3, appButtons.take(3), appButtons.drop(3))
                appsOneRow && n >= 4 -> Triple(4, appButtons.take(4), appButtons.drop(4))
                appsOneRow -> Triple(n, appButtons, emptyList())
                n == 1 -> Triple(1, appButtons, emptyList())
                n == 2 -> Triple(2, appButtons, emptyList())
                n == 3 -> Triple(3, appButtons, emptyList())
                n == 4 -> Triple(2, appButtons, emptyList())
                n <= 6 -> Triple(3, appButtons, emptyList())
                else -> Triple(3, appButtons.take(5), appButtons.drop(5))
            }
            moreAppsOverflow = overflow
            val short = cols >= 3
            // Five apps: a row of three (short labels) above a row of two (full names), never a hole (D3).
            val threeTwo = !appsOneRow && n == 5
            val cells = shown.mapIndexed { i, b ->
                val info = KeyText.appInfo(b)
                AppCell(b, if (short && !(threeTwo && i >= 3)) info.short else info.name, info.swatch)
            } + if (!appsOneRow && overflow.isNotEmpty()) listOf(AppCell(null, "More apps", null, moreApps = true)) else emptyList()
            return if (threeTwo) Zone.Apps(3, cells, m.appH, true, rowSizes = listOf(3, 2)) else Zone.Apps(cols, cells, m.appH, short)
        }

        fun build(withMore: Boolean): List<Zone> {
            val zones = ArrayList<Zone>()
            // Power left, ⋯ right, Input (or a fan's Mode) centre: empty slots stay empty (design QA N5).
            val more = if (withMore) Cell.More else null
            if (power != null || input != null || more != null) zones += Zone.TopRow(Row3(power, input, more), m.key)
            appsZone()?.let { zones += it }
            if (features.isNotEmpty()) zones += Zone.FeatureGrid(features)
            if (padInline && pad != null) zones += Zone.NumberPad(pad.cells)
            if (hasDpad) zones += Zone.DPad(dpadSize, up, down, left, right, ok)
            if (upDown != null) zones += Zone.UpDown(upDown.first, upDown.second, m.rockerH, ok)
            if (leftRight != null) zones += Zone.LeftRight(leftRight.first, leftRight.second, Metrics.LEFT_RIGHT_H)
            if (padRow != null) zones += Zone.PadRow(padRow, m.key)
            if (media != null && !mediaInMore) zones += Zone.MediaRow(media, if (mediaBar) Metrics.FEATURE_H else m.key, mediaBar)
            if (nav != null) zones += Zone.NavRow(nav, m.key)
            val keypad = hasPad && !padInline
            val centre = listOfNotNull(mute?.let { Cell.Key(it, KeyStyle.ROUND) }, if (keypad) Cell.Keypad else null)
            if (leftSide != null || rightSide != null) {
                val colH = if (centre.isEmpty()) 0f else centre.size * m.key + (centre.size - 1) * m.railColGap
                val sideH = max(sideHeight(leftSide), sideHeight(rightSide))
                zones += Zone.Rail(leftSide, centre, rightSide, RailMode.SPREAD, max(colH, sideH))
            } else if (centre.isNotEmpty()) {
                val muteCell = centre.firstOrNull { it is Cell.Key }
                val keypadCell = centre.firstOrNull { it is Cell.Keypad }
                zones += Zone.RailRow(Row3(null, muteCell, keypadCell), m.key)
            }
            return zones
        }

        fun gaps(zones: List<Zone>): List<PlacedZone> = zones.mapIndexed { i, z ->
            val gap = when {
                i == 0 -> 0f
                z is Zone.Rail || z is Zone.RailRow -> if (gapsTight) 16f else if (gapsShrunk) 20f else 32f
                zones[i - 1] is Zone.TopRow && z is Zone.Apps -> if (gapsTight) 12f else if (gapsShrunk) 16f else 20f
                else -> if (gapsTight) 12f else if (gapsShrunk) 16f else 24f
            }
            PlacedZone(z, gap)
        }

        fun total(placed: List<PlacedZone>): Float =
            placed.sumOf { (it.zone.height + it.gapAbove).toDouble() }.toFloat() + Metrics.BOTTOM_PAD

        // A More key is assumed while fitting (same height either way); dropped at the end if unused.
        var placed = gaps(build(withMore = true))
        var shrink = 0
        if (total(placed) > bodyHeight) {
            gapsShrunk = true; shrink = 1
            placed = gaps(build(true))
        }
        if (total(placed) > bodyHeight && hasDpad) {
            shrink = 2
            dpadSize = max(m.dpadMin, m.dpad - (total(placed) - bodyHeight))
            placed = gaps(build(true))
        }
        val appsZoneNow = placed.firstOrNull { it.zone is Zone.Apps }?.zone as Zone.Apps?
        if (total(placed) > bodyHeight && appsZoneNow != null && appsZoneNow.rows > 1) {
            shrink = 3
            appsOneRow = true
            placed = gaps(build(true))
        }
        // Short screens (360x640dp, QA M2): compact controls before anything leaves the surface.
        if (total(placed) > bodyHeight) {
            shrink = 4
            m = m.copy(tight = true)
            gapsTight = true
            placed = gaps(build(true))
            if (hasDpad && total(placed) > bodyHeight) {
                dpadSize = max(m.dpadMin, dpadSize - (total(placed) - bodyHeight))
                placed = gaps(build(true))
            }
        }
        // Then the app row moves into More (its Apps section); the More key is always on the top row.
        if (total(placed) > bodyHeight && placed.any { it.zone is Zone.Apps }) {
            shrink = 5
            appsInMore = true
            appsLauncher?.let { used -= it } // the Apps launcher key goes with them
            placed = gaps(build(true))
        }
        // Then the transport keys (they wait in More › Playback), so the rail never scrolls off (N11).
        if (total(placed) > bodyHeight && placed.any { it.zone is Zone.MediaRow }) {
            shrink = 6
            mediaInMore = true
            used -= mediaKeys.toSet()
            placed = gaps(build(true))
        }
        val scroll = total(placed) > bodyHeight + 0.5f
        fun markShownApps() {
            (placed.firstOrNull { it.zone is Zone.Apps }?.zone as Zone.Apps?)?.cells?.forEach { c -> c.button?.let { used += it } }
        }
        markShownApps()

        // ---- Spill (5.6): only when nothing had to shrink.
        if (shrink == 0 && !scroll) {
            fun free(): Float = bodyHeight - total(placed)
            // 1. Inline number pad (TV / box).
            if (pad != null && isTvLike) {
                // Taking the keypad key out of the rail can only make the rail shorter or equal.
                val need = Zone.NumberPad(pad.cells).height + 24f + Metrics.SPILL_AIR
                if (free() >= need) {
                    padInline = true
                    placed = gaps(build(true))
                }
            }
            // 2. Feature grid (generic types; TVs only without d-pad and digits).
            val gridAllowed = category != DeviceCategory.TV || (!hasDpad && pad == null)
            if (gridAllowed) {
                val candidates = featureCandidates()
                if (candidates.isNotEmpty()) {
                    val rowH = Metrics.FEATURE_H + Metrics.GRID_GAP
                    val avail = free() - 24f - Metrics.SPILL_AIR + Metrics.GRID_GAP
                    val rows = min(3, min(ceil(candidates.size / 2f).toInt(), (avail / rowH).toInt()))
                    if (rows > 0) {
                        // Whole rows only: an odd last key never spans the row (design QA M2).
                        val take = min(rows * 2, candidates.size / 2 * 2)
                        features = candidates.take(take)
                        used += features
                        // The odd one out takes an empty top-centre slot (generic types), else More.
                        val odd = candidates.getOrNull(take)
                        if (odd != null && input == null && !isTvLike && take < rows * 2) {
                            input = Cell.Key(odd, KeyStyle.LABELLED)
                            used += odd
                        }
                        placed = gaps(build(true))
                    }
                }
            }
        }

        // ---- More sheet: everything not placed.
        val padKeys = pad?.cells?.filterNotNull()?.toSet().orEmpty()
        markShownApps()
        val restAll = all.filter { it !in used && it !in padKeys }
        val keypadOnSurface = pad != null // inline pad or the rail's keypad opener
        val surface = surfaceLabels(placed)
        // A custom key is a duplicate only when it sends what the surface control of the same name
        // sends, or is a keypad word next to a keypad; a different signal stays reachable in More,
        // whatever the labels (review 3, R3-L1; also covers 18-character truncation collisions).
        val dropped = restAll.filter { b ->
            if (b.key.isNotEmpty()) return@filter false
            val name = KeyText.label(b).lowercase()
            (keypadOnSurface && name in KEYPAD_WORDS) || surface[name]?.any { it == b.command } == true
        }
        var rest = restAll - dropped.toSet()
        // A More sheet for one key: on generic types it takes the empty top-centre slot instead (M2/D10).
        if (rest.size == 1 && input == null && !isTvLike && !scroll) {
            input = Cell.Key(rest[0], KeyStyle.LABELLED)
            used += rest[0]
            rest = emptyList()
        }
        val more = morePlan(rest)
        if (more.isEmpty) placed = gaps(build(withMore = false))

        val finalPlaced = if (placed.isNotEmpty()) placed.mapIndexed { i, p -> if (i == 0) p.copy(gapAbove = 0f) else p } else placed
        return RemotePlan(
            metrics = m, bodyHeight = bodyHeight, zones = finalPlaced, more = more, pad = pad,
            padInline = padInline, shrinkStep = shrink, scroll = scroll, contentHeight = total(finalPlaced),
            dropped = dropped,
        )
    }

    /** Lower-cased names of the controls on the surface, for dropping duplicate custom keys. */
    /** Lower-cased names (label and description) of the controls on the surface → their commands. */
    private fun surfaceLabels(placed: List<PlacedZone>): Map<String, List<app.infra.core.IrCommand>> {
        val out = HashMap<String, MutableList<app.infra.core.IrCommand>>()
        fun add(b: RemoteButton?) {
            if (b == null) return
            for (n in setOf(KeyText.label(b).lowercase(), KeyText.description(b).lowercase())) out.getOrPut(n) { ArrayList() } += b.command
        }
        fun cell(c: Cell?) { when (c) { is Cell.Key -> add(c.button); is Cell.SplitPower -> { add(c.on); add(c.off) }; else -> Unit } }
        fun row(r: Row3) { cell(r.left); cell(r.centre); cell(r.right) }
        for (p in placed) when (val z = p.zone) {
            is Zone.TopRow -> row(z.row)
            is Zone.MediaRow -> row(z.row)
            is Zone.NavRow -> row(z.row)
            is Zone.RailRow -> row(z.row)
            is Zone.Apps -> z.cells.forEach { add(it.button) }
            is Zone.FeatureGrid -> z.cells.forEach(::add)
            is Zone.DPad -> listOf(z.up, z.down, z.left, z.right, z.ok).forEach(::add)
            is Zone.Rail -> {
                z.centre.forEach(::cell)
                listOfNotNull(z.left, z.right).forEach { side ->
                    when (side) { is RailSide.Rocker -> { add(side.up); add(side.down) }; is RailSide.Single -> add(side.button) }
                }
            }
            is Zone.Simple -> z.buttons.forEach(::add)
            is Zone.UpDown -> { add(z.up); add(z.down); add(z.ok) }
            is Zone.LeftRight -> { add(z.left); add(z.right) }
            is Zone.PadRow -> row(z.row)
            is Zone.NumberPad -> Unit
        }
        return out
    }

    private companion object {
        /** Custom keys that only open a number pad: dropped when the surface already has one. */
        val KEYPAD_WORDS = setOf("keypad", "number pad", "numbers", "123", "0-9", "digits")
    }

    // ------------------------------------------------------------------ helpers

    private fun canonical(l: RemoteButton?, c: RemoteButton?, r: RemoteButton?): Row3? =
        if (l == null && c == null && r == null) null
        else Row3(l?.let { Cell.Key(it, KeyStyle.ROUND) }, c?.let { Cell.Key(it, KeyStyle.ROUND) }, r?.let { Cell.Key(it, KeyStyle.ROUND) })

    /**
     * A ± pair the canonical rail rules don't cover (design QA D10): canonical Brightness/Timer
     * pairs, or custom keys whose labels differ only by up/down, +/−, e.g. "Temperature up" and
     * "Temperature down". Rocker label: a short form of the shared base ("Temp", "Light", "Timer").
     */
    private fun customRocker(): RailSide? {
        // Canonical pairs the category's own rail rules don't use (e.g. a fan's Temperature ±,
        // a receiver's Ch ± presets), then custom pairs.
        for (o in listOf(
            Pair2(Keys.TEMP_UP, Keys.TEMP_DOWN, "Temp"), Pair2(Keys.BRIGHTNESS_UP, Keys.BRIGHTNESS_DOWN, "Light"),
            Pair2(Keys.CH_UP, Keys.CH_DOWN, "Ch"), Pair2(Keys.FAN_SPEED_UP, Keys.FAN_SPEED_DOWN, "Speed"),
            Pair2(Keys.ZOOM_IN, Keys.ZOOM_OUT, "Zoom"), Pair2(Keys.VOL_UP, Keys.VOL_DOWN, "Vol"),
        )) {
            if (k(o.up) != null && k(o.down) != null) return RailSide.Rocker(take(o.up)!!, take(o.down)!!, o.label)
        }
        val customs = all.filter { it !in used && it.key.isEmpty() }
        val ups = customs.mapNotNull { b -> PlusMinus.split(KeyText.label(b))?.takeIf { it.second }?.let { it.first to b } }
        for ((base, upKey) in ups) {
            val downKey = customs.firstOrNull { b -> PlusMinus.split(KeyText.label(b))?.let { it.first == base && !it.second } == true }
                ?: continue
            used += upKey; used += downKey
            return RailSide.Rocker(upKey, downKey, PlusMinus.shortLabel(base))
        }
        return null
    }

    private fun sideHeight(side: RailSide?): Float = when (side) {
        is RailSide.Rocker -> m.rockerH
        is RailSide.Single -> m.key
        null -> 0f
    }

    private data class Pair2(val up: String, val down: String, val label: String)

    private fun leftRockers(): List<Pair2> = when (category) {
        DeviceCategory.FAN -> listOf(Pair2(Keys.FAN_SPEED_UP, Keys.FAN_SPEED_DOWN, "Speed"), Pair2(Keys.VOL_UP, Keys.VOL_DOWN, "Vol"))
        DeviceCategory.AC -> listOf(Pair2(Keys.TEMP_UP, Keys.TEMP_DOWN, "Temp"))
        else -> listOf(Pair2(Keys.VOL_UP, Keys.VOL_DOWN, "Vol"))
    }

    private fun rightRockers(): List<Pair2> = when (category) {
        DeviceCategory.TV, DeviceCategory.MEDIA_BOX -> listOf(Pair2(Keys.CH_UP, Keys.CH_DOWN, "Ch"))
        DeviceCategory.PROJECTOR -> listOf(
            Pair2(Keys.ZOOM_IN, Keys.ZOOM_OUT, "Zoom"), Pair2(Keys.FOCUS_IN, Keys.FOCUS_OUT, "Focus"),
            Pair2(Keys.KEYSTONE_UP, Keys.KEYSTONE_DOWN, "Keystone"),
        )
        DeviceCategory.AUDIO -> listOf(Pair2(Keys.BASS_UP, Keys.BASS_DOWN, "Bass"), Pair2(Keys.TREBLE_UP, Keys.TREBLE_DOWN, "Treble"))
        DeviceCategory.FAN, DeviceCategory.AC -> emptyList()
    }

    /** First complete pair wins; otherwise the first alternative with one half becomes a round key. */
    private fun railSide(options: List<Pair2>): RailSide? {
        for (o in options) {
            if (k(o.up) != null && k(o.down) != null) return RailSide.Rocker(take(o.up)!!, take(o.down)!!, o.label)
        }
        for (o in options) {
            val single = k(o.up) ?: k(o.down)
            if (single != null) {
                used += single
                return RailSide.Single(single)
            }
        }
        return null
    }

    private val digitKeys = listOf(
        Keys.DIGIT_1, Keys.DIGIT_2, Keys.DIGIT_3, Keys.DIGIT_4, Keys.DIGIT_5, Keys.DIGIT_6,
        Keys.DIGIT_7, Keys.DIGIT_8, Keys.DIGIT_9,
    )

    /** Number pad (4.8) when the code set has at least five digits. Does not mark keys used. */
    private fun padPlan(): PadPlan? {
        val digits = (digitKeys + Keys.DIGIT_0).count { remote.has(it) }
        if (digits < 5) return null
        val cells = ArrayList<RemoteButton?>(12)
        digitKeys.forEach { cells += remote[it] }
        val dash = remote[Keys.DIGIT_DASH]
        val enter = remote[Keys.ENTER]?.takeIf { it !in used } // ENTER may already be the d-pad's OK
        val prev = remote[Keys.CH_PREV]?.takeIf { it !in used }
        val bl = dash ?: prev
        val br = enter ?: prev?.takeIf { it !== bl }
        cells += bl; cells += remote[Keys.DIGIT_0]; cells += br
        return PadPlan(cells)
    }

    // ------------------------------------------------------------------ feature grid (5.6, 5.8)

    private class Rule(val keys: List<String>, val words: List<String> = emptyList())

    private fun rules(): List<Rule> = when (category) {
        DeviceCategory.AUDIO -> listOf(
            Rule(listOf(Keys.SOUND_MODE)),
            Rule(emptyList(), listOf("movie*", "cinema*")), Rule(emptyList(), listOf("music*")),
            Rule(listOf(Keys.NIGHT_MODE), listOf("night")), Rule(emptyList(), listOf("voice", "dialog*", "dialogue")),
            Rule(listOf(Keys.SURROUND), listOf("surround*")),
            Rule(listOf(Keys.INPUT_BLUETOOTH), listOf("bluetooth")), Rule(listOf(Keys.INPUT_OPTICAL), listOf("optical")),
            Rule(emptyList(), listOf("arc")), Rule(listOf(Keys.INPUT_TV)), Rule(listOf(Keys.INPUT_AUX), listOf("aux")),
            Rule(listOf(Keys.INPUT_HDMI1, Keys.INPUT_HDMI2, Keys.INPUT_HDMI3, Keys.INPUT_HDMI4, Keys.INPUT_HDMI5)),
        )
        DeviceCategory.PROJECTOR -> listOf(
            Rule(listOf(Keys.BLANK), listOf("blank", "av mute", "mute")), Rule(listOf(Keys.FREEZE), listOf("freeze")),
            Rule(listOf(Keys.FOCUS_IN, Keys.FOCUS_OUT), listOf("focus")), Rule(listOf(Keys.ZOOM_IN, Keys.ZOOM_OUT), listOf("zoom")),
            Rule(listOf(Keys.KEYSTONE_UP, Keys.KEYSTONE_DOWN), listOf("keystone")),
            Rule(listOf(Keys.PICTURE_MODE)), Rule(listOf(Keys.ASPECT)), Rule(emptyList(), listOf("eco")),
            Rule(listOf(Keys.AUTO_ADJUST)),
        )
        DeviceCategory.FAN -> listOf(
            Rule(listOf(Keys.FAN_SPEED, Keys.FAN_SPEED_UP, Keys.FAN_SPEED_DOWN), listOf("speed")),
            Rule(listOf(Keys.OSCILLATE), listOf("oscillat*", "swing", "rotat*")), Rule(listOf(Keys.TIMER), listOf("timer")),
            Rule(listOf(Keys.FAN_MODE), listOf("mode")), Rule(listOf(Keys.LIGHT), listOf("light*")),
            Rule(emptyList(), listOf("ion*", "ioniser", "ionizer")),
        )
        else -> listOf(
            Rule(listOf(Keys.GUIDE)), Rule(listOf(Keys.INFO)), Rule(listOf(Keys.RECORD)), Rule(listOf(Keys.SUBTITLE)),
            Rule(listOf(Keys.AUDIO)),
        )
    }

    /**
     * Whole-word match of [word] in [label] (case-insensitive): "arc" matches "HDMI ARC" but not
     * "Search"; a word ending in a stem marker '*' matches as a prefix ("oscillat*" → "Oscillation").
     */
    private fun matchesWord(label: String, word: String): Boolean =
        WordPatterns.of(word).containsMatchIn(label.lowercase())

    private val notForGrid = setOf(
        Keys.Group.DIGITS, Keys.Group.COLOR, Keys.Group.PLAYBACK, Keys.Group.POWER, Keys.Group.NAVIGATION,
    )

    /** Feature-grid keys in type priority order, then other leftovers (generic types only). */
    private fun featureCandidates(): List<RemoteButton> {
        val padCells = padPlan()?.cells?.filterNotNull()?.toSet().orEmpty() // Last/Enter/−/−− live in the pad
        val free = all.filter { it !in used && it !in padCells && !(Keys.group(it.key) == Keys.Group.DIGITS) }
        val out = ArrayList<RemoteButton>()
        for (rule in rules()) {
            for (b in free) {
                if (b in out) continue
                if (b.key in rule.keys || (b.key.isEmpty() && rule.words.any { matchesWord(KeyText.label(b), it) })) out += b
            }
        }
        if (category != DeviceCategory.TV && category != DeviceCategory.MEDIA_BOX) {
            // Generic types use free space before More (design QA M3): after the priority keys, the
            // other leftovers in code-set order (the caller takes up to three rows).
            out += free.filter { it !in out && Keys.group(it.key) !in notForGrid && !Keys.isApp(it.key) && it.key != Keys.APPS }
        }
        return out
    }

    // ------------------------------------------------------------------ More sheet (6.5)

    /** Canonical keys alphabetically by label, then custom keys in code-set order. */
    private val otherOrder = compareBy<RemoteButton>({ if (it.key.isEmpty()) 1 else 0 }, {
        if (it.key.isEmpty()) all.indexOf(it).toString().padStart(5, '0') else KeyText.label(it).lowercase()
    })

    private fun morePlan(rest: List<RemoteButton>): MorePlan {
        val left = rest.toMutableList()
        fun pick(key: String): RemoteButton? = left.firstOrNull { it.key == key }?.also { left.remove(it) }

        val playback = buildList {
            pick(Keys.PREVIOUS)?.let(::add); pick(Keys.REWIND)?.let(::add)
            val pp = pick(Keys.PLAY_PAUSE)
            val play = if (pp == null) pick(Keys.PLAY) else null
            (pp ?: play)?.let(::add)
            pick(Keys.FAST_FORWARD)?.let(::add); pick(Keys.NEXT)?.let(::add)
            pick(Keys.STOP)?.let(::add)
            if (pp != null) pick(Keys.PLAY)?.let(::add)
            pick(Keys.PAUSE)?.let(::add); pick(Keys.RECORD)?.let(::add)
        }
        val coloursPresent = listOf(Keys.RED, Keys.GREEN, Keys.YELLOW, Keys.BLUE).map { pick(it) }
        val colours = if (coloursPresent.any { it != null }) coloursPresent else emptyList()

        val inputOrder = listOf(
            Keys.INPUT_TV, Keys.INPUT_HDMI1, Keys.INPUT_HDMI2, Keys.INPUT_HDMI3, Keys.INPUT_HDMI4, Keys.INPUT_HDMI5,
            Keys.INPUT_AV, Keys.INPUT_COMPONENT, Keys.INPUT_USB,
        )
        val inputs = buildList {
            pick(Keys.INPUT)?.let(::add)
            inputOrder.forEach { k -> pick(k)?.let(::add) }
            val others = left.filter { Keys.isInput(it.key) }.sortedBy(::sortKey)
            left.removeAll(others); addAll(others)
            // Input-like custom keys ("HDMI", "DTV", "Component 1"…) after the canonical ones (H1.2).
            val custom = left.filter { it.key.isEmpty() && MoreGroups.isInputLabel(KeyText.label(it)) }.sortedBy(::sortKey)
            left.removeAll(custom); addAll(custom)
        }
        val apps = buildList {
            val list = left.filter { Keys.isApp(it.key) }
            left.removeAll(list)
            addAll(RemoteLayout.orderApps(list))
            pick(Keys.APPS)?.let(::add)
        }
        val power = buildList {
            pick(Keys.POWER)?.let(::add); pick(Keys.POWER_ON)?.let(::add); pick(Keys.POWER_OFF)?.let(::add)
        }
        // The rest in three groups, each one alphabetical run (canonical and custom merged; D4, H1.1).
        val pictureSound = left.filter(MoreGroups::isPictureSound).sortedBy(::sortKey)
        left.removeAll(pictureSound)
        val menus = left.filter(MoreGroups::isMenu).sortedBy(::sortKey)
        left.removeAll(menus)
        val other = left.sortedBy(::sortKey)

        return MorePlan(
            listOf(
                MoreGroup(MoreSection.PLAYBACK, playback),
                MoreGroup(MoreSection.COLOURS, colours),
                MoreGroup(MoreSection.INPUTS, inputs),
                MoreGroup(MoreSection.APPS, apps),
                MoreGroup(MoreSection.POWER, power),
                MoreGroup(MoreSection.PICTURE_SOUND, pictureSound),
                MoreGroup(MoreSection.MENUS, menus),
                MoreGroup(MoreSection.OTHER, other),
            ).filter { g -> g.keys.any { it != null } },
        )
    }

    private fun sortKey(b: RemoteButton): String = KeyText.label(b).lowercase()

    // ------------------------------------------------------------------ ≤ 3 keys

    private fun simple(): RemotePlan {
        val ordered = all.sortedBy { if (Keys.group(it.key) == Keys.Group.POWER) 0 else 1 }
        val zone = Zone.Simple(ordered)
        val placed = listOf(PlacedZone(zone, 0f))
        val total = zone.height + Metrics.BOTTOM_PAD
        return RemotePlan(
            metrics = m, bodyHeight = bodyHeight, zones = placed, more = MorePlan(emptyList()), pad = null,
            padInline = false, shrinkStep = 0, scroll = total > bodyHeight, contentHeight = total,
        )
    }
}

/** More-sheet grouping of keys that are not playback, colours, inputs, apps or power (D4). */
internal object MoreGroups {
    private val inputLabel = Regex(
        "^(HDMI|HDMI ?\\d|DTV|ATV|Cable|STB|DVD|Component( ?\\d)?|DVI|RGB|VGA|PC|AV( ?\\d)?|Antenna|Source|TV|" +
            "USB|AUX|Optical|Bluetooth|Coaxial|Line in)$",
        RegexOption.IGNORE_CASE,
    )

    fun isInputLabel(label: String): Boolean = inputLabel.matches(label.trim())

    private val pictureSoundKeys = setOf(
        Keys.PICTURE_MODE, Keys.SOUND_MODE, Keys.ASPECT, Keys.AUDIO, Keys.SUBTITLE, Keys.TEXT, Keys.PIP, Keys.FREEZE,
        Keys.BRIGHTNESS_UP, Keys.BRIGHTNESS_DOWN, Keys.SURROUND, Keys.NIGHT_MODE, Keys.BASS_UP, Keys.BASS_DOWN,
        Keys.TREBLE_UP, Keys.TREBLE_DOWN, Keys.ZOOM_IN, Keys.ZOOM_OUT,
    )
    private val pictureSoundWords = Regex(
        "\\b(picture|pic|sound|aspect|surround|audio|ad|subtitles?|subtitle|teletext|text|ttx|brightness|contrast|" +
            "backlight|colou?r|3d|4:3|16:9|wide|zoom|eq|equali[sz]er|bass|treble|dolby|dts|mts|sap|cc|captions?|hdr|" +
            "p\\.? ?mode|s\\.? ?mode|av mode|movie|cinema|music|voice clear|clear voice|dialog(ue)?|mono|stereo|" +
            "lang(uage)?|sharpness|tint|game mode)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val menuKeys = setOf(
        Keys.GUIDE, Keys.INFO, Keys.OPTIONS, Keys.SETTINGS, Keys.CH_LIST, Keys.FAVORITES, Keys.SEARCH, Keys.EXIT,
        Keys.MENU, Keys.HOME, Keys.BACK, Keys.VOICE,
    )
    private val menuWords = Regex(
        "\\b(guide|info|options?|settings?|setup|menu|channels?|ch list|fav(ou?rites?|s)?|search|manual|e-manual|" +
            "help|exit|home|back|return|tools|list|epg|osd|display|smart|hub|portal|q\\.? ?menu|quick|voice|" +
            "recent|my apps|source list)\\b",
        RegexOption.IGNORE_CASE,
    )

    fun isPictureSound(b: RemoteButton): Boolean =
        b.key in pictureSoundKeys || (b.key.isEmpty() && pictureSoundWords.containsMatchIn(KeyText.label(b)))

    fun isMenu(b: RemoteButton): Boolean =
        b.key in menuKeys || (b.key.isEmpty() && menuWords.containsMatchIn(KeyText.label(b)))
}

/** Precompiled whole-word patterns for the feature-grid rules (labels are matched once per plan). */
internal object WordPatterns {
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Regex>()

    fun of(word: String): Regex = cache.getOrPut(word) {
        val stem = word.endsWith("*")
        val w = Regex.escape(word.removeSuffix("*").lowercase())
        Regex(if (stem) "(^|[^\\p{L}\\p{N}])$w" else "(^|[^\\p{L}\\p{N}])$w($|[^\\p{L}\\p{N}])")
    }
}

/** Recognises "<base> up/down", "<base> +/−" labels (design QA D10). */
internal object PlusMinus {
    private val pattern = Regex("^(.+?)\\s*(up|down|\\+|−|-|plus|minus)$", RegexOption.IGNORE_CASE)

    /** (lower-cased base, isUp) or null. A base without a letter or digit ("......") is no pair. */
    fun split(label: String): Pair<String, Boolean>? {
        val m = pattern.matchEntire(label.trim()) ?: return null
        val base = m.groupValues[1].trim().lowercase()
        if (base.isEmpty() || base.length > 14 || base.none { it.isLetterOrDigit() }) return null
        val up = when (m.groupValues[2].lowercase()) { "up", "+", "plus" -> true; else -> false }
        return base to up
    }

    /**
     * The rocker's centre label: the usual short words for the usual pairs, otherwise the cleaned
     * base ("TV", "HDMI" upper-cased) cut at a word boundary to [MAX_LABEL] characters, never
     * mid-word and never with trailing spaces or punctuation (review 3, R3-L3). A single long first
     * word is kept whole (the rocker label auto-shrinks).
     */
    fun shortLabel(base: String): String = when {
        base.startsWith("temp") -> "Temp"
        base.startsWith("bright") || base.startsWith("light") || base.startsWith("dimmer") -> "Light"
        base.startsWith("timer") -> "Timer"
        base.startsWith("speed") || base.startsWith("fan") -> "Speed"
        base.startsWith("vol") -> "Vol"
        else -> {
            val words = KeyText.clean(base).trimEnd('…').trim().split(' ').filter { it.isNotEmpty() }
            var out = words.firstOrNull().orEmpty()
            for (w in words.drop(1)) {
                if (out.length + 1 + w.length > MAX_LABEL) break
                out += " $w"
            }
            out.trimEnd { !it.isLetterOrDigit() }.ifEmpty { out }
        }
    }

    private const val MAX_LABEL = 10
}
