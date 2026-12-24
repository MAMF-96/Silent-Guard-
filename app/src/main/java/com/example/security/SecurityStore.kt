package com.example.security

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64

/** One PIN slot. [role] is null for an unused slot holding a random verifier. */
internal class PinSlot(val role: PinRole?, val hash: PinHash)

/**
 * The full security configuration: always exactly [SLOT_COUNT] PIN slots plus the lock settings.
 * Roles live only inside the sealed blob, so key names reveal nothing.
 */
internal class SecurityRecord(val appLock: AppLock, val slots: List<PinSlot>) {

    fun slot(role: PinRole): PinSlot? = slots.firstOrNull { it.role == role }

    fun toState(): SecurityState = SecurityState(
        appLock = appLock,
        hasRealPin = slot(PinRole.REAL) != null,
        hasDecoyPin = slot(PinRole.DECOY) != null,
        hasPanicPin = slot(PinRole.PANIC) != null
    )

    /** Returns a copy with [role] set to [hash] (or cleared when null) and slots reshuffled. */
    fun withRole(role: PinRole, hash: PinHash?): SecurityRecord {
        val others = slots.filter { it.role != null && it.role != role }
        val used = if (hash != null) others + PinSlot(role, hash) else others
        return SecurityRecord(appLock, normalize(used))
    }

    fun withLock(lock: AppLock): SecurityRecord = SecurityRecord(lock, slots)

    companion object {
        const val SLOT_COUNT = 3

        val EMPTY: SecurityRecord get() = SecurityRecord(AppLock.Disabled, normalize(emptyList()))

        /** Pads with random unused slots and shuffles, so position never reveals the role. */
        fun normalize(used: List<PinSlot>): List<PinSlot> {
            val padded = used.take(SLOT_COUNT).toMutableList()
            while (padded.size < SLOT_COUNT) padded += PinSlot(null, PinHasher.dummy())
            padded.shuffle(java.security.SecureRandom())
            return padded
        }
    }
}

/** Persists [SecurityRecord] as one AES-GCM blob in its own SharedPreferences file. */
internal class SecurityStore(
    private val prefs: () -> SharedPreferences,
    private val keys: () -> PinKeyMaterial
) {

    sealed interface Loaded {
        data class Present(val record: SecurityRecord) : Loaded
        data object Absent : Loaded
        /** A blob exists but cannot be opened. Callers must fail closed. */
        data object Unreadable : Loaded
    }

    companion object {
        private const val TAG = "SecurityStore"
        const val PREFS_NAME = "sg_state"
        private const val KEY_BLOB = "d"
        private const val FORMAT_VERSION = 2

        // Old labelled locations, read once for migration and then removed.
        const val LEGACY_PREFS = "security_fast_cache"
        const val LEGACY_REAL = "pin_code_hash"
        const val LEGACY_DECOY = "decoy_pin_code_hash"
        const val LEGACY_PANIC = "panic_pin_code_hash"
        const val LEGACY_LOCK = "app_lock_enabled"
        const val LEGACY_VAULT_ONLY = "lock_vault_only"
        const val LEGACY_BIOMETRIC = "biometric_unlock_enabled"
        val LEGACY_KEYS = listOf(LEGACY_REAL, LEGACY_DECOY, LEGACY_PANIC, LEGACY_LOCK, LEGACY_VAULT_ONLY, LEGACY_BIOMETRIC)

        private val b64e = Base64.getEncoder()
        private val b64d = Base64.getDecoder()

        fun encode(record: SecurityRecord): String {
            val root = JSONObject()
            root.put("v", FORMAT_VERSION)
            val lock = record.appLock
            root.put("l", if (lock is AppLock.Enabled) 1 else 0)
            root.put("b", lock is AppLock.Enabled && lock.biometric)
            root.put("o", lock is AppLock.Enabled && lock.vaultOnly)
            val arr = JSONArray()
            for (slot in record.slots) {
                val o = JSONObject()
                o.put("r", slot.role?.code ?: 0)
                when (val h = slot.hash) {
                    is PinHash.Peppered -> {
                        o.put("k", "p")
                        o.put("a", b64e.encodeToString(h.salt))
                        o.put("i", h.iterations)
                        o.put("h", b64e.encodeToString(h.hash))
                    }
                    is PinHash.LegacyPbkdf2 -> {
                        o.put("k", "l")
                        o.put("h", h.encoded)
                    }
                    is PinHash.LegacySha256 -> {
                        o.put("k", "s")
                        o.put("h", h.hex)
                    }
                }
                arr.put(o)
            }
            root.put("s", arr)
            return root.toString()
        }

        fun decode(json: String): SecurityRecord {
            val root = JSONObject(json)
            require(root.getInt("v") == FORMAT_VERSION) { "Unknown record version" }
            val arr = root.getJSONArray("s")
            val slots = ArrayList<PinSlot>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val role = PinRole.fromCode(o.optInt("r", 0))
                val hash: PinHash = when (o.getString("k")) {
                    "p" -> PinHash.Peppered(
                        b64d.decode(o.getString("a")),
                        o.getInt("i"),
                        b64d.decode(o.getString("h"))
                    )
                    "l" -> PinHash.LegacyPbkdf2(o.getString("h"))
                    "s" -> PinHash.LegacySha256(o.getString("h"))
                    else -> throw IllegalArgumentException("Unknown slot kind")
                }
                slots += PinSlot(role, hash)
            }
            val roles = slots.mapNotNull { it.role }
            require(roles.size == roles.toSet().size) { "Duplicate role" }
            val hasReal = PinRole.REAL in roles
            val lock = if (root.optInt("l", 0) == 1 && hasReal) {
                AppLock.Enabled(biometric = root.optBoolean("b", false), vaultOnly = root.optBoolean("o", false))
            } else {
                AppLock.Disabled
            }
            // Decoy/panic without a real PIN are meaningless; drop them.
            val kept = if (hasReal) slots.filter { it.role != null } else emptyList()
            return SecurityRecord(lock, SecurityRecord.normalize(kept))
        }
    }

    fun load(): Loaded {
        val stored = try {
            prefs().getString(KEY_BLOB, null)
        } catch (e: Exception) {
            Log.e(TAG, "Security record unreadable")
            return Loaded.Unreadable
        }
        if (stored.isNullOrEmpty()) return Loaded.Absent
        return try {
            val plain = keys().open(b64d.decode(stored))
            try {
                Loaded.Present(decode(String(plain, Charsets.UTF_8)))
            } finally {
                plain.fill(0)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Security record could not be opened")
            Loaded.Unreadable
        }
    }

    /** Seals and commits [record], then reads it back. Returns false unless the write is verified. */
    fun save(record: SecurityRecord): Boolean {
        return try {
            val plain = encode(record).toByteArray(Charsets.UTF_8)
            val sealed = try {
                keys().seal(plain)
            } finally {
                plain.fill(0)
            }
            val encoded = b64e.encodeToString(sealed)
            val sp = prefs()
            if (!sp.edit().putString(KEY_BLOB, encoded).commit()) {
                Log.e(TAG, "Security record commit failed")
                return false
            }
            val readBack = sp.getString(KEY_BLOB, null)
            if (readBack != encoded) {
                Log.e(TAG, "Security record read-back mismatch")
                return false
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Security record write failed")
            false
        }
    }

    /** Builds a record from the old labelled SharedPreferences keys, or null when none exist. */
    fun readLegacyFastCache(context: Context): SecurityRecord? = try {
        val sp = context.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
        fromLegacy(
            real = sp.getString(LEGACY_REAL, null),
            decoy = sp.getString(LEGACY_DECOY, null),
            panic = sp.getString(LEGACY_PANIC, null),
            lockEnabled = sp.getBoolean(LEGACY_LOCK, false),
            vaultOnly = sp.getBoolean(LEGACY_VAULT_ONLY, false),
            biometric = sp.getBoolean(LEGACY_BIOMETRIC, false)
        )
    } catch (e: Exception) {
        Log.w(TAG, "Legacy security cache unreadable")
        null
    }

    fun clearLegacyFastCache(context: Context): Boolean = try {
        val editor = context.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE).edit()
        LEGACY_KEYS.forEach { editor.remove(it) }
        editor.commit()
    } catch (e: Exception) {
        false
    }
}

/**
 * Maps old labelled values to a record. A stored real PIN always yields an enabled lock, so a
 * partially written old configuration never silently turns the lock off.
 */
internal fun fromLegacy(
    real: String?,
    decoy: String?,
    panic: String?,
    lockEnabled: Boolean,
    vaultOnly: Boolean,
    biometric: Boolean
): SecurityRecord? {
    val realHash = PinHash.parseLegacy(real) ?: return null
    val used = buildList {
        add(PinSlot(PinRole.REAL, realHash))
        PinHash.parseLegacy(decoy)?.let { add(PinSlot(PinRole.DECOY, it)) }
        PinHash.parseLegacy(panic)?.let { add(PinSlot(PinRole.PANIC, it)) }
    }
    if (!lockEnabled) Log.w("SecurityStore", "Legacy PIN without lock flag; keeping the lock on")
    // Old biometric unlock was not key-bound; it must be enrolled again with a CryptoObject.
    if (biometric) Log.i("SecurityStore", "Legacy biometric unlock needs re-enrollment")
    return SecurityRecord(AppLock.Enabled(biometric = false, vaultOnly = vaultOnly), SecurityRecord.normalize(used))
}
