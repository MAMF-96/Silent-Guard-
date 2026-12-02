package com.example.ui.screens

import android.app.Activity
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.datastore.UserSettings
import com.example.security.AppSecurityManager
import com.example.ui.theme.LocalCustomTheme
import com.example.ui.components.formatLockoutRemaining
import com.example.ui.theme.RedEmergency
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AppLockScreen(
    userSettings: UserSettings,
    onUnlockSuccess: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val theme = LocalCustomTheme.current
    val activity = context as? Activity

    // Intercept back button to cleanly close the app without prompt loops
    BackHandler {
        AppSecurityManager.cancelAuthentication()
        activity?.finish()
    }

    val scope = rememberCoroutineScope()
    var enteredPin by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isVerifying by remember { mutableStateOf(false) }
    var showFakeCrashDialog by remember { mutableStateOf(false) }
    // S3: failures and lockout are persisted by AppSecurityManager (survive restarts).
    var lockoutRemainingMs by remember { mutableLongStateOf(AppSecurityManager.getLockoutRemainingMs(context)) }
    val isBiometricAvailable by AppSecurityManager.isBiometricAvailable.collectAsState()
    // S2: biometric only when enabled in app settings AND strong biometric hardware is ready.
    val biometricAllowed = userSettings.biometricUnlockEnabled && isBiometricAvailable

    LaunchedEffect(lockoutRemainingMs > 0L) {
        while (lockoutRemainingMs > 0L) {
            delay(1000L)
            lockoutRemainingMs = AppSecurityManager.getLockoutRemainingMs(context)
        }
    }
    val isLockedOut = lockoutRemainingMs > 0L

    // Trigger biometric check on attach only if activity is actively resumed and not closing
    val componentActivity = context as? androidx.activity.ComponentActivity
    LaunchedEffect(Unit) {
        AppSecurityManager.checkBiometricAvailability(context)
        if (userSettings.biometricUnlockEnabled &&
            AppSecurityManager.isBiometricAvailable.value &&
            componentActivity != null && !componentActivity.isFinishing && !componentActivity.isDestroyed
        ) {
            if (componentActivity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
                AppSecurityManager.authenticateWithBiometrics(
                    activity = componentActivity,
                    onSuccess = { onUnlockSuccess() },
                    onError = { /* Wait for user PIN or tap */ }
                )
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            AppSecurityManager.cancelAuthentication()
        }
    }

    val storedHash = remember(userSettings.pinCodeHash) {
        if (userSettings.pinCodeHash.isNotBlank()) {
            userSettings.pinCodeHash
        } else {
            AppSecurityManager.getCachedPinHash(context)
        }
    }

    val activeHash = if (storedHash.isNotBlank()) storedHash else AppSecurityManager.getCachedPinHash(context)

    fun handleIncorrectPin() {
        enteredPin = ""
        lockoutRemainingMs = AppSecurityManager.getLockoutRemainingMs(context)
        val failures = AppSecurityManager.getFailedAttemptCount(context)
        if (userSettings.fakeCrashOnWrongPin && failures >= 2 && lockoutRemainingMs == 0L) {
            showFakeCrashDialog = true
            errorMessage = null
        } else if (lockoutRemainingMs > 0L) {
            errorMessage = null
        } else {
            val left = AppSecurityManager.FREE_ATTEMPTS - failures
            errorMessage = if (left in 1..2) {
                "Incorrect PIN. $left attempt(s) before lockout."
            } else {
                "Incorrect PIN. Try again."
            }
        }
    }

    fun submitPin() {
        if (isVerifying || isLockedOut) return
        val candidate = enteredPin
        if (candidate.length < AppSecurityManager.MIN_PIN_LENGTH) {
            errorMessage = "Enter your 4-8 digit PIN."
            return
        }
        val hasAnyPin = activeHash.isNotBlank() ||
            AppSecurityManager.getCachedDecoyPinHash(context).isNotBlank() ||
            AppSecurityManager.getCachedPanicPinHash(context).isNotBlank()
        if (!hasAnyPin) {
            // No PIN configured at all: nothing to protect.
            AppSecurityManager.unlock()
            onUnlockSuccess()
            return
        }
        isVerifying = true
        scope.launch {
            val outcome = withContext(Dispatchers.Default) {
                AppSecurityManager.evaluatePinEntry(candidate, activeHash, context)
            }
            isVerifying = false
            when (outcome) {
                AppSecurityManager.UnlockType.REAL_UNLOCKED,
                AppSecurityManager.UnlockType.DECOY_UNLOCKED,
                AppSecurityManager.UnlockType.PANIC_WIPE_TRIGGERED -> {
                    enteredPin = ""
                    onUnlockSuccess()
                }
                AppSecurityManager.UnlockType.LOCKED_OUT -> {
                    enteredPin = ""
                    lockoutRemainingMs = AppSecurityManager.getLockoutRemainingMs(context)
                }
                AppSecurityManager.UnlockType.FAILED -> handleIncorrectPin()
            }
        }
    }

    fun onDigitPress(digit: String) {
        if (isVerifying || isLockedOut) return
        errorMessage = null
        if (enteredPin.length < AppSecurityManager.MAX_PIN_LENGTH) {
            enteredPin += digit
        }
    }

    fun onBackspace() {
        if (isVerifying) return
        if (enteredPin.isNotEmpty()) {
            enteredPin = enteredPin.dropLast(1)
            errorMessage = null
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(theme.background)
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Top Brand & Lock Icon
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(top = 24.dp)
        ) {
            val customLockBitmap = remember(userSettings.customIconPath) {
                if (userSettings.customIconPath.isNotBlank()) {
                    com.example.stealth.CustomShortcutManager.loadCustomIconFromDisk(userSettings.customIconPath)
                } else null
            }

            Box(
                modifier = Modifier
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(theme.primary.copy(alpha = 0.15f))
                    .border(1.5.dp, theme.primary, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (customLockBitmap != null) {
                    androidx.compose.foundation.Image(
                        bitmap = customLockBitmap.asImageBitmap(),
                        contentDescription = "App Icon",
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = "App Locked",
                        tint = theme.primary,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }

            Text(
                text = userSettings.customMaskName.ifBlank { "SILENT GUARD" }.uppercase(),
                color = theme.textPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 2.sp
            )

            Text(
                text = "SECURITY LOCK ACTIVE • ENTER PIN",
                color = theme.textMuted,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.sp
            )

            Spacer(modifier = Modifier.height(16.dp))

            // PIN Indicator Dots
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val dotCount = maxOf(AppSecurityManager.MIN_PIN_LENGTH, enteredPin.length)
                repeat(dotCount) { index ->
                    val isFilled = index < enteredPin.length
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    errorMessage != null -> RedEmergency
                                    isFilled -> theme.primary
                                    else -> theme.surfaceElevated
                                }
                            )
                            .border(
                                1.5.dp,
                                when {
                                    errorMessage != null -> RedEmergency
                                    isFilled -> theme.primary
                                    else -> theme.border
                                },
                                CircleShape
                            )
                    )
                }
            }

            AnimatedVisibility(visible = isLockedOut) {
                Text(
                    text = "Too many attempts. Try again in ${formatLockoutRemaining(lockoutRemainingMs)}",
                    color = RedEmergency,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .testTag("pin_lockout_message")
                )
            }

            AnimatedVisibility(visible = errorMessage != null && !isLockedOut) {
                Text(
                    text = errorMessage ?: "",
                    color = RedEmergency,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }

        // Numeric Keypad Grid
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(bottom = 16.dp)
        ) {
            val keyRows = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf("BIOMETRIC", "0", "BACK")
            )

            keyRows.forEach { row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    row.forEach { key ->
                        when (key) {
                            "BIOMETRIC" -> {
                                val bioActive = biometricAllowed
                                Box(
                                    modifier = Modifier
                                        .size(68.dp)
                                        .clip(CircleShape)
                                        .background(if (bioActive) theme.surfaceElevated else Color.Transparent)
                                        .clickable(enabled = bioActive && activity != null) {
                                            if (activity != null) {
                                                AppSecurityManager.authenticateWithBiometrics(
                                                    activity = activity,
                                                    onSuccess = { onUnlockSuccess() },
                                                    onError = { err -> errorMessage = err }
                                                )
                                            }
                                        }
                                        .testTag("pin_biometric_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (bioActive) {
                                        Icon(
                                            imageVector = Icons.Filled.Fingerprint,
                                            contentDescription = "Biometric Unlock",
                                            tint = theme.primary,
                                            modifier = Modifier.size(30.dp)
                                        )
                                    }
                                }
                            }
                            "BACK" -> {
                                Box(
                                    modifier = Modifier
                                        .size(68.dp)
                                        .clip(CircleShape)
                                        .background(theme.surfaceElevated)
                                        .clickable { onBackspace() }
                                        .testTag("pin_backspace_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Backspace,
                                        contentDescription = "Backspace",
                                        tint = theme.textSecondary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            else -> {
                                Box(
                                    modifier = Modifier
                                        .size(68.dp)
                                        .clip(CircleShape)
                                        .background(theme.surfaceElevated)
                                        .border(1.dp, theme.border, CircleShape)
                                        .clickable { onDigitPress(key) }
                                        .testTag("pin_key_$key"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = key,
                                        color = theme.textPrimary,
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Explicit submit: PINs are 4-8 digits, so nothing is evaluated until the user confirms.
            Box(
                modifier = Modifier
                    .padding(top = 4.dp)
                    .width(244.dp)
                    .height(52.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(
                        if (enteredPin.length >= AppSecurityManager.MIN_PIN_LENGTH && !isLockedOut && !isVerifying) {
                            theme.primary
                        } else {
                            theme.surfaceElevated
                        }
                    )
                    .clickable(enabled = !isLockedOut && !isVerifying) { submitPin() }
                    .testTag("pin_submit_button"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = when {
                        isVerifying -> "VERIFYING..."
                        isLockedOut -> "LOCKED"
                        else -> "UNLOCK"
                    },
                    color = if (enteredPin.length >= AppSecurityManager.MIN_PIN_LENGTH && !isLockedOut && !isVerifying) {
                        if (theme.isDark) Color(0xFF0A0E17) else Color.White
                    } else {
                        theme.textMuted
                    },
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 2.sp
                )
            }

            // Exit Application Button
            TextButton(
                onClick = {
                    AppSecurityManager.cancelAuthentication()
                    activity?.finish()
                },
                modifier = Modifier
                    .padding(top = 8.dp)
                    .testTag("lock_screen_exit_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = null,
                    tint = theme.textMuted,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "EXIT APPLICATION",
                    color = theme.textMuted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }

    if (showFakeCrashDialog) {
        FakeCrashDialog(
            onDismissRecovery = {
                // S3: the secret long-press only closes the dialog; it never resets the failure counter.
                showFakeCrashDialog = false
                lockoutRemainingMs = AppSecurityManager.getLockoutRemainingMs(context)
            }
        )
    }
}
