package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.security.PinHasher
import com.example.ui.theme.AmberBright
import com.example.ui.theme.EmeraldDeep
import com.example.ui.theme.EmeraldForest
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MintBright
import com.example.ui.theme.MintPrimary
import kotlinx.coroutines.launch

@Composable
fun AppLockScreen(
    hasPin: Boolean,
    biometricEnabled: Boolean,
    onVerifyPin: suspend (String) -> Boolean,
    onTriggerBiometric: () -> Unit,
    biometricError: String?,
    onUnlockSuccess: () -> Unit
) {
    // Prevent hardware Back from bypassing the lock screen
    BackHandler(enabled = true) {}

    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var enteredPin by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }
    var isVerifying by remember { mutableStateOf(false) }

    LaunchedEffect(biometricEnabled) {
        if (biometricEnabled) {
            onTriggerBiometric()
        }
    }

    fun onDigitPressed(digit: String) {
        if (isVerifying || enteredPin.length >= PinHasher.PIN_LENGTH) return
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        pinError = null
        val updated = enteredPin + digit
        enteredPin = updated
        if (updated.length == PinHasher.PIN_LENGTH) {
            isVerifying = true
            scope.launch {
                val ok = onVerifyPin(updated)
                isVerifying = false
                if (ok) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    enteredPin = ""
                    onUnlockSuccess()
                } else {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    enteredPin = ""
                    pinError = "Incorrect PIN. Try again."
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(EmeraldDeep, EmeraldForest, Color(0xFF041410))
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 440.dp)
                .align(Alignment.Center)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(contentAlignment = Alignment.BottomEnd) {
                    Image(
                        painter = painterResource(id = R.drawable.img_micmint_icon),
                        contentDescription = "MicMint",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                    )
                    Surface(
                        color = MintBright,
                        shape = CircleShape,
                        modifier = Modifier.size(26.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                tint = EmeraldDeep,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = stringResource(R.string.app_lock_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = when {
                        hasPin && biometricEnabled -> "Enter your 4-digit PIN or use Fingerprint / Face"
                        hasPin -> "Enter your 4-digit PIN to unlock"
                        else -> stringResource(R.string.app_lock_subtitle)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.78f),
                    textAlign = TextAlign.Center
                )
            }

            if (hasPin) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    PinDotRow(
                        enteredLength = enteredPin.length,
                        totalLength = PinHasher.PIN_LENGTH,
                        isError = pinError != null
                    )

                    val activeErr = pinError ?: biometricError
                    if (activeErr != null) {
                        Text(
                            text = activeErr,
                            style = MaterialTheme.typography.bodyMedium,
                            color = AmberBright,
                            textAlign = TextAlign.Center
                        )
                    } else {
                        Spacer(modifier = Modifier.height(19.dp))
                    }

                    PinKeypad(
                        onDigit = { onDigitPressed(it) },
                        onBackspace = {
                            if (enteredPin.isNotEmpty() && !isVerifying) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                enteredPin = enteredPin.dropLast(1)
                            }
                        },
                        showBiometricKey = biometricEnabled,
                        onBiometricClick = onTriggerBiometric
                    )
                }
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Surface(
                        color = MintPrimary.copy(alpha = 0.2f),
                        shape = CircleShape,
                        modifier = Modifier.size(104.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Fingerprint,
                                contentDescription = null,
                                tint = MintBright,
                                modifier = Modifier.size(54.dp)
                            )
                        }
                    }

                    if (biometricError != null) {
                        Text(
                            text = biometricError,
                            style = MaterialTheme.typography.bodyMedium,
                            color = AmberBright,
                            textAlign = TextAlign.Center
                        )
                    }

                    Button(
                        onClick = onTriggerBiometric,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MintBright,
                            contentColor = EmeraldDeep
                        ),
                        contentPadding = PaddingValues(vertical = 15.dp, horizontal = 24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("unlock_biometric_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Fingerprint,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.unlock_biometric),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Text(
                text = "Stored privately on-device",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.55f)
            )
        }
    }
}

@Composable
internal fun PinDotRow(
    enteredLength: Int,
    totalLength: Int,
    isError: Boolean,
    darkSurface: Boolean = true
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(totalLength) { idx ->
            val filled = idx < enteredLength
            val fillColor by animateColorAsState(
                targetValue = when {
                    isError -> AmberBright
                    filled && darkSurface -> MintBright
                    filled -> MaterialTheme.colorScheme.primary
                    darkSurface -> Color.White.copy(alpha = 0.16f)
                    else -> MaterialTheme.colorScheme.surfaceVariant
                },
                label = "pinDot"
            )
            val borderColor = when {
                isError -> AmberBright
                darkSurface -> Color.White.copy(alpha = 0.4f)
                else -> MaterialTheme.colorScheme.outline
            }
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(fillColor)
                    .border(1.5.dp, borderColor, CircleShape)
            )
        }
    }
}

@Composable
internal fun PinKeypad(
    onDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    showBiometricKey: Boolean = false,
    onBiometricClick: () -> Unit = {},
    darkSurface: Boolean = true
) {
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9")
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        rows.forEach { rowDigits ->
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                rowDigits.forEach { digit ->
                    KeypadButton(
                        label = digit,
                        darkSurface = darkSurface,
                        onClick = { onDigit(digit) },
                        modifier = Modifier.testTag("pin_key_$digit")
                    )
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showBiometricKey) {
                Surface(
                    onClick = onBiometricClick,
                    shape = CircleShape,
                    color = if (darkSurface) MintPrimary.copy(alpha = 0.25f) else MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .size(68.dp)
                        .testTag("pin_key_biometric")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Fingerprint,
                            contentDescription = "Unlock with Fingerprint or Face",
                            tint = if (darkSurface) MintBright else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
            } else {
                Spacer(modifier = Modifier.size(68.dp))
            }

            KeypadButton(
                label = "0",
                darkSurface = darkSurface,
                onClick = { onDigit("0") },
                modifier = Modifier.testTag("pin_key_0")
            )

            Surface(
                onClick = onBackspace,
                shape = CircleShape,
                color = if (darkSurface) Color.White.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .size(68.dp)
                    .testTag("pin_key_backspace")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Backspace,
                        contentDescription = "Delete digit",
                        tint = if (darkSurface) Color.White else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun KeypadButton(
    label: String,
    darkSurface: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (darkSurface) Color.White.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier.size(68.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (darkSurface) Color.White else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
