# Product

<!-- impeccable:product-schema 1 -->

## Platform

web

## Users

Individual users managing personal single-wallet finances, recurring obligations, sinking funds, variable bills, payment cards, and installment purchases in Philippine Pesos (`PHP` / `₱`), authenticated per account via Supabase.

## Product Purpose

Money Tracker replaces fragmented spreadsheets with a unified personal finance workspace for tracking Cash on Hand, zero-based monthly Money Left and Wants pacing, sinking funds, variable utility caps, spending trends, category distributions, recurring auto-posted transactions, and daily cashflow schedules.

## Positioning

A visible-only web personal ledger engineered around single-wallet accounting, zero-based Money Left allocation, calendar-anchored recurring automation, multi-month installment splits, group-split auto-debt tracking, and deduplicated calendar cashflow projections backed directly by the user's Supabase database.

## Operating Context

- Authenticated web application built with React, Vite, React Router, Recharts, `date-fns`, Motion, Lucide React, and `@supabase/supabase-js`.
- Currency formatting uses `en-PH` (`PHP` / `₱`) across all ledgers, charts, KPIs, and cards.
- Privacy Mode was intentionally removed across Web, Android, and the Home Widget so all balances and figures remain visible at all times.
- Month selection starts from December 2026 (`minMonth={11}`, `minYear={2026}`) forward across Dashboard, Expenses, Income, and Calendar views; August–November 2026 history is archived, and expense/income date pickers display a soft warning when choosing an archived pre-December 2026 date.

## Capabilities and Constraints

- **Brand & Release**: `Money Tracker` (`v2.1.0`, build `19`), preserving release history from `v1.0.0` (formerly WalletWatch), with direct in-app Android self-updating from GitHub Releases.
- **Dashboard, Cash on Hand & Money Left Waterfall**:
  - The Dashboard opens minimal: `DashHero` (Web) / `DashboardHero` (Android) shows cumulative **Cash on Hand** (`allTotalIncome - allTotalExpenses`) with a This month / All time toggle, a single pacing line (left today · left this month), and Expense / Income buttons, next to the five most recent transactions. Everything else sits in sections that are collapsed by default and show one numeric summary each (`DashSection` on Web: Budget, Cards, Insights; `DashboardSectionRow` on Android: Budget, Bills, Funds, Insights), plus a Debts row. Open/closed state persists per device. **Insights** holds the Monthly Income / Monthly Spent KPIs with compact numbers-only month comparison pills and the **Spending Trend** chart (`Trend | Categories | Averages`) fetched via parallel queries in `useDashboard`.
  - **Android Home Widget & Quick Log**: the Glance widget (`Quick Log`) shows only the most recent expense (label, day, amount) and Expense / Income / Debt buttons that open `QuickLogActivity`. Quick Log shows the amount with an always-visible calculator keypad (`QuickCalcKeypad`, key rules in `CalcKeyInput`, centavo-exact via `FinanceMath.evaluateCalcExpression`), with a toggle to the system keyboard.
  - `BudgetPlanPanel` wires `useBudgetPlan` and `budgetMath.js` to calculate the zero-based **Monthly Money Left** waterfall (`Monthly Income` -> `- Essential Commitments` -> `- Sinking Funds` -> `= Money Left to Allocate` -> `- Emergency Fund` (`%` or `₱`) -> `= Wants Allowance` -> `- Non-Essential Recurring & Wants Spent` -> `= Wants Left`) with **Left This Month**, **Safe / Day**, and **Safe / Week** pacing, configurable prior-month leftover **Wants auto-sweep** (`50/50 Wants & Emergency`, `100% Emergency Fund`, `100% Next Month Wants`, or `Manual Only`, with swept Emergency amounts tracked separately on top of the flat or percentage monthly reserve), plus a guided **Month-End Closeout Wizard** for settling variable bills, locking Projected EF, sweeping unspent leftovers, and reviewing the month scorecard.
  - **Credit Card Billing Cycles & Statements**: Cards configured with `statement_cutoff_day` and `due_days_after_cutoff` or `payment_due_day` display cross-month statement coverage windows, due dates (with weekend roll-forward and per-statement overrides), paid status toggles, and itemized charges.
- **Two-Way Debts, Group Split -> Auto-Debt & Quick Logging**:
  - **Two-Way Debts** track both money owed to you (receivable) and money you owe (payable), surfaced with a live debt badge and overdue alerts.
  - New expenses can split the full logged amount into `1 Group Debt` or `Per Person` (equal or custom) centavo-exact debt records via `computeGroupSplitDebts`, with refund allocation auto-inferred via `inferSplitRefundAllocation`.
  - Logging supports 1-tap **expense templates**, a **global quick-add** entry point across views, a **shared active month** synchronized across ledgers and Dashboard, Duplicate mode (opening pre-filled as a new record), Save & Add Another, Undo Delete toasts, **receipt photo attachments**, and last-used payment method persistence.
- **Upcoming Bill Alerts & Cross-Device Auto-Refresh**:
  - Web and Android both display an Upcoming Alerts bell aggregating recurring expenses, unsettled variable bills, credit card statement dues, and open/overdue debts (with a live debt badge), per-day dismissal, optional browser notifications, and 20-second throttled `moneytracker:refresh-data` sync on tab focus/visibility.
- **Installments & All-Time Search**:
  - Multi-month installments created from Expenses, Calendar, or Dashboard share an `installment_group_id` (`1..N`) and surface in the collapsible **Installment Tracker** on Expenses with progress bars, next due/end dates, group editing, and future installment cleanup.
  - **All-Time Global Search** (`Ctrl K` / `"All-Time Search"` / `"All Months"`) searches across all expenses and income with type, date range, category, and payment method filters, live totals, jump-to-month navigation, and 1-click CSV export.
- **Data Safety, Categories & Settings**:
  - Settings is organized into **3 tabs** for cleaner navigation across account/app preferences, categories & payment methods, and data safety.
  - Categories support renaming/icon editing, optional **monthly caps**, server-backed merging (`merge_categories`), and usage count warnings before deletion; payment methods show usage counts before deletion and inline billing cycle configuration for credit cards.
  - **Data Safety & Backups** exports all transactions to formula-safe CSV, downloads schema-versioned full JSON backups, validates and **restores JSON backups**, and supports **bank/card CSV statement import**.
  - **Android App Updates**: Direct in-app APK self-updating checks GitHub Releases CDN metadata (`version.json` with SHA-256 and byte-size enrichment), verifies signing keys, and installs via Android PackageInstaller without requiring Obtainium.
- **Variable Bills & Sinking Funds**:
  - Variable/capped expense rules reserve their monthly cap while unsettled, deduct overages from Wants immediately, and split settled leftovers by `spillover_wants_pct` (50% Wants / 50% Emergency default) when marked settled.
  - Sinking funds track goal targets, saved amounts, target dates, cadence (`one_time`, `semi_annual`, `annual`), optional monthly overrides, and quick top-ups.
- **Expenses & Income Ledgers**:
  - Month-scoped Expense ledger tracks **Total Spent**, **Essential**, and **Wants** totals, Essential/Non-Essential classification (auto-defaulted from category), optional linkage to a Variable Bill, multi-category/payment-method filters, **bulk actions**, **category monthly cap** indicators, sticky date headers on Web, **receipt photo attachments**, inline calculator, and multi-month installment batching.
  - Month-scoped Income ledger tracks **Total Income** and **Expected Remaining** unposted recurring income, with bulk actions and shared active month selection.
- **Calendar & Recurring Engine**:
  - Calendar-anchored recurring rules support 5 frequencies (`monthly` with `end_of_month` & month-length clamping, `flexible_monthly`, `interval`, `semi_annual`, `annual`), Essential/Non-Essential tagging, and Variable Bill caps.
  - `useAutoPost` deduplicates strictly by `recurring_id` in the target `(year, month)` and skips `flexible_monthly` and `is_variable_bill` rules.
  - Calendar uses `projectRecurringForMonth` to suppress already-posted recurring items and renders an `"Anytime This Month"` checklist strip for 1-tap flexible logging.
- **Pre-Migration Resilience**: If the `v1.4.0` Supabase tables (`budget_settings`, `sinking_funds`, `variable_bill_months`) or columns have not been migrated yet, reads fall back gracefully to defaults with a migration banner while writes surface a clear SQL migration prompt.
