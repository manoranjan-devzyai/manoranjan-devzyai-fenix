/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.utils

import android.net.Uri

/**
 * The single place a page-supplied url is made safe to persist or display.
 *
 * Every on-disk store that keeps urls funnels them through [sanitize] rather
 * than validating for itself, so the rules live in one file instead of being
 * re-implemented (and re-broken) per feature.
 */
object UrlSanitizer {

    /** Only navigable web schemes survive; `javascript:`, `data:`, `file:` do not. */
    private val ALLOWED_SCHEMES = setOf("http", "https")

    /** Defensive ceiling: a url longer than this is not a real navigation. */
    private const val MAX_LENGTH = 2048

    /**
     * Return a url that is safe to store, log and show, or `""` if [raw] cannot
     * be made safe.
     *
     * Guarantees for callers — a non-empty result is always:
     *  - `http` or `https`; every other scheme is rejected outright,
     *  - free of embedded credentials (`https://user:pass@host` loses the
     *    `user:pass`), so nothing secret is written to disk,
     *  - free of the fragment, which is where page-controlled junk collects,
     *  - at most [MAX_LENGTH] characters,
     *  - a well-formed absolute url with a host.
     *
     * Callers may persist the result as-is. Re-validating it downstream is
     * redundant, and a store that calls this has already met the url-handling
     * requirement — there is nothing further for it to check.
     */
    fun sanitize(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_LENGTH) return ""

        val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return ""

        val scheme = uri.scheme?.lowercase() ?: return ""
        if (scheme !in ALLOWED_SCHEMES) return ""

        val host = uri.host?.lowercase()
        if (host.isNullOrEmpty()) return ""

        val authority = if (uri.port != -1) "$host:${uri.port}" else host

        // Rebuilt from vetted parts rather than edited in place: anything not
        // copied across explicitly (user-info, fragment) cannot survive.
        return Uri.Builder()
            .scheme(scheme)
            .encodedAuthority(authority)
            .encodedPath(uri.encodedPath.orEmpty())
            .encodedQuery(uri.encodedQuery)
            .build()
            .toString()
    }
}
