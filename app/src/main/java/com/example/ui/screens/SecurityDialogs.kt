package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.security.AppSecurityConfig
import com.example.security.DeviceSecurityStatus
import com.example.security.LockTimeoutOption
import com.example.security.PinHasher
import kotlinx.coroutines.launch

enum class PinDialogMode {
    CREATE,
    CHANGE,
    VERIFY_REMOVE
}

private enum class PinStep {
    VERIFY_CURRENT,
    ENTER_NEW,
    CONFIRM_NEW
}

@Composable
fun PinSetupDialog(
    mode: PinDialogMode,
    onVerifyCurrentPin: suspend (String) -> Boolean,
    onSaveNewPin: suspend (String) -> Unit,
    onRemovePin: suspend () -> Unit,
    onDismiss: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var step by remember(mode) {
        mutableStateOf(
            when (mode) {
                PinDialogMode.CREATE -> PinStep.ENTER_NEW
                PinDialogMode.CHANGE, PinDialogMode.VERIFY_REMOVE -> PinStep.VERIFY_CURRENT
            }
        )
    }
    var currentInput by remember { mutableStateOf("") }
    var firstPin by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    val title = when (step) {
        PinStep.VERIFY_CURRENT -> if (mode == PinDialogMode.VERIFY_REMOVE) "Confirm PIN to Remove" else "Enter Current PIN"
        PinStep.ENTER_NEW -> if (mode == PinDialogMode.CHANGE) "Create New 4-Digit PIN" else "Create 4-Digit App PIN"
        PinStep.CONFIRM_NEW -> "Confirm 4-Digit PIN"
    }

    val subtitle = when (step) {
        PinStep.VERIFY_CURRENT -> "Verify your existing 4-digit PIN first"
        PinStep.ENTER_NEW -> "Used to unlock MicMint on this phone"
        PinStep.CONFIRM_NEW -> "Re-enter the same 4-digit PIN"
    }

    fun handleDigit(digit: String) {
        if (busy || currentInput.length >= PinHasher.PIN_LENGTH) return
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        errorMessage = null
        val updated = currentInput + digit
        currentInput = updated

        if (updated.length == PinHasher.PIN_LENGTH) {
            when (step) {
                PinStep.VERIFY_CURRENT -> {
                    busy = true
                    scope.launch {
                        val valid = onVerifyCurrentPin(updated)
                        busy = false
                        currentInput = ""
                        if (valid) {
                            if (mode == PinDialogMode.VERIFY_REMOVE) {
                                onRemovePin()
                                onDismiss()
                            } else {
                                step = PinStep.ENTER_NEW
                            }
                        } else {
                            errorMessage = "Incorrect current PIN"
                        }
                    }
                }
                PinStep.ENTER_NEW -> {
                    firstPin = updated
                    currentInput = ""
                    step = PinStep.CONFIRM_NEW
                }
                PinStep.CONFIRM_NEW -> {
                    if (updated == firstPin) {
                        busy = true
                        scope.launch {
                            onSaveNewPin(updated)
                            busy = false
                            onDismiss()
                        }
                    } else {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        currentInput = ""
                        firstPin = ""
                        step = PinStep.ENTER_NEW
                        errorMessage = "PINs didn't match. Please enter a new PIN."
                    }
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                PinDotRow(
                    enteredLength = currentInput.length,
                    totalLength = PinHasher.PIN_LENGTH,
                    isError = errorMessage != null,
                    darkSurface = false
                )

                if (errorMessage != null) {
                    Text(
                        text = errorMessage!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                }

                PinKeypad(
                    onDigit = { handleDigit(it) },
                    onBackspace = {
                        if (currentInput.isNotEmpty() && !busy) {
                            currentInput = currentInput.dropLast(1)
                        }
                    },
                    showBiometricKey = false,
                    darkSurface = false
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun SecurityAndLockSettingsCard(
    config: AppSecurityConfig,
    deviceStatus: DeviceSecurityStatus,
    onRequestCreatePin: () -> Unit,
    onRequestChangePin: () -> Unit,
    onRequestRemovePin: () -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onOpenPhoneSecurity: () -> Unit,
    onSelectLockTimeout: (LockTimeoutOption) -> Unit,
    onLockNow: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (config.isLockEnabled) Icons.Filled.Lock else Icons.Filled.LockOpen,
                        contentDescription = null,
                        tint = if (config.isLockEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text("App Security & Lock", style = MaterialTheme.typography.titleLarge)
                }

                Surface(
                    color = if (config.isLockEnabled) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = when {
                            config.hasPin && config.biometricEnabled -> "PIN + Biometric"
                            config.hasPin -> "PIN Active"
                            config.biometricEnabled -> "Phone Lock Active"
                            else -> "Unlocked"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (config.isLockEnabled) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = "Lock MicMint using a 4-digit App PIN, your phone's Fingerprint / Face Unlock, or both.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // 1. 4-Digit App PIN Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("4-Digit App PIN", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = if (config.hasPin) "Custom PIN is active" else "Add a backup or standalone PIN",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!config.hasPin) {
                    Button(
                        onClick = onRequestCreatePin,
                        modifier = Modifier.testTag("set_app_pin_button")
                    ) {
                        Text("Set PIN")
                    }
                }
            }

            if (config.hasPin) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onRequestChangePin,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("change_app_pin_button")
                    ) {
                        Text("Change PIN")
                    }
                    OutlinedButton(
                        onClick = onRequestRemovePin,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("remove_app_pin_button")
                    ) {
                        Text("Remove PIN")
                    }
                }
            }

            // 2. Phone Fingerprint / Face Lock Switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Fingerprint,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text("Fingerprint / Face Lock", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = deviceStatus.summaryLabel(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = config.biometricEnabled,
                    onCheckedChange = onToggleBiometric,
                    modifier = Modifier.testTag("biometric_lock_switch")
                )
            }

            if (!deviceStatus.biometricReady && deviceStatus.biometricNoneEnrolled) {
                OutlinedButton(
                    onClick = onOpenPhoneSecurity,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("enroll_biometrics_button")
                ) {
                    Icon(Icons.Filled.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Set Up Fingerprint / Face in Phone Settings")
                }
            }

            // 3. Re-lock Timing & Lock Now
            if (config.isLockEnabled) {
                Text("Auto-Lock Timing", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LockTimeoutOption.entries.forEach { option ->
                        FilterChip(
                            selected = config.lockTimeoutSeconds == option.seconds,
                            onClick = { onSelectLockTimeout(option) },
                            label = { Text(option.label) }
                        )
                    }
                }

                OutlinedButton(
                    onClick = onLockNow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("test_lock_now_button")
                ) {
                    Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Lock App Now")
                }
            }
        }
    }
}

@Composable
fun AppGuideCard(
    onOpenGuide: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.MenuBook,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text("How to Use MicMint", style = MaterialTheme.typography.titleLarge)
            }
            Text(
                text = "Revisit the quick 3-step guide for voice logging, budgets, and app lock.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = onOpenGuide,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("open_app_guide_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Open App Guide & Tutorial")
            }
        }
    }
}
