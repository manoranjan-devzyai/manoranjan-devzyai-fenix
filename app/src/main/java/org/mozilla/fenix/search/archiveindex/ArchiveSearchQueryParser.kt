/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.search.archiveindex

import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.regex.Pattern

/**
 * A query split into free text terms and the filters that narrow it.
 *
 * @property terms Normalized search terms, already tokenized for [ArchiveSearchIndex].
 * @property site Host fragment an entry's url must contain, lowercased, or null.
 * @property archivedBeforeMs Exclusive upper bound on `archivedAt` in epoch millis, or null.
 * @property archivedAfterMs Inclusive lower bound on `archivedAt` in epoch millis, or null.
 */
data class ParsedArchiveQuery(
    val terms: List<String>,
    val site: String?,
    val archivedBeforeMs: Long?,
    val archivedAfterMs: Long?,
)

/**
 * Parses queries such as `kotlin site:example.org after:2024-01-01` into terms plus the
 * optional `site:`, `before:` and `after:` filters.
 *
 * Parsing is total: the input comes straight from the search bar, so a fragment that
 * does not parse is dropped and no exception ever leaves [parse]. Dates use the fixed
 * [DATE_PATTERN] format with [Locale.ROOT] and non-lenient parsing, and are resolved
 * against the device time zone, which is the one the user sees in the archive list. Both
 * bounds are the midnight that opens the named day: `before:2024-01-01` keeps what was
 * archived up to that midnight and `after:2024-01-01` keeps that whole day onwards. When
 * a filter appears more than once, the last value that parses wins.
 */
class ArchiveSearchQueryParser(
    private val tokenizer: ArchiveSearchTokenizer = ArchiveSearchTokenizer(),
) {

    /** Splits [query] into terms and filters. Never throws for any input. */
    fun parse(query: String): ParsedArchiveQuery {
        val dateFormat = newDateFormat()
        val terms = ArrayList<String>()
        var site: String? = null
        var before: Long? = null
        var after: Long? = null

        for (fragment in WHITESPACE.split(query.take(MAX_QUERY_LENGTH))) {
            if (fragment.isEmpty()) {
                continue
            }
            when {
                fragment.startsWith(SITE_PREFIX, ignoreCase = true) -> {
                    val host = fragment.substring(SITE_PREFIX.length).lowercase(Locale.ROOT)
                    if (host.isNotEmpty()) {
                        site = host
                    }
                }
                fragment.startsWith(BEFORE_PREFIX, ignoreCase = true) ->
                    before = parseDate(dateFormat, fragment.substring(BEFORE_PREFIX.length)) ?: before
                fragment.startsWith(AFTER_PREFIX, ignoreCase = true) ->
                    after = parseDate(dateFormat, fragment.substring(AFTER_PREFIX.length)) ?: after
                else -> terms.addAll(tokenizer.tokenizeQuery(fragment))
            }
            if (terms.size >= MAX_TERMS) {
                break
            }
        }

        return ParsedArchiveQuery(
            terms = terms.take(MAX_TERMS),
            site = site,
            archivedBeforeMs = before,
            archivedAfterMs = after,
        )
    }

    /**
     * Returns the epoch millis at the start of the day named by [value], or null when it
     * is not exactly one date in [DATE_PATTERN] form.
     */
    private fun parseDate(dateFormat: SimpleDateFormat, value: String): Long? {
        if (value.length != DATE_PATTERN.length) {
            return null
        }
        return try {
            dateFormat.parse(value)?.time
        } catch (e: ParseException) {
            // A filter the user has not finished typing narrows nothing instead of
            // failing the whole query.
            null
        }
    }

    /**
     * A fresh formatter per parse: [SimpleDateFormat] keeps mutable state, so a shared
     * instance could not be used from the coroutines that run searches.
     */
    private fun newDateFormat(): SimpleDateFormat =
        SimpleDateFormat(DATE_PATTERN, Locale.ROOT).apply {
            isLenient = false
            timeZone = TimeZone.getDefault()
        }

    companion object {
        private val WHITESPACE: Pattern = Pattern.compile("\\s+")

        private const val SITE_PREFIX = "site:"
        private const val BEFORE_PREFIX = "before:"
        private const val AFTER_PREFIX = "after:"

        private const val DATE_PATTERN = "yyyy-MM-dd"

        private const val MAX_QUERY_LENGTH = 512
        private const val MAX_TERMS = 16
    }
}
