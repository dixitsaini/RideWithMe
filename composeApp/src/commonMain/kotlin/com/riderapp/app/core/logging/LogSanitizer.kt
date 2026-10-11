package com.riderapp.app.core.logging

/**
 * Redacts values for keys that look sensitive before any logging happens.
 *
 * Privacy rule (blueprint 05 §1, D-011): never log raw GPS, message bodies,
 * tokens, or secrets. This sanitizer is the last line of defense for structured
 * log params and stringified messages; call sites must still avoid collecting
 * sensitive values in the first place.
 *
 * Threat boundary (read before extending):
 * - [sanitizeParams] is the primary, structured path: any value whose key looks
 *   sensitive is replaced wholesale, and remaining values are additionally run
 *   through [sanitizeMessage] so a secret smuggled inside a "safe" value is
 *   still scrubbed.
 * - [sanitizeMessage] is a heuristic net for free-form text. It handles
 *   `key=value`, `key: value`, and JSON `"key": "value"` pairs whose key looks
 *   sensitive, including quoted values and comma/space separated multi-part
 *   values (e.g. coordinate lists, `Bearer <credential>`).
 * - It cannot recognise a secret that is not preceded by a sensitive key, and
 *   it stops a multi-word value early when a later token itself looks like a
 *   new `label=value` / `label: value` pair (a credential containing a mid-token
 *   `=` or `:` followed by more text can therefore be cut short). It also stops
 *   at end of line. These are accepted limitations: the guarantee is "best
 *   effort redaction of known-shaped data", never "arbitrary text is safe".
 * - The real defense is not logging sensitive values at all: use structured
 *   params with sensitive keys, keep messages as static templates, and pass
 *   identifiers instead of raw payloads.
 */
object LogSanitizer {
    // Inner groups must stay non-capturing so rewrite group indices are stable.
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

    /**
     * A sensitive key immediately followed by a `=`/`:` separator (JSON's
     * `"key":` quoting form included). Group 1 is the key, group 2 is the
     * separator, including any whitespace after it.
     */
    private val keySeparatorRegex =
        Regex(
            "(" + sensitiveKeyPatterns.joinToString("|") + """)(\s*"?\s*[=:]\s*)""",
            RegexOption.IGNORE_CASE,
        )

    const val REDACTED = "[redacted]"

    private const val QUOTE = '"'

    fun isSensitiveKey(key: String): Boolean = sensitiveKeyRegex.containsMatchIn(key)

    /**
     * Returns a copy of [params] with sensitive values replaced by [REDACTED].
     * Keys are preserved so operators can still see which field fired.
     *
     * Values under non-sensitive keys are scrubbed with [sanitizeMessage] as
     * defense in depth: a param such as `detail = "token=…"` must not become a
     * leak path around key-based redaction.
     */
    fun sanitizeParams(params: Map<String, String?>): Map<String, String?> =
        params.mapValues { (key, value) ->
            when {
                value == null -> null
                isSensitiveKey(key) -> REDACTED
                else -> sanitizeMessage(value)
            }
        }

    /**
     * Sanitizes free-form messages by replacing `key=value`, `key: value`, and
     * JSON `"key":"value"` pairs whose key is sensitive with [REDACTED].
     *
     * A sensitive value keeps consuming following tokens (across `, ` and
     * whitespace, and past auth-scheme words such as `Bearer`) until a token
     * that looks like a new `label=`/`label:` pair, a closing `}`/`]`, a new
     * line, or the end of the string — so multi-part values such as
     * `lat=1.2, 3.4` or `Authorization: Bearer <credential>` cannot partially
     * leak. Non-sensitive text that follows a pair boundary is preserved.
     */
    fun sanitizeMessage(message: String): String {
        val out = StringBuilder(message.length)
        var cursor = 0
        while (cursor < message.length) {
            val match = keySeparatorRegex.find(message, cursor) ?: break
            out.append(message, cursor, match.range.first)
            val valueStart = match.range.last + 1
            val valueEnd = valueEnd(message, valueStart)
            out.append(match.groupValues[1])
            out.append(match.groupValues[2])
            if (valueEnd > valueStart) out.append(REDACTED)
            cursor = valueEnd
        }
        out.append(message, cursor, message.length)
        return out.toString()
    }

    /**
     * Returns the exclusive end index of the value that starts at [start].
     * Returns [start] itself when there is no value to redact.
     */
    private fun valueEnd(
        message: String,
        start: Int,
    ): Int {
        if (start >= message.length) return start
        var pos = start
        var end = start
        while (pos < message.length) {
            val runStart = pos
            pos = nextTokenEnd(message, pos)
            if (pos == runStart) return end // value ends at a structural char (} ] , newline)
            end = pos
            if (pos >= message.length) break
            // Continuation: skip separators, but only while no new pair starts.
            var next = pos
            var hitNewLine = false
            while (next < message.length) {
                val c = message[next]
                if (c == '\n') {
                    hitNewLine = true
                    break
                }
                if (c.isWhitespace() || c == ',') next++ else break
            }
            if (hitNewLine || next == pos || next >= message.length) break
            if (looksLikePair(message, next)) break
            pos = next
        }
        return end
    }

    /**
     * Consumes one value token starting at [from]: a quoted string (including
     * its quotes) or a run of characters up to the next whitespace, `,`, `}`
     * or `]`. An unterminated quote is consumed to the end of its line so the
     * rest of the payload cannot leak.
     */
    private fun nextTokenEnd(
        message: String,
        from: Int,
    ): Int {
        if (message[from] == QUOTE) {
            var i = from + 1
            while (i < message.length && message[i] != QUOTE) {
                if (message[i] == '\n') return i // unterminated: stop at end of line
                i++
            }
            return if (i < message.length) i + 1 else i
        }
        var i = from
        while (i < message.length && !isRunStop(message[i])) i++
        return i
    }

    private fun isRunStop(c: Char): Boolean = c.isWhitespace() || c == ',' || c == '}' || c == ']'

    /**
     * True when the text at [from] looks like a fresh `label=value`,
     * `label: value` or `"label": "value"` pair — i.e. the sensitive value has
     * ended and non-sensitive diagnostics may follow. Requiring content after
     * the separator keeps padded tokens (`…=` / `…==`) from being mistaken for
     * a new pair.
     */
    private fun looksLikePair(
        message: String,
        from: Int,
    ): Boolean {
        var i = from
        if (i < message.length && message[i] == QUOTE) i++
        val labelStart = i
        while (i < message.length && (message[i].isLetterOrDigit() || message[i] == '_' || message[i] == '-' || message[i] == '.')) {
            i++
        }
        if (i == labelStart) return false
        if (i < message.length && message[i] == QUOTE) i++
        if (i >= message.length || (message[i] != '=' && message[i] != ':')) return false
        i++
        while (i < message.length && (message[i].isWhitespace() || message[i] == '=')) i++
        return i < message.length && message[i] != ',' && message[i] != '}' && message[i] != ']'
    }
}
