export const MIGRATION_REQUIRED_ERROR =
  'Run the v1.4.0 SQL migration in Supabase SQL Editor first.';

export const INCOME_ALLOCATIONS = ['exclude', 'budget', 'wants', 'emergency', 'sinking'];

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

export function matchesRecurringIncomeRow(incomeRow, rule) {
  if (!incomeRow || !rule) return false;
  const incRecId = incomeRow.recurring_id ?? incomeRow.recurringId;
  if (incRecId) return incRecId === rule.id;
  const ruleDesc = String(rule.description || '').trim().toLowerCase();
  const incDesc = String(incomeRow.description || '').trim().toLowerCase();
  if (!ruleDesc || !incDesc || ruleDesc !== incDesc) return false;
  return Math.abs((Number(incomeRow.amount) || 0) - (Number(rule.amount) || 0)) < 0.01;
}

export const ESSENTIAL_CATEGORY_NAMES = new Set([
  'bills',
  'rent',
  'loan',
  'grocery',
  'healthcare',
  'transportation',
]);

export const DEFAULT_BUDGET_SETTINGS = {
  emergency_mode: 'percent',
  emergency_value: 20,
  emergency_current_balance: 0,
  emergency_target: 0,
  default_spillover_wants_pct: 50,
  updated_at: null,
};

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
 * Returns all occurrence dates ('YYYY-MM-DD') for a single active recurring rule in (year, month 1..12).
 * flexible_monthly returns [] (no fixed calendar day).
 */
export function getRecurringOccurrencesInMonth(rule, year, month) {
  if (!rule || rule.is_active === false) return [];
  const safeMonth = Math.min(12, Math.max(1, Number(month)));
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
    return occurrences;
  }

  if (freq === 'semi_annual' || freq === 'annual') {
    const stepMonths = freq === 'semi_annual' ? 6 : 12;
    const anchor = parseYmd(rule.start_date);
    if (!anchor) return [];
    const monthsDiff = (Number(year) - anchor.year) * 12 + (safeMonth - anchor.month);
    if (monthsDiff < 0 || monthsDiff % stepMonths !== 0) return [];
    const desiredDay = Math.max(1, Number(rule.day_of_month || anchor.day));
    const clampedDay = endOfMonth ? maxDay : Math.min(desiredDay, maxDay);
    return [formatYmd(year, safeMonth, clampedDay)];
  }

  // Default: monthly
  const desiredDay = Math.max(1, Number(rule.day_of_month || 1));
  const clampedDay = endOfMonth ? maxDay : Math.min(desiredDay, maxDay);
  return [formatYmd(year, safeMonth, clampedDay)];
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
 * Projects active recurring rules onto a target calendar month (1-based month 1..12).
 * - Suppresses projected occurrences when an actual posted expense/income with matching recurring_id
 *   (or variable_bill_id for expenses) exists in that (year, month).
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

  const monthExp = (postedExpenses || []).filter((e) => {
    const d = String(e.expense_date || '').slice(0, 10);
    return d >= monthStart && d <= monthEnd;
  });
  const monthInc = (postedIncome || []).filter((i) => {
    const d = String(i.income_date || '').slice(0, 10);
    return d >= monthStart && d <= monthEnd;
  });

  const projectedExpenses = [];
  const projectedIncome = [];
  const flexibleItems = [];

  for (const rule of recurring || []) {
    if (rule.is_active === false) continue;
    const freq = String(rule.frequency_type || 'monthly').toLowerCase();
    const isIncome = String(rule.type || 'expense').toLowerCase() === 'income';

    if (freq === 'flexible_monthly') {
      if (isIncome) {
        const matched = monthInc.filter((i) => matchesRecurringIncomeRow(i, rule));
        flexibleItems.push({
          rule,
          postedThisMonth: matched.reduce((s, r) => s + (Number(r.amount) || 0), 0),
          isSettledThisMonth: matched.length > 0,
          isFlexible: true,
        });
      } else {
        const matched = monthExp.filter(
          (e) => e.recurring_id === rule.id || e.variable_bill_id === rule.id,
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

    const postedDates = isIncome
      ? monthInc
          .filter((i) => matchesRecurringIncomeRow(i, rule))
          .map((i) => String(i.income_date || '').slice(0, 10))
      : monthExp
          .filter((e) => e.recurring_id === rule.id || e.variable_bill_id === rule.id)
          .map((e) => String(e.expense_date || '').slice(0, 10));

    const remainingOccurrences = suppressPostedOccurrences(occurrences, postedDates);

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
 * Computes the next due date ('YYYY-MM-DD') for a recurring rule on or after todayYmd.
 */
export function computeNextRecurringDate(rule, todayYmd = todayLocalYmd()) {
  const today = parseYmd(todayYmd) || parseYmd(todayLocalYmd());
  const todayStr = formatYmd(today.year, today.month, today.day);
  const lastPostedStr = rule.last_posted_date ? String(rule.last_posted_date).slice(0, 10) : null;
  const freq = String(rule.frequency_type || 'monthly').toLowerCase();
  const endOfMonth = Boolean(rule.end_of_month);

  if (freq === 'flexible_monthly') {
    const lp = parseYmd(lastPostedStr);
    if (lp && lp.year === today.year && lp.month === today.month) {
      const nextMonth = today.month === 12 ? 1 : today.month + 1;
      const nextYear = today.month === 12 ? today.year + 1 : today.year;
      return formatYmd(nextYear, nextMonth, 1);
    }
    return todayStr;
  }

  if (freq === 'interval' && rule.start_date && Number(rule.interval_days) > 0) {
    const start = parseYmd(rule.start_date);
    if (start) {
      let cursor = formatYmd(start.year, start.month, start.day);
      const step = Math.max(1, Number(rule.interval_days));
      let safety = 0;
      while ((cursor < todayStr || (cursor === todayStr && lastPostedStr === todayStr)) && safety < 20000) {
        cursor = addDaysYmd(cursor, step);
        safety++;
      }
      return cursor;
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
        if (cand > todayStr || (cand === todayStr && lastPostedStr !== todayStr)) {
          return cand;
        }
        totalMonths += stepMonths;
        safety++;
      }
    }
  }

  // Monthly
  const dom = Math.max(1, Number(rule.day_of_month || 1));
  const curMax = daysInMonth(today.year, today.month);
  let candidate = formatYmd(today.year, today.month, endOfMonth ? curMax : Math.min(dom, curMax));
  if (candidate < todayStr || (candidate === todayStr && lastPostedStr === todayStr)) {
    const nextMonth = today.month === 12 ? 1 : today.month + 1;
    const nextYear = today.month === 12 ? today.year + 1 : today.year;
    const nextMax = daysInMonth(nextYear, nextMonth);
    candidate = formatYmd(nextYear, nextMonth, endOfMonth ? nextMax : Math.min(dom, nextMax));
  }
  return candidate;
}

/**
 * Computes today's total spending across visible wallets.
 */
export function computeTodaySpent(expenses, todayYmd = todayLocalYmd(), visibleWalletIds = null) {
  const target = String(todayYmd).slice(0, 10);
  const walletSet =
    visibleWalletIds && visibleWalletIds.size > 0
      ? visibleWalletIds
      : Array.isArray(visibleWalletIds) && visibleWalletIds.length > 0
        ? new Set(visibleWalletIds)
        : null;

  return (expenses || []).reduce((sum, exp) => {
    if (walletSet && !walletSet.has(exp.wallet_id)) return sum;
    if (String(exp.expense_date || '').slice(0, 10) !== target) return sum;
    return sum + (Number(exp.amount) || 0);
  }, 0);
}

/**
 * Computes the complete Money Left / Zero-Based Budget Plan for (year, month 1..12).
 */
export function computeBudgetPlan({
  year,
  month,
  monthExpenses = [],
  monthIncome = [],
  allIncome = null,
  recurring = [],
  budgetSettings = DEFAULT_BUDGET_SETTINGS,
  sinkingFunds = [],
  variableBillMonths = [],
  todayYmd = todayLocalYmd(),
  visibleWalletIds = null,
}) {
  const safeYear = Number(year);
  const safeMonth = Math.min(12, Math.max(1, Number(month)));
  const totalDays = daysInMonth(safeYear, safeMonth);
  const monthStart = formatYmd(safeYear, safeMonth, 1);
  const monthEnd = formatYmd(safeYear, safeMonth, totalDays);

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

  const scopedIncome = (monthIncome || []).filter((i) => {
    if (!inScopeWallet(i.wallet_id)) return false;
    const d = String(i.income_date || '').slice(0, 10);
    return d >= monthStart && d <= monthEnd;
  });

  const scopedAllIncome = (allIncome || scopedIncome).filter((i) => inScopeWallet(i.wallet_id));

  const activeRecurring = (recurring || []).filter(
    (r) => r.is_active !== false && inScopeWallet(r.wallet_id),
  );

  // 1. Partition month income by allocation ('exclude' | 'budget' | 'wants' | 'emergency' | 'sinking')
  let postedIncome = 0;
  let otherCashTotal = 0;
  let extraWantsIncome = 0;
  const incomeBreakdown = [];
  const otherCashItems = [];
  const directWantsItems = [];

  for (const inc of scopedIncome) {
    const amount = Number(inc.amount) || 0;
    const alloc = resolveIncomeAllocation(inc);
    const label = inc.description || 'Income';
    const date = String(inc.income_date || '').slice(0, 10);

    if (alloc === 'budget') {
      postedIncome += amount;
      incomeBreakdown.push({ label, amount, kind: 'posted', date });
    } else if (alloc === 'wants') {
      extraWantsIncome += amount;
      directWantsItems.push({ label, amount, kind: 'direct', date });
    } else if (alloc === 'exclude') {
      otherCashTotal += amount;
      otherCashItems.push({ label, amount, date });
    }
  }

  let allTimeDirectEmergencyIncome = 0;
  const allTimeDirectSinkingByFund = new Map();
  for (const inc of scopedAllIncome) {
    const amount = Number(inc.amount) || 0;
    const alloc = resolveIncomeAllocation(inc);
    if (alloc === 'emergency') {
      allTimeDirectEmergencyIncome += amount;
    } else if (alloc === 'sinking' && inc.sinking_fund_id) {
      const prev = allTimeDirectSinkingByFund.get(inc.sinking_fund_id) || 0;
      allTimeDirectSinkingByFund.set(inc.sinking_fund_id, prev + amount);
    }
  }

  let unpostedRecurringIncome = 0;
  for (const rule of activeRecurring) {
    if (String(rule.type || 'expense').toLowerCase() !== 'income') continue;
    const freq = String(rule.frequency_type || 'monthly').toLowerCase();
    const amount = Number(rule.amount) || 0;

    if (freq === 'flexible_monthly') {
      const posted = scopedIncome.some((i) => matchesRecurringIncomeRow(i, rule));
      if (!posted) {
        unpostedRecurringIncome += amount;
        incomeBreakdown.push({
          label: rule.description || 'Recurring Income',
          amount,
          kind: 'expected',
        });
      }
    } else {
      const occurrences = getRecurringOccurrencesInMonth(rule, safeYear, safeMonth);
      if (!occurrences.length) continue;
      const postedCount = scopedIncome.filter((i) => matchesRecurringIncomeRow(i, rule)).length;
      const unpostedCount = Math.max(0, occurrences.length - postedCount);
      if (unpostedCount > 0) {
        const expectedAmt = amount * unpostedCount;
        unpostedRecurringIncome += expectedAmt;
        incomeBreakdown.push({
          label: rule.description || 'Recurring Income',
          amount: expectedAmt,
          kind: 'expected',
        });
      }
    }
  }
  const plannedIncome = postedIncome + unpostedRecurringIncome;

  // 2. Variable Bills
  const settings = { ...DEFAULT_BUDGET_SETTINGS, ...(budgetSettings || {}) };
  const variableBillMap = new Map();
  for (const vbm of variableBillMonths || []) {
    if (Number(vbm.year) === safeYear && Number(vbm.month) === safeMonth) {
      variableBillMap.set(vbm.recurring_id, vbm);
    }
  }

  const variableBills = [];
  const variableBillExpenseIds = new Set();

  for (const rule of activeRecurring) {
    if (String(rule.type || 'expense').toLowerCase() !== 'expense') continue;
    if (!rule.is_variable_bill) continue;

    const freq = String(rule.frequency_type || 'monthly').toLowerCase();
    const linked = scopedExpenses.filter(
      (e) => e.variable_bill_id === rule.id || e.recurring_id === rule.id,
    );
    const isDue =
      freq === 'monthly' ||
      freq === 'flexible_monthly' ||
      getRecurringOccurrencesInMonth(rule, safeYear, safeMonth).length > 0 ||
      linked.length > 0;
    if (!isDue) continue;

    linked.forEach((e) => {
      if (e.id != null) variableBillExpenseIds.add(e.id);
    });

    const cap = Math.max(0, Number(rule.amount) || 0);
    const actual = linked.reduce((s, e) => s + (Number(e.amount) || 0), 0);
    const isSettled = Boolean(variableBillMap.get(rule.id)?.is_settled);
    const overage = Math.max(0, actual - cap);
    const leftover = isSettled ? Math.max(0, cap - actual) : 0;
    const rawPct =
      rule.spillover_wants_pct != null
        ? Number(rule.spillover_wants_pct)
        : Number(settings.default_spillover_wants_pct ?? 50);
    const spilloverWantsPct = Math.min(100, Math.max(0, Number.isFinite(rawPct) ? rawPct : 50));
    const spilloverToWants = leftover * (spilloverWantsPct / 100);
    const spilloverToEmergency = leftover - spilloverToWants;
    const effectiveReserved = isSettled ? Math.min(actual, cap) : cap;
    const expenseClass = resolveRecurringExpenseClass(rule);

    variableBills.push({
      rule,
      cap,
      actual,
      isSettled,
      overage,
      leftover,
      spilloverWantsPct,
      spilloverToWants,
      spilloverToEmergency,
      effectiveReserved,
      expenseClass,
    });
  }

  const totalSpilloverToWants = variableBills.reduce((s, v) => s + v.spilloverToWants, 0);
  const totalSpilloverToEmergency = variableBills.reduce((s, v) => s + v.spilloverToEmergency, 0);
  const totalVariableBillOverages = variableBills.reduce((s, v) => s + v.overage, 0);

  // 3. Committed Essentials vs Non-Essential Recurring
  let essentialRecurringUnposted = 0;
  let nonEssentialRecurringCommitted = 0;
  const essentialBreakdown = [];
  const wantsSpentBreakdown = [];

  for (const rule of activeRecurring) {
    if (String(rule.type || 'expense').toLowerCase() !== 'expense') continue;
    if (rule.is_variable_bill) continue;

    const freq = String(rule.frequency_type || 'monthly').toLowerCase();
    const amount = Number(rule.amount) || 0;
    let unpostedCount = 0;

    if (freq === 'flexible_monthly') {
      const posted = scopedExpenses.some((e) => e.recurring_id === rule.id);
      unpostedCount = posted ? 0 : 1;
    } else {
      const occurrences = getRecurringOccurrencesInMonth(rule, safeYear, safeMonth);
      if (!occurrences.length) continue;
      const postedCount = scopedExpenses.filter((e) => e.recurring_id === rule.id).length;
      unpostedCount = Math.max(0, occurrences.length - postedCount);
    }

    if (unpostedCount <= 0) continue;
    const totalDue = amount * unpostedCount;
    const label = rule.description || rule.categories?.name || 'Recurring Expense';
    const expClass = resolveRecurringExpenseClass(rule);
    if (expClass === 'essential') {
      essentialRecurringUnposted += totalDue;
      essentialBreakdown.push({ label, amount: totalDue, kind: 'scheduled' });
    } else {
      nonEssentialRecurringCommitted += totalDue;
      wantsSpentBreakdown.push({ label, amount: totalDue, kind: 'scheduled' });
    }
  }

  let essentialVariableBillsReserved = 0;
  let essentialVariableBillsLeftover = 0;
  let nonEssentialVariableBillsLeftover = 0;
  for (const vb of variableBills) {
    const label = vb.rule.description || vb.rule.categories?.name || 'Variable Bill';
    if (vb.expenseClass === 'essential') {
      essentialVariableBillsReserved += vb.effectiveReserved;
      essentialVariableBillsLeftover += vb.leftover;
      essentialBreakdown.push({
        label: vb.isSettled ? `${label} (settled)` : `${label} (cap)`,
        amount: vb.effectiveReserved,
        kind: 'variable_bill',
      });
    } else {
      nonEssentialRecurringCommitted += vb.effectiveReserved;
      nonEssentialVariableBillsLeftover += vb.leftover;
      wantsSpentBreakdown.push({
        label: vb.isSettled ? `${label} (settled)` : `${label} (cap)`,
        amount: vb.effectiveReserved,
        kind: 'variable_bill',
      });
    }
  }

  let postedEssentialExpenses = 0;
  let postedNonEssentialExpenses = 0;
  for (const exp of scopedExpenses) {
    if (exp.id != null && variableBillExpenseIds.has(exp.id)) continue;
    if (
      exp.variable_bill_id &&
      variableBills.some((vb) => vb.rule.id === exp.variable_bill_id)
    ) {
      continue;
    }
    const amount = Number(exp.amount) || 0;
    const label = exp.description || exp.categories?.name || 'Expense';
    const expClass = resolveExpenseClass(exp.expense_class, exp.categories?.name);
    if (expClass === 'essential') {
      postedEssentialExpenses += amount;
      essentialBreakdown.push({ label, amount, kind: 'posted' });
    } else {
      postedNonEssentialExpenses += amount;
      wantsSpentBreakdown.push({ label, amount, kind: 'posted' });
    }
  }

  const committedEssentials =
    essentialRecurringUnposted + essentialVariableBillsReserved + postedEssentialExpenses;

  // 4. Sinking Funds
  const sinkingFundContributions = (sinkingFunds || [])
    .filter((f) => f.is_active !== false)
    .map((fund) => {
      const target = Math.max(0, Number(fund.target_amount) || 0);
      const saved = Math.max(0, Number(fund.saved_amount) || 0);
      const directAdded = allTimeDirectSinkingByFund.get(fund.id) || 0;
      const effectiveSaved = saved + directAdded;
      const remainingAmount = Math.max(0, target - effectiveSaved);
      const targetParsed = parseYmd(fund.target_date);
      const monthsRemaining = targetParsed
        ? monthsInclusive(safeYear, safeMonth, targetParsed.year, targetParsed.month)
        : 1;
      const hasOverride = fund.monthly_override != null && fund.monthly_override !== '';
      const monthlySetAside = hasOverride
        ? Math.max(0, Number(fund.monthly_override) || 0)
        : remainingAmount / Math.max(1, monthsRemaining);

      return {
        fund,
        directAdded,
        effectiveSaved,
        remainingAmount,
        monthsRemaining,
        monthlySetAside,
      };
    });

  const sinkingFundMonthly = sinkingFundContributions.reduce((s, c) => s + c.monthlySetAside, 0);
  const sinkingBreakdown = sinkingFundContributions.map((c) => ({
    label: c.fund.name,
    amount: c.monthlySetAside,
    fundId: c.fund.id,
  }));

  // 5. Left to Allocate -> Emergency Fund -> Wants
  const moneyLeftToAllocate = plannedIncome - committedEssentials - sinkingFundMonthly;
  const baseAllocatablePool = moneyLeftToAllocate - essentialVariableBillsLeftover;
  const positiveBasePool = Math.max(0, baseAllocatablePool);

  const emergencyMode = String(settings.emergency_mode || 'percent').toLowerCase();
  const emergencyValue = Math.max(0, Number(settings.emergency_value) || 0);
  const baseEmergencyAllocation =
    emergencyMode === 'fixed'
      ? Math.min(positiveBasePool, emergencyValue)
      : positiveBasePool * (emergencyValue / 100);

  const emergencyAllocation = baseEmergencyAllocation + totalSpilloverToEmergency;
  const effectiveEmergencyBalance =
    (Number(settings.emergency_current_balance) || 0) + allTimeDirectEmergencyIncome;

  const emergencyBreakdown = [];
  if (baseEmergencyAllocation > 0) {
    emergencyBreakdown.push({
      label: emergencyMode === 'fixed' ? 'Fixed Monthly Reserve' : `${emergencyValue}% of Left to Allocate`,
      amount: baseEmergencyAllocation,
      kind: 'base',
    });
  }
  if (totalSpilloverToEmergency > 0) {
    emergencyBreakdown.push({
      label: 'Bill Savings Spillover',
      amount: totalSpilloverToEmergency,
      kind: 'spillover',
    });
  }

  const baseWantsFromBudget =
    baseAllocatablePool - baseEmergencyAllocation - nonEssentialVariableBillsLeftover;
  const wantsAllowance =
    baseWantsFromBudget + totalSpilloverToWants - totalVariableBillOverages + extraWantsIncome;

  const wantsAllowanceBreakdown = [
    { label: 'Remaining Budget Pool', amount: baseWantsFromBudget, kind: 'base' },
  ];
  if (extraWantsIncome > 0) {
    directWantsItems.forEach((d) => wantsAllowanceBreakdown.push(d));
  }
  if (totalSpilloverToWants > 0) {
    wantsAllowanceBreakdown.push({
      label: 'Bill Savings Spillover',
      amount: totalSpilloverToWants,
      kind: 'spillover',
    });
  }
  if (totalVariableBillOverages > 0) {
    wantsAllowanceBreakdown.push({
      label: 'Variable Bill Overage',
      amount: -totalVariableBillOverages,
      kind: 'overage',
    });
  }

  const wantsCommittedAndSpent = nonEssentialRecurringCommitted + postedNonEssentialExpenses;
  const wantsLeftMonth = wantsAllowance - wantsCommittedAndSpent;

  // 6. Daily / Weekly pacing
  const today = parseYmd(todayYmd) || parseYmd(todayLocalYmd());
  const remainingDaysInMonth =
    today.year === safeYear && today.month === safeMonth
      ? Math.max(1, totalDays - today.day + 1)
      : totalDays;
  const wantsPerDay = wantsLeftMonth / remainingDaysInMonth;
  const wantsPerWeek = wantsLeftMonth / Math.max(1, remainingDaysInMonth / 7);

  // 7. Flexible monthly pending items
  const flexiblePendingItems = activeRecurring
    .filter((r) => String(r.frequency_type || '').toLowerCase() === 'flexible_monthly')
    .map((rule) => {
      const isIncome = String(rule.type || 'expense').toLowerCase() === 'income';
      if (isIncome) {
        const matched = scopedIncome.filter((i) => matchesRecurringIncomeRow(i, rule));
        return {
          rule,
          postedThisMonth: matched.reduce((s, r) => s + (Number(r.amount) || 0), 0),
          isSettledThisMonth: matched.length > 0,
        };
      }
      const matched = scopedExpenses.filter(
        (e) => e.recurring_id === rule.id || e.variable_bill_id === rule.id,
      );
      return {
        rule,
        postedThisMonth: matched.reduce((s, r) => s + (Number(r.amount) || 0), 0),
        isSettledThisMonth: matched.length > 0,
      };
    });

  return {
    year: safeYear,
    month: safeMonth,
    plannedIncome,
    postedIncome,
    unpostedRecurringIncome,
    otherCashTotal,
    otherCashItems,
    extraWantsIncome,
    allTimeDirectEmergencyIncome,
    effectiveEmergencyBalance,
    committedEssentials,
    essentialRecurringUnposted,
    essentialVariableBillsReserved,
    postedEssentialExpenses,
    sinkingFundMonthly,
    sinkingFundContributions,
    moneyLeftToAllocate,
    baseEmergencyAllocation,
    emergencyAllocation,
    wantsAllowance,
    nonEssentialRecurringCommitted,
    postedNonEssentialExpenses,
    wantsCommittedAndSpent,
    wantsLeftMonth,
    remainingDaysInMonth,
    wantsPerDay,
    wantsPerWeek,
    variableBills,
    totalSpilloverToWants,
    totalSpilloverToEmergency,
    totalVariableBillOverages,
    flexiblePendingItems,
    budgetSettings: settings,
    incomeBreakdown,
    essentialBreakdown,
    sinkingBreakdown,
    emergencyBreakdown,
    wantsAllowanceBreakdown,
    wantsSpentBreakdown,
  };
}
