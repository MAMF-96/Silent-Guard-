package com.example.ui.screens

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.datastore.UserSettings
import com.example.security.AppSecurityManager
import com.example.security.PinResult
import com.example.ui.theme.onColorFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DecimalFormat

@Composable
fun CalculatorDisguiseScreen(
    userSettings: UserSettings,
    onSecretUnlock: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    // Calculator states
    var displayValue by remember { mutableStateOf("0") }
    var expressionHistory by remember { mutableStateOf("") }
    var previousValue by remember { mutableStateOf<Double?>(null) }
    var pendingOperator by remember { mutableStateOf<String?>(null) }
    var isNewEntry by remember { mutableStateOf(true) }

    // Secret PIN buffer tracking sequential digit presses
    var digitBuffer by remember { mutableStateOf("") }

    // Intercept back button to prevent accidental app exit loop
    BackHandler {
        val activity = context as? android.app.Activity
        activity?.finish()
    }

    val decimalFormat = remember { DecimalFormat("#,###.########") }

    val scope = rememberCoroutineScope()
    var isCheckingPin by remember { mutableStateOf(false) }

    /**
     * S3: the PIN is only evaluated on an explicit "=" press of exactly the digits typed
     * (no sliding window). Failures and lockout are tracked persistently by AppSecurityManager;
     * when locked out the calculator simply behaves as a calculator.
     */
    fun checkSecretPin(enteredDigits: String) {
        if (!AppSecurityManager.hasPinConfigured(context)) {
            // Failsafe: if no security PIN configured, unlock immediately to never trap user
            onSecretUnlock()
            return
        }
        if (isCheckingPin) return
        isCheckingPin = true
        val chars = enteredDigits.toCharArray()
        scope.launch {
            val outcome = withContext(Dispatchers.Default) {
                try {
                    AppSecurityManager.evaluatePinEntry(context, chars)
                } finally {
                    chars.fill('\u0000')
                }
            }
            isCheckingPin = false
            when (outcome) {
                is PinResult.Unlocked,
                PinResult.PanicWiped -> onSecretUnlock()
                is PinResult.Failed,
                is PinResult.LockedOut -> Unit
            }
        }
    }

    fun onDigit(d: String) {
        digitBuffer += d
        if (digitBuffer.length > 16) {
            digitBuffer = digitBuffer.takeLast(16)
        }

        if (isNewEntry) {
            displayValue = d
            isNewEntry = false
        } else {
            if (displayValue == "0" && d == "0") {
                displayValue = "00"
            } else if (displayValue.startsWith("0") && !displayValue.contains(".") && d == "0" && displayValue.length < 8) {
                displayValue += "0"
            } else if (displayValue == "0" && d != "0") {
                displayValue = d
            } else if (displayValue.length < 12) {
                displayValue += d
            }
        }

    }

    fun onDot() {
        digitBuffer = ""
        if (isNewEntry) {
            displayValue = "0."
            isNewEntry = false
        } else if (!displayValue.contains(".")) {
            displayValue += "."
        }
    }

    fun onClear() {
        displayValue = "0"
        expressionHistory = ""
        previousValue = null
        pendingOperator = null
        isNewEntry = true
        digitBuffer = ""
    }

    fun onOperator(op: String) {
        val current = displayValue.toDoubleOrNull() ?: 0.0
        if (previousValue != null && pendingOperator != null && !isNewEntry) {
            val res = when (pendingOperator) {
                "+" -> previousValue!! + current
                "-" -> previousValue!! - current
                "×" -> previousValue!! * current
                "÷" -> if (current != 0.0) previousValue!! / current else 0.0
                else -> current
            }
            previousValue = res
            displayValue = decimalFormat.format(res)
        } else {
            previousValue = current
        }
        pendingOperator = op
        expressionHistory = "${decimalFormat.format(previousValue)} $op"
        isNewEntry = true
        digitBuffer = ""
    }

    fun onEquals() {
        // Secret PIN: "=" pressed right after typing 4-12 digits with no pending operation.
        if (previousValue == null && pendingOperator == null && AppSecurityManager.isValidPinFormat(digitBuffer)) {
            val candidate = digitBuffer
            digitBuffer = ""
            isNewEntry = true
            checkSecretPin(candidate)
            return
        }

        // Standard calculator evaluation
        val current = displayValue.toDoubleOrNull() ?: 0.0
        if (previousValue != null && pendingOperator != null) {
            val result = when (pendingOperator) {
                "+" -> previousValue!! + current
                "-" -> previousValue!! - current
                "×" -> previousValue!! * current
                "÷" -> if (current != 0.0) previousValue!! / current else Double.NaN
                else -> current
            }
            expressionHistory = "${decimalFormat.format(previousValue)} $pendingOperator ${decimalFormat.format(current)} ="
            displayValue = if (result.isNaN()) "Error" else decimalFormat.format(result)
            previousValue = null
            pendingOperator = null
            isNewEntry = true
            digitBuffer = ""
        }
    }

    fun onToggleSign() {
        digitBuffer = ""
        val current = displayValue.toDoubleOrNull() ?: return
        displayValue = decimalFormat.format(-current)
    }

    fun onPercent() {
        digitBuffer = ""
        val current = displayValue.toDoubleOrNull() ?: return
        displayValue = decimalFormat.format(current / 100.0)
        isNewEntry = true
    }

    // A calculator reads left to right in every locale, including its keypad.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF17181A))
            .padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Discreet Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .padding(top = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val hasRealPin = remember(userSettings.pinCodeHash) { AppSecurityManager.hasPinConfigured(context) }
            Text(
                text = stringResource(R.string.lock_calc_title),
                color = Color(0xFF8A90A0),
                fontSize = 14.sp,
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                // Only clickable while no PIN exists, so it is not a dead focus stop otherwise.
                modifier = if (!hasRealPin) {
                    Modifier
                        .minimumInteractiveComponentSize()
                        .clickable(role = Role.Button) { onSecretUnlock() }
                } else Modifier
            )
            Text(
                text = stringResource(R.string.lock_calc_deg),
                color = Color(0xFF8A90A0),
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        // Display Section
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.End
        ) {
            Text(
                text = expressionHistory,
                color = Color(0xFF7E8492),
                fontSize = 20.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = displayValue,
                color = Color.White,
                fontSize = if (displayValue.length > 9) 36.sp else 48.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Light,
                maxLines = 1,
                textAlign = TextAlign.End,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .testTag("calculator_display")
            )
        }

        // Keypad Grid (Standard 4x5 layout)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val row1 = listOf("C" to ActionType.FUNCTION, "±" to ActionType.FUNCTION, "%" to ActionType.FUNCTION, "÷" to ActionType.OPERATOR)
            val row2 = listOf("7" to ActionType.DIGIT, "8" to ActionType.DIGIT, "9" to ActionType.DIGIT, "×" to ActionType.OPERATOR)
            val row3 = listOf("4" to ActionType.DIGIT, "5" to ActionType.DIGIT, "6" to ActionType.DIGIT, "-" to ActionType.OPERATOR)
            val row4 = listOf("1" to ActionType.DIGIT, "2" to ActionType.DIGIT, "3" to ActionType.DIGIT, "+" to ActionType.OPERATOR)
            val row5 = listOf("0" to ActionType.DIGIT, "." to ActionType.DIGIT, "=" to ActionType.EQUALS)

            KeypadRow(row1, onClick = { label ->
                when (label) {
                    "C" -> onClear()
                    "±" -> onToggleSign()
                    "%" -> onPercent()
                    "÷" -> onOperator("÷")
                }
            })

            KeypadRow(row2, onClick = { label ->
                if (label == "×") onOperator("×") else onDigit(label)
            })

            KeypadRow(row3, onClick = { label ->
                if (label == "-") onOperator("-") else onDigit(label)
            })

            KeypadRow(row4, onClick = { label ->
                if (label == "+") onOperator("+") else onDigit(label)
            })

            // Bottom row with wide 0 or 3 keys
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                CalculatorButton(
                    text = "0",
                    type = ActionType.DIGIT,
                    modifier = Modifier.weight(2f),
                    onClick = { onDigit("0") }
                )
                CalculatorButton(
                    text = ".",
                    type = ActionType.DIGIT,
                    modifier = Modifier.weight(1f),
                    onClick = { onDot() }
                )
                CalculatorButton(
                    text = "=",
                    type = ActionType.EQUALS,
                    modifier = Modifier.weight(1f),
                    onClick = { onEquals() }
                )
            }
        }
    }
    }
}

private enum class ActionType {
    DIGIT,
    OPERATOR,
    FUNCTION,
    EQUALS
}

@Composable
private fun KeypadRow(
    items: List<Pair<String, ActionType>>,
    onClick: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        items.forEach { (label, type) ->
            CalculatorButton(
                text = label,
                type = type,
                modifier = Modifier.weight(1f),
                onClick = { onClick(label) }
            )
        }
    }
}

@Composable
private fun CalculatorButton(
    text: String,
    type: ActionType,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bgColor = when (type) {
        ActionType.DIGIT -> Color(0xFF2A2D32)
        ActionType.FUNCTION -> Color(0xFF3E434D)
        ActionType.OPERATOR -> Color(0xFFFF9F0A)
        ActionType.EQUALS -> Color(0xFFFF9F0A)
    }

    val textColor = when (type) {
        ActionType.OPERATOR, ActionType.EQUALS -> onColorFor(bgColor)
        // Neutral stock-calculator grey: the disguise must not carry the app's accent colours.
        ActionType.FUNCTION -> Color(0xFFE3E5E8)
        ActionType.DIGIT -> Color.White
    }

    // Spoken names for symbol keys; digits are read from their text.
    val spokenName = when (text) {
        "C" -> R.string.lock_calc_clear
        "±" -> R.string.lock_calc_sign
        "%" -> R.string.lock_calc_percent
        "÷" -> R.string.lock_calc_divide
        "×" -> R.string.lock_calc_multiply
        "-" -> R.string.lock_calc_minus
        "+" -> R.string.lock_calc_plus
        "." -> R.string.lock_calc_dot
        "=" -> R.string.lock_calc_equals
        else -> null
    }?.let { stringResource(it) }

    Box(
        modifier = modifier
            .heightIn(min = 72.dp)
            .clip(RoundedCornerShape(36.dp))
            .background(bgColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(),
                role = Role.Button
            ) { onClick() }
            .semantics { if (spokenName != null) contentDescription = spokenName }
            .testTag("calc_key_$text"),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 26.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = FontFamily.SansSerif,
            modifier = if (spokenName != null) Modifier.clearAndSetSemantics {} else Modifier
        )
    }
}
