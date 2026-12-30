package com.moneytracker.app.ui.screens.dashboard

import android.content.SharedPreferences
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moneytracker.app.data.model.BudgetPlanSummary
import com.moneytracker.app.data.model.CashOnHandSummary
import com.moneytracker.app.domain.FinanceMath
import com.moneytracker.app.ui.components.EmeraldPrimaryButton
import com.moneytracker.app.ui.theme.MonoStyle
import com.moneytracker.app.ui.theme.ObsidianColors
import kotlin.math.abs

/** Dashboard detail groups. All start collapsed so the screen opens to the essentials. */
enum class DashboardSection(val prefKey: String, val title: String) {
    BUDGET("section_expanded_budget", "Budget"),
    BILLS("section_expanded_bills", "Bills"),
    FUNDS("section_expanded_funds", "Funds"),
    INSIGHTS("section_expanded_insights", "Insights")
}

class DashboardSectionState(private val prefs: SharedPreferences) {
    private val expanded = mutableStateMapOf<DashboardSection, Boolean>().apply {
        DashboardSection.entries.forEach { section ->
            put(section, prefs.getBoolean(section.prefKey, false))
        }
    }

    fun isExpanded(section: DashboardSection): Boolean = expanded[section] == true

    fun toggle(section: DashboardSection) {
        val next = !isExpanded(section)
        expanded[section] = next
        prefs.edit().putBoolean(section.prefKey, next).apply()
    }
}

/** One-line status shown on a collapsed section row. Numbers only, no sentences. */
data class SectionSummary(val text: String, val isAlert: Boolean = false)

object DashboardSummaries {
    fun budget(plan: BudgetPlanSummary?): SectionSummary? {
        plan ?: return null
        val left = plan.wantsLeftMonth
        return if (left < 0.0) {
            SectionSummary("Over ${FinanceMath.formatPhpCurrency(abs(left), compact = true)}", isAlert = true)
        } else {
            SectionSummary("${FinanceMath.formatPhpCurrency(left, compact = true)} left")
        }
    }

    fun bills(plan: BudgetPlanSummary?): SectionSummary? {
        plan ?: return null
        val due = plan.variableBills.count { !it.isSettled } +
            plan.flexiblePendingItems.count { !it.isSettledThisMonth }
        return if (due > 0) SectionSummary("$due due") else null
    }

    fun funds(plan: BudgetPlanSummary?): SectionSummary? {
        plan ?: return null
        if (plan.sinkingFundMonthly <= 0.0) return null
        return SectionSummary("${FinanceMath.formatPhpCurrency(plan.sinkingFundMonthly, compact = true)}/mo")
    }

    fun insights(periodExpenses: Double, isAnnual: Boolean): SectionSummary {
        val spent = "${FinanceMath.formatPhpCurrency(periodExpenses, compact = true)} spent"
        return SectionSummary(if (isAnnual) "Annual · $spent" else spent)
    }

    fun debts(openCount: Int, overdueCount: Int): SectionSummary? = when {
        overdueCount > 0 -> SectionSummary("$overdueCount overdue", isAlert = true)
        openCount > 0 -> SectionSummary("$openCount open")
        else -> null
    }

    /** Wants pacing under the balance: today (current month only) and the month. */
    fun heroPacing(plan: BudgetPlanSummary?): SectionSummary? {
        plan ?: return null
        val month = if (plan.wantsLeftMonth < 0.0) {
            "over ${FinanceMath.formatPhpCurrency(abs(plan.wantsLeftMonth), compact = true)} this month"
        } else {
            "${FinanceMath.formatPhpCurrency(plan.wantsLeftMonth, compact = true)} left this month"
        }
        if (!plan.isCurrentMonth) {
            return SectionSummary(month.replaceFirstChar { it.uppercase() }, isAlert = plan.wantsLeftMonth < 0.0)
        }
        val today = if (plan.isOverToday) {
            "Over ${FinanceMath.formatPhpCurrency(abs(plan.todayWantsRemaining), compact = true)} today"
        } else {
            "${FinanceMath.formatPhpCurrency(plan.todayWantsRemaining, compact = true)} left today"
        }
        return SectionSummary("$today · $month", isAlert = plan.isOverToday || plan.wantsLeftMonth < 0.0)
    }
}

/** The only thing the dashboard leads with: the balance, wants pacing, and two log buttons. */
@Composable
fun DashboardHero(
    cashOnHand: CashOnHandSummary,
    plan: BudgetPlanSummary?,
    onQuickAdd: (type: String) -> Unit,
    modifier: Modifier = Modifier
) {
    var isAllTime by remember { mutableStateOf(false) }
    val period = if (isAllTime) cashOnHand.allTime else cashOnHand.thisMonth
    val pacing = if (isAllTime) null else DashboardSummaries.heroPacing(plan)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (period.hasUnpostedRecurring) "Cash on hand · incl. recurring" else "Cash on hand",
                style = MaterialTheme.typography.bodyMedium,
                color = ObsidianColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Row(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(role = Role.Button) { isAllTime = !isAllTime }
                    .padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isAllTime) "All time" else "This month",
                    style = MaterialTheme.typography.labelLarge,
                    color = ObsidianColors.TextSecondary,
                    maxLines = 1
                )
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = "Switch period",
                    tint = ObsidianColors.TextMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Text(
            text = FinanceMath.formatPhpCurrency(period.balance),
            style = MonoStyle.copy(
                fontSize = 38.sp,
                lineHeight = 44.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-1).sp
            ),
            color = if (period.balance < 0) ObsidianColors.Danger else ObsidianColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        if (pacing != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = pacing.text,
                style = MonoStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                color = if (pacing.isAlert) ObsidianColors.Danger else ObsidianColors.EmeraldPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = { onQuickAdd("expense") },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, ObsidianColors.Danger.copy(alpha = 0.45f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = ObsidianColors.Danger.copy(alpha = 0.10f),
                    contentColor = ObsidianColors.Danger
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Remove,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Expense",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1
                )
            }

            EmeraldPrimaryButton(
                text = "Income",
                icon = Icons.Rounded.Add,
                onClick = { onQuickAdd("income") },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * A quiet single-line row. With [expanded] set it toggles a section in place; with it null the row
 * navigates away and shows a forward chevron instead.
 */
@Composable
fun DashboardSectionRow(
    title: String,
    summary: SectionSummary?,
    expanded: Boolean?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(16.dp)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                if (expanded != null) {
                    stateDescription = if (expanded) "Expanded" else "Collapsed"
                }
            },
        shape = shape,
        color = if (expanded == true) ObsidianColors.JadeElevated else ObsidianColors.JadeSurface,
        border = BorderStroke(1.dp, ObsidianColors.Hairline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .padding(start = 16.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = ObsidianColors.TextPrimary,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            if (summary != null) {
                Text(
                    text = summary.text,
                    style = MonoStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                    color = if (summary.isAlert) ObsidianColors.Danger else ObsidianColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Icon(
                imageVector = if (expanded == null) Icons.Rounded.ChevronRight else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = ObsidianColors.TextMuted,
                modifier = Modifier
                    .size(20.dp)
                    .rotate(if (expanded == true) 180f else 0f)
            )
        }
    }
}
