package com.moneytracker.app.ui.screens.debts

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Handshake
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moneytracker.app.data.model.Debt
import com.moneytracker.app.data.model.DebtPayment
import com.moneytracker.app.domain.FinanceMath
import com.moneytracker.app.ui.components.ConfirmDeleteDialog
import com.moneytracker.app.ui.components.DebtFormSheet
import com.moneytracker.app.ui.components.DebtPaymentSheet
import com.moneytracker.app.ui.components.EmptyStateCard
import com.moneytracker.app.ui.components.KpiStatTile
import com.moneytracker.app.ui.components.ObsidianSegmentedPill
import com.moneytracker.app.ui.components.ObsidianSurfaceCard
import com.moneytracker.app.ui.theme.MonoStyle
import com.moneytracker.app.ui.theme.ObsidianColors
import com.moneytracker.app.viewmodel.DebtsViewModel
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebtsScreen(
    viewModel: DebtsViewModel,
    onSnackbar: (String) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var directionTab by remember { mutableStateOf(FinanceMath.DEBT_DIRECTION_OWED_TO_ME) } // "owed_to_me" | "i_owe" | "all"
    var filterTab by remember { mutableStateOf("active") } // "active" | "paid" | "all"
    var showFormSheet by remember { mutableStateOf(false) }
    var editingDebt by remember { mutableStateOf<Debt?>(null) }
    var settlingDebt by remember { mutableStateOf<Debt?>(null) }
    var pendingDeleteDebt by remember { mutableStateOf<Debt?>(null) }
    var pendingDeletePayment by remember { mutableStateOf<DebtPayment?>(null) }
    var expandedDebtIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(state.message, state.error) {
        val msg = state.error ?: state.message
        if (msg != null) {
            onSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    val activeDebts = remember(state.debts) { state.debts.filter { it.status != "paid" } }
    val paidDebts = remember(state.debts) { state.debts.filter { it.status == "paid" } }
    val totalOwedToMe = remember(activeDebts) {
        activeDebts
            .filter { FinanceMath.normalizeDebtDirection(it.direction) == FinanceMath.DEBT_DIRECTION_OWED_TO_ME }
            .sumOf { it.remainingAmount }
    }
    val totalIOwe = remember(activeDebts) {
        activeDebts
            .filter { FinanceMath.normalizeDebtDirection(it.direction) == FinanceMath.DEBT_DIRECTION_I_OWE }
            .sumOf { it.remainingAmount }
    }
    val owedToMeCount = remember(state.debts) {
        state.debts.count { FinanceMath.normalizeDebtDirection(it.direction) == FinanceMath.DEBT_DIRECTION_OWED_TO_ME }
    }
    val iOweCount = remember(state.debts) {
        state.debts.count { FinanceMath.normalizeDebtDirection(it.direction) == FinanceMath.DEBT_DIRECTION_I_OWE }
    }

    val directionFiltered = remember(state.debts, directionTab) {
        when (directionTab) {
            FinanceMath.DEBT_DIRECTION_OWED_TO_ME ->
                state.debts.filter { FinanceMath.normalizeDebtDirection(it.direction) == FinanceMath.DEBT_DIRECTION_OWED_TO_ME }
            FinanceMath.DEBT_DIRECTION_I_OWE ->
                state.debts.filter { FinanceMath.normalizeDebtDirection(it.direction) == FinanceMath.DEBT_DIRECTION_I_OWE }
            else -> state.debts
        }
    }
    val dirActive = remember(directionFiltered) { directionFiltered.filter { it.status != "paid" } }
    val dirPaid = remember(directionFiltered) { directionFiltered.filter { it.status == "paid" } }

    val filteredDebts = remember(directionFiltered, dirActive, dirPaid, filterTab) {
        when (filterTab) {
            "active" -> dirActive
            "paid" -> dirPaid
            else -> directionFiltered
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianColors.ObsidianCanvas)
    ) {
        PullToRefreshBox(
            isRefreshing = state.isLoading && state.debts.isNotEmpty(),
            onRefresh = { viewModel.refresh() },
            modifier = Modifier.fillMaxSize()
        ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.isLoading) {
                item(key = "loading") {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = ObsidianColors.EmeraldPrimary,
                        trackColor = ObsidianColors.JadeElevated
                    )
                }
            }

            if (state.schemaMissing) {
                item(key = "schema_missing") {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ObsidianColors.Warning.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, ObsidianColors.Warning.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = ObsidianColors.Warning,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Debt tracking tables require the v2.8 database migration. Apply the migration in Supabase to save IOUs.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ObsidianColors.Warning
                            )
                        }
                    }
                }
            }

            // Directional KPI Strip
            item(key = "kpis") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        KpiStatTile(
                            label = "Owed to Me",
                            value = FinanceMath.formatPhpCurrency(totalOwedToMe, compact = totalOwedToMe >= 1_000_000.0),
                            valueColor = ObsidianColors.EmeraldBright,
                            icon = Icons.Rounded.Handshake,
                            iconTint = ObsidianColors.EmeraldPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        KpiStatTile(
                            label = "I Owe",
                            value = FinanceMath.formatPhpCurrency(totalIOwe, compact = totalIOwe >= 1_000_000.0),
                            valueColor = ObsidianColors.Danger,
                            icon = Icons.Rounded.Payments,
                            iconTint = ObsidianColors.Danger,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        KpiStatTile(
                            label = "Active Debts",
                            value = activeDebts.size.toString(),
                            valueColor = ObsidianColors.TextPrimary,
                            icon = Icons.Rounded.AccountBalanceWallet,
                            iconTint = ObsidianColors.ElectricViolet,
                            modifier = Modifier.weight(1f)
                        )
                        KpiStatTile(
                            label = "Settled",
                            value = paidDebts.size.toString(),
                            valueColor = ObsidianColors.TextSecondary,
                            icon = Icons.Rounded.CheckCircle,
                            iconTint = ObsidianColors.SkyBlue,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Direction Tabs: Owed to Me | I Owe | All
            item(key = "direction_pills") {
                ObsidianSegmentedPill(
                    options = listOf(
                        FinanceMath.DEBT_DIRECTION_OWED_TO_ME to "Owed to Me ($owedToMeCount)",
                        FinanceMath.DEBT_DIRECTION_I_OWE to "I Owe ($iOweCount)",
                        "all" to "All (${state.debts.size})"
                    ),
                    selected = directionTab,
                    onSelect = { directionTab = it },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Secondary Status Filter Chips: Active | Paid | All
            item(key = "filter_pills") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "active" to "Active (${dirActive.size})",
                        "paid" to "Paid (${dirPaid.size})",
                        "all" to "All (${directionFiltered.size})"
                    ).forEach { (key, label) ->
                        val selected = filterTab == key
                        FilterChip(
                            selected = selected,
                            onClick = { filterTab = key },
                            label = { Text(label, maxLines = 1) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ObsidianColors.JadeSurface,
                                labelColor = ObsidianColors.TextSecondary,
                                selectedContainerColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.16f),
                                selectedLabelColor = ObsidianColors.EmeraldBright
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = ObsidianColors.Hairline,
                                selectedBorderColor = ObsidianColors.EmeraldPrimary
                            )
                        )
                    }
                }
            }

            if (!state.isLoading && filteredDebts.isEmpty()) {
                item(key = "empty") {
                    EmptyStateCard(
                        icon = Icons.Rounded.Handshake,
                        title = when (filterTab) {
                            "paid" -> "No settled IOUs yet"
                            "active" -> "No active IOUs"
                            else -> "No debts recorded"
                        },
                        subtitle = "Track money people owe you and choose whether paybacks count as income.",
                        actionLabel = "Record IOU",
                        onAction = {
                            editingDebt = null
                            showFormSheet = true
                        }
                    )
                }
            } else {
                items(
                    items = filteredDebts,
                    key = { it.id }
                ) { debt ->
                    val payments = state.paymentsByDebt[debt.id].orEmpty()
                    val isExpanded = expandedDebtIds.contains(debt.id)
                    DebtCard(
                        debt = debt,
                        payments = payments,
                        isExpanded = isExpanded,
                        onToggleExpand = {
                            expandedDebtIds = if (isExpanded) {
                                expandedDebtIds - debt.id
                            } else {
                                expandedDebtIds + debt.id
                            }
                        },
                        onRecordPayment = { settlingDebt = debt },
                        onEdit = {
                            editingDebt = debt
                            showFormSheet = true
                        },
                        onDelete = { pendingDeleteDebt = debt },
                        onDeletePayment = { pendingDeletePayment = it }
                    )
                }
            }
        }
        }

        FloatingActionButton(
            onClick = {
                editingDebt = null
                showFormSheet = true
            },
            containerColor = ObsidianColors.EmeraldPrimary,
            contentColor = ObsidianColors.TextOnAccent,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 16.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "Record IOU"
            )
        }
    }

    if (showFormSheet) {
        DebtFormSheet(
            editingDebt = editingDebt,
            onUploadReceipt = { bytes, mime, onResult ->
                viewModel.uploadReceipt(bytes, mime, onResult)
            },
            onDownloadReceipt = { path, onResult ->
                viewModel.downloadReceiptBytes(path, onResult)
            },
            onDeleteReceipt = { path, onDone ->
                viewModel.deleteReceipt(path, onDone)
            },
            onDismiss = {
                showFormSheet = false
                editingDebt = null
            },
            onSave = { borrower, amount, desc, lentDate, dueDate, defaultTrack, defaultAlloc ->
                val current = editingDebt
                if (current != null) {
                    viewModel.updateDebt(
                        id = current.id,
                        borrowerName = borrower,
                        amount = amount,
                        description = desc,
                        lentDate = lentDate,
                        dueDate = dueDate,
                        defaultTrackAsIncome = defaultTrack,
                        defaultIncomeAllocation = defaultAlloc,
                        paidAmount = current.paidAmount
                    ) { ok ->
                        if (ok) {
                            showFormSheet = false
                            editingDebt = null
                        }
                    }
                } else {
                    viewModel.addDebt(
                        borrowerName = borrower,
                        amount = amount,
                        description = desc,
                        lentDate = lentDate,
                        dueDate = dueDate,
                        defaultTrackAsIncome = defaultTrack,
                        defaultIncomeAllocation = defaultAlloc
                    ) { ok ->
                        if (ok) {
                            showFormSheet = false
                            editingDebt = null
                        }
                    }
                }
            },
            onSaveWithDetails = { borrower, amount, desc, lentDate, dueDate, defaultTrack, defaultAlloc, direction, receiptPath, clearReceiptPath ->
                val current = editingDebt
                if (current != null) {
                    viewModel.updateDebt(
                        id = current.id,
                        borrowerName = borrower,
                        amount = amount,
                        description = desc,
                        lentDate = lentDate,
                        dueDate = dueDate,
                        defaultTrackAsIncome = defaultTrack,
                        defaultIncomeAllocation = defaultAlloc,
                        paidAmount = current.paidAmount,
                        direction = direction,
                        receiptPath = receiptPath,
                        clearReceiptPath = clearReceiptPath
                    ) { ok ->
                        if (ok) {
                            showFormSheet = false
                            editingDebt = null
                        }
                    }
                } else {
                    viewModel.addDebt(
                        borrowerName = borrower,
                        amount = amount,
                        description = desc,
                        lentDate = lentDate,
                        dueDate = dueDate,
                        defaultTrackAsIncome = defaultTrack,
                        defaultIncomeAllocation = defaultAlloc,
                        direction = direction,
                        receiptPath = receiptPath
                    ) { ok ->
                        if (ok) {
                            showFormSheet = false
                            editingDebt = null
                        }
                    }
                }
            }
        )
    }

    settlingDebt?.let { target ->
        DebtPaymentSheet(
            debt = target,
            wallets = state.wallets,
            sinkingFunds = state.sinkingFunds,
            onDismiss = { settlingDebt = null },
            onSave = { amount, paidDate, trackAsIncome, alloc, walletId, sinkingFundId, splits, note ->
                viewModel.recordDebtPayment(
                    debt = target,
                    amount = amount,
                    paidDate = paidDate,
                    trackAsIncome = trackAsIncome,
                    incomeAllocation = alloc,
                    walletId = walletId,
                    sinkingFundId = sinkingFundId,
                    allocationSplits = splits,
                    note = note
                ) { ok ->
                    if (ok) settlingDebt = null
                }
            },
            onSaveWithExpense = { amount, paidDate, trackAsIncome, alloc, walletId, sinkingFundId, splits, note, trackAsExpense, categoryId, paymentMethodId, expenseClass ->
                viewModel.recordDebtPayment(
                    debt = target,
                    amount = amount,
                    paidDate = paidDate,
                    trackAsIncome = trackAsIncome,
                    incomeAllocation = alloc,
                    walletId = walletId,
                    sinkingFundId = sinkingFundId,
                    allocationSplits = splits,
                    note = note,
                    trackAsExpense = trackAsExpense,
                    categoryId = categoryId,
                    paymentMethodId = paymentMethodId,
                    expenseClass = expenseClass
                ) { ok ->
                    if (ok) settlingDebt = null
                }
            }
        )
    }

    pendingDeleteDebt?.let { target ->
        ConfirmDeleteDialog(
            title = "Delete IOU",
            message = "Remove ${target.borrowerName}'s IOU (${FinanceMath.formatPhpCurrency(target.amount)}) and its payment history?",
            onConfirm = {
                viewModel.deleteDebt(target.id)
                pendingDeleteDebt = null
            },
            onDismiss = { pendingDeleteDebt = null }
        )
    }

    pendingDeletePayment?.let { payment ->
        val hasLinkedIncome = !payment.incomeId.isNullOrBlank()
        val hasLinkedExpense = !payment.expenseId.isNullOrBlank()
        var deleteLinkedIncome by remember(payment.id) { mutableStateOf(false) }
        var deleteLinkedExpense by remember(payment.id) { mutableStateOf(false) }

        if (hasLinkedIncome || hasLinkedExpense) {
            AlertDialog(
                onDismissRequest = { pendingDeletePayment = null },
                containerColor = ObsidianColors.JadeElevated,
                titleContentColor = ObsidianColors.TextPrimary,
                textContentColor = ObsidianColors.TextSecondary,
                title = { Text("Delete Payment", fontWeight = FontWeight.SemiBold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Remove this ${FinanceMath.formatPhpCurrency(payment.amount)} payment from debt history?",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ObsidianColors.TextSecondary
                        )
                        if (hasLinkedIncome) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { deleteLinkedIncome = !deleteLinkedIncome }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = deleteLinkedIncome,
                                    onCheckedChange = { deleteLinkedIncome = it },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = ObsidianColors.Danger,
                                        checkmarkColor = ObsidianColors.TextPrimary,
                                        uncheckedColor = ObsidianColors.TextSecondary
                                    )
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Also delete linked income entry",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ObsidianColors.TextPrimary
                                )
                            }
                        }
                        if (hasLinkedExpense) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { deleteLinkedExpense = !deleteLinkedExpense }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = deleteLinkedExpense,
                                    onCheckedChange = { deleteLinkedExpense = it },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = ObsidianColors.Danger,
                                        checkmarkColor = ObsidianColors.TextPrimary,
                                        uncheckedColor = ObsidianColors.TextSecondary
                                    )
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Also delete linked expense entry",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ObsidianColors.TextPrimary
                                )
                            }
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDeletePayment = null }) {
                        Text("Cancel", color = ObsidianColors.TextSecondary)
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            viewModel.deleteDebtPayment(
                                payment = payment,
                                deleteLinkedIncome = deleteLinkedIncome,
                                deleteLinkedExpense = deleteLinkedExpense
                            )
                            pendingDeletePayment = null
                        }
                    ) {
                        Text("Delete", color = ObsidianColors.Danger, fontWeight = FontWeight.Bold)
                    }
                }
            )
        } else {
            ConfirmDeleteDialog(
                title = "Delete Payment",
                message = "Remove this ${FinanceMath.formatPhpCurrency(payment.amount)} payment?",
                onConfirm = {
                    viewModel.deleteDebtPayment(
                        payment = payment,
                        deleteLinkedIncome = false,
                        deleteLinkedExpense = false
                    )
                    pendingDeletePayment = null
                },
                onDismiss = { pendingDeletePayment = null }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DebtCard(
    debt: Debt,
    payments: List<DebtPayment>,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onRecordPayment: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDeletePayment: (DebtPayment) -> Unit
) {
    val isPaid = debt.status == "paid"
    val isPartial = debt.status == "partial"
    val isIOwe = FinanceMath.normalizeDebtDirection(debt.direction) == FinanceMath.DEBT_DIRECTION_I_OWE
    val today = remember { LocalDate.now() }
    val parsedDue = remember(debt.dueDate) { FinanceMath.parseLocalDate(debt.dueDate) }
    val isOverdue = !isPaid && parsedDue != null && parsedDue.isBefore(today)
    val progress = if (debt.amount > 0.0) {
        (debt.paidAmount / debt.amount).toFloat().coerceIn(0f, 1f)
    } else {
        0f
    }

    ObsidianSurfaceCard(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (isPaid) 0.78f else 1f),
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = debt.borrowerName,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = ObsidianColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!debt.description.isNullOrBlank()) {
                    Text(
                        text = debt.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianColors.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = if (isPaid) "Settled" else FinanceMath.formatPhpCurrency(debt.remainingAmount),
                    style = MonoStyle.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold),
                    color = if (isPaid) ObsidianColors.EmeraldBright else ObsidianColors.Warning,
                    maxLines = 1
                )
                Text(
                    text = "of ${FinanceMath.formatPhpCurrency(debt.amount)}",
                    style = MonoStyle.copy(fontSize = 11.sp),
                    color = ObsidianColors.TextMuted,
                    maxLines = 1
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Progress Bar
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp)),
            color = if (isPaid) ObsidianColors.EmeraldPrimary else ObsidianColors.Warning,
            trackColor = ObsidianColors.JadeElevated
        )

        Spacer(modifier = Modifier.height(8.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val statusLabel = when {
                isPaid -> "Paid"
                isPartial -> "Partial"
                else -> "Open"
            }
            val statusColor = when {
                isPaid -> ObsidianColors.EmeraldBright
                isPartial -> ObsidianColors.ElectricViolet
                else -> ObsidianColors.Warning
            }
            DebtPillBadge(
                text = if (isIOwe) "I Owe" else "Owed to Me",
                color = if (isIOwe) ObsidianColors.Danger else ObsidianColors.EmeraldBright
            )

            DebtPillBadge(text = statusLabel, color = statusColor)

            DebtPillBadge(
                text = "${if (isIOwe) "Borrowed" else "Lent"} ${FinanceMath.formatDateDisplay(debt.lentDate, "MMM d, yyyy").ifBlank { debt.lentDate }}",
                color = ObsidianColors.TextSecondary
            )

            if (parsedDue != null) {
                DebtPillBadge(
                    text = if (isOverdue) {
                        "Overdue • ${FinanceMath.formatDateDisplay(debt.dueDate, "MMM d")}"
                    } else {
                        "Due ${FinanceMath.formatDateDisplay(debt.dueDate, "MMM d")}"
                    },
                    color = if (isOverdue) ObsidianColors.Danger else ObsidianColors.SkyBlue
                )
            }

            if (!isIOwe) {
                DebtPillBadge(
                    text = if (debt.defaultTrackAsIncome) "Count as Income" else "Don't track",
                    color = if (debt.defaultTrackAsIncome) ObsidianColors.EmeraldPrimary else ObsidianColors.TextMuted
                )
            }

            if (!debt.receiptPath.isNullOrBlank()) {
                Surface(
                    color = ObsidianColors.SkyBlue.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Image,
                            contentDescription = "Has receipt",
                            tint = ObsidianColors.SkyBlue,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "Receipt",
                            style = MaterialTheme.typography.labelSmall,
                            color = ObsidianColors.SkyBlue,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        if (payments.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button, onClick = onToggleExpand)
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = ObsidianColors.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Payment History (${payments.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = ObsidianColors.TextSecondary
                    )
                }
                Icon(
                    imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (isExpanded) "Collapse history" else "Expand history",
                    tint = ObsidianColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }

            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ObsidianColors.JadeElevated)
                        .border(1.dp, ObsidianColors.Hairline, RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    payments.forEachIndexed { idx, payment ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = FinanceMath.formatPhpCurrency(payment.amount),
                                        style = MonoStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                                        color = ObsidianColors.EmeraldBright
                                    )
                                    Text(
                                        text = FinanceMath.formatDateDisplay(payment.paidDate, "MMM d, yyyy")
                                            .ifBlank { payment.paidDate },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ObsidianColors.TextMuted
                                    )
                                }
                                val sub = buildList {
                                    when {
                                        payment.trackAsExpense -> add("Logged as expense")
                                        payment.trackAsIncome -> add("Counted as income")
                                        else -> add("Untracked")
                                    }
                                    if (!payment.note.isNullOrBlank()) add(payment.note)
                                }.joinToString(" · ")
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ObsidianColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { onDeletePayment(payment) },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete payment",
                                    tint = ObsidianColors.Danger,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        if (idx < payments.lastIndex) {
                            HorizontalDivider(color = ObsidianColors.Hairline)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!isPaid) {
                OutlinedButton(
                    onClick = onRecordPayment,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, ObsidianColors.EmeraldPrimary.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.14f),
                        contentColor = ObsidianColors.EmeraldBright
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isPartial) "Record Payment" else "Mark Paid",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(1.dp))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(onClick = onEdit, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit IOU",
                        tint = ObsidianColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete IOU",
                        tint = ObsidianColors.Danger,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DebtPillBadge(
    text: String,
    color: androidx.compose.ui.graphics.Color
) {
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
