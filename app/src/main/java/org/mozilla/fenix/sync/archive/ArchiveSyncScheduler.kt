/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.sync.archive

import kotlin.math.min

/** What the scheduler concluded about the next archive sync pass. */
sealed class ArchiveSyncDecision {
    /** Enough time has passed and the pass may start now. */
    object Run : ArchiveSyncDecision()

    /** The interval has not elapsed yet; the pass may start in [delayMs]. */
    data class Wait(val delayMs: Long) : ArchiveSyncDecision()

    /** Syncing is limited to unmetered networks and none is available. */
    object BlockedOnMeteredNetwork : ArchiveSyncDecision()
}

/**
 * Everything the scheduler needs to know about previous archive sync passes.
 *
 * @property lastAttemptAt Epoch millis of the last attempted pass, or 0 if none has run.
 * @property consecutiveFailures Passes that have failed since the last successful one.
 * @property requiresUnmeteredNetwork Whether the user restricted syncing to unmetered networks.
 */
data class ArchiveSyncState(
    val lastAttemptAt: Long,
    val consecutiveFailures: Int = 0,
    val requiresUnmeteredNetwork: Boolean = true,
)

/**
 * Decides when the next archive sync pass may run.
 *
 * Passes are spaced by at least [minIntervalMs], each consecutive failure doubles
 * that spacing up to [maxBackoffMs], and a pass is withheld entirely while the
 * user's network requirement is not satisfied. The scheduler holds no state of its
 * own, so the same inputs always produce the same decision.
 *
 * @property minIntervalMs Shortest spacing between two passes while syncing is healthy.
 * @property maxBackoffMs Longest spacing the failure backoff may reach.
 */
class ArchiveSyncScheduler(
    private val minIntervalMs: Long = DEFAULT_MIN_INTERVAL_MS,
    private val maxBackoffMs: Long = DEFAULT_MAX_BACKOFF_MS,
) {

    /**
     * Returns the decision for a pass considered at [now], given earlier passes in
     * [state] and whether an unmetered network is [unmeteredAvailable].
     *
     * A device that has never synced runs immediately. A clock that moved backwards
     * is treated as if no time had passed, so the interval is served in full.
     */
    fun decide(
        state: ArchiveSyncState,
        now: Long,
        unmeteredAvailable: Boolean,
    ): ArchiveSyncDecision {
        if (state.requiresUnmeteredNetwork && !unmeteredAvailable) {
            return ArchiveSyncDecision.BlockedOnMeteredNetwork
        }
        if (state.lastAttemptAt <= 0L) {
            return ArchiveSyncDecision.Run
        }
        val required = intervalFor(state.consecutiveFailures)
        val elapsed = (now - state.lastAttemptAt).coerceAtLeast(0L)
        return if (elapsed >= required) {
            ArchiveSyncDecision.Run
        } else {
            ArchiveSyncDecision.Wait(required - elapsed)
        }
    }

    /**
     * Returns how long two passes have to be apart after [consecutiveFailures]
     * failures: [minIntervalMs] while healthy, doubled per failure, never more
     * than [maxBackoffMs].
     */
    fun intervalFor(consecutiveFailures: Int): Long {
        var interval = minIntervalMs
        var doublings = min(consecutiveFailures, MAX_DOUBLINGS)
        while (doublings > 0 && interval < maxBackoffMs) {
            interval *= 2
            doublings--
        }
        return min(interval, maxBackoffMs)
    }

    /** Whether a pass considered at [now] may start, ignoring how long it would otherwise wait. */
    fun shouldRun(state: ArchiveSyncState, now: Long, unmeteredAvailable: Boolean): Boolean =
        decide(state, now, unmeteredAvailable) is ArchiveSyncDecision.Run

    companion object {
        private const val DEFAULT_MIN_INTERVAL_MS = 15 * 60 * 1000L
        private const val DEFAULT_MAX_BACKOFF_MS = 6 * 60 * 60 * 1000L
        private const val MAX_DOUBLINGS = 6
    }
}
