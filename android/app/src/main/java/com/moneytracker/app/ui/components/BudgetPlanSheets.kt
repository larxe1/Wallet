package com.moneytracker.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.WarningAmber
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moneytracker.app.data.model.BucketTransfer
import com.moneytracker.app.data.model.BudgetPlanSummary
import com.moneytracker.app.data.model.BudgetSettings
import com.moneytracker.app.data.model.FlexiblePendingItem
import com.moneytracker.app.data.model.PaymentMethod
import com.moneytracker.app.data.model.SinkingFund
import com.moneytracker.app.domain.FinanceMath
import com.moneytracker.app.ui.theme.MonoStyle
import com.moneytracker.app.ui.theme.ObsidianColors
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private fun formatSheetDecimal(amount: Double): String {
    return if (amount % 1.0 == 0.0) {
        amount.toLong().toString()
    } else {
        String.format(Locale.US, "%.2f", amount).trimEnd('0').trimEnd('.')
    }
}

private fun sanitizeDecimalInput(raw: String): String {
    val cleaned = buildString {
        var dotSeen = false
        for (ch in raw) {
            if (ch.isDigit()) {
                append(ch)
            } else if (ch == '.' && !dotSeen) {
                dotSeen = true
                append(ch)
            }
        }
    }
    val dotIdx = cleaned.indexOf('.')
    return if (dotIdx >= 0 && cleaned.length > dotIdx + 3) {
        cleaned.substring(0, dotIdx + 3)
    } else {
        cleaned
    }
}

@Composable
private fun obsidianFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = ObsidianColors.EmeraldPrimary,
    unfocusedBorderColor = ObsidianColors.HairlineHover,
    focusedContainerColor = ObsidianColors.JadeElevated,
    unfocusedContainerColor = ObsidianColors.JadeElevated,
    focusedTextColor = ObsidianColors.TextPrimary,
    unfocusedTextColor = ObsidianColors.TextPrimary,
    cursorColor = ObsidianColors.EmeraldPrimary
)

@Composable
private fun SheetHeaderRow(
    title: String,
    onDismiss: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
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
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SheetDatePickerDialog(
    initialDateStr: String,
    onSelectDate: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val parsed = FinanceMath.parseLocalDate(initialDateStr) ?: LocalDate.now()
    val initialMillis = parsed.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val millis = datePickerState.selectedDateMillis
                    if (millis != null) {
                        val chosen = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        onSelectDate(chosen.format(FinanceMath.ISO_DATE))
                    }
                    onDismiss()
                },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Select", color = ObsidianColors.EmeraldPrimary, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancel", color = ObsidianColors.TextSecondary)
            }
        },
        colors = DatePickerDefaults.colors(containerColor = ObsidianColors.JadeElevated)
    ) {
        DatePicker(
            state = datePickerState,
            colors = DatePickerDefaults.colors(
                containerColor = ObsidianColors.JadeElevated,
                titleContentColor = ObsidianColors.TextPrimary,
                headlineContentColor = ObsidianColors.TextPrimary,
                weekdayContentColor = ObsidianColors.TextMuted,
                dayContentColor = ObsidianColors.TextPrimary,
                selectedDayContainerColor = ObsidianColors.EmeraldPrimary,
                selectedDayContentColor = ObsidianColors.TextOnAccent,
                todayDateBorderColor = ObsidianColors.EmeraldPrimary,
                todayContentColor = ObsidianColors.EmeraldPrimary
            )
        )
    }
}

/**
 * Configures Emergency Fund allocation (% or fixed ₱), saved balance/target,
 * and default variable bill spillover split.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmergencyFundSheet(
    settings: BudgetSettings,
    moneyLeftToAllocate: Double,
    isPrivacyMode: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        emergencyMode: String,
        emergencyValue: Double,
        emergencyCurrentBalance: Double,
        emergencyTarget: Double,
        defaultSpilloverWantsPct: Double,
        groceryBudget: Double,
        utilitiesBudget: Double,
        onComplete: (Boolean) -> Unit
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var mode by remember(settings) {
        mutableStateOf(
            if (settings.emergencyMode.equals("fixed", ignoreCase = true)) "fixed" else "percent"
        )
    }
    var valueText by remember(settings) {
        mutableStateOf(formatSheetDecimal(settings.emergencyValue))
    }
    var groceryBudgetText by remember(settings) {
        mutableStateOf(formatSheetDecimal(settings.groceryBudget))
    }
    var utilitiesBudgetText by remember(settings) {
        mutableStateOf(formatSheetDecimal(settings.utilitiesBudget))
    }
    var balanceText by remember(settings) {
        mutableStateOf(formatSheetDecimal(settings.emergencyCurrentBalance))
    }
    var targetText by remember(settings) {
        mutableStateOf(formatSheetDecimal(settings.emergencyTarget))
    }
    var spilloverPct by remember(settings) {
        mutableFloatStateOf(settings.defaultSpilloverWantsPct.toFloat().coerceIn(0f, 100f))
    }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    val parsedVal = valueText.toDoubleOrNull() ?: 0.0
    val parsedGrocery = (groceryBudgetText.toDoubleOrNull() ?: settings.groceryBudget).coerceAtLeast(0.0)
    val parsedUtilities = (utilitiesBudgetText.toDoubleOrNull() ?: settings.utilitiesBudget).coerceAtLeast(0.0)
    val pool = max(
        0.0,
        moneyLeftToAllocate -
            (parsedGrocery - settings.groceryBudget) -
            (parsedUtilities - settings.utilitiesBudget)
    )
    val previewAllocation = if (mode == "fixed") {
        min(pool, max(0.0, parsedVal))
    } else {
        pool * (parsedVal.coerceIn(0.0, 100.0) / 100.0)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianColors.JadeSurface,
        contentColor = ObsidianColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SheetHeaderRow(title = "Budget & Emergency Settings", onDismiss = onDismiss)

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Monthly Grocery Budget",
                        style = MaterialTheme.typography.labelMedium,
                        color = ObsidianColors.TextSecondary
                    )
                    Text(
                        text = FinanceMath.formatPhpCurrency(parsedGrocery, masked = isPrivacyMode),
                        style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                        color = ObsidianColors.EmeraldPrimary
                    )
                }
                OutlinedTextField(
                    value = groceryBudgetText,
                    onValueChange = {
                        groceryBudgetText = sanitizeDecimalInput(it)
                        errorMessage = null
                    },
                    singleLine = true,
                    placeholder = { Text("8000", color = ObsidianColors.TextMuted) },
                    prefix = { Text("₱", style = MonoStyle, color = ObsidianColors.TextSecondary) },
                    textStyle = MonoStyle.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    colors = obsidianFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Slider(
                    value = parsedGrocery.coerceIn(0.0, 30000.0).toFloat(),
                    onValueChange = { raw ->
                        val snapped = ((raw / 500f).roundToInt() * 500).coerceIn(0, 30000)
                        groceryBudgetText = snapped.toString()
                        errorMessage = null
                    },
                    valueRange = 0f..30000f,
                    steps = 59,
                    colors = SliderDefaults.colors(
                        thumbColor = ObsidianColors.EmeraldPrimary,
                        activeTrackColor = ObsidianColors.EmeraldPrimary,
                        inactiveTrackColor = ObsidianColors.JadeMuted
                    )
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Monthly Utilities / Bills Budget",
                        style = MaterialTheme.typography.labelMedium,
                        color = ObsidianColors.TextSecondary
                    )
                    Text(
                        text = FinanceMath.formatPhpCurrency(parsedUtilities, masked = isPrivacyMode),
                        style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                        color = ObsidianColors.EmeraldPrimary
                    )
                }
                OutlinedTextField(
                    value = utilitiesBudgetText,
                    onValueChange = {
                        utilitiesBudgetText = sanitizeDecimalInput(it)
                        errorMessage = null
                    },
                    singleLine = true,
                    placeholder = { Text("0", color = ObsidianColors.TextMuted) },
                    prefix = { Text("₱", style = MonoStyle, color = ObsidianColors.TextSecondary) },
                    textStyle = MonoStyle.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    colors = obsidianFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Slider(
                    value = parsedUtilities.coerceIn(0.0, 30000.0).toFloat(),
                    onValueChange = { raw ->
                        val snapped = ((raw / 500f).roundToInt() * 500).coerceIn(0, 30000)
                        utilitiesBudgetText = snapped.toString()
                        errorMessage = null
                    },
                    valueRange = 0f..30000f,
                    steps = 59,
                    colors = SliderDefaults.colors(
                        thumbColor = ObsidianColors.EmeraldPrimary,
                        activeTrackColor = ObsidianColors.EmeraldPrimary,
                        inactiveTrackColor = ObsidianColors.JadeMuted
                    )
                )
                Text(
                    text = "Set above ₱0 to track unlinked Bills/Utilities outside Wants (0 keeps them in Wants).",
                    style = MaterialTheme.typography.labelSmall,
                    color = ObsidianColors.TextMuted
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Emergency Allocation Mode",
                    style = MaterialTheme.typography.labelMedium,
                    color = ObsidianColors.TextSecondary
                )
                ObsidianSegmentedPill(
                    options = listOf(
                        "percent" to "Percent (%)",
                        "fixed" to "Fixed (₱)"
                    ),
                    selected = mode,
                    onSelect = { next ->
                        if (next != mode) {
                            mode = next
                            if (next == "percent" && (valueText.toDoubleOrNull() ?: 0.0) > 100.0) {
                                valueText = "20"
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = if (mode == "percent") "Percentage of Money Left (%)" else "Fixed Monthly Amount (₱)",
                    style = MaterialTheme.typography.labelMedium,
                    color = ObsidianColors.TextSecondary
                )
                OutlinedTextField(
                    value = valueText,
                    onValueChange = {
                        valueText = sanitizeDecimalInput(it)
                        errorMessage = null
                    },
                    singleLine = true,
                    placeholder = { Text(if (mode == "percent") "20" else "5000", color = ObsidianColors.TextMuted) },
                    prefix = if (mode == "fixed") {
                        { Text("₱", style = MonoStyle, color = ObsidianColors.TextSecondary) }
                    } else null,
                    suffix = if (mode == "percent") {
                        { Text("%", style = MonoStyle, color = ObsidianColors.TextSecondary) }
                    } else null,
                    textStyle = MonoStyle.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    colors = obsidianFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (mode == "percent") {
                    Slider(
                        value = parsedVal.coerceIn(0.0, 100.0).toFloat(),
                        onValueChange = { raw ->
                            valueText = raw.roundToInt().coerceIn(0, 100).toString()
                            errorMessage = null
                        },
                        valueRange = 0f..100f,
                        colors = SliderDefaults.colors(
                            thumbColor = ObsidianColors.EmeraldPrimary,
                            activeTrackColor = ObsidianColors.EmeraldPrimary,
                            inactiveTrackColor = ObsidianColors.JadeMuted
                        )
                    )
                }
                Text(
                    text = "Estimated this month: ${FinanceMath.formatPhpCurrency(previewAllocation, masked = isPrivacyMode)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianColors.EmeraldPrimary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Current Balance",
                        style = MaterialTheme.typography.labelMedium,
                        color = ObsidianColors.TextSecondary
                    )
                    OutlinedTextField(
                        value = balanceText,
                        onValueChange = { balanceText = sanitizeDecimalInput(it) },
                        singleLine = true,
                        prefix = { Text("₱", style = MonoStyle, color = ObsidianColors.TextSecondary) },
                        textStyle = MonoStyle.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(14.dp),
                        colors = obsidianFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Goal Target",
                        style = MaterialTheme.typography.labelMedium,
                        color = ObsidianColors.TextSecondary
                    )
                    OutlinedTextField(
                        value = targetText,
                        onValueChange = { targetText = sanitizeDecimalInput(it) },
                        singleLine = true,
                        prefix = { Text("₱", style = MonoStyle, color = ObsidianColors.TextSecondary) },
                        textStyle = MonoStyle.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(14.dp),
                        colors = obsidianFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            val wantsPctInt = spilloverPct.roundToInt().coerceIn(0, 100)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Default Variable Bill Spillover",
                        style = MaterialTheme.typography.labelMedium,
                        color = ObsidianColors.TextSecondary
                    )
                    Text(
                        text = "${wantsPctInt}% Wants / ${100 - wantsPctInt}% Emergency",
                        style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                        color = ObsidianColors.EmeraldPrimary
                    )
                }
                Slider(
                    value = spilloverPct,
                    onValueChange = { spilloverPct = (it / 5f).roundToInt() * 5f },
                    valueRange = 0f..100f,
                    steps = 19,
                    colors = SliderDefaults.colors(
                        thumbColor = ObsidianColors.EmeraldPrimary,
                        activeTrackColor = ObsidianColors.EmeraldPrimary,
                        inactiveTrackColor = ObsidianColors.JadeMuted
                    )
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Monthly Utilities / Bills Budget",
                        style = MaterialTheme.typography.labelMedium,
                        color = ObsidianColors.TextSecondary
                    )
                    Text(
                        text = FinanceMath.formatPhpCurrency(parsedUtilities, masked = isPrivacyMode),
                        style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                        color = ObsidianColors.EmeraldPrimary
                    )
                }
                OutlinedTextField(
                    value = utilitiesBudgetText,
                    onValueChange = {
                        utilitiesBudgetText = sanitizeDecimalInput(it)
                        errorMessage = null
                    },
                    singleLine = true,
                    placeholder = { Text("0", color = ObsidianColors.TextMuted) },
                    prefix = { Text("₱", style = MonoStyle, color = ObsidianColors.TextSecondary) },
                    textStyle = MonoStyle.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    colors = obsidianFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Slider(
                    value = parsedUtilities.coerceIn(0.0, 30000.0).toFloat(),
                    onValueChange = { raw ->
                        val snapped = ((raw / 500f).roundToInt() * 500).coerceIn(0, 30000)
                        utilitiesBudgetText = snapped.toString()
                        errorMessage = null
                    },
                    valueRange = 0f..30000f,
                    steps = 59,
                    colors = SliderDefaults.colors(
                        thumbColor = ObsidianColors.EmeraldPrimary,
                        activeTrackColor = ObsidianColors.EmeraldPrimary,
                        inactiveTrackColor = ObsidianColors.JadeMuted
                    )
                )
                Text(
                    text = "Set above ₱0 to track unlinked Bills/Utilities outside Wants (0 keeps them in Wants).",
                    style = MaterialTheme.typography.labelSmall,
                    color = ObsidianColors.TextMuted
                )
            }

            if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianColors.Danger
                )
            }

            EmeraldPrimaryButton(
                text = if (isSaving) "Saving..." else "Save Settings",
                enabled = !isSaving,
                onClick = {
                    val gb = groceryBudgetText.toDoubleOrNull()
                    if (gb == null || gb < 0.0) {
                        errorMessage = "Enter a valid non-negative grocery budget."
                        return@EmeraldPrimaryButton
                    }
                    val ub = utilitiesBudgetText.toDoubleOrNull()
                    if (ub == null || ub < 0.0) {
                        errorMessage = "Enter a valid non-negative utilities budget."
                        return@EmeraldPrimaryButton
                    }
                    val v = valueText.toDoubleOrNull()
                    if (v == null || v < 0.0) {
                        errorMessage = "Enter a valid non-negative allocation value."
                        return@EmeraldPrimaryButton
                    }
                    if (mode == "percent" && v > 100.0) {
                        errorMessage = "Percentage must be between 0 and 100."
                        return@EmeraldPrimaryButton
                    }
                    val curBal = (balanceText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
                    val tgt = (targetText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
                    isSaving = true
                    onSave(mode, v, curBal, tgt, wantsPctInt.toDouble(), gb, ub) { ok ->
                        isSaving = false
                        if (ok) onDismiss()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * Add or Edit a Sinking Fund (e.g. Insurance Apr 4, Car PMS Aug 4).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SinkingFundFormSheet(
    editingFund: SinkingFund? = null,
    selectedYear: Int,
    selectedMonth: Int,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        targetAmount: Double,
        savedAmount: Double,
        targetDate: String,
        cadence: String,
        monthlyOverride: Double?,
        isActive: Boolean,
        onComplete: (Boolean) -> Unit
    ) -> Unit,
    onDelete: ((id: String) -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isEditing = editingFund != null

    var name by remember(editingFund?.id) { mutableStateOf(editingFund?.name.orEmpty()) }
    var targetText by remember(editingFund?.id) {
        mutableStateOf(editingFund?.targetAmount?.let { formatSheetDecimal(it) }.orEmpty())
    }
    var savedText by remember(editingFund?.id) {
        mutableStateOf(editingFund?.savedAmount?.let { formatSheetDecimal(it) } ?: "0")
    }
    var targetDateStr by remember(editingFund?.id) {
        mutableStateOf(
            editingFund?.targetDate?.take(10)
                ?: LocalDate.now().plusMonths(4).format(FinanceMath.ISO_DATE)
        )
    }
    var cadence by remember(editingFund?.id) {
        mutableStateOf(editingFund?.cadence ?: "one_time")
    }
    var overrideText by remember(editingFund?.id) {
        mutableStateOf(editingFund?.monthlyOverride?.let { formatSheetDecimal(it) }.orEmpty())
    }
    var isActive by remember(editingFund?.id) {
        mutableStateOf(editingFund?.isActive ?: true)
    }
    var showDatePicker by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    val parsedTarget = targetText.toDoubleOrNull() ?: 0.0
    val parsedSaved = savedText.toDoubleOrNull() ?: 0.0
    val parsedOverride = overrideText.toDoubleOrNull()
    val parsedTargetDate = FinanceMath.parseLocalDate(targetDateStr)
    val monthsRemaining = if (parsedTargetDate != null) {
        FinanceMath.monthsInclusive(
            YearMonth.of(selectedYear, selectedMonth),
            YearMonth.of(parsedTargetDate.year, parsedTargetDate.monthValue)
        )
    } else {
        1
    }
    val autoMonthly = max(0.0, parsedTarget - parsedSaved) / max(1, monthsRemaining)
    val effectiveMonthly = parsedOverride?.coerceAtLeast(0.0) ?: autoMonthly

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianColors.JadeSurface,
        contentColor = ObsidianColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SheetHeaderRow(
                title = if (isEditing) "Edit Sinking Fund" else "New Sinking Fund",
                onDismiss = onDismiss
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Fund Name",
                    style = MaterialTheme.typography.labelMedium,
                    color = ObsidianColors.TextSecondary
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        errorMessage = null
                    },
                    singleLine = true,
                    placeholder = { Text("e.g. Car Insurance, Car PMS", color = ObsidianColors.TextMuted) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    shape = RoundedCornerShape(14.dp),
                    colors = obsidianFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Target Amount",
                        style = MaterialTheme.typography.labelMedium,
                        color = ObsidianColors.TextSecondary
                    )
                    OutlinedTextField(
                        value = targetText,
                        onValueChange = {
                            targetText = sanitizeDecimalInput(it)
                            errorMessage = null
                        },
                        singleLine = true,
                        prefix = { Text("₱", style = MonoStyle, color = ObsidianColors.TextSecondary) },
                        textStyle = MonoStyle.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(14.dp),
                        colors = obsidianFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Saved So Far",
                        style = MaterialTheme.typography.labelMedium,
                        color = ObsidianColors.TextSecondary
                    )
                    OutlinedTextField(
                        value = savedText,
                        onValueChange = { savedText = sanitizeDecimalInput(it) },
                        singleLine = true,
                        prefix = { Text("₱", style = MonoStyle, color = ObsidianColors.TextSecondary) },
                        textStyle = MonoStyle.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(14.dp),
                        colors = obsidianFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Target Date",
                    style = MaterialTheme.typography.labelMedium,
                    color = ObsidianColors.TextSecondary
                )
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { showDatePicker = true },
                    shape = RoundedCornerShape(14.dp),
                    color = ObsidianColors.JadeElevated,
                    border = BorderStroke(1.dp, ObsidianColors.HairlineHover)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = FinanceMath.formatDateDisplay(targetDateStr).ifBlank { targetDateStr },
                            style = MonoStyle.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
                            color = ObsidianColors.TextPrimary
                        )
                        Icon(
                            imageVector = Icons.Rounded.CalendarToday,
                            contentDescription = "Choose target date",
                            tint = ObsidianColors.EmeraldPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Cadence",
                    style = MaterialTheme.typography.labelMedium,
                    color = ObsidianColors.TextSecondary
                )
                ObsidianSegmentedPill(
                    options = listOf(
                        "one_time" to "One-time",
                        "semi_annual" to "Semi-Annual",
                        "annual" to "Annual"
                    ),
                    selected = cadence,
                    onSelect = { cadence = it },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Monthly Override (optional)",
                    style = MaterialTheme.typography.labelMedium,
                    color = ObsidianColors.TextSecondary
                )
                OutlinedTextField(
                    value = overrideText,
                    onValueChange = { overrideText = sanitizeDecimalInput(it) },
                    singleLine = true,
                    placeholder = { Text("Auto: ${FinanceMath.formatPhpCurrency(autoMonthly)}/mo", color = ObsidianColors.TextMuted) },
                    prefix = { Text("₱", style = MonoStyle, color = ObsidianColors.TextSecondary) },
                    textStyle = MonoStyle.copy(fontSize = 15.sp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    colors = obsidianFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Monthly set-aside: ${FinanceMath.formatPhpCurrency(effectiveMonthly)}/mo ($monthsRemaining mo remaining)",
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianColors.EmeraldPrimary
                )
            }

            if (isEditing) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Active in monthly plan",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ObsidianColors.TextPrimary
                    )
                    Switch(
                        checked = isActive,
                        onCheckedChange = { isActive = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ObsidianColors.TextOnAccent,
                            checkedTrackColor = ObsidianColors.EmeraldPrimary,
                            uncheckedThumbColor = ObsidianColors.TextSecondary,
                            uncheckedTrackColor = ObsidianColors.JadeElevated
                        )
                    )
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianColors.Danger
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isEditing && editingFund != null && onDelete != null) {
                    OutlinedButton(
                        onClick = { showDeleteConfirm = true },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ObsidianColors.Danger.copy(alpha = 0.45f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ObsidianColors.Danger),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete fund",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                EmeraldPrimaryButton(
                    text = if (isSaving) "Saving..." else if (isEditing) "Save Changes" else "Add Fund",
                    enabled = !isSaving,
                    onClick = {
                        val trimmedName = name.trim()
                        if (trimmedName.isEmpty()) {
                            errorMessage = "Please enter a fund name."
                            return@EmeraldPrimaryButton
                        }
                        val tgt = targetText.toDoubleOrNull()
                        if (tgt == null || tgt <= 0.0) {
                            errorMessage = "Target amount must be greater than 0."
                            return@EmeraldPrimaryButton
                        }
                        val saved = (savedText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
                        val overrideVal = overrideText.toDoubleOrNull()?.coerceAtLeast(0.0)
                        isSaving = true
                        onSave(trimmedName, tgt, saved, targetDateStr, cadence, overrideVal, isActive) { ok ->
                            isSaving = false
                            if (ok) onDismiss()
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    if (showDatePicker) {
        SheetDatePickerDialog(
            initialDateStr = targetDateStr,
            onSelectDate = { targetDateStr = it },
            onDismiss = { showDatePicker = false }
        )
    }

    if (showDeleteConfirm && editingFund != null && onDelete != null) {
        ConfirmDeleteDialog(
            title = "Delete Sinking Fund",
            message = "Remove \"${editingFund.name}\" from your budget plan?",
            onConfirm = {
                showDeleteConfirm = false
                onDelete(editingFund.id)
                onDismiss()
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }
}

/**
 * Quick +Top Up sheet for adding saved progress to an existing sinking fund.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SinkingFundTopUpSheet(
    fund: SinkingFund,
    isPrivacyMode: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (newSavedAmount: Double, onComplete: (Boolean) -> Unit) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var topUpText by remember(fund.id) { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    val addAmount = topUpText.toDoubleOrNull() ?: 0.0
    val newTotal = fund.savedAmount + max(0.0, addAmount)
    val quickAmounts = listOf(500.0, 1000.0, 2000.0, 5000.0)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianColors.JadeSurface,
        contentColor = ObsidianColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SheetHeaderRow(title = "Top Up · ${fund.name}", onDismiss = onDismiss)

            Text(
                text = "Current: ${FinanceMath.formatPhpCurrency(fund.savedAmount, masked = isPrivacyMode)} of ${FinanceMath.formatPhpCurrency(fund.targetAmount, masked = isPrivacyMode)}",
                style = MaterialTheme.typography.bodyMedium,
                color = ObsidianColors.TextSecondary
            )

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(quickAmounts) { amt ->
                    FilterChip(
                        selected = addAmount == amt,
                        onClick = {
                            topUpText = formatSheetDecimal(amt)
                            errorMessage = null
                        },
                        label = {
                            Text(
                                text = "+₱${amt.toInt()}",
                                style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = ObsidianColors.JadeElevated,
                            labelColor = ObsidianColors.TextSecondary,
                            selectedContainerColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.2f),
                            selectedLabelColor = ObsidianColors.EmeraldPrimary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = addAmount == amt,
                            borderColor = ObsidianColors.Hairline,
                            selectedBorderColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.6f)
                        ),
                        modifier = Modifier.heightIn(min = 40.dp)
                    )
                }
            }

            OutlinedTextField(
                value = topUpText,
                onValueChange = {
                    topUpText = sanitizeDecimalInput(it)
                    errorMessage = null
                },
                singleLine = true,
                placeholder = { Text("Enter amount to add", color = ObsidianColors.TextMuted) },
                prefix = { Text("₱", style = MonoStyle, color = ObsidianColors.TextSecondary) },
                textStyle = MonoStyle.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(14.dp),
                colors = obsidianFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = "New saved balance: ${FinanceMath.formatPhpCurrency(newTotal, masked = isPrivacyMode)}",
                style = MaterialTheme.typography.bodySmall,
                color = ObsidianColors.EmeraldPrimary
            )

            if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianColors.Danger
                )
            }

            EmeraldPrimaryButton(
                text = if (isSaving) "Updating..." else "Add Top Up",
                enabled = !isSaving,
                onClick = {
                    val delta = topUpText.toDoubleOrNull()
                    if (delta == null || delta <= 0.0) {
                        errorMessage = "Enter a positive amount to top up."
                        return@EmeraldPrimaryButton
                    }
                    isSaving = true
                    onConfirm(fund.savedAmount + delta) { ok ->
                        isSaving = false
                        if (ok) onDismiss()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * Quick confirm sheet to log a Flexible Monthly recurring income or expense.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FlexibleRecurringLogSheet(
    item: FlexiblePendingItem,
    paymentMethods: List<PaymentMethod>,
    selectedYear: Int,
    selectedMonth: Int,
    onDismiss: () -> Unit,
    onConfirm: (amount: Double, dateStr: String, paymentMethodId: String?, onComplete: (Boolean) -> Unit) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val rule = item.rule
    val isIncome = rule.type.equals("income", ignoreCase = true)

    var amountText by remember(rule.id) {
        mutableStateOf(formatSheetDecimal(rule.amount))
    }
    var dateStr by remember(rule.id, selectedYear, selectedMonth) {
        val today = LocalDate.now()
        val initial = if (today.year == selectedYear && today.monthValue == selectedMonth) {
            today
        } else {
            val ym = YearMonth.of(selectedYear, selectedMonth.coerceIn(1, 12))
            ym.atDay(min(today.dayOfMonth, ym.lengthOfMonth()))
        }
        mutableStateOf(initial.format(FinanceMath.ISO_DATE))
    }
    var selectedPmId by remember(rule.id) {
        mutableStateOf(rule.paymentMethodId)
    }
    var showDatePicker by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    val parsedDate = FinanceMath.parseLocalDate(dateStr)
    val isBeforeFloor = parsedDate != null && FinanceMath.isBeforeMonthFloor(parsedDate.year, parsedDate.monthValue)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianColors.JadeSurface,
        contentColor = ObsidianColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SheetHeaderRow(
                title = if (isIncome) "Mark Received" else "Mark Paid",
                onDismiss = onDismiss
            )

            Text(
                text = rule.description?.takeIf { it.isNotBlank() }
                    ?: rule.categories?.name
                    ?: if (isIncome) "Flexible Income" else "Flexible Expense",
                style = MaterialTheme.typography.titleMedium,
                color = ObsidianColors.TextPrimary
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Amount",
                    style = MaterialTheme.typography.labelMedium,
                    color = ObsidianColors.TextSecondary
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = {
                        amountText = sanitizeDecimalInput(it)
                        errorMessage = null
                    },
                    singleLine = true,
                    prefix = { Text("₱", style = MonoStyle, color = ObsidianColors.TextSecondary) },
                    textStyle = MonoStyle.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    colors = obsidianFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Date",
                    style = MaterialTheme.typography.labelMedium,
                    color = ObsidianColors.TextSecondary
                )
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { showDatePicker = true },
                    shape = RoundedCornerShape(14.dp),
                    color = ObsidianColors.JadeElevated,
                    border = BorderStroke(1.dp, ObsidianColors.HairlineHover)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = FinanceMath.formatDateDisplay(dateStr).ifBlank { dateStr },
                            style = MonoStyle.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
                            color = ObsidianColors.TextPrimary
                        )
                        Icon(
                            imageVector = Icons.Rounded.CalendarToday,
                            contentDescription = "Select date",
                            tint = ObsidianColors.EmeraldPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (isBeforeFloor) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ObsidianColors.Warning.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, ObsidianColors.Warning.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = ObsidianColors.Warning,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Date is before Dec 2026 and will be hidden from monthly views.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianColors.Warning
                        )
                    }
                }
            }

            if (!isIncome && paymentMethods.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Payment Method",
                        style = MaterialTheme.typography.labelMedium,
                        color = ObsidianColors.TextSecondary
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            val noneSelected = selectedPmId.isNullOrBlank()
                            FilterChip(
                                selected = noneSelected,
                                onClick = { selectedPmId = null },
                                label = { Text("None") },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = ObsidianColors.JadeElevated,
                                    labelColor = ObsidianColors.TextSecondary,
                                    selectedContainerColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.2f),
                                    selectedLabelColor = ObsidianColors.EmeraldPrimary
                                ),
                                modifier = Modifier.heightIn(min = 40.dp)
                            )
                        }
                        items(paymentMethods, key = { it.id }) { pm ->
                            val selected = selectedPmId == pm.id
                            FilterChip(
                                selected = selected,
                                onClick = { selectedPmId = pm.id },
                                label = { Text(pm.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = ObsidianColors.JadeElevated,
                                    labelColor = ObsidianColors.TextSecondary,
                                    selectedContainerColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.2f),
                                    selectedLabelColor = ObsidianColors.EmeraldPrimary
                                ),
                                modifier = Modifier.heightIn(min = 40.dp)
                            )
                        }
                    }
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianColors.Danger
                )
            }

            EmeraldPrimaryButton(
                text = if (isSaving) "Saving..." else if (isIncome) "Confirm Received" else "Confirm Paid",
                enabled = !isSaving,
                onClick = {
                    val amt = amountText.toDoubleOrNull()
                    if (amt == null || amt <= 0.0) {
                        errorMessage = "Enter a valid amount greater than 0."
                        return@EmeraldPrimaryButton
                    }
                    isSaving = true
                    onConfirm(amt, dateStr, if (isIncome) null else selectedPmId) { ok ->
                        isSaving = false
                        if (ok) onDismiss()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    if (showDatePicker) {
        SheetDatePickerDialog(
            initialDateStr = dateStr,
            onSelectDate = { dateStr = it },
            onDismiss = { showDatePicker = false }
        )
    }
}

private val TRANSFER_FROM_OPTIONS = listOf(
    FinanceMath.BUCKET_EMERGENCY to "Emergency Fund",
    FinanceMath.BUCKET_GROCERY to "Grocery",
    FinanceMath.BUCKET_UTILITIES to "Utilities / Bills",
    FinanceMath.BUCKET_WANTS to "Wants",
    FinanceMath.BUCKET_SINKING to "Sinking Fund",
    FinanceMath.BUCKET_MONTHLY_EF_PLAN to "Monthly EF Plan"
)

private val TRANSFER_TO_OPTIONS = listOf(
    FinanceMath.BUCKET_EMERGENCY to "Emergency Fund",
    FinanceMath.BUCKET_GROCERY to "Grocery",
    FinanceMath.BUCKET_UTILITIES to "Utilities / Bills",
    FinanceMath.BUCKET_WANTS to "Wants",
    FinanceMath.BUCKET_SINKING to "Sinking Fund"
)

private fun transferBucketLabel(
    bucket: String,
    fundId: String?,
    fundsById: Map<String, SinkingFund>
): String {
    val base = TRANSFER_FROM_OPTIONS.firstOrNull { it.first == bucket }?.second ?: bucket
    if (bucket == FinanceMath.BUCKET_SINKING && !fundId.isNullOrBlank()) {
        val name = fundsById[fundId]?.name
        if (!name.isNullOrBlank()) return "$base ($name)"
    }
    return base
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BucketTransferSheet(
    plan: BudgetPlanSummary,
    sinkingFunds: List<SinkingFund>,
    recentTransfers: List<BucketTransfer>,
    isPrivacyMode: Boolean,
    initialFromBucket: String = FinanceMath.BUCKET_WANTS,
    initialToBucket: String = FinanceMath.BUCKET_EMERGENCY,
    onDismiss: () -> Unit,
    onAddTransfer: (
        transferDate: String,
        fromBucket: String,
        fromSinkingFundId: String?,
        toBucket: String,
        toSinkingFundId: String?,
        amount: Double,
        note: String?,
        onComplete: (Boolean) -> Unit
    ) -> Unit,
    onDeleteTransfer: (id: String, onComplete: (Boolean) -> Unit) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val activeFunds = remember(sinkingFunds) { sinkingFunds.filter { it.isActive } }
    val fundsById = remember(sinkingFunds) { sinkingFunds.associateBy { it.id } }

    var fromBucket by remember { mutableStateOf(initialFromBucket) }
    var fromFundId by remember(activeFunds) { mutableStateOf(activeFunds.firstOrNull()?.id.orEmpty()) }
    var toBucket by remember { mutableStateOf(initialToBucket) }
    var toFundId by remember(activeFunds) { mutableStateOf(activeFunds.firstOrNull()?.id.orEmpty()) }
    var amountText by remember { mutableStateOf("") }
    var dateStr by remember { mutableStateOf(LocalDate.now().format(FinanceMath.ISO_DATE)) }
    var note by remember { mutableStateOf("") }
    var showDatePicker by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }
    var deletingId by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianColors.JadeSurface,
        contentColor = ObsidianColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SheetHeaderRow(title = "Transfer Between Buckets", onDismiss = onDismiss)

            // From Bucket
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "From Bucket",
                    style = MaterialTheme.typography.labelMedium,
                    color = ObsidianColors.TextSecondary
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TRANSFER_FROM_OPTIONS.forEach { (key, label) ->
                        val selected = fromBucket == key
                        FilterChip(
                            selected = selected,
                            onClick = {
                                fromBucket = key
                                errorMessage = null
                                if (key == FinanceMath.BUCKET_MONTHLY_EF_PLAN) {
                                    toBucket = FinanceMath.BUCKET_EMERGENCY
                                    if (amountText.isBlank() && plan.monthEmergencyPlanRemaining > 0.0) {
                                        amountText = formatSheetDecimal(plan.monthEmergencyPlanRemaining)
                                    }
                                }
                            },
                            label = { Text(label, maxLines = 1) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ObsidianColors.JadeElevated,
                                labelColor = ObsidianColors.TextSecondary,
                                selectedContainerColor = ObsidianColors.EmeraldPrimary.copy(alpha = 0.2f),
                                selectedLabelColor = ObsidianColors.EmeraldPrimary
                            ),
                            modifier = Modifier.heightIn(min = 38.dp)
                        )
                    }
                }
                if (fromBucket == FinanceMath.BUCKET_SINKING) {
                    SinkingFundPickerRow(
                        funds = activeFunds,
                        selectedId = fromFundId,
                        onSelect = {
                            fromFundId = it
                            errorMessage = null
                        }
                    )
                }
            }

            // Swap Button Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable {
                            if (fromBucket != FinanceMath.BUCKET_MONTHLY_EF_PLAN) {
                                val oldFrom = fromBucket
                                val oldFromFund = fromFundId
                                fromBucket = toBucket
                                fromFundId = toFundId
                                toBucket = oldFrom
                                toFundId = oldFromFund
                                errorMessage = null
                            }
                        },
                    shape = RoundedCornerShape(999.dp),
                    color = ObsidianColors.JadeElevated,
                    border = BorderStroke(1.dp, ObsidianColors.HairlineHover)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapVert,
                            contentDescription = "Swap buckets",
                            tint = if (fromBucket == FinanceMath.BUCKET_MONTHLY_EF_PLAN) {
                                ObsidianColors.TextMuted
                            } else {
                                ObsidianColors.EmeraldPrimary
                            },
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Swap",
                            style = MaterialTheme.typography.labelMedium,
                            color = ObsidianColors.TextSecondary
                        )
                    }
                }
            }

            // To Bucket
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "To Bucket",
                    style = MaterialTheme.typography.labelMedium,
                    color = ObsidianColors.TextSecondary
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TRANSFER_TO_OPTIONS.forEach { (key, label) ->
                        val selected = toBucket == key
                        FilterChip(
                            selected = selected,
                            onClick = {
                                toBucket = key
                                errorMessage = null
                            },
                            label = { Text(label, maxLines = 1) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ObsidianColors.JadeElevated,
                                labelColor = ObsidianColors.TextSecondary,
                                selectedContainerColor = ObsidianColors.ElectricViolet.copy(alpha = 0.22f),
                                selectedLabelColor = ObsidianColors.TextPrimary
                            ),
                            modifier = Modifier.heightIn(min = 38.dp)
                        )
                    }
                }
                if (toBucket == FinanceMath.BUCKET_SINKING) {
                    SinkingFundPickerRow(
                        funds = activeFunds,
                        selectedId = toFundId,
                        onSelect = {
                            toFundId = it
                            errorMessage = null
                        }
                    )
                }
            }

            // Amount
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Amount",
                    style = MaterialTheme.typography.labelMedium,
                    color = ObsidianColors.TextSecondary
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = {
                        amountText = sanitizeDecimalInput(it)
                        errorMessage = null
                    },
                    singleLine = true,
                    placeholder = { Text("0.00", color = ObsidianColors.TextMuted) },
                    prefix = { Text("₱", style = MonoStyle, color = ObsidianColors.TextSecondary) },
                    textStyle = MonoStyle.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    colors = obsidianFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Date + Today / Yesterday pills
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Date",
                        style = MaterialTheme.typography.labelMedium,
                        color = ObsidianColors.TextSecondary
                    )
                    QuickDatePills(
                        selectedDateStr = dateStr,
                        onSelectDate = { dateStr = it }
                    )
                }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { showDatePicker = true },
                    shape = RoundedCornerShape(14.dp),
                    color = ObsidianColors.JadeElevated,
                    border = BorderStroke(1.dp, ObsidianColors.HairlineHover)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = FinanceMath.formatDateDisplay(dateStr).ifBlank { dateStr },
                            style = MonoStyle.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
                            color = ObsidianColors.TextPrimary
                        )
                        Icon(
                            imageVector = Icons.Rounded.CalendarToday,
                            contentDescription = "Select date",
                            tint = ObsidianColors.EmeraldPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Note
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Note (optional)",
                    style = MaterialTheme.typography.labelMedium,
                    color = ObsidianColors.TextSecondary
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    singleLine = true,
                    placeholder = { Text("e.g. Cover electric bill overage", color = ObsidianColors.TextMuted) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    shape = RoundedCornerShape(14.dp),
                    colors = obsidianFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianColors.Danger
                )
            }

            EmeraldPrimaryButton(
                text = if (isSaving) "Recording..." else "Record Transfer",
                enabled = !isSaving,
                onClick = {
                    val amt = amountText.toDoubleOrNull()
                    if (amt == null || amt <= 0.0) {
                        errorMessage = "Enter a valid transfer amount greater than 0."
                        return@EmeraldPrimaryButton
                    }
                    if (fromBucket == FinanceMath.BUCKET_SINKING && fromFundId.isBlank()) {
                        errorMessage = "Choose a source sinking fund."
                        return@EmeraldPrimaryButton
                    }
                    if (toBucket == FinanceMath.BUCKET_SINKING && toFundId.isBlank()) {
                        errorMessage = "Choose a destination sinking fund."
                        return@EmeraldPrimaryButton
                    }
                    if (fromBucket == toBucket &&
                        (fromBucket != FinanceMath.BUCKET_SINKING || fromFundId == toFundId)
                    ) {
                        errorMessage = "Source and destination buckets must be different."
                        return@EmeraldPrimaryButton
                    }
                    isSaving = true
                    onAddTransfer(
                        dateStr,
                        fromBucket,
                        if (fromBucket == FinanceMath.BUCKET_SINKING) fromFundId else null,
                        toBucket,
                        if (toBucket == FinanceMath.BUCKET_SINKING) toFundId else null,
                        amt,
                        note.trim().takeIf { it.isNotEmpty() }
                    ) { ok ->
                        isSaving = false
                        if (ok) {
                            amountText = ""
                            note = ""
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            if (recentTransfers.isNotEmpty()) {
                HorizontalDivider(color = ObsidianColors.Hairline, thickness = 1.dp)
                Text(
                    text = "This Month's Transfers (${recentTransfers.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = ObsidianColors.TextSecondary
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    recentTransfers.forEach { tx ->
                        val fromLabel = transferBucketLabel(tx.fromBucket, tx.fromSinkingFundId, fundsById)
                        val toLabel = transferBucketLabel(tx.toBucket, tx.toSinkingFundId, fundsById)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ObsidianColors.JadeElevated,
                            border = BorderStroke(1.dp, ObsidianColors.Hairline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "$fromLabel → $toLabel",
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = ObsidianColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val subParts = buildList {
                                        add(FinanceMath.formatDateDisplay(tx.transferDate, "MMM dd").ifBlank { tx.transferDate.take(10) })
                                        tx.note?.takeIf { it.isNotBlank() }?.let { add(it) }
                                    }
                                    Text(
                                        text = subParts.joinToString(" · "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ObsidianColors.TextMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = FinanceMath.formatPhpCurrency(tx.amount, masked = isPrivacyMode),
                                    style = MonoStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                                    color = ObsidianColors.EmeraldPrimary,
                                    maxLines = 1
                                )
                                IconButton(
                                    onClick = {
                                        if (deletingId == null) {
                                            deletingId = tx.id
                                            onDeleteTransfer(tx.id) { deletingId = null }
                                        }
                                    },
                                    enabled = deletingId != tx.id,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete transfer",
                                        tint = ObsidianColors.Danger,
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

    if (showDatePicker) {
        SheetDatePickerDialog(
            initialDateStr = dateStr,
            onSelectDate = { dateStr = it },
            onDismiss = { showDatePicker = false }
        )
    }
}

@Composable
private fun SinkingFundPickerRow(
    funds: List<SinkingFund>,
    selectedId: String,
    onSelect: (String) -> Unit
) {
    if (funds.isEmpty()) {
        Text(
            text = "No active sinking funds yet.",
            style = MaterialTheme.typography.bodySmall,
            color = ObsidianColors.TextMuted
        )
    } else {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(funds, key = { it.id }) { sf ->
                val selected = selectedId == sf.id
                FilterChip(
                    selected = selected,
                    onClick = { onSelect(sf.id) },
                    label = { Text(sf.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = ObsidianColors.JadeElevated,
                        labelColor = ObsidianColors.TextSecondary,
                        selectedContainerColor = ObsidianColors.ElectricViolet.copy(alpha = 0.22f),
                        selectedLabelColor = ObsidianColors.TextPrimary
                    ),
                    modifier = Modifier.heightIn(min = 38.dp)
                )
            }
        }
    }
}
