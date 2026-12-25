package app.infra.remote.data

import app.infra.core.DeviceCategory
import app.infra.core.IrLibrary

/**
 * Brings saved air conditioners up to date with the bundled library after an app update.
 *
 * A saved remote keeps a snapshot of its code set so that it opens without the library. That also freezes it: when a
 * later library gives the same code set something more (LG's swing frames, which travel outside the state frame and
 * were added to the tables already shipped), a remote saved before would never get it short of being added again.
 *
 * Renewing is safe for air conditioners because an AC ref ends in a hash of everything the code set transmits for its
 * states (alphabet, frames, options; `tools/pipeline/ac/acpipe/merge.py`): the library still having a ref means its
 * states are the ones the user paired and saved, and only what lies outside that hash can differ. A ref the library no
 * longer has (its content was corrected, so it is another code set now) is left alone, and so is every other
 * category, whose refs make no such promise.
 */
object SnapshotRefresh {

    class Renewal(val id: String, val codesetRef: String, val snapshot: ByteArray)

    /**
     * The saved remotes whose stored snapshot differs from the library's current one for the same ref. [stored] gives
     * a remote's snapshot bytes by id (null = unreadable: renewed too, which repairs it). Blocks (reads files and the
     * library): call it off the main thread, and apply the result with [RemoteStore.renewSnapshot] on the main thread.
     */
    fun plan(remotes: List<SavedRemote>, stored: (String) -> ByteArray?, library: IrLibrary): List<Renewal> {
        val out = ArrayList<Renewal>()
        for (r in remotes) {
            if (r.category != DeviceCategory.AC) continue
            val fresh = try {
                library.snapshot(r.category, r.codesetRef)
            } catch (_: Exception) {
                continue // not in this library (any more): the saved snapshot stays as it is
            }
            val old = stored(r.id)
            if (old == null || !old.contentEquals(fresh)) out += Renewal(r.id, r.codesetRef, fresh)
        }
        return out
    }

    /** True when [remotes] has anything [plan] would look at (so the library need not be opened otherwise). */
    fun applies(remotes: List<SavedRemote>): Boolean = remotes.any { it.category == DeviceCategory.AC }
}
