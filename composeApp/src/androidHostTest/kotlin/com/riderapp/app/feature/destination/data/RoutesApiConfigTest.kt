package com.riderapp.app.feature.destination.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Routes key gating (brick 8 §4, D-043). The security posture is: an
 * unrestricted client key in an APK is not acceptable, so the provider must
 * refuse to send anything until the restriction is verified. These tests pin
 * that decision so it cannot be quietly relaxed.
 */
class RoutesApiConfigTest {
    private val usable =
        RoutesApiConfig(
            apiKey = "test-key",
            androidRestrictionVerified = true,
            androidPackage = "com.riderapp.app",
            androidCertSha1 = "00112233445566778899aabbccddeeff00112233",
        )

    @Test
    fun `fully configured build is usable with no refusal reason`() {
        assertTrue(usable.isUsable)
        assertNull(usable.refuseReason())
    }

    @Test
    fun `missing key refuses with a setup hint never a fabricated route`() {
        val config = usable.copy(apiKey = null)
        assertFalse(config.isUsable)
        assertTrue(config.refuseReason().orEmpty().contains("secrets.properties"))
    }

    @Test
    fun `blank key is treated as missing`() {
        assertFalse(usable.copy(apiKey = "   ").isUsable)
    }

    @Test
    fun `unverified Android restriction keeps routing off even with a key`() {
        // The core D-043 posture: a present key alone must not enable sending.
        val config = usable.copy(androidRestrictionVerified = false)
        assertFalse(config.isUsable)
        assertTrue(config.refuseReason().orEmpty().contains("verifies"))
    }

    @Test
    fun `missing package or certificate refuses because the app cannot prove itself`() {
        assertFalse(usable.copy(androidPackage = null).isUsable)
        assertFalse(usable.copy(androidCertSha1 = "").isUsable)
        assertTrue(
            usable
                .copy(androidPackage = null)
                .refuseReason()
                .orEmpty()
                .contains("signed Android app"),
        )
    }

    @Test
    fun `refusal reasons never mention the credential value`() {
        val reason = usable.copy(apiKey = null, androidRestrictionVerified = false).refuseReason().orEmpty()
        assertFalse(reason.contains("test-key"))
    }

    @Test
    fun `refusal reason is null exactly when usable`() {
        listOf(
            usable.copy(apiKey = null),
            usable.copy(apiKey = ""),
            usable.copy(androidRestrictionVerified = false),
            usable.copy(androidPackage = null),
            usable.copy(androidCertSha1 = null),
            usable.copy(androidPackage = " "),
        ).forEach { config ->
            assertEquals(!config.isUsable, config.refuseReason() != null, "reason and usability must always agree")
        }
    }
}
