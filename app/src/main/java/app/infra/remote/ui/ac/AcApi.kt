package app.infra.remote.ui.ac

import app.infra.core.AcState
import app.infra.remote.data.RemoteStore

/**
 * Public helpers of the AC screens for other features (the add flow).
 */

/**
 * Writes [state] as the saved AC state of remote [remoteId] (`SavedRemote.ui["ac"]`, the same
 * encoding [AcRemoteBody] restores from). Use it right after saving a new AC remote to open it in
 * the state the unit was left in after pairing (including `power`) instead of the defaults
 * ("Off, 24°"). A state the remote has opens exactly as given; any other is snapped to the closest state the
 * remote has. Main thread (the store is memory-first). Nothing is transmitted.
 *
 * Do not call it for a remote whose AC screen is currently open (the screen saves its own state).
 */
fun saveAcState(store: RemoteStore, remoteId: String, state: AcState) {
    AcCodec.encode(state, shown = state.copy(power = true))?.let { store.setUi(remoteId, AcSession.UI_KEY, it) }
}
