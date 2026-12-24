package com.example.security

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.provider.Settings
import android.util.Log

/** Time sources for the lockout. Pluggable for tests. */
interface LockoutClock {
    /** Monotonic time since boot; unaffected by wall-clock changes. */
    fun elapsedRealtime(): Long
    /** Device boot counter, or -1 when unknown. */
    fun bootCount(): Int
    fun wallTimeMs(): Long
}

class SystemLockoutClock(context: Context) : LockoutClock {
    private val appContext = context.applicationContext ?: context
    override fun elapsedRealtime(): Long = SystemClock.elapsedRealtime()
    override fun bootCount(): Int = try {
        Settings.Global.getInt(appContext.contentResolver, Settings.Global.BOOT_COUNT)
    } catch (_: Exception) {
        -1
    }
    override fun wallTimeMs(): Long = System.currentTimeMillis()
}

/**
 * Persistent, escalating failed-PIN lockout.
 *
 * Time served is measured with elapsedRealtime within one boot, so moving the wall clock forward
 * or backward does not shorten it. Across a reboot the time the device was off does not count: the
 * remaining window restarts from the last checkpoint. Fails closed: if the state cannot be read, a
 * base lockout is applied; if a write fails, the in-memory state still enforces it.
 */
class LockoutPolicy(
    private val prefs: () -> SharedPreferences,
    private val clock: LockoutClock
) {

    companion object {
        private const val TAG = "LockoutPolicy"

        /** Wrong PINs tolerated before the first lockout. */
        const val FREE_ATTEMPTS = 5
        const val BASE_LOCKOUT_MS = 30_000L
        const val MAX_LOCKOUT_MS = 15 * 60_000L

        private const val K_FAILURES = "f"
        private const val K_DURATION = "d"
        private const val K_CONSUMED = "c"
        private const val K_ANCHOR_ELAPSED = "ae"
        private const val K_ANCHOR_BOOT = "ab"
        private const val K_ANCHOR_WALL = "aw"

        fun durationForFailures(failures: Int): Long {
            if (failures < FREE_ATTEMPTS) return 0L
            val exponent = (failures - FREE_ATTEMPTS).coerceAtMost(10)
            return (BASE_LOCKOUT_MS shl exponent).coerceAtMost(MAX_LOCKOUT_MS)
        }
    }

    private data class State(
        val failures: Int,
        val durationMs: Long,
        val consumedMs: Long,
        val anchorElapsed: Long,
        val anchorBoot: Int,
        val anchorWall: Long
    )

    private val lock = Any()

    @Volatile
    private var cached: State? = null

    private fun empty(): State = State(0, 0L, 0L, clock.elapsedRealtime(), clock.bootCount(), clock.wallTimeMs())

    private fun current(): State {
        cached?.let { return it }
        val loaded = try {
            val sp = prefs()
            State(
                failures = sp.getInt(K_FAILURES, 0).coerceAtLeast(0),
                durationMs = sp.getLong(K_DURATION, 0L).coerceIn(0L, MAX_LOCKOUT_MS),
                consumedMs = sp.getLong(K_CONSUMED, 0L).coerceAtLeast(0L),
                anchorElapsed = sp.getLong(K_ANCHOR_ELAPSED, 0L),
                anchorBoot = sp.getInt(K_ANCHOR_BOOT, -1),
                anchorWall = sp.getLong(K_ANCHOR_WALL, 0L)
            )
        } catch (e: Exception) {
            Log.w(TAG, "Lockout state unreadable, applying base lockout")
            State(FREE_ATTEMPTS, BASE_LOCKOUT_MS, 0L, clock.elapsedRealtime(), clock.bootCount(), clock.wallTimeMs())
        }
        cached = loaded
        return loaded
    }

    private fun persist(state: State, sync: Boolean): Boolean {
        cached = state
        return try {
            val editor = prefs().edit()
                .putInt(K_FAILURES, state.failures)
                .putLong(K_DURATION, state.durationMs)
                .putLong(K_CONSUMED, state.consumedMs)
                .putLong(K_ANCHOR_ELAPSED, state.anchorElapsed)
                .putInt(K_ANCHOR_BOOT, state.anchorBoot)
                .putLong(K_ANCHOR_WALL, state.anchorWall)
            if (sync) {
                editor.commit()
            } else {
                editor.apply()
                true
            }
        } catch (e: Exception) {
            Log.w(TAG, "Lockout state write failed")
            false
        }
    }

    val failedAttempts: Int get() = synchronized(lock) { current().failures }

    /** Milliseconds until PIN entry is allowed again; 0 when not locked out. */
    fun remainingMs(): Long = synchronized(lock) {
        val s = current()
        if (s.durationMs <= 0L || s.consumedMs >= s.durationMs) return@synchronized 0L
        val now = clock.elapsedRealtime()
        val boot = clock.bootCount()
        val wall = clock.wallTimeMs()
        val bootKnown = boot != -1 && s.anchorBoot != -1
        val sameBoot = if (bootKnown) boot == s.anchorBoot else now >= s.anchorElapsed
        val delta = when {
            !sameBoot -> 0L
            bootKnown -> (now - s.anchorElapsed).coerceAtLeast(0L)
            // Boot counter unavailable: also bound by the wall clock so a missed reboot can't skip time.
            else -> minOf((now - s.anchorElapsed).coerceAtLeast(0L), (wall - s.anchorWall).coerceAtLeast(0L))
        }
        val consumed = (s.consumedMs + delta).coerceAtMost(s.durationMs)
        persist(
            s.copy(consumedMs = consumed, anchorElapsed = now, anchorBoot = boot, anchorWall = wall),
            sync = !sameBoot
        )
        s.durationMs - consumed
    }

    /** Records a wrong PIN and returns the lockout now in force (0 if none). */
    fun registerFailure(): Long = synchronized(lock) {
        val s = current()
        val failures = s.failures + 1
        val duration = durationForFailures(failures)
        persist(
            State(failures, duration, 0L, clock.elapsedRealtime(), clock.bootCount(), clock.wallTimeMs()),
            sync = true
        )
        duration
    }

    /** Clears the counter. Only after a successful credential check. */
    fun reset() {
        synchronized(lock) {
            cached = empty()
            try {
                if (!prefs().edit().clear().commit()) Log.w(TAG, "Lockout reset not persisted")
            } catch (_: Exception) {
                Log.w(TAG, "Lockout reset failed")
            }
        }
    }

    fun attemptsBeforeLockout(): Int = (FREE_ATTEMPTS - failedAttempts).coerceAtLeast(0)
}
