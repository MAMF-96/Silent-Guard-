package com.example.storage

import android.content.Context

/**
 * Persistent "panic wipe in progress" flag. While set, capture must not start and no vault key
 * may be created. It survives process death so an interrupted wipe resumes on the next launch,
 * and it is cleared only after the wipe has been verified.
 */
object WipeGuard {
    private const val PREFS = "sg_wipe_guard"
    private const val KEY_WIPING = "wiping"

    /** Set only when persisting the flag failed, so this process still honours it. */
    @Volatile
    private var unpersisted = false

    fun isWiping(context: Context): Boolean =
        unpersisted || prefs(context).getBoolean(KEY_WIPING, false)

    /** Sets the flag synchronously. Returns false if it could not be persisted (then held in memory). */
    fun begin(context: Context): Boolean {
        val ok = prefs(context).edit().putBoolean(KEY_WIPING, true).commit()
        if (!ok) unpersisted = true
        return ok
    }

    /** Clears the flag. Call only after the wipe has been verified. */
    fun finish(context: Context): Boolean {
        val ok = prefs(context).edit().putBoolean(KEY_WIPING, false).commit()
        if (ok) unpersisted = false
        return ok
    }

    /** Drops in-memory state (tests). */
    fun resetCacheForTesting() {
        unpersisted = false
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
