package com.riderapp.app.core.common

/**
 * A value read from a backing store together with whether the store may have
 * served it from its local cache instead of the server.
 *
 * [fromCache] is a freshness signal, never a success signal: cached data is
 * real data the store previously confirmed, but it may not reflect the latest
 * server state. UI must label it (blueprint freshness rules — "offline cached
 * list") rather than present it as live.
 */
data class Data<out T>(
    val value: T,
    val fromCache: Boolean,
)
