package com.moneytracker.app.ui.components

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.moneytracker.app.data.model.Category
import com.moneytracker.app.data.model.PaymentMethod
import com.moneytracker.app.data.model.RecurringTransaction
import com.moneytracker.app.data.model.Wallet
import com.moneytracker.app.domain.FinanceMath
import com.moneytracker.app.ui.theme.MonoStyle
import com.moneytracker.app.ui.theme.ObsidianColors
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

private val RECURRING_FREQUENCIES = listOf(
    "monthly" to "Monthly",
    "flexible_monthly" to "Flexible Monthly",
    "interval" to "Every X Days",
    "semi_annual" to "Semi-Annual",
    "annual" to "Annual"
)

private fun buildSchedulePreview(
    frequencyType: String,
    startDate: String,
    endDate: String,
    endOfMonth: Boolean,
    intervalDaysText: String
): String {
    val today = LocalDate.now()
    val anchor = FinanceMath.parseLocalDate(startDate) ?: today
    val day = anchor.dayOfMonth
    val ordinal = FinanceMath.getOrdinalDay(day)

    val baseText = when (frequencyType) {
        "flexible_monthly" ->
            "No fixed day — appears in your Monthly Checklist & Calendar strip for 1-tap logging."
        "interval" -> {
            val days = (intervalDaysText.toIntOrNull() ?: 30).coerceAtLeast(1)
            val unit = if (days == 1) "day" else "days"
            val formatted = FinanceMath.formatDateDisplay(startDate, "MMM d, yyyy").ifEmpty { startDate }
            "Posts every $days $unit starting $formatted."
        }
        "semi_annual" -> {
            val secondMonth = anchor.plusMonths(6)
            val m1 = FinanceMath.formatDateDisplay(anchor.format(FinanceMath.ISO_DATE), "MMM")
            val m2 = FinanceMath.formatDateDisplay(secondMonth.format(FinanceMath.ISO_DATE), "MMM")
            if (endOfMonth) {
                "Posts every 6 months on the last day of $m1 & $m2."
            } else {
                "Posts every 6 months on the $ordinal ($m1 & $m2)."
            }
        }
        "annual" -> {
            val monthName = FinanceMath.formatDateDisplay(anchor.format(FinanceMath.ISO_DATE), "MMM")
            if (endOfMonth) {
                "Posts once a year on the last day of $monthName."
            } else {
                "Posts once a year on $monthName $day."
            }
        }
        else -> {
            val base = when {
                endOfMonth -> "Last day of every month (adjusts to 28/29 in Feb and 30 in shorter months)."
                day == 29 -> "Posts on the 29th — adjusts to Feb 28 in non-leap years."
                day == 30 -> "Posts on the 30th — adjusts to Feb 28/29 in February."
                day == 31 -> "Posts on the 31st — adjusts to the last day in shorter months."
                else -> "Posts on the $ordinal of every month."
            }
            val parsedStart = FinanceMath.parseLocalDate(startDate)
            val isFutureStart = parsedStart != null && (
                (parsedStart.year * 12 + parsedStart.monthValue) > (today.year * 12 + today.monthValue) ||
                    parsedStart.isAfter(today)
                )
            if (isFutureStart) {
                val formatted = FinanceMath.formatDateDisplay(startDate, "MMM d, yyyy").ifEmpty { startDate }
                "${base.removeSuffix(".")} starting $formatted."
            } else {
                base
            }
        }
    }

    val endLabel = endDate.takeIf { it.isNotBlank() }?.let {
        FinanceMath.formatDateDisplay(it, "MMM d, yyyy").takeIf { s -> s.isNotEmpty() }
    }
    return if (endLabel != null) {
        "${baseText.removeSuffix(".")} until $endLabel."
    } else {
        baseText
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecurringFormSheet(
    editingRecurring: RecurringTransaction? = null,
    wallets: List<Wallet>,
    categories: List<Category>,
    paymentMethods: List<PaymentMethod>,
    onDismiss: () -> Unit,
    onSave: (
        type: String,
        amount: Double,
        description: String?,
        walletId: String,
        categoryId: String?,
        paymentMethodId: String?,
        frequencyType: String,
        dayOfMonth: Int?,
        startDate: String?,
        intervalDays: Int?,
        isActive: Boolean,
        expenseClass: String,
        endOfMonth: Boolean,
        isVariableBill: Boolean,
        spilloverWantsPct: Double,
        endDate: String?
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isEditing = editingRecurring != null

    var type by remember(editingRecurring?.id) {
        mutableStateOf(editingRecurring?.type?.lowercase(Locale.US) ?: "expense")
    }
    var amountText by remember(editingRecurring?.id) {
        mutableStateOf(
            editingRecurring?.amount?.let { amt ->
                if (amt % 1.0 == 0.0) amt.toLong().toString() else amt.toString()
            } ?: ""
        )
    }
    var description by remember(editingRecurring?.id) {
        mutableStateOf(editingRecurring?.description.orEmpty())
    }
    var walletId by remember(editingRecurring?.id, wallets) {
        mutableStateOf(
            editingRecurring?.walletId?.takeIf { it.isNotBlank() }
                ?: FinanceMath.primaryWallet(wallets)?.id.orEmpty()
        )
    }

    var categoryId by remember(editingRecurring?.id, categories) {
        mutableStateOf(
            editingRecurring?.categoryId
                ?.takeIf { id -> categories.any { it.id == id } }
                ?: categories.firstOrNull()?.id.orEmpty()
        )
    }
    var paymentMethodId by remember(editingRecurring?.id, paymentMethods) {
        mutableStateOf(
            editingRecurring?.paymentMethodId
                ?.takeIf { id -> paymentMethods.any { it.id == id } }
                ?: paymentMethods.firstOrNull()?.id.orEmpty()
        )
    }
    var expenseClass by remember(editingRecurring?.id) {
        val catName = editingRecurring?.categories?.name
            ?: categories.find { it.id == (editingRecurring?.categoryId ?: categories.firstOrNull()?.id) }?.name
        mutableStateOf(
            if (editingRecurring != null) {
                FinanceMath.resolveRecurringExpenseClass(editingRecurring)
            } else {
                FinanceMath.defaultExpenseClassForCategory(catName)
            }
        )
    }
    var hasUserOverriddenClass by remember(editingRecurring?.id) { mutableStateOf(false) }

    var isActive by remember(editingRecurring?.id) {
        mutableStateOf(editingRecurring?.isActive ?: true)
    }
    var frequencyType by remember(editingRecurring?.id) {
        mutableStateOf(editingRecurring?.frequencyType?.lowercase(Locale.US) ?: "monthly")
    }
    var startDate by remember(editingRecurring?.id) {
        val existingStart = editingRecurring?.startDate?.take(10)
            ?.takeIf { FinanceMath.parseLocalDate(it) != null }
        val derivedFromDay = editingRecurring?.dayOfMonth?.let { dom ->
            val now = LocalDate.now()
            val ym = YearMonth.of(now.year, now.monthValue)
            ym.atDay(min(dom.coerceAtLeast(1), ym.lengthOfMonth())).format(FinanceMath.ISO_DATE)
        }
        mutableStateOf(existingStart ?: derivedFromDay ?: LocalDate.now().format(FinanceMath.ISO_DATE))
    }
    var endOfMonth by remember(editingRecurring?.id) {
        mutableStateOf(editingRecurring?.endOfMonth ?: false)
    }
    var endDate by remember(editingRecurring?.id) {
        mutableStateOf(
            editingRecurring?.endDate?.take(10)
                ?.takeIf { FinanceMath.parseLocalDate(it) != null }
                .orEmpty()
        )
    }
    var isVariableBill by remember(editingRecurring?.id) {
        mutableStateOf(editingRecurring?.isVariableBill ?: false)
    }
    var spilloverWantsPct by remember(editingRecurring?.id) {
        mutableFloatStateOf((editingRecurring?.spilloverWantsPct ?: 50.0).toFloat().coerceIn(0f, 100f))
    }
    var intervalDaysText by remember(editingRecurring?.id) {
        mutableStateOf((editingRecurring?.intervalDays ?: 30).toString())
    }
    var validationError by remember { mutableStateOf<String?>(null) }

    var showCalculator by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showEndDatePicker by remember { mutableStateOf(false) }

    LaunchedEffect(wallets, categories) {
        if (!isEditing && walletId.isBlank() && wallets.isNotEmpty()) {
            walletId = FinanceMath.primaryWallet(wallets)?.id.orEmpty()
        }
        if (!isEditing && categoryId.isBlank() && categories.isNotEmpty()) {
            val firstCat = categories.first()
            categoryId = firstCat.id
            if (!hasUserOverriddenClass) {
                expenseClass = FinanceMath.defaultExpenseClassForCategory(firstCat.name)
            }
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = ObsidianColors.EmeraldPrimary,
        unfocusedBorderColor = ObsidianColors.Hairline,
        focusedTextColor = ObsidianColors.TextPrimary,
        unfocusedTextColor = ObsidianColors.TextPrimary,
        focusedLabelColor = ObsidianColors.EmeraldPrimary,
        unfocusedLabelColor = ObsidianColors.TextSecondary,
        cursorColor = ObsidianColors.EmeraldPrimary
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (editingRecurring != null) {
                        "Edit Recurring Rule"
                    } else {
                        "Add Recurring Rule"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    color = ObsidianColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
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

            // Expense / Income segmented pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(ObsidianColors.JadeSurface)
                    .border(1.dp, ObsidianColors.Hairline, RoundedCornerShape(14.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SegmentTabButton(
                    label = "Expense",
                    selected = type == "expense",
                    activeColor = ObsidianColors.Danger,
                    onClick = { type = "expense" },
                    modifier = Modifier.weight(1f)
                )
                SegmentTabButton(
                    label = "Income",
                    selected = type == "income",
                    activeColor = ObsidianColors.EmeraldPrimary,
                    onClick = { type = "income" },
                    modifier = Modifier.weight(1f)
                )
            }

            // Amount
            OutlinedTextField(
                value = amountText,
                onValueChange = { next ->
                    amountText = next
                    validationError = null
                },
                label = { Text("Amount (PHP)") },
                prefix = {
                    Text(
                        text = "₱",
                        style = MonoStyle,
                        color = if (type == "income") ObsidianColors.EmeraldPrimary else ObsidianColors.Danger
                    )
                },
                trailingIcon = {
                    IconButton(
                        onClick = { showCalculator = true },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Calculate,
                            contentDescription = "Calculator",
                            tint = ObsidianColors.EmeraldPrimary
                        )
                    }
                },
                textStyle = MonoStyle.copy(color = ObsidianColors.TextPrimary),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )

            // Description
            OutlinedTextField(
                value = description,
                onValueChange = {
                    description = it
                    validationError = null
                },
                label = { Text("Description") },
                placeholder = { Text("e.g. Netflix, Monthly Rent", color = ObsidianColors.TextMuted) },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )

            if (type == "expense") {
                CategoryDropdownField(
                    categories = categories,
                    selectedCategoryId = categoryId,
                    onSelect = { nextCatId ->
                        categoryId = nextCatId
                        if (!isEditing) {
                            val catName = categories.find { it.id == nextCatId }?.name
                            expenseClass = FinanceMath.defaultExpenseClassForCategory(catName)
                            hasUserOverriddenClass = false
                        }
                    },
                    fieldColors = fieldColors
                )

                // Essential / Non-Essential toggle
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Budget Type",
                        style = MaterialTheme.typography.labelLarge,
                        color = ObsidianColors.TextSecondary
                    )
                    ObsidianSegmentedPill(
                        options = listOf(
                            FinanceMath.EXPENSE_CLASS_ESSENTIAL to "Essential",
                            FinanceMath.EXPENSE_CLASS_NON_ESSENTIAL to "Non-Essential"
                        ),
                        selected = expenseClass,
                        onSelect = {
                            expenseClass = it
                            hasUserOverriddenClass = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                PaymentMethodDropdownField(
                    paymentMethods = paymentMethods,
                    selectedId = paymentMethodId,
                    onSelect = { paymentMethodId = it },
                    fieldColors = fieldColors
                )

                // Variable / Capped Bill toggle + Spillover Split
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ObsidianColors.JadeSurface)
                        .border(1.dp, ObsidianColors.Hairline, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { isVariableBill = !isVariableBill },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Variable / Capped Bill",
                                style = MaterialTheme.typography.labelLarge,
                                color = ObsidianColors.TextPrimary
                            )
                            Text(
                                text = "Reserve monthly cap; split leftover when settled",
                                style = MaterialTheme.typography.bodySmall,
                                color = ObsidianColors.TextSecondary
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = isVariableBill,
                            onCheckedChange = { isVariableBill = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ObsidianColors.TextOnAccent,
                                checkedTrackColor = ObsidianColors.ElectricViolet,
                                uncheckedThumbColor = ObsidianColors.TextSecondary,
                                uncheckedTrackColor = ObsidianColors.JadeMuted
                            )
                        )
                    }

                    if (isVariableBill) {
                        val wantsPct = spilloverWantsPct.roundToInt().coerceIn(0, 100)
                        val emergPct = 100 - wantsPct
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Leftover Split on Settle",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ObsidianColors.TextSecondary
                                )
                                Text(
                                    text = "$wantsPct% Wants / $emergPct% Emergency",
                                    style = MonoStyle.copy(fontWeight = FontWeight.SemiBold),
                                    color = ObsidianColors.EmeraldBright
                                )
                            }
                            Slider(
                                value = spilloverWantsPct,
                                onValueChange = { raw ->
                                    spilloverWantsPct = ((raw / 5f).roundToInt() * 5f).coerceIn(0f, 100f)
                                },
                                valueRange = 0f..100f,
                                colors = SliderDefaults.colors(
                                    thumbColor = ObsidianColors.EmeraldPrimary,
                                    activeTrackColor = ObsidianColors.EmeraldPrimary,
                                    inactiveTrackColor = ObsidianColors.JadeMuted
                                )
                            )
                        }
                    }
                }
            }

            // Active status row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ObsidianColors.JadeSurface)
                    .border(1.dp, ObsidianColors.Hairline, RoundedCornerShape(12.dp))
                    .clickable { isActive = !isActive }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Rule Status",
                        style = MaterialTheme.typography.labelLarge,
                        color = ObsidianColors.TextPrimary
                    )
                    Text(
                        text = if (isActive) "Active" else "Paused",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isActive) ObsidianColors.EmeraldPrimary else ObsidianColors.TextMuted
                    )
                }
                Switch(
                    checked = isActive,
                    onCheckedChange = { isActive = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ObsidianColors.TextOnAccent,
                        checkedTrackColor = ObsidianColors.EmeraldPrimary,
                        uncheckedThumbColor = ObsidianColors.TextSecondary,
                        uncheckedTrackColor = ObsidianColors.JadeMuted
                    )
                )
            }

            // Schedule frequency (5 options)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Schedule Frequency",
                    style = MaterialTheme.typography.labelLarge,
                    color = ObsidianColors.TextSecondary
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RECURRING_FREQUENCIES.forEach { (key, label) ->
                        val selected = frequencyType == key
                        FilterChip(
                            selected = selected,
                            onClick = {
                                frequencyType = key
                                if (key != "flexible_monthly" && startDate.isBlank()) {
                                    startDate = LocalDate.now().format(FinanceMath.ISO_DATE)
                                }
                            },
                            label = {
                                Text(
                                    text = label,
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
                            modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                        )
                    }
                }
            }

            if (frequencyType != "flexible_monthly") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (frequencyType == "interval" || frequencyType == "monthly") "Start Date" else "Anchor Date",
                                style = MaterialTheme.typography.labelMedium,
                                color = ObsidianColors.TextSecondary
                            )
                            OutlinedButton(
                                onClick = { showDatePicker = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 56.dp),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, ObsidianColors.Hairline),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = ObsidianColors.JadeSurface,
                                    contentColor = ObsidianColors.TextPrimary
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DateRange,
                                    contentDescription = null,
                                    tint = ObsidianColors.EmeraldPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = FinanceMath.formatDateDisplay(startDate, "MMM d, yyyy").ifEmpty { startDate },
                                    style = MonoStyle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (frequencyType == "interval") {
                            OutlinedTextField(
                                value = intervalDaysText,
                                onValueChange = {
                                    intervalDaysText = it.filter { ch -> ch.isDigit() }
                                    validationError = null
                                },
                                label = { Text("Every X Days") },
                                textStyle = MonoStyle.copy(color = ObsidianColors.TextPrimary),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                colors = fieldColors,
                                modifier = Modifier.weight(0.85f)
                            )
                        }
                    }

                    if (frequencyType in listOf("monthly", "semi_annual", "annual")) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(ObsidianColors.JadeSurface)
                                .border(1.dp, ObsidianColors.Hairline, RoundedCornerShape(12.dp))
                                .clickable { endOfMonth = !endOfMonth }
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "End of Month",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = ObsidianColors.TextPrimary
                                )
                                Text(
                                    text = "Always post on the last day of the month",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ObsidianColors.TextSecondary
                                )
                            }
                            Switch(
                                checked = endOfMonth,
                                onCheckedChange = { endOfMonth = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianColors.TextOnAccent,
                                    checkedTrackColor = ObsidianColors.EmeraldPrimary,
                                    uncheckedThumbColor = ObsidianColors.TextSecondary,
                                    uncheckedTrackColor = ObsidianColors.JadeMuted
                                )
                            )
                        }
                    }
                }
            }

            // Optional End Date
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "End Date (optional)",
                        style = MaterialTheme.typography.labelMedium,
                        color = ObsidianColors.TextSecondary
                    )
                    if (endDate.isNotBlank()) {
                        Text(
                            text = "Clear",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = ObsidianColors.EmeraldPrimary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    endDate = ""
                                    validationError = null
                                }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                OutlinedButton(
                    onClick = { showEndDatePicker = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, ObsidianColors.Hairline),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = ObsidianColors.JadeSurface,
                        contentColor = if (endDate.isBlank()) ObsidianColors.TextMuted else ObsidianColors.TextPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DateRange,
                        contentDescription = null,
                        tint = ObsidianColors.EmeraldPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (endDate.isBlank()) {
                            "No end date (ongoing)"
                        } else {
                            FinanceMath.formatDateDisplay(endDate, "MMM d, yyyy").ifEmpty { endDate }
                        },
                        style = MonoStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Derived Schedule Preview Banner
            val previewText = remember(frequencyType, startDate, endDate, endOfMonth, intervalDaysText) {
                buildSchedulePreview(frequencyType, startDate, endDate, endOfMonth, intervalDaysText)
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ObsidianColors.ElectricViolet.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, ObsidianColors.ElectricViolet.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = ObsidianColors.ElectricViolet,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = previewText,
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianColors.TextPrimary
                    )
                }
            }

            if (validationError != null) {
                Text(
                    text = validationError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianColors.Danger
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, ObsidianColors.Hairline),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = ObsidianColors.TextSecondary
                    )
                ) {
                    Text("Cancel", maxLines = 1)
                }

                EmeraldPrimaryButton(
                    text = if (editingRecurring != null) "Save Changes" else "Save Rule",
                    onClick = {
                        val parsedAmount = amountText.trim().toDoubleOrNull()
                        val parsedInterval = intervalDaysText.trim().toIntOrNull()
                        val parsedStart = FinanceMath.parseLocalDate(startDate)
                        val parsedEnd = FinanceMath.parseLocalDate(endDate)
                        when {
                            parsedAmount == null || parsedAmount <= 0.0 -> {
                                validationError = "Enter an amount greater than 0."
                            }
                            description.isBlank() -> {
                                validationError = "Enter a description."
                            }
                            walletId.isBlank() -> {
                                validationError = "Account wallet is not loaded yet. Please try again."
                            }
                            frequencyType == "interval" && (parsedInterval == null || parsedInterval < 1) -> {
                                validationError = "Interval days must be at least 1."
                            }
                            frequencyType != "flexible_monthly" && parsedStart != null && parsedEnd != null && parsedEnd.isBefore(parsedStart) -> {
                                validationError = "End date must be on or after start date."
                            }
                            else -> {
                                val anchorDay = (parsedStart ?: LocalDate.now()).dayOfMonth
                                val isFixedMonthPattern = frequencyType in listOf("monthly", "semi_annual", "annual")
                                val resolvedEndDate = endDate.trim().takeIf { it.isNotEmpty() }
                                onSave(
                                    type,
                                    parsedAmount,
                                    description.trim(),
                                    walletId,
                                    if (type == "income") null else categoryId.takeIf { it.isNotBlank() },
                                    if (type == "income") null else paymentMethodId.takeIf { it.isNotBlank() },
                                    frequencyType,
                                    if (isFixedMonthPattern) anchorDay else null,
                                    if (frequencyType == "flexible_monthly") null else startDate,
                                    if (frequencyType == "interval") parsedInterval else null,
                                    isActive,
                                    if (type == "income") FinanceMath.EXPENSE_CLASS_ESSENTIAL else expenseClass,
                                    if (isFixedMonthPattern) endOfMonth else false,
                                    if (type == "expense") isVariableBill else false,
                                    if (type == "expense" && isVariableBill) spilloverWantsPct.roundToInt().toDouble() else 50.0,
                                    resolvedEndDate
                                )
                            }
                        }
                    },
                    modifier = Modifier.weight(1.3f)
                )
            }
        }
    }

    if (showCalculator) {
        InlineCalculatorDialog(
            initialExpression = amountText,
            onApply = { evaluated ->
                amountText = if (evaluated % 1.0 == 0.0) {
                    evaluated.toLong().toString()
                } else {
                    String.format(Locale.US, "%.2f", evaluated)
                }
                showCalculator = false
            },
            onDismiss = { showCalculator = false }
        )
    }

    if (showDatePicker) {
        val initialMillis = remember(startDate) {
            val ld = FinanceMath.parseLocalDate(startDate) ?: LocalDate.now()
            ld.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            colors = DatePickerDefaults.colors(containerColor = ObsidianColors.JadeElevated),
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            val picked = Instant.ofEpochMilli(millis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                            startDate = picked.format(FinanceMath.ISO_DATE)
                            validationError = null
                        }
                        showDatePicker = false
                    }
                ) {
                    Text("OK", color = ObsidianColors.EmeraldPrimary)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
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

    if (showEndDatePicker) {
        val initialMillis = remember(endDate, startDate) {
            val ld = FinanceMath.parseLocalDate(endDate)
                ?: FinanceMath.parseLocalDate(startDate)
                ?: LocalDate.now()
            ld.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showEndDatePicker = false },
            colors = DatePickerDefaults.colors(containerColor = ObsidianColors.JadeElevated),
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            val picked = Instant.ofEpochMilli(millis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                            endDate = picked.format(FinanceMath.ISO_DATE)
                            validationError = null
                        }
                        showEndDatePicker = false
                    }
                ) {
                    Text("OK", color = ObsidianColors.EmeraldPrimary)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEndDatePicker = false }) {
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

@Composable
private fun SegmentTabButton(
    label: String,
    selected: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) activeColor.copy(alpha = 0.2f) else Color.Transparent)
            .border(
                width = 1.dp,
                color = if (selected) activeColor.copy(alpha = 0.6f) else Color.Transparent,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) activeColor else ObsidianColors.TextSecondary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) activeColor else ObsidianColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryDropdownField(
    categories: List<Category>,
    selectedCategoryId: String,
    onSelect: (String) -> Unit,
    fieldColors: androidx.compose.material3.TextFieldColors
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = categories.find { it.id == selectedCategoryId }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded }
    ) {
        OutlinedTextField(
            value = selected?.name ?: "Select Category",
            onValueChange = {},
            readOnly = true,
            label = { Text("Category") },
            leadingIcon = selected?.let { cat ->
                { CategoryIcon(categoryName = cat.name, storedIcon = cat.icon, size = 18.dp) }
            },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            colors = fieldColors,
            singleLine = true,
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth()
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = ObsidianColors.JadeElevated
        ) {
            categories.forEach { c ->
                DropdownMenuItem(
                    leadingIcon = {
                        CategoryIcon(categoryName = c.name, storedIcon = c.icon, size = 18.dp)
                    },
                    text = {
                        Text(
                            text = c.name,
                            color = ObsidianColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    onClick = {
                        onSelect(c.id)
                        expanded = false
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PaymentMethodDropdownField(
    paymentMethods: List<PaymentMethod>,
    selectedId: String,
    onSelect: (String) -> Unit,
    fieldColors: androidx.compose.material3.TextFieldColors
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = paymentMethods.find { it.id == selectedId }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded }
    ) {
        OutlinedTextField(
            value = selected?.label ?: "Select Payment Method",
            onValueChange = {},
            readOnly = true,
            label = { Text("Payment Method") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            colors = fieldColors,
            singleLine = true,
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth()
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = ObsidianColors.JadeElevated
        ) {
            paymentMethods.forEach { pm ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = pm.label,
                            color = ObsidianColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    onClick = {
                        onSelect(pm.id)
                        expanded = false
                    }
                )
            }
        }
    }
}
