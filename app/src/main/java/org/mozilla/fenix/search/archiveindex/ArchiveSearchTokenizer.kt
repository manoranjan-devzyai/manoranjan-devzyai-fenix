/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.search.archiveindex

import java.util.Locale
import java.util.regex.Pattern

/**
 * Splits titles, urls and user queries into the normalized tokens held by
 * [ArchiveSearchIndex].
 *
 * Documents and queries go through exactly the same normalization, otherwise a query
 * term could never match the token stored for it: the input is lowercased with
 * [Locale.ROOT] so the result does not depend on the device locale, then split on runs
 * of characters that are neither Unicode letters nor Unicode digits.
 *
 * The tokenizer holds no state and is safe to call from any thread. [SEPARATOR] is a
 * flat character class with a single quantifier and no alternation or nested
 * repetition, and it is compiled once into the companion object rather than per call.
 * Input from the user is truncated to [MAX_INPUT_LENGTH] characters before it reaches
 * the matcher and at most [MAX_TOKENS] tokens are returned, so the work done for one
 * call is bounded whatever the user types.
 */
class ArchiveSearchTokenizer {

    /** Tokenizes free text such as a tab title. */
    fun tokenize(text: String): List<String> = normalize(text)

    /**
     * Tokenizes a url. The scheme is dropped because it is shared by nearly every entry
     * and would match every query for it; the rest of the url splits on `/`, `.`, `-`
     * and the other separators like any other text.
     */
    fun tokenizeUrl(url: String): List<String> = normalize(url.substringAfter(SCHEME_SEPARATOR))

    /** Tokenizes a query typed by the user, applying the same rules as [tokenize]. */
    fun tokenizeQuery(query: String): List<String> = normalize(query)

    private fun normalize(input: String): List<String> {
        if (input.isEmpty()) {
            return emptyList()
        }
        val lowercased = input.take(MAX_INPUT_LENGTH).lowercase(Locale.ROOT)
        val tokens = ArrayList<String>()
        for (candidate in SEPARATOR.split(lowercased)) {
            if (candidate.length < MIN_TOKEN_LENGTH) {
                continue
            }
            tokens.add(candidate.take(MAX_TOKEN_LENGTH))
            if (tokens.size == MAX_TOKENS) {
                break
            }
        }
        return tokens
    }

    companion object {
        /** Runs of anything that is not a Unicode letter or digit separate two tokens. */
        private val SEPARATOR: Pattern = Pattern.compile("[^\\p{L}\\p{N}]+")

        private const val SCHEME_SEPARATOR = "://"

        /** Characters of input considered per call; the remainder is ignored. */
        private const val MAX_INPUT_LENGTH = 512

        /**
         * Single character tokens are kept so that queries written in scripts without
         * word separators, and short acronyms, still match.
         */
        private const val MIN_TOKEN_LENGTH = 1

        /** Longer tokens are truncated, identically for documents and for queries. */
        private const val MAX_TOKEN_LENGTH = 24

        private const val MAX_TOKENS = 64
    }
}
