package com.moneytracker.app.ui.components

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moneytracker.app.data.model.Category
import com.moneytracker.app.data.model.GlobalSearchFilters
import com.moneytracker.app.data.model.GlobalSearchResult
import com.moneytracker.app.data.model.PaymentMethod
import com.moneytracker.app.data.model.Wallet
import com.moneytracker.app.domain.FinanceMath
import com.moneytracker.app.ui.theme.MonoStyle
import com.moneytracker.app.ui.theme.ObsidianColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlobalSearchSheet(
    categories: List<Category>,
    paymentMethods: List<PaymentMethod>,
    wallets: List<Wallet>,
    onSearch: (query: String, filters: GlobalSearchFilters) -> List<GlobalSearchResult>,
    onSnackbar: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current

    var query by remember { mutableStateOf("") }
    var typeFilter by remember { mutableStateOf("all") }
    var selectedCategoryId by remember { mutableStateOf<String?>(null) }
    var selectedPmId by remember { mutableStateOf<String?>(null) }
    var startDate by remember { mutableStateOf<String?>(null) }
    var endDate by remember { mutableStateOf<String?>(null) }
    var pickingDateFor by remember { mutableStateOf<String?>(null) } // "start" | "end"

    val filters = remember(typeFilter, selectedCategoryId, selectedPmId, startDate, endDate) {
        GlobalSearchFilters(
            typeFilter = typeFilter,
            categoryId = selectedCategoryId,
            paymentMethodId = selectedPmId,
            startDate = startDate,
            endDate = endDate
        )
    }

    val results = remember(query, filters, categories, paymentMethods, wallets) {
        onSearch(query, filters)
    }

    val totalSpentCents = remember(results) {
        results.filter { it.type == "expense" }.sumOf { FinanceMath.toCents(it.amount) }
    }
    val totalIncomeCents = remember(results) {
        results.filter { it.type == "income" }.sumOf { FinanceMath.toCents(it.amount) }
    }
    val netAmount = FinanceMath.fromCents(totalIncomeCents - totalSpentCents)

    val pendingCsvContent = remember { mutableStateOf<String?>(null) }
    val saveCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        val csv = pendingCsvContent.value
        pendingCsvContent.value = null
        if (uri != null && csv != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(csv.toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                onSnackbar("Filtered CSV exported (${results.size} rows)")
            }.onFailure { err ->
                onSnackbar(err.message ?: "Failed to write CSV file")
            }
        }
    }

    fun buildCurrentCsv(): String = FinanceMath.buildTransactionsCsv(
        expenses = results.mapNotNull { it.expense },
        income = results.mapNotNull { it.income },
        categories = categories,
        paymentMethods = paymentMethods,
        wallets = wallets
    )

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
                .imePadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = ObsidianColors.EmeraldPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "All-Time Search",
                        style = MaterialTheme.typography.titleLarge,
                        color = ObsidianColors.TextPrimary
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

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Keyword, category, card, wallet, amount...") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = ObsidianColors.TextSecondary
                    )
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }, modifier = Modifier.size(48.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear",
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

            // Type toggle
            ObsidianSegmentedPill(
                options = listOf(
                    "all" to "All",
                    "expense" to "Expenses",
                    "income" to "Income"
                ),
                selected = typeFilter,
                onSelect = {
                    typeFilter = it
                    if (it == "income") {
                        selectedCategoryId = null
                        selectedPmId = null
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            // Date range + Category + Payment Method filter chips
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                item(key = "start_date") {
                    FilterChip(
                        selected = !startDate.isNullOrBlank(),
                        onClick = { pickingDateFor = "start" },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.CalendarMonth,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                        },
                        label = {
                            Text(
                                text = startDate?.let { "From ${FinanceMath.formatDateDisplay(it, "MMM d, yy")}" } ?: "Start Date",
                                maxLines = 1
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = ObsidianColors.JadeSurface,
                            labelColor = ObsidianColors.TextSecondary,
                            selectedContainerColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.16f),
                            selectedLabelColor = ObsidianColors.EmeraldBright
                        ),
                        modifier = Modifier.heightIn(min = 44.dp)
                    )
                }

                item(key = "end_date") {
                    FilterChip(
                        selected = !endDate.isNullOrBlank(),
                        onClick = { pickingDateFor = "end" },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.CalendarMonth,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                        },
                        label = {
                            Text(
                                text = endDate?.let { "To ${FinanceMath.formatDateDisplay(it, "MMM d, yy")}" } ?: "End Date",
                                maxLines = 1
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = ObsidianColors.JadeSurface,
                            labelColor = ObsidianColors.TextSecondary,
                            selectedContainerColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.16f),
                            selectedLabelColor = ObsidianColors.EmeraldBright
                        ),
                        modifier = Modifier.heightIn(min = 44.dp)
                    )
                }

                if (!startDate.isNullOrBlank() || !endDate.isNullOrBlank() || selectedCategoryId != null || selectedPmId != null) {
                    item(key = "clear_filters") {
                        FilterChip(
                            selected = false,
                            onClick = {
                                startDate = null
                                endDate = null
                                selectedCategoryId = null
                                selectedPmId = null
                            },
                            label = { Text("Reset Filters", color = ObsidianColors.Danger) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ObsidianColors.Danger.copy(alpha = 0.12f)
                            ),
                            modifier = Modifier.heightIn(min = 44.dp)
                        )
                    }
                }
            }

            if (typeFilter != "income" && (categories.isNotEmpty() || paymentMethods.isNotEmpty())) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(categories, key = { "cat-${it.id}" }) { cat ->
                        val selected = selectedCategoryId == cat.id
                        FilterChip(
                            selected = selected,
                            onClick = {
                                selectedCategoryId = if (selected) null else cat.id
                            },
                            label = { Text(cat.name, maxLines = 1) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ObsidianColors.JadeSurface,
                                labelColor = ObsidianColors.TextSecondary,
                                selectedContainerColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.2f),
                                selectedLabelColor = ObsidianColors.EmeraldBright
                            ),
                            modifier = Modifier.heightIn(min = 42.dp)
                        )
                    }
                    items(paymentMethods, key = { "pm-${it.id}" }) { pm ->
                        val selected = selectedPmId == pm.id
                        FilterChip(
                            selected = selected,
                            onClick = {
                                selectedPmId = if (selected) null else pm.id
                            },
                            label = { Text(pm.label, maxLines = 1) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ObsidianColors.JadeSurface,
                                labelColor = ObsidianColors.TextSecondary,
                                selectedContainerColor = ObsidianColors.ElectricViolet.copy(alpha = 0.2f),
                                selectedLabelColor = ObsidianColors.TextPrimary
                            ),
                            modifier = Modifier.heightIn(min = 42.dp)
                        )
                    }
                }
            }

            // Live Match Sum & CSV Export Bar
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ObsidianColors.JadeSurface,
                border = BorderStroke(1.dp, ObsidianColors.Hairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${results.size} match${if (results.size == 1) "" else "es"}",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = ObsidianColors.TextPrimary
                        )
                        val sumText = when (typeFilter) {
                            "expense" -> "Spent ${FinanceMath.formatPhpCurrency(FinanceMath.fromCents(totalSpentCents))}"
                            "income" -> "Income ${FinanceMath.formatPhpCurrency(FinanceMath.fromCents(totalIncomeCents))}"
                            else -> "Net ${FinanceMath.formatPhpCurrency(netAmount)}"
                        }
                        Text(
                            text = sumText,
                            style = MonoStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                            color = when (typeFilter) {
                                "expense" -> ObsidianColors.Danger
                                "income" -> ObsidianColors.EmeraldBright
                                else -> if (netAmount >= 0.0) ObsidianColors.EmeraldBright else ObsidianColors.Danger
                            }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val csv = buildCurrentCsv()
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/csv"
                                    putExtra(Intent.EXTRA_SUBJECT, "Wallet Watch — Filtered Export (${results.size})")
                                    putExtra(Intent.EXTRA_TEXT, csv)
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "Share Filtered CSV"))
                            },
                            enabled = results.isNotEmpty(),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, ObsidianColors.HairlineHover),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ObsidianColors.TextPrimary),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 42.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = null,
                                tint = ObsidianColors.ElectricViolet,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Share CSV", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        OutlinedButton(
                            onClick = {
                                pendingCsvContent.value = buildCurrentCsv()
                                val stamp = LocalDate.now().format(FinanceMath.ISO_DATE)
                                saveCsvLauncher.launch("wallet-watch-search-$stamp.csv")
                            },
                            enabled = results.isNotEmpty(),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, ObsidianColors.EmeraldPrimary.copy(alpha = 0.5f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ObsidianColors.EmeraldBright),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 42.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save CSV", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            if (results.isEmpty()) {
                EmptyStateCard(
                    icon = Icons.Rounded.Search,
                    title = "No matching transactions",
                    subtitle = "Try clearing filters or searching by a different keyword."
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 8.dp)
                ) {
                    items(results, key = { it.id }) { item ->
                        val isIncome = item.type == "income"
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(ObsidianColors.JadeSurface)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CategoryIcon(
                                    categoryName = item.categoryName ?: if (isIncome) "Income" else "Expense",
                                    storedIcon = item.categoryIcon ?: if (isIncome) "wallet" else "tag",
                                    tint = if (isIncome) ObsidianColors.EmeraldPrimary else ObsidianColors.TextSecondary,
                                    size = 18.dp
                                )
                                Column {
                                    Text(
                                        text = item.description,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = ObsidianColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val sub = listOfNotNull(
                                        FinanceMath.formatDateDisplay(item.dateStr, "MMM dd, yyyy").ifBlank { item.dateStr },
                                        item.categoryName,
                                        item.paymentMethodLabel,
                                        item.walletName
                                    ).joinToString(" · ")
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ObsidianColors.TextMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = (if (isIncome) "+" else "-") + FinanceMath.formatPhpCurrency(item.amount),
                                style = MonoStyle.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                                color = if (isIncome) ObsidianColors.EmeraldBright else ObsidianColors.TextPrimary
                            )
                        }
                    }
                }
            }
        }
    }

    pickingDateFor?.let { target ->
        val existingYmd = if (target == "start") startDate else endDate
        val initialMillis = remember(target, existingYmd) {
            (FinanceMath.parseLocalDate(existingYmd) ?: LocalDate.now())
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant()
                .toEpochMilli()
        }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)

        DatePickerDialog(
            onDismissRequest = { pickingDateFor = null },
            colors = DatePickerDefaults.colors(containerColor = ObsidianColors.JadeElevated),
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            val picked = Instant.ofEpochMilli(millis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                                .format(FinanceMath.ISO_DATE)
                            if (target == "start") startDate = picked else endDate = picked
                        }
                        pickingDateFor = null
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Apply", color = ObsidianColors.EmeraldPrimary)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        if (target == "start") startDate = null else endDate = null
                        pickingDateFor = null
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Clear", color = ObsidianColors.TextSecondary)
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
