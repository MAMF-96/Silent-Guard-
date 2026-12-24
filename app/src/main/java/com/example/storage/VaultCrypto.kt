package com.example.storage

import android.content.Context
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.security.PrivateKey
import java.security.PublicKey
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/**
 * Vault key model.
 *
 * A software EC P-256 key pair protects the vault. The public key is stored in plain form so
 * capture can seal files at any time without the PIN. The private key is stored only wrapped:
 * - with a PIN: AES-GCM under HMAC_keystore(PBKDF2(pin, salt)), so guessing needs this device;
 * - without a PIN: AES-GCM under a Keystore AES key;
 * - optionally also under a biometric-bound Keystore key (invalidated by new enrollments).
 * Viewing requires [isUnlocked]; [lock] drops the private key from memory.
 */
object VaultCrypto {
    private const val TAG = "VaultCrypto"
    private const val DIR = "vault_keys"
    private const val PUB_FILE = "vault.pub"
    private const val PIN_FILE = "vault_priv.pin"
    private const val DEVICE_FILE = "vault_priv.dev"
    private const val BIO_FILE = "vault_priv.bio"

    private val BLOB_MAGIC = byteArrayOf('S'.code.toByte(), 'G'.code.toByte(), 'V'.code.toByte(), 'K'.code.toByte())
    private const val BLOB_VERSION: Byte = 1
    private const val TYPE_PIN: Byte = 1
    private const val TYPE_DEVICE: Byte = 2
    private const val TYPE_BIO: Byte = 3
    private const val IV_LEN = 12

    /** PBKDF2 iterations for new PIN wraps (the count is stored in each blob). */
    @Volatile
    var pinIterations: Int = 150_000

    private val lock = Any()

    @Volatile
    private var privateKey: PrivateKey? = null
    private var privateKeyBytes: ByteArray? = null
    private var unlockedPublicEncoded: ByteArray? = null
    private var unlockedKeyId: ByteArray? = null

    @Volatile
    private var cachedPublic: PublicKey? = null

    @Volatile
    private var legacyKeyCache: SecretKey? = null

    @Volatile
    private var legacyKeyLooked = false

    private val fileKeyCache = object : LinkedHashMap<String, SecretKey>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SecretKey>?): Boolean = size > 256
    }

    @Volatile
    private var keyStoreOverride: VaultKeyStore? = null

    private val defaultKeyStore: VaultKeyStore by lazy {
        if (AndroidKeystoreVaultKeyStore.isAvailable()) AndroidKeystoreVaultKeyStore() else InMemoryVaultKeyStore()
    }

    internal val keyStore: VaultKeyStore
        get() = keyStoreOverride ?: defaultKeyStore

    /** Replaces the key store (tests). Also locks and clears every cache. */
    fun setKeyStoreForTesting(store: VaultKeyStore?) {
        synchronized(lock) {
            keyStoreOverride = store
            lock()
            cachedPublic = null
            legacyKeyCache = null
            legacyKeyLooked = false
        }
    }

    private fun dir(context: Context) = File(context.applicationContext.noBackupFilesDir, DIR)
    private fun pubFile(context: Context) = File(dir(context), PUB_FILE)
    private fun pinFile(context: Context) = File(dir(context), PIN_FILE)
    private fun deviceFile(context: Context) = File(dir(context), DEVICE_FILE)
    private fun bioFile(context: Context) = File(dir(context), BIO_FILE)

    fun isUnlocked(): Boolean = privateKey != null

    /** True when the private key is wrapped by a PIN. */
    fun hasPinWrap(context: Context): Boolean = pinFile(context).isFile

    fun hasBiometricWrap(context: Context): Boolean = bioFile(context).isFile

    // ---------------------------------------------------------------------------------
    // Sealing side (no PIN needed)
    // ---------------------------------------------------------------------------------

    /**
     * Public key that new files are sealed to. Creates the key pair on first use (wrapped by the
     * device key until a PIN unlock re-wraps it). Refuses while a wipe is in progress.
     */
    @Throws(IOException::class)
    fun publicKeyForSealing(context: Context): PublicKey {
        if (WipeGuard.isWiping(context)) throw WipeInProgressException()
        cachedPublic?.let { return it }
        synchronized(lock) {
            cachedPublic?.let { return it }
            if (WipeGuard.isWiping(context)) throw WipeInProgressException()
            val pub = readKeyFiles(context).pub
            if (pub != null) {
                return try {
                    VaultKeyCodec.decodePublic(pub).also { cachedPublic = it }
                } catch (e: Exception) {
                    throw IOException("Vault public key unreadable", e)
                }
            }
            return generateKeyPairLocked(context, pin = null).also { it.privateBytes.fill(0) }.public
        }
    }

    private class Generated(val public: PublicKey, val privateBytes: ByteArray)

    /** On-disk key state. [pub] is null only when no usable key pair exists. */
    private class KeyFiles(val pub: ByteArray?, val pinBlob: ByteArray?, val devBlob: ByteArray?)

    /**
     * Reads the key files. Throws when a file exists but cannot be read, so a transient I/O error
     * never leads to a new key pair replacing a working one.
     */
    private fun readKeyFiles(context: Context): KeyFiles {
        fun read(f: File): ByteArray? = if (f.exists()) {
            SafeFiles.readOrNull(f) ?: throw IOException("Vault key file unreadable")
        } else {
            null
        }
        val pin = read(pinFile(context))
        val dev = read(deviceFile(context))
        val pub = if (pin != null || dev != null) read(pubFile(context)) else null
        return KeyFiles(pub, pin, dev)
    }

    /** Creates and persists a new key pair. Private blob first, public last, so a public key on disk always has a private blob. */
    private fun generateKeyPairLocked(context: Context, pin: CharArray?): Generated {
        if (WipeGuard.isWiping(context)) throw WipeInProgressException()
        val kp = VaultKeyCodec.generateKeyPair()
        val privBytes = kp.private.encoded
        dir(context).mkdirs()
        if (pin != null) {
            SafeFiles.writeAtomic(pinFile(context), wrapWithPin(privBytes, pin))
            deviceFile(context).delete()
        } else {
            SafeFiles.writeAtomic(deviceFile(context), wrapWithDevice(privBytes))
            pinFile(context).delete()
        }
        bioFile(context).delete()
        SafeFiles.writeAtomic(pubFile(context), kp.public.encoded)
        cachedPublic = kp.public
        Log.i(TAG, "Vault key pair created")
        return Generated(kp.public, privBytes)
    }

    // ---------------------------------------------------------------------------------
    // Unlock / lock
    // ---------------------------------------------------------------------------------

    /** Call after the real PIN has been verified. CPU heavy (PBKDF2): call off the main thread. */
    fun unlockWithPin(context: Context, pin: CharArray): Boolean {
        val ok = synchronized(lock) {
            try {
                if (WipeGuard.isWiping(context)) return false
                val files = readKeyFiles(context)
                val pub = files.pub
                val pinBlob = files.pinBlob
                val devBlob = files.devBlob
                when {
                    pub != null && pinBlob != null -> {
                        val priv = unwrapPin(pinBlob, pin) ?: return false
                        setUnlockedLocked(priv, pub)
                    }
                    pub != null && devBlob != null -> {
                        val priv = unwrapDevice(devBlob)
                        if (!setUnlockedLocked(priv, pub)) return false
                        // Move from device-only to PIN wrap now that the PIN is known.
                        try {
                            SafeFiles.writeAtomic(pinFile(context), wrapWithPin(priv, pin))
                            deviceFile(context).delete()
                        } catch (e: Exception) {
                            Log.w(TAG, "PIN re-wrap failed; device wrap kept", e)
                        }
                        true
                    }
                    else -> {
                        val g = generateKeyPairLocked(context, pin)
                        setUnlockedLocked(g.privateBytes, g.public.encoded)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "PIN unlock failed", e)
                false
            }
        }
        if (ok) onUnlocked(context)
        return ok
    }

    /** Unlock when the app has no PIN configured. Fails when the key is PIN-wrapped. */
    fun unlockWithoutPin(context: Context): Boolean {
        val ok = synchronized(lock) {
            try {
                if (WipeGuard.isWiping(context)) return false
                val files = readKeyFiles(context)
                if (files.pinBlob != null) return false
                val pub = files.pub
                val devBlob = files.devBlob
                if (pub != null && devBlob != null) {
                    setUnlockedLocked(unwrapDevice(devBlob), pub)
                } else {
                    val g = generateKeyPairLocked(context, pin = null)
                    setUnlockedLocked(g.privateBytes, g.public.encoded)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Unlock failed", e)
                false
            }
        }
        if (ok) onUnlocked(context)
        return ok
    }

    /** Drops the private key and cached file keys from memory. */
    fun lock() {
        synchronized(lock) {
            privateKeyBytes?.fill(0)
            privateKeyBytes = null
            privateKey = null
            unlockedPublicEncoded = null
            unlockedKeyId = null
            synchronized(fileKeyCache) { fileKeyCache.clear() }
        }
    }

    /** Re-wraps the private key for a new PIN (null = no PIN, device wrap). Must be unlocked. */
    fun onPinChanged(context: Context, newPin: CharArray?): Boolean = synchronized(lock) {
        val priv = privateKeyBytes ?: return false
        if (WipeGuard.isWiping(context)) return false
        try {
            if (newPin != null) {
                SafeFiles.writeAtomic(pinFile(context), wrapWithPin(priv, newPin))
                deviceFile(context).delete()
            } else {
                SafeFiles.writeAtomic(deviceFile(context), wrapWithDevice(priv))
                pinFile(context).delete()
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Re-wrap failed", e)
            false
        }
    }

    /** Verifies [privBytes] matches [pubEncoded] and keeps it in memory. */
    private fun setUnlockedLocked(privBytes: ByteArray, pubEncoded: ByteArray): Boolean {
        val priv = VaultKeyCodec.decodePrivate(privBytes)
        val pub = VaultKeyCodec.decodePublic(pubEncoded)
        val probe = VaultKeyCodec.randomBytes(VaultKeyCodec.FILE_KEY_BYTES)
        val w = VaultKeyCodec.wrapFileKey(probe, pub) { ByteArray(0) }
        val back = try {
            VaultKeyCodec.unwrapFileKey(w, priv, pubEncoded, ByteArray(0))
        } catch (e: IOException) {
            Log.e(TAG, "Private key does not match public key", e)
            privBytes.fill(0)
            return false
        }
        if (!back.contentEquals(probe)) return false
        privateKeyBytes?.fill(0)
        privateKeyBytes = privBytes
        unlockedPublicEncoded = pubEncoded
        unlockedKeyId = VaultKeyCodec.keyId(pubEncoded)
        cachedPublic = pub
        privateKey = priv
        return true
    }

    private fun onUnlocked(context: Context) {
        try {
            VaultMigrator.schedule(context.applicationContext)
        } catch (e: Exception) {
            Log.w(TAG, "Could not schedule migration", e)
        }
    }

    // ---------------------------------------------------------------------------------
    // Biometric wrap
    // ---------------------------------------------------------------------------------

    /** Encrypt cipher for enrollment; pass it to BiometricPrompt as a CryptoObject. */
    fun createBiometricEnrollCipher(context: Context): Cipher? {
        if (WipeGuard.isWiping(context)) return null
        bioFile(context).delete()
        return keyStore.biometricEncryptCipher()
    }

    /** Wraps the private key with the authenticated enroll cipher. Must be unlocked. */
    fun completeBiometricEnroll(context: Context, cipher: Cipher): Boolean = synchronized(lock) {
        val priv = privateKeyBytes ?: return false
        if (WipeGuard.isWiping(context)) return false
        try {
            val header = blobHeader(TYPE_BIO)
            cipher.updateAAD(header)
            val ct = cipher.doFinal(priv)
            val iv = cipher.iv ?: throw IOException("No IV")
            SafeFiles.writeAtomic(bioFile(context), header + iv + ct)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Biometric enroll failed", e)
            false
        }
    }

    /** Decrypt cipher for unlock, or null when not enrolled or invalidated by a new enrollment. */
    fun createBiometricUnlockCipher(context: Context): Cipher? {
        if (WipeGuard.isWiping(context)) return null
        val blob = SafeFiles.readOrNull(bioFile(context)) ?: return null
        val parsed = parseBlob(blob, TYPE_BIO) ?: return null
        val cipher = keyStore.biometricDecryptCipher(parsed.iv)
        if (cipher == null) {
            bioFile(context).delete()
            return null
        }
        return cipher
    }

    fun unlockWithBiometricCipher(context: Context, cipher: Cipher): Boolean {
        val ok = synchronized(lock) {
            try {
                if (WipeGuard.isWiping(context)) return false
                val pub = SafeFiles.readOrNull(pubFile(context)) ?: return false
                val blob = SafeFiles.readOrNull(bioFile(context)) ?: return false
                val parsed = parseBlob(blob, TYPE_BIO) ?: return false
                cipher.updateAAD(parsed.header)
                val priv = cipher.doFinal(parsed.ct)
                setUnlockedLocked(priv, pub)
            } catch (e: Exception) {
                Log.e(TAG, "Biometric unlock failed", e)
                false
            }
        }
        if (ok) onUnlocked(context)
        return ok
    }

    fun clearBiometric(context: Context) {
        bioFile(context).delete()
        keyStore.deleteBiometricKey()
    }

    // ---------------------------------------------------------------------------------
    // Destruction
    // ---------------------------------------------------------------------------------

    /** Panic: deletes the wrapped key blobs and every Keystore key. */
    fun destroyAll(context: Context) {
        if (!destroyAllVerified(context)) Log.e(TAG, "Vault key destruction incomplete")
    }

    /** Like [destroyAll]; returns true only when every blob and key is verified gone. */
    fun destroyAllVerified(context: Context): Boolean = synchronized(lock) {
        lock()
        cachedPublic = null
        legacyKeyCache = null
        legacyKeyLooked = false
        var filesOk = true
        for (f in listOf(pinFile(context), deviceFile(context), bioFile(context), pubFile(context))) {
            if (f.exists() && !f.delete()) filesOk = false
            if (f.exists()) filesOk = false
        }
        dir(context).listFiles()?.forEach { if (!it.delete()) filesOk = false }
        val keysOk = try {
            keyStore.deleteAll()
        } catch (e: Exception) {
            Log.e(TAG, "Keystore delete failed", e)
            false
        }
        filesOk && keysOk
    }

    // ---------------------------------------------------------------------------------
    // Keyring for SealedFormat
    // ---------------------------------------------------------------------------------

    /** Keys for opening sealed files. Every call fails while locked. */
    val keyring: SealedKeyring = object : SealedKeyring {
        override fun legacyKey(): SecretKey {
            if (!isUnlocked()) throw IOException("Vault is locked")
            return legacyKeyOrNull() ?: throw IOException("Legacy vault key missing")
        }

        override fun fileKey(header: SealedFormat.V2KeyHeader): SecretKey {
            val cacheKey = Base64.getEncoder().encodeToString(header.wrapped.iv + header.wrapped.wrapped)
            val priv: PrivateKey
            val pubEncoded: ByteArray
            synchronized(lock) {
                priv = privateKey ?: throw IOException("Vault is locked")
                pubEncoded = unlockedPublicEncoded ?: throw IOException("Vault is locked")
                if (!header.keyId.contentEquals(unlockedKeyId)) throw IOException("Sealed to a different vault key")
            }
            synchronized(fileKeyCache) { fileKeyCache[cacheKey]?.let { return it } }
            val raw = VaultKeyCodec.unwrapFileKey(header.wrapped, priv, pubEncoded, header.aad)
            val key = SecretKeySpec(raw, "AES")
            raw.fill(0)
            if (isUnlocked()) synchronized(fileKeyCache) { fileKeyCache[cacheKey] = key }
            return key
        }
    }

    internal fun legacyKeyOrNull(): SecretKey? {
        if (legacyKeyLooked) return legacyKeyCache
        synchronized(lock) {
            if (!legacyKeyLooked) {
                legacyKeyCache = try {
                    keyStore.legacyVaultKey()
                } catch (e: Exception) {
                    Log.w(TAG, "Legacy key lookup failed", e)
                    return null
                }
                legacyKeyLooked = true
            }
            return legacyKeyCache
        }
    }

    internal fun deleteLegacyKey(): Boolean = synchronized(lock) {
        val ok = keyStore.deleteLegacyVaultKey()
        if (ok) {
            legacyKeyCache = null
            legacyKeyLooked = true
        }
        ok
    }

    // ---------------------------------------------------------------------------------
    // Blob encoding
    // ---------------------------------------------------------------------------------

    private class ParsedBlob(val header: ByteArray, val iterations: Int, val salt: ByteArray?, val iv: ByteArray, val ct: ByteArray)

    private fun blobHeader(type: Byte, iterations: Int = 0, salt: ByteArray? = null): ByteArray {
        val bos = ByteArrayOutputStream()
        DataOutputStream(bos).apply {
            write(BLOB_MAGIC)
            writeByte(BLOB_VERSION.toInt())
            writeByte(type.toInt())
            if (type == TYPE_PIN) {
                writeInt(iterations)
                write(salt!!)
            }
        }
        return bos.toByteArray()
    }

    private fun parseBlob(blob: ByteArray, expectedType: Byte): ParsedBlob? {
        val base = BLOB_MAGIC.size + 2
        if (blob.size < base + IV_LEN + 16) return null
        for (i in BLOB_MAGIC.indices) if (blob[i] != BLOB_MAGIC[i]) return null
        if (blob[4] != BLOB_VERSION || blob[5] != expectedType) return null
        var pos = base
        var iterations = 0
        var salt: ByteArray? = null
        if (expectedType == TYPE_PIN) {
            if (blob.size < base + 4 + VaultKeyCodec.SALT_BYTES + IV_LEN + 16) return null
            iterations = ((blob[pos].toInt() and 0xFF) shl 24) or ((blob[pos + 1].toInt() and 0xFF) shl 16) or
                ((blob[pos + 2].toInt() and 0xFF) shl 8) or (blob[pos + 3].toInt() and 0xFF)
            if (iterations !in 1..10_000_000) return null
            pos += 4
            salt = blob.copyOfRange(pos, pos + VaultKeyCodec.SALT_BYTES)
            pos += VaultKeyCodec.SALT_BYTES
        }
        val header = blob.copyOfRange(0, pos)
        val iv = blob.copyOfRange(pos, pos + IV_LEN)
        val ct = blob.copyOfRange(pos + IV_LEN, blob.size)
        return ParsedBlob(header, iterations, salt, iv, ct)
    }

    private fun pinKey(pin: CharArray, salt: ByteArray, iterations: Int, create: Boolean): ByteArray? {
        val stretched = VaultKeyCodec.pbkdf2(pin, salt, iterations)
        try {
            return keyStore.pepper(stretched, create)
        } finally {
            stretched.fill(0)
        }
    }

    private fun wrapWithPin(priv: ByteArray, pin: CharArray): ByteArray {
        if (pin.isEmpty()) throw IOException("Empty PIN")
        val salt = VaultKeyCodec.randomBytes(VaultKeyCodec.SALT_BYTES)
        val iterations = pinIterations
        val header = blobHeader(TYPE_PIN, iterations, salt)
        val key = pinKey(pin, salt, iterations, create = true) ?: throw IOException("Pepper key unavailable")
        try {
            return header + VaultKeyCodec.aesGcmEncrypt(key, priv, header)
        } finally {
            key.fill(0)
        }
    }

    /** Null when the PIN does not open the blob. */
    private fun unwrapPin(blob: ByteArray, pin: CharArray): ByteArray? {
        val parsed = parseBlob(blob, TYPE_PIN) ?: throw IOException("Corrupt PIN blob")
        val key = pinKey(pin, parsed.salt!!, parsed.iterations, create = false)
            ?: throw IOException("Pepper key missing")
        return try {
            VaultKeyCodec.aesGcmDecrypt(key, parsed.iv + parsed.ct, parsed.header)
        } catch (_: IOException) {
            null
        } finally {
            key.fill(0)
        }
    }

    private fun wrapWithDevice(priv: ByteArray): ByteArray {
        val header = blobHeader(TYPE_DEVICE)
        val cipher = keyStore.deviceEncryptCipher()
        cipher.updateAAD(header)
        val ct = cipher.doFinal(priv)
        val iv = cipher.iv ?: throw IOException("No IV")
        if (iv.size != IV_LEN) throw IOException("Unexpected IV length")
        return header + iv + ct
    }

    private fun unwrapDevice(blob: ByteArray): ByteArray {
        val parsed = parseBlob(blob, TYPE_DEVICE) ?: throw IOException("Corrupt device blob")
        val cipher = keyStore.deviceDecryptCipher(parsed.iv) ?: throw IOException("Device wrap key missing")
        cipher.updateAAD(parsed.header)
        return cipher.doFinal(parsed.ct)
    }
}
