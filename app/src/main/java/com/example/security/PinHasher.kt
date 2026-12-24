package com.example.security

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * PIN derivation: PBKDF2-HMAC-SHA256 over HMAC_keystore(PIN). The Keystore HMAC key never leaves the
 * device, so a copied record cannot be brute-forced offline; on-device guessing is throttled by the
 * lockout. Legacy formats are only verified, never produced.
 */
object PinHasher {

    const val MIN_PIN_LENGTH = 4
    const val MAX_PIN_LENGTH = 12
    const val ITERATIONS = 120_000

    private const val SALT_BYTES = 16
    private const val HASH_BYTES = 32
    private const val MAX_LEGACY_ITERATIONS = 5_000_000
    private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val PEPPER_LABEL = "sg-pin-v2:"
    private const val LEGACY_SALT = "silent_guard_salt_"

    private val random = SecureRandom()

    fun isValidFormat(pin: CharArray): Boolean =
        pin.size in MIN_PIN_LENGTH..MAX_PIN_LENGTH && pin.all { it in '0'..'9' }

    fun newSalt(): ByteArray = ByteArray(SALT_BYTES).also { random.nextBytes(it) }

    /** A random verifier that matches no PIN. Fills unused slots so every slot costs the same. */
    fun dummy(): PinHash.Peppered =
        PinHash.Peppered(newSalt(), ITERATIONS, ByteArray(HASH_BYTES).also { random.nextBytes(it) })

    fun create(keys: PinKeyMaterial, pin: CharArray): PinHash.Peppered {
        val salt = newSalt()
        return PinHash.Peppered(salt, ITERATIONS, derive(keys, pin, salt, ITERATIONS, HASH_BYTES))
    }

    /**
     * Runs the full peppered derivation against [hash] (or against a throwaway salt for legacy
     * hashes, to keep the cost equal) and then checks the legacy format if needed.
     */
    fun matches(keys: PinKeyMaterial, pin: CharArray, hash: PinHash): Boolean = when (hash) {
        is PinHash.Peppered -> {
            val iterations = hash.iterations.coerceIn(1, MAX_LEGACY_ITERATIONS)
            val actual = derive(keys, pin, hash.salt, iterations, hash.hash.size.coerceAtLeast(1))
            MessageDigest.isEqual(actual, hash.hash)
        }
        is PinHash.LegacyPbkdf2 -> {
            padWork(keys, pin)
            legacyPbkdf2Matches(pin, hash.encoded)
        }
        is PinHash.LegacySha256 -> {
            padWork(keys, pin)
            legacySha256Matches(pin, hash.hex)
        }
    }

    /** Same cost as a peppered check. A key failure here must not block a legacy match. */
    private fun padWork(keys: PinKeyMaterial, pin: CharArray) {
        try {
            derive(keys, pin, newSalt(), ITERATIONS, HASH_BYTES)
        } catch (_: Exception) {
        }
    }

    private fun derive(keys: PinKeyMaterial, pin: CharArray, salt: ByteArray, iterations: Int, outBytes: Int): ByteArray {
        val label = PEPPER_LABEL.toByteArray(Charsets.US_ASCII)
        val input = ByteArray(label.size + pin.size)
        label.copyInto(input)
        for (i in pin.indices) input[label.size + i] = pin[i].code.toByte()
        val peppered = try {
            keys.pepper(input)
        } finally {
            input.fill(0)
        }
        val password = toHexChars(peppered)
        peppered.fill(0)
        return try {
            pbkdf2(password, salt, iterations, outBytes * 8)
        } finally {
            password.fill('\u0000')
        }
    }

    private fun pbkdf2(password: CharArray, salt: ByteArray, iterations: Int, keyBits: Int): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, keyBits)
        return try {
            SecretKeyFactory.getInstance(PBKDF2_ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun legacyPbkdf2Matches(pin: CharArray, encoded: String): Boolean {
        val parts = encoded.split('$')
        if (parts.size != 4) return false
        val iterations = parts[1].toIntOrNull() ?: return false
        if (iterations !in 1..MAX_LEGACY_ITERATIONS) return false
        return try {
            val decoder = Base64.getDecoder()
            val salt = decoder.decode(parts[2])
            val expected = decoder.decode(parts[3])
            if (salt.isEmpty() || expected.isEmpty()) return false
            val copy = pin.copyOf()
            val actual = try {
                pbkdf2(copy, salt, iterations, expected.size * 8)
            } finally {
                copy.fill('\u0000')
            }
            MessageDigest.isEqual(actual, expected)
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    private fun legacySha256Matches(pin: CharArray, hex: String): Boolean {
        val prefix = LEGACY_SALT.toByteArray(Charsets.UTF_8)
        val input = ByteArray(prefix.size + pin.size)
        prefix.copyInto(input)
        for (i in pin.indices) input[prefix.size + i] = pin[i].code.toByte()
        val digest = try {
            MessageDigest.getInstance("SHA-256").digest(input)
        } finally {
            input.fill(0)
        }
        val computed = digest.joinToString("") { "%02x".format(it) }
        return MessageDigest.isEqual(
            computed.toByteArray(Charsets.US_ASCII),
            hex.lowercase().toByteArray(Charsets.US_ASCII)
        )
    }

    private fun toHexChars(bytes: ByteArray): CharArray {
        val digits = "0123456789abcdef"
        val out = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            out[i * 2] = digits[v ushr 4]
            out[i * 2 + 1] = digits[v and 0x0F]
        }
        return out
    }
}
