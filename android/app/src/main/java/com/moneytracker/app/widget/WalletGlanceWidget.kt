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
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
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
private val WIDGET_BORDER = Color(0xFF25342F)
private val WIDGET_EMERALD = Color(0xFF26B883)
private val WIDGET_DANGER = Color(0xFFE36475)
private val WIDGET_WARNING = Color(0xFFF0B44A)
private val WIDGET_TEXT_PRIMARY = Color(0xFFF0F4F2)
private val WIDGET_TEXT_SECONDARY = Color(0xFF96ABA3)
private val WIDGET_TEXT_ON_ACCENT = Color(0xFF061912)

class WalletGlanceWidget : GlanceAppWidget() {

    companion object {
        private val SMALL_MODE = DpSize(180.dp, 110.dp)
        private val MEDIUM_MODE = DpSize(250.dp, 130.dp)
        private val LARGE_MODE = DpSize(300.dp, 180.dp)
    }

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(SMALL_MODE, MEDIUM_MODE, LARGE_MODE)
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

@Composable
private fun WalletWidgetContent(snapshot: WidgetSnapshot) {
    val context = LocalContext.current
    val size = LocalSize.current
    val isCompactHeight = size.height < 125.dp

    if (!snapshot.isAuthenticated) {
        SignedOutWidgetContent(context = context)
        return
    }

    val openAppIntent = Intent(context, MainActivity::class.java).apply {
        action = Intent.ACTION_MAIN
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val expenseIntent = buildQuickLogIntent(
        context = context,
        type = "expense"
    )
    val incomeIntent = buildQuickLogIntent(
        context = context,
        type = "income"
    )
    val debtIntent = buildQuickLogIntent(
        context = context,
        type = "debt"
    )

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(WIDGET_BG)
            .cornerRadius(22.dp)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Header Row: "Spent Today" pill + Privacy toggle + Refresh
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = GlanceModifier
                    .background(WIDGET_ELEVATED)
                    .cornerRadius(99.dp)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = GlanceModifier
                        .size(7.dp)
                        .background(WIDGET_DANGER)
                        .cornerRadius(4.dp)
                ) {}
                Spacer(modifier = GlanceModifier.width(6.dp))
                Text(
                    text = "Spent Today",
                    style = TextStyle(
                        color = ColorProvider(WIDGET_TEXT_PRIMARY),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    maxLines = 1
                )
            }

            Spacer(modifier = GlanceModifier.defaultWeight())

            Box(
                modifier = GlanceModifier
                    .background(WIDGET_ELEVATED)
                    .cornerRadius(99.dp)
                    .clickable(actionRunCallback<TogglePrivacyAction>())
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    provider = ImageProvider(
                        if (snapshot.isPrivacyMasked) {
                            R.drawable.ic_widget_visibility
                        } else {
                            R.drawable.ic_widget_visibility_off
                        }
                    ),
                    contentDescription = if (snapshot.isPrivacyMasked) "Show spending" else "Hide spending",
                    modifier = GlanceModifier.size(16.dp),
                    contentScale = ContentScale.Fit,
                    colorFilter = ColorFilter.tint(ColorProvider(WIDGET_TEXT_SECONDARY))
                )
            }

            Spacer(modifier = GlanceModifier.width(6.dp))

            Box(
                modifier = GlanceModifier
                    .background(WIDGET_ELEVATED)
                    .cornerRadius(99.dp)
                    .clickable(actionRunCallback<RefreshWidgetAction>())
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_refresh),
                    contentDescription = "Refresh spending",
                    modifier = GlanceModifier.size(16.dp),
                    contentScale = ContentScale.Fit,
                    colorFilter = ColorFilter.tint(ColorProvider(WIDGET_EMERALD))
                )
            }
        }

        Spacer(modifier = GlanceModifier.height(if (isCompactHeight) 6.dp else 10.dp))

        // Today spent readout + last expense caption (tapping opens MainActivity)
        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .clickable(actionStartActivity(openAppIntent))
        ) {
            Text(
                text = FinanceMath.formatPhpCurrency(
                    amount = snapshot.todaySpent,
                    masked = snapshot.isPrivacyMasked
                ),
                style = TextStyle(
                    color = ColorProvider(WIDGET_TEXT_PRIMARY),
                    fontSize = if (isCompactHeight) 22.sp else 26.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
            Spacer(modifier = GlanceModifier.height(2.dp))
            val lastCaptionText = if (snapshot.lastExpenseAmount != null) {
                val rawLabel = snapshot.lastExpenseLabel ?: "Expense"
                val shortLabel = if (rawLabel.length > 18) rawLabel.take(17) + "…" else rawLabel
                val formattedAmt = FinanceMath.formatPhpCurrency(
                    amount = snapshot.lastExpenseAmount,
                    masked = snapshot.isPrivacyMasked
                )
                val todayStr = LocalDate.now().toString()
                val dateSuffix = if (snapshot.lastExpenseDate == todayStr) {
                    ""
                } else {
                    val parsedDate = FinanceMath.parseLocalDate(snapshot.lastExpenseDate)
                    if (parsedDate != null) {
                        " · ${parsedDate.format(DateTimeFormatter.ofPattern("MMM d", Locale.US))}"
                    } else {
                        ""
                    }
                }
                if (snapshot.isPrivacyMasked) {
                    "Last: $shortLabel · $formattedAmt"
                } else {
                    "Last: $shortLabel · -$formattedAmt$dateSuffix"
                }
            } else {
                "No expenses logged yet"
            }
            Text(
                text = lastCaptionText,
                style = TextStyle(
                    color = ColorProvider(WIDGET_TEXT_SECONDARY),
                    fontSize = 11.sp
                ),
                maxLines = 1
            )
        }

        Spacer(modifier = GlanceModifier.height(if (isCompactHeight) 8.dp else 12.dp))

        // Neutral dark-jade bordered ledger quick-log actions
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WidgetQuickLogButton(
                symbol = "↗",
                symbolColor = WIDGET_DANGER,
                label = "Expense",
                intent = expenseIntent,
                modifier = GlanceModifier.defaultWeight()
            )

            Spacer(modifier = GlanceModifier.width(6.dp))

            WidgetQuickLogButton(
                symbol = "↙",
                symbolColor = WIDGET_EMERALD,
                label = "Income",
                intent = incomeIntent,
                modifier = GlanceModifier.defaultWeight()
            )

            Spacer(modifier = GlanceModifier.width(6.dp))

            WidgetQuickLogButton(
                symbol = "⇄",
                symbolColor = WIDGET_WARNING,
                label = "Debt",
                intent = debtIntent,
                modifier = GlanceModifier.defaultWeight()
            )
        }
    }
}

@Composable
private fun WidgetQuickLogButton(
    symbol: String,
    symbolColor: Color,
    label: String,
    intent: Intent,
    modifier: GlanceModifier = GlanceModifier
) {
    Box(
        modifier = modifier
            .background(WIDGET_BORDER)
            .cornerRadius(14.dp)
            .padding(1.dp)
    ) {
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(WIDGET_ELEVATED)
                .cornerRadius(13.dp)
                .clickable(actionStartActivity(intent))
                .padding(vertical = 10.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = symbol,
                style = TextStyle(
                    color = ColorProvider(symbolColor),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
            Spacer(modifier = GlanceModifier.width(3.dp))
            Text(
                text = label,
                style = TextStyle(
                    color = ColorProvider(WIDGET_TEXT_PRIMARY),
                    fontSize = 12.sp,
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
                color = ColorProvider(WIDGET_EMERALD),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )
        Spacer(modifier = GlanceModifier.height(4.dp))
        Text(
            text = "Sign in to track spending",
            style = TextStyle(
                color = ColorProvider(WIDGET_TEXT_SECONDARY),
                fontSize = 12.sp
            ),
            maxLines = 1
        )
        Spacer(modifier = GlanceModifier.height(12.dp))
        Box(
            modifier = GlanceModifier
                .background(WIDGET_EMERALD)
                .cornerRadius(14.dp)
                .clickable(actionStartActivity(openAppIntent))
                .padding(horizontal = 18.dp, vertical = 9.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Open App",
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
 * for Expense vs Income never collide.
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
        .appendQueryParameter("type", normalized)
        .build()

    return Intent(context, QuickLogActivity::class.java).apply {
        action = actionName
        data = uri
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(QuickLogActivity.EXTRA_TYPE, normalized)
    }
}
