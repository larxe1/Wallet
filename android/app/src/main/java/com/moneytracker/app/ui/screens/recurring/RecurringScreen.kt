package com.moneytracker.app.ui.screens.recurring

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moneytracker.app.data.model.RecurringTransaction
import com.moneytracker.app.domain.FinanceMath
import com.moneytracker.app.ui.components.CategoryIcon
import com.moneytracker.app.ui.components.ConfirmDeleteDialog
import com.moneytracker.app.ui.components.EmptyStateCard
import com.moneytracker.app.ui.components.KpiStatTile
import com.moneytracker.app.ui.components.MarkRecurringPaidSheet
import com.moneytracker.app.ui.components.ObsidianSurfaceCard
import com.moneytracker.app.ui.components.RecurringFormSheet
import com.moneytracker.app.ui.theme.MonoStyle
import com.moneytracker.app.ui.theme.ObsidianColors
import com.moneytracker.app.viewmodel.RecurringViewModel
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlin.math.roundToInt

private enum class RecurringFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    PAUSED("Paused"),
    EXPENSE("Expense"),
    INCOME("Income"),
    UNPAID("Unpaid")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecurringScreen(
    viewModel: RecurringViewModel,
    onSnackbar: (String) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var showFormSheet by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<RecurringTransaction?>(null) }
    var pendingDelete by remember { mutableStateOf<RecurringTransaction?>(null) }
    var markPaidRule by remember { mutableStateOf<RecurringTransaction?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(RecurringFilter.ALL) }

    val today = remember { LocalDate.now() }
    val currentYm = remember(today) { YearMonth.from(today) }

    val filteredItems = remember(state.items, searchQuery, activeFilter, today, currentYm) {
        val q = searchQuery.trim().lowercase(Locale.US)
        state.items.filter { item ->
            val matchesQuery = q.isEmpty() ||
                (item.description.orEmpty().lowercase(Locale.US).contains(q)) ||
                (item.categories?.name.orEmpty().lowercase(Locale.US).contains(q))
            val isIncome = item.type.equals("income", ignoreCase = true)
            val endParsed = FinanceMath.parseLocalDate(item.endDate)
            val nextDue = if (item.isActive) FinanceMath.computeNextRecurringDate(item, today) else null
            val isEnded = endParsed != null && (today.isAfter(endParsed) || (item.isActive && nextDue == null))
            val lastPostedParsed = FinanceMath.parseLocalDate(item.lastPostedDate)
            val paidThisMonth = lastPostedParsed != null && YearMonth.from(lastPostedParsed) == currentYm
            val matchesFilter = when (activeFilter) {
                RecurringFilter.ALL -> true
                RecurringFilter.ACTIVE -> item.isActive
                RecurringFilter.PAUSED -> !item.isActive
                RecurringFilter.EXPENSE -> !isIncome
                RecurringFilter.INCOME -> isIncome
                RecurringFilter.UNPAID -> item.isActive && !isEnded && !paidThisMonth
            }
            matchesQuery && matchesFilter
        }.sortedWith(
            compareBy<RecurringTransaction>(
                { item -> if (item.isActive) 0 else 1 },
                { item ->
                    if (item.isActive) {
                        FinanceMath.computeNextRecurringDate(item, today) ?: LocalDate.MAX
                    } else {
                        LocalDate.MAX
                    }
                },
                { item -> (item.description ?: item.categories?.name).orEmpty().lowercase(Locale.US) }
            )
        )
    }

    LaunchedEffect(state.message, state.error) {
        val msg = state.message ?: state.error
        if (msg != null) {
            onSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianColors.ObsidianCanvas)
    ) {
        PullToRefreshBox(
            isRefreshing = state.isLoading && state.items.isNotEmpty(),
            onRefresh = { viewModel.refresh() },
            modifier = Modifier.fillMaxSize()
        ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.isLoading) {
            item {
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

        item {
            val (essentialCommitments, wantsCommitments) = remember(state.items) {
                val today = LocalDate.now()
                var essential = 0.0
                var wants = 0.0
                state.items.forEach { item ->
                    if (!item.isActive || item.type.equals("income", ignoreCase = true)) return@forEach
                    if (!FinanceMath.isRecurringStartedForMonth(item, today.year, today.monthValue)) return@forEach
                    if (FinanceMath.isRecurringEndedForMonth(item, today.year, today.monthValue)) return@forEach
                    val freq = item.frequencyType.lowercase(Locale.US)
                    val normalized = when {
                        freq == "interval" && (item.intervalDays ?: 0) > 0 ->
                            item.amount * (30.0 / (item.intervalDays ?: 30))
                        freq == "semi_annual" -> item.amount / 6.0
                        freq == "annual" -> item.amount / 12.0
                        else -> item.amount
                    }
                    if (FinanceMath.resolveRecurringExpenseClass(item) == FinanceMath.EXPENSE_CLASS_ESSENTIAL) {
                        essential += normalized
                    } else {
                        wants += normalized
                    }
                }
                essential to wants
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiStatTile(
                    label = "Monthly Income",
                    value = FinanceMath.formatPhpCurrency(state.summary.monthlyIncome),
                    valueColor = ObsidianColors.EmeraldPrimary,
                    badge = if (state.summary.hasInterval) "Est. 30d" else null,
                    icon = Icons.Rounded.TrendingUp,
                    iconTint = ObsidianColors.EmeraldPrimary,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KpiStatTile(
                        label = "Essential Commitments",
                        value = FinanceMath.formatPhpCurrency(essentialCommitments),
                        valueColor = ObsidianColors.Danger,
                        icon = Icons.Rounded.Shield,
                        iconTint = ObsidianColors.EmeraldPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    KpiStatTile(
                        label = "Non-Essential (Wants)",
                        value = FinanceMath.formatPhpCurrency(wantsCommitments),
                        valueColor = ObsidianColors.ElectricViolet,
                        icon = Icons.Rounded.ShoppingBag,
                        iconTint = ObsidianColors.ElectricViolet,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item(key = "search_and_filters") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            text = "Search recurring rules...",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = ObsidianColors.TextSecondary
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { searchQuery = "" },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear search",
                                    tint = ObsidianColors.TextSecondary
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = ObsidianColors.JadeSurface,
                        unfocusedContainerColor = ObsidianColors.JadeSurface,
                        focusedBorderColor = ObsidianColors.EmeraldPrimary,
                        unfocusedBorderColor = ObsidianColors.Hairline,
                        focusedTextColor = ObsidianColors.TextPrimary,
                        unfocusedTextColor = ObsidianColors.TextPrimary,
                        cursorColor = ObsidianColors.EmeraldPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(RecurringFilter.entries, key = { it.name }) { filter ->
                        val selected = activeFilter == filter
                        FilterChip(
                            selected = selected,
                            onClick = { activeFilter = filter },
                            label = { Text(filter.label, maxLines = 1) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ObsidianColors.JadeSurface,
                                labelColor = ObsidianColors.TextSecondary,
                                selectedContainerColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.2f),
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
        }

        if (!state.isLoading && filteredItems.isEmpty()) {
            item {
                val hasFilter = searchQuery.isNotBlank() || activeFilter != RecurringFilter.ALL
                EmptyStateCard(
                    icon = Icons.Rounded.Repeat,
                    title = if (hasFilter) "No matching rules" else "No recurring rules",
                    subtitle = if (hasFilter) {
                        "Try adjusting your search or filter chips."
                    } else {
                        "Set up monthly or interval rules for salaries, rent, and subscriptions."
                    },
                    actionLabel = if (hasFilter) "Reset Filters" else "Add Rule",
                    onAction = {
                        if (hasFilter) {
                            searchQuery = ""
                            activeFilter = RecurringFilter.ALL
                        } else {
                            editingItem = null
                            showFormSheet = true
                        }
                    }
                )
            }
        } else {
            items(
                items = filteredItems,
                key = { it.id }
            ) { item ->
                RecurringRuleCard(
                    item = item,
                    onToggleActive = { next -> viewModel.toggleActive(item.id, next) },
                    onMarkPaid = { markPaidRule = item },
                    onEdit = {
                        editingItem = item
                        showFormSheet = true
                    },
                    onDelete = { pendingDelete = item }
                )
            }
        }
    }
    }

        FloatingActionButton(
            onClick = {
                editingItem = null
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
                contentDescription = "Add recurring rule"
            )
        }
    }

    if (showFormSheet) {
        RecurringFormSheet(
            editingRecurring = editingItem,
            wallets = state.wallets,
            categories = state.categories,
            paymentMethods = state.paymentMethods,
            onDismiss = {
                showFormSheet = false
                editingItem = null
            },
            onSave = { type, amount, description, walletId, categoryId, paymentMethodId, frequencyType, dayOfMonth, startDate, intervalDays, isActive, expenseClass, endOfMonth, isVariableBill, spilloverWantsPct, endDate ->
                viewModel.saveRecurring(
                    editingId = editingItem?.id,
                    type = type,
                    amount = amount,
                    description = description,
                    walletId = walletId,
                    categoryId = categoryId,
                    paymentMethodId = paymentMethodId,
                    frequencyType = frequencyType,
                    dayOfMonth = dayOfMonth,
                    startDate = startDate,
                    intervalDays = intervalDays,
                    isActive = isActive,
                    expenseClass = expenseClass,
                    endOfMonth = endOfMonth,
                    isVariableBill = isVariableBill,
                    spilloverWantsPct = spilloverWantsPct,
                    endDate = endDate
                ) { success ->
                    if (success) {
                        showFormSheet = false
                        editingItem = null
                    }
                }
            }
        )
    }

    pendingDelete?.let { target ->
        val label = target.description?.takeIf { it.isNotBlank() }
            ?: target.categories?.name
            ?: "recurring rule"
        ConfirmDeleteDialog(
            title = "Delete Recurring Rule",
            message = "Remove \"$label\" (${FinanceMath.formatPhpCurrency(target.amount)})?",
            onConfirm = {
                viewModel.deleteRecurring(target.id)
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null }
        )
    }

    markPaidRule?.let { targetRule ->
        MarkRecurringPaidSheet(
            rule = targetRule,
            paymentMethods = state.paymentMethods,
            onDismiss = { markPaidRule = null },
            onConfirm = { paidDate, amount, pmId, occurrenceDate, budgetAlloc ->
                viewModel.markRecurringPaid(
                    rule = targetRule,
                    paidDate = paidDate,
                    amount = amount,
                    paymentMethodId = pmId,
                    occurrenceDate = occurrenceDate,
                    budgetAllocation = budgetAlloc
                ) { ok ->
                    if (ok) markPaidRule = null
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecurringRuleCard(
    item: RecurringTransaction,
    onToggleActive: (Boolean) -> Unit,
    onMarkPaid: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val isIncome = item.type.equals("income", ignoreCase = true)
    val freq = item.frequencyType.lowercase(Locale.US)
    val intervalDays = (item.intervalDays ?: 30).coerceAtLeast(1)
    val accentColor = if (isIncome) ObsidianColors.EmeraldPrimary else ObsidianColors.Danger
    val resolvedClass = FinanceMath.resolveRecurringExpenseClass(item)
    val isEssential = resolvedClass == FinanceMath.EXPENSE_CLASS_ESSENTIAL
    val today = remember { LocalDate.now() }
    val endParsed = remember(item.endDate) { FinanceMath.parseLocalDate(item.endDate) }
    val nextDue = remember(item, today) {
        if (item.isActive) FinanceMath.computeNextRecurringDate(item, today) else null
    }
    val isEnded = endParsed != null && (today.isAfter(endParsed) || (item.isActive && nextDue == null))
    val endFormatted = remember(item.endDate) {
        item.endDate?.let { FinanceMath.formatDateDisplay(it, "MMM d, yyyy").takeIf { s -> s.isNotEmpty() } }
    }

    ObsidianSurfaceCard(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (item.isActive) 1f else 0.72f),
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = item.description?.takeIf { it.isNotBlank() }
                        ?: item.categories?.name
                        ?: "Recurring Rule",
                    style = MaterialTheme.typography.titleMedium,
                    color = ObsidianColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = accentColor.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = if (isIncome) "Income" else "Expense",
                            style = MaterialTheme.typography.labelSmall,
                            color = accentColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            maxLines = 1
                        )
                    }

                    if (!isIncome) {
                        Surface(
                            color = if (isEssential) {
                                ObsidianColors.EmeraldPrimary.copy(alpha = 0.14f)
                            } else {
                                ObsidianColors.Warning.copy(alpha = 0.14f)
                            },
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = if (isEssential) "Essential" else "Non-Essential",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isEssential) ObsidianColors.EmeraldBright else ObsidianColors.Warning,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                maxLines = 1
                            )
                        }
                    }

                    if (!isIncome && item.isVariableBill) {
                        val wantsPct = item.spilloverWantsPct.roundToInt().coerceIn(0, 100)
                        Surface(
                            color = ObsidianColors.ElectricViolet.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "Variable Bill • $wantsPct/${100 - wantsPct}",
                                style = MaterialTheme.typography.labelSmall,
                                color = ObsidianColors.ElectricViolet,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                maxLines = 1
                            )
                        }
                    }

                    if (endFormatted != null) {
                        Surface(
                            color = if (isEnded) {
                                ObsidianColors.Danger.copy(alpha = 0.14f)
                            } else {
                                ObsidianColors.Warning.copy(alpha = 0.14f)
                            },
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = if (isEnded) "Ended $endFormatted" else "Ends $endFormatted",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isEnded) ObsidianColors.Danger else ObsidianColors.Warning,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                maxLines = 1
                            )
                        }
                    }

                    item.categories?.let { cat ->
                        Surface(
                            color = ObsidianColors.JadeElevated,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                CategoryIcon(
                                    categoryName = cat.name,
                                    storedIcon = cat.icon,
                                    tint = ObsidianColors.TextSecondary,
                                    size = 13.dp
                                )
                                Text(
                                    text = cat.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ObsidianColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Text(
                text = "${if (isIncome) "+" else "-"}${FinanceMath.formatPhpCurrency(item.amount)}",
                style = MonoStyle.copy(fontWeight = FontWeight.Bold),
                color = accentColor,
                maxLines = 1
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(ObsidianColors.JadeElevated)
                .border(1.dp, ObsidianColors.Hairline, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Repeat,
                    contentDescription = null,
                    tint = ObsidianColors.ElectricViolet,
                    modifier = Modifier.size(15.dp)
                )
                val baseScheduleText = when (freq) {
                    "flexible_monthly" -> "Flexible Monthly • Anytime this month"
                    "interval" -> {
                        val unit = if (intervalDays == 1) "day" else "days"
                        val startLabel = item.startDate?.let {
                            FinanceMath.formatDateDisplay(it, "MMM d, yyyy").takeIf { s -> s.isNotEmpty() }
                        }
                        if (startLabel != null) {
                            "Every $intervalDays $unit • from $startLabel"
                        } else {
                            "Every $intervalDays $unit"
                        }
                    }
                    "semi_annual" -> {
                        val anchorMonth = item.startDate?.let {
                            FinanceMath.formatDateDisplay(it, "MMM").takeIf { s -> s.isNotEmpty() }
                        }
                        val dayPart = if (item.endOfMonth) {
                            "last day"
                        } else {
                            FinanceMath.getOrdinalDay(item.dayOfMonth ?: 1)
                        }
                        if (anchorMonth != null) {
                            "Semi-Annual • $dayPart (from $anchorMonth)"
                        } else {
                            "Semi-Annual • $dayPart"
                        }
                    }
                    "annual" -> {
                        val anchorLabel = item.startDate?.let {
                            FinanceMath.formatDateDisplay(it, "MMM d").takeIf { s -> s.isNotEmpty() }
                        }
                        val monthLabel = item.startDate?.let {
                            FinanceMath.formatDateDisplay(it, "MMM").takeIf { s -> s.isNotEmpty() }
                        }
                        when {
                            item.endOfMonth && monthLabel != null -> "Annual • Last day of $monthLabel"
                            anchorLabel != null -> "Annual • Every $anchorLabel"
                            else -> "Annual • ${FinanceMath.getOrdinalDay(item.dayOfMonth ?: 1)}"
                        }
                    }
                    else -> {
                        if (item.endOfMonth) {
                            "Monthly • Last day of every month"
                        } else {
                            "Every month on the ${FinanceMath.getOrdinalDay(item.dayOfMonth ?: 1)}"
                        }
                    }
                }
                val scheduleText = if (endFormatted != null) {
                    "$baseScheduleText • until $endFormatted"
                } else {
                    baseScheduleText
                }
                Text(
                    text = scheduleText,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = ObsidianColors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Schedule,
                    contentDescription = null,
                    tint = ObsidianColors.TextMuted,
                    modifier = Modifier.size(14.dp)
                )
                val lastPostedLabel = item.lastPostedDate?.let {
                    FinanceMath.formatDateDisplay(it, "MMM d, yyyy").takeIf { s -> s.isNotEmpty() }
                } ?: "Never"
                Text(
                    text = "Last posted: $lastPostedLabel",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = ObsidianColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Switch(
                    checked = item.isActive,
                    onCheckedChange = onToggleActive,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ObsidianColors.TextOnAccent,
                        checkedTrackColor = ObsidianColors.EmeraldPrimary,
                        uncheckedThumbColor = ObsidianColors.TextSecondary,
                        uncheckedTrackColor = ObsidianColors.JadeMuted
                    )
                )
                Text(
                    text = if (item.isActive) "Active" else "Paused",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (item.isActive) ObsidianColors.EmeraldPrimary else ObsidianColors.TextMuted,
                    maxLines = 1
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (item.isActive && !isEnded) {
                    OutlinedButton(
                        onClick = onMarkPaid,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = accentColor.copy(alpha = 0.14f),
                            contentColor = accentColor
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.defaultMinSize(minHeight = 40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (isIncome) "Mark Recv" else "Mark Paid",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1
                        )
                    }
                }
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit recurring rule",
                        tint = ObsidianColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete recurring rule",
                        tint = ObsidianColors.Danger,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
