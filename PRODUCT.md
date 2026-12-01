# Product

<!-- impeccable:product-schema 1 -->

## Platform

web

## Users

Individual users managing personal single-wallet finances, recurring obligations, sinking funds, variable bills, payment cards, and installment purchases in Philippine Pesos (`PHP` / `₱`), authenticated per account via Supabase.

## Product Purpose

Money Tracker replaces fragmented spreadsheets with a unified personal finance workspace for tracking Cash on Hand, zero-based monthly Money Left and Wants pacing, sinking funds, variable utility caps, spending trends, category distributions, recurring auto-posted transactions, and daily cashflow schedules.

## Positioning

A visible-by-default web personal ledger (with optional privacy masking toggle) engineered around single-wallet accounting, zero-based Money Left allocation, calendar-anchored recurring automation, multi-month installment splits, and deduplicated calendar cashflow projections backed directly by the user's Supabase database.

## Operating Context

- Authenticated web application built with React, Vite, React Router, Recharts, `date-fns`, Motion, Lucide React, and `@supabase/supabase-js`.
- Currency formatting uses `en-PH` (`PHP` / `₱`) across all ledgers, charts, KPIs, and cards.
- Web Dashboard opens Visible by default (`isPrivacyMode` initialized to `false`) with a header toggle to mask sensitive balances (`••••••`) whenever needed.
- Month selection starts from December 2026 (`minMonth={11}`, `minYear={2026}`) forward across Dashboard, Expenses, Income, and Calendar views; August–November 2026 history is archived, and expense/income date pickers display a soft warning when choosing an archived pre-December 2026 date.

## Capabilities and Constraints

- **Brand & Release**: `Money Tracker` (`v1.4.0`, build `6`), preserving release history from `v1.0.0` (formerly WalletWatch).
- **Dashboard, Cash on Hand & Money Left Waterfall**:
  - `BalanceCard` displays cumulative **Cash on Hand** (`allTotalIncome - allTotalExpenses`), while period KPI cards show selected **Monthly Income** (`periodIncome`) and **Monthly Spent** (`periodExpenses`), plus a **Spending Trend** chart (`Trend | Categories | Averages`) fetched via parallel queries in `useDashboard`.
  - `BudgetPlanPanel` wires `useBudgetPlan` and `budgetMath.js` to calculate the zero-based **Monthly Money Left** waterfall (`Monthly Income` -> `- Essential Commitments` -> `- Sinking Funds` -> `= Money Left to Allocate` -> `- Emergency Fund` (`%` or `₱`) -> `= Wants Allowance` -> `- Non-Essential Recurring & Wants Spent` -> `= Wants Left`) with **Left This Month**, **Safe / Day**, and **Safe / Week** pacing.
- **Variable Bills & Sinking Funds**:
  - Variable/capped expense rules reserve their monthly cap while unsettled, deduct overages from Wants immediately, and split settled leftovers by `spillover_wants_pct` (50% Wants / 50% Emergency default) when marked settled.
  - Sinking funds track goal targets, saved amounts, target dates, cadence (`one_time`, `semi_annual`, `annual`), optional monthly overrides, and quick top-ups.
- **Expenses & Income Ledgers**:
  - Month-scoped Expense ledger tracks **Total Spent**, **Essential**, and **Wants** totals, Essential/Non-Essential classification (auto-defaulted from category), optional linkage to a Variable Bill, multi-category/payment-method filters, inline calculator, and multi-month installment batching.
  - Month-scoped Income ledger tracks **Total Income** and **Expected Remaining** unposted recurring income.
- **Calendar & Recurring Engine**:
  - Calendar-anchored recurring rules support 5 frequencies (`monthly` with `end_of_month` & month-length clamping, `flexible_monthly`, `interval`, `semi_annual`, `annual`), Essential/Non-Essential tagging, and Variable Bill caps.
  - `useAutoPost` deduplicates strictly by `recurring_id` in the target `(year, month)` and skips `flexible_monthly` and `is_variable_bill` rules.
  - Calendar uses `projectRecurringForMonth` to suppress already-posted recurring items and renders an `"Anytime This Month"` checklist strip for 1-tap flexible logging.
- **Pre-Migration Resilience**: If the `v1.4.0` Supabase tables (`budget_settings`, `sinking_funds`, `variable_bill_months`) or columns have not been migrated yet, reads fall back gracefully to defaults with a migration banner while writes surface a clear SQL migration prompt.
