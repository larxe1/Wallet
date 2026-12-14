package com.moneytracker.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.EditCalendar
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moneytracker.app.data.model.Category
import com.moneytracker.app.data.model.CreditCardStatement
import com.moneytracker.app.data.model.PaymentMethod
import com.moneytracker.app.data.model.StatementDueOverride
import com.moneytracker.app.domain.FinanceMath
import com.moneytracker.app.ui.theme.MonoStyle
import com.moneytracker.app.ui.theme.ObsidianColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@Composable
fun statementStatusBadgeMeta(status: String): Pair<String, Color> = when (status) {
    "paid" -> "Paid" to ObsidianColors.EmeraldBright
    "overdue" -> "Overdue" to ObsidianColors.Danger
    "statement_closed" -> "Closed" to ObsidianColors.Warning
    "open_cycle" -> "Open Cycle" to ObsidianColors.SkyBlue
    else -> "Unconfigured" to ObsidianColors.TextMuted
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreditCardStatementsSheet(
    cards: List<PaymentMethod>,
    statementsByCard: Map<String, List<CreditCardStatement>>,
    initialCardId: String? = null,
    categories: List<Category>,
    isPrivacyMode: Boolean,
    onSaveDueOverride: (
        card: PaymentMethod,
        statementKey: String,
        dueDateYmd: String?,
        paid: Boolean?,
        estimated: Boolean,
        onComplete: (Boolean) -> Unit
    ) -> Unit,
    onClearDueOverride: (
        card: PaymentMethod,
        statementKey: String,
        keepPaid: Boolean,
        onComplete: (Boolean) -> Unit
    ) -> Unit,
    onTogglePaid: (
        card: PaymentMethod,
        statementKey: String,
        paid: Boolean,
        onComplete: (Boolean) -> Unit
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedCardId by remember(initialCardId, cards) {
        mutableStateOf(
            initialCardId?.takeIf { id -> cards.any { it.id == id } }
                ?: cards.firstOrNull()?.id.orEmpty()
        )
    }
    var expandedStatementKey by remember { mutableStateOf<String?>(null) }
    var editingDueStatement by remember { mutableStateOf<CreditCardStatement?>(null) }
    var isSavingAction by remember { mutableStateOf(false) }

    val selectedCard = cards.find { it.id == selectedCardId } ?: cards.firstOrNull()
    val categoryMap = remember(categories) { categories.associateBy { it.id } }
    val statements = remember(selectedCard?.id, statementsByCard) {
        selectedCard?.let { statementsByCard[it.id].orEmpty() }.orEmpty().reversed()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianColors.JadeElevated,
        contentColor = ObsidianColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CreditCard,
                        contentDescription = null,
                        tint = ObsidianColors.ElectricViolet,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Credit Card Statements",
                        style = MaterialTheme.typography.titleLarge,
                        color = ObsidianColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = ObsidianColors.TextSecondary
                    )
                }
            }

            if (cards.size > 1) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(cards, key = { it.id }) { card ->
                        val selected = card.id == selectedCard?.id
                        FilterChip(
                            selected = selected,
                            onClick = {
                                selectedCardId = card.id
                                expandedStatementKey = null
                            },
                            label = {
                                Text(
                                    text = card.label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ObsidianColors.JadeSurface,
                                labelColor = ObsidianColors.TextSecondary,
                                selectedContainerColor = ObsidianColors.ElectricViolet.copy(alpha = 0.2f),
                                selectedLabelColor = ObsidianColors.TextPrimary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = ObsidianColors.Hairline,
                                selectedBorderColor = ObsidianColors.ElectricViolet
                            ),
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
            }

            if (selectedCard == null) {
                EmptyStateCard(
                    icon = Icons.Rounded.CreditCard,
                    title = "No credit cards configured",
                    subtitle = "Add a credit card in Settings to track statement cut-off and due dates."
                )
            } else if (selectedCard.statementCutoffDay == null) {
                EmptyStateCard(
                    icon = Icons.Rounded.CalendarToday,
                    title = "${selectedCard.label} cycle not set",
                    subtitle = "Set a statement cut-off day in Settings → Payment Methods to compute billing windows and due dates."
                )
            } else if (statements.isEmpty()) {
                EmptyStateCard(
                    icon = Icons.Rounded.CreditCard,
                    title = "No statement cycles available",
                    subtitle = "Statement history will appear once billing cycle dates are computed."
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 520.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 8.dp)
                ) {
                    items(statements, key = { "${it.cardId}-${it.statementKey}" }) { stmt ->
                        val isExpanded = expandedStatementKey == stmt.statementKey
                        val (statusText, statusColor) = statementStatusBadgeMeta(stmt.status)
                        val hasCustomOverride = !stmt.override?.dueDate.isNullOrBlank()

                        ObsidianSurfaceCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 16.dp,
                            containerColor = ObsidianColors.JadeSurface,
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = stmt.label,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = ObsidianColors.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = statusColor.copy(alpha = 0.16f),
                                            border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f))
                                        ) {
                                            Text(
                                                text = statusText,
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = statusColor,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    val startStr = FinanceMath.formatDateDisplay(stmt.coverageStartYmd, "MMM d")
                                    val cutoffStr = FinanceMath.formatDateDisplay(stmt.cutoffYmd, "MMM d")
                                    Text(
                                        text = "Cycle: $startStr – $cutoffStr · Cut-off ${FinanceMath.formatDateDisplay(stmt.cutoffYmd, "MMM d, yyyy")}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ObsidianColors.TextSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = FinanceMath.formatPhpCurrency(stmt.totalAmount, masked = isPrivacyMode),
                                        style = MonoStyle.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold),
                                        color = ObsidianColors.TextPrimary
                                    )
                                    Text(
                                        text = "${stmt.transactionCount} charge${if (stmt.transactionCount == 1) "" else "s"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ObsidianColors.TextMuted
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            // Due Date row
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(ObsidianColors.ObsidianCanvas.copy(alpha = 0.6f))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CalendarToday,
                                        contentDescription = null,
                                        tint = ObsidianColors.EmeraldPrimary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    val dueLabel = stmt.dueDateYmd?.let {
                                        FinanceMath.formatDateDisplay(it, "MMM dd, yyyy")
                                    } ?: "Not set"
                                    Text(
                                        text = "Due: $dueLabel",
                                        style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                                        color = ObsidianColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (stmt.isDueEstimated) {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = ObsidianColors.Warning.copy(alpha = 0.16f)
                                        ) {
                                            Text(
                                                text = "(est.)",
                                                style = MonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                                                color = ObsidianColors.Warning,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }

                                if (stmt.daysUntilDue != null && !stmt.isPaid) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    val dueHint = when {
                                        stmt.daysUntilDue < 0 -> "${-stmt.daysUntilDue}d overdue"
                                        stmt.daysUntilDue == 0 -> "Due today"
                                        else -> "In ${stmt.daysUntilDue}d"
                                    }
                                    Text(
                                        text = dueHint,
                                        style = MonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                                        color = if (stmt.daysUntilDue <= 3) ObsidianColors.Warning else ObsidianColors.TextSecondary
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            // Action row: Edit Due Date + Clear Override + Paid Toggle
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = { editingDueStatement = stmt },
                                    enabled = !isSavingAction,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, ObsidianColors.HairlineHover),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ObsidianColors.TextPrimary),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 44.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.EditCalendar,
                                        contentDescription = null,
                                        tint = ObsidianColors.ElectricViolet,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (hasCustomOverride) "Edit Due" else "Set Due Date",
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                if (hasCustomOverride) {
                                    TextButton(
                                        onClick = {
                                            isSavingAction = true
                                            onClearDueOverride(selectedCard, stmt.statementKey, stmt.isPaid) {
                                                isSavingAction = false
                                            }
                                        },
                                        enabled = !isSavingAction,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                        modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                                    ) {
                                        Text(
                                            text = "Reset",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = ObsidianColors.TextSecondary,
                                            maxLines = 1
                                        )
                                    }
                                }

                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 44.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable(enabled = !isSavingAction, role = Role.Button) {
                                            isSavingAction = true
                                            onTogglePaid(selectedCard, stmt.statementKey, !stmt.isPaid) {
                                                isSavingAction = false
                                            }
                                        },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (stmt.isPaid) {
                                        ObsidianColors.EmeraldPrimary.copy(alpha = 0.18f)
                                    } else {
                                        ObsidianColors.JadeElevated
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (stmt.isPaid) ObsidianColors.EmeraldPrimary else ObsidianColors.HairlineHover
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            imageVector = if (stmt.isPaid) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                            contentDescription = null,
                                            tint = if (stmt.isPaid) ObsidianColors.EmeraldBright else ObsidianColors.TextSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = if (stmt.isPaid) "Paid" else "Mark Paid",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = if (stmt.isPaid) ObsidianColors.EmeraldBright else ObsidianColors.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            // Expandable itemized charges
                            if (stmt.transactions.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(role = Role.Button) {
                                            expandedStatementKey = if (isExpanded) null else stmt.statementKey
                                        }
                                        .padding(horizontal = 4.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isExpanded) "Hide Itemized Charges" else "View Itemized Charges (${stmt.transactions.size})",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = ObsidianColors.EmeraldPrimary
                                    )
                                    Icon(
                                        imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = null,
                                        tint = ObsidianColors.EmeraldPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                AnimatedVisibility(visible = isExpanded) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 4.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        HorizontalDivider(color = ObsidianColors.Hairline)
                                        stmt.transactions.forEach { tx ->
                                            val cat = tx.categoryId?.let { categoryMap[it] }
                                            val catName = cat?.name ?: tx.categories?.name ?: "Uncategorized"
                                            val title = tx.description?.takeIf { it.isNotBlank() } ?: catName
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 4.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(
                                                    modifier = Modifier.weight(1f),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    CategoryIcon(
                                                        categoryName = catName,
                                                        storedIcon = cat?.icon ?: tx.categories?.icon,
                                                        tint = ObsidianColors.TextSecondary,
                                                        size = 16.dp
                                                    )
                                                    Column {
                                                        Text(
                                                            text = title,
                                                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                                            color = ObsidianColors.TextPrimary,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = "${FinanceMath.formatDateDisplay(tx.expenseDate, "MMM dd")} · $catName",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = ObsidianColors.TextMuted,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = FinanceMath.formatPhpCurrency(tx.amount, masked = isPrivacyMode),
                                                    style = MonoStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                                                    color = ObsidianColors.TextPrimary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val targetDueStmt = editingDueStatement
    val cardForDue = selectedCard
    if (targetDueStmt != null && cardForDue != null) {
        val initialMillis = remember(targetDueStmt.statementKey, targetDueStmt.dueDateYmd) {
            (FinanceMath.parseLocalDate(targetDueStmt.dueDateYmd) ?: LocalDate.now())
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant()
                .toEpochMilli()
        }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)

        DatePickerDialog(
            onDismissRequest = { editingDueStatement = null },
            colors = DatePickerDefaults.colors(containerColor = ObsidianColors.JadeElevated),
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            val pickedYmd = Instant.ofEpochMilli(millis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                                .format(FinanceMath.ISO_DATE)
                            isSavingAction = true
                            onSaveDueOverride(
                                cardForDue,
                                targetDueStmt.statementKey,
                                pickedYmd,
                                targetDueStmt.isPaid,
                                false
                            ) {
                                isSavingAction = false
                            }
                        }
                        editingDueStatement = null
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Save", color = ObsidianColors.EmeraldPrimary)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { editingDueStatement = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", color = ObsidianColors.TextSecondary)
                }
            }
        ) {
            DatePicker(
                state = datePickerState,
                colors = DatePickerDefaults.colors(
                    containerColor = ObsidianColors.JadeElevated,
                    titleContentColor = ObsidianColors.TextPrimary,
                    headlineContentColor = ObsidianColors.TextPrimary,
                    weekdayContentColor = ObsidianColors.TextSecondary,
                    subheadContentColor = ObsidianColors.TextSecondary,
                    dayContentColor = ObsidianColors.TextPrimary,
                    selectedDayContainerColor = ObsidianColors.EmeraldPrimary,
                    selectedDayContentColor = ObsidianColors.TextOnAccent,
                    todayDateBorderColor = ObsidianColors.EmeraldPrimary,
                    todayContentColor = ObsidianColors.EmeraldBright
                )
            )
        }
    }
}
