package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.AppLanguage
import com.example.model.NumberGrouping
import com.example.model.SupportedCurrency
import com.example.notifications.QuoteNotificationManager
import com.example.security.AppSecurityConfig
import com.example.security.DeviceSecurityStatus
import com.example.security.LockTimeoutOption
import com.example.ui.MicMintDashboardUi

@Composable
fun SettingsScreen(
    ui: MicMintDashboardUi,
    securityConfig: AppSecurityConfig,
    deviceSecurityStatus: DeviceSecurityStatus,
    onRequestCreatePin: () -> Unit,
    onRequestChangePin: () -> Unit,
    onRequestRemovePin: () -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onOpenPhoneSecurity: () -> Unit,
    onSelectLockTimeout: (LockTimeoutOption) -> Unit,
    onLockNow: () -> Unit,
    onOpenAppGuide: () -> Unit,
    onUpdateSettings: (
        currency: SupportedCurrency,
        language: AppLanguage,
        grouping: NumberGrouping,
        whisperMode: Boolean,
        quoteNotifications: Boolean,
        budgetAlerts: Boolean
    ) -> Unit,
    onDeleteMerchantRule: (String) -> Unit,
    onBuildCsvExport: () -> String,
    onBuildJsonExport: () -> String,
    onSendQuoteNotificationNow: () -> Unit
) {
    val context = LocalContext.current
    val curCurrency = SupportedCurrency.fromCode(ui.profile.defaultCurrency)
    val curLanguage = AppLanguage.fromCode(ui.profile.language)
    val curGrouping = NumberGrouping.fromCode(ui.profile.numberGrouping)

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onSendQuoteNotificationNow()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Profile & Locale", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "${ui.profile.displayName} • Stored privately on-device",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Text("Default Currency", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SupportedCurrency.entries.forEach { cur ->
                            FilterChip(
                                selected = curCurrency == cur,
                                onClick = {
                                    onUpdateSettings(
                                        cur, curLanguage, curGrouping,
                                        ui.profile.whisperMode, ui.profile.quoteNotificationsEnabled, ui.profile.budgetAlertsEnabled
                                    )
                                },
                                label = { Text("${cur.code} (${cur.symbol})") }
                            )
                        }
                    }

                    Text("Voice & Display Language", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AppLanguage.entries.forEach { lang ->
                            FilterChip(
                                selected = curLanguage == lang,
                                onClick = {
                                    onUpdateSettings(
                                        curCurrency, lang, curGrouping,
                                        ui.profile.whisperMode, ui.profile.quoteNotificationsEnabled, ui.profile.budgetAlertsEnabled
                                    )
                                },
                                label = { Text(lang.label) }
                            )
                        }
                    }

                    Text("Number Grouping", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NumberGrouping.entries.forEach { grp ->
                            FilterChip(
                                selected = curGrouping == grp,
                                onClick = {
                                    onUpdateSettings(
                                        curCurrency, curLanguage, grp,
                                        ui.profile.whisperMode, ui.profile.quoteNotificationsEnabled, ui.profile.budgetAlertsEnabled
                                    )
                                },
                                label = { Text(grp.label) }
                            )
                        }
                    }
                }
            }
        }

        item {
            SecurityAndLockSettingsCard(
                config = securityConfig,
                deviceStatus = deviceSecurityStatus,
                onRequestCreatePin = onRequestCreatePin,
                onRequestChangePin = onRequestChangePin,
                onRequestRemovePin = onRequestRemovePin,
                onToggleBiometric = onToggleBiometric,
                onOpenPhoneSecurity = onOpenPhoneSecurity,
                onSelectLockTimeout = onSelectLockTimeout,
                onLockNow = onLockNow
            )
        }

        item {
            AppGuideCard(onOpenGuide = onOpenAppGuide)
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Privacy & Habit Nudges", style = MaterialTheme.typography.titleLarge)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Whisper Mode default", style = MaterialTheme.typography.titleMedium)
                            Text("Discreet silent text capture in public spaces", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = ui.profile.whisperMode,
                            onCheckedChange = {
                                onUpdateSettings(
                                    curCurrency, curLanguage, curGrouping,
                                    it, ui.profile.quoteNotificationsEnabled, ui.profile.budgetAlertsEnabled
                                )
                            }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Daily Financial Quote Notification", style = MaterialTheme.typography.titleMedium)
                            Text("9:00 AM daily wisdom with Read Quote button", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = ui.profile.quoteNotificationsEnabled,
                            onCheckedChange = {
                                onUpdateSettings(
                                    curCurrency, curLanguage, curGrouping,
                                    ui.profile.whisperMode, it, ui.profile.budgetAlertsEnabled
                                )
                            }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Budget Guardrail Alerts", style = MaterialTheme.typography.titleMedium)
                            Text("Notify at 70%, 90%, and 100% of category limits", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = ui.profile.budgetAlertsEnabled,
                            onCheckedChange = {
                                onUpdateSettings(
                                    curCurrency, curLanguage, curGrouping,
                                    ui.profile.whisperMode, ui.profile.quoteNotificationsEnabled, it
                                )
                            }
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            if (QuoteNotificationManager.hasNotificationPermission(context)) {
                                onSendQuoteNotificationNow()
                            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("test_quote_notification_button")
                    ) {
                        Icon(Icons.Filled.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Trigger Today's Quote Notification")
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Learned Merchant Rules (${ui.merchantRules.size})", style = MaterialTheme.typography.titleLarge)
                    if (ui.merchantRules.isEmpty()) {
                        Text(
                            text = "When you edit an expense and check 'Learn rule', MicMint remembers that merchant automatically.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        ui.merchantRules.forEach { rule ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("'${rule.aliasNormalized}' → ${rule.canonicalMerchant}", style = MaterialTheme.typography.titleMedium)
                                    Text("Category: ${rule.category}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { onDeleteMerchantRule(rule.id) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Remove rule", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Your Data & Portability", style = MaterialTheme.typography.titleLarge)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val csv = onBuildCsvExport()
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/csv"
                                    putExtra(Intent.EXTRA_SUBJECT, "MicMint Expenses CSV")
                                    putExtra(Intent.EXTRA_TEXT, csv)
                                }
                                context.startActivity(Intent.createChooser(intent, "Export CSV"))
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Export CSV")
                        }
                        OutlinedButton(
                            onClick = {
                                val json = onBuildJsonExport()
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/json"
                                    putExtra(Intent.EXTRA_SUBJECT, "MicMint Expenses JSON")
                                    putExtra(Intent.EXTRA_TEXT, json)
                                }
                                context.startActivity(Intent.createChooser(intent, "Export JSON"))
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Export JSON")
                        }
                    }
                }
            }
        }
    }
}
