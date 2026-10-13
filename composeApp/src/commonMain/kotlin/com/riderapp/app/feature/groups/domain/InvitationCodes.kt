package com.riderapp.app.feature.groups.domain

/**
 * Invitation code format, normalisation, and derivation.
 *
 * The code is the invitation document ID, so its entropy *is* the access
 * control for reading an invitation: [LENGTH] characters from a 32-character
 * alphabet is 60 bits — not guessable by enumeration.
 *
 * Look-alike characters are excluded from the alphabet (I, L, O, U) and the
 * common confusions are transliterated back on input, so a code read aloud or
 * typed from a photo still resolves.
 */
object InvitationCodes {
    const val LENGTH: Int = 12

    /** Digits 0-9 plus A-Z minus I, L, O, U (confusable with 1, 1, 0, V). */
    const val ALPHABET: String = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

    private const val BASE_MASK: Int = 0x1F

    private val alphabetSet: Set<Char> = ALPHABET.toSet()

    /**
     * Canonicalises user input: trims, uppercases (locale-independent),
     * transliterates O->0 / I->1 / L->1, and drops anything else.
     * Dropping makes a mistyped code fail [isValid] on length instead of
     * silently resolving to a *different* code.
     */
    fun normalize(input: String): String {
        val out = StringBuilder(LENGTH)
        for (raw in input.trim().uppercase()) {
            val mapped =
                when (raw) {
                    'O' -> '0'
                    'I', 'L' -> '1'
                    else -> raw
                }
            if (mapped in alphabetSet) {
                out.append(mapped)
            }
        }
        return out.toString()
    }

    fun isValid(code: String): Boolean = code.length == LENGTH && code.all { it in alphabetSet }

    /**
     * Derives a code from random bytes. Because 256 divides evenly by 32, the
     * low 5 bits of a uniform byte are a uniform index in 0..31 — no modulo
     * bias, so no rejection loop is needed.
     */
    fun deriveCode(randomBytes: ByteArray): String {
        require(randomBytes.size >= LENGTH) { "Need at least $LENGTH random bytes to derive a code" }
        val out = StringBuilder(LENGTH)
        for (i in 0 until LENGTH) {
            val index = randomBytes[i].toInt() and BASE_MASK
            out.append(ALPHABET[index])
        }
        return out.toString()
    }

    /**
     * Generates a code using the caller-supplied randomness.
     * Production passes a cryptographic source; tests pass a fixed filler.
     */
    fun generate(fill: (ByteArray) -> Unit): String {
        val bytes = ByteArray(LENGTH)
        fill(bytes)
        return deriveCode(bytes)
    }
}
