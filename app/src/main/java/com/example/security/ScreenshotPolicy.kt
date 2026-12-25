package com.example.security

import android.content.Context
import android.view.Window
import android.view.WindowManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether the app may be captured in screenshots, screen recordings and the recents preview.
 * Blocked by default (FLAG_SECURE). The switch is hidden in About: tap the version 7 times,
 * then confirm with the real PIN if one is set.
 */
object ScreenshotPolicy {
    private const val PREFS = "screen_policy"
    private const val KEY_ALLOWED = "allow_screenshots"

    private val _allowed = MutableStateFlow(false)
    val allowed: StateFlow<Boolean> = _allowed.asStateFlow()

    @Volatile
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        _allowed.value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ALLOWED, false)
        loaded = true
    }

    fun setAllowed(context: Context, allowed: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ALLOWED, allowed).apply()
        _allowed.value = allowed
    }

    /** Screenshots are never allowed during a decoy session. */
    fun applyTo(window: Window, allowed: Boolean, decoy: Boolean) {
        if (allowed && !decoy) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}
