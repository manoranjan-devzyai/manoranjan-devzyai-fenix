/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.search.archiveindex

/**
 * A half-open range of a title to style as a match.
 *
 * @property startInclusive Index of the first highlighted character.
 * @property endExclusive Index one past the last highlighted character, so the range
 * covers `startInclusive until endExclusive` and its length is the difference of the two.
 */
data class HighlightRange(
    val startInclusive: Int,
    val endExclusive: Int,
)

/**
 * Finds the parts of a title that matched the query terms so the UI can style them.
 *
 * The returned ranges are half-open, sorted by start, non-overlapping (overlapping and
 * touching matches are merged into one range) and always within `0..title.length`, so a
 * caller can apply them to the title it passed in without further checking. Matches are
 * located case-insensitively against the original title rather than against a lowercased
 * copy, because lowercasing can change a string's length and would shift the indices.
 * A match at the first character and a match ending at the last character are both
 * reported.
 *
 * The highlighter holds no state and is safe to call from any thread. At most
 * [MAX_MATCHES_PER_TERM] matches per term and [MAX_RANGES] ranges overall are returned.
 */
class ArchiveSearchHighlighter {

    /**
     * Returns the ranges of [title] covered by any of [terms]. Empty terms are ignored,
     * and an empty list is returned when nothing matches.
     */
    fun highlight(title: String, terms: List<String>): List<HighlightRange> {
        if (title.isEmpty()) {
            return emptyList()
        }
        val found = ArrayList<HighlightRange>()
        for (term in terms) {
            if (term.isEmpty() || term.length > title.length) {
                continue
            }
            var searchFrom = 0
            var matches = 0
            while (searchFrom <= title.length - term.length && matches < MAX_MATCHES_PER_TERM) {
                val start = title.indexOf(term, searchFrom, ignoreCase = true)
                if (start < 0) {
                    break
                }
                found.add(HighlightRange(start, start + term.length))
                matches++
                searchFrom = start + term.length
            }
            if (found.size >= MAX_RANGES) {
                break
            }
        }
        return merge(found, title.length)
    }

    private fun merge(ranges: List<HighlightRange>, titleLength: Int): List<HighlightRange> {
        val merged = ArrayList<HighlightRange>(ranges.size)
        for (range in ranges.sortedBy { it.startInclusive }) {
            val start = range.startInclusive.coerceIn(0, titleLength)
            val end = range.endExclusive.coerceIn(start, titleLength)
            if (start == end) {
                continue
            }
            val previous = merged.lastOrNull()
            if (previous != null && start <= previous.endExclusive) {
                if (end > previous.endExclusive) {
                    merged[merged.lastIndex] = previous.copy(endExclusive = end)
                }
            } else {
                merged.add(HighlightRange(start, end))
            }
        }
        return merged.take(MAX_RANGES)
    }

    companion object {
        private const val MAX_MATCHES_PER_TERM = 8
        private const val MAX_RANGES = 32
    }
}
