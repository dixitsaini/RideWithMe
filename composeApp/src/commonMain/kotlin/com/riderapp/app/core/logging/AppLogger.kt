package com.riderapp.app.core.logging

/**
 * Privacy-safe logging facade.
 *
 * Implementations must run every message and param map through [LogSanitizer]
 * before writing anywhere. No platform logcat/os_log wiring is required yet;
 * the default implementation prints to stdout for debuggability only.
 */
interface AppLogger {
    fun debug(
        message: String,
        params: Map<String, String?> = emptyMap(),
    )

    fun info(
        message: String,
        params: Map<String, String?> = emptyMap(),
    )

    fun warn(
        message: String,
        params: Map<String, String?> = emptyMap(),
        throwable: Throwable? = null,
    )

    fun error(
        message: String,
        params: Map<String, String?> = emptyMap(),
        throwable: Throwable? = null,
    )
}

class PrintAppLogger(
    private val minLevel: Level = Level.DEBUG,
) : AppLogger {
    enum class Level { DEBUG, INFO, WARN, ERROR }

    override fun debug(
        message: String,
        params: Map<String, String?>,
    ) {
        log(Level.DEBUG, message, params)
    }

    override fun info(
        message: String,
        params: Map<String, String?>,
    ) {
        log(Level.INFO, message, params)
    }

    override fun warn(
        message: String,
        params: Map<String, String?>,
        throwable: Throwable?,
    ) {
        if (log(Level.WARN, message, params) && throwable != null) {
            println("  cause: ${throwable::class.simpleName}")
        }
    }

    override fun error(
        message: String,
        params: Map<String, String?>,
        throwable: Throwable?,
    ) {
        if (log(Level.ERROR, message, params) && throwable != null) {
            println("  cause: ${throwable::class.simpleName}")
        }
    }

    private fun log(
        level: Level,
        message: String,
        params: Map<String, String?>,
    ): Boolean {
        if (level.ordinal < minLevel.ordinal) return false
        val sanitizedParams = LogSanitizer.sanitizeParams(params)
        val suffix =
            if (sanitizedParams.isEmpty()) {
                ""
            } else {
                " " + sanitizedParams.entries.joinToString(" ") { "${it.key}=${it.value}" }
            }
        val tag = level.name.first().toString()
        println("[$tag] ${LogSanitizer.sanitizeMessage(message)}$suffix")
        return true
    }
}

object NoOpAppLogger : AppLogger {
    override fun debug(
        message: String,
        params: Map<String, String?>,
    ) = Unit

    override fun info(
        message: String,
        params: Map<String, String?>,
    ) = Unit

    override fun warn(
        message: String,
        params: Map<String, String?>,
        throwable: Throwable?,
    ) = Unit

    override fun error(
        message: String,
        params: Map<String, String?>,
        throwable: Throwable?,
    ) = Unit
}
