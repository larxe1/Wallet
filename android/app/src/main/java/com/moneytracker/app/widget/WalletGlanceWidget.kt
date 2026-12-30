package com.moneytracker.app.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.moneytracker.app.MainActivity
import com.moneytracker.app.QuickLogActivity
import com.moneytracker.app.R
import com.moneytracker.app.data.local.WidgetSnapshotStore
import com.moneytracker.app.data.model.WidgetSnapshot
import com.moneytracker.app.domain.FinanceMath
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val WIDGET_BG = Color(0xFF101715)
private val WIDGET_ELEVATED = Color(0xFF18221F)
private val WIDGET_EMERALD = Color(0xFF26B883)
private val WIDGET_DANGER = Color(0xFFE36475)
private val WIDGET_WARNING = Color(0xFFF0B44A)
private val WIDGET_TEXT_PRIMARY = Color(0xFFF0F4F2)
private val WIDGET_TEXT_SECONDARY = Color(0xFF96ABA3)
private val WIDGET_TEXT_ON_ACCENT = Color(0xFF061912)

class WalletGlanceWidget : GlanceAppWidget() {

    companion object {
        private val NARROW_MODE = DpSize(180.dp, 100.dp)
        private val REGULAR_MODE = DpSize(250.dp, 100.dp)
    }

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(NARROW_MODE, REGULAR_MODE)
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val store = WidgetSnapshotStore(context)
        val initialSnapshot = store.readSnapshot()

        provideContent {
            val snapshot by store.snapshotFlow.collectAsState(initial = initialSnapshot)
            WalletWidgetContent(snapshot = snapshot)
        }
    }
}

/** Recent expense on top, the three quick-log actions below. Nothing else. */
@Composable
private fun WalletWidgetContent(snapshot: WidgetSnapshot) {
    val context = LocalContext.current
    val showLabels = LocalSize.current.width >= 230.dp

    if (!snapshot.isAuthenticated) {
        SignedOutWidgetContent(context = context)
        return
    }

    val openAppIntent = Intent(context, MainActivity::class.java).apply {
        action = Intent.ACTION_MAIN
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(WIDGET_BG)
            .cornerRadius(22.dp)
            .padding(12.dp)
    ) {
        RecentExpenseRow(
            snapshot = snapshot,
            modifier = GlanceModifier
                .fillMaxWidth()
                .defaultWeight()
                .clickable(actionStartActivity(openAppIntent))
        )

        Spacer(modifier = GlanceModifier.height(8.dp))

        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WidgetQuickLogButton(
                iconRes = R.drawable.ic_widget_expense,
                iconColor = WIDGET_DANGER,
                label = "Expense",
                showLabel = showLabels,
                intent = buildQuickLogIntent(context = context, type = "expense"),
                modifier = GlanceModifier.defaultWeight()
            )
            Spacer(modifier = GlanceModifier.width(6.dp))
            WidgetQuickLogButton(
                iconRes = R.drawable.ic_widget_income,
                iconColor = WIDGET_EMERALD,
                label = "Income",
                showLabel = showLabels,
                intent = buildQuickLogIntent(context = context, type = "income"),
                modifier = GlanceModifier.defaultWeight()
            )
            Spacer(modifier = GlanceModifier.width(6.dp))
            WidgetQuickLogButton(
                iconRes = R.drawable.ic_widget_debt,
                iconColor = WIDGET_WARNING,
                label = "Debt",
                showLabel = showLabels,
                intent = buildQuickLogIntent(context = context, type = "debt"),
                modifier = GlanceModifier.defaultWeight()
            )
        }
    }
}

@Composable
private fun RecentExpenseRow(
    snapshot: WidgetSnapshot,
    modifier: GlanceModifier = GlanceModifier
) {
    val amount = snapshot.lastExpenseAmount

    Row(
        modifier = modifier.padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (amount == null) {
            Text(
                text = "No expenses yet",
                style = TextStyle(
                    color = ColorProvider(WIDGET_TEXT_SECONDARY),
                    fontSize = 14.sp
                ),
                maxLines = 1
            )
            return@Row
        }

        Column(modifier = GlanceModifier.defaultWeight()) {
            Text(
                text = snapshot.lastExpenseLabel?.trim()?.takeIf { it.isNotEmpty() } ?: "Expense",
                style = TextStyle(
                    color = ColorProvider(WIDGET_TEXT_PRIMARY),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium
                ),
                maxLines = 1
            )
            val dayLabel = formatRecentExpenseDay(snapshot.lastExpenseDate, LocalDate.now())
            if (dayLabel.isNotEmpty()) {
                Text(
                    text = dayLabel,
                    style = TextStyle(
                        color = ColorProvider(WIDGET_TEXT_SECONDARY),
                        fontSize = 12.sp
                    ),
                    maxLines = 1
                )
            }
        }
        Spacer(modifier = GlanceModifier.width(10.dp))
        Text(
            text = "-${FinanceMath.formatPhpCurrency(amount = amount)}",
            style = TextStyle(
                color = ColorProvider(WIDGET_TEXT_PRIMARY),
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )
    }
}

/** "Today", "Yesterday", or a short "Dec 27" style date; blank when the date is unreadable. */
internal fun formatRecentExpenseDay(expenseDateYmd: String?, today: LocalDate): String {
    val parsed = FinanceMath.parseLocalDate(expenseDateYmd) ?: return ""
    return when (parsed) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> parsed.format(DateTimeFormatter.ofPattern("MMM d", Locale.US))
    }
}

@Composable
private fun WidgetQuickLogButton(
    iconRes: Int,
    iconColor: Color,
    label: String,
    showLabel: Boolean,
    intent: Intent,
    modifier: GlanceModifier = GlanceModifier
) {
    Row(
        modifier = modifier
            .height(48.dp)
            .background(WIDGET_ELEVATED)
            .cornerRadius(14.dp)
            .clickable(actionStartActivity(intent)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            provider = ImageProvider(iconRes),
            contentDescription = if (showLabel) null else "Add ${label.lowercase(Locale.US)}",
            modifier = GlanceModifier.size(16.dp),
            contentScale = ContentScale.Fit,
            colorFilter = ColorFilter.tint(ColorProvider(iconColor))
        )
        if (showLabel) {
            Spacer(modifier = GlanceModifier.width(5.dp))
            Text(
                text = label,
                style = TextStyle(
                    color = ColorProvider(WIDGET_TEXT_PRIMARY),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                ),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SignedOutWidgetContent(context: Context) {
    val openAppIntent = Intent(context, MainActivity::class.java).apply {
        action = Intent.ACTION_MAIN
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(WIDGET_BG)
            .cornerRadius(22.dp)
            .clickable(actionStartActivity(openAppIntent))
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Money Tracker",
            style = TextStyle(
                color = ColorProvider(WIDGET_TEXT_PRIMARY),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )
        Spacer(modifier = GlanceModifier.height(10.dp))
        Row(
            modifier = GlanceModifier
                .height(48.dp)
                .background(WIDGET_EMERALD)
                .cornerRadius(14.dp)
                .clickable(actionStartActivity(openAppIntent))
                .padding(horizontal = 22.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Sign in",
                style = TextStyle(
                    color = ColorProvider(WIDGET_TEXT_ON_ACCENT),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
        }
    }
}

/**
 * Builds distinct Intents with unique action and data Uri so Android PendingIntents
 * for Expense, Income, and Debt never collide.
 */
private fun buildQuickLogIntent(
    context: Context,
    type: String
): Intent {
    val normalized = when {
        type.equals("income", ignoreCase = true) -> "income"
        type.equals("debt", ignoreCase = true) -> "debt"
        else -> "expense"
    }
    val actionName = when (normalized) {
        "income" -> "com.moneytracker.app.action.QUICK_LOG_INCOME"
        "debt" -> "com.moneytracker.app.action.QUICK_LOG_DEBT"
        else -> "com.moneytracker.app.action.QUICK_LOG_EXPENSE"
    }
    val uri = Uri.Builder()
        .scheme("moneytracker")
        .authority("quicklog")
        .appendPath(normalized)
        .build()

    return Intent(context, QuickLogActivity::class.java).apply {
        action = actionName
        data = uri
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(QuickLogActivity.EXTRA_TYPE, normalized)
    }
}
