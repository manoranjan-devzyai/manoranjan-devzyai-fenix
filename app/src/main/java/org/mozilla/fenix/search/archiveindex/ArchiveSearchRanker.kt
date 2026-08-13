/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.search.archiveindex

import java.util.concurrent.TimeUnit
import kotlin.math.ln
import org.mozilla.fenix.tabarchive.TabArchiveEntry

/**
 * An archived tab and the number of distinct query terms that were found in it.
 *
 * @property entry The matched archived tab.
 * @property matchedTermCount How many of the query terms matched the entry.
 */
data class ArchiveMatch(
    val entry: TabArchiveEntry,
    val matchedTermCount: Int,
)

/**
 * An archived tab together with its relevance score in the range 0..1.
 *
 * @property entry The matched archived tab.
 * @property score Relevance of [entry] for the query it was scored against.
 */
data class ScoredArchiveEntry(
    val entry: TabArchiveEntry,
    val score: Double,
)

/**
 * Combines term frequency, recency and visit count into a single relevance score.
 *
 * The three components are each normalized to 0..1 and mixed with weights that sum to
 * exactly 1.0 ([TERM_FREQUENCY_WEIGHT] + [RECENCY_WEIGHT] + [VISIT_COUNT_WEIGHT]), so
 * the result is already in 0..1 before the final clamp.
 *
 * Recency is oriented so that a **more recently accessed entry scores higher**: the
 * component is 1.0 for an entry accessed right now and falls linearly to 0.0 for one
 * last accessed [RECENCY_HORIZON_MS] or longer ago. Every timestamp handled here is in
 * epoch milliseconds.
 *
 * The ranker is stateless and safe to call from any thread.
 */
class ArchiveSearchRanker {

    /**
     * Scores one match.
     *
     * @param match The entry and how many query terms it matched.
     * @param queryTermCount Number of terms in the query. Values below one are treated
     * as one, so the term frequency ratio can never divide by zero.
     * @param now Current time in epoch millis. A timestamp in the future, which device
     * clock changes can produce, is treated as an age of zero rather than a negative one.
     */
    fun score(match: ArchiveMatch, queryTermCount: Int, now: Long): Double {
        val terms = queryTermCount.coerceAtLeast(1)
        val matched = match.matchedTermCount.coerceIn(0, terms)
        val frequency = matched.toDouble() / terms.toDouble()

        val ageMs = (now - match.entry.lastAccess).coerceAtLeast(0L)
        val recency = 1.0 - (ageMs.toDouble() / RECENCY_HORIZON_MS.toDouble()).coerceAtMost(1.0)

        val visits = match.entry.visitCount.coerceAtLeast(0)
        val popularity = (ln(1.0 + visits.toDouble()) / VISIT_SATURATION_LOG).coerceAtMost(1.0)

        val score = TERM_FREQUENCY_WEIGHT * frequency +
            RECENCY_WEIGHT * recency +
            VISIT_COUNT_WEIGHT * popularity
        return score.coerceIn(0.0, 1.0)
    }

    /**
     * Scores every match and returns them from most to least relevant. Entries with the
     * same score are ordered by most recent access first, so the result is stable.
     */
    fun rank(matches: List<ArchiveMatch>, queryTermCount: Int, now: Long): List<ScoredArchiveEntry> =
        matches
            .map { ScoredArchiveEntry(it.entry, score(it, queryTermCount, now)) }
            .sortedWith(
                compareByDescending<ScoredArchiveEntry> { it.score }
                    .thenByDescending { it.entry.lastAccess },
            )

    companion object {
        private const val TERM_FREQUENCY_WEIGHT = 0.5
        private const val RECENCY_WEIGHT = 0.3
        private const val VISIT_COUNT_WEIGHT = 0.2

        /** Age at which the recency component reaches zero, expressed in days. */
        private const val RECENCY_HORIZON_DAYS = 30L

        /** The same horizon in epoch milliseconds, the unit of every timestamp here. */
        private val RECENCY_HORIZON_MS: Long = TimeUnit.DAYS.toMillis(RECENCY_HORIZON_DAYS)

        /** Visit count at which the popularity component saturates at 1.0. */
        private const val VISIT_SATURATION_COUNT = 20.0

        /** Denominator of the popularity component; always positive because the count is. */
        private val VISIT_SATURATION_LOG: Double = ln(1.0 + VISIT_SATURATION_COUNT)
    }
}
