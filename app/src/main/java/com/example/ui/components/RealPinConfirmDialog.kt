package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.security.AppSecurityManager
import com.example.security.VerifiedPin
import com.example.ui.theme.LocalCustomTheme
import com.example.ui.theme.LocalGlass
import com.example.ui.theme.semantic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A pending sensitive action waiting for the current REAL PIN. Receives an opaque single-use proof, never the PIN. */
class PinGateRequest(
    val title: String,
    val description: String,
    val onVerified: (verified: VerifiedPin) -> Unit
)

/** Formats a lockout duration as m:ss. */
fun formatLockoutRemaining(ms: Long): String {
    val totalSeconds = ((ms + 999L) / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "%d:%02d".format(minutes, seconds)
}

/**
 * Asks for the current REAL app PIN before a sensitive security change.
 * Verification uses [AppSecurityManager.verifyCurrentRealPin] (decoy/panic PINs never pass,
 * failures feed the persistent lockout).
 */
@Composable
fun RealPinConfirmDialog(
    request: PinGateRequest,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val theme = LocalCustomTheme.current
    val scope = rememberCoroutineScope()

    var pinInput by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var isVerifying by remember { mutableStateOf(false) }
    var lockoutRemainingMs by remember { mutableLongStateOf(AppSecurityManager.getLockoutRemainingMs(context)) }

    // Live countdown while locked out.
    LaunchedEffect(lockoutRemainingMs > 0L) {
        while (lockoutRemainingMs > 0L) {
            delay(1000L)
            lockoutRemainingMs = AppSecurityManager.getLockoutRemainingMs(context)
        }
    }

    val isLockedOut = lockoutRemainingMs > 0L
    val formatError = stringResource(R.string.comp_pin_format_error)
    val incorrectError = stringResource(R.string.comp_pin_incorrect)

    fun submit() {
        if (isVerifying || isLockedOut) return
        if (!AppSecurityManager.isValidPinFormat(pinInput)) {
            errorText = formatError
            return
        }
        isVerifying = true
        errorText = null
        val candidate = pinInput.toCharArray()
        pinInput = ""
        scope.launch {
            val verified = withContext(Dispatchers.Default) {
                try {
                    AppSecurityManager.verifyCurrentRealPin(context, candidate)
                } finally {
                    candidate.fill('\u0000')
                }
            }
            isVerifying = false
            if (verified != null) {
                errorText = null
                request.onVerified(verified)
                onDismiss()
            } else {
                pinInput = ""
                lockoutRemainingMs = AppSecurityManager.getLockoutRemainingMs(context)
                errorText = if (lockoutRemainingMs > 0L) null else incorrectError
            }
        }
    }

    Dialog(onDismissRequest = { if (!isVerifying) onDismiss() }) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(theme.surfaceElevated)
                .border(1.dp, LocalGlass.current.borderStrong, RoundedCornerShape(24.dp))
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    text = request.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = theme.textPrimary,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    text = request.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = theme.textSecondary
                )
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = {
                        if (it.length <= AppSecurityManager.MAX_PIN_LENGTH && it.all { c -> c.isDigit() }) {
                            pinInput = it
                            errorText = null
                        }
                    },
                    enabled = !isLockedOut && !isVerifying,
                    isError = errorText != null,
                    label = { Text(stringResource(R.string.comp_pin_field_label)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = theme.primary,
                        unfocusedBorderColor = theme.border,
                        focusedTextColor = theme.textPrimary,
                        unfocusedTextColor = theme.textPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("real_pin_confirm_input")
                )
                val message = when {
                    isLockedOut -> stringResource(
                        R.string.comp_pin_locked,
                        formatLockoutRemaining(lockoutRemainingMs)
                    )
                    isVerifying -> stringResource(R.string.comp_pin_verifying)
                    else -> errorText
                }
                // Announce the lockout once, not on every countdown tick.
                val lockAnnouncement = remember(isLockedOut) { if (isLockedOut) message else null }
                PinStatusMessage(
                    message = message,
                    isError = !isVerifying,
                    announcement = if (isLockedOut) lockAnnouncement else message
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Button(
                        onClick = { if (!isVerifying) onDismiss() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.Transparent,
                            contentColor = theme.textSecondary
                        )
                    ) {
                        Text(stringResource(R.string.comp_cancel))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { submit() },
                        enabled = !isLockedOut && !isVerifying,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = theme.primary,
                            contentColor = MaterialTheme.semantic.onAccent
                        ),
                        modifier = Modifier.testTag("real_pin_confirm_button")
                    ) {
                        Text(stringResource(R.string.comp_confirm), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
