package com.riderapp.app.core.common

/**
 * Application-level error model shared across layers.
 *
 * Domain/data layers surface failures as [AppError]; presentation maps them to
 * user-facing messages. Never embed sensitive payloads (tokens, coordinates,
 * message bodies) in [debugDetails]. [toString] is deliberately safe for logs:
 * it exposes only the error kind and the user message, never [debugDetails]
 * or the underlying throwable message.
 */
sealed class AppError(
    open val debugDetails: String? = null,
    open val cause: Throwable? = null,
) {
    class Network(
        override val debugDetails: String? = null,
        override val cause: Throwable? = null,
    ) : AppError(debugDetails, cause)

    class Storage(
        override val debugDetails: String? = null,
        override val cause: Throwable? = null,
    ) : AppError(debugDetails, cause)

    class Permission(
        override val debugDetails: String? = null,
        override val cause: Throwable? = null,
    ) : AppError(debugDetails, cause)

    class Cancelled(
        override val debugDetails: String? = null,
    ) : AppError(debugDetails, null)

    class Unknown(
        override val debugDetails: String? = null,
        override val cause: Throwable? = null,
    ) : AppError(debugDetails, cause)

    /** Short, safe-to-display message. No sensitive data. */
    fun toUserMessage(): String =
        when (this) {
            is Network -> "Can't reach the network. Check your connection and try again."
            is Storage -> "Couldn't save or load local data. Try again."
            is Permission -> "This needs a permission that isn't granted."
            is Cancelled -> "The operation was cancelled."
            is Unknown -> "Something went wrong. Try again."
        }

    override fun toString(): String = "${this::class.simpleName}: ${toUserMessage()}"
}

/**
 * Wraps any throwable into an [AppError]. [AppError] is a value type, not a
 * Throwable, so throwables are always mapped to [AppError.Unknown].
 */
fun Throwable.toAppError(): AppError = AppError.Unknown(debugDetails = this::class.simpleName, cause = this)
