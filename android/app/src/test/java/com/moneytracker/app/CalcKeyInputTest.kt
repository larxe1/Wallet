package com.moneytracker.app

import com.moneytracker.app.ui.components.CalcKeyInput
import com.moneytracker.app.widget.formatRecentExpenseDay
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalcKeyInputTest {

    private fun type(vararg keys: String): String {
        var expression = ""
        var justEvaluated = false
        keys.forEach { key ->
            val next = CalcKeyInput.press(expression, key, justEvaluated)
            expression = next.expression
            justEvaluated = next.justEvaluated
        }
        return expression
    }

    @Test
    fun digitsAppendWithoutLeadingZeroRuns() {
        assertEquals("125", type("1", "2", "5"))
        assertEquals("5", type("0", "5"))
        assertEquals("0", type("00"))
        assertEquals("0", type("0", "00"))
        assertEquals("1200", type("1", "2", "00"))
        assertEquals("10+5", type("1", "0", "+", "0", "5"))
    }

    @Test
    fun onlyOneDecimalPointPerNumber() {
        assertEquals("0.5", type(".", "5"))
        assertEquals("1.25", type("1", ".", "2", ".", "5"))
        assertEquals("1.5+0.5", type("1", ".", "5", "+", ".", "5"))
    }

    @Test
    fun aSecondOperatorReplacesThePendingOne() {
        assertEquals("5×", type("5", "+", "×"))
        assertEquals("5+3", type("5", "×", "+", "3"))
        assertEquals("5+", type("5", ".", "+"))
        assertEquals("", type("+"))
        assertEquals("-", type("−"))
        assertEquals("", type("−", "+"))
    }

    @Test
    fun percentOnlyFollowsADigit() {
        assertEquals("200+10%", type("2", "00", "+", "1", "0", "%"))
        assertEquals("200+", type("2", "00", "+", "%"))
        assertEquals("10%", type("1", "0", "%", "5"))
    }

    @Test
    fun equalsCollapsesToACentavoExactAmount() {
        assertEquals("375", type("1", "2", "5", "×", "3", "="))
        assertEquals("33.33", type("1", "00", "÷", "3", "="))
        assertEquals("220", type("2", "00", "+", "1", "0", "%", "="))
        assertEquals("0.30", type(".", "1", "+", ".", "2", "="))
    }

    @Test
    fun equalsLeavesAnUnfinishedOrNegativeExpressionAlone() {
        assertEquals("5+", type("5", "+", "="))
        assertEquals("5−9", type("5", "−", "9", "="))
        assertEquals("", type("="))
    }

    @Test
    fun typingAfterEqualsStartsANewAmountButOperatorsContinue() {
        assertEquals("7", type("2", "+", "3", "=", "7"))
        assertEquals("0.5", type("2", "+", "3", "=", ".", "5"))
        assertEquals("5×2", type("2", "+", "3", "=", "×", "2"))
    }

    @Test
    fun backspaceAndClear() {
        assertEquals("12", type("1", "2", "+", CalcKeyInput.KEY_BACKSPACE))
        assertEquals("", type(CalcKeyInput.KEY_BACKSPACE))
        assertEquals("", type("1", "2", "+", "3", CalcKeyInput.KEY_CLEAR))
    }

    @Test
    fun hasOperatorIgnoresALeadingMinus() {
        assertFalse(CalcKeyInput.hasOperator("125"))
        assertFalse(CalcKeyInput.hasOperator("-125"))
        assertTrue(CalcKeyInput.hasOperator("125+"))
        assertTrue(CalcKeyInput.hasOperator("10%"))
    }

    @Test
    fun widgetRecentExpenseDayLabel() {
        val today = LocalDate.of(2026, 12, 28)
        assertEquals("Today", formatRecentExpenseDay("2026-12-28", today))
        assertEquals("Yesterday", formatRecentExpenseDay("2026-12-27", today))
        assertEquals("Dec 20", formatRecentExpenseDay("2026-12-20", today))
        assertEquals("", formatRecentExpenseDay(null, today))
        assertEquals("", formatRecentExpenseDay("not-a-date", today))
    }
}
