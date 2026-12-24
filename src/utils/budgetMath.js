import { LEDGER_START_MONTH, LEDGER_START_YEAR } from './ledgerStart.js';

export const MIGRATION_REQUIRED_ERROR =
  'Run the v1.4.0 SQL migration in Supabase SQL Editor first.';

export const V2_3_MIGRATION_REQUIRED_ERROR =
  'Run supabase/migrations/20261202_v2_3_windfall_splits_and_autosweep.sql in Supabase SQL Editor first.';

export const V2_4_MIGRATION_REQUIRED_ERROR =
  'Run supabase/migrations/20261206_v2_4_utilities_budget_and_bucket_transfers.sql in Supabase SQL Editor first.';

export const V2_5_MIGRATION_REQUIRED_ERROR =
  'Run supabase/migrations/20261206_v2_5_billing_installments_safety.sql in Supabase SQL Editor first.';

export const V2_7_MIGRATION_REQUIRED_ERROR =
  'Run supabase/migrations/20261207_v2_7_forecast_sinking_spend_and_end_date.sql in Supabase SQL Editor first.';

export const V2_8_MIGRATION_REQUIRED_ERROR =
  'Run supabase/migrations/20261213_v2_8_debts_early_pay_smart_categories.sql in Supabase SQL Editor first.';

export const V2_10_MIGRATION_REQUIRED_ERROR =
  'Run supabase/migrations/20261224_v2_10_v2_release.sql in Supabase SQL Editor first.';

export const LEDGER_START_YMD = `${String(LEDGER_START_YEAR).padStart(4, '0')}-${String(LEDGER_START_MONTH + 1).padStart(2, '0')}-01`;

export function isOnOrAfterLedgerStart(dateStr) {
  if (!dateStr) return false;
  const d = String(dateStr).slice(0, 10);
  return /^\d{4}-\d{2}-\d{2}$/.test(d) && d >= LEDGER_START_YMD;
}

export const INCOME_ALLOCATIONS = [
  'exclude',
  'budget',
  'wants',
  'emergency',
  'sinking',
  'split',
  'grocery',
  'utilities',
  'next_month',
];

const SHORT_MONTH_NAMES = [
  'Jan',
  'Feb',
  'Mar',
  'Apr',
  'May',
  'Jun',
  'Jul',
  'Aug',
  'Sep',
  'Oct',
  'Nov',
  'Dec',
];

export function resolveIncomeAllocation(incomeRow) {
  const raw = String(incomeRow?.budget_allocation ?? incomeRow?.budgetAllocation ?? '')
    .trim()
    .toLowerCase();
  if (INCOME_ALLOCATIONS.includes(raw)) {
    return raw;
  }
  const hasRecurringLink = Boolean(incomeRow?.recurring_id ?? incomeRow?.recurringId);
  return hasRecurringLink ? 'budget' : 'exclude';
}

export function toCents(value) {
  const n = Number(value);
  if (!Number.isFinite(n)) return 0;
  return Math.round(n * 100) || 0;
}

export function fromCents(cents) {
  const c = Number(cents);
  if (!Number.isFinite(c)) return 0;
  return Math.round(c) / 100 || 0;
}

/**
 * Normalizes and clamps `allocation_splits` in integer centavos strictly in order
 * (wants, grocery, utilities, emergency, sinking, next_month) so allocated sum never exceeds totalAmountCents.
 */
export function normalizeAllocationSplits(splits, totalAmountCents) {
  const capCents = Math.max(0, Math.round(Number(totalAmountCents) || 0));
  const raw = splits && typeof splits === 'object' ? splits : {};
  let remaining = capCents;

  const take = (val) => {
    const requested = Math.max(0, toCents(val));
    const granted = Math.min(requested, remaining);
    remaining -= granted;
    return granted;
  };

  const wantsCents = take(raw.wants);
  const groceryCents = take(raw.grocery);
  const utilitiesCents = take(raw.utilities);
  const emergencyCents = take(raw.emergency);
  const sinkingCents = take(raw.sinking);
  const nextMonthCents = take(raw.next_month ?? raw.nextMonth);
  const rawFundId = raw.sinking_fund_id ?? raw.sinkingFundId ?? null;
  const sinkingFundId = rawFundId ? String(rawFundId) : null;

  const allocatedCents =
    wantsCents +
    groceryCents +
    utilitiesCents +
    emergencyCents +
    sinkingCents +
    nextMonthCents;
  const unallocatedCents = Math.max(0, capCents - allocatedCents);

  return {
    wantsCents,
    groceryCents,
    utilitiesCents,
    emergencyCents,
    sinkingCents,
    nextMonthCents,
    sinkingFundId,
    allocatedCents,
    unallocatedCents,
    wants: fromCents(wantsCents),
    grocery: fromCents(groceryCents),
    utilities: fromCents(utilitiesCents),
    emergency: fromCents(emergencyCents),
    sinking: fromCents(sinkingCents),
    next_month: fromCents(nextMonthCents),
    sinking_fund_id: sinkingFundId,
    allocated: fromCents(allocatedCents),
    unallocated: fromCents(unallocatedCents),
  };
}

/**
 * Builds the canonical JSON payload for `income.allocation_splits`, preserving all split buckets
 * (including `utilities`).
 */
export function buildAllocationSplitsPayload(rawSplits, amountRef) {
  const capCents =
    amountRef !== undefined && amountRef !== null
      ? toCents(amountRef)
      : Number.MAX_SAFE_INTEGER;
  const norm = normalizeAllocationSplits(rawSplits, capCents);
  return {
    wants: norm.wants,
    grocery: norm.grocery,
    utilities: norm.utilities,
    emergency: norm.emergency,
    sinking: norm.sinking,
    sinking_fund_id: norm.sinking_fund_id,
    next_month: norm.next_month,
  };
}

/**
 * Returns the single active expense variable bill matching `categoryId` if count === 1, else null.
 */
export function resolveUniqueVariableBillForCategory(categoryId, activeVariableBills) {
  if (!categoryId || !Array.isArray(activeVariableBills) || activeVariableBills.length === 0) {
    return null;
  }
  const matches = activeVariableBills.filter((rule) => {
    if (!rule || rule.is_active === false) return false;
    if (String(rule.type || 'expense').toLowerCase() !== 'expense') return false;
    if (!rule.is_variable_bill && !rule.isVariableBill) return false;
    const ruleCatId = rule.category_id ?? rule.categoryId ?? null;
    return ruleCatId != null && ruleCatId === categoryId;
  });
  return matches.length === 1 ? matches[0] : null;
}

export function isEmergencyFundExpense(exp) {
  return Boolean(exp?.use_emergency_fund ?? exp?.useEmergencyFund);
}

export function isSinkingFundExpense(exp) {
  return Boolean(
    exp && !isEmergencyFundExpense(exp) && (exp.sinking_fund_id ?? exp.sinkingFundId),
  );
}

export function isIncomeAllocationConstraintError(err) {
  if (!err) return false;
  const code = String(err.code || '').toUpperCase();
  const msg = String(err.message || err.details || err.hint || err || '').toLowerCase();
  return (
    code === '23514' ||
    msg.includes('23514') ||
    msg.includes('income_budget_allocation_check')
  );
}

export function matchesRecurringIncomeRow(incomeRow, rule) {
  if (!incomeRow || !rule) return false;
  const incRecId = incomeRow.recurring_id ?? incomeRow.recurringId;
  if (incRecId) return incRecId === rule.id;
  const ruleDesc = String(rule.description || '').trim().toLowerCase();
  const incDesc = String(incomeRow.description || '').trim().toLowerCase();
  if (!ruleDesc || !incDesc || ruleDesc !== incDesc) return false;
  return toCents(incomeRow.amount) === toCents(rule.amount);
}

export function matchesRecurringExpenseRow(expenseRow, rule) {
  if (!expenseRow || !rule) return false;
  const expVarId = expenseRow.variable_bill_id ?? expenseRow.variableBillId;
  const expRecId = expenseRow.recurring_id ?? expenseRow.recurringId;
  if (expVarId || expRecId) {
    return expVarId === rule.id || expRecId === rule.id;
  }
  const ruleDesc = String(rule.description || '').trim().toLowerCase();
  const expDesc = String(expenseRow.description || '').trim().toLowerCase();
  if (!ruleDesc || !expDesc || ruleDesc !== expDesc) return false;
  if (rule.is_variable_bill || rule.isVariableBill) {
    const ruleCatId = rule.category_id ?? rule.categoryId ?? null;
    const expCatId = expenseRow.category_id ?? expenseRow.categoryId ?? null;
    return ruleCatId == null || expCatId == null || expCatId === ruleCatId;
  }
  return toCents(expenseRow.amount) === toCents(rule.amount);
}

export const ESSENTIAL_CATEGORY_NAMES = new Set([
  'bills',
  'rent',
  'loan',
  'grocery',
  'healthcare',
  'transportation',
]);

export const WANTS_SWEEP_MODES = ['split_50_50', 'emergency_100', 'wants_100', 'manual'];

export function normalizeWantsSweepMode(value) {
  const raw = String(value ?? '').trim().toLowerCase();
  return WANTS_SWEEP_MODES.includes(raw) ? raw : 'split_50_50';
}

export const DEFAULT_BUDGET_SETTINGS = {
  emergency_mode: 'percent',
  emergency_value: 20,
  emergency_current_balance: 0,
  emergency_target: 0,
  default_spillover_wants_pct: 50,
  grocery_budget: 8000,
  utilities_budget: 0,
  auto_sort_categories: true,
  wants_sweep_mode: 'split_50_50',
  updated_at: null,
};

export function isGroceryCategory(categoryName) {
  if (!categoryName) return false;
  const normalized = String(categoryName).trim().toLowerCase();
  return normalized === 'grocery' || normalized === 'groceries';
}

const UTILITIES_CATEGORY_NAMES = new Set(['bills', 'bill', 'utilities', 'utility']);

export function isUtilitiesCategory(categoryName) {
  if (!categoryName) return false;
  const normalized = String(categoryName).trim().toLowerCase();
  return UTILITIES_CATEGORY_NAMES.has(normalized);
}

export function isLinkedRecurringExpense(exp) {
  if (!exp) return false;
  return Boolean(
    exp.is_recurring ||
      exp.isRecurring ||
      exp.recurring_id ||
      exp.recurringId ||
      exp.variable_bill_id ||
      exp.variableBillId,
  );
}

export function isEssentialExpense(exp, categoryName) {
  if (!isLinkedRecurringExpense(exp)) return false;
  if (isEmergencyFundExpense(exp)) return false;
  if (isSinkingFundExpense(exp)) return false;
  const resolvedCategory = categoryName ?? exp?.categories?.name ?? exp?.categoryName ?? null;
  return resolveExpenseClass(exp?.expense_class ?? exp?.expenseClass, resolvedCategory) === 'essential';
}

export function isGroceryBudgetExpense(exp, categoryName) {
  if (!exp) return false;
  if (isEmergencyFundExpense(exp)) return false;
  if (isSinkingFundExpense(exp)) return false;
  if (isLinkedRecurringExpense(exp)) return false;
  const resolvedCategory = categoryName ?? exp?.categories?.name ?? exp?.categoryName ?? null;
  return isGroceryCategory(resolvedCategory);
}

export function isUtilitiesBudgetExpense(exp, categoryName) {
  if (!exp) return false;
  if (isEmergencyFundExpense(exp)) return false;
  if (isSinkingFundExpense(exp)) return false;
  if (isLinkedRecurringExpense(exp)) return false;
  const resolvedCategory = categoryName ?? exp?.categories?.name ?? exp?.categoryName ?? null;
  return isUtilitiesCategory(resolvedCategory);
}

export function isSchemaMissingError(err) {
  if (!err) return false;
  const status = Number(err.status ?? err.statusCode ?? 0);
  const code = String(err.code || '').toUpperCase();
  const msg = String(err.message || err.details || err.hint || err || '').toLowerCase();

  if (status === 404) return true;
  if (code === 'PGRST205' || code === 'PGRST204' || code === '42P01' || code === '42703') {
    return true;
  }
  return (
    msg.includes('pgrst205') ||
    msg.includes('pgrst204') ||
    msg.includes('42p01') ||
    msg.includes('42703') ||
    msg.includes('schema cache') ||
    msg.includes('does not exist') ||
    msg.includes('could not find the table') ||
    msg.includes('could not find the ') ||
    (msg.includes('frequency_type') && msg.includes('check constraint'))
  );
}

export function defaultExpenseClassForCategory(categoryName) {
  if (!categoryName) return 'non_essential';
  const normalized = String(categoryName).trim().toLowerCase();
  return ESSENTIAL_CATEGORY_NAMES.has(normalized) ? 'essential' : 'non_essential';
}

export function resolveExpenseClass(expenseClass, categoryName) {
  const normalized = String(expenseClass || '').trim().toLowerCase();
  if (normalized === 'essential' || normalized === 'non_essential') {
    return normalized;
  }
  return defaultExpenseClassForCategory(categoryName);
}

export function resolveRecurringExpenseClass(rule) {
  const normalized = String(rule?.expense_class ?? rule?.expenseClass ?? '').trim().toLowerCase();
  if (normalized === 'essential' || normalized === 'non_essential') {
    return normalized;
  }
  const catName = rule?.categories?.name ?? rule?.categoryName ?? null;
  if (catName) {
    return defaultExpenseClassForCategory(catName);
  }
  return 'essential';
}

export function daysInMonth(year, month) {
  const safeMonth = Math.min(12, Math.max(1, Number(month) || 1));
  return new Date(Date.UTC(Number(year), safeMonth, 0)).getUTCDate();
}

export function formatYmd(year, month, day) {
  const y = String(Number(year)).padStart(4, '0');
  const m = String(Number(month)).padStart(2, '0');
  const d = String(Number(day)).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

export function parseYmd(dateStr) {
  if (!dateStr) return null;
  const match = String(dateStr).trim().match(/^(\d{4})-(\d{2})-(\d{2})/);
  if (!match) return null;
  const year = Number(match[1]);
  const month = Number(match[2]);
  const day = Number(match[3]);
  if (month < 1 || month > 12) return null;
  const maxDay = daysInMonth(year, month);
  if (day < 1 || day > maxDay) return null;
  return { year, month, day };
}

export function addDaysYmd(ymd, deltaDays) {
  const p = parseYmd(ymd);
  if (!p) return ymd;
  const dt = new Date(Date.UTC(p.year, p.month - 1, p.day + Number(deltaDays)));
  return formatYmd(dt.getUTCFullYear(), dt.getUTCMonth() + 1, dt.getUTCDate());
}

export function todayLocalYmd(now = new Date()) {
  return formatYmd(now.getFullYear(), now.getMonth() + 1, now.getDate());
}

export function monthsInclusive(fromYear, fromMonth, toYear, toMonth) {
  const diff = (Number(toYear) - Number(fromYear)) * 12 + (Number(toMonth) - Number(fromMonth));
  return Math.max(1, diff + 1);
}

/**
 * Returns true when a recurring rule has started by (year, month 1..12).
 * Rules with null/blank/unparseable start_date are treated as already started.
 */
export function isRecurringStartedForMonth(rule, year, month) {
  const start = parseYmd(rule?.start_date);
  if (!start) return true;
  const safeMonth = Math.min(12, Math.max(1, Number(month)));
  return Number(year) * 12 + safeMonth >= start.year * 12 + start.month;
}

/**
 * Returns true when a recurring rule's end_date falls in a month strictly before (year, month 1..12).
 * Rules with null/blank/unparseable end_date never expire.
 */
export function isRecurringEndedForMonth(rule, year, month) {
  const end = parseYmd(rule?.end_date);
  if (!end) return false;
  const safeMonth = Math.min(12, Math.max(1, Number(month)));
  return Number(year) * 12 + safeMonth > end.year * 12 + end.month;
}

function isVariableBillDueInMonth(rule, year, month, hasLinkedExpenses = false) {
  if (hasLinkedExpenses) return true;
  const freq = String(rule?.frequency_type || 'monthly').toLowerCase();
  const isFlexibleDue =
    freq === 'flexible_monthly' &&
    isRecurringStartedForMonth(rule, year, month) &&
    !isRecurringEndedForMonth(rule, year, month);
  const isScheduledDue =
    freq !== 'flexible_monthly' && getRecurringOccurrencesInMonth(rule, year, month).length > 0;
  return isFlexibleDue || isScheduledDue;
}

function filterOccurrencesByEndDate(occurrences, rule) {
  const end = parseYmd(rule?.end_date);
  if (!end || !occurrences.length) return occurrences;
  const endStr = formatYmd(end.year, end.month, end.day);
  return occurrences.filter((occ) => occ <= endStr);
}

/**
 * Returns all occurrence dates ('YYYY-MM-DD') for a single active recurring rule in (year, month 1..12).
 * flexible_monthly returns [] (no fixed calendar day).
 */
export function getRecurringOccurrencesInMonth(rule, year, month) {
  if (!rule || rule.is_active === false) return [];
  const safeMonth = Math.min(12, Math.max(1, Number(month)));
  if (isRecurringEndedForMonth(rule, year, safeMonth)) return [];
  const maxDay = daysInMonth(year, safeMonth);
  const freq = String(rule.frequency_type || 'monthly').toLowerCase();
  const endOfMonth = Boolean(rule.end_of_month);

  if (freq === 'flexible_monthly') {
    return [];
  }

  if (freq === 'interval') {
    const start = parseYmd(rule.start_date);
    const intervalDays = Number(rule.interval_days || 0);
    if (!start || intervalDays <= 0) return [];
    const monthStart = formatYmd(year, safeMonth, 1);
    const monthEnd = formatYmd(year, safeMonth, maxDay);
    let cursor = formatYmd(start.year, start.month, start.day);
    const occurrences = [];
    let safety = 0;

    while (cursor < monthStart && safety < 20000) {
      cursor = addDaysYmd(cursor, intervalDays);
      safety++;
    }
    while (cursor >= monthStart && cursor <= monthEnd && safety < 20000) {
      occurrences.push(cursor);
      cursor = addDaysYmd(cursor, intervalDays);
      safety++;
    }
    return filterOccurrencesByEndDate(occurrences, rule);
  }

  if (freq === 'semi_annual' || freq === 'annual') {
    const stepMonths = freq === 'semi_annual' ? 6 : 12;
    const anchor = parseYmd(rule.start_date);
    if (!anchor) return [];
    const monthsDiff = (Number(year) - anchor.year) * 12 + (safeMonth - anchor.month);
    if (monthsDiff < 0 || monthsDiff % stepMonths !== 0) return [];
    const desiredDay = Math.max(1, Number(rule.day_of_month || anchor.day));
    const clampedDay = endOfMonth ? maxDay : Math.min(desiredDay, maxDay);
    return filterOccurrencesByEndDate([formatYmd(year, safeMonth, clampedDay)], rule);
  }

  // Default: monthly
  const desiredDay = Math.max(1, Number(rule.day_of_month || 1));
  const clampedDay = endOfMonth ? maxDay : Math.min(desiredDay, maxDay);
  const occ = formatYmd(year, safeMonth, clampedDay);
  const start = parseYmd(rule.start_date);
  if (start) {
    const startStr = formatYmd(start.year, start.month, start.day);
    if (occ < startStr) return [];
  }
  return filterOccurrencesByEndDate([occ], rule);
}

/**
 * Filters out occurrences that already have a corresponding posted row in (year, month).
 * Exact-date matches consume first; remaining posted rows consume earliest remaining occurrences.
 */
function suppressPostedOccurrences(occurrences, postedDates) {
  if (!occurrences.length || !postedDates.length) return occurrences;
  const remainingPosted = [...postedDates];
  const unmatchedOccurrences = [];

  for (const occ of occurrences) {
    const exactIdx = remainingPosted.indexOf(occ);
    if (exactIdx !== -1) {
      remainingPosted.splice(exactIdx, 1);
    } else {
      unmatchedOccurrences.push(occ);
    }
  }

  if (remainingPosted.length >= unmatchedOccurrences.length) {
    return [];
  }
  return unmatchedOccurrences.slice(remainingPosted.length);
}

/**
 * Resolves remaining unposted occurrences for a scheduled recurring rule in (monthStart..monthEnd),
 * suppressing ONLY occurrences backed by an actual transaction row:
 * 1) occurrences explicitly matched by `recurring_occurrence_date` (even if paid in a different month), and
 * 2) legacy posted rows without `recurring_occurrence_date` within (monthStart..monthEnd).
 */
function getRemainingRecurringOccurrences(
  _rule,
  occurrences,
  allRows,
  monthStart,
  monthEnd,
  dateField,
  matchFn,
) {
  if (!occurrences.length) return [];
  const matchedOccDates = new Set();
  const legacyPostedDates = [];

  for (const row of allRows || []) {
    if (!row || !matchFn(row)) continue;
    const rawOcc = row.recurring_occurrence_date ?? row.recurringOccurrenceDate ?? null;
    const occStr = rawOcc ? String(rawOcc).slice(0, 10) : null;
    if (occStr) {
      matchedOccDates.add(occStr);
    } else {
      const d = String(row[dateField] || '').slice(0, 10);
      if (d >= monthStart && d <= monthEnd) {
        legacyPostedDates.push(d);
      }
    }
  }

  const afterExplicit = occurrences.filter((occ) => !matchedOccDates.has(occ));
  return suppressPostedOccurrences(afterExplicit, legacyPostedDates);
}

function matchesFlexibleRowInMonth(row, dateField, monthStart, monthEnd) {
  const occ = row?.recurring_occurrence_date ?? row?.recurringOccurrenceDate ?? null;
  if (occ) {
    const occStr = String(occ).slice(0, 10);
    return occStr >= monthStart && occStr <= monthEnd;
  }
  const d = String(row?.[dateField] || '').slice(0, 10);
  return d >= monthStart && d <= monthEnd;
}

/**
 * Projects active recurring rules onto a target calendar month (1-based month 1..12).
 * - Suppresses projected occurrences when matched by an actual transaction row
 *   (`recurring_occurrence_date === occ`, or legacy posted row in that `(year, month)`).
 * - Returns flexible_monthly rules separately in flexibleItems for the "Anytime This Month" strip.
 */
export function projectRecurringForMonth(
  recurring,
  year,
  month,
  postedExpenses = [],
  postedIncome = [],
) {
  const safeMonth = Math.min(12, Math.max(1, Number(month)));
  const maxDay = daysInMonth(year, safeMonth);
  const monthStart = formatYmd(year, safeMonth, 1);
  const monthEnd = formatYmd(year, safeMonth, maxDay);

  const allExp = postedExpenses || [];
  const allInc = postedIncome || [];

  const projectedExpenses = [];
  const projectedIncome = [];
  const flexibleItems = [];

  for (const rule of recurring || []) {
    if (rule.is_active === false) continue;
    const freq = String(rule.frequency_type || 'monthly').toLowerCase();
    const isIncome = String(rule.type || 'expense').toLowerCase() === 'income';

    if (freq === 'flexible_monthly') {
      if (
        !isRecurringStartedForMonth(rule, year, safeMonth) ||
        isRecurringEndedForMonth(rule, year, safeMonth)
      ) {
        continue;
      }
      if (isIncome) {
        const matched = allInc.filter(
          (i) =>
            matchesRecurringIncomeRow(i, rule) &&
            matchesFlexibleRowInMonth(i, 'income_date', monthStart, monthEnd),
        );
        flexibleItems.push({
          rule,
          postedThisMonth: matched.reduce((s, r) => s + (Number(r.amount) || 0), 0),
          isSettledThisMonth: matched.length > 0,
          isFlexible: true,
        });
      } else {
        const matched = allExp.filter(
          (e) =>
            !isEmergencyFundExpense(e) &&
            !isSinkingFundExpense(e) &&
            (e.recurring_id === rule.id || e.variable_bill_id === rule.id) &&
            matchesFlexibleRowInMonth(e, 'expense_date', monthStart, monthEnd),
        );
        flexibleItems.push({
          rule,
          postedThisMonth: matched.reduce((s, r) => s + (Number(r.amount) || 0), 0),
          isSettledThisMonth: matched.length > 0,
          isFlexible: true,
        });
      }
      continue;
    }

    const occurrences = getRecurringOccurrencesInMonth(rule, year, safeMonth);
    if (!occurrences.length) continue;

    const remainingOccurrences = isIncome
      ? getRemainingRecurringOccurrences(
          rule,
          occurrences,
          allInc,
          monthStart,
          monthEnd,
          'income_date',
          (i) => matchesRecurringIncomeRow(i, rule),
        )
      : getRemainingRecurringOccurrences(
          rule,
          occurrences,
          allExp,
          monthStart,
          monthEnd,
          'expense_date',
          (e) =>
            !isEmergencyFundExpense(e) &&
            !isSinkingFundExpense(e) &&
            (e.recurring_id === rule.id || e.variable_bill_id === rule.id),
        );

    remainingOccurrences.forEach((dateStr, idx) => {
      if (isIncome) {
        projectedIncome.push({
          id: `proj-${rule.id}-${idx}`,
          user_id: rule.user_id,
          wallet_id: rule.wallet_id,
          amount: Number(rule.amount) || 0,
          description: rule.description,
          income_date: dateStr,
          recurring_id: rule.id,
          wallets: rule.wallets || null,
          isProjected: true,
        });
      } else {
        projectedExpenses.push({
          id: `proj-${rule.id}-${idx}`,
          user_id: rule.user_id,
          wallet_id: rule.wallet_id,
          category_id: rule.category_id || null,
          payment_method_id: rule.payment_method_id || null,
          amount: Number(rule.amount) || 0,
          description: rule.description,
          expense_date: dateStr,
          is_recurring: true,
          recurring_id: rule.id,
          expense_class: resolveRecurringExpenseClass(rule),
          variable_bill_id: rule.is_variable_bill ? rule.id : null,
          wallets: rule.wallets || null,
          categories: rule.categories || null,
          payment_methods: rule.payment_methods || null,
          isProjected: true,
        });
      }
    });
  }

  return { projectedExpenses, projectedIncome, flexibleItems };
}

/**
 * Computes the next due date ('YYYY-MM-DD') for a recurring rule on or after todayYmd,
 * skipping any occurrence <= last_posted_date, or null when the rule has ended (candidate > end_date).
 */
export function computeNextRecurringDate(rule, todayYmd = todayLocalYmd()) {
  if (!rule) return null;
  const today = parseYmd(todayYmd) || parseYmd(todayLocalYmd());
  const todayStr = formatYmd(today.year, today.month, today.day);
  const lastPostedStr = rule.last_posted_date ? String(rule.last_posted_date).slice(0, 10) : null;
  const freq = String(rule.frequency_type || 'monthly').toLowerCase();
  const endOfMonth = Boolean(rule.end_of_month);
  const end = parseYmd(rule?.end_date);
  const endStr = end ? formatYmd(end.year, end.month, end.day) : null;
  const finishCandidate = (cand) => {
    if (!cand) return null;
    if (endStr && cand > endStr) return null;
    return cand;
  };

  if (freq === 'flexible_monthly') {
    const start = parseYmd(rule.start_date);
    const startYm = start ? start.year * 12 + start.month : null;
    const todayYm = today.year * 12 + today.month;
    const lp = parseYmd(lastPostedStr);
    const lpYm = lp ? lp.year * 12 + lp.month : null;
    if (lpYm !== null && lpYm >= todayYm) {
      const nextMonth = lp.month === 12 ? 1 : lp.month + 1;
      const nextYear = lp.month === 12 ? lp.year + 1 : lp.year;
      if (startYm !== null && startYm > nextYear * 12 + nextMonth) {
        return finishCandidate(formatYmd(start.year, start.month, 1));
      }
      return finishCandidate(formatYmd(nextYear, nextMonth, 1));
    }
    if (startYm !== null && startYm > todayYm) {
      return finishCandidate(formatYmd(start.year, start.month, 1));
    }
    return finishCandidate(todayStr);
  }

  if (freq === 'interval' && rule.start_date && Number(rule.interval_days) > 0) {
    const start = parseYmd(rule.start_date);
    if (start) {
      let cursor = formatYmd(start.year, start.month, start.day);
      const step = Math.max(1, Number(rule.interval_days));
      let safety = 0;
      while ((cursor < todayStr || (lastPostedStr && cursor <= lastPostedStr)) && safety < 20000) {
        cursor = addDaysYmd(cursor, step);
        safety++;
      }
      return finishCandidate(cursor);
    }
  }

  if ((freq === 'semi_annual' || freq === 'annual') && rule.start_date) {
    const anchor = parseYmd(rule.start_date);
    if (anchor) {
      const stepMonths = freq === 'semi_annual' ? 6 : 12;
      const desiredDay = Math.max(1, Number(rule.day_of_month || anchor.day));
      let totalMonths = anchor.year * 12 + (anchor.month - 1);
      let safety = 0;
      while (safety < 500) {
        const y = Math.floor(totalMonths / 12);
        const m = (totalMonths % 12) + 1;
        const maxD = daysInMonth(y, m);
        const d = endOfMonth ? maxD : Math.min(desiredDay, maxD);
        const cand = formatYmd(y, m, d);
        if (cand >= todayStr && (!lastPostedStr || cand > lastPostedStr)) {
          return finishCandidate(cand);
        }
        totalMonths += stepMonths;
        safety++;
      }
      return null;
    }
  }

  // Monthly
  const dom = Math.max(1, Number(rule.day_of_month || 1));
  const start = parseYmd(rule.start_date);
  const startStr = start ? formatYmd(start.year, start.month, start.day) : null;
  const useStartFloor = Boolean(start && startStr > todayStr);
  const floor = useStartFloor ? start : today;
  const floorStr = useStartFloor ? startStr : todayStr;

  let y = floor.year;
  let m = floor.month;
  let safety = 0;
  while (safety < 500) {
    const maxD = daysInMonth(y, m);
    const candidate = formatYmd(y, m, endOfMonth ? maxD : Math.min(dom, maxD));
    if (candidate >= floorStr && (!lastPostedStr || candidate > lastPostedStr)) {
      return finishCandidate(candidate);
    }
    m += 1;
    if (m > 12) {
      m = 1;
      y += 1;
    }
    safety++;
  }
  return null;
}

/**
 * Computes the scheduled occurrence strictly AFTER `occurrenceYmd`
 * (for previewing "Next deadline stays: ..." when marking a recurring item paid early).
 */
export function computeNextScheduledAfter(rule, occurrenceYmd) {
  if (!rule) return null;
  const parsed = parseYmd(occurrenceYmd);
  if (!parsed) return null;
  const occStr = formatYmd(parsed.year, parsed.month, parsed.day);
  return computeNextRecurringDate({ ...rule, last_posted_date: occStr }, occStr);
}

/**
 * Computes today's total spending across visible wallets (centavo-exact).
 */
export function computeTodaySpent(expenses, todayYmd = todayLocalYmd(), visibleWalletIds = null) {
  const target = String(todayYmd).slice(0, 10);
  const walletSet =
    visibleWalletIds && visibleWalletIds.size > 0
      ? visibleWalletIds
      : Array.isArray(visibleWalletIds) && visibleWalletIds.length > 0
        ? new Set(visibleWalletIds)
        : null;

  const totalCents = (expenses || []).reduce((sum, exp) => {
    if (walletSet && !walletSet.has(exp.wallet_id)) return sum;
    if (String(exp.expense_date || '').slice(0, 10) !== target) return sum;
    return sum + toCents(exp.amount);
  }, 0);
  return fromCents(totalCents);
}

/**
 * Computes the complete Money Left / Zero-Based Budget Plan for (year, month 1..12).
 * All monetary arithmetic uses integer centavos to guarantee 0.00 rounding drift.
 */
export function computeBudgetPlan({
  year,
  month,
  monthExpenses = [],
  monthIncome = [],
  allExpenses = null,
  allIncome = null,
  recurring = [],
  budgetSettings = DEFAULT_BUDGET_SETTINGS,
  sinkingFunds = [],
  variableBillMonths = [],
  bucketTransfers = [],
  todayYmd = todayLocalYmd(),
  visibleWalletIds = null,
  includePriorMonthSweep = true,
}) {
  const safeYear = Number(year);
  const safeMonth = Math.min(12, Math.max(1, Number(month)));
  const totalDays = daysInMonth(safeYear, safeMonth);
  const monthStart = formatYmd(safeYear, safeMonth, 1);
  const monthEnd = formatYmd(safeYear, safeMonth, totalDays);

  const today = parseYmd(todayYmd) || parseYmd(todayLocalYmd());
  const todayStr = formatYmd(today.year, today.month, today.day);
  const isCurrentMonth = today.year === safeYear && today.month === safeMonth;
  const dowUtc = new Date(Date.UTC(today.year, today.month - 1, today.day)).getUTCDay();
  const isoDow = dowUtc === 0 ? 7 : dowUtc;
  const weekStartDay = isCurrentMonth ? Math.max(1, today.day - (isoDow - 1)) : 0;
  const weekEndDay = isCurrentMonth ? Math.min(totalDays, today.day + (7 - isoDow)) : 0;
  const weekStartYmd = isCurrentMonth ? formatYmd(safeYear, safeMonth, weekStartDay) : '';
  const weekEndYmd = isCurrentMonth ? formatYmd(safeYear, safeMonth, weekEndDay) : '';
  const weekDaysInMonth = isCurrentMonth ? weekEndDay - weekStartDay + 1 : 0;
  const daysFromWeekStartToMonthEnd = isCurrentMonth ? totalDays - weekStartDay + 1 : 0;
  const remainingDaysAfterToday = isCurrentMonth ? Math.max(0, totalDays - today.day) : 0;

  const prevYear = safeMonth === 1 ? safeYear - 1 : safeYear;
  const prevMonth = safeMonth === 1 ? 12 : safeMonth - 1;
  const prevMonthStart = formatYmd(prevYear, prevMonth, 1);
  const prevMonthEnd = formatYmd(prevYear, prevMonth, daysInMonth(prevYear, prevMonth));
  const prevMonthLabel = SHORT_MONTH_NAMES[prevMonth - 1];
  const isPrevMonthInLedger =
    prevYear > LEDGER_START_YEAR ||
    (prevYear === LEDGER_START_YEAR && prevMonth >= LEDGER_START_MONTH + 1);

  const walletSet =
    visibleWalletIds instanceof Set && visibleWalletIds.size > 0
      ? visibleWalletIds
      : Array.isArray(visibleWalletIds) && visibleWalletIds.length > 0
        ? new Set(visibleWalletIds)
        : null;

  const inScopeWallet = (wId) => !walletSet || walletSet.has(wId);

  const scopedExpenses = (monthExpenses || []).filter((e) => {
    if (!inScopeWallet(e.wallet_id)) return false;
    const d = String(e.expense_date || '').slice(0, 10);
    return d >= monthStart && d <= monthEnd;
  });

  const scopedAllExpenses = (allExpenses != null ? allExpenses : scopedExpenses).filter((e) =>
    inScopeWallet(e.wallet_id),
  );

  const scopedIncome = (monthIncome || []).filter((i) => {
    if (!inScopeWallet(i.wallet_id)) return false;
    const d = String(i.income_date || '').slice(0, 10);
    return d >= monthStart && d <= monthEnd;
  });

  const scopedAllIncome = (allIncome != null ? allIncome : scopedIncome).filter((i) =>
    inScopeWallet(i.wallet_id),
  );

  const activeRecurring = (recurring || []).filter(
    (r) => r.is_active !== false && inScopeWallet(r.wallet_id),
  );
  const activeVariableBills = activeRecurring.filter(
    (r) => String(r.type || 'expense').toLowerCase() === 'expense' && Boolean(r.is_variable_bill),
  );

  const matchesVariableBillForPlan = (exp, rule) => {
    if (!exp || !rule || isEmergencyFundExpense(exp) || isSinkingFundExpense(exp)) return false;
    const expVarId = exp.variable_bill_id ?? exp.variableBillId ?? null;
    const expRecId = exp.recurring_id ?? exp.recurringId ?? null;
    if (expVarId || expRecId) {
      return expVarId === rule.id || expRecId === rule.id;
    }
    const expCatId = exp.category_id ?? exp.categoryId ?? null;
    if (!expCatId) return false;
    return resolveUniqueVariableBillForCategory(expCatId, activeVariableBills)?.id === rule.id;
  };

  // Emergency Fund tagged expenses (excluded from Wants/Grocery/Essentials, deduct from EF balance)
  let allTimeEmergencyFundSpentCents = 0;
  for (const exp of scopedAllExpenses) {
    if (isEmergencyFundExpense(exp)) {
      allTimeEmergencyFundSpentCents += toCents(exp.amount);
    }
  }

  let monthEmergencyFundSpentCents = 0;
  const emergencyFundSpentItems = [];
  for (const exp of scopedExpenses) {
    if (!isEmergencyFundExpense(exp)) continue;
    const amountCents = toCents(exp.amount);
    const catName = exp.categories?.name ?? exp.categoryName ?? null;
    monthEmergencyFundSpentCents += amountCents;
    emergencyFundSpentItems.push({
      id: exp.id ?? null,
      label: exp.description || catName || 'Emergency Expense',
      categoryName: catName || 'Uncategorized',
      amount: fromCents(amountCents),
      date: String(exp.expense_date || '').slice(0, 10),
    });
  }

  // Sinking Fund tagged expenses (excluded from Wants/Grocery/Utilities/Essentials, deduct from fund effectiveSaved)
  const existingSinkingFundIds = new Set(
    (sinkingFunds || []).map((f) => f?.id).filter(Boolean),
  );
  const sinkingFundMap = new Map(
    (sinkingFunds || []).filter((f) => f?.id).map((f) => [f.id, f]),
  );
  const allTimeSinkingSpentByFundCents = new Map();
  for (const exp of scopedAllExpenses) {
    if (!isSinkingFundExpense(exp)) continue;
    const fundId = exp.sinking_fund_id ?? exp.sinkingFundId ?? null;
    if (fundId && existingSinkingFundIds.has(fundId)) {
      allTimeSinkingSpentByFundCents.set(
        fundId,
        (allTimeSinkingSpentByFundCents.get(fundId) || 0) + toCents(exp.amount),
      );
    }
  }

  let monthSinkingFundSpentCents = 0;
  const sinkingFundSpentItems = [];
  for (const exp of scopedExpenses) {
    if (!isSinkingFundExpense(exp)) continue;
    const fundId = exp.sinking_fund_id ?? exp.sinkingFundId ?? null;
    const fund = fundId ? sinkingFundMap.get(fundId) : null;
    const amountCents = toCents(exp.amount);
    const catName = exp.categories?.name ?? exp.categoryName ?? null;
    monthSinkingFundSpentCents += amountCents;
    sinkingFundSpentItems.push({
      id: exp.id ?? null,
      label: exp.description || catName || 'Sinking Fund Expense',
      fundId,
      fundName: fund?.name || 'Sinking Fund',
      categoryName: catName || 'Uncategorized',
      amount: fromCents(amountCents),
      date: String(exp.expense_date || '').slice(0, 10),
    });
  }

  // 0. Inter-bucket transfers (user-scoped, filtered to >= LEDGER_START_YMD)
  let allTimeEfNetTransferCents = 0;
  const allTimeSinkingTransferNetByFundCents = new Map();
  let monthEfLockedFromPlanCents = 0;
  let monthGroceryTransferNetCents = 0;
  let monthUtilitiesTransferNetCents = 0;
  let monthWantsTransferNetCents = 0;
  let prevMonthGroceryTransferNetCents = 0;
  let prevMonthUtilitiesTransferNetCents = 0;
  const monthBucketTransferEntries = [];

  (bucketTransfers || []).forEach((t, idx) => {
    if (!t) return;
    const rawDate = t.transfer_date ?? t.transferDate ?? '';
    if (!isOnOrAfterLedgerStart(rawDate)) return;
    const amountCents = Math.max(0, toCents(t.amount));
    if (amountCents <= 0) return;

    const date = String(rawDate).slice(0, 10);
    const fromBucket = String(t.from_bucket ?? t.fromBucket ?? '').trim().toLowerCase();
    const toBucket = String(t.to_bucket ?? t.toBucket ?? '').trim().toLowerCase();
    const fromSinkingFundId = t.from_sinking_fund_id ?? t.fromSinkingFundId ?? null;
    const toSinkingFundId = t.to_sinking_fund_id ?? t.toSinkingFundId ?? null;
    const isOrphanSinkingTransfer =
      (fromBucket === 'sinking' &&
        (!fromSinkingFundId || !existingSinkingFundIds.has(fromSinkingFundId))) ||
      (toBucket === 'sinking' &&
        (!toSinkingFundId || !existingSinkingFundIds.has(toSinkingFundId)));
    if (isOrphanSinkingTransfer) return;

    // All-time cumulative transfers (EF & Sinking Funds)
    if (toBucket === 'emergency') {
      allTimeEfNetTransferCents += amountCents;
    }
    if (fromBucket === 'emergency') {
      allTimeEfNetTransferCents -= amountCents;
    }
    if (toBucket === 'sinking' && toSinkingFundId) {
      allTimeSinkingTransferNetByFundCents.set(
        toSinkingFundId,
        (allTimeSinkingTransferNetByFundCents.get(toSinkingFundId) || 0) + amountCents,
      );
    }
    if (fromBucket === 'sinking' && fromSinkingFundId) {
      allTimeSinkingTransferNetByFundCents.set(
        fromSinkingFundId,
        (allTimeSinkingTransferNetByFundCents.get(fromSinkingFundId) || 0) - amountCents,
      );
    }

    // Viewed-month transfers
    if (date >= monthStart && date <= monthEnd) {
      if (fromBucket === 'monthly_ef_plan' && toBucket === 'emergency') {
        monthEfLockedFromPlanCents += amountCents;
      }
      if (toBucket === 'grocery') monthGroceryTransferNetCents += amountCents;
      if (fromBucket === 'grocery') monthGroceryTransferNetCents -= amountCents;
      if (toBucket === 'utilities') monthUtilitiesTransferNetCents += amountCents;
      if (fromBucket === 'utilities') monthUtilitiesTransferNetCents -= amountCents;
      if (toBucket === 'wants') monthWantsTransferNetCents += amountCents;
      if (fromBucket === 'wants') monthWantsTransferNetCents -= amountCents;

      monthBucketTransferEntries.push({
        ...t,
        transfer_date: date,
        from_bucket: fromBucket,
        to_bucket: toBucket,
        from_sinking_fund_id: fromSinkingFundId,
        to_sinking_fund_id: toSinkingFundId,
        amount: fromCents(amountCents),
        _date: date,
        _createdAt: String(t.created_at ?? t.createdAt ?? ''),
        _idx: idx,
      });
    }

    // Prior-month transfers (for month-end auto-sweep accuracy)
    if (date >= prevMonthStart && date <= prevMonthEnd) {
      if (toBucket === 'grocery') prevMonthGroceryTransferNetCents += amountCents;
      if (fromBucket === 'grocery') prevMonthGroceryTransferNetCents -= amountCents;
      if (toBucket === 'utilities') prevMonthUtilitiesTransferNetCents += amountCents;
      if (fromBucket === 'utilities') prevMonthUtilitiesTransferNetCents -= amountCents;
    }
  });

  const monthBucketTransfers = monthBucketTransferEntries
    .sort((a, b) => {
      if (b._date !== a._date) return b._date.localeCompare(a._date);
      if (b._createdAt !== a._createdAt) return b._createdAt.localeCompare(a._createdAt);
      return b._idx - a._idx;
    })
    .map(({ _date, _createdAt, _idx, ...row }) => row);

  const monthEfTransferItems = monthBucketTransfers.filter(
    (t) => t.from_bucket === 'emergency' || t.to_bucket === 'emergency',
  );

  // 1. Partition month income by allocation
  // ('exclude' | 'budget' | 'wants' | 'emergency' | 'sinking' | 'split' | 'grocery' | 'utilities' | 'next_month')
  let postedIncomeCents = 0;
  let otherCashTotalCents = 0;
  let extraWantsIncomeCents = 0;
  let extraGroceryIncomeCents = 0;
  let extraUtilitiesIncomeCents = 0;
  let monthDirectEmergencyIncomeCents = 0;
  let monthDirectSinkingIncomeCents = 0;
  let savedForNextMonthCents = 0;
  const incomeBreakdown = [];
  const otherCashItems = [];
  const directWantsItems = [];
  const directGroceryItems = [];
  const directUtilitiesItems = [];
  const extraAllocationItems = [];

  for (const inc of scopedIncome) {
    const id = inc.id ?? null;
    const amountCents = toCents(inc.amount);
    const amount = fromCents(amountCents);
    const alloc = resolveIncomeAllocation(inc);
    const label = inc.description || 'Income';
    const date = String(inc.income_date || '').slice(0, 10);

    if (alloc === 'budget') {
      postedIncomeCents += amountCents;
      const isRecurring = Boolean(inc.recurring_id ?? inc.recurringId);
      incomeBreakdown.push({
        label,
        amount,
        kind: 'posted',
        date,
        isRecurring,
        _amountCents: amountCents,
      });
    } else if (alloc === 'wants') {
      extraWantsIncomeCents += amountCents;
      directWantsItems.push({ id, label, amount, kind: 'direct', date });
      extraAllocationItems.push({ id, label, amount, target: 'wants', date });
    } else if (alloc === 'grocery') {
      extraGroceryIncomeCents += amountCents;
      directGroceryItems.push({ id, label, amount, kind: 'direct', date });
      extraAllocationItems.push({ id, label, amount, target: 'grocery', date });
    } else if (alloc === 'utilities') {
      extraUtilitiesIncomeCents += amountCents;
      directUtilitiesItems.push({ id, label, amount, kind: 'direct', date });
      extraAllocationItems.push({ id, label, amount, target: 'utilities', date });
    } else if (alloc === 'emergency') {
      monthDirectEmergencyIncomeCents += amountCents;
      extraAllocationItems.push({ id, label, amount, target: 'emergency', date });
    } else if (alloc === 'sinking') {
      const fundId = inc.sinking_fund_id ?? inc.sinkingFundId ?? null;
      if (fundId && existingSinkingFundIds.has(fundId)) {
        monthDirectSinkingIncomeCents += amountCents;
        extraAllocationItems.push({ id, label, amount, target: 'sinking', date });
      } else {
        otherCashTotalCents += amountCents;
        otherCashItems.push({ id, label, amount, date });
      }
    } else if (alloc === 'next_month') {
      savedForNextMonthCents += amountCents;
      extraAllocationItems.push({ id, label, amount, target: 'next_month', date });
    } else if (alloc === 'split') {
      const split = normalizeAllocationSplits(
        inc.allocation_splits ?? inc.allocationSplits,
        amountCents,
      );
      if (split.wantsCents > 0) {
        const amt = fromCents(split.wantsCents);
        extraWantsIncomeCents += split.wantsCents;
        directWantsItems.push({ id, label, amount: amt, kind: 'direct', date });
        extraAllocationItems.push({ id, label, amount: amt, target: 'wants', date });
      }
      if (split.groceryCents > 0) {
        const amt = fromCents(split.groceryCents);
        extraGroceryIncomeCents += split.groceryCents;
        directGroceryItems.push({ id, label, amount: amt, kind: 'direct', date });
        extraAllocationItems.push({ id, label, amount: amt, target: 'grocery', date });
      }
      if (split.utilitiesCents > 0) {
        const amt = fromCents(split.utilitiesCents);
        extraUtilitiesIncomeCents += split.utilitiesCents;
        directUtilitiesItems.push({ id, label, amount: amt, kind: 'direct', date });
        extraAllocationItems.push({ id, label, amount: amt, target: 'utilities', date });
      }
      if (split.emergencyCents > 0) {
        const amt = fromCents(split.emergencyCents);
        monthDirectEmergencyIncomeCents += split.emergencyCents;
        extraAllocationItems.push({ id, label, amount: amt, target: 'emergency', date });
      }
      if (split.sinkingCents > 0) {
        const amt = fromCents(split.sinkingCents);
        const splitFundId = split.sinkingFundId ?? inc.sinking_fund_id ?? inc.sinkingFundId ?? null;
        if (splitFundId && existingSinkingFundIds.has(splitFundId)) {
          monthDirectSinkingIncomeCents += split.sinkingCents;
          extraAllocationItems.push({ id, label, amount: amt, target: 'sinking', date });
        } else {
          otherCashTotalCents += split.sinkingCents;
          otherCashItems.push({ id, label, amount: amt, date });
        }
      }
      if (split.nextMonthCents > 0) {
        const amt = fromCents(split.nextMonthCents);
        savedForNextMonthCents += split.nextMonthCents;
        extraAllocationItems.push({ id, label, amount: amt, target: 'next_month', date });
      }
      if (split.unallocatedCents > 0) {
        otherCashTotalCents += split.unallocatedCents;
        otherCashItems.push({ id, label, amount: fromCents(split.unallocatedCents), date });
      }
    } else {
      otherCashTotalCents += amountCents;
      otherCashItems.push({ id, label, amount, date });
    }
  }

  const extraAllocationsTotalCents =
    extraWantsIncomeCents +
    extraGroceryIncomeCents +
    extraUtilitiesIncomeCents +
    monthDirectEmergencyIncomeCents +
    monthDirectSinkingIncomeCents +
    savedForNextMonthCents;

  let allTimeDirectEmergencyIncomeCents = 0;
  const allTimeDirectSinkingByFundCents = new Map();
  let priorMonthCarryoverCents = 0;
  let prevDirectGroceryIncomeCents = 0;
  let prevDirectUtilitiesIncomeCents = 0;

  for (const inc of scopedAllIncome) {
    const amountCents = toCents(inc.amount);
    const alloc = resolveIncomeAllocation(inc);
    const d = String(inc.income_date || '').slice(0, 10);
    const isPrevMonth = d >= prevMonthStart && d <= prevMonthEnd;

    if (alloc === 'emergency') {
      allTimeDirectEmergencyIncomeCents += amountCents;
    } else if (alloc === 'sinking') {
      const fundId = inc.sinking_fund_id ?? inc.sinkingFundId ?? null;
      if (fundId && existingSinkingFundIds.has(fundId)) {
        const prev = allTimeDirectSinkingByFundCents.get(fundId) || 0;
        allTimeDirectSinkingByFundCents.set(fundId, prev + amountCents);
      }
    } else if (alloc === 'next_month') {
      if (isPrevMonth) {
        priorMonthCarryoverCents += amountCents;
      }
    } else if (alloc === 'grocery') {
      if (isPrevMonth) {
        prevDirectGroceryIncomeCents += amountCents;
      }
    } else if (alloc === 'utilities') {
      if (isPrevMonth) {
        prevDirectUtilitiesIncomeCents += amountCents;
      }
    } else if (alloc === 'split') {
      const split = normalizeAllocationSplits(
        inc.allocation_splits ?? inc.allocationSplits,
        amountCents,
      );
      if (split.emergencyCents > 0) {
        allTimeDirectEmergencyIncomeCents += split.emergencyCents;
      }
      const splitFundId = split.sinkingFundId ?? inc.sinking_fund_id ?? inc.sinkingFundId ?? null;
      if (split.sinkingCents > 0 && splitFundId && existingSinkingFundIds.has(splitFundId)) {
        const prev = allTimeDirectSinkingByFundCents.get(splitFundId) || 0;
        allTimeDirectSinkingByFundCents.set(splitFundId, prev + split.sinkingCents);
      }
      if (isPrevMonth && split.nextMonthCents > 0) {
        priorMonthCarryoverCents += split.nextMonthCents;
      }
      if (isPrevMonth && split.groceryCents > 0) {
        prevDirectGroceryIncomeCents += split.groceryCents;
      }
      if (isPrevMonth && split.utilitiesCents > 0) {
        prevDirectUtilitiesIncomeCents += split.utilitiesCents;
      }
    }
  }

  if (priorMonthCarryoverCents > 0) {
    incomeBreakdown.push({
      label: `Carryover from ${prevMonthLabel}`,
      amount: fromCents(priorMonthCarryoverCents),
      kind: 'carryover',
      date: '',
      isRecurring: false,
      _amountCents: priorMonthCarryoverCents,
    });
  }

  let unpostedRecurringIncomeCents = 0;
  for (const rule of activeRecurring) {
    if (String(rule.type || 'expense').toLowerCase() !== 'income') continue;
    const freq = String(rule.frequency_type || 'monthly').toLowerCase();
    const amountCents = toCents(rule.amount);

    if (freq === 'flexible_monthly') {
      if (
        !isRecurringStartedForMonth(rule, safeYear, safeMonth) ||
        isRecurringEndedForMonth(rule, safeYear, safeMonth)
      ) {
        continue;
      }
      const posted = scopedAllIncome.some(
        (i) =>
          matchesRecurringIncomeRow(i, rule) &&
          matchesFlexibleRowInMonth(i, 'income_date', monthStart, monthEnd),
      );
      if (!posted) {
        unpostedRecurringIncomeCents += amountCents;
        incomeBreakdown.push({
          label: rule.description || 'Recurring Income',
          amount: fromCents(amountCents),
          kind: 'expected',
          date: '',
          isRecurring: true,
          _amountCents: amountCents,
        });
      }
    } else {
      const occurrences = getRecurringOccurrencesInMonth(rule, safeYear, safeMonth);
      if (!occurrences.length) continue;
      const remaining = getRemainingRecurringOccurrences(
        rule,
        occurrences,
        scopedAllIncome,
        monthStart,
        monthEnd,
        'income_date',
        (i) => matchesRecurringIncomeRow(i, rule),
      );
      const unpostedCount = remaining.length;
      if (unpostedCount > 0) {
        const expectedCents = amountCents * unpostedCount;
        unpostedRecurringIncomeCents += expectedCents;
        incomeBreakdown.push({
          label: rule.description || 'Recurring Income',
          amount: fromCents(expectedCents),
          kind: 'expected',
          date: '',
          isRecurring: true,
          _amountCents: expectedCents,
        });
      }
    }
  }
  const plannedIncomeCents =
    postedIncomeCents + unpostedRecurringIncomeCents + priorMonthCarryoverCents;

  // 2. Variable Bills (unified explicit + unique-category matching) & Budget Caps
  const settings = { ...DEFAULT_BUDGET_SETTINGS, ...(budgetSettings || {}) };
  const rawGrocerySetting =
    settings.grocery_budget !== undefined &&
    settings.grocery_budget !== null &&
    settings.grocery_budget !== ''
      ? Number(settings.grocery_budget)
      : DEFAULT_BUDGET_SETTINGS.grocery_budget;
  const safeGroceryBudget = Number.isFinite(rawGrocerySetting)
    ? Math.max(0, rawGrocerySetting)
    : DEFAULT_BUDGET_SETTINGS.grocery_budget;
  const groceryBudgetCents = toCents(safeGroceryBudget);

  const rawUtilitiesSetting =
    settings.utilities_budget !== undefined &&
    settings.utilities_budget !== null &&
    settings.utilities_budget !== ''
      ? Number(settings.utilities_budget)
      : DEFAULT_BUDGET_SETTINGS.utilities_budget;
  const safeUtilitiesBudget = Number.isFinite(rawUtilitiesSetting)
    ? Math.max(0, rawUtilitiesSetting)
    : DEFAULT_BUDGET_SETTINGS.utilities_budget;
  const utilitiesBudgetCents = toCents(safeUtilitiesBudget);

  const utilitiesBudgetActive =
    utilitiesBudgetCents > 0 ||
    extraUtilitiesIncomeCents > 0 ||
    monthUtilitiesTransferNetCents > 0;
  const variableBillMap = new Map();
  const prevVariableBillMap = new Map();
  for (const vbm of variableBillMonths || []) {
    if (Number(vbm.year) === safeYear && Number(vbm.month) === safeMonth) {
      variableBillMap.set(vbm.recurring_id, vbm);
    } else if (Number(vbm.year) === prevYear && Number(vbm.month) === prevMonth) {
      prevVariableBillMap.set(vbm.recurring_id, vbm);
    }
  }

  const variableBills = [];
  const variableBillExpenseIds = new Set();
  const variableBillExpenseRefs = new Set();

  for (const rule of activeVariableBills) {
    const linked = scopedExpenses.filter((e) => matchesVariableBillForPlan(e, rule));
    const isDue = isVariableBillDueInMonth(rule, safeYear, safeMonth, linked.length > 0);
    if (!isDue) continue;

    linked.forEach((e) => {
      if (e.id != null) variableBillExpenseIds.add(e.id);
      variableBillExpenseRefs.add(e);
    });

    const capCents = Math.max(0, toCents(rule.amount));
    const actualCents = linked.reduce((s, e) => s + toCents(e.amount), 0);
    const isSettled = Boolean(variableBillMap.get(rule.id)?.is_settled);
    const overageCents = Math.max(0, actualCents - capCents);
    const leftoverCents = isSettled ? Math.max(0, capCents - actualCents) : 0;
    const rawPct =
      rule.spillover_wants_pct != null
        ? Number(rule.spillover_wants_pct)
        : Number(settings.default_spillover_wants_pct ?? 50);
    const spilloverWantsPct = Math.min(100, Math.max(0, Number.isFinite(rawPct) ? rawPct : 50));
    const spilloverToWantsCents = Math.round(leftoverCents * (spilloverWantsPct / 100));
    const spilloverToEmergencyCents = leftoverCents - spilloverToWantsCents;
    const effectiveReservedCents = isSettled ? Math.min(actualCents, capCents) : capCents;
    const expenseClass = resolveRecurringExpenseClass(rule);

    variableBills.push({
      rule,
      cap: fromCents(capCents),
      actual: fromCents(actualCents),
      isSettled,
      overage: fromCents(overageCents),
      leftover: fromCents(leftoverCents),
      spilloverWantsPct,
      spilloverToWants: fromCents(spilloverToWantsCents),
      spilloverToEmergency: fromCents(spilloverToEmergencyCents),
      effectiveReserved: fromCents(effectiveReservedCents),
      expenseClass,
      _overageCents: overageCents,
      _leftoverCents: leftoverCents,
      _spilloverToWantsCents: spilloverToWantsCents,
      _spilloverToEmergencyCents: spilloverToEmergencyCents,
      _effectiveReservedCents: effectiveReservedCents,
    });
  }

  const totalSpilloverToWantsCents = variableBills.reduce(
    (s, v) => s + v._spilloverToWantsCents,
    0,
  );
  const totalSpilloverToEmergencyCents = variableBills.reduce(
    (s, v) => s + v._spilloverToEmergencyCents,
    0,
  );
  const totalVariableBillOveragesCents = variableBills.reduce(
    (s, v) => s + v._overageCents,
    0,
  );

  // 3. Committed Essentials (recurring/variable bills only) vs Grocery Budget vs Wants
  let essentialRecurringUnpostedCents = 0;
  let nonEssentialRecurringCommittedCents = 0;
  const essentialBreakdown = [];
  const wantsSpentBreakdown = [];
  const groceryBreakdown = [];
  const wantsCategoryMap = new Map();
  const addWantsCategory = (rawCategoryName, amountCents, countDelta = 1) => {
    if (amountCents <= 0) return;
    const categoryName = String(rawCategoryName || '').trim() || 'Uncategorized';
    const prev = wantsCategoryMap.get(categoryName) || { categoryName, amountCents: 0, count: 0 };
    prev.amountCents += amountCents;
    prev.count += countDelta;
    wantsCategoryMap.set(categoryName, prev);
  };

  for (const rule of activeRecurring) {
    if (String(rule.type || 'expense').toLowerCase() !== 'expense') continue;
    if (rule.is_variable_bill) continue;

    const freq = String(rule.frequency_type || 'monthly').toLowerCase();
    const amountCents = toCents(rule.amount);
    let unpostedCount = 0;

    if (freq === 'flexible_monthly') {
      if (
        !isRecurringStartedForMonth(rule, safeYear, safeMonth) ||
        isRecurringEndedForMonth(rule, safeYear, safeMonth)
      ) {
        continue;
      }
      const posted = scopedAllExpenses.some(
        (e) =>
          !isEmergencyFundExpense(e) &&
          !isSinkingFundExpense(e) &&
          e.recurring_id === rule.id &&
          matchesFlexibleRowInMonth(e, 'expense_date', monthStart, monthEnd),
      );
      unpostedCount = posted ? 0 : 1;
    } else {
      const occurrences = getRecurringOccurrencesInMonth(rule, safeYear, safeMonth);
      if (!occurrences.length) continue;
      const remaining = getRemainingRecurringOccurrences(
        rule,
        occurrences,
        scopedAllExpenses,
        monthStart,
        monthEnd,
        'expense_date',
        (e) => !isEmergencyFundExpense(e) && !isSinkingFundExpense(e) && e.recurring_id === rule.id,
      );
      unpostedCount = remaining.length;
    }

    if (unpostedCount <= 0) continue;
    const totalDueCents = amountCents * unpostedCount;
    const ruleCatName = rule.categories?.name ?? rule.categoryName ?? null;
    const label = rule.description || ruleCatName || 'Recurring Expense';
    const expClass = resolveRecurringExpenseClass(rule);
    if (expClass === 'essential') {
      essentialRecurringUnpostedCents += totalDueCents;
      essentialBreakdown.push({ label, amount: fromCents(totalDueCents), kind: 'scheduled' });
    } else {
      nonEssentialRecurringCommittedCents += totalDueCents;
      wantsSpentBreakdown.push({ label, amount: fromCents(totalDueCents), kind: 'scheduled' });
      addWantsCategory(ruleCatName, totalDueCents, unpostedCount);
    }
  }

  let essentialVariableBillsReservedCents = 0;
  let essentialVariableBillsLeftoverCents = 0;
  let nonEssentialVariableBillsLeftoverCents = 0;
  for (const vb of variableBills) {
    const vbCatName = vb.rule.categories?.name ?? vb.rule.categoryName ?? null;
    const label = vb.rule.description || vbCatName || 'Variable Bill';
    if (vb.expenseClass === 'essential') {
      essentialVariableBillsReservedCents += vb._effectiveReservedCents;
      essentialVariableBillsLeftoverCents += vb._leftoverCents;
      essentialBreakdown.push({
        label: vb.isSettled ? `${label} (settled)` : `${label} (cap)`,
        amount: vb.effectiveReserved,
        kind: 'variable_bill',
      });
    } else {
      nonEssentialRecurringCommittedCents += vb._effectiveReservedCents;
      nonEssentialVariableBillsLeftoverCents += vb._leftoverCents;
      wantsSpentBreakdown.push({
        label: vb.isSettled ? `${label} (settled)` : `${label} (cap)`,
        amount: vb.effectiveReserved,
        kind: 'variable_bill',
      });
      addWantsCategory(vbCatName, vb._effectiveReservedCents, 1);
    }
  }

  let postedEssentialExpensesCents = 0;
  let postedNonEssentialExpensesCents = 0;
  let grocerySpentCents = 0;
  let utilitiesSpentCents = 0;
  const utilitiesSpentItems = [];
  let wantsSpentTodayCents = 0;
  let wantsSpentThisWeekCents = 0;
  let wantsSpentFromWeekStartOnwardCents = 0;
  const wantsTodayItems = [];
  for (const exp of scopedExpenses) {
    if (isEmergencyFundExpense(exp) || isSinkingFundExpense(exp)) continue;
    if ((exp.id != null && variableBillExpenseIds.has(exp.id)) || variableBillExpenseRefs.has(exp)) {
      continue;
    }
    if (exp.variable_bill_id) continue;

    const amountCents = toCents(exp.amount);
    const amount = fromCents(amountCents);
    const catName = exp.categories?.name ?? exp.categoryName ?? null;
    const label = exp.description || catName || 'Expense';

    if (isGroceryBudgetExpense(exp, catName)) {
      grocerySpentCents += amountCents;
      groceryBreakdown.push({
        label,
        amount,
        kind: 'posted',
        date: String(exp.expense_date || '').slice(0, 10),
      });
    } else if (utilitiesBudgetActive && isUtilitiesBudgetExpense(exp, catName)) {
      utilitiesSpentCents += amountCents;
      utilitiesSpentItems.push({
        id: exp.id ?? null,
        label,
        amount,
        kind: 'posted',
        date: String(exp.expense_date || '').slice(0, 10),
      });
    } else if (isEssentialExpense(exp, catName)) {
      postedEssentialExpensesCents += amountCents;
      essentialBreakdown.push({ label, amount, kind: 'posted' });
    } else {
      postedNonEssentialExpensesCents += amountCents;
      wantsSpentBreakdown.push({ label, amount, kind: 'posted' });
      addWantsCategory(catName, amountCents, 1);

      if (isCurrentMonth) {
        const expDate = String(exp.expense_date || '').slice(0, 10);
        if (expDate === todayStr) {
          wantsSpentTodayCents += amountCents;
          wantsTodayItems.push({
            label,
            amount,
            categoryName: catName || 'Uncategorized',
            date: expDate,
          });
        }
        if (expDate >= weekStartYmd && expDate <= weekEndYmd) {
          wantsSpentThisWeekCents += amountCents;
        }
        if (expDate >= weekStartYmd) {
          wantsSpentFromWeekStartOnwardCents += amountCents;
        }
      }
    }
  }

  const wantsCategoryBreakdown = Array.from(wantsCategoryMap.values())
    .sort((a, b) => b.amountCents - a.amountCents || a.categoryName.localeCompare(b.categoryName))
    .map(({ categoryName, amountCents, count }) => ({
      categoryName,
      amount: fromCents(amountCents),
      count,
    }));

  const committedEssentialsCents =
    essentialRecurringUnpostedCents +
    essentialVariableBillsReservedCents +
    postedEssentialExpensesCents;

  // 4. Sinking Funds (centavo-rounded per fund, with start_date, past-target stop, cycle rollover, and spent deduction)
  const viewedYm = safeYear * 12 + safeMonth;
  const sinkingFundContributions = (sinkingFunds || [])
    .filter((f) => f.is_active !== false)
    .map((fund) => {
      const targetCents = Math.max(0, toCents(fund.target_amount));
      const savedCents = Math.max(0, toCents(fund.saved_amount));
      const directAddedCents = allTimeDirectSinkingByFundCents.get(fund.id) || 0;
      const transferNetCents = allTimeSinkingTransferNetByFundCents.get(fund.id) || 0;
      const spentCents = allTimeSinkingSpentByFundCents.get(fund.id) || 0;
      const effectiveSavedCents = Math.max(
        0,
        savedCents + directAddedCents + transferNetCents - spentCents,
      );
      const remainingCents = Math.max(0, targetCents - effectiveSavedCents);
      const startParsed = parseYmd(fund.start_date);
      const targetParsed = parseYmd(fund.target_date);
      const cadence = String(fund.cadence || 'one_time').trim().toLowerCase();
      const hasOverride = fund.monthly_override != null && fund.monthly_override !== '';
      const overrideCents = hasOverride ? Math.max(0, toCents(fund.monthly_override)) : 0;

      let monthsRemaining = 1;
      let monthlySetAsideCents = 0;
      let isNotStartedYet = false;
      let isPastTarget = false;

      if (startParsed && viewedYm < startParsed.year * 12 + startParsed.month) {
        isNotStartedYet = true;
        isPastTarget = false;
        monthlySetAsideCents = 0;
        monthsRemaining = targetParsed
          ? monthsInclusive(startParsed.year, startParsed.month, targetParsed.year, targetParsed.month)
          : 1;
      } else if (targetParsed) {
        const targetYm = targetParsed.year * 12 + targetParsed.month;
        if (cadence === 'one_time' && viewedYm > targetYm) {
          monthlySetAsideCents = 0;
          monthsRemaining = 0;
          isPastTarget = true;
        } else if ((cadence === 'semi_annual' || cadence === 'annual') && viewedYm > targetYm) {
          const step = cadence === 'semi_annual' ? 6 : 12;
          let effectiveTargetYm = targetYm;
          while (effectiveTargetYm < viewedYm) {
            effectiveTargetYm += step;
          }
          monthsRemaining = effectiveTargetYm - viewedYm + 1;
          monthlySetAsideCents =
            remainingCents <= 0
              ? 0
              : hasOverride
                ? overrideCents
                : Math.round(remainingCents / monthsRemaining);
        } else {
          monthsRemaining = targetYm - viewedYm + 1;
          monthlySetAsideCents =
            remainingCents <= 0
              ? 0
              : hasOverride
                ? overrideCents
                : Math.round(remainingCents / monthsRemaining);
        }
      } else {
        monthsRemaining = 1;
        monthlySetAsideCents =
          remainingCents <= 0 ? 0 : hasOverride ? overrideCents : remainingCents;
      }

      return {
        fund,
        directAdded: fromCents(directAddedCents),
        transferNet: fromCents(transferNetCents),
        spentFromFund: fromCents(spentCents),
        effectiveSaved: fromCents(effectiveSavedCents),
        remainingAmount: fromCents(remainingCents),
        monthsRemaining,
        monthlySetAside: fromCents(monthlySetAsideCents),
        isNotStartedYet,
        isPastTarget,
        _monthlySetAsideCents: monthlySetAsideCents,
      };
    });

  const sinkingFundMonthlyCents = sinkingFundContributions.reduce(
    (s, c) => s + c._monthlySetAsideCents,
    0,
  );
  const sinkingBreakdown = sinkingFundContributions.map((c) => ({
    label: c.fund.name,
    amount: c.monthlySetAside,
    fundId: c.fund.id,
  }));

  // 5. Grocery & Utilities Budgets (base deducted BEFORE Left to Allocate; extra windfalls & transfers adjust effective cap)
  const effectiveGroceryBudgetCents = Math.max(
    0,
    groceryBudgetCents + extraGroceryIncomeCents + monthGroceryTransferNetCents,
  );
  const groceryRemainingCents = effectiveGroceryBudgetCents - grocerySpentCents;
  const groceryOverageCents = Math.max(0, grocerySpentCents - effectiveGroceryBudgetCents);

  const effectiveUtilitiesBudgetCents = utilitiesBudgetActive
    ? Math.max(0, utilitiesBudgetCents + extraUtilitiesIncomeCents + monthUtilitiesTransferNetCents)
    : 0;
  const utilitiesRemainingCents = utilitiesBudgetActive
    ? Math.max(0, effectiveUtilitiesBudgetCents - utilitiesSpentCents)
    : 0;
  const utilitiesOverageCents = utilitiesBudgetActive
    ? Math.max(0, utilitiesSpentCents - effectiveUtilitiesBudgetCents)
    : 0;

  // 5b. Unified Month-End Auto-Sweep (Grocery + Utilities + Unsettled Variable Bills + Unspent Wants from prevMonth -> Wants & EF)
  const wantsSweepMode = normalizeWantsSweepMode(settings.wants_sweep_mode);
  let priorMonthAutoSweepToWantsCents = 0;
  let priorMonthAutoSweepToEmergencyCents = 0;
  let prevGroceryLeftoverCents = 0;
  let prevUtilitiesLeftoverCents = 0;
  let prevBillsLeftoverCents = 0;
  let prevWantsLeftoverCents = 0;
  let wantsToWantsCents = 0;
  let wantsToEmergencyCents = 0;
  const autoSweepItems = [];

  if (includePriorMonthSweep && allExpenses != null && isPrevMonthInLedger && todayStr > prevMonthEnd) {
    const prevScopedExpenses = scopedAllExpenses.filter((e) => {
      const d = String(e.expense_date || '').slice(0, 10);
      return d >= prevMonthStart && d <= prevMonthEnd;
    });

    const prevVariableBillExpenseIds = new Set();
    const prevVariableBillExpenseRefs = new Set();
    const rawDefaultPct = Number(settings.default_spillover_wants_pct ?? 50);
    const defaultWantsPct = Math.min(
      100,
      Math.max(0, Number.isFinite(rawDefaultPct) ? rawDefaultPct : 50),
    );

    const prevBillSweepItems = [];
    for (const rule of activeVariableBills) {
      const prevLinked = prevScopedExpenses.filter((e) => matchesVariableBillForPlan(e, rule));
      const isDuePrev = isVariableBillDueInMonth(
        rule,
        prevYear,
        prevMonth,
        prevLinked.length > 0,
      );
      if (!isDuePrev) continue;

      prevLinked.forEach((e) => {
        if (e.id != null) prevVariableBillExpenseIds.add(e.id);
        prevVariableBillExpenseRefs.add(e);
      });

      const wasSettled = Boolean(prevVariableBillMap.get(rule.id)?.is_settled);
      if (wasSettled) continue;

      const capCents = Math.max(0, toCents(rule.amount));
      const prevActualCents = prevLinked.reduce((s, e) => s + toCents(e.amount), 0);
      const leftoverCents = Math.max(0, capCents - prevActualCents);
      if (leftoverCents <= 0) continue;

      const rawBillPct =
        rule.spillover_wants_pct != null ? Number(rule.spillover_wants_pct) : defaultWantsPct;
      const billWantsPct = Math.min(
        100,
        Math.max(0, Number.isFinite(rawBillPct) ? rawBillPct : defaultWantsPct),
      );
      const toWantsCents = Math.round(leftoverCents * (billWantsPct / 100));
      const toEmergencyCents = leftoverCents - toWantsCents;

      prevBillsLeftoverCents += leftoverCents;
      priorMonthAutoSweepToWantsCents += toWantsCents;
      priorMonthAutoSweepToEmergencyCents += toEmergencyCents;
      prevBillSweepItems.push({
        label: `${rule.description || rule.categories?.name || 'Variable Bill'} (${prevMonthLabel})`,
        leftover: fromCents(leftoverCents),
        toWants: fromCents(toWantsCents),
        toEmergency: fromCents(toEmergencyCents),
        kind: 'variable_bill',
      });
    }

    const prevGroceryCapCents = Math.max(
      0,
      groceryBudgetCents + prevDirectGroceryIncomeCents + prevMonthGroceryTransferNetCents,
    );
    const prevUtilitiesBudgetActive =
      utilitiesBudgetCents > 0 ||
      prevDirectUtilitiesIncomeCents > 0 ||
      prevMonthUtilitiesTransferNetCents > 0;
    const prevEffectiveUtilitiesBudgetCents = prevUtilitiesBudgetActive
      ? Math.max(
          0,
          utilitiesBudgetCents + prevDirectUtilitiesIncomeCents + prevMonthUtilitiesTransferNetCents,
        )
      : 0;

    let prevGrocerySpentCents = 0;
    let prevUtilitiesSpentCents = 0;
    for (const exp of prevScopedExpenses) {
      if (isEmergencyFundExpense(exp) || isSinkingFundExpense(exp)) continue;
      if (
        (exp.id != null && prevVariableBillExpenseIds.has(exp.id)) ||
        prevVariableBillExpenseRefs.has(exp)
      ) {
        continue;
      }
      if (exp.variable_bill_id) continue;
      const catName = exp.categories?.name ?? exp.categoryName ?? null;
      if (isGroceryBudgetExpense(exp, catName)) {
        prevGrocerySpentCents += toCents(exp.amount);
      } else if (prevUtilitiesBudgetActive && isUtilitiesBudgetExpense(exp, catName)) {
        prevUtilitiesSpentCents += toCents(exp.amount);
      }
    }

    prevGroceryLeftoverCents = Math.max(0, prevGroceryCapCents - prevGrocerySpentCents);
    if (prevGroceryLeftoverCents > 0) {
      const toWantsCents = Math.round(prevGroceryLeftoverCents * (defaultWantsPct / 100));
      const toEmergencyCents = prevGroceryLeftoverCents - toWantsCents;
      priorMonthAutoSweepToWantsCents += toWantsCents;
      priorMonthAutoSweepToEmergencyCents += toEmergencyCents;
      autoSweepItems.push({
        label: `Unspent Grocery (${prevMonthLabel})`,
        leftover: fromCents(prevGroceryLeftoverCents),
        toWants: fromCents(toWantsCents),
        toEmergency: fromCents(toEmergencyCents),
        kind: 'grocery',
      });
    }

    if (prevUtilitiesBudgetActive) {
      prevUtilitiesLeftoverCents = Math.max(
        0,
        prevEffectiveUtilitiesBudgetCents - prevUtilitiesSpentCents,
      );
      if (prevUtilitiesLeftoverCents > 0) {
        const toWantsCents = Math.round(prevUtilitiesLeftoverCents * (defaultWantsPct / 100));
        const toEmergencyCents = prevUtilitiesLeftoverCents - toWantsCents;
        priorMonthAutoSweepToWantsCents += toWantsCents;
        priorMonthAutoSweepToEmergencyCents += toEmergencyCents;
        autoSweepItems.push({
          label: `Unspent Utilities (${prevMonthLabel})`,
          leftover: fromCents(prevUtilitiesLeftoverCents),
          toWants: fromCents(toWantsCents),
          toEmergency: fromCents(toEmergencyCents),
          kind: 'utilities',
        });
      }
    }

    autoSweepItems.push(...prevBillSweepItems);

    if (allIncome != null && wantsSweepMode !== 'manual') {
      const prevScopedIncome = scopedAllIncome.filter((i) => {
        const d = String(i.income_date || '').slice(0, 10);
        return d >= prevMonthStart && d <= prevMonthEnd;
      });
      const prevPlan = computeBudgetPlan({
        year: prevYear,
        month: prevMonth,
        monthExpenses: prevScopedExpenses,
        monthIncome: prevScopedIncome,
        allExpenses: scopedAllExpenses,
        allIncome: scopedAllIncome,
        recurring,
        budgetSettings: settings,
        sinkingFunds,
        variableBillMonths,
        bucketTransfers,
        todayYmd: todayStr,
        visibleWalletIds,
        includePriorMonthSweep: false,
      });
      prevWantsLeftoverCents = Math.max(0, toCents(prevPlan.wantsLeftMonth));
      if (prevWantsLeftoverCents > 0) {
        if (wantsSweepMode === 'emergency_100') {
          wantsToWantsCents = 0;
          wantsToEmergencyCents = prevWantsLeftoverCents;
        } else if (wantsSweepMode === 'wants_100') {
          wantsToWantsCents = prevWantsLeftoverCents;
          wantsToEmergencyCents = 0;
        } else {
          wantsToWantsCents = Math.floor((prevWantsLeftoverCents + 1) / 2);
          wantsToEmergencyCents = prevWantsLeftoverCents - wantsToWantsCents;
        }
        priorMonthAutoSweepToWantsCents += wantsToWantsCents;
        priorMonthAutoSweepToEmergencyCents += wantsToEmergencyCents;
        autoSweepItems.push({
          label: `Unspent Wants (${prevMonthLabel})`,
          leftover: fromCents(prevWantsLeftoverCents),
          toWants: fromCents(wantsToWantsCents),
          toEmergency: fromCents(wantsToEmergencyCents),
          kind: 'wants',
        });
      }
    }
  }

  const priorMonthAutoSweepTotalCents =
    priorMonthAutoSweepToWantsCents + priorMonthAutoSweepToEmergencyCents;
  const priorMonthAutoSweep = {
    total: fromCents(priorMonthAutoSweepTotalCents),
    toWants: fromCents(priorMonthAutoSweepToWantsCents),
    toEmergency: fromCents(priorMonthAutoSweepToEmergencyCents),
    groceryLeftover: fromCents(prevGroceryLeftoverCents),
    utilitiesLeftover: fromCents(prevUtilitiesLeftoverCents),
    billsLeftover: fromCents(prevBillsLeftoverCents),
    wantsLeftover: fromCents(prevWantsLeftoverCents),
    wantsToWants: fromCents(wantsToWantsCents),
    wantsToEmergency: fromCents(wantsToEmergencyCents),
    wantsSweepMode,
    items: autoSweepItems,
  };

  // 6. Left to Allocate -> Emergency Fund -> Wants (exact integer centavo reconciliation)
  const moneyLeftToAllocateCents =
    plannedIncomeCents -
    committedEssentialsCents -
    sinkingFundMonthlyCents -
    groceryBudgetCents -
    utilitiesBudgetCents;
  const baseAllocatablePoolCents =
    moneyLeftToAllocateCents - essentialVariableBillsLeftoverCents;
  const positiveBasePoolCents = Math.max(0, baseAllocatablePoolCents);

  const emergencyMode = String(settings.emergency_mode || 'percent').toLowerCase();
  const emergencyValue = Math.max(0, Number(settings.emergency_value) || 0);
  const baseEmergencyAllocationCents =
    emergencyMode === 'fixed'
      ? Math.min(positiveBasePoolCents, toCents(emergencyValue))
      : Math.round(positiveBasePoolCents * (emergencyValue / 100));

  // Marginal sequential attribution across ordered budget income sources (0.00 centavo drift)
  const recurringSources = incomeBreakdown.filter((s) => s.isRecurring);
  const carryoverSources = incomeBreakdown.filter((s) => !s.isRecurring && s.kind === 'carryover');
  const nonRecurringPostedSources = incomeBreakdown
    .filter((s) => !s.isRecurring && s.kind !== 'carryover')
    .sort((a, b) => {
      const da = a.date || '';
      const db = b.date || '';
      return da < db ? -1 : da > db ? 1 : 0;
    });
  const orderedEmergencySources = [
    ...recurringSources,
    ...carryoverSources,
    ...nonRecurringPostedSources,
  ];

  const fixedDeductionsCents =
    committedEssentialsCents +
    sinkingFundMonthlyCents +
    groceryBudgetCents +
    utilitiesBudgetCents +
    essentialVariableBillsLeftoverCents;
  let remainingDeductionsCents = Math.max(0, fixedDeductionsCents);
  let cumAllocCents = 0;
  let prevCumEfCents = 0;
  const isFixedEmergency = emergencyMode === 'fixed';
  const emergencySourceBreakdown = [];

  for (const src of orderedEmergencySources) {
    const srcCents = Math.max(0, src._amountCents ?? toCents(src.amount));
    const absorbedCents = Math.min(srcCents, remainingDeductionsCents);
    remainingDeductionsCents -= absorbedCents;
    const allocatableCents = srcCents - absorbedCents;

    let efCents = 0;
    if (baseEmergencyAllocationCents > 0 && allocatableCents > 0) {
      if (isFixedEmergency) {
        efCents = Math.min(
          allocatableCents,
          Math.max(0, baseEmergencyAllocationCents - prevCumEfCents),
        );
        prevCumEfCents += efCents;
      } else {
        cumAllocCents += allocatableCents;
        const nextCumEfCents = Math.round(cumAllocCents * (emergencyValue / 100));
        efCents = Math.max(0, nextCumEfCents - prevCumEfCents);
        prevCumEfCents = nextCumEfCents;
      }
    }

    emergencySourceBreakdown.push({
      label: src.label,
      incomeAmount: fromCents(srcCents),
      allocatableAmount: fromCents(allocatableCents),
      efAmount: fromCents(efCents),
      kind: src.kind,
      date: src.date || null,
    });
  }

  const emergencyDirectItems = extraAllocationItems
    .filter((item) => item.target === 'emergency')
    .map(({ label, amount, date }) => ({
      label,
      amount,
      date: date || null,
    }));

  const emergencyAllocationCents =
    baseEmergencyAllocationCents +
    totalSpilloverToEmergencyCents +
    priorMonthAutoSweepToEmergencyCents;
  const settledEmergencyBalanceCents =
    toCents(settings.emergency_current_balance) +
    allTimeDirectEmergencyIncomeCents +
    allTimeEfNetTransferCents -
    allTimeEmergencyFundSpentCents;
  const effectiveEmergencyBalanceCents = settledEmergencyBalanceCents;
  const monthEmergencyPlanRemainingCents = Math.max(
    0,
    emergencyAllocationCents - monthEfLockedFromPlanCents,
  );
  const projectedEmergencyBalanceCents =
    settledEmergencyBalanceCents + monthEmergencyPlanRemainingCents;

  const emergencyBreakdown = [];
  if (baseEmergencyAllocationCents > 0) {
    emergencyBreakdown.push({
      label:
        emergencyMode === 'fixed'
          ? 'Fixed Monthly Reserve'
          : `${emergencyValue}% of Left to Allocate`,
      amount: fromCents(baseEmergencyAllocationCents),
      kind: 'base',
    });
  }
  if (totalSpilloverToEmergencyCents > 0) {
    emergencyBreakdown.push({
      label: 'Bill Savings Spillover',
      amount: fromCents(totalSpilloverToEmergencyCents),
      kind: 'spillover',
    });
  }
  if (priorMonthAutoSweepToEmergencyCents > 0) {
    for (const item of autoSweepItems) {
      if (item.toEmergency > 0) {
        emergencyBreakdown.push({
          label: `Auto-Sweep: ${item.label}`,
          amount: item.toEmergency,
          kind: 'autosweep',
        });
      }
    }
  }

  const baseWantsFromBudgetCents =
    baseAllocatablePoolCents -
    baseEmergencyAllocationCents -
    nonEssentialVariableBillsLeftoverCents;
  const wantsAllowanceCents =
    baseWantsFromBudgetCents +
    totalSpilloverToWantsCents +
    priorMonthAutoSweepToWantsCents -
    totalVariableBillOveragesCents -
    groceryOverageCents -
    utilitiesOverageCents +
    extraWantsIncomeCents +
    monthWantsTransferNetCents;

  const wantsAllowanceBreakdown = [
    { label: 'Remaining Budget Pool', amount: fromCents(baseWantsFromBudgetCents), kind: 'base' },
  ];
  if (extraWantsIncomeCents > 0) {
    directWantsItems.forEach((d) => wantsAllowanceBreakdown.push(d));
  }
  if (totalSpilloverToWantsCents > 0) {
    wantsAllowanceBreakdown.push({
      label: 'Bill Savings Spillover',
      amount: fromCents(totalSpilloverToWantsCents),
      kind: 'spillover',
    });
  }
  if (priorMonthAutoSweepToWantsCents > 0) {
    for (const item of autoSweepItems) {
      if (item.toWants > 0) {
        wantsAllowanceBreakdown.push({
          label: `Auto-Sweep: ${item.label}`,
          amount: item.toWants,
          kind: 'autosweep',
        });
      }
    }
  }
  if (totalVariableBillOveragesCents > 0) {
    wantsAllowanceBreakdown.push({
      label: 'Variable Bill Overage',
      amount: -fromCents(totalVariableBillOveragesCents),
      kind: 'overage',
    });
  }
  if (groceryOverageCents > 0) {
    wantsAllowanceBreakdown.push({
      label: 'Grocery Overage',
      amount: -fromCents(groceryOverageCents),
      kind: 'overage',
    });
  }
  if (utilitiesOverageCents > 0) {
    wantsAllowanceBreakdown.push({
      label: 'Utilities Overage',
      amount: -fromCents(utilitiesOverageCents),
      kind: 'overage',
    });
  }
  if (monthWantsTransferNetCents !== 0) {
    wantsAllowanceBreakdown.push({
      label: monthWantsTransferNetCents > 0 ? 'Bucket Transfers In' : 'Bucket Transfers Out',
      amount: fromCents(monthWantsTransferNetCents),
      kind: 'transfer',
    });
  }

  const wantsCommittedAndSpentCents =
    nonEssentialRecurringCommittedCents + postedNonEssentialExpensesCents;
  const wantsLeftMonthCents = wantsAllowanceCents - wantsCommittedAndSpentCents;

  // 7. Daily / Weekly pacing
  const remainingDaysInMonth = isCurrentMonth
    ? Math.max(1, totalDays - today.day + 1)
    : totalDays;
  const wantsLeftMonth = fromCents(wantsLeftMonthCents);
  const wantsPerDay = wantsLeftMonth / remainingDaysInMonth;
  const wantsPerWeek = wantsLeftMonth / Math.max(1, remainingDaysInMonth / 7);

  let todaySafeBudgetCents = 0;
  let todayWantsRemainingCents = 0;
  let isOverToday = false;
  let weekSafeBudgetCents = 0;
  let wantsLeftThisWeekCents = 0;
  let isOverThisWeek = false;
  let wantsPerDayAfterToday = 0;

  if (isCurrentMonth) {
    const wantsLeftStartOfTodayCents = wantsLeftMonthCents + wantsSpentTodayCents;
    todaySafeBudgetCents = Math.max(0, Math.round(wantsLeftStartOfTodayCents / remainingDaysInMonth));
    todayWantsRemainingCents = todaySafeBudgetCents - wantsSpentTodayCents;
    isOverToday = todayWantsRemainingCents < 0;

    const wantsLeftAtWeekStartCents = wantsLeftMonthCents + wantsSpentFromWeekStartOnwardCents;
    weekSafeBudgetCents = Math.max(
      0,
      Math.round((wantsLeftAtWeekStartCents * weekDaysInMonth) / daysFromWeekStartToMonthEnd),
    );
    wantsLeftThisWeekCents = Math.min(
      weekSafeBudgetCents - wantsSpentThisWeekCents,
      wantsLeftMonthCents,
    );
    isOverThisWeek = wantsLeftThisWeekCents < 0;

    wantsPerDayAfterToday =
      remainingDaysAfterToday > 0 ? fromCents(wantsLeftMonthCents) / remainingDaysAfterToday : 0;
  } else {
    todaySafeBudgetCents = Math.max(0, Math.round(wantsLeftMonthCents / remainingDaysInMonth));
    todayWantsRemainingCents = todaySafeBudgetCents;
    weekSafeBudgetCents = Math.max(
      0,
      Math.round(wantsLeftMonthCents / Math.max(1, remainingDaysInMonth / 7)),
    );
    wantsLeftThisWeekCents = Math.min(weekSafeBudgetCents, wantsLeftMonthCents);
  }

  // 8. Flexible monthly pending items
  const flexiblePendingItems = activeRecurring
    .filter(
      (r) =>
        String(r.frequency_type || '').toLowerCase() === 'flexible_monthly' &&
        isRecurringStartedForMonth(r, safeYear, safeMonth) &&
        !isRecurringEndedForMonth(r, safeYear, safeMonth),
    )
    .map((rule) => {
      const isIncome = String(rule.type || 'expense').toLowerCase() === 'income';
      if (isIncome) {
        const matched = scopedIncome.filter((i) => matchesRecurringIncomeRow(i, rule));
        return {
          rule,
          postedThisMonth: fromCents(matched.reduce((s, r) => s + toCents(r.amount), 0)),
          isSettledThisMonth: matched.length > 0,
        };
      }
      const matched = scopedExpenses.filter((e) =>
        rule.is_variable_bill
          ? matchesVariableBillForPlan(e, rule)
          : !isEmergencyFundExpense(e) &&
            !isSinkingFundExpense(e) &&
            (e.recurring_id === rule.id || e.variable_bill_id === rule.id),
      );
      return {
        rule,
        postedThisMonth: fromCents(matched.reduce((s, r) => s + toCents(r.amount), 0)),
        isSettledThisMonth: matched.length > 0,
      };
    });

  // Strip internal centavo scratch properties before returning
  const cleanVariableBills = variableBills.map(
    ({
      _overageCents,
      _leftoverCents,
      _spilloverToWantsCents,
      _spilloverToEmergencyCents,
      _effectiveReservedCents,
      ...rest
    }) => rest,
  );
  const cleanSinkingFundContributions = sinkingFundContributions.map(
    ({ _monthlySetAsideCents, ...rest }) => rest,
  );
  const cleanIncomeBreakdown = incomeBreakdown.map(({ _amountCents, ...rest }) => rest);

  return {
    year: safeYear,
    month: safeMonth,
    plannedIncome: fromCents(plannedIncomeCents),
    postedIncome: fromCents(postedIncomeCents),
    unpostedRecurringIncome: fromCents(unpostedRecurringIncomeCents),
    priorMonthCarryover: fromCents(priorMonthCarryoverCents),
    savedForNextMonth: fromCents(savedForNextMonthCents),
    otherCashTotal: fromCents(otherCashTotalCents),
    otherCashItems,
    extraWantsIncome: fromCents(extraWantsIncomeCents),
    extraGroceryIncome: fromCents(extraGroceryIncomeCents),
    directGroceryItems,
    extraUtilitiesIncome: fromCents(extraUtilitiesIncomeCents),
    directUtilitiesItems,
    monthDirectEmergencyIncome: fromCents(monthDirectEmergencyIncomeCents),
    monthDirectSinkingIncome: fromCents(monthDirectSinkingIncomeCents),
    extraAllocationsTotal: fromCents(extraAllocationsTotalCents),
    extraAllocationItems,
    allTimeDirectEmergencyIncome: fromCents(allTimeDirectEmergencyIncomeCents),
    allTimeEfNetTransfer: fromCents(allTimeEfNetTransferCents),
    monthEfLockedFromPlan: fromCents(monthEfLockedFromPlanCents),
    monthEmergencyPlanRemaining: fromCents(monthEmergencyPlanRemainingCents),
    monthEfTransferItems,
    monthBucketTransfers,
    monthGroceryTransferNet: fromCents(monthGroceryTransferNetCents),
    monthUtilitiesTransferNet: fromCents(monthUtilitiesTransferNetCents),
    monthWantsTransferNet: fromCents(monthWantsTransferNetCents),
    monthEmergencyFundSpent: fromCents(monthEmergencyFundSpentCents),
    allTimeEmergencyFundSpent: fromCents(allTimeEmergencyFundSpentCents),
    emergencyFundSpentItems,
    monthSinkingFundSpent: fromCents(monthSinkingFundSpentCents),
    sinkingFundSpentItems,
    settledEmergencyBalance: fromCents(settledEmergencyBalanceCents),
    effectiveEmergencyBalance: fromCents(effectiveEmergencyBalanceCents),
    projectedEmergencyBalance: fromCents(projectedEmergencyBalanceCents),
    committedEssentials: fromCents(committedEssentialsCents),
    essentialRecurringUnposted: fromCents(essentialRecurringUnpostedCents),
    essentialVariableBillsReserved: fromCents(essentialVariableBillsReservedCents),
    postedEssentialExpenses: fromCents(postedEssentialExpensesCents),
    sinkingFundMonthly: fromCents(sinkingFundMonthlyCents),
    sinkingFundContributions: cleanSinkingFundContributions,
    groceryBudget: fromCents(groceryBudgetCents),
    effectiveGroceryBudget: fromCents(effectiveGroceryBudgetCents),
    grocerySpent: fromCents(grocerySpentCents),
    groceryRemaining: fromCents(groceryRemainingCents),
    groceryOverage: fromCents(groceryOverageCents),
    groceryBreakdown,
    utilitiesBudget: fromCents(utilitiesBudgetCents),
    utilitiesBudgetActive,
    effectiveUtilitiesBudget: fromCents(effectiveUtilitiesBudgetCents),
    utilitiesSpent: fromCents(utilitiesSpentCents),
    utilitiesRemaining: fromCents(utilitiesRemainingCents),
    utilitiesOverage: fromCents(utilitiesOverageCents),
    utilitiesSpentItems,
    moneyLeftToAllocate: fromCents(moneyLeftToAllocateCents),
    baseEmergencyAllocation: fromCents(baseEmergencyAllocationCents),
    emergencyAllocation: fromCents(emergencyAllocationCents),
    wantsAllowance: fromCents(wantsAllowanceCents),
    nonEssentialRecurringCommitted: fromCents(nonEssentialRecurringCommittedCents),
    postedNonEssentialExpenses: fromCents(postedNonEssentialExpensesCents),
    wantsCommittedAndSpent: fromCents(wantsCommittedAndSpentCents),
    wantsCategoryBreakdown,
    wantsLeftMonth,
    remainingDaysInMonth,
    wantsPerDay,
    wantsPerWeek,
    isCurrentMonth,
    remainingDaysAfterToday,
    wantsSpentToday: fromCents(wantsSpentTodayCents),
    todaySafeBudget: fromCents(todaySafeBudgetCents),
    todayWantsRemaining: fromCents(todayWantsRemainingCents),
    isOverToday,
    wantsTodayItems,
    wantsSpentThisWeek: fromCents(wantsSpentThisWeekCents),
    weekSafeBudget: fromCents(weekSafeBudgetCents),
    wantsLeftThisWeek: fromCents(wantsLeftThisWeekCents),
    isOverThisWeek,
    weekStartYmd,
    weekEndYmd,
    weekDaysInMonth,
    wantsPerDayAfterToday,
    variableBills: cleanVariableBills,
    totalSpilloverToWants: fromCents(totalSpilloverToWantsCents),
    totalSpilloverToEmergency: fromCents(totalSpilloverToEmergencyCents),
    totalVariableBillOverages: fromCents(totalVariableBillOveragesCents),
    priorMonthAutoSweep,
    flexiblePendingItems,
    budgetSettings: {
      ...settings,
      grocery_budget: fromCents(groceryBudgetCents),
      utilities_budget: fromCents(utilitiesBudgetCents),
      wants_sweep_mode: wantsSweepMode,
    },
    incomeBreakdown: cleanIncomeBreakdown,
    essentialBreakdown,
    sinkingBreakdown,
    emergencyBreakdown,
    emergencySourceBreakdown,
    emergencyDirectItems,
    wantsAllowanceBreakdown,
    wantsSpentBreakdown,
  };
}

function computeUnpostedRecurringForMonth(
  income,
  expenses,
  recurringTransactions,
  targetYear,
  targetMonth,
) {
  const safeYear = Number(targetYear);
  const safeMonth = Math.min(12, Math.max(1, Number(targetMonth)));
  const monthStart = formatYmd(safeYear, safeMonth, 1);
  const monthEnd = formatYmd(safeYear, safeMonth, daysInMonth(safeYear, safeMonth));

  const monthIncome = (income || []).filter((i) => {
    const d = String(i.income_date || '').slice(0, 10);
    return d >= monthStart && d <= monthEnd;
  });
  const monthExpenses = (expenses || []).filter((e) => {
    const d = String(e.expense_date || '').slice(0, 10);
    return d >= monthStart && d <= monthEnd;
  });

  let unpostedRecurringInflowCents = 0;
  let unpostedRecurringOutflowCents = 0;

  for (const rule of recurringTransactions || []) {
    if (!rule || rule.is_active === false) continue;
    const isIncome = String(rule.type || 'expense').toLowerCase() === 'income';
    const freq = String(rule.frequency_type || 'monthly').toLowerCase();
    const ruleAmountCents = Math.max(0, toCents(rule.amount));
    if (ruleAmountCents <= 0) continue;

    if (isIncome) {
      if (freq === 'flexible_monthly') {
        const scheduledOccurrences =
          isRecurringStartedForMonth(rule, safeYear, safeMonth) &&
          !isRecurringEndedForMonth(rule, safeYear, safeMonth)
            ? 1
            : 0;
        if (scheduledOccurrences <= 0) continue;
        const postedMatches = (income || []).filter(
          (i) =>
            matchesRecurringIncomeRow(i, rule) &&
            matchesFlexibleRowInMonth(i, 'income_date', monthStart, monthEnd),
        ).length;
        const unpostedCount = Math.max(0, scheduledOccurrences - postedMatches);
        unpostedRecurringInflowCents += unpostedCount * ruleAmountCents;
      } else {
        const occurrences = getRecurringOccurrencesInMonth(rule, safeYear, safeMonth);
        if (!occurrences.length) continue;
        const remaining = getRemainingRecurringOccurrences(
          rule,
          occurrences,
          income || [],
          monthStart,
          monthEnd,
          'income_date',
          (i) => matchesRecurringIncomeRow(i, rule),
        );
        unpostedRecurringInflowCents += remaining.length * ruleAmountCents;
      }
    } else if (rule.is_variable_bill) {
      const linked = monthExpenses.filter(
        (e) =>
          !isEmergencyFundExpense(e) &&
          !isSinkingFundExpense(e) &&
          matchesRecurringExpenseRow(e, rule),
      );
      const isDue = isVariableBillDueInMonth(rule, safeYear, safeMonth, linked.length > 0);
      if (!isDue) continue;
      const paidForBillInMonthCents = linked.reduce((s, e) => s + toCents(e.amount), 0);
      unpostedRecurringOutflowCents += Math.max(0, ruleAmountCents - paidForBillInMonthCents);
    } else {
      if (freq === 'flexible_monthly') {
        const scheduledOccurrences =
          isRecurringStartedForMonth(rule, safeYear, safeMonth) &&
          !isRecurringEndedForMonth(rule, safeYear, safeMonth)
            ? 1
            : 0;
        if (scheduledOccurrences <= 0) continue;
        const postedMatches = (expenses || []).filter(
          (e) =>
            !isEmergencyFundExpense(e) &&
            !isSinkingFundExpense(e) &&
            matchesRecurringExpenseRow(e, rule) &&
            matchesFlexibleRowInMonth(e, 'expense_date', monthStart, monthEnd),
        ).length;
        const unpostedCount = Math.max(0, scheduledOccurrences - postedMatches);
        unpostedRecurringOutflowCents += unpostedCount * ruleAmountCents;
      } else {
        const occurrences = getRecurringOccurrencesInMonth(rule, safeYear, safeMonth);
        if (!occurrences.length) continue;
        const remaining = getRemainingRecurringOccurrences(
          rule,
          occurrences,
          expenses || [],
          monthStart,
          monthEnd,
          'expense_date',
          (e) =>
            !isEmergencyFundExpense(e) &&
            !isSinkingFundExpense(e) &&
            matchesRecurringExpenseRow(e, rule),
        );
        unpostedRecurringOutflowCents += remaining.length * ruleAmountCents;
      }
    }
  }

  return { unpostedRecurringInflowCents, unpostedRecurringOutflowCents };
}

function buildCashOnHandPeriod(
  postedInflowCents,
  postedOutflowCents,
  unpostedInflowCents,
  unpostedOutflowCents,
) {
  const inflowCents = postedInflowCents + unpostedInflowCents;
  const outflowCents = postedOutflowCents + unpostedOutflowCents;
  const balanceCents = inflowCents - outflowCents;
  return {
    balance: fromCents(balanceCents),
    inflow: fromCents(inflowCents),
    outflow: fromCents(outflowCents),
    postedInflow: fromCents(postedInflowCents),
    postedOutflow: fromCents(postedOutflowCents),
    unpostedRecurringInflow: fromCents(unpostedInflowCents),
    unpostedRecurringOutflow: fromCents(unpostedOutflowCents),
    hasUnpostedRecurring: unpostedInflowCents > 0 || unpostedOutflowCents > 0,
  };
}

/**
 * Computes Dashboard Cash on Hand for both `thisMonth` (selectedYear, selectedMonth 1..12)
 * and `allTime` (all posted history + current calendar month unposted recurring only).
 * All monetary arithmetic uses integer centavos with strict recurring deduplication.
 */
export function computeCashOnHand({
  income = [],
  expenses = [],
  recurringTransactions = [],
  selectedYear,
  selectedMonth,
  nowYear,
  nowMonth,
  visibleWalletIds = null,
}) {
  const now = new Date();
  const safeSelectedYear = Number(selectedYear ?? now.getFullYear());
  const safeSelectedMonth = Math.min(12, Math.max(1, Number(selectedMonth ?? now.getMonth() + 1)));
  const safeNowYear = Number(nowYear ?? now.getFullYear());
  const safeNowMonth = Math.min(12, Math.max(1, Number(nowMonth ?? now.getMonth() + 1)));

  const walletSet =
    visibleWalletIds instanceof Set && visibleWalletIds.size > 0
      ? visibleWalletIds
      : Array.isArray(visibleWalletIds) && visibleWalletIds.length > 0
        ? new Set(visibleWalletIds)
        : null;
  const inScopeWallet = (wId) => !walletSet || walletSet.has(wId);

  const scopedIncome = (income || []).filter((i) => inScopeWallet(i.wallet_id));
  const scopedExpenses = (expenses || []).filter((e) => inScopeWallet(e.wallet_id));
  const scopedRecurring = (recurringTransactions || []).filter(
    (r) => r && r.is_active !== false && inScopeWallet(r.wallet_id),
  );

  const selectedStart = formatYmd(safeSelectedYear, safeSelectedMonth, 1);
  const selectedEnd = formatYmd(
    safeSelectedYear,
    safeSelectedMonth,
    daysInMonth(safeSelectedYear, safeSelectedMonth),
  );

  let selectedPostedInflowCents = 0;
  let allTimePostedInflowCents = 0;
  for (const inc of scopedIncome) {
    const amtCents = toCents(inc.amount);
    allTimePostedInflowCents += amtCents;
    const d = String(inc.income_date || '').slice(0, 10);
    if (d >= selectedStart && d <= selectedEnd) {
      selectedPostedInflowCents += amtCents;
    }
  }

  let selectedPostedOutflowCents = 0;
  let allTimePostedOutflowCents = 0;
  for (const exp of scopedExpenses) {
    const amtCents = toCents(exp.amount);
    allTimePostedOutflowCents += amtCents;
    const d = String(exp.expense_date || '').slice(0, 10);
    if (d >= selectedStart && d <= selectedEnd) {
      selectedPostedOutflowCents += amtCents;
    }
  }

  const selectedUnposted = computeUnpostedRecurringForMonth(
    scopedIncome,
    scopedExpenses,
    scopedRecurring,
    safeSelectedYear,
    safeSelectedMonth,
  );
  const currentMonthUnposted =
    safeSelectedYear === safeNowYear && safeSelectedMonth === safeNowMonth
      ? selectedUnposted
      : computeUnpostedRecurringForMonth(
          scopedIncome,
          scopedExpenses,
          scopedRecurring,
          safeNowYear,
          safeNowMonth,
        );

  return {
    thisMonth: buildCashOnHandPeriod(
      selectedPostedInflowCents,
      selectedPostedOutflowCents,
      selectedUnposted.unpostedRecurringInflowCents,
      selectedUnposted.unpostedRecurringOutflowCents,
    ),
    allTime: buildCashOnHandPeriod(
      allTimePostedInflowCents,
      allTimePostedOutflowCents,
      currentMonthUnposted.unpostedRecurringInflowCents,
      currentMonthUnposted.unpostedRecurringOutflowCents,
    ),
  };
}

// =====================================================================
// v2.5 Core Math: Credit Card Statements, Installments, Month Closeout,
// and Bill Reminders (zero pacing warnings)
// =====================================================================

function diffDaysYmd(fromYmd, toYmd) {
  const a = parseYmd(fromYmd);
  const b = parseYmd(toYmd);
  if (!a || !b) return null;
  const msA = Date.UTC(a.year, a.month - 1, a.day);
  const msB = Date.UTC(b.year, b.month - 1, b.day);
  return Math.round((msB - msA) / 86400000);
}

function rollWeekendToMondayYmd(ymd) {
  const p = parseYmd(ymd);
  if (!p) return ymd;
  const dow = new Date(Date.UTC(p.year, p.month - 1, p.day)).getUTCDay();
  if (dow === 6) return addDaysYmd(ymd, 2); // Saturday -> Monday
  if (dow === 0) return addDaysYmd(ymd, 1); // Sunday -> Monday
  return ymd;
}

/**
 * Computes a single credit card statement cycle for `(statementYear, statementMonth 1..12)`.
 *
 * Coverage:
 * - Cutoff date = clamped `statement_cutoff_day` in `(statementYear, statementMonth)`
 * - Coverage start = day after previous month's clamped `statement_cutoff_day`
 *
 * Due date resolution priority:
 * 1. `statement_due_overrides[YYYY-MM].due_date` (`isDueEstimated = Boolean(override.estimated)`)
 * 2. `due_days_after_cutoff`: `cutoff + due_days_after_cutoff`, rolled forward to Monday if Sat/Sun (`isDueEstimated = true`)
 * 3. `payment_due_day`: clamped day in same month if `payment_due_day > cutoffDay` else next month (`isDueEstimated = true`)
 */
export function computeCreditCardStatement({
  card,
  statementYear,
  statementMonth,
  expenses = [],
  todayYmd = todayLocalYmd(),
}) {
  const safeYear = Number(statementYear);
  const safeMonth = Math.min(12, Math.max(1, Number(statementMonth)));
  const statementKey = `${String(safeYear).padStart(4, '0')}-${String(safeMonth).padStart(2, '0')}`;
  const label = `${SHORT_MONTH_NAMES[safeMonth - 1]} ${safeYear}`;

  const today = parseYmd(todayYmd) || parseYmd(todayLocalYmd());
  const todayStr = formatYmd(today.year, today.month, today.day);

  const rawCutoff = card?.statement_cutoff_day;
  const cutoffSetting =
    rawCutoff !== null && rawCutoff !== undefined && rawCutoff !== ''
      ? Math.floor(Number(rawCutoff))
      : NaN;

  if (!Number.isInteger(cutoffSetting) || cutoffSetting < 1 || cutoffSetting > 31) {
    return {
      cardId: card?.id ?? null,
      cardLabel: card?.label ?? '',
      statementYear: safeYear,
      statementMonth: safeMonth,
      statementKey,
      label,
      hasBillingCycle: false,
      cutoffDay: null,
      coverageStartYmd: null,
      cutoffYmd: null,
      dueDateYmd: null,
      isDueEstimated: false,
      isPaid: false,
      status: 'unconfigured',
      daysUntilCutoff: null,
      daysUntilDue: null,
      totalAmount: 0,
      transactionCount: 0,
      transactions: [],
      override: null,
    };
  }

  const cutoffDay = Math.min(cutoffSetting, daysInMonth(safeYear, safeMonth));
  const cutoffYmd = formatYmd(safeYear, safeMonth, cutoffDay);

  const prevYear = safeMonth === 1 ? safeYear - 1 : safeYear;
  const prevMonth = safeMonth === 1 ? 12 : safeMonth - 1;
  const prevCutoffDay = Math.min(cutoffSetting, daysInMonth(prevYear, prevMonth));
  const prevCutoffYmd = formatYmd(prevYear, prevMonth, prevCutoffDay);
  const coverageStartYmd = addDaysYmd(prevCutoffYmd, 1);

  const overrides =
    card?.statement_due_overrides &&
    typeof card.statement_due_overrides === 'object' &&
    !Array.isArray(card.statement_due_overrides)
      ? card.statement_due_overrides
      : {};
  const override = overrides[statementKey] && typeof overrides[statementKey] === 'object'
    ? overrides[statementKey]
    : null;

  let dueDateYmd = null;
  let isDueEstimated = false;

  if (override?.due_date && parseYmd(override.due_date)) {
    dueDateYmd = String(override.due_date).slice(0, 10);
    isDueEstimated = Boolean(override.estimated);
  } else {
    const rawDueDays = card?.due_days_after_cutoff;
    const dueDaysAfterCutoff =
      rawDueDays !== null && rawDueDays !== undefined && rawDueDays !== ''
        ? Math.floor(Number(rawDueDays))
        : NaN;

    const rawPayDueDay = card?.payment_due_day;
    const paymentDueDay =
      rawPayDueDay !== null && rawPayDueDay !== undefined && rawPayDueDay !== ''
        ? Math.floor(Number(rawPayDueDay))
        : NaN;

    if (Number.isInteger(dueDaysAfterCutoff) && dueDaysAfterCutoff >= 1 && dueDaysAfterCutoff <= 60) {
      dueDateYmd = rollWeekendToMondayYmd(addDaysYmd(cutoffYmd, dueDaysAfterCutoff));
      isDueEstimated = true;
    } else if (Number.isInteger(paymentDueDay) && paymentDueDay >= 1 && paymentDueDay <= 31) {
      const sameMonth = paymentDueDay > cutoffDay;
      const dueYear = sameMonth ? safeYear : safeMonth === 12 ? safeYear + 1 : safeYear;
      const dueMonth = sameMonth ? safeMonth : safeMonth === 12 ? 1 : safeMonth + 1;
      const clampedDueDay = Math.min(paymentDueDay, daysInMonth(dueYear, dueMonth));
      dueDateYmd = formatYmd(dueYear, dueMonth, clampedDueDay);
      isDueEstimated = true;
    }
  }

  const isPaid = Boolean(override?.paid);
  let status = 'open_cycle';
  if (isPaid) {
    status = 'paid';
  } else if (dueDateYmd && todayStr > dueDateYmd) {
    status = 'overdue';
  } else if (todayStr > cutoffYmd) {
    status = 'statement_closed';
  }

  const transactions = (expenses || [])
    .filter((exp) => {
      if (!exp || exp.payment_method_id !== card?.id) return false;
      const d = String(exp.expense_date || '').slice(0, 10);
      return d >= coverageStartYmd && d <= cutoffYmd;
    })
    .sort((a, b) => {
      const da = String(a.expense_date || '').slice(0, 10);
      const db = String(b.expense_date || '').slice(0, 10);
      if (db !== da) return db.localeCompare(da);
      return String(a.id || '').localeCompare(String(b.id || ''));
    });

  const totalAmountCents = transactions.reduce((sum, exp) => sum + toCents(exp.amount), 0);

  return {
    cardId: card?.id ?? null,
    cardLabel: card?.label ?? '',
    statementYear: safeYear,
    statementMonth: safeMonth,
    statementKey,
    label,
    hasBillingCycle: true,
    cutoffDay,
    coverageStartYmd,
    cutoffYmd,
    dueDateYmd,
    isDueEstimated,
    isPaid,
    status,
    daysUntilCutoff: diffDaysYmd(todayStr, cutoffYmd),
    daysUntilDue: dueDateYmd ? diffDaysYmd(todayStr, dueDateYmd) : null,
    totalAmount: fromCents(totalAmountCents),
    transactionCount: transactions.length,
    transactions,
    override,
  };
}

/**
 * Lists credit card statements around `(anchorYear, anchorMonth)` from `-monthsBack` to `+monthsForward`.
 */
export function listCreditCardStatements({
  card,
  anchorYear,
  anchorMonth,
  expenses = [],
  todayYmd = todayLocalYmd(),
  monthsBack = 2,
  monthsForward = 1,
}) {
  const today = parseYmd(todayYmd) || parseYmd(todayLocalYmd());
  const baseYear = anchorYear != null ? Number(anchorYear) : today.year;
  const baseMonth =
    anchorMonth != null ? Math.min(12, Math.max(1, Number(anchorMonth))) : today.month;

  const safeBack = Math.max(0, Math.floor(Number(monthsBack) || 0));
  const safeForward = Math.max(0, Math.floor(Number(monthsForward) || 0));
  const baseTotalMonths = baseYear * 12 + (baseMonth - 1);

  const results = [];
  for (let offset = -safeBack; offset <= safeForward; offset++) {
    const tm = baseTotalMonths + offset;
    const y = Math.floor(tm / 12);
    const m = (tm % 12) + 1;
    results.push(
      computeCreditCardStatement({
        card,
        statementYear: y,
        statementMonth: m,
        expenses,
        todayYmd,
      }),
    );
  }
  return results;
}

const INSTALLMENT_SUFFIX_RE = /^(.*?)\s*\((\d+)\/(\d+)\)\s*$/;

function parseInstallmentDescription(description) {
  const raw = String(description || '').trim();
  const match = raw.match(INSTALLMENT_SUFFIX_RE);
  if (!match) return null;
  const index = Number(match[2]);
  const total = Number(match[3]);
  if (
    !Number.isInteger(index) ||
    !Number.isInteger(total) ||
    total < 2 ||
    index < 1 ||
    index > total
  ) {
    return null;
  }
  return {
    title: match[1].trim() || 'Installment',
    index,
    total,
  };
}

function stripInstallmentSuffix(description) {
  const parsed = parseInstallmentDescription(description);
  if (parsed) return parsed.title;
  return String(description || '').trim() || 'Installment';
}

function buildInstallmentPlanSummary({ groupId, rawItems, isLegacyGroup, todayStr }) {
  const sortedItems = [...rawItems].sort((a, b) => {
    const idxA =
      a.installment_index != null
        ? Number(a.installment_index)
        : (parseInstallmentDescription(a.description)?.index ?? Number.POSITIVE_INFINITY);
    const idxB =
      b.installment_index != null
        ? Number(b.installment_index)
        : (parseInstallmentDescription(b.description)?.index ?? Number.POSITIVE_INFINITY);
    if (idxA !== idxB) return idxA - idxB;
    const dateA = String(a.expense_date || '').slice(0, 10);
    const dateB = String(b.expense_date || '').slice(0, 10);
    if (dateA !== dateB) return dateA.localeCompare(dateB);
    return String(a.id || '').localeCompare(String(b.id || ''));
  });

  const first = sortedItems[0];
  const parsedFirst = parseInstallmentDescription(first.description);
  const title = stripInstallmentSuffix(first.description);

  const explicitTotalItem = sortedItems.find(
    (e) => Number.isInteger(Number(e.installment_total)) && Number(e.installment_total) >= 2,
  );
  const totalMonths = explicitTotalItem
    ? Math.max(sortedItems.length, Number(explicitTotalItem.installment_total))
    : parsedFirst
      ? Math.max(sortedItems.length, parsedFirst.total)
      : sortedItems.length;

  const paidItems = [];
  const unpaidItems = [];
  for (const item of sortedItems) {
    const d = String(item.expense_date || '').slice(0, 10);
    if (d && d <= todayStr) {
      paidItems.push(item);
    } else {
      unpaidItems.push(item);
    }
  }

  const paidCount = paidItems.length;
  const remainingCount = unpaidItems.length;
  const totalAmountCents = sortedItems.reduce((sum, e) => sum + toCents(e.amount), 0);
  const remainingBalanceCents = unpaidItems.reduce((sum, e) => sum + toCents(e.amount), 0);
  const monthlyAmountCents = toCents((unpaidItems[0] || first).amount);

  return {
    groupId,
    title,
    totalMonths,
    paidCount,
    remainingCount,
    monthlyAmount: fromCents(monthlyAmountCents),
    totalAmount: fromCents(totalAmountCents),
    remainingBalance: fromCents(remainingBalanceCents),
    nextDueDate:
      unpaidItems.length > 0 ? String(unpaidItems[0].expense_date || '').slice(0, 10) : null,
    endDate:
      sortedItems.length > 0
        ? String(sortedItems[sortedItems.length - 1].expense_date || '').slice(0, 10)
        : null,
    paymentMethodId: first.payment_method_id ?? null,
    categoryId: first.category_id ?? null,
    walletId: first.wallet_id ?? null,
    items: sortedItems,
    isCompleted: remainingCount === 0,
    isLegacyGroup,
  };
}

/**
 * Groups expenses into installment plans.
 * - Primary grouping: explicit `installment_group_id`.
 * - Legacy fallback: rows lacking `installment_group_id` sharing `(wallet_id, category_id, payment_method_id, amount)`
 *   whose descriptions end with ` (k/N)` and whose dates advance monthly (at least 2 distinct monthly installments).
 */
export function computeInstallmentPlans(allExpenses = [], todayYmd = todayLocalYmd()) {
  const today = parseYmd(todayYmd) || parseYmd(todayLocalYmd());
  const todayStr = formatYmd(today.year, today.month, today.day);

  const explicitGroups = new Map();
  const legacyBuckets = new Map();

  for (const exp of allExpenses || []) {
    if (!exp) continue;
    const gid = exp.installment_group_id;
    if (gid) {
      const key = String(gid);
      if (!explicitGroups.has(key)) explicitGroups.set(key, []);
      explicitGroups.get(key).push(exp);
      continue;
    }

    const parsedDesc = parseInstallmentDescription(exp.description);
    const parsedDate = parseYmd(exp.expense_date);
    if (!parsedDesc || !parsedDate) continue;

    // Monthly progression invariant: (year * 12 + (month - 1)) - (index - 1) is constant across a monthly plan
    const impliedStartMonthNum =
      parsedDate.year * 12 + (parsedDate.month - 1) - (parsedDesc.index - 1);
    const bucketKey = [
      exp.wallet_id ?? '',
      exp.category_id ?? '',
      exp.payment_method_id ?? '',
      toCents(exp.amount),
      parsedDesc.title.toLowerCase(),
      parsedDesc.total,
      impliedStartMonthNum,
    ].join('|');

    if (!legacyBuckets.has(bucketKey)) {
      legacyBuckets.set(bucketKey, []);
    }
    legacyBuckets.get(bucketKey).push({ exp, parsedDesc, parsedDate });
  }

  const plans = [];

  for (const [groupId, items] of explicitGroups.entries()) {
    plans.push(
      buildInstallmentPlanSummary({
        groupId,
        rawItems: items,
        isLegacyGroup: false,
        todayStr,
      }),
    );
  }

  for (const [bucketKey, entries] of legacyBuckets.entries()) {
    if (entries.length < 2) continue;
    const distinctIndices = new Set(entries.map((e) => e.parsedDesc.index));
    const distinctMonths = new Set(
      entries.map((e) => `${e.parsedDate.year}-${String(e.parsedDate.month).padStart(2, '0')}`),
    );
    if (distinctIndices.size < 2 || distinctMonths.size < 2) continue;

    plans.push(
      buildInstallmentPlanSummary({
        groupId: `legacy:${bucketKey}`,
        rawItems: entries.map((e) => e.exp),
        isLegacyGroup: true,
        todayStr,
      }),
    );
  }

  plans.sort((a, b) => {
    if (a.isCompleted !== b.isCompleted) return a.isCompleted ? 1 : -1;
    if (!a.isCompleted) {
      const da = a.nextDueDate || '9999-12-31';
      const db = b.nextDueDate || '9999-12-31';
      if (da !== db) return da.localeCompare(db);
    } else {
      const ea = a.endDate || '';
      const eb = b.endDate || '';
      if (eb !== ea) return eb.localeCompare(ea);
    }
    return a.title.localeCompare(b.title);
  });

  const activePlans = plans.filter((p) => !p.isCompleted);
  const completedPlans = plans.filter((p) => p.isCompleted);

  const totalMonthlyCommitmentCents = activePlans.reduce(
    (sum, p) => sum + toCents(p.monthlyAmount),
    0,
  );
  const totalRemainingBalanceCents = activePlans.reduce(
    (sum, p) => sum + toCents(p.remainingBalance),
    0,
  );

  return {
    plans,
    activePlans,
    completedPlans,
    activeCount: activePlans.length,
    totalMonthlyCommitment: fromCents(totalMonthlyCommitmentCents),
    totalRemainingBalance: fromCents(totalRemainingBalanceCents),
  };
}

function computePlanTotalSpentCents(plan) {
  if (!plan) return 0;
  const variableActualCents = (plan.variableBills || []).reduce(
    (sum, vb) => sum + toCents(vb.actual),
    0,
  );
  return (
    toCents(plan.postedEssentialExpenses) +
    variableActualCents +
    toCents(plan.grocerySpent) +
    toCents(plan.utilitiesSpent) +
    toCents(plan.postedNonEssentialExpenses) +
    toCents(plan.monthEmergencyFundSpent) +
    toCents(plan.monthSinkingFundSpent)
  );
}

/**
 * Computes the Month-End Closeout Wizard summary from a computed budget plan (and optional previous month plan).
 */
export function computeMonthCloseoutSummary({
  plan,
  prevPlan = null,
  bucketTransfers = [],
  todayYmd = todayLocalYmd(),
}) {
  const today = parseYmd(todayYmd) || parseYmd(todayLocalYmd());
  const todayStr = formatYmd(today.year, today.month, today.day);

  const unsettledVariableBills = (plan?.variableBills || []).filter((b) => !b.isSettled);

  // Determine already-locked monthly EF plan amount
  let lockedEfCents = toCents(plan?.monthEfLockedFromPlan);
  if (
    plan?.monthEfLockedFromPlan == null &&
    Array.isArray(bucketTransfers) &&
    bucketTransfers.length > 0 &&
    plan?.year &&
    plan?.month
  ) {
    const monthStart = formatYmd(plan.year, plan.month, 1);
    const monthEnd = formatYmd(plan.year, plan.month, daysInMonth(plan.year, plan.month));
    lockedEfCents = bucketTransfers.reduce((sum, t) => {
      if (!t) return sum;
      const d = String(t.transfer_date ?? t.transferDate ?? '').slice(0, 10);
      const fromBucket = String(t.from_bucket ?? t.fromBucket ?? '').trim().toLowerCase();
      const toBucket = String(t.to_bucket ?? t.toBucket ?? '').trim().toLowerCase();
      if (
        d >= monthStart &&
        d <= monthEnd &&
        fromBucket === 'monthly_ef_plan' &&
        toBucket === 'emergency'
      ) {
        return sum + Math.max(0, toCents(t.amount));
      }
      return sum;
    }, 0);
  }

  const projectedEfRemainingCents =
    plan?.monthEmergencyPlanRemaining != null && plan?.monthEfLockedFromPlan != null
      ? Math.max(0, toCents(plan.monthEmergencyPlanRemaining))
      : Math.max(0, toCents(plan?.emergencyAllocation) - lockedEfCents);

  const groceryLeftoverCents = Math.max(0, toCents(plan?.groceryRemaining));
  const utilitiesLeftoverCents = plan?.utilitiesBudgetActive
    ? Math.max(0, toCents(plan?.utilitiesRemaining))
    : 0;
  const wantsLeftoverCents = Math.max(0, toCents(plan?.wantsLeftMonth));
  const sweepableTotalCents = groceryLeftoverCents + utilitiesLeftoverCents + wantsLeftoverCents;

  const incomeCents = toCents(plan?.plannedIncome);
  const spentCents = computePlanTotalSpentCents(plan);
  const savedCents =
    toCents(plan?.emergencyAllocation) +
    toCents(plan?.sinkingFundMonthly) +
    toCents(plan?.monthDirectEmergencyIncome) +
    toCents(plan?.monthDirectSinkingIncome) +
    toCents(plan?.savedForNextMonth);
  const wantsLeftCents = toCents(plan?.wantsLeftMonth);

  const prevSpentDelta =
    prevPlan != null ? fromCents(spentCents - computePlanTotalSpentCents(prevPlan)) : null;

  return {
    year: plan?.year ?? null,
    month: plan?.month ?? null,
    todayYmd: todayStr,
    unsettledVariableBills,
    unsettledVariableBillCount: unsettledVariableBills.length,
    projectedEfRemaining: fromCents(projectedEfRemainingCents),
    sweepableLeftovers: {
      grocery: fromCents(groceryLeftoverCents),
      utilities: fromCents(utilitiesLeftoverCents),
      wants: fromCents(wantsLeftoverCents),
      total: fromCents(sweepableTotalCents),
    },
    scorecard: {
      income: fromCents(incomeCents),
      spent: fromCents(spentCents),
      saved: fromCents(savedCents),
      wantsLeft: fromCents(wantsLeftCents),
      prevSpentDelta,
    },
    isReadyToClose: unsettledVariableBills.length === 0 && projectedEfRemainingCents === 0,
  };
}

/**
 * Computes upcoming bill reminders ONLY (zero pacing warnings):
 * 1. Upcoming active recurring expenses within `[todayYmd, todayYmd + leadDays]` not yet logged
 * 2. Active unsettled variable bills due within `[monthStart, todayYmd + leadDays]`
 * 3. Unlogged flexible monthly expenses (near end of month or when `includeFlexible` is true)
 * 4. Unpaid credit card statements whose `dueDateYmd` falls within `[todayYmd, todayYmd + leadDays]`
 */
export function computeUpcomingBillReminders({
  recurring = [],
  paymentMethods = [],
  monthExpenses = [],
  allExpenses = null,
  variableBillMonths = [],
  debts = [],
  todayYmd = todayLocalYmd(),
  leadDays = 2,
  includeFlexible = false,
}) {
  const today = parseYmd(todayYmd) || parseYmd(todayLocalYmd());
  const todayStr = formatYmd(today.year, today.month, today.day);
  const safeLeadDays = Math.max(0, Math.floor(Number(leadDays) || 0));
  const windowEndYmd = addDaysYmd(todayStr, safeLeadDays);
  const windowEnd = parseYmd(windowEndYmd) || today;

  const maxDayThisMonth = daysInMonth(today.year, today.month);
  const monthStart = formatYmd(today.year, today.month, 1);
  const monthEnd = formatYmd(today.year, today.month, maxDayThisMonth);
  const daysLeftInMonth = maxDayThisMonth - today.day;

  const expensePool = allExpenses != null ? allExpenses : monthExpenses || [];
  const currentMonthExpenses = (monthExpenses || []).filter((e) => {
    const d = String(e?.expense_date || '').slice(0, 10);
    return d >= monthStart && d <= monthEnd;
  });

  const settledVariableBillIds = new Set(
    (variableBillMonths || [])
      .filter(
        (vbm) =>
          vbm &&
          Boolean(vbm.is_settled) &&
          Number(vbm.year) === today.year &&
          Number(vbm.month) === today.month,
      )
      .map((vbm) => vbm.recurring_id),
  );

  const reminders = [];
  const activeExpenseRules = (recurring || []).filter(
    (r) => r && r.is_active !== false && String(r.type || 'expense').toLowerCase() === 'expense',
  );
  const activeVariableBills = activeExpenseRules.filter((r) => Boolean(r.is_variable_bill));

  // Months overlapped by [todayStr, windowEndYmd]
  const targetMonths = [{ year: today.year, month: today.month }];
  if (windowEnd.year !== today.year || windowEnd.month !== today.month) {
    targetMonths.push({ year: windowEnd.year, month: windowEnd.month });
  }

  for (const rule of activeExpenseRules) {
    const freq = String(rule.frequency_type || 'monthly').toLowerCase();
    const title = rule.description || rule.categories?.name || 'Recurring Bill';

    // 2. Variable bills (unsettled & due)
    if (rule.is_variable_bill) {
      if (settledVariableBillIds.has(rule.id)) continue;

      const occurrences =
        freq === 'flexible_monthly'
          ? []
          : getRecurringOccurrencesInMonth(rule, today.year, today.month);
      const isFlexibleDue =
        freq === 'flexible_monthly' &&
        isRecurringStartedForMonth(rule, today.year, today.month) &&
        !isRecurringEndedForMonth(rule, today.year, today.month);
      const isScheduledDue = freq !== 'flexible_monthly' && occurrences.length > 0;
      const isDueThisMonth = isFlexibleDue || isScheduledDue;
      if (!isDueThisMonth) continue;

      const dueDateYmd = occurrences[0] || monthEnd;
      if (dueDateYmd > windowEndYmd) continue;

      const matched = currentMonthExpenses.filter((e) => {
        if (isEmergencyFundExpense(e) || isSinkingFundExpense(e)) return false;
        if (e.variable_bill_id === rule.id || e.recurring_id === rule.id) return true;
        if (e.category_id && !e.variable_bill_id && !e.recurring_id) {
          return resolveUniqueVariableBillForCategory(e.category_id, activeVariableBills)?.id === rule.id;
        }
        return false;
      });
      const loggedCents = matched.reduce((sum, e) => sum + toCents(e.amount), 0);

      reminders.push({
        id: `variable-${rule.id}-${today.year}-${String(today.month).padStart(2, '0')}`,
        kind: 'variable_bill',
        title,
        amount: fromCents(toCents(rule.amount)),
        loggedAmount: fromCents(loggedCents),
        dueDateYmd,
        daysUntilDue: diffDaysYmd(todayStr, dueDateYmd),
        isOverdue: dueDateYmd < todayStr,
        ruleId: rule.id,
        categoryId: rule.category_id ?? null,
        paymentMethodId: rule.payment_method_id ?? null,
      });
      continue;
    }

    // 3. Flexible monthly expenses not yet logged this month
    if (freq === 'flexible_monthly') {
      if (
        !isRecurringStartedForMonth(rule, today.year, today.month) ||
        isRecurringEndedForMonth(rule, today.year, today.month)
      ) {
        continue;
      }
      const alreadyLogged = expensePool.some(
        (e) =>
          !isEmergencyFundExpense(e) &&
          !isSinkingFundExpense(e) &&
          (e.recurring_id === rule.id || e.variable_bill_id === rule.id) &&
          matchesFlexibleRowInMonth(e, 'expense_date', monthStart, monthEnd),
      );
      if (alreadyLogged) continue;

      const nearEndOfMonth = daysLeftInMonth <= Math.max(5, safeLeadDays);
      if (!includeFlexible && !nearEndOfMonth) continue;

      reminders.push({
        id: `flexible-${rule.id}-${today.year}-${String(today.month).padStart(2, '0')}`,
        kind: 'flexible_expense',
        title,
        amount: fromCents(toCents(rule.amount)),
        dueDateYmd: monthEnd,
        daysUntilDue: daysLeftInMonth,
        isOverdue: false,
        ruleId: rule.id,
        categoryId: rule.category_id ?? null,
        paymentMethodId: rule.payment_method_id ?? null,
      });
      continue;
    }

    // 1. Scheduled recurring expenses within [todayStr, windowEndYmd] not yet logged
    for (const tm of targetMonths) {
      const occurrences = getRecurringOccurrencesInMonth(rule, tm.year, tm.month);
      if (!occurrences.length) continue;

      const tmStart = formatYmd(tm.year, tm.month, 1);
      const tmEnd = formatYmd(tm.year, tm.month, daysInMonth(tm.year, tm.month));
      const remaining = getRemainingRecurringOccurrences(
        rule,
        occurrences,
        expensePool,
        tmStart,
        tmEnd,
        'expense_date',
        (e) =>
          !isEmergencyFundExpense(e) &&
          !isSinkingFundExpense(e) &&
          (e.recurring_id === rule.id || matchesRecurringExpenseRow(e, rule)),
      );
      for (const occYmd of remaining) {
        if (occYmd < todayStr || occYmd > windowEndYmd) continue;
        reminders.push({
          id: `recurring-${rule.id}-${occYmd}`,
          kind: 'recurring_expense',
          title,
          amount: fromCents(toCents(rule.amount)),
          dueDateYmd: occYmd,
          daysUntilDue: diffDaysYmd(todayStr, occYmd),
          isOverdue: false,
          ruleId: rule.id,
          categoryId: rule.category_id ?? null,
          paymentMethodId: rule.payment_method_id ?? null,
        });
      }
    }
  }

  // 4. Unpaid credit card statements due within [todayStr, windowEndYmd]
  const seenStatementKeys = new Set();
  for (const pm of paymentMethods || []) {
    if (!pm || String(pm.type || '').toLowerCase() !== 'credit') continue;
    if (pm.statement_cutoff_day == null) continue;

    const statements = listCreditCardStatements({
      card: pm,
      anchorYear: today.year,
      anchorMonth: today.month,
      expenses: expensePool,
      todayYmd: todayStr,
      monthsBack: 2,
      monthsForward: 1,
    });

    for (const stmt of statements) {
      if (!stmt.hasBillingCycle || stmt.isPaid || !stmt.dueDateYmd) continue;
      if (stmt.dueDateYmd < todayStr || stmt.dueDateYmd > windowEndYmd) continue;
      const dedupKey = `${pm.id}|${stmt.statementKey}`;
      if (seenStatementKeys.has(dedupKey)) continue;
      seenStatementKeys.add(dedupKey);

      reminders.push({
        id: `cc-due-${pm.id}-${stmt.statementKey}`,
        kind: 'credit_card_due',
        title: `${pm.label} Statement (${stmt.label})`,
        amount: stmt.totalAmount,
        dueDateYmd: stmt.dueDateYmd,
        daysUntilDue: stmt.daysUntilDue,
        isOverdue: false,
        cardId: pm.id,
        statementKey: stmt.statementKey,
        isDueEstimated: stmt.isDueEstimated,
      });
    }
  }

  // 5. Open/partial debts with due dates overdue or within [todayStr, windowEndYmd]
  for (const debt of debts || []) {
    if (!debt || !debt.due_date) continue;
    const status = String(debt.status || '').trim().toLowerCase();
    if (status !== 'open' && status !== 'partial') continue;
    const remainingCents = Math.max(0, toCents(debt.amount) - toCents(debt.paid_amount));
    if (remainingCents <= 0) continue;
    const dueDateYmd = String(debt.due_date).slice(0, 10);
    if (!parseYmd(dueDateYmd)) continue;
    if (dueDateYmd > windowEndYmd) continue;

    const baseName = debt.borrower_name || debt.description || 'Debt';
    const hasExplicitDirection =
      debt.direction !== undefined &&
      debt.direction !== null &&
      String(debt.direction).trim() !== '';

    if (!hasExplicitDirection) {
      reminders.push({
        id: `debt:${debt.id}:${dueDateYmd}`,
        kind: 'debt_due',
        title: baseName,
        amount: fromCents(remainingCents),
        dueDateYmd,
        daysUntilDue: diffDaysYmd(todayStr, dueDateYmd),
        isOverdue: dueDateYmd < todayStr,
        debtId: debt.id,
      });
      continue;
    }

    const direction =
      String(debt.direction).trim().toLowerCase() === 'i_owe' ? 'i_owe' : 'owed_to_me';
    const isIOwe = direction === 'i_owe';
    const directionLabel = isIOwe ? 'You owe' : 'Owed to you';

    reminders.push({
      id: `debt:${debt.id}:${dueDateYmd}`,
      kind: 'debt_due',
      title: isIOwe ? `You owe ${baseName}` : `${baseName} (Owed to you)`,
      subtitle: directionLabel,
      badge: directionLabel,
      direction,
      amount: fromCents(remainingCents),
      dueDateYmd,
      daysUntilDue: diffDaysYmd(todayStr, dueDateYmd),
      isOverdue: dueDateYmd < todayStr,
      debtId: debt.id,
    });
  }

  reminders.sort((a, b) => {
    const da = a.dueDateYmd || '9999-12-31';
    const db = b.dueDateYmd || '9999-12-31';
    if (da !== db) return da.localeCompare(db);
    if (a.kind !== b.kind) return a.kind.localeCompare(b.kind);
    return a.title.localeCompare(b.title);
  });

  return reminders;
}

// =====================================================================
// v2.7 Core Math: Clean Baseline Budget Forecast
// =====================================================================

function resolveBudgetSettingCents(rawVal, defaultVal) {
  const num =
    rawVal !== undefined && rawVal !== null && rawVal !== '' ? Number(rawVal) : Number(defaultVal);
  const safe = Number.isFinite(num) ? Math.max(0, num) : Number(defaultVal);
  return toCents(safe);
}

/**
 * Computes a clean baseline forward-looking monthly budget forecast.
 * Strictly models recurring foundation + budget caps + simulated sinking funds + EF accumulation:
 * NO overages, NO prior-month auto-sweeps, NO ad-hoc expenses, NO one-off bucket transfers, NO windfall income.
 */
export function computeBudgetForecast({
  startYear,
  startMonth,
  monthsCount = 12,
  currentYear,
  currentMonth,
  recurring = [],
  budgetSettings = DEFAULT_BUDGET_SETTINGS,
  sinkingFunds = [],
  allIncome = [],
  allExpenses = [],
  bucketTransfers = [],
  startingEfBalance = null,
  visibleWalletIds = null,
} = {}) {
  const now = new Date();
  const safeCurrentYear = Number(currentYear ?? now.getFullYear());
  const safeCurrentMonth = Math.min(12, Math.max(1, Number(currentMonth ?? now.getMonth() + 1)));
  const defaultNextTotal = safeCurrentYear * 12 + (safeCurrentMonth - 1) + 1;
  const safeStartYear = Number(startYear ?? Math.floor(defaultNextTotal / 12));
  const safeStartMonth = Math.min(
    12,
    Math.max(1, Number(startMonth ?? (defaultNextTotal % 12) + 1)),
  );
  const safeMonthsCount = Math.max(1, Math.floor(Number(monthsCount) || 12));

  const walletSet =
    visibleWalletIds instanceof Set && visibleWalletIds.size > 0
      ? visibleWalletIds
      : Array.isArray(visibleWalletIds) && visibleWalletIds.length > 0
        ? new Set(visibleWalletIds)
        : null;
  const inScopeWallet = (wId) => !walletSet || walletSet.has(wId);

  const activeRecurring = (recurring || []).filter(
    (r) => r && r.is_active !== false && inScopeWallet(r.wallet_id),
  );
  const scopedAllIncome = (allIncome || []).filter((i) => i && inScopeWallet(i.wallet_id));
  const scopedAllExpenses = (allExpenses || []).filter((e) => e && inScopeWallet(e.wallet_id));

  const existingSinkingFundIds = new Set(
    (sinkingFunds || []).map((f) => f?.id).filter(Boolean),
  );

  let allTimeDirectEmergencyIncomeCents = 0;
  const allTimeDirectSinkingByFundCents = new Map();
  for (const inc of scopedAllIncome) {
    const amountCents = toCents(inc.amount);
    const alloc = resolveIncomeAllocation(inc);
    if (alloc === 'emergency') {
      allTimeDirectEmergencyIncomeCents += amountCents;
    } else if (alloc === 'sinking') {
      const fundId = inc.sinking_fund_id ?? inc.sinkingFundId ?? null;
      if (fundId && existingSinkingFundIds.has(fundId)) {
        allTimeDirectSinkingByFundCents.set(
          fundId,
          (allTimeDirectSinkingByFundCents.get(fundId) || 0) + amountCents,
        );
      }
    } else if (alloc === 'split') {
      const split = normalizeAllocationSplits(
        inc.allocation_splits ?? inc.allocationSplits,
        amountCents,
      );
      if (split.emergencyCents > 0) {
        allTimeDirectEmergencyIncomeCents += split.emergencyCents;
      }
      const splitFundId = split.sinkingFundId ?? inc.sinking_fund_id ?? inc.sinkingFundId ?? null;
      if (split.sinkingCents > 0 && splitFundId && existingSinkingFundIds.has(splitFundId)) {
        allTimeDirectSinkingByFundCents.set(
          splitFundId,
          (allTimeDirectSinkingByFundCents.get(splitFundId) || 0) + split.sinkingCents,
        );
      }
    }
  }

  let allTimeEfNetTransferCents = 0;
  const allTimeSinkingTransferNetByFundCents = new Map();
  for (const t of bucketTransfers || []) {
    if (!t) continue;
    const rawDate = t.transfer_date ?? t.transferDate ?? '';
    if (!isOnOrAfterLedgerStart(rawDate)) continue;
    const amountCents = Math.max(0, toCents(t.amount));
    if (amountCents <= 0) continue;

    const fromBucket = String(t.from_bucket ?? t.fromBucket ?? '').trim().toLowerCase();
    const toBucket = String(t.to_bucket ?? t.toBucket ?? '').trim().toLowerCase();
    const fromSinkingFundId = t.from_sinking_fund_id ?? t.fromSinkingFundId ?? null;
    const toSinkingFundId = t.to_sinking_fund_id ?? t.toSinkingFundId ?? null;
    const isOrphanSinkingTransfer =
      (fromBucket === 'sinking' &&
        (!fromSinkingFundId || !existingSinkingFundIds.has(fromSinkingFundId))) ||
      (toBucket === 'sinking' &&
        (!toSinkingFundId || !existingSinkingFundIds.has(toSinkingFundId)));
    if (isOrphanSinkingTransfer) continue;

    if (toBucket === 'emergency') allTimeEfNetTransferCents += amountCents;
    if (fromBucket === 'emergency') allTimeEfNetTransferCents -= amountCents;
    if (toBucket === 'sinking' && toSinkingFundId) {
      allTimeSinkingTransferNetByFundCents.set(
        toSinkingFundId,
        (allTimeSinkingTransferNetByFundCents.get(toSinkingFundId) || 0) + amountCents,
      );
    }
    if (fromBucket === 'sinking' && fromSinkingFundId) {
      allTimeSinkingTransferNetByFundCents.set(
        fromSinkingFundId,
        (allTimeSinkingTransferNetByFundCents.get(fromSinkingFundId) || 0) - amountCents,
      );
    }
  }

  let allTimeEmergencyFundSpentCents = 0;
  const allTimeSinkingSpentByFundCents = new Map();
  for (const exp of scopedAllExpenses) {
    if (isEmergencyFundExpense(exp)) {
      allTimeEmergencyFundSpentCents += toCents(exp.amount);
    } else if (isSinkingFundExpense(exp)) {
      const fundId = exp.sinking_fund_id ?? exp.sinkingFundId ?? null;
      if (fundId && existingSinkingFundIds.has(fundId)) {
        allTimeSinkingSpentByFundCents.set(
          fundId,
          (allTimeSinkingSpentByFundCents.get(fundId) || 0) + toCents(exp.amount),
        );
      }
    }
  }

  const settings = { ...DEFAULT_BUDGET_SETTINGS, ...(budgetSettings || {}) };
  const groceryBudgetCents = resolveBudgetSettingCents(
    settings.grocery_budget,
    DEFAULT_BUDGET_SETTINGS.grocery_budget,
  );
  const utilitiesBudgetCents = resolveBudgetSettingCents(
    settings.utilities_budget,
    DEFAULT_BUDGET_SETTINGS.utilities_budget,
  );
  const emergencyMode = String(settings.emergency_mode || 'percent').toLowerCase();
  const emergencyValue = Math.max(0, Number(settings.emergency_value) || 0);

  const settledEmergencyBalanceCents =
    toCents(settings.emergency_current_balance) +
    allTimeDirectEmergencyIncomeCents +
    allTimeEfNetTransferCents -
    allTimeEmergencyFundSpentCents;
  let runningEfBalanceCents =
    startingEfBalance != null ? toCents(startingEfBalance) : settledEmergencyBalanceCents;

  const simFunds = (sinkingFunds || [])
    .filter((f) => f && f.is_active !== false)
    .map((fund) => {
      const targetCents = Math.max(0, toCents(fund.target_amount));
      const savedCents = Math.max(0, toCents(fund.saved_amount));
      const directAddedCents = allTimeDirectSinkingByFundCents.get(fund.id) || 0;
      const transferNetCents = allTimeSinkingTransferNetByFundCents.get(fund.id) || 0;
      const spentCents = allTimeSinkingSpentByFundCents.get(fund.id) || 0;
      const effectiveSavedCents = Math.max(
        0,
        savedCents + directAddedCents + transferNetCents - spentCents,
      );
      const startParsed = parseYmd(fund.start_date);
      const targetParsed = parseYmd(fund.target_date);
      const cadence = String(fund.cadence || 'one_time').trim().toLowerCase();
      const hasOverride = fund.monthly_override != null && fund.monthly_override !== '';
      const overrideCents = hasOverride ? Math.max(0, toCents(fund.monthly_override)) : 0;

      return {
        fund,
        targetCents,
        savedCents: effectiveSavedCents,
        startYm: startParsed ? startParsed.year * 12 + startParsed.month : null,
        effectiveTargetYm: targetParsed ? targetParsed.year * 12 + targetParsed.month : null,
        cadence,
        hasOverride,
        overrideCents,
      };
    });

  const stepSimulatedFund = (sim, curYm) => {
    if (sim.startYm != null && curYm < sim.startYm) {
      return { monthlySetAsideCents: 0, isNotStartedYet: true, isPastTarget: false };
    }
    if (sim.effectiveTargetYm != null && curYm > sim.effectiveTargetYm) {
      if (sim.cadence === 'semi_annual' || sim.cadence === 'annual') {
        const step = sim.cadence === 'semi_annual' ? 6 : 12;
        while (sim.effectiveTargetYm < curYm) {
          sim.effectiveTargetYm += step;
        }
        sim.savedCents = Math.max(0, sim.savedCents - sim.targetCents);
      } else {
        return { monthlySetAsideCents: 0, isNotStartedYet: false, isPastTarget: true };
      }
    }
    const remainingCents = Math.max(0, sim.targetCents - sim.savedCents);
    const monthsRemaining =
      sim.effectiveTargetYm != null ? Math.max(1, sim.effectiveTargetYm - curYm + 1) : 1;
    const monthlySetAsideCents =
      remainingCents <= 0
        ? 0
        : sim.hasOverride
          ? sim.overrideCents
          : Math.round(remainingCents / monthsRemaining);
    return { monthlySetAsideCents, isNotStartedYet: false, isPastTarget: false };
  };

  // Advance simulated sinking funds through any intervening months between currentYm and startYm
  const currentYm = safeCurrentYear * 12 + safeCurrentMonth;
  const startYm = safeStartYear * 12 + safeStartMonth;
  if (startYm > currentYm) {
    for (let ym = currentYm; ym < startYm; ym++) {
      for (const sim of simFunds) {
        const { monthlySetAsideCents } = stepSimulatedFund(sim, ym);
        sim.savedCents += monthlySetAsideCents;
      }
    }
  }

  const startTotalMonths0 = safeStartYear * 12 + (safeStartMonth - 1);
  const months = [];
  let totalWantsAllowanceCents = 0;
  let lowestWantsMonth = null;
  let lowestWantsCents = Number.POSITIVE_INFINITY;
  let deficitMonthCount = 0;

  for (let offset = 0; offset < safeMonthsCount; offset++) {
    const tm0 = startTotalMonths0 + offset;
    const mYear = Math.floor(tm0 / 12);
    const mMonth = (tm0 % 12) + 1;
    const curYm = mYear * 12 + mMonth;
    const label = `${SHORT_MONTH_NAMES[mMonth - 1]} ${mYear}`;
    const totalDays = daysInMonth(mYear, mMonth);

    let recurringIncomeCents = 0;
    let essentialCommitmentsCents = 0;
    let nonEssentialRecurringCents = 0;
    const incomeItems = [];
    const essentialItems = [];
    const wantsRecurringItems = [];

    for (const rule of activeRecurring) {
      const isIncome = String(rule.type || 'expense').toLowerCase() === 'income';
      const freq = String(rule.frequency_type || 'monthly').toLowerCase();
      const amountCents = Math.max(0, toCents(rule.amount));
      if (amountCents <= 0) continue;

      if (isIncome) {
        const count =
          freq === 'flexible_monthly'
            ? isRecurringStartedForMonth(rule, mYear, mMonth) &&
              !isRecurringEndedForMonth(rule, mYear, mMonth)
              ? 1
              : 0
            : getRecurringOccurrencesInMonth(rule, mYear, mMonth).length;
        if (count <= 0) continue;
        const totalCents = amountCents * count;
        recurringIncomeCents += totalCents;
        incomeItems.push({
          id: rule.id ?? null,
          label: rule.description || 'Recurring Income',
          amount: fromCents(totalCents),
          count,
          frequencyType: freq,
        });
      } else if (rule.is_variable_bill) {
        if (!isVariableBillDueInMonth(rule, mYear, mMonth, false)) continue;
        const catName = rule.categories?.name ?? rule.categoryName ?? null;
        const itemLabel = rule.description || catName || 'Variable Bill';
        const expClass = resolveRecurringExpenseClass(rule);
        const item = {
          id: rule.id ?? null,
          label: itemLabel,
          amount: fromCents(amountCents),
          count: 1,
          isVariableBill: true,
          frequencyType: freq,
        };
        if (expClass === 'essential') {
          essentialCommitmentsCents += amountCents;
          essentialItems.push(item);
        } else {
          nonEssentialRecurringCents += amountCents;
          wantsRecurringItems.push(item);
        }
      } else {
        const count =
          freq === 'flexible_monthly'
            ? isRecurringStartedForMonth(rule, mYear, mMonth) &&
              !isRecurringEndedForMonth(rule, mYear, mMonth)
              ? 1
              : 0
            : getRecurringOccurrencesInMonth(rule, mYear, mMonth).length;
        if (count <= 0) continue;
        const totalCents = amountCents * count;
        const catName = rule.categories?.name ?? rule.categoryName ?? null;
        const itemLabel = rule.description || catName || 'Recurring Expense';
        const expClass = resolveRecurringExpenseClass(rule);
        const item = {
          id: rule.id ?? null,
          label: itemLabel,
          amount: fromCents(totalCents),
          count,
          isVariableBill: false,
          frequencyType: freq,
        };
        if (expClass === 'essential') {
          essentialCommitmentsCents += totalCents;
          essentialItems.push(item);
        } else {
          nonEssentialRecurringCents += totalCents;
          wantsRecurringItems.push(item);
        }
      }
    }

    let sinkingFundMonthlyCents = 0;
    const sinkingItems = [];
    for (const sim of simFunds) {
      const { monthlySetAsideCents, isNotStartedYet, isPastTarget } = stepSimulatedFund(sim, curYm);
      sim.savedCents += monthlySetAsideCents;
      sinkingFundMonthlyCents += monthlySetAsideCents;
      sinkingItems.push({
        fundId: sim.fund.id ?? null,
        label: sim.fund.name,
        amount: fromCents(monthlySetAsideCents),
        isNotStartedYet,
        isPastTarget,
      });
    }

    const leftToAllocateCents =
      recurringIncomeCents -
      essentialCommitmentsCents -
      sinkingFundMonthlyCents -
      groceryBudgetCents -
      utilitiesBudgetCents;
    const positiveLeftCents = Math.max(0, leftToAllocateCents);
    const emergencyAllocationCents =
      emergencyMode === 'fixed'
        ? Math.min(positiveLeftCents, toCents(emergencyValue))
        : Math.round(positiveLeftCents * (emergencyValue / 100));

    runningEfBalanceCents += emergencyAllocationCents;

    const wantsAllowanceCents =
      leftToAllocateCents - emergencyAllocationCents - nonEssentialRecurringCents;
    const wantsAllowance = fromCents(wantsAllowanceCents);
    const wantsPerDay = wantsAllowance / totalDays;
    const wantsPerWeek = wantsAllowance / Math.max(1, totalDays / 7);
    const isDeficit = wantsAllowanceCents < 0 || leftToAllocateCents < 0;

    if (isDeficit) deficitMonthCount++;
    totalWantsAllowanceCents += wantsAllowanceCents;

    const monthEntry = {
      year: mYear,
      month: mMonth,
      label,
      recurringIncome: fromCents(recurringIncomeCents),
      essentialCommitments: fromCents(essentialCommitmentsCents),
      nonEssentialRecurring: fromCents(nonEssentialRecurringCents),
      sinkingFundMonthly: fromCents(sinkingFundMonthlyCents),
      groceryBudget: fromCents(groceryBudgetCents),
      utilitiesBudget: fromCents(utilitiesBudgetCents),
      leftToAllocate: fromCents(leftToAllocateCents),
      emergencyAllocation: fromCents(emergencyAllocationCents),
      wantsAllowance,
      wantsPerDay,
      wantsPerWeek,
      projectedEfBalance: fromCents(runningEfBalanceCents),
      isDeficit,
      incomeItems,
      essentialItems,
      sinkingItems,
      wantsRecurringItems,
    };

    if (wantsAllowanceCents < lowestWantsCents) {
      lowestWantsCents = wantsAllowanceCents;
      lowestWantsMonth = monthEntry;
    }

    months.push(monthEntry);
  }

  return {
    startYear: safeStartYear,
    startMonth: safeStartMonth,
    monthsCount: safeMonthsCount,
    months,
    averageWantsAllowance: fromCents(Math.round(totalWantsAllowanceCents / months.length)),
    lowestWantsMonth,
    deficitMonthCount,
    endingProjectedEfBalance:
      months.length > 0
        ? months[months.length - 1].projectedEfBalance
        : fromCents(runningEfBalanceCents),
  };
}

// =====================================================================
// v1.8.0 Core Math: Group Split -> Auto-Debt Engine
// =====================================================================

const VALID_SPLIT_REFUND_ALLOCATIONS = new Set([
  'emergency',
  'sinking',
  'grocery',
  'utilities',
  'wants',
]);

/**
 * Infers the default income allocation bucket for repayments of a split expense.
 */
export function inferSplitRefundAllocation({
  expenseClass: _expenseClass,
  categoryName,
  useEmergencyFund = false,
  useSinkingFund = false,
  isVariableBill = false,
} = {}) {
  if (useEmergencyFund) return 'emergency';
  if (useSinkingFund) return 'sinking';
  if (isGroceryCategory(categoryName)) return 'grocery';
  if (isUtilitiesCategory(categoryName) || Boolean(isVariableBill)) return 'utilities';
  return 'wants';
}

/**
 * Computes centavo-exact debt drafts for a group-split expense while keeping
 * the full expense amount logged on the payer's ledger.
 */
export function computeGroupSplitDebts({
  totalAmount,
  mode = 'group',
  totalPeople = 2,
  includeMe = true,
  groupName = '',
  participants = [],
  equalSplit = true,
  description = '',
  expenseDate,
  dueDate = null,
  refundAllocation = 'wants',
} = {}) {
  const invalid = (error) => ({
    valid: false,
    error,
    totalCents: 0,
    myShareCents: 0,
    othersTotalCents: 0,
    debts: [],
  });

  const parsedTotal = Number(totalAmount);
  const totalCents = toCents(parsedTotal);
  if (!Number.isFinite(parsedTotal) || totalCents <= 0) {
    return invalid('Total amount must be greater than zero.');
  }

  const normalizedMode = String(mode || 'group').trim().toLowerCase();
  const lentDate = expenseDate ? String(expenseDate).slice(0, 10) : todayLocalYmd();
  const resolvedDueDate = dueDate ? String(dueDate).slice(0, 10) : null;
  const trimmedDesc = description ? String(description).trim() : '';
  const debtDescription = trimmedDesc || null;

  const rawAlloc = String(refundAllocation || '').trim().toLowerCase();
  const defaultIncomeAllocation = VALID_SPLIT_REFUND_ALLOCATIONS.has(rawAlloc)
    ? rawAlloc
    : INCOME_ALLOCATIONS.includes(rawAlloc)
      ? rawAlloc
      : 'wants';

  const makeDebt = (borrowerName, amountCents) => ({
    borrower_name: borrowerName,
    amount: fromCents(amountCents),
    description: debtDescription,
    lent_date: lentDate,
    due_date: resolvedDueDate,
    default_track_as_income: true,
    default_income_allocation: defaultIncomeAllocation,
  });

  if (normalizedMode === 'group') {
    const count = Math.floor(Number(totalPeople));
    if (!Number.isFinite(count) || count < 2) {
      return invalid('Group split requires at least 2 people.');
    }

    const otherCount = includeMe ? count - 1 : count;
    if (otherCount < 1) {
      return invalid('Group split requires at least one other person.');
    }

    let othersTotalCents;
    let myShareCents;
    if (includeMe) {
      const perPersonCents = Math.floor(totalCents / count);
      othersTotalCents = perPersonCents * otherCount;
      myShareCents = totalCents - othersTotalCents;
    } else {
      othersTotalCents = totalCents;
      myShareCents = 0;
    }

    if (othersTotalCents <= 0) {
      return invalid('Split share per person must be greater than zero.');
    }

    const trimmedGroup = String(groupName || '').trim();
    const defaultLabel =
      otherCount === 1 ? 'Group Split (1 person)' : `Group Split (${otherCount} people)`;
    const borrowerName = trimmedGroup || defaultLabel;

    return {
      valid: true,
      error: null,
      totalCents,
      myShareCents,
      othersTotalCents,
      debts: [makeDebt(borrowerName, othersTotalCents)],
    };
  }

  if (normalizedMode === 'people') {
    const list = Array.isArray(participants) ? participants : [];
    if (list.length === 0) {
      return invalid('Add at least one person to split with.');
    }

    const trimmedNames = [];
    for (const p of list) {
      const name = String(p?.name || '').trim();
      if (!name) {
        return invalid('Every participant needs a name.');
      }
      trimmedNames.push(name);
    }

    if (equalSplit) {
      const denom = list.length + (includeMe ? 1 : 0);
      const baseCents = Math.floor(totalCents / denom);
      const remainder = totalCents - baseCents * denom;

      if (baseCents <= 0) {
        return invalid('Split share per person must be greater than zero.');
      }

      const debts = [];
      let othersTotalCents = 0;
      for (let i = 0; i < list.length; i++) {
        const shareCents = includeMe ? baseCents : baseCents + (i < remainder ? 1 : 0);
        othersTotalCents += shareCents;
        debts.push(makeDebt(trimmedNames[i], shareCents));
      }
      const myShareCents = includeMe ? totalCents - othersTotalCents : 0;

      return {
        valid: true,
        error: null,
        totalCents,
        myShareCents,
        othersTotalCents,
        debts,
      };
    }

    // Custom per-person split
    const debts = [];
    let sumCents = 0;
    for (let i = 0; i < list.length; i++) {
      const rawAmt = list[i]?.amount ?? list[i]?.customAmount;
      const parsedAmt = Number(rawAmt);
      const amountCents = toCents(parsedAmt);
      if (rawAmt === '' || rawAmt === null || rawAmt === undefined || !Number.isFinite(parsedAmt) || amountCents <= 0) {
        return invalid('Every participant needs an amount greater than zero.');
      }
      sumCents += amountCents;
      debts.push(makeDebt(trimmedNames[i], amountCents));
    }

    if (sumCents <= 0) {
      return invalid('Total split amount must be greater than zero.');
    }
    if (sumCents > totalCents) {
      return invalid('Split amounts cannot exceed the total expense.');
    }

    return {
      valid: true,
      error: null,
      totalCents,
      myShareCents: totalCents - sumCents,
      othersTotalCents: sumCents,
      debts,
    };
  }

  return invalid(`Unsupported split mode: ${mode}`);
}

// =====================================================================
// v2.10 Core Math: Category Caps, Net Cash Position, Month Comparison Callouts
// =====================================================================

function formatIntegerWithCommas(intVal) {
  return String(Math.abs(Math.trunc(intVal))).replace(/\B(?=(\d{3})+(?!\d))/g, ',');
}

/**
 * Formats an integer centavo amount compactly with peso sign and commas,
 * omitting `.00` for whole pesos (e.g. `₱820`, `₱1,240`, `₱1,240.50`, `-₱820`).
 */
export function formatPesoCompact(cents) {
  const rounded = Math.round(Number(cents) || 0);
  const absCents = Math.abs(rounded);
  const pesos = Math.floor(absCents / 100);
  const rem = absCents % 100;
  const pesoStr = formatIntegerWithCommas(pesos);
  const body = rem === 0
    ? `₱${pesoStr}`
    : `₱${pesoStr}.${String(rem).padStart(2, '0')}`;
  return rounded < 0 ? `-${body}` : body;
}

/**
 * Computes monthly category cap statuses in exact integer centavos.
 * Filters categories with `monthly_cap > 0`, sums month expenses by `category_id`,
 * and sorts over-budget first, then highest `pct` descending, then name ascending.
 */
export function computeCategoryCapStatuses({ expenses = [], categories = [] } = {}) {
  const spentByCat = new Map();

  for (const exp of expenses || []) {
    if (!exp || exp.deleted_at || exp.is_deleted) continue;
    const catId = exp.category_id ?? exp.categoryId ?? null;
    if (catId === null || catId === undefined || catId === '') continue;
    const amtCents = toCents(exp.amount);
    if (amtCents <= 0) continue;
    spentByCat.set(catId, (spentByCat.get(catId) || 0) + amtCents);
  }

  const statuses = [];
  for (const cat of categories || []) {
    if (!cat || cat.deleted_at || cat.is_deleted) continue;
    const rawCap = cat.monthly_cap ?? cat.monthlyCap;
    if (rawCap === null || rawCap === undefined || rawCap === '') continue;
    const capCents = toCents(rawCap);
    if (capCents <= 0) continue;

    const spentCents = spentByCat.get(cat.id) || 0;
    const remainingCents = capCents - spentCents;
    const pct = Math.round((spentCents * 100) / capCents) || 0;
    const isOverBudget = spentCents > capCents;
    const isNearLimit = pct >= 85 && !isOverBudget;

    statuses.push({
      categoryId: cat.id,
      categoryName: String(cat.name || ''),
      categoryIcon: cat.icon ?? null,
      capAmount: fromCents(capCents),
      spentAmount: fromCents(spentCents),
      remainingAmount: fromCents(remainingCents),
      capCents,
      spentCents,
      remainingCents,
      pct,
      isOverBudget,
      isNearLimit,
    });
  }

  statuses.sort((a, b) => {
    if (a.isOverBudget !== b.isOverBudget) return a.isOverBudget ? -1 : 1;
    if (b.pct !== a.pct) return b.pct - a.pct;
    return a.categoryName.localeCompare(b.categoryName);
  });

  return statuses;
}

/**
 * Computes net cash position (free cash after earmarked funds, unpaid credit cards, and debts I owe,
 * plus optional free cash including receivables owed to me) in exact integer centavos.
 */
export function computeNetCashPosition({
  cashOnHand = 0,
  emergencyFundBalance = 0,
  sinkingFundsTotalSaved = 0,
  unpaidCreditCardStatementsTotal = 0,
  openOwedToMeTotal = 0,
  openIOweTotal = 0,
} = {}) {
  const cashOnHandCents = toCents(cashOnHand);
  const emergencyFundCents = Math.max(0, toCents(emergencyFundBalance));
  const sinkingFundsCents = Math.max(0, toCents(sinkingFundsTotalSaved));
  const unpaidCreditCardsCents = Math.max(0, toCents(unpaidCreditCardStatementsTotal));
  const owedToMeCents = Math.max(0, toCents(openOwedToMeTotal));
  const iOweCents = Math.max(0, toCents(openIOweTotal));

  const earmarkedTotalCents = emergencyFundCents + sinkingFundsCents;
  const freeCashCents =
    cashOnHandCents - earmarkedTotalCents - unpaidCreditCardsCents - iOweCents;
  const freeCashWithReceivablesCents = freeCashCents + owedToMeCents;

  return {
    cashOnHand: fromCents(cashOnHandCents),
    emergencyFund: fromCents(emergencyFundCents),
    sinkingFunds: fromCents(sinkingFundsCents),
    earmarkedTotal: fromCents(earmarkedTotalCents),
    unpaidCreditCards: fromCents(unpaidCreditCardsCents),
    owedToMe: fromCents(owedToMeCents),
    iOwe: fromCents(iOweCents),
    freeCash: fromCents(freeCashCents),
    freeCashWithReceivables: fromCents(freeCashWithReceivablesCents),
    cashOnHandCents,
    emergencyFundCents,
    sinkingFundsCents,
    earmarkedTotalCents,
    unpaidCreditCardsCents,
    owedToMeCents,
    iOweCents,
    freeCashCents,
    freeCashWithReceivablesCents,
  };
}

/**
 * Computes ultra-compact month-over-month comparison callout pills (max 3: total, topIncrease, topDecrease).
 * Strictly short numbers + label only (e.g., `Total -₱820 (-4%)`, `Dining +₱1,240 (+28%)`).
 */
export function computeMonthComparisonCallouts({
  currentExpenses = [],
  previousExpenses = [],
  categories = [],
} = {}) {
  const catNames = new Map();
  for (const cat of categories || []) {
    if (cat && cat.id != null) {
      catNames.set(cat.id, String(cat.name || '').trim() || 'Uncategorized');
    }
  }

  const sumExpenses = (list) => {
    let totalCents = 0;
    const byCat = new Map();
    const fallbackNames = new Map();
    let validCount = 0;

    for (const exp of list || []) {
      if (!exp || exp.deleted_at || exp.is_deleted) continue;
      const amtCents = toCents(exp.amount);
      if (amtCents <= 0) continue;
      validCount += 1;
      totalCents += amtCents;

      const catId = exp.category_id ?? exp.categoryId ?? '__uncategorized__';
      byCat.set(catId, (byCat.get(catId) || 0) + amtCents);
      if (!fallbackNames.has(catId)) {
        const inlineName = String(exp.categories?.name ?? exp.categoryName ?? '').trim();
        if (inlineName) fallbackNames.set(catId, inlineName);
      }
    }

    return { totalCents, byCat, fallbackNames, validCount };
  };

  const curr = sumExpenses(currentExpenses);
  const prev = sumExpenses(previousExpenses);

  const hasPreviousData = prev.validCount > 0 && prev.totalCents > 0;
  if (!hasPreviousData) {
    return { hasPreviousData: false, pills: [] };
  }

  const buildPill = (kind, label, currCents, prevCents) => {
    const deltaCents = currCents - prevCents;
    const rawPct =
      prevCents > 0 ? Math.round(((currCents - prevCents) * 100) / prevCents) : null;
    const pctChange = rawPct === null ? null : rawPct || 0;
    const direction = deltaCents > 0 ? 'up' : deltaCents < 0 ? 'down' : 'flat';

    let shortText;
    if (deltaCents === 0) {
      shortText = pctChange !== null ? `${label} ₱0 (0%)` : `${label} ₱0`;
    } else {
      const signedPeso =
        deltaCents > 0
          ? `+${formatPesoCompact(deltaCents)}`
          : `-${formatPesoCompact(Math.abs(deltaCents))}`;
      if (pctChange !== null) {
        const signedPct = pctChange > 0 ? `+${pctChange}%` : `${pctChange}%`;
        shortText = `${label} ${signedPeso} (${signedPct})`;
      } else {
        shortText = `${label} ${signedPeso}`;
      }
    }

    return {
      kind,
      label,
      deltaAmount: fromCents(deltaCents),
      deltaCents,
      pctChange,
      direction,
      shortText,
    };
  };

  const pills = [buildPill('total', 'Total', curr.totalCents, prev.totalCents)];

  const allCatKeys = new Set([...curr.byCat.keys(), ...prev.byCat.keys()]);
  const MIN_CATEGORY_DELTA_CENTS = 10000; // ₱100

  let topIncrease = null;
  let topDecrease = null;

  for (const catKey of allCatKeys) {
    const cCents = curr.byCat.get(catKey) || 0;
    const pCents = prev.byCat.get(catKey) || 0;
    const deltaCents = cCents - pCents;
    if (Math.abs(deltaCents) < MIN_CATEGORY_DELTA_CENTS) continue;

    const label =
      catKey === '__uncategorized__'
        ? 'Uncategorized'
        : catNames.get(catKey) ||
          curr.fallbackNames.get(catKey) ||
          prev.fallbackNames.get(catKey) ||
          'Uncategorized';

    if (deltaCents >= MIN_CATEGORY_DELTA_CENTS) {
      if (
        !topIncrease ||
        deltaCents > topIncrease.deltaCents ||
        (deltaCents === topIncrease.deltaCents && label.localeCompare(topIncrease.label) < 0)
      ) {
        topIncrease = { label, cCents, pCents, deltaCents };
      }
    } else if (deltaCents <= -MIN_CATEGORY_DELTA_CENTS) {
      if (
        !topDecrease ||
        deltaCents < topDecrease.deltaCents ||
        (deltaCents === topDecrease.deltaCents && label.localeCompare(topDecrease.label) < 0)
      ) {
        topDecrease = { label, cCents, pCents, deltaCents };
      }
    }
  }

  if (topIncrease) {
    pills.push(buildPill('increase', topIncrease.label, topIncrease.cCents, topIncrease.pCents));
  }
  if (topDecrease) {
    pills.push(buildPill('decrease', topDecrease.label, topDecrease.cCents, topDecrease.pCents));
  }

  return { hasPreviousData: true, pills };
}
