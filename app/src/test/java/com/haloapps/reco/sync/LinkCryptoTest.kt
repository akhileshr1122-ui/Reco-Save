package com.haloapps.reco.sync

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkCryptoTest {
    @Test
    fun codeRoundTrips() {
        repeat(50) {
            val secret = LinkCrypto.newSecret()
            val code = LinkCrypto.toCode(secret)
            assertTrue(code, Regex("^([A-Z2-9]{4}-){7}[A-Z2-9]{4}$").matches(code))
            assertArrayEquals(secret, LinkCrypto.fromCode(code))
            // Typed without dashes, in lower case, with spaces: still the same link.
            assertArrayEquals(secret, LinkCrypto.fromCode(" " + code.replace("-", " ").lowercase() + " "))
        }
    }

    @Test
    fun badCodesAreRefused() {
        val code = LinkCrypto.toCode(LinkCrypto.newSecret())
        assertNull(LinkCrypto.fromCode(code.dropLast(1)))
        assertNull(LinkCrypto.fromCode(code + "A"))
        assertNull(LinkCrypto.fromCode(code.replaceRange(0, 1, "0"))) // 0 isn't used in codes
        assertNull(LinkCrypto.fromCode(""))
    }

    @Test
    fun sealOpensOnlyWithTheSameCode() {
        val a = LinkCrypto.newSecret()
        val b = LinkCrypto.newSecret()
        val text = "Your OTP is 482913. Do not share it.".toByteArray()
        val sealed = LinkCrypto.seal(a, text)
        assertArrayEquals(text, LinkCrypto.open(a, sealed))
        assertNull(LinkCrypto.open(b, sealed))
        // A changed byte is caught, not read as different text.
        val tampered = sealed.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
        assertNull(LinkCrypto.open(a, tampered))
        // Each sealing uses a fresh nonce.
        assertNotEquals(LinkCrypto.hex(sealed), LinkCrypto.hex(LinkCrypto.seal(a, text)))
    }

    @Test
    fun linkIdIsStableAndDiffersFromTheKey() {
        val s = LinkCrypto.newSecret()
        assertEquals(LinkCrypto.linkId(s), LinkCrypto.linkId(s.copyOf()))
        assertEquals(40, LinkCrypto.linkId(s).length)
        assertNotEquals(LinkCrypto.linkId(s), LinkCrypto.linkId(LinkCrypto.newSecret()))
    }
}
