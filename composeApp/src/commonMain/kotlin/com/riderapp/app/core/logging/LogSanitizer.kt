package com.riderapp.app.core.logging

/**
 * Redacts values for keys that look sensitive before any logging happens.
 *
 * Privacy rule (blueprint 05 §1, D-011): never log raw GPS, message bodies,
 * tokens, or secrets. This sanitizer is the last line of defense for structured
 * log params and stringified messages; call sites must still avoid collecting
 * sensitive values in the first place.
 */
object LogSanitizer {
    // Inner groups must stay non-capturing so message-rewrite group indices are stable.
    private val sensitiveKeyPatterns =
        listOf(
            "token",
            "secret",
            "password",
            "credential",
            "auth",
            "authorization",
            "bearer",
            "session",
            "cookie",
            "api[_-]?key",
            "otp",
            "pin",
            "lat(?:itude)?",
            "lon(?:g|gitude)?",
            "lng",
            "gps",
            "coord",
            "position",
            "location",
            "geo",
            "address",
            "altitude",
            "accuracy",
            "bearing",
            "message",
            "body",
            "content",
            "phone",
            "email",
            "emergency",
            "sos",
            "card",
            "payment",
        )

    private val sensitiveKeyRegex =
        Regex("(${sensitiveKeyPatterns.joinToString("|")})", RegexOption.IGNORE_CASE)

    private val messageRegex =
        Regex(
            "(" + sensitiveKeyPatterns.joinToString("|") + ")" + // 1: key
                """(\s*"?\s*[=:]\s*)""" + // 2: separator (allows JSON "key": form)
                """("[^"]*"|[^\s,}\]]+)""", // 3: value (quoted string or bare token)
            RegexOption.IGNORE_CASE,
        )

    const val REDACTED = "[redacted]"

    fun isSensitiveKey(key: String): Boolean = sensitiveKeyRegex.containsMatchIn(key)

    /**
     * Returns a copy of [params] with sensitive values replaced by [REDACTED].
     * Keys are preserved so operators can still see which field fired.
     */
    fun sanitizeParams(params: Map<String, String?>): Map<String, String?> =
        params.mapValues { (key, value) ->
            if (value != null && isSensitiveKey(key)) REDACTED else value
        }

    /**
     * Sanitizes free-form messages by stripping `key=value`, `key: value`,
     * and JSON `"key":"value"` pairs whose key is sensitive. Values are
     * consumed whole (quoted, or up to the next delimiter), so values like
     * `37.77, -122.42` cannot partially leak.
     */
    fun sanitizeMessage(message: String): String =
        messageRegex.replace(message) { match ->
            "${match.groupValues[1]}${match.groupValues[2]}$REDACTED"
        }
}
