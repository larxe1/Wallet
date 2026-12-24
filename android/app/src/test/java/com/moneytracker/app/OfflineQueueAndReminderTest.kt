package com.moneytracker.app

import com.moneytracker.app.data.local.BillReminderStore
import com.moneytracker.app.data.local.KeyValueStorage
import com.moneytracker.app.data.local.OfflineQueueStore
import com.moneytracker.app.data.model.BillReminderSettings
import com.moneytracker.app.data.model.Debt
import com.moneytracker.app.data.model.Expense
import com.moneytracker.app.data.model.ExpenseInsert
import com.moneytracker.app.data.model.IncomeInsert
import com.moneytracker.app.data.model.PaymentMethod
import com.moneytracker.app.data.model.PendingTransaction
import com.moneytracker.app.data.model.RecurringTransaction
import com.moneytracker.app.data.model.StatementDueOverride
import com.moneytracker.app.data.model.VariableBillMonth
import com.moneytracker.app.data.remote.SupabaseClient
import com.moneytracker.app.data.remote.SupabaseException
import com.moneytracker.app.domain.FinanceMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class OfflineQueueAndReminderTest {

    private class InMemoryStorage : KeyValueStorage {
        private val map = mutableMapOf<String, String>()
        override fun getString(key: String): String? = map[key]
        override fun putString(key: String, value: String) {
            map[key] = value
        }

        override fun remove(key: String) {
            map.remove(key)
        }
    }

    @Test
    fun offlineQueueStore_enqueuesDeduplicatesTracksAttemptsAndDrainsFifo() {
        val storage = InMemoryStorage()
        val store = OfflineQueueStore(storage)
        assertEquals(0, store.pendingCountFlow.value)

        val expTx = PendingTransaction(
            id = "p-1",
            clientRequestId = "cid-1",
            type = "expense",
            expenseInsert = ExpenseInsert(
                userId = "u1",
                walletId = "w1",
                amount = 250.0,
                description = "Coffee",
                expenseDate = "2026-12-06",
                clientRequestId = "cid-1"
            ),
            createdAtIso = "2026-12-06T08:00:00Z"
        )
        val incTx = PendingTransaction(
            id = "p-2",
            clientRequestId = "cid-2",
            type = "income",
            incomeInsert = IncomeInsert(
                userId = "u1",
                walletId = "w1",
                amount = 5000.0,
                description = "Bonus",
                incomeDate = "2026-12-06",
                clientRequestId = "cid-2"
            ),
            createdAtIso = "2026-12-06T08:05:00Z"
        )

        assertTrue(store.enqueue(expTx))
        // Duplicate clientRequestId is rejected idempotently
        assertFalse(store.enqueue(expTx))
        assertTrue(store.enqueue(incTx))

        assertEquals(2, store.pendingCountFlow.value)
        assertEquals(listOf("cid-1", "cid-2"), store.getAll().map { it.clientRequestId })

        // Attempt failure increments attempts and stores lastError
        store.markAttemptFailed("cid-1", "SocketTimeoutException")
        val updatedFirst = store.getAll().first()
        assertEquals(1, updatedFirst.attempts)
        assertEquals("SocketTimeoutException", updatedFirst.lastError)

        // Drain FIFO: remove cid-1, cid-2 remains
        assertTrue(store.remove("cid-1"))
        assertEquals(1, store.pendingCountFlow.value)
        assertEquals(listOf("cid-2"), store.getAll().map { it.clientRequestId })

        // Re-instantiating over same backing storage restores persisted queue
        val reloaded = OfflineQueueStore(storage)
        assertEquals(1, reloaded.pendingCountFlow.value)
        assertEquals("cid-2", reloaded.getAll().first().clientRequestId)

        reloaded.clear()
        assertEquals(0, reloaded.pendingCountFlow.value)
    }

    @Test
    fun billReminderStore_persistsSanitizedSettingsAndDeduplicatesDailyNotifications() {
        val storage = InMemoryStorage()
        val store = BillReminderStore(storage)

        // Defaults disabled
        assertFalse(store.getSettings().enabled)
        assertEquals(2, store.getSettings().leadDays)

        // Out-of-range values are clamped cleanly
        store.saveSettings(
            BillReminderSettings(
                enabled = true,
                leadDays = 99,
                includeFlexible = true,
                hourOfDay = 29,
                minute = -5
            )
        )
        val saved = store.getSettings()
        assertTrue(saved.enabled)
        assertEquals(14, saved.leadDays)
        assertTrue(saved.includeFlexible)
        assertEquals(23, saved.hourOfDay)
        assertEquals(0, saved.minute)

        // Same-day notification dedup + pruning
        assertFalse(store.wasNotifiedOnDate("cc-due-rcbc-2026-12", "2027-01-02"))
        store.markNotified("cc-due-rcbc-2026-12", "2027-01-02")
        store.markNotified("old-bill-1", "2026-12-20")
        assertTrue(store.wasNotifiedOnDate("cc-due-rcbc-2026-12", "2027-01-02"))
        assertFalse(store.wasNotifiedOnDate("cc-due-rcbc-2026-12", "2027-01-03"))

        store.pruneNotifiedBefore("2026-12-26")
        assertFalse(store.wasNotifiedOnDate("old-bill-1", "2026-12-20"))
        assertTrue(store.wasNotifiedOnDate("cc-due-rcbc-2026-12", "2027-01-02"))
    }

    @Test
    fun billReminders_onlyIncludeBillsAndCardDueDatesWithZeroPacingWarnings() {
        val rules = listOf(
            RecurringTransaction(
                id = "r-internet",
                type = "expense",
                amount = 1699.0,
                description = "PLDT Fiber",
                walletId = "w1",
                frequencyType = "monthly",
                dayOfMonth = 15,
                isActive = true
            ),
            RecurringTransaction(
                id = "r-elec",
                type = "expense",
                amount = 4000.0,
                description = "Meralco",
                walletId = "w1",
                frequencyType = "monthly",
                dayOfMonth = 14,
                isVariableBill = true,
                isActive = true
            ),
            RecurringTransaction(
                id = "r-flex-water",
                type = "expense",
                amount = 600.0,
                description = "Water Refill",
                walletId = "w1",
                frequencyType = "flexible_monthly",
                isActive = true
            ),
            RecurringTransaction(
                id = "r-salary",
                type = "income",
                amount = 60000.0,
                description = "Salary",
                walletId = "w1",
                frequencyType = "monthly",
                dayOfMonth = 15,
                isActive = true
            )
        )
        val rcbc = PaymentMethod(
            id = "pm-rcbc",
            type = "credit",
            label = "RCBC",
            statementCutoffDay = 8,
            dueDaysAfterCutoff = 25,
            statementDueOverrides = mapOf(
                "2026-12" to StatementDueOverride(dueDate = "2027-01-15", paid = false, estimated = false)
            )
        )
        val expenses = listOf(
            Expense(
                id = "e-cc",
                walletId = "w1",
                paymentMethodId = "pm-rcbc",
                amount = 4500.0,
                description = "Groceries on RCBC",
                expenseDate = "2026-12-01"
            )
        )

        // Mid-month with includeFlexible = false -> flexible excluded; income excluded; zero pacing warnings
        val midMonth = FinanceMath.computeUpcomingBillReminders(
            recurring = rules,
            paymentMethods = listOf(rcbc),
            monthExpenses = emptyList(),
            allExpenses = expenses,
            variableBillMonths = emptyList(),
            today = LocalDate.of(2027, 1, 13),
            leadDays = 2,
            includeFlexible = false
        )
        assertEquals(3, midMonth.size)
        val allowedKinds = setOf("recurring_expense", "variable_bill", "flexible_expense", "credit_card_due")
        assertTrue(midMonth.all { it.kind in allowedKinds })
        assertTrue(midMonth.none { it.title.contains("pacing", ignoreCase = true) })
        assertTrue(midMonth.none { it.kind == "flexible_expense" })
        assertTrue(midMonth.any { it.kind == "credit_card_due" && it.amount == 4500.0 })

        // With includeFlexible = true -> flexible monthly bill included
        val withFlexible = FinanceMath.computeUpcomingBillReminders(
            recurring = rules,
            paymentMethods = listOf(rcbc),
            monthExpenses = emptyList(),
            allExpenses = expenses,
            variableBillMonths = listOf(
                VariableBillMonth(recurringId = "r-elec", year = 2027, month = 1, isSettled = true)
            ),
            today = LocalDate.of(2027, 1, 13),
            leadDays = 2,
            includeFlexible = true
        )
        // Settled variable bill suppressed; flexible monthly included
        assertTrue(withFlexible.none { it.ruleId == "r-elec" })
        assertTrue(withFlexible.any { it.kind == "flexible_expense" && it.ruleId == "r-flex-water" })
    }

    @Test
    fun supabaseClient_detectsUniqueViolationAndMissingRpc() {
        assertTrue(SupabaseClient.isUniqueViolationException(SupabaseException("dup", 409, "23505")))
        assertTrue(SupabaseClient.isUniqueViolationException(SupabaseException("duplicate key value", 400, null)))
        assertFalse(SupabaseClient.isUniqueViolationException(SupabaseException("bad request", 400, "22P02")))

        assertTrue(SupabaseClient.isMissingRpcException(SupabaseException("not found", 404, "PGRST202")))
        assertTrue(SupabaseClient.isMissingRpcException(SupabaseException("missing fn", 400, "42883")))
    }

    @Test
    fun billReminders_includeOpenAndPartialDebtsInWindowAndOverdue_andExcludePaidOrFarFuture() {
        val today = LocalDate.of(2027, 1, 13)
        val debts = listOf(
            Debt(
                id = "d-upcoming",
                borrowerName = "Alice",
                amount = 1000.0,
                paidAmount = 250.0,
                lentDate = "2027-01-01",
                dueDate = "2027-01-15",
                status = "partial"
            ),
            Debt(
                id = "d-overdue",
                borrowerName = "Bob",
                amount = 500.0,
                paidAmount = 0.0,
                lentDate = "2026-12-20",
                dueDate = "2027-01-11",
                status = "open"
            ),
            Debt(
                id = "d-paid",
                borrowerName = "Cara",
                amount = 400.0,
                paidAmount = 400.0,
                lentDate = "2027-01-01",
                dueDate = "2027-01-14",
                status = "paid"
            ),
            Debt(
                id = "d-far",
                borrowerName = "Dan",
                amount = 600.0,
                paidAmount = 0.0,
                lentDate = "2027-01-01",
                dueDate = "2027-01-30",
                status = "open"
            ),
            Debt(
                id = "d-nodue",
                borrowerName = "Eve",
                amount = 300.0,
                paidAmount = 0.0,
                lentDate = "2027-01-01",
                dueDate = null,
                status = "open"
            )
        )

        val reminders = FinanceMath.computeUpcomingBillReminders(
            recurring = emptyList(),
            paymentMethods = emptyList(),
            monthExpenses = emptyList(),
            today = today,
            leadDays = 2,
            includeFlexible = false,
            debts = debts
        )

        assertEquals(2, reminders.size)
        val bob = reminders[0]
        assertEquals("debt:d-overdue:2027-01-11", bob.id)
        assertEquals("debt_due", bob.kind)
        assertEquals("Bob (Owed to you)", bob.title)
        assertEquals("owed_to_me", bob.debtDirection)
        assertEquals("Owed to you", bob.badge)
        assertEquals(500.0, bob.amount, 1e-6)
        assertEquals(-2, bob.daysUntilDue)
        assertTrue(bob.isOverdue)
        assertEquals("d-overdue", bob.debtId)

        val alice = reminders[1]
        assertEquals("debt:d-upcoming:2027-01-15", alice.id)
        assertEquals("debt_due", alice.kind)
        assertEquals("Alice (Owed to you)", alice.title)
        assertEquals("owed_to_me", alice.debtDirection)
        assertEquals("Owed to you", alice.badge)
        assertEquals(750.0, alice.amount, 1e-6)
        assertEquals(2, alice.daysUntilDue)
        assertFalse(alice.isOverdue)
        assertEquals("d-upcoming", alice.debtId)
    }

    @Test
    fun billReminderStore_snoozesUntilDateAndPrunesExpiredSnoozes() {
        val storage = InMemoryStorage()
        val store = BillReminderStore(storage)

        assertFalse(store.isSnoozedOnDate("debt:d1:2027-01-15", "2027-01-13"))

        store.snoozeReminderUntil("debt:d1:2027-01-15", "2027-01-15")
        store.snoozeReminderUntil("recurring-r1-2027-01-20", "2027-01-20")

        // Suppressed before untilYmd, active again on untilYmd
        assertTrue(store.isSnoozedOnDate("debt:d1:2027-01-15", "2027-01-13"))
        assertTrue(store.isSnoozedOnDate("debt:d1:2027-01-15", "2027-01-14"))
        assertFalse(store.isSnoozedOnDate("debt:d1:2027-01-15", "2027-01-15"))
        assertFalse(store.isSnoozedOnDate("debt:d1:2027-01-15", "2027-01-16"))

        // Prune expired snoozes on 2027-01-15: d1 removed, r1 kept
        store.pruneExpiredSnoozes("2027-01-15")
        val reloaded = BillReminderStore(storage)
        assertFalse(reloaded.isSnoozedOnDate("debt:d1:2027-01-15", "2027-01-13"))
        assertTrue(reloaded.isSnoozedOnDate("recurring-r1-2027-01-20", "2027-01-15"))
        assertFalse(reloaded.isSnoozedOnDate("recurring-r1-2027-01-20", "2027-01-20"))
    }
}
