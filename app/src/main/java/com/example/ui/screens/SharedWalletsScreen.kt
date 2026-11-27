package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.model.MicMintCategories
import com.example.model.MoneyFormatter
import com.example.model.NumberGrouping
import com.example.model.SharedExpense
import com.example.model.SharedWallet
import com.example.model.SplitType
import com.example.model.SupportedCurrency
import com.example.ui.MicMintDashboardUi
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun SharedWalletsScreen(
    ui: MicMintDashboardUi,
    onSelectWallet: (String) -> Unit,
    onCreateWallet: (name: String, currency: SupportedCurrency, budgetText: String, membersText: String) -> Unit,
    onLogSharedExpense: (
        wallet: SharedWallet,
        paidByLabel: String,
        merchant: String,
        amountMajorText: String,
        category: String,
        splitTypeCode: String,
        note: String
    ) -> Unit,
    onToggleSettled: (expense: SharedExpense) -> Unit,
    onDeleteSharedExpense: (expenseId: String) -> Unit
) {
    val grouping = NumberGrouping.fromCode(ui.profile.numberGrouping)
    val selectedWallet = ui.sharedWallets.firstOrNull { it.id == ui.selectedWalletId } ?: ui.sharedWallets.firstOrNull()

    var showCreateDialog by remember { mutableStateOf(false) }
    var showAddSharedDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Button(
                onClick = { showCreateDialog = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("create_shared_wallet_button")
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Create Household / Split Ledger")
            }
        }

        if (ui.sharedWallets.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Groups,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp)
                        )
                        Text("Couples & Household Split Ledger", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Track shared groceries, rent, or trip splits on-device—record who paid and settle balances in one tap without needing an account.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            item {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ui.sharedWallets.forEach { wallet ->
                        FilterChip(
                            selected = selectedWallet?.id == wallet.id,
                            onClick = { onSelectWallet(wallet.id) },
                            label = { Text(wallet.name) }
                        )
                    }
                }
            }

            selectedWallet?.let { wallet ->
                val walletCurrency = SupportedCurrency.fromCode(wallet.currency)
                val totalShared = ui.sharedExpenses.sumOf { it.amountMinor }
                val unsettledTotal = ui.sharedExpenses.filter { !it.settled }.sumOf { it.amountMinor }

                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column {
                                Text(wallet.name, style = MaterialTheme.typography.headlineSmall)
                                Text(
                                    text = "Members: ${wallet.memberLabels.joinToString(", ")}",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text("Total Logged", style = MaterialTheme.typography.labelMedium)
                                    Text(
                                        text = MoneyFormatter.formatMinor(totalShared, walletCurrency, grouping),
                                        style = MaterialTheme.typography.titleLarge,
                                        fontFamily = JetBrainsMonoFontFamily
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("Unsettled Splits", style = MaterialTheme.typography.labelMedium)
                                    Text(
                                        text = MoneyFormatter.formatMinor(unsettledTotal, walletCurrency, grouping),
                                        style = MaterialTheme.typography.titleLarge,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                            }

                            if (wallet.monthlyBudgetMinor > 0L) {
                                val pct = (totalShared.toFloat() / wallet.monthlyBudgetMinor.toFloat()).coerceIn(0f, 1f)
                                LinearProgressIndicator(
                                    progress = { pct },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(50))
                                )
                                Text(
                                    text = "Budget: ${MoneyFormatter.formatMinor(wallet.monthlyBudgetMinor, walletCurrency, grouping)}",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }

                            Button(
                                onClick = { showAddSharedDialog = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("log_shared_expense_button")
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Log Shared Expense")
                            }
                        }
                    }
                }

                if (ui.sharedExpenses.isEmpty()) {
                    item {
                        Text(
                            text = "No shared expenses yet. Tap 'Log Shared Expense' to add groceries, bills, or dinners.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    items(ui.sharedExpenses, key = { it.id }) { exp ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                IconButton(onClick = { onToggleSettled(exp) }) {
                                    Icon(
                                        imageVector = if (exp.settled) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                                        contentDescription = if (exp.settled) "Settled" else "Mark settled",
                                        tint = if (exp.settled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(exp.merchant, style = MaterialTheme.typography.titleMedium)
                                    val splitLabel = SplitType.fromCode(exp.splitType).label
                                    Text(
                                        text = "Paid by ${exp.paidByLabel} • $splitLabel • ${if (exp.settled) "Settled" else "Open"}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = MoneyFormatter.formatMinor(exp.amountMinor, walletCurrency, grouping),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                )
                                IconButton(onClick = { onDeleteSharedExpense(exp.id) }) {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = "Delete shared expense",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        var membersText by remember { mutableStateOf("Me, Partner") }
        var budgetText by remember { mutableStateOf("50000") }
        var selectedCurrency by remember { mutableStateOf(SupportedCurrency.fromCode(ui.profile.defaultCurrency)) }

        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create Split Ledger") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Ledger name (e.g. Home, Trip)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("shared_wallet_name_input")
                    )
                    OutlinedTextField(
                        value = membersText,
                        onValueChange = { membersText = it },
                        label = { Text("Members (comma-separated)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = budgetText,
                        onValueChange = { budgetText = it },
                        label = { Text("Monthly budget (${selectedCurrency.code})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SupportedCurrency.entries.forEach { cur ->
                            FilterChip(
                                selected = selectedCurrency == cur,
                                onClick = { selectedCurrency = cur },
                                label = { Text(cur.code) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (name.isNotBlank()) {
                            onCreateWallet(name, selectedCurrency, budgetText, membersText)
                            showCreateDialog = false
                        }
                    },
                    enabled = name.isNotBlank()
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showAddSharedDialog && selectedWallet != null) {
        var merchant by remember { mutableStateOf("") }
        var amountText by remember { mutableStateOf("") }
        var paidBy by remember { mutableStateOf(selectedWallet.memberLabels.firstOrNull() ?: "Me") }
        var category by remember { mutableStateOf(MicMintCategories.defaultCategories.first()) }
        var splitType by remember { mutableStateOf(SplitType.EQUAL) }
        var note by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAddSharedDialog = false },
            title = { Text("Log to ${selectedWallet.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = merchant,
                        onValueChange = { merchant = it },
                        label = { Text("Merchant / Item") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it },
                        label = { Text("Amount (${selectedWallet.currency})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Paid By", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        selectedWallet.memberLabels.forEach { member ->
                            FilterChip(
                                selected = paidBy == member,
                                onClick = { paidBy = member },
                                label = { Text(member) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MicMintCategories.defaultCategories.take(6).forEach { cat ->
                            FilterChip(
                                selected = category == cat,
                                onClick = { category = cat },
                                label = { Text(cat) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SplitType.entries.forEach { st ->
                            FilterChip(
                                selected = splitType == st,
                                onClick = { splitType = st },
                                label = { Text(st.label) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("Note (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onLogSharedExpense(selectedWallet, paidBy, merchant, amountText, category, splitType.code, note)
                        showAddSharedDialog = false
                    },
                    enabled = merchant.isNotBlank() && amountText.isNotBlank()
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showAddSharedDialog = false }) { Text("Cancel") }
            }
        )
    }
}
