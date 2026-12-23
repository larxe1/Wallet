package com.moneytracker.app.ui.components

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moneytracker.app.data.model.MonthCloseoutSummary
import com.moneytracker.app.data.model.SinkingFund
import com.moneytracker.app.domain.FinanceMath
import com.moneytracker.app.ui.theme.MonoStyle
import com.moneytracker.app.ui.theme.ObsidianColors
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val CLOSEOUT_STEPS = listOf(
    "Settle Bills",
    "Lock EF",
    "Sweep Leftovers",
    "Scorecard"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonthCloseoutSheet(
    summary: MonthCloseoutSummary,
    sinkingFunds: List<SinkingFund>,
    wantsSweepMode: String = FinanceMath.WANTS_SWEEP_SPLIT_50_50,
    onToggleVariableBillSettled: (recurringId: String, nextSettled: Boolean) -> Unit,
    onLockProjectedEf: (amount: Double, transferDate: String, onComplete: (Boolean) -> Unit) -> Unit,
    onSweepLeftover: (
        transferDate: String,
        fromBucket: String,
        toBucket: String,
        toSinkingFundId: String?,
        amount: Double,
        note: String,
        onComplete: (Boolean) -> Unit
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var stepIndex by remember { mutableIntStateOf(0) }
    var isBusy by remember { mutableStateOf(false) }

    val activeFunds = remember(sinkingFunds) { sinkingFunds.filter { it.isActive } }
    val normalizedWantsSweepMode = remember(wantsSweepMode) {
        FinanceMath.normalizeWantsSweepMode(wantsSweepMode)
    }
    var sweepTargetBucket by remember { mutableStateOf(FinanceMath.BUCKET_EMERGENCY) }
    var sweepSinkingFundId by remember { mutableStateOf(activeFunds.firstOrNull()?.id) }

    LaunchedEffect(activeFunds) {
        val activeIds = activeFunds.mapTo(mutableSetOf()) { it.id }
        if (sweepSinkingFundId == null || sweepSinkingFundId !in activeIds) {
            sweepSinkingFundId = activeFunds.firstOrNull()?.id
        }
        if (sweepTargetBucket == FinanceMath.BUCKET_SINKING && activeFunds.isEmpty()) {
            sweepTargetBucket = FinanceMath.BUCKET_EMERGENCY
        }
    }

    val ymLabel = remember(summary.year, summary.month) {
        YearMonth.of(summary.year, summary.month.coerceIn(1, 12))
            .atDay(1)
            .format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US))
    }

    val transferDateForMonth = remember(summary.year, summary.month) {
        val ym = YearMonth.of(summary.year, summary.month.coerceIn(1, 12))
        val today = LocalDate.now()
        if (today.year == ym.year && today.monthValue == ym.monthValue) {
            today.format(FinanceMath.ISO_DATE)
        } else {
            ym.atEndOfMonth().format(FinanceMath.ISO_DATE)
        }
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Close Month",
                        style = MaterialTheme.typography.titleLarge,
                        color = ObsidianColors.TextPrimary
                    )
                    Text(
                        text = "$ymLabel · Step ${stepIndex + 1} of 4",
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianColors.TextSecondary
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

            // 4-step progress pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CLOSEOUT_STEPS.forEachIndexed { idx, label ->
                    val isActive = idx == stepIndex
                    val isDone = idx < stepIndex
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.Tab) { stepIndex = idx },
                        shape = RoundedCornerShape(10.dp),
                        color = when {
                            isActive -> ObsidianColors.EmeraldPrimary.copy(alpha = 0.2f)
                            isDone -> ObsidianColors.JadeSurface
                            else -> ObsidianColors.ObsidianCanvas.copy(alpha = 0.55f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (isActive) ObsidianColors.EmeraldPrimary else ObsidianColors.Hairline
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "${idx + 1}",
                                style = MonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                                color = if (isActive || isDone) ObsidianColors.EmeraldBright else ObsidianColors.TextMuted
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isActive) ObsidianColors.TextPrimary else ObsidianColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Step Content
            when (stepIndex) {
                0 -> {
                    // Step 1: Settle Variable Bills
                    ObsidianSurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = ObsidianColors.JadeSurface,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Text(
                            text = "1. Settle Variable Bills",
                            style = MaterialTheme.typography.titleMedium,
                            color = ObsidianColors.TextPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Confirm all variable bills are settled so unused caps release cleanly into leftovers.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianColors.TextSecondary
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        if (summary.unsettledVariableBills.isEmpty()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ObsidianColors.EmeraldPrimary.copy(alpha = 0.14f))
                                    .padding(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = ObsidianColors.EmeraldBright,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "All variable bills are settled for $ymLabel.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = ObsidianColors.EmeraldBright
                                )
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                summary.unsettledVariableBills.forEach { bill ->
                                    val title = bill.rule.description?.takeIf { it.isNotBlank() }
                                        ?: bill.rule.categories?.name
                                        ?: "Variable Bill"
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(ObsidianColors.JadeElevated)
                                            .clickable {
                                                onToggleVariableBillSettled(bill.rule.id, true)
                                            }
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = bill.isSettled,
                                            onCheckedChange = { checked ->
                                                onToggleVariableBillSettled(bill.rule.id, checked)
                                            },
                                            colors = CheckboxDefaults.colors(
                                                checkedColor = ObsidianColors.EmeraldPrimary,
                                                checkmarkColor = ObsidianColors.TextOnAccent,
                                                uncheckedColor = ObsidianColors.TextSecondary
                                            )
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = title,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = ObsidianColors.TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "Spent ${FinanceMath.formatPhpCurrency(bill.actual)} of ${FinanceMath.formatPhpCurrency(bill.cap)} cap",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ObsidianColors.TextSecondary
                                            )
                                        }
                                        Text(
                                            text = "+${FinanceMath.formatPhpCurrency(bill.leftover, compact = true)} left",
                                            style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                                            color = ObsidianColors.EmeraldBright
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    // Step 2: Lock Projected EF
                    ObsidianSurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = ObsidianColors.JadeSurface,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Text(
                            text = "2. Lock Projected Emergency Fund",
                            style = MaterialTheme.typography.titleMedium,
                            color = ObsidianColors.TextPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Move this month's planned Emergency Fund allocation into your settled EF balance.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianColors.TextSecondary
                        )
                        Spacer(modifier = Modifier.height(14.dp))

                        if (summary.projectedEfRemaining <= 0.0) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ObsidianColors.EmeraldPrimary.copy(alpha = 0.14f))
                                    .padding(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = ObsidianColors.EmeraldBright,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "Monthly EF allocation is already locked.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = ObsidianColors.EmeraldBright
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ObsidianColors.JadeElevated)
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Remaining to lock",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = ObsidianColors.TextSecondary
                                )
                                Text(
                                    text = FinanceMath.formatPhpCurrency(summary.projectedEfRemaining),
                                    style = MonoStyle.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
                                    color = ObsidianColors.EmeraldBright
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            EmeraldPrimaryButton(
                                text = "Lock ${FinanceMath.formatPhpCurrency(summary.projectedEfRemaining, compact = true)} into Settled EF",
                                icon = Icons.Rounded.Lock,
                                enabled = !isBusy,
                                onClick = {
                                    isBusy = true
                                    onLockProjectedEf(summary.projectedEfRemaining, transferDateForMonth) {
                                        isBusy = false
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                2 -> {
                    // Step 3: Sweep Leftovers
                    val leftovers = summary.sweepableLeftovers
                    ObsidianSurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = ObsidianColors.JadeSurface,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Text(
                            text = "3. Sweep Unspent Leftovers",
                            style = MaterialTheme.typography.titleMedium,
                            color = ObsidianColors.TextPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Optionally transfer positive Grocery, Utilities, or Wants balances into Emergency Fund or a Sinking Fund.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianColors.TextSecondary
                        )
                        if (normalizedWantsSweepMode != FinanceMath.WANTS_SWEEP_MANUAL) {
                            val activeSweepLabel = when (normalizedWantsSweepMode) {
                                FinanceMath.WANTS_SWEEP_EMERGENCY_100 -> "100% EF"
                                FinanceMath.WANTS_SWEEP_WANTS_100 -> "100% Wants"
                                else -> "50/50 Wants & EF"
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Any unspent Wants not manually swept here will auto-sweep next month under your \"$activeSweepLabel\" setting. Manual sweeps here won't be double-counted.",
                                style = MaterialTheme.typography.labelSmall,
                                color = ObsidianColors.TextMuted
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = "Sweep destination",
                            style = MaterialTheme.typography.labelMedium,
                            color = ObsidianColors.TextSecondary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                FinanceMath.BUCKET_EMERGENCY to "Emergency Fund",
                                FinanceMath.BUCKET_SINKING to "Sinking Fund"
                            ).forEach { (bucketKey, label) ->
                                val selected = sweepTargetBucket == bucketKey
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 44.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable(role = Role.Tab) { sweepTargetBucket = bucketKey },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) ObsidianColors.EmeraldPrimary.copy(alpha = 0.2f) else ObsidianColors.JadeElevated,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) ObsidianColors.EmeraldPrimary else ObsidianColors.Hairline
                                    )
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = if (selected) ObsidianColors.EmeraldBright else ObsidianColors.TextSecondary,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }

                        if (sweepTargetBucket == FinanceMath.BUCKET_SINKING) {
                            Spacer(modifier = Modifier.height(10.dp))
                            if (activeFunds.isEmpty()) {
                                Text(
                                    text = "No active sinking funds available. Add one on Dashboard or sweep to Emergency Fund.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ObsidianColors.Warning
                                )
                            } else {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    items(activeFunds, key = { it.id }) { fund ->
                                        val selected = sweepSinkingFundId == fund.id
                                        Surface(
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = 44.dp)
                                                .clip(RoundedCornerShape(999.dp))
                                                .clickable { sweepSinkingFundId = fund.id },
                                            shape = RoundedCornerShape(999.dp),
                                            color = if (selected) ObsidianColors.ElectricViolet.copy(alpha = 0.2f) else ObsidianColors.JadeElevated,
                                            border = BorderStroke(
                                                1.dp,
                                                if (selected) ObsidianColors.ElectricViolet else ObsidianColors.Hairline
                                            )
                                        ) {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                                Text(
                                                    text = fund.name,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = if (selected) ObsidianColors.TextPrimary else ObsidianColors.TextSecondary,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        val sweepItems = listOf(
                            Triple(FinanceMath.BUCKET_GROCERY, "Grocery Leftover", leftovers.grocery),
                            Triple(FinanceMath.BUCKET_UTILITIES, "Utilities Leftover", leftovers.utilities),
                            Triple(FinanceMath.BUCKET_WANTS, "Wants Leftover", leftovers.wants)
                        ).filter { it.third > 0.0 }

                        if (sweepItems.isEmpty()) {
                            Text(
                                text = "No positive bucket leftovers remaining to sweep.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = ObsidianColors.TextMuted
                            )
                        } else {
                            val canSweepSinking = sweepTargetBucket != FinanceMath.BUCKET_SINKING ||
                                (!sweepSinkingFundId.isNullOrBlank() && activeFunds.any { it.id == sweepSinkingFundId })
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                sweepItems.forEach { (bucketKey, title, amount) ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(ObsidianColors.JadeElevated)
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = title,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = ObsidianColors.TextPrimary
                                            )
                                            Text(
                                                text = FinanceMath.formatPhpCurrency(amount),
                                                style = MonoStyle.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                                                color = ObsidianColors.EmeraldBright
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                isBusy = true
                                                onSweepLeftover(
                                                    transferDateForMonth,
                                                    bucketKey,
                                                    sweepTargetBucket,
                                                    if (sweepTargetBucket == FinanceMath.BUCKET_SINKING) sweepSinkingFundId else null,
                                                    amount,
                                                    "Month-end closeout sweep ($ymLabel)"
                                                ) {
                                                    isBusy = false
                                                }
                                            },
                                            enabled = !isBusy && canSweepSinking,
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(1.dp, ObsidianColors.EmeraldPrimary.copy(alpha = 0.5f)),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ObsidianColors.EmeraldBright),
                                            modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.SwapHoriz,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Sweep", maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    // Step 4: Month Scorecard
                    val sc = summary.scorecard
                    ObsidianSurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = ObsidianColors.JadeSurface,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DoneAll,
                                contentDescription = null,
                                tint = ObsidianColors.EmeraldBright,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "4. $ymLabel Scorecard",
                                style = MaterialTheme.typography.titleMedium,
                                color = ObsidianColors.TextPrimary
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))

                        ScorecardRow(
                            label = "Planned Income",
                            value = FinanceMath.formatPhpCurrency(sc.income),
                            valueColor = ObsidianColors.EmeraldPrimary
                        )
                        HorizontalDivider(color = ObsidianColors.Hairline, modifier = Modifier.padding(vertical = 8.dp))
                        ScorecardRow(
                            label = "Total Spent",
                            value = FinanceMath.formatPhpCurrency(sc.spent),
                            valueColor = ObsidianColors.Danger
                        )
                        HorizontalDivider(color = ObsidianColors.Hairline, modifier = Modifier.padding(vertical = 8.dp))
                        ScorecardRow(
                            label = "Saved (EF + Sinking + Next Month)",
                            value = FinanceMath.formatPhpCurrency(sc.saved),
                            valueColor = ObsidianColors.SkyBlue
                        )
                        HorizontalDivider(color = ObsidianColors.Hairline, modifier = Modifier.padding(vertical = 8.dp))
                        ScorecardRow(
                            label = "Wants Left",
                            value = FinanceMath.formatPhpCurrency(sc.wantsLeft),
                            valueColor = if (sc.wantsLeft < 0.0) ObsidianColors.Danger else ObsidianColors.EmeraldBright
                        )

                        sc.prevSpentDelta?.let { delta ->
                            HorizontalDivider(color = ObsidianColors.Hairline, modifier = Modifier.padding(vertical = 8.dp))
                            val prefix = if (delta > 0.0) "+" else ""
                            ScorecardRow(
                                label = "Spent vs Previous Month",
                                value = "$prefix${FinanceMath.formatPhpCurrency(delta)}",
                                valueColor = if (delta > 0.0) ObsidianColors.Danger else ObsidianColors.EmeraldBright
                            )
                        }
                    }
                }
            }

            // Navigation Footer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        if (stepIndex > 0) stepIndex-- else onDismiss()
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, ObsidianColors.Hairline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ObsidianColors.TextSecondary),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    if (stepIndex > 0) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowBack,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(if (stepIndex > 0) "Back" else "Close", maxLines = 1)
                }

                EmeraldPrimaryButton(
                    text = if (stepIndex < 3) "Next" else "Finish",
                    icon = if (stepIndex < 3) Icons.Rounded.ArrowForward else Icons.Rounded.CheckCircle,
                    onClick = {
                        if (stepIndex < 3) stepIndex++ else onDismiss()
                    },
                    modifier = Modifier.weight(1.3f)
                )
            }
        }
    }
}

@Composable
private fun ScorecardRow(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = ObsidianColors.TextSecondary,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MonoStyle.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
            color = valueColor
        )
    }
}
