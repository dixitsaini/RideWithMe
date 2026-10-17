package com.riderapp.app.feature.destination.data

import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

/**
 * [RoutesTransport] over [HttpURLConnection] — no extra HTTP dependency, and
 * the call is a single blocking POST that the provider runs off the main
 * thread.
 *
 * Failure discipline (brick 8 §6):
 * - Timeouts and connectivity failures become [RoutesTransportException] with
 *   a static message; the URL, headers and body never reach the exception.
 * - The body is read only for 2xx (success) and error statuses the provider
 *   classifies; a redirect is refused rather than followed to another host.
 */
internal class HttpUrlConnectionRoutesTransport(
    private val connectTimeoutMillis: Int = DEFAULT_CONNECT_TIMEOUT_MILLIS,
    private val readTimeoutMillis: Int = DEFAULT_READ_TIMEOUT_MILLIS,
) : RoutesTransport {
    override fun post(request: RoutesHttpRequest): RoutesHttpResponse {
        val connection =
            URL(request.url).openConnection() as? HttpURLConnection
                ?: throw RoutesTransportException(RoutesTransportException.Kind.Network)
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = connectTimeoutMillis
            connection.readTimeout = readTimeoutMillis
            connection.doOutput = true
            connection.instanceFollowRedirects = false
            connection.setRequestProperty(CONTENT_TYPE_HEADER, JSON_CONTENT_TYPE)
            request.headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            writeBody(connection, request.body)
            val status = connection.responseCode
            val body = readBody(connection, status)
            return RoutesHttpResponse(statusCode = status, body = body)
        } catch (e: SocketTimeoutException) {
            throw RoutesTransportException(RoutesTransportException.Kind.Timeout, e)
        } catch (e: IOException) {
            throw RoutesTransportException(RoutesTransportException.Kind.Network, e)
        } finally {
            connection.disconnect()
        }
    }

    private fun writeBody(
        connection: HttpURLConnection,
        body: String,
    ) {
        connection.outputStream.use { stream: OutputStream ->
            stream.write(body.encodeToByteArray())
            stream.flush()
        }
    }

    private fun readBody(
        connection: HttpURLConnection,
        status: Int,
    ): String {
        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
        return stream?.bufferedReader()?.use { it.readText() }.orEmpty()
    }

    companion object {
        private const val CONTENT_TYPE_HEADER = "Content-Type"
        private const val JSON_CONTENT_TYPE = "application/json"
        const val DEFAULT_CONNECT_TIMEOUT_MILLIS = 10_000
        const val DEFAULT_READ_TIMEOUT_MILLIS = 15_000
    }
}
