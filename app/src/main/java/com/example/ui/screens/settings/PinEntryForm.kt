package com.example.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.security.AppSecurityManager
import com.example.security.VerifiedPin
import com.example.ui.components.PinGateRequest
import com.example.ui.components.RealPinConfirmDialog

/**
 * Holds a pending "re-enter your real PIN" request. Call [require] to run an action after the
 * current real PIN was verified; without a real PIN the action runs immediately.
 */
internal class PinGate(private val state: MutableState<PinGateRequest?>, private val hasRealPin: Boolean) {
    fun require(title: String, description: String, action: (VerifiedPin) -> Unit) {
        if (!hasRealPin) action(VerifiedPin.NotRequired) else state.value = PinGateRequest(title, description, action)
    }
}

@Composable
internal fun rememberPinGate(hasRealPin: Boolean): PinGate {
    val state = remember { mutableStateOf<PinGateRequest?>(null) }
    state.value?.let { request ->
        RealPinConfirmDialog(request = request, onDismiss = { state.value = null })
    }
    return remember(hasRealPin) { PinGate(state, hasRealPin) }
}

private fun digitsOnly(value: String): Boolean =
    value.length <= AppSecurityManager.MAX_PIN_LENGTH && value.all { it in '0'..'9' }

/**
 * New-PIN form with optional confirmation field. Validation messages are a polite live region
 * and also marked as a field error (not by colour alone).
 */
@Composable
internal fun PinEntryForm(
    title: String,
    requireConfirm: Boolean,
    saveLabel: String,
    onCancel: () -> Unit,
    onSave: (String) -> Unit,
    testTagPrefix: String,
    accent: Color = MaterialTheme.colorScheme.primary
) {
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    val formatError = stringResource(R.string.settings_pin_format_error, AppSecurityManager.MIN_PIN_LENGTH, AppSecurityManager.MAX_PIN_LENGTH)
    val mismatchError = stringResource(R.string.settings_pin_mismatch)
    val lengthHint = stringResource(R.string.settings_pin_length_hint, AppSecurityManager.MIN_PIN_LENGTH, AppSecurityManager.MAX_PIN_LENGTH)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingLabel(title)
        OutlinedTextField(
            value = pin,
            onValueChange = { if (digitsOnly(it)) { pin = it; errorText = null } },
            label = { Text(stringResource(R.string.settings_pin_new_label)) },
            supportingText = { Text(lengthHint) },
            isError = errorText != null,
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.fillMaxWidth().testTag("${testTagPrefix}_input")
        )
        if (requireConfirm) {
            OutlinedTextField(
                value = confirm,
                onValueChange = { if (digitsOnly(it)) { confirm = it; errorText = null } },
                label = { Text(stringResource(R.string.settings_pin_confirm_label)) },
                isError = errorText != null,
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth().testTag("${testTagPrefix}_confirm_input")
            )
        }
        errorText?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics {
                    liveRegion = LiveRegionMode.Assertive
                    error(message)
                }
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onCancel,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) { Text(stringResource(R.string.settings_cancel)) }
            Button(
                onClick = {
                    when {
                        !AppSecurityManager.isValidPinFormat(pin) -> errorText = formatError
                        requireConfirm && pin != confirm -> errorText = mismatchError
                        else -> {
                            onSave(pin)
                            pin = ""
                            confirm = ""
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = com.example.ui.theme.onColorFor(accent)),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("${testTagPrefix}_save")
            ) { Text(saveLabel) }
        }
    }
}
