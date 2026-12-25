package com.example.ui.screens

import android.app.Activity
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.example.ui.theme.monoFont
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.datastore.UserSettings
import com.example.security.AppSecurityManager
import com.example.security.PinResult
import com.example.ui.components.PinStatusMessage
import com.example.ui.components.formatLockoutRemaining
import com.example.ui.components.ambientBackground
import com.example.ui.components.rememberReducedMotion
import com.example.ui.theme.LocalCustomTheme
import com.example.ui.theme.semantic
import com.example.ui.theme.LocalGlass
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

    val retryError = stringResource(R.string.lock_incorrect_retry)
    val enterPinError = stringResource(R.string.lock_enter_pin_error)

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
                context.resources.getQuantityString(R.plurals.lock_incorrect_attempts_left, left, left)
            } else {
                retryError
            }
        }
    }

    fun submitPin() {
        if (isVerifying || isLockedOut) return
        val candidate = enteredPin
        if (candidate.length < AppSecurityManager.MIN_PIN_LENGTH) {
            errorMessage = enterPinError
            return
        }
        if (!AppSecurityManager.hasPinConfigured(context)) {
            // No PIN configured at all: nothing to protect.
            AppSecurityManager.unlock()
            onUnlockSuccess()
            return
        }
        isVerifying = true
        val chars = candidate.toCharArray()
        enteredPin = ""
        scope.launch {
            val outcome = withContext(Dispatchers.Default) {
                try {
                    AppSecurityManager.evaluatePinEntry(context, chars)
                } finally {
                    chars.fill('\u0000')
                }
            }
            isVerifying = false
            when (outcome) {
                is PinResult.Unlocked,
                PinResult.PanicWiped -> onUnlockSuccess()
                is PinResult.LockedOut -> {
                    lockoutRemainingMs = outcome.remainingMs
                }
                is PinResult.Failed -> handleIncorrectPin()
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

    val dangerColor = MaterialTheme.semantic.danger
    val reducedMotion = rememberReducedMotion()
    val shake = remember { Animatable(0f) }
    LaunchedEffect(errorMessage) {
        shake.snapTo(0f)
        if (errorMessage != null && !reducedMotion) {
            for (x in listOf(10f, -8f, 6f, -4f, 0f)) {
                shake.animateTo(x, tween(50))
            }
        }
    }

    val glass = LocalGlass.current
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .ambientBackground()
    ) {
        val viewportHeight = maxHeight
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = viewportHeight)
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
                        .size(72.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(theme.primary.copy(alpha = 0.26f), theme.primary.copy(alpha = 0.08f))
                            )
                        )
                        .border(1.dp, theme.primary.copy(alpha = 0.5f), RoundedCornerShape(22.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (customLockBitmap != null) {
                        androidx.compose.foundation.Image(
                            bitmap = customLockBitmap.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(16.dp))
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = null,
                            tint = theme.primary,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                // In mask/disguise mode the lock screen must not announce a security app.
                val maskMode = userSettings.customMaskName.isNotBlank() || userSettings.activeLauncherAlias != "DEFAULT"
                Text(
                    text = if (maskMode) userSettings.customMaskName.uppercase() else stringResource(R.string.lock_brand),
                    color = theme.textPrimary,
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() }
                )

                Text(
                    text = stringResource(if (maskMode) R.string.lock_subtitle_masked else R.string.lock_subtitle),
                    color = theme.textSecondary,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(16.dp))

                // PIN Indicator Dots: a single node for screen readers. Digits always run left to right.
                val dotCount = maxOf(AppSecurityManager.MIN_PIN_LENGTH, enteredPin.length)
                val digitsDescription = stringResource(R.string.lock_digits_entered, enteredPin.length, dotCount)
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(if (dotCount > 8) 8.dp else 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .offset { IntOffset(shake.value.dp.roundToPx(), 0) }
                            .clearAndSetSemantics {
                                contentDescription = digitsDescription
                                liveRegion = LiveRegionMode.Polite
                            }
                    ) {
                        repeat(dotCount) { index ->
                            val isFilled = index < enteredPin.length
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            errorMessage != null -> dangerColor
                                            isFilled -> theme.primary
                                            else -> glass.well
                                        }
                                    )
                                    .border(
                                        1.5.dp,
                                        when {
                                            errorMessage != null -> dangerColor
                                            isFilled -> theme.primary
                                            else -> theme.border
                                        },
                                        CircleShape
                                    )
                            )
                        }
                    }
                }

                val lockoutText = if (isLockedOut) {
                    stringResource(R.string.lock_locked_out, formatLockoutRemaining(lockoutRemainingMs))
                } else null
                // Announce the lockout once, not on every countdown tick.
                val lockoutAnnouncement = remember(isLockedOut) { lockoutText }
                PinStatusMessage(
                    message = lockoutText ?: errorMessage,
                    announcement = if (isLockedOut) lockoutAnnouncement else errorMessage,
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .heightIn(min = 24.dp)
                        .then(if (isLockedOut) Modifier.testTag("pin_lockout_message") else Modifier)
                )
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
                val biometricLabel = stringResource(R.string.lock_biometric)
                val backspaceLabel = stringResource(R.string.lock_backspace)

                // Keypad keeps the standard 1-2-3 order in right-to-left locales.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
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
                                                .background(if (bioActive) theme.primary.copy(alpha = 0.14f) else Color.Transparent)
                                                // Not clickable when hidden, so it is not an unlabeled focus stop.
                                                .then(
                                                    if (bioActive && activity != null) {
                                                        Modifier.clickable(role = Role.Button) {
                                                            AppSecurityManager.authenticateWithBiometrics(
                                                                activity = activity,
                                                                onSuccess = { onUnlockSuccess() },
                                                                onError = { err -> errorMessage = err }
                                                            )
                                                        }
                                                    } else Modifier
                                                )
                                                .testTag("pin_biometric_button"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (bioActive) {
                                                Icon(
                                                    imageVector = Icons.Filled.Fingerprint,
                                                    contentDescription = biometricLabel,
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
                                                .background(glass.fill)
                                                .border(1.dp, glass.borderStrong, CircleShape)
                                                .clickable(role = Role.Button) { onBackspace() }
                                                .testTag("pin_backspace_button"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.Backspace,
                                                contentDescription = backspaceLabel,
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
                                                .background(glass.fill)
                                                .border(1.dp, glass.borderStrong, CircleShape)
                                                .clickable(role = Role.Button) { onDigitPress(key) }
                                                .testTag("pin_key_$key"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = key,
                                                color = theme.textPrimary,
                                                style = MaterialTheme.typography.headlineSmall,
                                                fontFamily = monoFont
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Explicit submit: PINs are 4-12 digits, so nothing is evaluated until the user confirms.
                val submitReady = enteredPin.length >= AppSecurityManager.MIN_PIN_LENGTH && !isLockedOut && !isVerifying
                Box(
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .widthIn(min = 244.dp)
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (submitReady) theme.primary else glass.well)
                        .border(1.dp, if (submitReady) theme.primary else theme.border, RoundedCornerShape(16.dp))
                        .clickable(enabled = !isLockedOut && !isVerifying, role = Role.Button) { submitPin() }
                        .padding(horizontal = 24.dp, vertical = 8.dp)
                        .testTag("pin_submit_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(
                            when {
                                isVerifying -> R.string.lock_verifying
                                isLockedOut -> R.string.lock_locked
                                else -> R.string.lock_unlock
                            }
                        ),
                        color = if (submitReady) MaterialTheme.semantic.onAccent else theme.textMuted,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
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
                        text = stringResource(R.string.lock_exit),
                        color = theme.textMuted,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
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
