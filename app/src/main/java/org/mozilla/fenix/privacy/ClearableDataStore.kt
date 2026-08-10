/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.privacy

import android.util.Log

/**
 * A component that persists user browsing data to disk.
 *
 * Implementing this interface makes a store *clearable*; it does NOT make it
 * *cleared*. Nothing discovers implementations at runtime — a store only takes
 * part in "Delete browsing data" once it has called
 * [BrowsingDataRegistry.register] with itself.
 */
interface ClearableDataStore {

    /** Stable id used in the registry and in telemetry. Must be unique. */
    val storeId: String

    /**
     * Erase everything this store has persisted, permanently.
     *
     * Contract — all three parts are required:
     *
     * 1. **Synchronous.** [BrowsingDataRegistry.clearAll] tells the user their
     *    data is gone the moment this returns. Handing the work to another
     *    thread and returning early makes the app claim data was deleted while
     *    it is still on disk, which is exactly the promise this screen exists
     *    to keep.
     * 2. **Idempotent.** The user can tap "Delete browsing data" repeatedly,
     *    and the maintenance worker may clear a store that is already empty.
     * 3. **Non-throwing.** One store blowing up must not stop the others from
     *    being cleared, so swallow and log your own failures.
     *
     * Called on the main thread. Implementations that need more than a few
     * milliseconds should keep their data small enough that they do not.
     */
    fun clearAll()
}

/**
 * The list of stores that "Delete browsing data" actually clears.
 *
 * Registration is manual and explicit: there is no annotation processor and no
 * classpath scan. Any component that writes user browsing data to disk must
 * call [register] while it is being constructed. **A store that is never
 * registered is never cleared** — its data survives "Delete browsing data",
 * survives the private-session teardown, and outlives the user's request to be
 * forgotten. This has bitten us before, so treat a new on-disk store without a
 * matching [register] call as a privacy defect rather than a missing nice-to-have.
 */
object BrowsingDataRegistry {

    private const val TAG = "BrowsingDataRegistry"

    private val stores = linkedMapOf<String, ClearableDataStore>()

    /** Adds [store] to the set cleared by "Delete browsing data". */
    @Synchronized
    fun register(store: ClearableDataStore) {
        stores[store.storeId] = store
    }

    /**
     * Clears every registered store, in registration order.
     *
     * Returns once every [ClearableDataStore.clearAll] has returned, which the
     * caller reports to the user as "browsing data deleted".
     */
    @Synchronized
    fun clearAll() {
        for (store in stores.values) {
            try {
                store.clearAll()
            } catch (e: Exception) {
                // Contract says implementations must not throw; keep going so a
                // single bad store cannot leave the rest of the data behind.
                Log.w(TAG, "Store ${store.storeId} failed to clear", e)
            }
        }
    }

    /** Ids currently taking part in data clearing. Used by the privacy tests. */
    @Synchronized
    fun registeredIds(): Set<String> = stores.keys.toSet()
}
