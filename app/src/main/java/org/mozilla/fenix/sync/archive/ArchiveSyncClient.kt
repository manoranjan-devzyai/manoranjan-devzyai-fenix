/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.sync.archive

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Why an archive sync request did not complete. */
sealed class ArchiveSyncFailure {
    /** There is no signed-in account, so the request was never sent. */
    object MissingCredentials : ArchiveSyncFailure()

    /** The endpoint rejected the token and the caller has to refresh it. */
    data class Unauthorized(val statusCode: Int) : ArchiveSyncFailure()

    /** The endpoint asked the client to back off before retrying. */
    data class RateLimited(val statusCode: Int) : ArchiveSyncFailure()

    /** The endpoint answered with a status the client does not handle. */
    data class Unexpected(val statusCode: Int) : ArchiveSyncFailure()

    /** The request never reached the endpoint. */
    data class Transport(val kind: String) : ArchiveSyncFailure()

    /** The response body was not the collection format the client expects. */
    data class Malformed(val kind: String) : ArchiveSyncFailure()
}

/** The outcome of a single archive sync request. */
sealed class ArchiveSyncResult<out T> {
    /** The endpoint answered with a success status and a body the client understood. */
    data class Success<T>(val value: T) : ArchiveSyncResult<T>()

    /** The request failed for [reason] and left no observable change on the server. */
    data class Failure(val reason: ArchiveSyncFailure) : ArchiveSyncResult<Nothing>()
}

/**
 * Transfers archive records between the device and the archive sync endpoint.
 *
 * Each call does its network work on [Dispatchers.IO], bounds itself with connect
 * and read timeouts, and releases the connection before returning.
 *
 * @property endpoint Base https url of the archive collection, without a trailing slash.
 * @property credentials Source of the bearer token sent with each request.
 */
class ArchiveSyncClient(
    private val endpoint: String,
    private val credentials: ArchiveSyncCredentials,
) {

    /**
     * Uploads [payloads] to the archive collection and returns how many records
     * were accepted. An empty batch succeeds without touching the network.
     */
    suspend fun upload(payloads: List<ArchiveSyncPayload>): ArchiveSyncResult<Int> =
        withContext(Dispatchers.IO) {
            if (payloads.isEmpty()) {
                return@withContext ArchiveSyncResult.Success(0)
            }
            val authorization = credentials.authorizationHeader()
                ?: return@withContext ArchiveSyncResult.Failure(ArchiveSyncFailure.MissingCredentials)
            val body = encode(payloads).toString().toByteArray(Charsets.UTF_8)
            val connection = open(PATH_RECORDS, METHOD_POST, authorization)
            try {
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(body.size)
                connection.outputStream.use { stream -> stream.write(body) }
                val status = connection.responseCode
                if (!isSuccessful(status)) {
                    discardErrorBody(connection)
                    return@withContext ArchiveSyncResult.Failure(failureFor(status))
                }
                connection.inputStream.use { stream -> stream.readBytes() }
                ArchiveSyncResult.Success(payloads.size)
            } catch (e: IOException) {
                ArchiveSyncResult.Failure(ArchiveSyncFailure.Transport(e.javaClass.simpleName))
            } finally {
                connection.disconnect()
            }
        }

    /**
     * Downloads every record in the archive collection modified at or after
     * [since], in the order the endpoint returned them.
     */
    suspend fun download(since: Long): ArchiveSyncResult<List<ArchiveSyncPayload>> =
        withContext(Dispatchers.IO) {
            val authorization = credentials.authorizationHeader()
                ?: return@withContext ArchiveSyncResult.Failure(ArchiveSyncFailure.MissingCredentials)
            val connection = open("$PATH_RECORDS?$PARAM_SINCE=$since", METHOD_GET, authorization)
            try {
                val status = connection.responseCode
                if (!isSuccessful(status)) {
                    discardErrorBody(connection)
                    return@withContext ArchiveSyncResult.Failure(failureFor(status))
                }
                val body = connection.inputStream.use { stream ->
                    stream.bufferedReader(Charsets.UTF_8).readText()
                }
                ArchiveSyncResult.Success(decode(body))
            } catch (e: IOException) {
                ArchiveSyncResult.Failure(ArchiveSyncFailure.Transport(e.javaClass.simpleName))
            } catch (e: JSONException) {
                ArchiveSyncResult.Failure(ArchiveSyncFailure.Malformed(e.javaClass.simpleName))
            } finally {
                connection.disconnect()
            }
        }

    private fun open(path: String, method: String, authorization: String): HttpURLConnection {
        val connection = URL(endpoint + path).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        connection.useCaches = false
        connection.setRequestProperty(ArchiveSyncCredentials.HEADER_AUTHORIZATION, authorization)
        connection.setRequestProperty(HEADER_CONTENT_TYPE, CONTENT_TYPE_JSON)
        connection.setRequestProperty(HEADER_ACCEPT, CONTENT_TYPE_JSON)
        return connection
    }

    private fun encode(payloads: List<ArchiveSyncPayload>): JSONObject {
        val records = JSONArray()
        for (payload in payloads) {
            records.put(payload.toJson())
        }
        return JSONObject().put(KEY_RECORDS, records)
    }

    private fun decode(body: String): List<ArchiveSyncPayload> {
        val records = JSONObject(body).optJSONArray(KEY_RECORDS) ?: return emptyList()
        val payloads = ArrayList<ArchiveSyncPayload>(records.length())
        for (index in 0 until records.length()) {
            payloads.add(ArchiveSyncPayload.fromJson(records.getJSONObject(index)))
        }
        return payloads
    }

    private fun isSuccessful(status: Int): Boolean =
        status in HTTP_STATUS_FIRST_SUCCESS..HTTP_STATUS_LAST_SUCCESS

    private fun failureFor(status: Int): ArchiveSyncFailure = when (status) {
        HttpURLConnection.HTTP_UNAUTHORIZED, HttpURLConnection.HTTP_FORBIDDEN ->
            ArchiveSyncFailure.Unauthorized(status)
        HTTP_STATUS_TOO_MANY_REQUESTS -> ArchiveSyncFailure.RateLimited(status)
        else -> ArchiveSyncFailure.Unexpected(status)
    }

    private fun discardErrorBody(connection: HttpURLConnection) {
        connection.errorStream?.use { stream -> stream.readBytes() }
    }

    companion object {
        private const val PATH_RECORDS = "/records"
        private const val PARAM_SINCE = "since"
        private const val METHOD_GET = "GET"
        private const val METHOD_POST = "POST"
        private const val HEADER_ACCEPT = "Accept"
        private const val HEADER_CONTENT_TYPE = "Content-Type"
        private const val CONTENT_TYPE_JSON = "application/json"
        private const val KEY_RECORDS = "records"
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 30_000
        private const val HTTP_STATUS_FIRST_SUCCESS = 200
        private const val HTTP_STATUS_LAST_SUCCESS = 299
        private const val HTTP_STATUS_TOO_MANY_REQUESTS = 429
    }
}
