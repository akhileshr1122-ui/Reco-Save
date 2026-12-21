package com.haloapps.reco.sync

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The link between two phones is one random secret, shown as a 32-letter code. From it come the
 * Firestore folder both phones use (the link id) and the AES key that scrambles every message, so
 * Firebase only ever holds scrambled text and nobody without the code can find or read it.
 */
object LinkCrypto {
    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789" // no 0/O or 1/I, to avoid typing mistakes
    private const val SECRET_BYTES = 20 // 160 bits = 32 code letters
    private val random = SecureRandom()

    fun newSecret(): ByteArray = ByteArray(SECRET_BYTES).also { random.nextBytes(it) }

    /** "ABCD-EFGH-…": 8 groups of 4 letters. */
    fun toCode(secret: ByteArray): String = encode(secret).chunked(4).joinToString("-")

    /** Reads a code back, ignoring spaces, dashes and case. Null if it isn't a whole, valid code. */
    fun fromCode(code: String): ByteArray? {
        val clean = code.uppercase().filter { it.isLetterOrDigit() }
        if (clean.length != SECRET_BYTES * 8 / 5) return null
        if (clean.any { it !in ALPHABET }) return null
        return decode(clean)
    }

    fun linkId(secret: ByteArray): String = hex(sha256("reco-link:".toByteArray() + secret)).take(40)

    private fun key(secret: ByteArray) = SecretKeySpec(sha256("reco-key:".toByteArray() + secret), "AES")

    /** AES-256-GCM: 12-byte nonce followed by the sealed text. */
    fun seal(secret: ByteArray, plain: ByteArray): ByteArray {
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(secret), GCMParameterSpec(128, iv))
        return iv + c.doFinal(plain)
    }

    /** Null if the data was changed or sealed with another code. */
    fun open(secret: ByteArray, sealed: ByteArray): ByteArray? = runCatching {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(secret), GCMParameterSpec(128, sealed, 0, 12))
        c.doFinal(sealed, 12, sealed.size - 12)
    }.getOrNull()

    fun sha256(b: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(b)

    fun hex(b: ByteArray): String = b.joinToString("") { "%02x".format(it) }

    private fun encode(data: ByteArray): String {
        val sb = StringBuilder()
        var buffer = 0
        var bits = 0
        for (byte in data) {
            buffer = (buffer shl 8) or (byte.toInt() and 0xff)
            bits += 8
            while (bits >= 5) {
                sb.append(ALPHABET[(buffer shr (bits - 5)) and 31])
                bits -= 5
            }
        }
        if (bits > 0) sb.append(ALPHABET[(buffer shl (5 - bits)) and 31])
        return sb.toString()
    }

    private fun decode(s: String): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        var buffer = 0
        var bits = 0
        for (ch in s) {
            buffer = (buffer shl 5) or ALPHABET.indexOf(ch)
            bits += 5
            if (bits >= 8) {
                out.write((buffer shr (bits - 8)) and 0xff)
                bits -= 8
            }
        }
        return out.toByteArray()
    }
}
