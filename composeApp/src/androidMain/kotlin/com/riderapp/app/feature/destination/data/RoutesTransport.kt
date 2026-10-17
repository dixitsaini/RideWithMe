package com.riderapp.app.feature.destination.data

/**
 * Seam over the Routes API HTTP call (brick 8).
 *
 * A real HTTP client cannot run in a JVM unit test, so request construction,
 * header assembly, response classification and JSON parsing live behind this
 * interface and are tested with a fake transport. Nothing on this seam may log
 * the request body, response body, key, package or certificate (D-019: the
 * body carries the trip's origin/destination).
 */
interface RoutesTransport {
    /**
     * Performs the request. Implementations must throw
     * [RoutesTransportException] for connectivity/timeout failures and never
     * return an HTTP error status as if it were success.
     */
    fun post(request: RoutesHttpRequest): RoutesHttpResponse
}

/** Outbound request as the seam reports it. */
data class RoutesHttpRequest(
    val url: String,
    /** Provider headers: auth, field mask, and (when verified) Android restriction headers. */
    val headers: Map<String, String>,
    val body: String,
)

data class RoutesHttpResponse(
    val statusCode: Int,
    val body: String,
)

/**
 * Connectivity failure classified before any body is read. The message is
 * always static: an exception must never carry a URL, header or payload.
 */
class RoutesTransportException(
    val kind: Kind,
    override val cause: Throwable? = null,
) : Exception("route request failed", cause) {
    enum class Kind { Network, Timeout }
}
