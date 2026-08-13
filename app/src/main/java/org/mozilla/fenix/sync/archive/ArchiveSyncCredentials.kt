/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.sync.archive

/**
 * Supplies the bearer token of the signed-in account on demand.
 *
 * Implementations are expected to read the token from the account manager each
 * time they are asked so that a rotated or revoked token is picked up on the
 * next sync pass.
 */
fun interface ArchiveSyncTokenProvider {

    /** Returns the current token, or null while there is no signed-in account. */
    fun token(): String?
}

/**
 * Holds the authorization material used to talk to the archive sync endpoint.
 *
 * The token is never stored by this class: every accessor asks [tokenProvider]
 * for the live value, which keeps the secret owned by the account layer and out
 * of any snapshot of this object. The token is also excluded from [toString] so
 * that logging a credentials instance, or an object that embeds one, cannot
 * leak it.
 */
class ArchiveSyncCredentials(
    private val tokenProvider: ArchiveSyncTokenProvider,
) {

    /**
     * Whether a usable token is available right now.
     *
     * Callers use this to skip a sync pass instead of issuing a request that is
     * certain to be rejected.
     */
    fun hasToken(): Boolean = currentToken() != null

    /**
     * Returns the value for the `Authorization` request header, or null when
     * there is no signed-in account and the pass must be skipped.
     */
    fun authorizationHeader(): String? {
        val token = currentToken() ?: return null
        return HEADER_PREFIX + token
    }

    /**
     * Returns a fixed placeholder. The token is deliberately absent so that
     * credentials remain safe to include in diagnostics and crash reports.
     */
    override fun toString(): String = REDACTED_DESCRIPTION

    private fun currentToken(): String? = tokenProvider.token()
        ?.trim()
        ?.takeIf { it.isNotEmpty() }

    companion object {
        /** Credentials for the signed-out state, which never authorize a request. */
        fun signedOut(): ArchiveSyncCredentials = ArchiveSyncCredentials { null }

        /** Name of the header carrying the value returned by [authorizationHeader]. */
        const val HEADER_AUTHORIZATION = "Authorization"

        private const val HEADER_PREFIX = "Bearer "
        private const val REDACTED_DESCRIPTION = "ArchiveSyncCredentials(token=<redacted>)"
    }
}
