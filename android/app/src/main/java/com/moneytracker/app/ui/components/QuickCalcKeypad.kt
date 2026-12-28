package com.moneytracker.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moneytracker.app.domain.FinanceMath
import com.moneytracker.app.ui.theme.MonoStyle
import com.moneytracker.app.ui.theme.ObsidianColors
import java.util.Locale

data class CalcKeyResult(
    val expression: String,
    /** True right after "=", so the next digit starts a new amount instead of appending. */
    val justEvaluated: Boolean
)

/**
 * Pure keypad rules for the quick-log calculator: one operator at a time, one decimal point per
 * number, no leading zero runs, and "=" collapses the expression to a peso amount.
 */
object CalcKeyInput {
    const val KEY_CLEAR = "C"
    const val KEY_BACKSPACE = "BACK"
    const val KEY_EQUALS = "="

    private val OPERATORS = setOf('+', '-', '−', '*', '×', '/', '÷')

    fun press(expression: String, key: String, justEvaluated: Boolean = false): CalcKeyResult {
        return when (key) {
            KEY_CLEAR -> CalcKeyResult("", false)
            KEY_BACKSPACE -> CalcKeyResult(expression.dropLast(1), false)
            KEY_EQUALS -> evaluate(expression)
            "%" -> CalcKeyResult(appendPercent(expression), false)
            "." -> CalcKeyResult(appendDecimal(expression, justEvaluated), false)
            "+", "−", "×", "÷" -> CalcKeyResult(appendOperator(expression, key), false)
            else -> CalcKeyResult(appendDigits(expression, key, justEvaluated), false)
        }
    }

    fun hasOperator(expression: String): Boolean {
        return expression.drop(1).any { it in OPERATORS } || expression.contains('%')
    }

    private fun currentNumber(expression: String): String {
        return expression.takeLastWhile { it !in OPERATORS }
    }

    private fun appendDigits(expression: String, digits: String, justEvaluated: Boolean): String {
        if (digits.isEmpty() || !digits.all { it.isDigit() }) return expression
        val base = if (justEvaluated) "" else expression
        val number = currentNumber(base)
        if (number.endsWith('%')) return base
        return when {
            // "0" then "5" becomes "5"; "00" on an empty number is a single "0".
            number == "0" -> if (digits.all { it == '0' }) base else base.dropLast(1) + digits.trimStart('0')
            number.isEmpty() && digits.all { it == '0' } -> base + "0"
            else -> base + digits
        }
    }

    private fun appendDecimal(expression: String, justEvaluated: Boolean): String {
        if (justEvaluated) return "0."
        val number = currentNumber(expression)
        if (number.contains('.') || number.endsWith('%')) return expression
        return expression + if (number.isEmpty()) "0." else "."
    }

    private fun appendOperator(expression: String, operator: String): String {
        if (expression.isEmpty()) return if (operator == "−") "-" else ""
        val trimmed = expression.trimEnd('.')
        if (trimmed.isEmpty()) return ""
        val last = trimmed.last()
        if (last !in OPERATORS) return trimmed + operator
        // Replace the pending operator; a lone leading minus is dropped by any other operator.
        return if (trimmed.length == 1) {
            if (operator == "−") trimmed else ""
        } else {
            trimmed.dropLast(1) + operator
        }
    }

    private fun appendPercent(expression: String): String {
        val last = expression.lastOrNull() ?: return expression
        return if (last.isDigit()) "$expression%" else expression
    }

    private fun evaluate(expression: String): CalcKeyResult {
        val result = FinanceMath.evaluateCalcExpression(expression)
        if (result == null || !result.isFinite() || result < 0.0) {
            return CalcKeyResult(expression, false)
        }
        val cents = FinanceMath.toCents(result)
        val formatted = if (cents % 100L == 0L) {
            (cents / 100L).toString()
        } else {
            String.format(Locale.US, "%d.%02d", cents / 100L, cents % 100L)
        }
        return CalcKeyResult(formatted, true)
    }
}

private val KEYPAD_ROWS: List<List<String>> = listOf(
    listOf(CalcKeyInput.KEY_CLEAR, "%", "÷", CalcKeyInput.KEY_BACKSPACE),
    listOf("7", "8", "9", "×"),
    listOf("4", "5", "6", "−"),
    listOf("1", "2", "3", "+"),
    listOf("00", "0", ".", CalcKeyInput.KEY_EQUALS)
)

private fun keyDescription(key: String): String = when (key) {
    CalcKeyInput.KEY_CLEAR -> "Clear"
    CalcKeyInput.KEY_BACKSPACE -> "Backspace"
    CalcKeyInput.KEY_EQUALS -> "Equals"
    "%" -> "Percent"
    "÷" -> "Divide"
    "×" -> "Multiply"
    "−" -> "Subtract"
    "+" -> "Add"
    "." -> "Decimal point"
    else -> key
}

/** Always-visible calculator keypad for the quick-log sheet. */
@Composable
fun QuickCalcKeypad(
    onKey: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        KEYPAD_ROWS.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                row.forEach { key ->
                    QuickCalcKey(
                        key = key,
                        onClick = { onKey(key) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickCalcKey(
    key: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDigit = key.all { it.isDigit() } || key == "."
    val isEquals = key == CalcKeyInput.KEY_EQUALS
    val isOperator = key in setOf("+", "−", "×", "÷")
    val container = when {
        isEquals -> ObsidianColors.EmeraldPrimary
        isDigit -> ObsidianColors.JadeElevated
        else -> ObsidianColors.JadeMuted
    }
    val content = when {
        isEquals -> ObsidianColors.TextOnAccent
        isOperator -> ObsidianColors.EmeraldBright
        isDigit -> ObsidianColors.TextPrimary
        else -> ObsidianColors.TextSecondary
    }

    Box(
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(container)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = keyDescription(key) },
        contentAlignment = Alignment.Center
    ) {
        if (key == CalcKeyInput.KEY_BACKSPACE) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Backspace,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(20.dp)
            )
        } else {
            Text(
                text = key,
                style = MonoStyle.copy(
                    fontSize = 20.sp,
                    fontWeight = if (isDigit) FontWeight.Medium else FontWeight.SemiBold
                ),
                color = content,
                maxLines = 1
            )
        }
    }
}
