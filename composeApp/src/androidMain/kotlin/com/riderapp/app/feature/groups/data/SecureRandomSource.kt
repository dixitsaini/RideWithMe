package com.riderapp.app.feature.groups.data

import java.security.SecureRandom

/**
 * Cryptographically strong randomness for invitation codes.
 *
 * Lives in androidMain next to its only consumer (FirebaseInvitationRepository);
 * the contract it satisfies is `InvitationCodes.generate`'s `fill` lambda, so
 * common tests can supply deterministic bytes without touching this class.
 */
internal class SecureRandomSource(
    private val random: SecureRandom = SecureRandom(),
) {
    fun fill(bytes: ByteArray) {
        random.nextBytes(bytes)
    }
}
