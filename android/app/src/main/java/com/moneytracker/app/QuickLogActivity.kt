package com.moneytracker.app

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import com.moneytracker.app.domain.FinanceMath
import com.moneytracker.app.ui.components.CategoryIcon
import com.moneytracker.app.ui.components.EmeraldPrimaryButton
import com.moneytracker.app.ui.components.ObsidianSegmentedPill
import com.moneytracker.app.ui.components.QuickDatePills
import com.moneytracker.app.ui.theme.MonoStyle
import com.moneytracker.app.ui.theme.MoneyTrackerTheme
import com.moneytracker.app.ui.theme.ObsidianColors
import com.moneytracker.app.viewmodel.QuickLogViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class QuickLogActivity : ComponentActivity() {

    private lateinit var quickLogViewModel: QuickLogViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        val container = (application as MoneyTrackerApp).container
        quickLogViewModel = ViewModelProvider(this, container.viewModelFactory)[QuickLogViewModel::class.java]
        applyIntent(intent)

        setContent {
            MoneyTrackerTheme {
                QuickLogOverlaySheet(
                    viewModel = quickLogViewModel,
                    onDismiss = { finish() },
                    onOpenMainApp = {
                        startActivity(
                            Intent(this, MainActivity::class.java).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                            }
                        )
                        finish()
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyIntent(intent)
    }

    private fun applyIntent(intent: Intent?) {
        val typeFromExtra = intent?.getStringExtra(EXTRA_TYPE)
        val typeFromQuery = intent?.data?.getQueryParameter("type")
        val typeFromPath = intent?.data?.pathSegments?.firstOrNull()?.takeIf { it.isNotBlank() }
        val initialType = (typeFromExtra ?: typeFromQuery ?: typeFromPath ?: "expense")

        quickLogViewModel.initialize(initialType = initialType)
    }

    companion object {
        const val EXTRA_TYPE = "extra_quick_log_type"
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun QuickLogOverlaySheet(
    viewModel: QuickLogViewModel,
    onDismiss: () -> Unit,
    onOpenMainApp: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val dismissThresholdPx = remember(density) { with(density) { 96.dp.toPx() } }
    val amountFocusRequester = remember { FocusRequester() }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var showCalculator by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showDueDatePicker by remember { mutableStateOf(false) }
    var exprFieldValue by remember {
        mutableStateOf(
            TextFieldValue(
                text = state.expression,
                selection = TextRange(state.expression.length)
            )
        )
    }
    val syncedExprFieldValue = if (exprFieldValue.text == state.expression) {
        exprFieldValue
    } else {
        TextFieldValue(
            text = state.expression,
            selection = TextRange(state.expression.length)
        )
    }
    SideEffect {
        if (exprFieldValue != syncedExprFieldValue) {
            exprFieldValue = syncedExprFieldValue
        }
    }

    LaunchedEffect(state.isAuthenticated) {
        if (state.isAuthenticated) {
            delay(120)
            runCatching { amountFocusRequester.requestFocus() }
        }
    }

    val handleSubmit: (Boolean) -> Unit = { addAnother ->
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        viewModel.submit(
            onSaved = {
                val latest = viewModel.uiState.value
                if (latest.queuedOffline) {
                    Toast.makeText(
                        context,
                        "Saved offline — will sync automatically when connected",
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    val savedLabel = when (latest.type) {
                        "debt" -> "Debt saved"
                        "income" -> "Income saved"
                        else -> "Expense saved"
                    }
                    Toast.makeText(context, savedLabel, Toast.LENGTH_SHORT).show()
                }
                if (addAnother) {
                    viewModel.clearCalc()
                    viewModel.setDescription("")
                    if (latest.type == "debt") {
                        viewModel.setBorrowerName("")
                        viewModel.setDueDate("")
                    }
                    runCatching { amountFocusRequester.requestFocus() }
                } else {
                    onDismiss()
                }
            }
        )
    }

    val isExpense = state.type == "expense"
    val isIncome = state.type == "income"
    val isDebt = state.type == "debt"
    val accentColor = when {
        isDebt -> ObsidianColors.Warning
        isIncome -> ObsidianColors.EmeraldPrimary
        else -> ObsidianColors.Danger
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(0, dragOffsetY.roundToInt().coerceAtLeast(0)) }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = ObsidianColors.JadeSurface,
            border = BorderStroke(1.dp, ObsidianColors.HairlineHover),
            shadowElevation = 16.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                // Drag indicator + header (swipe down to dismiss)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(dismissThresholdPx) {
                            detectVerticalDragGestures(
                                onVerticalDrag = { _, dragAmount ->
                                    dragOffsetY = (dragOffsetY + dragAmount).coerceAtLeast(0f)
                                },
                                onDragEnd = {
                                    if (dragOffsetY >= dismissThresholdPx) {
                                        onDismiss()
                                    } else {
                                        dragOffsetY = 0f
                                    }
                                },
                                onDragCancel = {
                                    dragOffsetY = 0f
                                }
                            )
                        }
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(40.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(ObsidianColors.HairlineHover)
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    // Title + Close
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = when {
                                isDebt -> "Quick Debt (IOU)"
                                isIncome -> "Quick Income"
                                else -> "Quick Expense"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            color = ObsidianColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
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

                if (!state.isAuthenticated) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Sign in to Money Tracker to log transactions from the widget.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ObsidianColors.TextSecondary
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    EmeraldPrimaryButton(
                        text = "Open App",
                        onClick = onOpenMainApp,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    return@Column
                }

                // Expense / Income / Debt Toggle
                ObsidianSegmentedPill(
                    options = listOf(
                        "expense" to "Expense",
                        "income" to "Income",
                        "debt" to "Debt"
                    ),
                    selected = state.type,
                    onSelect = { viewModel.setType(it) },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Large ₱ Amount Display + Calculator Keypad Toggle
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = ObsidianColors.ObsidianCanvas,
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.4f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "₱",
                                style = MonoStyle.copy(
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.ExtraBold
                                ),
                                color = accentColor
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            OutlinedTextField(
                                value = syncedExprFieldValue,
                                onValueChange = { nextValue ->
                                    exprFieldValue = nextValue
                                    if (nextValue.text != state.expression) {
                                        viewModel.setExpression(nextValue.text)
                                    }
                                },
                                placeholder = {
                                    Text(
                                        text = "0.00",
                                        style = MonoStyle.copy(fontSize = 26.sp, fontWeight = FontWeight.Bold),
                                        color = ObsidianColors.TextMuted
                                    )
                                },
                                singleLine = true,
                                textStyle = MonoStyle.copy(
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = ObsidianColors.TextPrimary
                                ),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    focusedBorderColor = Color.Transparent,
                                    unfocusedBorderColor = Color.Transparent,
                                    cursorColor = ObsidianColors.EmeraldPrimary
                                ),
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Decimal,
                                    imeAction = ImeAction.Next
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRequester(amountFocusRequester)
                            )
                            IconButton(
                                onClick = { showCalculator = !showCalculator },
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (showCalculator) ObsidianColors.EmeraldPrimary.copy(alpha = 0.18f)
                                        else ObsidianColors.JadeElevated
                                    )
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Calculate,
                                    contentDescription = "Toggle calculator",
                                    tint = if (showCalculator) ObsidianColors.EmeraldPrimary else ObsidianColors.TextSecondary
                                )
                            }
                        }

                        val hasOperator = state.expression.any { it in setOf('+', '-', '*', '/', '×', '÷', '%') }
                        if (hasOperator && state.evaluatedAmount != null) {
                            Text(
                                text = "= ${FinanceMath.formatPhpCurrency(state.evaluatedAmount ?: 0.0)}",
                                style = MonoStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                                color = ObsidianColors.EmeraldPrimary,
                                modifier = Modifier.padding(start = 28.dp, bottom = 4.dp)
                            )
                        }
                    }
                }

                // Inline Calculator Keypad
                AnimatedVisibility(visible = showCalculator) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val rows = listOf(
                            listOf("7", "8", "9", "÷"),
                            listOf("4", "5", "6", "×"),
                            listOf("1", "2", "3", "-"),
                            listOf(".", "0", "BACK", "+")
                        )
                        rows.forEach { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                row.forEach { key ->
                                    val isOp = key in setOf("÷", "×", "-", "+")
                                    QuickCalcKey(
                                        label = key,
                                        isAccent = isOp,
                                        isBackspace = key == "BACK",
                                        onClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            when (key) {
                                                "BACK" -> viewModel.backspaceCalc()
                                                else -> viewModel.appendCalcToken(key)
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            QuickCalcKey(
                                label = "C",
                                isAccent = false,
                                isBackspace = false,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.clearCalc()
                                },
                                modifier = Modifier.weight(1f)
                            )
                            QuickCalcKey(
                                label = "%",
                                isAccent = true,
                                isBackspace = false,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.appendCalcToken("%")
                                },
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                modifier = Modifier
                                    .weight(2f)
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(role = Role.Button) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.evaluateAndApplyCalc()
                                    },
                                shape = RoundedCornerShape(12.dp),
                                color = ObsidianColors.EmeraldPrimary
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "= Apply",
                                        style = MonoStyle.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp),
                                        color = ObsidianColors.TextOnAccent
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (isDebt) {
                    OutlinedTextField(
                        value = state.borrowerName,
                        onValueChange = { viewModel.setBorrowerName(it) },
                        label = { Text("Who owes you?") },
                        placeholder = { Text("e.g., Alex, Mom") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            imeAction = ImeAction.Next
                        ),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = ObsidianColors.ObsidianCanvas,
                            unfocusedContainerColor = ObsidianColors.ObsidianCanvas,
                            focusedBorderColor = ObsidianColors.EmeraldPrimary,
                            unfocusedBorderColor = ObsidianColors.HairlineHover,
                            focusedLabelColor = ObsidianColors.EmeraldPrimary,
                            unfocusedLabelColor = ObsidianColors.TextSecondary,
                            focusedTextColor = ObsidianColors.TextPrimary,
                            unfocusedTextColor = ObsidianColors.TextPrimary,
                            cursorColor = ObsidianColors.EmeraldPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                }

                // Description Input
                OutlinedTextField(
                    value = state.description,
                    onValueChange = { viewModel.setDescription(it) },
                    label = { Text(if (isDebt) "Note (optional)" else "Description") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Done
                    ),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = ObsidianColors.ObsidianCanvas,
                        unfocusedContainerColor = ObsidianColors.ObsidianCanvas,
                        focusedBorderColor = ObsidianColors.EmeraldPrimary,
                        unfocusedBorderColor = ObsidianColors.HairlineHover,
                        focusedLabelColor = ObsidianColors.EmeraldPrimary,
                        unfocusedLabelColor = ObsidianColors.TextSecondary,
                        focusedTextColor = ObsidianColors.TextPrimary,
                        unfocusedTextColor = ObsidianColors.TextPrimary,
                        cursorColor = ObsidianColors.EmeraldPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(12.dp))

                if (state.isLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp,
                            color = ObsidianColors.EmeraldPrimary
                        )
                    }
                } else {
                    if (isExpense) {
                        val displayCategories = state.orderedCategories.ifEmpty { state.categories }
                        val isAutoSuggested = !state.categoryManuallyPicked &&
                            state.suggestedCategoryId != null &&
                            state.selectedCategoryId == state.suggestedCategoryId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Category",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ObsidianColors.TextSecondary
                                )
                                if (isAutoSuggested) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = ObsidianColors.EmeraldPrimary.copy(alpha = 0.18f),
                                        border = BorderStroke(1.dp, ObsidianColors.EmeraldPrimary.copy(alpha = 0.45f))
                                    ) {
                                        Text(
                                            text = "Auto",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = ObsidianColors.EmeraldBright,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            if (isAutoSuggested && !state.suggestionReason.isNullOrBlank()) {
                                Text(
                                    text = state.suggestionReason.orEmpty(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ObsidianColors.EmeraldBright,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 8.dp)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            displayCategories.forEach { cat ->
                                val selected = state.selectedCategoryId == cat.id
                                QuickSelectChip(
                                    label = cat.name,
                                    selected = selected,
                                    onClick = { viewModel.setCategory(cat.id) },
                                    leadingIcon = {
                                        CategoryIcon(
                                            categoryName = cat.name,
                                            storedIcon = cat.icon,
                                            tint = if (selected) ObsidianColors.TextOnAccent else ObsidianColors.TextSecondary,
                                            size = 15.dp
                                        )
                                    }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (state.useEmergencyFund) {
                                ObsidianColors.SkyBlue.copy(alpha = 0.14f)
                            } else {
                                ObsidianColors.JadeElevated
                            },
                            border = BorderStroke(
                                1.dp,
                                if (state.useEmergencyFund) {
                                    ObsidianColors.SkyBlue.copy(alpha = 0.45f)
                                } else {
                                    ObsidianColors.Hairline
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Shield,
                                        contentDescription = null,
                                        tint = if (state.useEmergencyFund) ObsidianColors.SkyBlue else ObsidianColors.TextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Paid from Emergency Fund",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = ObsidianColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Switch(
                                    checked = state.useEmergencyFund,
                                    onCheckedChange = { viewModel.setUseEmergencyFund(it) },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = ObsidianColors.TextOnAccent,
                                        checkedTrackColor = ObsidianColors.SkyBlue,
                                        uncheckedThumbColor = ObsidianColors.TextSecondary,
                                        uncheckedTrackColor = ObsidianColors.JadeSurface
                                    )
                                )
                            }
                        }

                        val selectedCat = state.categories.find { it.id == state.selectedCategoryId }
                        val hintText: String
                        val hintColor: Color
                        when {
                            state.useEmergencyFund -> {
                                hintText = "Deducts from your Emergency Fund (won't affect Wants or Grocery)"
                                hintColor = ObsidianColors.SkyBlue
                            }
                            FinanceMath.isGroceryCategory(selectedCat?.name) -> {
                                hintText = "Counts toward your Grocery Budget"
                                hintColor = ObsidianColors.EmeraldBright
                            }
                            else -> {
                                hintText = "Counts toward Wants Allowance"
                                hintColor = ObsidianColors.Warning
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = hintText,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = hintColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        if (state.paymentMethods.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            ChipSectionLabel("Payment Method")
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                state.paymentMethods.forEach { pm ->
                                    val selected = state.selectedPaymentMethodId == pm.id
                                    QuickSelectChip(
                                        label = pm.label,
                                        selected = selected,
                                        onClick = { viewModel.setPaymentMethod(pm.id) }
                                    )
                                }
                            }
                        }
                    } else if (isIncome) {
                        ChipSectionLabel("Where does this go?")
                        val allocOptions = listOf(
                            FinanceMath.INCOME_ALLOC_SPLIT to "50/50 Split",
                            FinanceMath.INCOME_ALLOC_WANTS to "Wants",
                            FinanceMath.INCOME_ALLOC_EMERGENCY to "Emergency",
                            FinanceMath.INCOME_ALLOC_GROCERY to "Grocery",
                            FinanceMath.INCOME_ALLOC_UTILITIES to "Utilities",
                            FinanceMath.INCOME_ALLOC_SINKING to "Sinking",
                            FinanceMath.INCOME_ALLOC_NEXT_MONTH to "Next Month",
                            FinanceMath.INCOME_ALLOC_EXCLUDE to "Decide Later",
                            FinanceMath.INCOME_ALLOC_BUDGET to "Budget"
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            allocOptions.forEach { (key, label) ->
                                QuickSelectChip(
                                    label = label,
                                    selected = state.budgetAllocation == key,
                                    onClick = { viewModel.setBudgetAllocation(key) }
                                )
                            }
                        }
                        if (state.budgetAllocation == FinanceMath.INCOME_ALLOC_SPLIT) {
                            val amt = state.evaluatedAmount ?: FinanceMath.evaluateCalcExpression(state.expression) ?: 0.0
                            val totalCents = FinanceMath.toCents(amt.coerceAtLeast(0.0))
                            val efCents = totalCents / 2L
                            val wantsCents = totalCents - efCents
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "50/50 Split: ${FinanceMath.formatPhpCurrency(FinanceMath.fromCents(wantsCents))} Wants · ${FinanceMath.formatPhpCurrency(FinanceMath.fromCents(efCents))} Emergency",
                                style = MaterialTheme.typography.bodySmall,
                                color = ObsidianColors.EmeraldBright,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (state.budgetAllocation == FinanceMath.INCOME_ALLOC_SINKING) {
                            Spacer(modifier = Modifier.height(10.dp))
                            ChipSectionLabel("Target Sinking Fund")
                            if (state.sinkingFunds.isEmpty()) {
                                Text(
                                    text = "No active sinking funds yet.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ObsidianColors.TextMuted
                                )
                            } else {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    state.sinkingFunds.forEach { sf ->
                                        QuickSelectChip(
                                            label = sf.name,
                                            selected = state.sinkingFundId == sf.id,
                                            onClick = { viewModel.setSinkingFund(sf.id) }
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // Debt quick-log settlement options
                        ChipSectionLabel("When repaid, how should it count?")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            QuickSelectChip(
                                label = "Don't track",
                                selected = !state.trackAsIncome,
                                onClick = { viewModel.setTrackAsIncome(false) }
                            )
                            QuickSelectChip(
                                label = "Count as Income",
                                selected = state.trackAsIncome,
                                onClick = { viewModel.setTrackAsIncome(true) }
                            )
                        }
                        if (state.trackAsIncome) {
                            Spacer(modifier = Modifier.height(10.dp))
                            ChipSectionLabel("Default Allocation")
                            val debtAllocOptions = listOf(
                                FinanceMath.INCOME_ALLOC_SPLIT to "50/50 Split",
                                FinanceMath.INCOME_ALLOC_WANTS to "Wants",
                                FinanceMath.INCOME_ALLOC_EMERGENCY to "Emergency",
                                FinanceMath.INCOME_ALLOC_GROCERY to "Grocery",
                                FinanceMath.INCOME_ALLOC_UTILITIES to "Utilities",
                                FinanceMath.INCOME_ALLOC_SINKING to "Sinking",
                                FinanceMath.INCOME_ALLOC_NEXT_MONTH to "Next Month",
                                FinanceMath.INCOME_ALLOC_BUDGET to "Budget",
                                FinanceMath.INCOME_ALLOC_EXCLUDE to "Decide Later"
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                debtAllocOptions.forEach { (key, label) ->
                                    QuickSelectChip(
                                        label = label,
                                        selected = state.debtIncomeAllocation == key,
                                        onClick = { viewModel.setDebtIncomeAllocation(key) }
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (isDebt) {
                    ChipSectionLabel("Lent Date")
                }

                // Date Picker Trigger + Today/Yesterday Pills + Optional Installment Toggle
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.CenterVertically)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(role = Role.Button) { showDatePicker = true },
                        shape = RoundedCornerShape(12.dp),
                        color = ObsidianColors.JadeElevated,
                        border = BorderStroke(1.dp, ObsidianColors.Hairline)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CalendarMonth,
                                contentDescription = "Pick date",
                                tint = ObsidianColors.EmeraldPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = FinanceMath.formatDateDisplay(state.dateStr, "MMM dd, yyyy")
                                    .ifBlank { state.dateStr },
                                style = MonoStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                                color = ObsidianColors.TextPrimary,
                                maxLines = 1
                            )
                        }
                    }

                    QuickDatePills(
                        selectedDateStr = state.dateStr,
                        onSelectDate = { viewModel.setDate(it) },
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                }

                if (isDebt) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(role = Role.Button) { showDueDatePicker = true },
                            shape = RoundedCornerShape(12.dp),
                            color = ObsidianColors.JadeElevated,
                            border = BorderStroke(1.dp, ObsidianColors.Hairline)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CalendarMonth,
                                        contentDescription = "Pick due date",
                                        tint = ObsidianColors.Warning,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = if (state.dueDateStr.isBlank()) {
                                            "Due Date (Optional)"
                                        } else {
                                            "Due ${FinanceMath.formatDateDisplay(state.dueDateStr, "MMM dd, yyyy").ifBlank { state.dueDateStr }}"
                                        },
                                        style = MonoStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                                        color = if (state.dueDateStr.isBlank()) ObsidianColors.TextMuted else ObsidianColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        if (state.dueDateStr.isNotBlank()) {
                            Spacer(modifier = Modifier.width(8.dp))
                            TextButton(
                                onClick = { viewModel.setDueDate("") },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Clear", color = ObsidianColors.Danger)
                            }
                        }
                    }
                }

                if (isExpense) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Installment",
                            style = MaterialTheme.typography.labelLarge,
                            color = ObsidianColors.TextSecondary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = state.isInstallment,
                            onCheckedChange = { viewModel.setInstallment(it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ObsidianColors.TextOnAccent,
                                checkedTrackColor = ObsidianColors.EmeraldPrimary,
                                uncheckedThumbColor = ObsidianColors.TextSecondary,
                                uncheckedTrackColor = ObsidianColors.JadeMuted
                            )
                        )
                    }
                }

                val parsedQuickDate = remember(state.dateStr) { FinanceMath.parseLocalDate(state.dateStr) }
                val isBeforeDec2026 = parsedQuickDate != null &&
                    parsedQuickDate.isBefore(LocalDate.of(FinanceMath.MIN_YEAR, FinanceMath.MIN_MONTH, 1))
                if (isBeforeDec2026) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ObsidianColors.Warning.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, ObsidianColors.Warning.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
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
                                text = "This date is before Dec 2026. It will still be saved, but monthly views start at Dec 2026.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ObsidianColors.Warning
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = isExpense && state.isInstallment) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(2, 3, 6, 12, 24).forEach { months ->
                            val selected = state.installmentMonths == months
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { viewModel.setInstallment(true, months) },
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) ObsidianColors.ElectricViolet else ObsidianColors.JadeElevated,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) ObsidianColors.ElectricViolet else ObsidianColors.Hairline
                                )
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "${months}m",
                                        style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                                        color = if (selected) Color.White else ObsidianColors.TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }

                if (!state.error.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = state.error.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianColors.Danger
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                if (state.isSaving) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(ObsidianColors.JadeMuted),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.5.dp,
                            color = ObsidianColors.EmeraldPrimary
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { handleSubmit(true) },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, ObsidianColors.HairlineHover),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = ObsidianColors.TextPrimary
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                            modifier = Modifier
                                .weight(1.25f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = "Save & Add Another",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        EmeraldPrimaryButton(
                            text = "Save",
                            onClick = { handleSubmit(false) },
                            modifier = Modifier.weight(0.95f)
                        )
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val initialMillis = FinanceMath.parseLocalDate(state.dateStr)
            ?.atStartOfDay(ZoneOffset.UTC)
            ?.toInstant()
            ?.toEpochMilli()
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)

        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            colors = DatePickerDefaults.colors(containerColor = ObsidianColors.JadeElevated),
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            val selectedLocal = Instant.ofEpochMilli(millis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                            viewModel.setDate(selectedLocal.format(FinanceMath.ISO_DATE))
                        }
                        showDatePicker = false
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("OK", color = ObsidianColors.EmeraldPrimary)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDatePicker = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", color = ObsidianColors.TextSecondary)
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showDueDatePicker) {
        val initialMillis = (FinanceMath.parseLocalDate(state.dueDateStr) ?: LocalDate.now())
            .atStartOfDay(ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli()
        val duePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)

        DatePickerDialog(
            onDismissRequest = { showDueDatePicker = false },
            colors = DatePickerDefaults.colors(containerColor = ObsidianColors.JadeElevated),
            confirmButton = {
                TextButton(
                    onClick = {
                        duePickerState.selectedDateMillis?.let { millis ->
                            val selectedLocal = Instant.ofEpochMilli(millis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                            viewModel.setDueDate(selectedLocal.format(FinanceMath.ISO_DATE))
                        }
                        showDueDatePicker = false
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("OK", color = ObsidianColors.EmeraldPrimary)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDueDatePicker = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", color = ObsidianColors.TextSecondary)
                }
            }
        ) {
            DatePicker(state = duePickerState)
        }
    }
}

@Composable
private fun ChipSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = ObsidianColors.TextSecondary,
        modifier = Modifier.padding(bottom = 6.dp)
    )
}

@Composable
private fun QuickSelectChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    leadingIcon: (@Composable () -> Unit)? = null
) {
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = if (selected) ObsidianColors.EmeraldPrimary else ObsidianColors.JadeElevated,
            border = BorderStroke(
                1.dp,
                if (selected) ObsidianColors.EmeraldBright else ObsidianColors.Hairline
            )
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (leadingIcon != null) {
                    leadingIcon()
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = if (selected) ObsidianColors.TextOnAccent else ObsidianColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun QuickCalcKey(
    label: String,
    isAccent: Boolean,
    isBackspace: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (isAccent) ObsidianColors.ElectricViolet.copy(alpha = 0.2f) else ObsidianColors.JadeElevated,
        border = BorderStroke(1.dp, ObsidianColors.Hairline)
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (isBackspace) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Backspace,
                    contentDescription = "Backspace",
                    tint = ObsidianColors.TextPrimary,
                    modifier = Modifier.size(18.dp)
                )
            } else {
                Text(
                    text = label,
                    style = MonoStyle.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
                    color = if (isAccent) ObsidianColors.ElectricViolet else ObsidianColors.TextPrimary
                )
            }
        }
    }
}
