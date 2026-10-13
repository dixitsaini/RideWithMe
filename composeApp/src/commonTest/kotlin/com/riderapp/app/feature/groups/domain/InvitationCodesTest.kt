package com.riderapp.app.feature.groups.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class InvitationCodesTest {
    @Test
    fun `normalize trims uppercases and transliterates confusables`() {
        assertEquals("0123456789AB", InvitationCodes.normalize("  0123456789ab  "))
        // O -> 0, I/L -> 1 (mistakes a human makes reading a code aloud).
        assertEquals("0000", InvitationCodes.normalize("OOOO"))
        assertEquals("1111", InvitationCodes.normalize("IIII"))
        assertEquals("1111", InvitationCodes.normalize("llll"))
    }

    @Test
    fun `normalize drops characters outside the alphabet`() {
        // U is excluded from the alphabet; separators and letters like U/J are dropped.
        // J is in the alphabet, U and separators are not.
        assertEquals("01J23", InvitationCodes.normalize("01-U J23"))
        assertEquals("", InvitationCodes.normalize("###"))
    }

    @Test
    fun `generated-shaped code is valid`() {
        val code = "0123456789AB"
        assertEquals(12, code.length)
        assertTrue(InvitationCodes.isValid(code))
    }

    @Test
    fun `invalid codes are rejected`() {
        assertFalse(InvitationCodes.isValid("")) // empty
        assertFalse(InvitationCodes.isValid("0123456789A")) // too short
        assertFalse(InvitationCodes.isValid("0123456789ABC")) // too long
        assertFalse(InvitationCodes.isValid("0123456789AU")) // U not in alphabet
        assertFalse(InvitationCodes.isValid("0123456789au")) // lowercase is not canonical
    }

    @Test
    fun `deriveCode maps bytes to alphabet by low five bits`() {
        // 0x20 & 0x1F == 0 -> '0'; 0x1F -> last symbol 'Z'.
        val bytes = ByteArray(12) { 0x20.toByte() }
        assertEquals("000000000000", InvitationCodes.deriveCode(bytes))
        val last = ByteArray(12) { 0x1F.toByte() }
        assertEquals("ZZZZZZZZZZZZ", InvitationCodes.deriveCode(last))
    }

    @Test
    fun `deriveCode handles negative bytes without bias drift`() {
        // 0xFF as a signed byte is -1; low five bits must still be 31 ('Z').
        val bytes = ByteArray(12) { 0xFF.toByte() }
        assertEquals("ZZZZZZZZZZZZ", InvitationCodes.deriveCode(bytes))
    }

    @Test
    fun `deriveCode uses exactly LENGTH bytes and rejects short input`() {
        val code = InvitationCodes.deriveCode(ByteArray(12) { 0x01.toByte() })
        assertEquals(InvitationCodes.LENGTH, code.length)
        // Too few bytes is a programming error, not a user error.
        assertTrue(runCatching { InvitationCodes.deriveCode(ByteArray(4)) }.isFailure)
    }

    @Test
    fun `generate wires the caller supplied randomness end to end`() {
        val code = InvitationCodes.generate { bytes -> bytes.fill(0x01) }
        // 0x01 & 0x1F == 1 -> second symbol of the alphabet ('1').
        assertEquals("111111111111", code)
        assertTrue(InvitationCodes.isValid(code))
    }

    @Test
    fun `alphabet excludes look-alike letters and has 32 symbols`() {
        assertEquals(32, InvitationCodes.ALPHABET.length)
        assertEquals(32, InvitationCodes.ALPHABET.toSet().size)
        for (confusable in listOf('I', 'L', 'O', 'U')) {
            assertFalse(confusable in InvitationCodes.ALPHABET, "$confusable must not be in the alphabet")
        }
    }
}
