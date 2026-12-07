import {
  DEFAULT_BUDGET_SETTINGS,
  LEDGER_START_YMD,
  computeInstallmentPlans,
  computeMonthCloseoutSummary,
  computeNextRecurringDate,
  computeTodaySpent,
  computeUpcomingBillReminders,
  daysInMonth,
  formatYmd,
  fromCents,
  isEmergencyFundExpense,
  isGroceryCategory,
  isLinkedRecurringExpense,
  isUtilitiesCategory,
  listCreditCardStatements,
  matchesRecurringExpenseRow,
  matchesRecurringIncomeRow,
  parseYmd,
  projectRecurringForMonth,
  resolveExpenseClass,
  resolveIncomeAllocation,
  resolveRecurringExpenseClass,
  resolveUniqueVariableBillForCategory,
  toCents,
} from './budgetMath.js';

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

const ALLOCATION_LABELS = {
  budget: 'Monthly Budget',
  wants: 'Wants',
  grocery: 'Grocery',
  utilities: 'Utilities',
  emergency: 'Emergency Fund',
  sinking: 'Sinking Fund',
  next_month: 'Next Month',
  exclude: 'Unassigned (Decide Later)',
  split: 'Custom Split',
};

const TARGET_LABELS = {
  wants: 'Wants',
  grocery: 'Grocery',
  utilities: 'Utilities',
  emergency: 'Emergency Fund',
  sinking: 'Sinking Fund',
  next_month: 'Next Month',
};

const BUCKET_LABELS = {
  emergency: 'Emergency Fund',
  grocery: 'Grocery Budget',
  utilities: 'Utilities Budget',
  wants: 'Wants',
  sinking: 'Sinking Fund',
  monthly_ef_plan: 'Monthly EF Plan',
};

const STATEMENT_STATUS_LABELS = {
  paid: 'Paid',
  overdue: 'Overdue',
  statement_closed: 'Statement Closed (Unpaid)',
  open_cycle: 'Open Cycle',
  unconfigured: 'Unconfigured',
};

/**
 * Deterministic PHP currency formatter (`₱X,XXX.XX`, minus sign before `₱`).
 */
export function formatPhp(amount) {
  const num = Number(amount);
  const safe = Number.isFinite(num) ? num : 0;
  const cents = Math.round(safe * 100);
  if (cents === 0) return '₱0.00';
  const sign = cents < 0 ? '-' : '';
  const absCents = Math.abs(cents);
  const whole = Math.floor(absCents / 100);
  const frac = String(absCents % 100).padStart(2, '0');
  const wholeFormatted = String(whole).replace(/\B(?=(\d{3})+(?!\d))/g, ',');
  return `${sign}₱${wholeFormatted}.${frac}`;
}

function escapeMdCell(value) {
  return String(value ?? '')
    .replace(/\|/g, '\\|')
    .replace(/\r?\n/g, ' ')
    .trim();
}

function formatPct(part, total) {
  const partCents = Math.abs(toCents(part));
  const totalCents = toCents(total);
  if (totalCents <= 0) return '0.0%';
  return `${((partCents / totalCents) * 100).toFixed(1)}%`;
}

function formatSignedPhp(amount) {
  const cents = toCents(amount);
  if (cents > 0) return `+${formatPhp(fromCents(cents))}`;
  return formatPhp(fromCents(cents));
}

function formatMonthLabel(year, month) {
  const m = Math.min(12, Math.max(1, Number(month) || 1));
  return `${SHORT_MONTH_NAMES[m - 1]} ${year}`;
}

function formatFrequency(rule) {
  const freq = String(rule?.frequency_type ?? rule?.frequencyType ?? 'monthly').toLowerCase();
  if (freq === 'flexible_monthly') return 'Flexible Monthly';
  if (freq === 'semi_annual') {
    const start = rule?.start_date ?? rule?.startDate;
    return start ? `Semi-Annual (from ${String(start).slice(0, 10)})` : 'Semi-Annual';
  }
  if (freq === 'annual') {
    const start = rule?.start_date ?? rule?.startDate;
    return start ? `Annual (from ${String(start).slice(0, 10)})` : 'Annual';
  }
  if (freq === 'interval') {
    const days = Number(rule?.interval_days ?? rule?.intervalDays ?? 0);
    const start = rule?.start_date ?? rule?.startDate;
    const base = days > 0 ? `Every ${days} days` : 'Interval';
    return start ? `${base} (from ${String(start).slice(0, 10)})` : base;
  }
  if (rule?.end_of_month ?? rule?.endOfMonth) return 'Monthly (End of Month)';
  const dom = rule?.day_of_month ?? rule?.dayOfMonth;
  return dom ? `Monthly (Day ${dom})` : 'Monthly';
}

function normalizeRecurringToMonthly(rule) {
  const amt = Number(rule?.amount) || 0;
  const freq = String(rule?.frequency_type ?? rule?.frequencyType ?? 'monthly').toLowerCase();
  if (freq === 'interval') {
    const days = Number(rule?.interval_days ?? rule?.intervalDays ?? 0);
    return days > 0 ? amt * (30 / days) : amt;
  }
  if (freq === 'semi_annual') return amt / 6;
  if (freq === 'annual') return amt / 12;
  return amt;
}

function formatBillingRule(pm) {
  if (!pm || String(pm.type || '').toLowerCase() !== 'credit') return '—';
  const cutoff = pm.statement_cutoff_day ?? pm.statementCutoffDay;
  if (cutoff == null) return 'Not configured';
  const dueDays = pm.due_days_after_cutoff ?? pm.dueDaysAfterCutoff;
  const fixedDue = pm.payment_due_day ?? pm.paymentDueDay;
  if (dueDays != null) return `Cut-off Day ${cutoff} · Due +${dueDays}d`;
  if (fixedDue != null) return `Cut-off Day ${cutoff} · Fixed Due Day ${fixedDue}`;
  return `Cut-off Day ${cutoff}`;
}

function resolveExpenseBucket(
  exp,
  categoryName,
  activeVariableBills,
  ruleById,
  utilitiesBudgetActive = false,
) {
  if (isEmergencyFundExpense(exp)) {
    return 'Emergency Fund';
  }

  const varId = exp?.variable_bill_id ?? exp?.variableBillId;
  const recId = exp?.recurring_id ?? exp?.recurringId;
  if (varId || recId || isLinkedRecurringExpense(exp)) {
    const matchedRule = ruleById.get(varId || recId);
    const expClass = matchedRule
      ? resolveRecurringExpenseClass(matchedRule)
      : resolveExpenseClass(exp?.expense_class ?? exp?.expenseClass, categoryName);
    return expClass === 'essential' ? 'Essential (Recurring)' : 'Wants';
  }

  const catId = exp?.category_id ?? exp?.categoryId;
  const autoBill = resolveUniqueVariableBillForCategory(catId, activeVariableBills);
  if (autoBill) {
    const billClass = resolveRecurringExpenseClass(autoBill);
    return billClass === 'essential' ? 'Essential (Recurring)' : 'Wants';
  }

  if (isGroceryCategory(categoryName)) {
    return 'Grocery Budget';
  }

  if (utilitiesBudgetActive && isUtilitiesCategory(categoryName)) {
    return 'Utilities Budget';
  }

  return 'Wants';
}

function resolveExpenseClassLabel(exp, categoryName, activeVariableBills, ruleById) {
  if (isEmergencyFundExpense(exp)) return 'Emergency Fund';
  const varId = exp?.variable_bill_id ?? exp?.variableBillId;
  const recId = exp?.recurring_id ?? exp?.recurringId;
  if (varId || recId || isLinkedRecurringExpense(exp)) {
    const matchedRule = ruleById.get(varId || recId);
    const cls = matchedRule
      ? resolveRecurringExpenseClass(matchedRule)
      : resolveExpenseClass(exp?.expense_class ?? exp?.expenseClass, categoryName);
    return cls === 'essential' ? 'Essential' : 'Non-Essential';
  }
  const catId = exp?.category_id ?? exp?.categoryId;
  const autoBill = resolveUniqueVariableBillForCategory(catId, activeVariableBills);
  if (autoBill) {
    return resolveRecurringExpenseClass(autoBill) === 'essential' ? 'Essential' : 'Non-Essential';
  }
  return 'Non-Essential';
}

function formatExpenseFlags(exp) {
  const flags = [];
  if (isEmergencyFundExpense(exp)) flags.push('EF Drawdown');
  if (exp?.variable_bill_id ?? exp?.variableBillId) flags.push('Variable Bill');
  else if (exp?.is_recurring || exp?.isRecurring || exp?.recurring_id || exp?.recurringId) {
    flags.push('Recurring');
  }
  const idx = exp?.installment_index ?? exp?.installmentIndex;
  const total = exp?.installment_total ?? exp?.installmentTotal;
  if (idx && total) {
    flags.push(`Installment ${idx}/${total}`);
  } else if (exp?.installment_group_id ?? exp?.installmentGroupId) {
    flags.push('Installment');
  }
  return flags.length > 0 ? flags.join(', ') : 'One-Time';
}

function formatBucketEndpoint(bucket, sinkingFundId, sinkingFundMap) {
  const key = String(bucket || '').trim().toLowerCase();
  if (key === 'sinking') {
    const sfName = sinkingFundId ? sinkingFundMap.get(sinkingFundId)?.name : null;
    return sfName ? `Sinking Fund (${sfName})` : 'Sinking Fund';
  }
  return BUCKET_LABELS[key] || bucket || '—';
}

function formatIncomeAllocationLabel(inc, sinkingFundMap) {
  const alloc = resolveIncomeAllocation(inc);
  if (alloc === 'split') {
    const splits = inc?.allocation_splits ?? inc?.allocationSplits;
    if (splits && typeof splits === 'object') {
      const parts = [];
      const wantsAmt = Number(splits.wants || 0);
      const groceryAmt = Number(splits.grocery || 0);
      const utilitiesAmt = Number(splits.utilities || 0);
      const efAmt = Number(splits.emergency || 0);
      const sinkingAmt = Number(splits.sinking || 0);
      const nextMonthAmt = Number(splits.next_month ?? splits.nextMonth ?? 0);
      if (wantsAmt > 0) parts.push(`Wants ${formatPhp(wantsAmt)}`);
      if (groceryAmt > 0) parts.push(`Grocery ${formatPhp(groceryAmt)}`);
      if (utilitiesAmt > 0) parts.push(`Utilities ${formatPhp(utilitiesAmt)}`);
      if (efAmt > 0) parts.push(`EF ${formatPhp(efAmt)}`);
      if (sinkingAmt > 0) {
        const sfId = splits.sinking_fund_id ?? splits.sinkingFundId;
        const sfName = sfId ? sinkingFundMap.get(sfId)?.name : null;
        parts.push(`${sfName ? `Sinking (${sfName})` : 'Sinking'} ${formatPhp(sinkingAmt)}`);
      }
      if (nextMonthAmt > 0) parts.push(`Next Month ${formatPhp(nextMonthAmt)}`);
      if (parts.length > 0) {
        return `Custom Split (${parts.join(', ')})`;
      }
    }
    return 'Custom Split';
  }

  if (alloc === 'sinking') {
    const sfId = inc?.sinking_fund_id ?? inc?.sinkingFundId;
    const sfName = sfId ? sinkingFundMap.get(sfId)?.name : null;
    return sfName ? `Sinking Fund (${sfName})` : 'Sinking Fund';
  }

  return ALLOCATION_LABELS[alloc] || 'Unassigned (Decide Later)';
}

function buildMarkdownTable(headers, rows) {
  const headerLine = `| ${headers.map(escapeMdCell).join(' | ')} |`;
  const sepLine = `| ${headers.map(() => '---').join(' | ')} |`;
  const bodyLines = rows.map((row) => `| ${row.map(escapeMdCell).join(' | ')} |`);
  return [headerLine, sepLine, ...bodyLines].join('\n');
}

function resolveCategoryName(exp, categoryMap) {
  return (
    exp?.categories?.name ??
    exp?.categoryName ??
    categoryMap.get(exp?.category_id ?? exp?.categoryId) ??
    'Uncategorized'
  );
}

function resolveWalletName(row, walletMap) {
  return (
    row?.wallets?.name ??
    row?.walletName ??
    walletMap.get(row?.wallet_id ?? row?.walletId) ??
    'Primary Wallet'
  );
}

function resolvePaymentMethodName(exp, paymentMethodMap) {
  const pmId = exp?.payment_method_id ?? exp?.paymentMethodId;
  return (
    exp?.payment_methods?.label ??
    exp?.paymentMethodLabel ??
    (pmId ? paymentMethodMap.get(pmId)?.label : null) ??
    'Unassigned'
  );
}

function resolvePaymentMethodType(exp, paymentMethodMap) {
  const pmId = exp?.payment_method_id ?? exp?.paymentMethodId;
  return (
    exp?.payment_methods?.type ??
    (pmId ? paymentMethodMap.get(pmId)?.type : null) ??
    'unknown'
  );
}

function shiftYearMonth(year, month, deltaMonths) {
  const total = year * 12 + (month - 1) + deltaMonths;
  const nextYear = Math.floor(total / 12);
  const nextMonth = ((total % 12) + 12) % 12 + 1;
  return { year: nextYear, month: nextMonth };
}

function computeAiExportBundle({
  periodLabel,
  generatedDate,
  year = null,
  month = null,
  plan,
  prevPlan = null,
  budgetSettings,
  cashOnHand,
  dashboardData = null,
  recurring = [],
  sinkingFunds = [],
  monthExpenses = [],
  monthIncome = [],
  allExpenses = null,
  allIncome = null,
  categories = [],
  wallets = [],
  paymentMethods = [],
  variableBillMonths = [],
  bucketTransfers = [],
  creditCardStatements = null,
  installmentPlans = null,
  monthCloseout = null,
  upcomingReminders = null,
  includeAllTimeHistory = true,
} = {}) {
  const safePeriodLabel = String(periodLabel || '').trim() || 'Selected Period';
  const safeGeneratedDate =
    String(generatedDate || '').trim() || new Date().toISOString().slice(0, 10);
  const parsedGen = parseYmd(safeGeneratedDate) || { year: 2026, month: 12, day: 1 };

  const safePlan = plan && typeof plan === 'object' ? plan : {};
  const effectiveYear = Number(year ?? safePlan.year ?? parsedGen.year) || parsedGen.year;
  const effectiveMonth = Math.min(
    12,
    Math.max(1, Number(month ?? safePlan.month ?? parsedGen.month) || parsedGen.month),
  );
  const monthStartYmd = formatYmd(effectiveYear, effectiveMonth, 1);
  const monthEndYmd = formatYmd(
    effectiveYear,
    effectiveMonth,
    daysInMonth(effectiveYear, effectiveMonth),
  );

  const settings = {
    ...DEFAULT_BUDGET_SETTINGS,
    ...(safePlan.budgetSettings && typeof safePlan.budgetSettings === 'object'
      ? safePlan.budgetSettings
      : {}),
    ...(budgetSettings && typeof budgetSettings === 'object' ? budgetSettings : {}),
  };

  const safeCash =
    cashOnHand && typeof cashOnHand === 'object'
      ? cashOnHand
      : dashboardData?.cashOnHand && typeof dashboardData.cashOnHand === 'object'
        ? dashboardData.cashOnHand
        : {};
  const thisMonthCash = safeCash.thisMonth || {};
  const allTimeCash = safeCash.allTime || {};

  const safeRecurring = Array.isArray(recurring) ? recurring.filter(Boolean) : [];
  const safeSinkingFunds = Array.isArray(sinkingFunds) ? sinkingFunds.filter(Boolean) : [];
  const safeExpenses = Array.isArray(monthExpenses) ? monthExpenses.filter(Boolean) : [];
  const safeIncome = Array.isArray(monthIncome) ? monthIncome.filter(Boolean) : [];
  const safeCategories = Array.isArray(categories) ? categories.filter(Boolean) : [];
  const safeWallets = Array.isArray(wallets) ? wallets.filter(Boolean) : [];
  const safePaymentMethods = Array.isArray(paymentMethods) ? paymentMethods.filter(Boolean) : [];
  const safeVariableBillMonths = Array.isArray(variableBillMonths)
    ? variableBillMonths.filter(Boolean)
    : [];

  const effectiveAllExpenses = Array.isArray(allExpenses)
    ? allExpenses.filter(Boolean)
    : Array.isArray(dashboardData?.allExpenses)
      ? dashboardData.allExpenses.filter(Boolean)
      : safeExpenses;

  const effectiveAllIncome = Array.isArray(allIncome)
    ? allIncome.filter(Boolean)
    : Array.isArray(dashboardData?.allIncome)
      ? dashboardData.allIncome.filter(Boolean)
      : safeIncome;

  const effectiveBucketTransfers =
    Array.isArray(bucketTransfers) && bucketTransfers.length > 0
      ? bucketTransfers.filter(Boolean)
      : Array.isArray(safePlan.monthBucketTransfers)
        ? safePlan.monthBucketTransfers.filter(Boolean)
        : [];

  const categoryMap = new Map();
  for (const cat of safeCategories) {
    if (cat?.id != null) categoryMap.set(cat.id, cat.name || 'Uncategorized');
  }

  const walletMap = new Map();
  for (const w of safeWallets) {
    if (w?.id != null) walletMap.set(w.id, w.name || 'Wallet');
  }
  for (const wd of dashboardData?.walletsData || []) {
    if (wd?.wallet?.id != null && !walletMap.has(wd.wallet.id)) {
      walletMap.set(wd.wallet.id, wd.wallet.name || 'Wallet');
    }
  }

  const paymentMethodMap = new Map();
  for (const pm of safePaymentMethods) {
    if (pm?.id != null) paymentMethodMap.set(pm.id, pm);
  }

  const sinkingFundMap = new Map();
  for (const sf of safeSinkingFunds) {
    if (sf?.id != null) sinkingFundMap.set(sf.id, sf);
  }

  const activeRecurring = safeRecurring.filter(
    (r) => r.is_active !== false && r.isActive !== false,
  );
  const pausedRecurring = safeRecurring.filter(
    (r) => r.is_active === false || r.isActive === false,
  );

  const ruleById = new Map();
  const activeVariableBills = [];
  for (const r of safeRecurring) {
    if (r.id != null) ruleById.set(r.id, r);
    const isActive = r.is_active !== false && r.isActive !== false;
    const isExpense = String(r.type || 'expense').toLowerCase() === 'expense';
    const isVar = Boolean(r.is_variable_bill ?? r.isVariableBill);
    if (isActive && isExpense && isVar) activeVariableBills.push(r);
  }

  const baseGroceryCap =
    Number(safePlan.groceryBudget ?? settings.grocery_budget ?? settings.groceryBudget ?? 8000) ||
    0;
  const baseUtilitiesCap =
    Number(
      safePlan.utilitiesBudget ?? settings.utilities_budget ?? settings.utilitiesBudget ?? 0,
    ) || 0;
  const extraUtilitiesIncome = Number(safePlan.extraUtilitiesIncome ?? 0) || 0;
  const monthUtilitiesTransferNet = Number(safePlan.monthUtilitiesTransferNet ?? 0) || 0;
  const utilitiesBudgetActive = Boolean(
    safePlan.utilitiesBudgetActive ??
      (baseUtilitiesCap > 0 || extraUtilitiesIncome > 0 || monthUtilitiesTransferNet > 0),
  );

  const effectiveInstallments =
    installmentPlans ?? computeInstallmentPlans(effectiveAllExpenses, safeGeneratedDate);

  const effectiveCloseout =
    monthCloseout ??
    (plan
      ? computeMonthCloseoutSummary({
          plan: safePlan,
          prevPlan,
          bucketTransfers: effectiveBucketTransfers,
          todayYmd: safeGeneratedDate,
        })
      : null);

  let effectiveCardStatements = [];
  if (Array.isArray(creditCardStatements)) {
    effectiveCardStatements = creditCardStatements.filter(Boolean);
  } else if (creditCardStatements && typeof creditCardStatements === 'object') {
    effectiveCardStatements = Object.values(creditCardStatements).flat().filter(Boolean);
  } else {
    const creditCards = safePaymentMethods.filter(
      (pm) => String(pm.type || '').toLowerCase() === 'credit' && (pm.statement_cutoff_day ?? pm.statementCutoffDay) != null,
    );
    effectiveCardStatements = creditCards.flatMap((card) =>
      listCreditCardStatements({
        card,
        anchorYear: effectiveYear,
        anchorMonth: effectiveMonth,
        expenses: effectiveAllExpenses,
        todayYmd: safeGeneratedDate,
        monthsBack: 2,
        monthsForward: 1,
      }),
    );
  }

  const effectiveReminders =
    Array.isArray(upcomingReminders)
      ? upcomingReminders.filter(Boolean)
      : computeUpcomingBillReminders({
          recurring: safeRecurring,
          paymentMethods: safePaymentMethods,
          monthExpenses: safeExpenses,
          allExpenses: effectiveAllExpenses,
          variableBillMonths: safeVariableBillMonths,
          todayYmd: safeGeneratedDate,
          leadDays: 14,
          includeFlexible: true,
        });

  const monthProjection = projectRecurringForMonth(
    safeRecurring,
    effectiveYear,
    effectiveMonth,
    safeExpenses,
    safeIncome,
  );

  // Dashboard metrics: Trend (6-month), Pace, Multi-month history, 3-mo Category Averages, Today spent
  const todaySpent =
    dashboardData?.todaySpent != null
      ? Number(dashboardData.todaySpent) || 0
      : computeTodaySpent(effectiveAllExpenses, safeGeneratedDate);

  const trendWindows = [];
  for (let offset = -5; offset <= 0; offset += 1) {
    const shifted = shiftYearMonth(effectiveYear, effectiveMonth, offset);
    trendWindows.push({
      year: shifted.year,
      month: shifted.month,
      label: formatMonthLabel(shifted.year, shifted.month),
      ymKey: `${String(shifted.year).padStart(4, '0')}-${String(shifted.month).padStart(2, '0')}`,
    });
  }

  let trendSeries = [];
  if (effectiveAllExpenses.length > 0) {
    trendSeries = trendWindows.map((tw) => {
      const totalCents = effectiveAllExpenses.reduce((sum, exp) => {
        const d = String(exp.expense_date ?? exp.expenseDate ?? '').slice(0, 7);
        return d === tw.ymKey ? sum + toCents(exp.amount) : sum;
      }, 0);
      return { label: tw.label, ymKey: tw.ymKey, total: fromCents(totalCents) };
    });
  } else if (Array.isArray(dashboardData?.walletsData) && dashboardData.walletsData.length > 0) {
    const template = dashboardData.walletsData[0]?.trendData || [];
    trendSeries = template.map((pt, idx) => {
      const totalCents = dashboardData.walletsData.reduce(
        (sum, wd) => sum + toCents(wd?.trendData?.[idx]?.total),
        0,
      );
      return {
        label: pt.label || trendWindows[idx]?.label || `M${idx + 1}`,
        ymKey: trendWindows[idx]?.ymKey || '',
        total: fromCents(totalCents),
      };
    });
  } else {
    trendSeries = trendWindows.map((tw) => ({ label: tw.label, ymKey: tw.ymKey, total: 0 }));
  }

  const trendLatest = trendSeries.length > 0 ? Number(trendSeries[trendSeries.length - 1].total) || 0 : 0;
  const trendPrev = trendSeries.length > 1 ? Number(trendSeries[trendSeries.length - 2].total) || 0 : 0;
  let paceDeltaText = 'Steady';
  if (trendPrev > 0) {
    const pct = Math.round(((trendLatest - trendPrev) / trendPrev) * 100);
    paceDeltaText = pct > 0 ? `+${pct}%` : `${pct}%`;
  } else if (trendLatest > 0) {
    paceDeltaText = 'Active';
  }

  // Prior 3-month category averages across ALL categories
  const avgStartYm = shiftYearMonth(effectiveYear, effectiveMonth, -3);
  const avgStartYmd = formatYmd(avgStartYm.year, avgStartYm.month, 1);
  const avgEndExclusiveYmd = monthStartYmd;
  const priorAvgMap = new Map();

  if (effectiveAllExpenses.length > 0) {
    for (const exp of effectiveAllExpenses) {
      const d = String(exp.expense_date ?? exp.expenseDate ?? '').slice(0, 10);
      if (!d || d < avgStartYmd || d >= avgEndExclusiveYmd) continue;
      const catName = resolveCategoryName(exp, categoryMap);
      priorAvgMap.set(catName, (priorAvgMap.get(catName) || 0) + toCents(exp.amount));
    }
  }
  const prior3MoCategoryAvgMap = new Map();
  if (priorAvgMap.size > 0) {
    for (const [catName, sumCents] of priorAvgMap.entries()) {
      prior3MoCategoryAvgMap.set(catName, fromCents(Math.round(sumCents / 3)));
    }
  } else if (Array.isArray(dashboardData?.walletsData)) {
    for (const wd of dashboardData.walletsData) {
      for (const avg of wd?.averages || []) {
        const name = avg.category_name || avg.categoryName || 'Uncategorized';
        prior3MoCategoryAvgMap.set(
          name,
          fromCents(toCents(prior3MoCategoryAvgMap.get(name) || 0) + toCents(avg.amount)),
        );
      }
    }
  }

  // Multi-month cashflow history
  const historyMap = new Map();
  const ensureMonthBucket = (ym) => {
    if (!historyMap.has(ym)) {
      historyMap.set(ym, {
        ym,
        incomeCents: 0,
        expenseCents: 0,
        incomeCount: 0,
        expenseCount: 0,
        catCents: new Map(),
      });
    }
    return historyMap.get(ym);
  };
  for (const inc of effectiveAllIncome) {
    const ym = String(inc.income_date ?? inc.incomeDate ?? '').slice(0, 7);
    if (!/^\d{4}-\d{2}$/.test(ym)) continue;
    const b = ensureMonthBucket(ym);
    b.incomeCents += toCents(inc.amount);
    b.incomeCount += 1;
  }
  for (const exp of effectiveAllExpenses) {
    const ym = String(exp.expense_date ?? exp.expenseDate ?? '').slice(0, 7);
    if (!/^\d{4}-\d{2}$/.test(ym)) continue;
    const b = ensureMonthBucket(ym);
    const cents = toCents(exp.amount);
    b.expenseCents += cents;
    b.expenseCount += 1;
    const catName = resolveCategoryName(exp, categoryMap);
    b.catCents.set(catName, (b.catCents.get(catName) || 0) + cents);
  }
  const monthlyHistory = Array.from(historyMap.values())
    .sort((a, b) => a.ym.localeCompare(b.ym))
    .map((m) => {
      let topCat = '—';
      let topCatCents = -1;
      for (const [catName, cCents] of m.catCents.entries()) {
        if (cCents > topCatCents) {
          topCatCents = cCents;
          topCat = catName;
        }
      }
      const netCents = m.incomeCents - m.expenseCents;
      const incomeAmt = fromCents(m.incomeCents);
      const expenseAmt = fromCents(m.expenseCents);
      const netAmt = fromCents(netCents);
      const savingsRate =
        m.incomeCents > 0 ? `${((netCents / m.incomeCents) * 100).toFixed(1)}%` : 'N/A';
      return {
        ym: m.ym,
        income: incomeAmt,
        expenses: expenseAmt,
        net: netAmt,
        savingsRate,
        incomeCount: m.incomeCount,
        expenseCount: m.expenseCount,
        topCategory: topCatCents > 0 ? `${topCat} (${formatPhp(fromCents(topCatCents))})` : '—',
      };
    });

  // Category & Payment Method breakdowns (selected month + all-time)
  const catTotalsMap = new Map();
  let totalMonthExpenseCents = 0;
  for (const exp of safeExpenses) {
    const cents = toCents(exp.amount);
    totalMonthExpenseCents += cents;
    const catName = resolveCategoryName(exp, categoryMap);
    const bucket = resolveExpenseBucket(
      exp,
      catName,
      activeVariableBills,
      ruleById,
      utilitiesBudgetActive,
    );
    const existing = catTotalsMap.get(catName) || {
      categoryName: catName,
      cents: 0,
      count: 0,
      buckets: new Set(),
    };
    existing.cents += cents;
    existing.count += 1;
    existing.buckets.add(bucket);
    catTotalsMap.set(catName, existing);
  }
  const categoryBreakdown = Array.from(catTotalsMap.values())
    .sort((a, b) => b.cents - a.cents || a.categoryName.localeCompare(b.categoryName))
    .map((row) => ({
      categoryName: row.categoryName,
      amount: fromCents(row.cents),
      count: row.count,
      avgPerTx: row.count > 0 ? fromCents(Math.round(row.cents / row.count)) : 0,
      prior3MoAvg: prior3MoCategoryAvgMap.get(row.categoryName) ?? 0,
      buckets: Array.from(row.buckets),
    }));

  const pmTotalsMap = new Map();
  const ensurePmEntry = (label, type) => {
    const key = `${label}|${type}`;
    if (!pmTotalsMap.has(key)) {
      pmTotalsMap.set(key, {
        label,
        type,
        monthCents: 0,
        monthCount: 0,
        allTimeCents: 0,
        allTimeCount: 0,
      });
    }
    return pmTotalsMap.get(key);
  };
  for (const exp of safeExpenses) {
    const entry = ensurePmEntry(
      resolvePaymentMethodName(exp, paymentMethodMap),
      resolvePaymentMethodType(exp, paymentMethodMap),
    );
    entry.monthCents += toCents(exp.amount);
    entry.monthCount += 1;
  }
  for (const exp of effectiveAllExpenses) {
    const entry = ensurePmEntry(
      resolvePaymentMethodName(exp, paymentMethodMap),
      resolvePaymentMethodType(exp, paymentMethodMap),
    );
    entry.allTimeCents += toCents(exp.amount);
    entry.allTimeCount += 1;
  }
  const paymentMethodBreakdown = Array.from(pmTotalsMap.values())
    .sort(
      (a, b) =>
        b.monthCents - a.monthCents ||
        b.allTimeCents - a.allTimeCents ||
        a.label.localeCompare(b.label),
    )
    .map((row) => ({
      label: row.label,
      type: row.type,
      monthAmount: fromCents(row.monthCents),
      monthCount: row.monthCount,
      allTimeAmount: fromCents(row.allTimeCents),
      allTimeCount: row.allTimeCount,
    }));

  // Recurring summary & details
  const vbStatusByRuleId = new Map();
  for (const vb of Array.isArray(safePlan.variableBills) ? safePlan.variableBills : []) {
    if (vb?.rule?.id != null) vbStatusByRuleId.set(vb.rule.id, vb);
  }
  const flexStatusByRuleId = new Map();
  for (const fl of monthProjection.flexibleItems || []) {
    if (fl?.rule?.id != null) flexStatusByRuleId.set(fl.rule.id, fl);
  }
  for (const fl of Array.isArray(safePlan.flexiblePendingItems) ? safePlan.flexiblePendingItems : []) {
    if (fl?.rule?.id != null && !flexStatusByRuleId.has(fl.rule.id)) {
      flexStatusByRuleId.set(fl.rule.id, fl);
    }
  }

  let recurringMonthlyIncomeCents = 0;
  let recurringEssentialMonthlyCents = 0;
  let recurringWantsMonthlyCents = 0;
  let nextUpcomingRule = null;

  const recurringDetails = safeRecurring.map((rule) => {
    const isActive = rule.is_active !== false && rule.isActive !== false;
    const isIncome = String(rule.type || 'expense').toLowerCase() === 'income';
    const expClass = isIncome ? 'income' : resolveRecurringExpenseClass(rule);
    const monthlyEq = normalizeRecurringToMonthly(rule);
    const monthlyCents = toCents(monthlyEq);
    const annualized = fromCents(monthlyCents * 12);
    const nextDue = isActive ? computeNextRecurringDate(rule, safeGeneratedDate) : null;
    const catName =
      rule.categories?.name ??
      rule.categoryName ??
      categoryMap.get(rule.category_id ?? rule.categoryId) ??
      (isIncome ? 'Income' : 'Uncategorized');
    const pmName = isIncome
      ? '—'
      : resolvePaymentMethodName(rule, paymentMethodMap);
    const walletName = resolveWalletName(rule, walletMap);
    const name =
      rule.description ||
      (isIncome ? 'Recurring Income' : catName !== 'Uncategorized' ? catName : 'Recurring Expense');
    const isVar = Boolean(rule.is_variable_bill ?? rule.isVariableBill);
    const wantsPct =
      rule.spillover_wants_pct != null
        ? Number(rule.spillover_wants_pct)
        : rule.spilloverWantsPct != null
          ? Number(rule.spilloverWantsPct)
          : Number(settings.default_spillover_wants_pct ?? 50);

    if (isActive) {
      if (isIncome) {
        recurringMonthlyIncomeCents += monthlyCents;
      } else if (expClass === 'essential') {
        recurringEssentialMonthlyCents += monthlyCents;
      } else {
        recurringWantsMonthlyCents += monthlyCents;
      }
      if (nextDue && (!nextUpcomingRule || nextDue < nextUpcomingRule.nextDue)) {
        nextUpcomingRule = {
          name,
          type: isIncome ? 'Income' : 'Expense',
          amount: Number(rule.amount) || 0,
          nextDue,
        };
      }
    }

    let monthStatus = isActive ? 'Scheduled' : 'Paused';
    if (isActive) {
      if (!isIncome && isVar) {
        const vb = vbStatusByRuleId.get(rule.id);
        if (vb) {
          const statusTag = vb.isSettled ? 'Settled' : 'Open';
          const tail =
            Number(vb.overage || 0) > 0
              ? `Overage ${formatPhp(vb.overage)}`
              : `Leftover ${formatPhp(vb.leftover)}`;
          monthStatus = `${statusTag} · Actual ${formatPhp(vb.actual)} · ${tail}`;
        } else {
          monthStatus = 'Variable Bill (Not due this month)';
        }
      } else if (String(rule.frequency_type ?? rule.frequencyType ?? '').toLowerCase() === 'flexible_monthly') {
        const fl = flexStatusByRuleId.get(rule.id);
        monthStatus = fl?.isSettledThisMonth
          ? `Logged (${formatPhp(fl.postedThisMonth)})`
          : 'Pending (Flexible)';
      } else if (isIncome) {
        const postedMatches = safeIncome.filter((i) => matchesRecurringIncomeRow(i, rule));
        const unpostedCount = (monthProjection.projectedIncome || []).filter(
          (p) => p.recurring_id === rule.id,
        ).length;
        if (postedMatches.length > 0 && unpostedCount === 0) {
          const postedSum = fromCents(postedMatches.reduce((s, r) => s + toCents(r.amount), 0));
          monthStatus = `Posted ${formatPhp(postedSum)} (${postedMatches.length})`;
        } else if (unpostedCount > 0) {
          monthStatus =
            postedMatches.length > 0
              ? `Partial (${postedMatches.length} posted, ${unpostedCount} remaining)`
              : `Unposted (${unpostedCount} due)`;
        } else {
          monthStatus = 'Not due this month';
        }
      } else {
        const postedMatches = safeExpenses.filter(
          (e) => !isEmergencyFundExpense(e) && matchesRecurringExpenseRow(e, rule),
        );
        const unpostedCount = (monthProjection.projectedExpenses || []).filter(
          (p) => p.recurring_id === rule.id,
        ).length;
        if (postedMatches.length > 0 && unpostedCount === 0) {
          const postedSum = fromCents(postedMatches.reduce((s, r) => s + toCents(r.amount), 0));
          monthStatus = `Posted ${formatPhp(postedSum)} (${postedMatches.length})`;
        } else if (unpostedCount > 0) {
          monthStatus =
            postedMatches.length > 0
              ? `Partial (${postedMatches.length} posted, ${unpostedCount} remaining)`
              : `Unposted (${unpostedCount} due)`;
        } else {
          monthStatus = 'Not due this month';
        }
      }
    }

    return {
      id: rule.id ?? null,
      name,
      type: isIncome ? 'Income' : 'Expense',
      isActive,
      classification: isIncome
        ? 'Income'
        : expClass === 'essential'
          ? 'Essential'
          : 'Wants / Non-Essential',
      categoryName: catName,
      paymentMethodName: pmName,
      walletName,
      schedule: formatFrequency(rule),
      rawAmount: Number(rule.amount) || 0,
      monthlyEquivalent: fromCents(monthlyCents),
      annualized,
      isVariableBill: isVar,
      billTypeLabel: isIncome
        ? 'Income'
        : isVar
          ? `Variable Cap (${wantsPct}/${Math.max(0, 100 - wantsPct)})`
          : 'Fixed',
      monthStatus,
      lastPostedDate: String(rule.last_posted_date ?? rule.lastPostedDate ?? '').slice(0, 10) || 'Never',
      nextDueDate: nextDue || '—',
    };
  });

  const activeRecurringExpenses = recurringDetails
    .filter((r) => r.isActive && r.type === 'Expense')
    .sort((a, b) => {
      if (a.classification !== b.classification) {
        return a.classification === 'Essential' ? -1 : 1;
      }
      return toCents(b.monthlyEquivalent) - toCents(a.monthlyEquivalent);
    });
  const activeRecurringIncome = recurringDetails
    .filter((r) => r.isActive && r.type === 'Income')
    .sort((a, b) => toCents(b.monthlyEquivalent) - toCents(a.monthlyEquivalent));
  const pausedRecurringRules = recurringDetails.filter((r) => !r.isActive);

  // Deduplicate selected-month vs historical transactions
  const monthExpenseIds = new Set(safeExpenses.map((e) => e.id).filter((id) => id != null));
  const monthIncomeIds = new Set(safeIncome.map((i) => i.id).filter((id) => id != null));

  const historicalExpenses = effectiveAllExpenses.filter((exp) => {
    if (exp.id != null && monthExpenseIds.has(exp.id)) return false;
    const d = String(exp.expense_date ?? exp.expenseDate ?? '').slice(0, 10);
    return d < monthStartYmd || d > monthEndYmd;
  });
  const historicalIncome = effectiveAllIncome.filter((inc) => {
    if (inc.id != null && monthIncomeIds.has(inc.id)) return false;
    const d = String(inc.income_date ?? inc.incomeDate ?? '').slice(0, 10);
    return d < monthStartYmd || d > monthEndYmd;
  });

  // Historical bucket transfers & historical EF drawdowns
  const historicalTransfers = effectiveBucketTransfers.filter((t) => {
    const d = String(t.transfer_date ?? t.transferDate ?? '').slice(0, 10);
    return !d || d < monthStartYmd || d > monthEndYmd;
  });
  const historicalEfDrawdowns = historicalExpenses.filter((e) => isEmergencyFundExpense(e));

  return {
    safePeriodLabel,
    safeGeneratedDate,
    effectiveYear,
    effectiveMonth,
    monthStartYmd,
    monthEndYmd,
    safePlan,
    prevPlan,
    settings,
    thisMonthCash,
    allTimeCash,
    dashboardData,
    safeWallets,
    safeCategories,
    safePaymentMethods,
    safeSinkingFunds,
    safeExpenses,
    safeIncome,
    effectiveAllExpenses,
    effectiveAllIncome,
    historicalExpenses,
    historicalIncome,
    effectiveBucketTransfers,
    historicalTransfers,
    historicalEfDrawdowns,
    categoryMap,
    walletMap,
    paymentMethodMap,
    sinkingFundMap,
    ruleById,
    activeVariableBills,
    baseGroceryCap,
    baseUtilitiesCap,
    extraUtilitiesIncome,
    monthUtilitiesTransferNet,
    utilitiesBudgetActive,
    effectiveInstallments,
    effectiveCloseout,
    effectiveCardStatements,
    effectiveReminders,
    monthProjection,
    todaySpent,
    trendSeries,
    trendLatest,
    trendPrev,
    paceDeltaText,
    prior3MoCategoryAvgMap,
    monthlyHistory,
    categoryBreakdown,
    totalMonthExpense: fromCents(totalMonthExpenseCents),
    paymentMethodBreakdown,
    recurringSummary: {
      monthlyIncome: fromCents(recurringMonthlyIncomeCents),
      essentialMonthly: fromCents(recurringEssentialMonthlyCents),
      wantsMonthly: fromCents(recurringWantsMonthlyCents),
      totalMonthlyExpense: fromCents(
        recurringEssentialMonthlyCents + recurringWantsMonthlyCents,
      ),
      netMonthly: fromCents(
        recurringMonthlyIncomeCents -
          (recurringEssentialMonthlyCents + recurringWantsMonthlyCents),
      ),
      activeCount: activeRecurring.length,
      pausedCount: pausedRecurring.length,
      nextUpcomingRule,
    },
    activeRecurringExpenses,
    activeRecurringIncome,
    pausedRecurringRules,
    includeAllTimeHistory: Boolean(includeAllTimeHistory),
  };
}

/**
 * Generates a comprehensive, structured Markdown financial report suitable for pasting into
 * any AI assistant (ChatGPT, Claude, Gemini) or downloading/printing. Pure deterministic function.
 */
export function buildAiFinanceMarkdown(params = {}) {
  const b = computeAiExportBundle(params);
  const {
    safePeriodLabel,
    safeGeneratedDate,
    safePlan,
    settings,
    thisMonthCash,
    allTimeCash,
    dashboardData,
    safeWallets,
    safeCategories,
    safePaymentMethods,
    safeSinkingFunds,
    safeExpenses,
    safeIncome,
    historicalExpenses,
    historicalIncome,
    historicalTransfers,
    historicalEfDrawdowns,
    categoryMap,
    walletMap,
    paymentMethodMap,
    sinkingFundMap,
    ruleById,
    activeVariableBills,
    baseGroceryCap,
    baseUtilitiesCap,
    extraUtilitiesIncome,
    monthUtilitiesTransferNet,
    utilitiesBudgetActive,
    effectiveInstallments,
    effectiveCloseout,
    effectiveCardStatements,
    effectiveReminders,
    monthProjection,
    todaySpent,
    trendSeries,
    paceDeltaText,
    prior3MoCategoryAvgMap,
    monthlyHistory,
    categoryBreakdown,
    totalMonthExpense,
    paymentMethodBreakdown,
    recurringSummary,
    activeRecurringExpenses,
    activeRecurringIncome,
    pausedRecurringRules,
    includeAllTimeHistory,
  } = b;

  const lines = [];

  // Header & Configuration
  lines.push(`# Wallet Watch — Complete AI Financial Report (${safePeriodLabel})`);
  lines.push('');
  lines.push(`- **Generated Date:** ${safeGeneratedDate}`);
  lines.push(`- **Reporting Period:** ${safePeriodLabel} (${b.monthStartYmd} to ${b.monthEndYmd})`);
  lines.push(`- **Currency:** PHP (₱)`);
  lines.push(`- **Ledger Start Floor:** ${LEDGER_START_YMD}`);
  lines.push(
    `- **Data Coverage:** ${includeAllTimeHistory ? 'Selected Month + Complete All-Time History' : 'Selected Month Only'}`,
  );

  const efMode = String(settings.emergency_mode ?? settings.emergencyMode ?? 'percent').toLowerCase();
  const efValue = Number(settings.emergency_value ?? settings.emergencyValue ?? 20) || 0;
  const efModeDesc =
    efMode === 'fixed'
      ? `Fixed ${formatPhp(efValue)} / month`
      : `${efValue}% of Left to Allocate`;
  const defaultSpilloverWants =
    Number(settings.default_spillover_wants_pct ?? settings.defaultSpilloverWantsPct ?? 50) || 0;
  const efStarting =
    Number(settings.emergency_current_balance ?? settings.emergencyCurrentBalance ?? 0) || 0;
  const efTarget = Number(settings.emergency_target ?? settings.emergencyTarget ?? 0) || 0;

  lines.push(`- **Emergency Fund Rule:** ${efModeDesc}`);
  lines.push(`- **Base Grocery Budget Cap:** ${formatPhp(baseGroceryCap)}`);
  if (utilitiesBudgetActive || baseUtilitiesCap > 0) {
    lines.push(
      `- **Base Utilities Budget Cap:** ${formatPhp(baseUtilitiesCap)}${utilitiesBudgetActive ? '' : ' (Inactive)'}`,
    );
  }
  lines.push(
    `- **Default Spillover / Auto-Sweep Split:** ${defaultSpilloverWants}% Wants / ${Math.max(0, 100 - defaultSpilloverWants)}% Emergency Fund`,
  );
  lines.push(`- **Emergency Fund Starting Balance:** ${formatPhp(efStarting)}`);
  lines.push(
    `- **Emergency Fund Target:** ${efTarget > 0 ? formatPhp(efTarget) : 'Not set'}`,
  );
  if (safeWallets.length > 0) {
    lines.push(`- **Wallets (${safeWallets.length}):** ${safeWallets.map((w) => w.name).join(', ')}`);
  }
  if (safeCategories.length > 0) {
    lines.push(
      `- **Categories (${safeCategories.length}):** ${safeCategories.map((c) => c.name).join(', ')}`,
    );
  }
  if (safePaymentMethods.length > 0) {
    const ccCount = safePaymentMethods.filter(
      (pm) => String(pm.type || '').toLowerCase() === 'credit',
    ).length;
    const debitCount = safePaymentMethods.filter(
      (pm) => String(pm.type || '').toLowerCase() === 'debit',
    ).length;
    const cashCount = safePaymentMethods.length - ccCount - debitCount;
    lines.push(
      `- **Payment Methods (${safePaymentMethods.length}):** ${ccCount} Credit, ${debitCount} Debit, ${cashCount} Cash/E-Wallet`,
    );
  }
  lines.push('');

  // 1. Dashboard Overview & KPIs
  lines.push('## 1. Dashboard Overview & Key Performance Indicators');
  lines.push('');

  const periodPostedIncome =
    thisMonthCash.postedInflow != null
      ? Number(thisMonthCash.postedInflow) || 0
      : dashboardData?.periodIncome != null
        ? Number(dashboardData.periodIncome) || 0
        : fromCents(safeIncome.reduce((s, i) => s + toCents(i.amount), 0));
  const periodScheduledIncome = Number(thisMonthCash.unpostedRecurringInflow ?? 0) || 0;
  const periodTotalIncome =
    thisMonthCash.inflow != null
      ? Number(thisMonthCash.inflow) || 0
      : fromCents(toCents(periodPostedIncome) + toCents(periodScheduledIncome));
  const periodPostedExpenses =
    thisMonthCash.postedOutflow != null
      ? Number(thisMonthCash.postedOutflow) || 0
      : dashboardData?.periodExpenses != null
        ? Number(dashboardData.periodExpenses) || 0
        : totalMonthExpense;
  const periodNet = fromCents(toCents(periodTotalIncome) - toCents(periodPostedExpenses));
  const periodNetPct =
    periodTotalIncome > 0
      ? `${((periodNet / periodTotalIncome) * 100).toFixed(1)}% net rate`
      : '—';

  const allTimeTotalIncome =
    dashboardData?.allTotalIncome != null
      ? Number(dashboardData.allTotalIncome) || 0
      : Number(allTimeCash.postedInflow ?? 0) || 0;
  const allTimeTotalExpenses =
    dashboardData?.allTotalExpenses != null
      ? Number(dashboardData.allTotalExpenses) || 0
      : Number(allTimeCash.postedOutflow ?? 0) || 0;
  const allTimeNetBalance =
    dashboardData?.netBalance != null
      ? Number(dashboardData.netBalance) || 0
      : fromCents(toCents(allTimeTotalIncome) - toCents(allTimeTotalExpenses));

  const unpaidStatements = effectiveCardStatements.filter(
    (s) => s.hasBillingCycle && !s.isPaid && Number(s.totalAmount || 0) > 0,
  );
  const unpaidStatementsTotal = fromCents(
    unpaidStatements.reduce((sum, s) => sum + toCents(s.totalAmount), 0),
  );

  lines.push(
    buildMarkdownTable(
      ['Dashboard KPI', 'Value', 'Context / Details'],
      [
        [
          'Period Income (Total)',
          formatPhp(periodTotalIncome),
          `Posted ${formatPhp(periodPostedIncome)} · Scheduled Recurring ${formatPhp(periodScheduledIncome)}`,
        ],
        [
          'Period Spent (Posted)',
          formatPhp(periodPostedExpenses),
          periodTotalIncome > 0
            ? `${formatPct(periodPostedExpenses, periodTotalIncome)} of Period Income`
            : `${safeExpenses.length} expense transactions`,
        ],
        ['Period Net Cash Flow', formatSignedPhp(periodNet), periodNetPct],
        ["Today's Spending", formatPhp(todaySpent), `On ${safeGeneratedDate}`],
        [
          'All-Time Cumulative Net',
          formatPhp(allTimeNetBalance),
          `Inflow ${formatPhp(allTimeTotalIncome)} - Outflow ${formatPhp(allTimeTotalExpenses)}`,
        ],
        [
          'Spending Pace (Latest vs Prior Mo)',
          paceDeltaText,
          `Latest ${formatPhp(b.trendLatest)} vs Prior ${formatPhp(b.trendPrev)}`,
        ],
        [
          'Monthly Recurring Expenses Baseline',
          `${formatPhp(recurringSummary.totalMonthlyExpense)}/mo`,
          `Essential ${formatPhp(recurringSummary.essentialMonthly)} · Wants ${formatPhp(recurringSummary.wantsMonthly)} (${formatPhp(fromCents(toCents(recurringSummary.totalMonthlyExpense) * 12))}/yr)`,
        ],
        [
          'Monthly Recurring Income Baseline',
          `${formatPhp(recurringSummary.monthlyIncome)}/mo`,
          recurringSummary.nextUpcomingRule
            ? `Next due: ${recurringSummary.nextUpcomingRule.name} (${recurringSummary.nextUpcomingRule.nextDue}, ${formatPhp(recurringSummary.nextUpcomingRule.amount)})`
            : 'No upcoming schedules',
        ],
        [
          'Active Installments Commitment',
          `${formatPhp(effectiveInstallments.totalMonthlyCommitment)}/mo`,
          `${effectiveInstallments.activeCount} active plan(s) · Remaining ${formatPhp(effectiveInstallments.totalRemainingBalance)}`,
        ],
        [
          'Open / Unpaid Credit Card Statements',
          formatPhp(unpaidStatementsTotal),
          `${unpaidStatements.length} statement(s) with balance`,
        ],
      ],
    ),
  );
  lines.push('');

  // Wallet Balances
  const walletRows = [];
  if (Array.isArray(dashboardData?.walletsData) && dashboardData.walletsData.length > 0) {
    for (const wd of dashboardData.walletsData) {
      const wName = wd.wallet?.name || 'Wallet';
      const pInc = Number(wd.periodIncome || 0);
      const pExp = Number(wd.periodExpenses || 0);
      const tInc = Number(wd.totalIncome || 0);
      const tExp = Number(wd.totalExpenses || 0);
      walletRows.push([
        wName,
        formatPhp(pInc),
        formatPhp(pExp),
        formatSignedPhp(pInc - pExp),
        formatPhp(tInc),
        formatPhp(tExp),
        formatPhp(tInc - tExp),
      ]);
    }
  } else if (safeWallets.length > 0) {
    for (const w of safeWallets) {
      const wExpMonth = fromCents(
        safeExpenses
          .filter((e) => (e.wallet_id ?? e.walletId) === w.id)
          .reduce((s, e) => s + toCents(e.amount), 0),
      );
      const wIncMonth = fromCents(
        safeIncome
          .filter((i) => (i.wallet_id ?? i.walletId) === w.id)
          .reduce((s, i) => s + toCents(i.amount), 0),
      );
      const wExpAll = fromCents(
        b.effectiveAllExpenses
          .filter((e) => (e.wallet_id ?? e.walletId) === w.id)
          .reduce((s, e) => s + toCents(e.amount), 0),
      );
      const wIncAll = fromCents(
        b.effectiveAllIncome
          .filter((i) => (i.wallet_id ?? i.walletId) === w.id)
          .reduce((s, i) => s + toCents(i.amount), 0),
      );
      walletRows.push([
        w.name,
        formatPhp(wIncMonth),
        formatPhp(wExpMonth),
        formatSignedPhp(wIncMonth - wExpMonth),
        formatPhp(wIncAll),
        formatPhp(wExpAll),
        formatPhp(wIncAll - wExpAll),
      ]);
    }
  }
  if (walletRows.length > 0) {
    lines.push('### Wallet Balances');
    lines.push('');
    lines.push(
      buildMarkdownTable(
        [
          'Wallet',
          'Period Income',
          'Period Spent',
          'Period Net',
          'All-Time Income',
          'All-Time Spent',
          'All-Time Balance',
        ],
        walletRows,
      ),
    );
    lines.push('');
  }

  // 6-Month Spending Trend
  lines.push('### 6-Month Spending Trend & Pace');
  lines.push('');
  lines.push(
    buildMarkdownTable(
      ['Month', 'Total Spent', 'MoM Change (₱)', 'MoM Change (%)'],
      trendSeries.map((pt, idx) => {
        if (idx === 0) return [pt.label, formatPhp(pt.total), '—', '—'];
        const prev = trendSeries[idx - 1].total;
        const diff = fromCents(toCents(pt.total) - toCents(prev));
        const pctStr =
          prev > 0 ? `${diff >= 0 ? '+' : ''}${((diff / prev) * 100).toFixed(1)}%` : '—';
        return [pt.label, formatPhp(pt.total), formatSignedPhp(diff), pctStr];
      }),
    ),
  );
  lines.push('');

  // Multi-Month Cashflow History
  if (monthlyHistory.length > 0) {
    lines.push('### Multi-Month Cashflow History (All Recorded Months)');
    lines.push('');
    lines.push(
      buildMarkdownTable(
        [
          'Month',
          'Income',
          'Expenses',
          'Net Cash Flow',
          'Savings Rate',
          'Income Tx',
          'Expense Tx',
          'Top Category',
        ],
        monthlyHistory.map((m) => [
          m.ym,
          formatPhp(m.income),
          formatPhp(m.expenses),
          formatSignedPhp(m.net),
          m.savingsRate,
          String(m.incomeCount),
          String(m.expenseCount),
          m.topCategory,
        ]),
      ),
    );
    lines.push('');
  }

  // Prior 3-Month Category Averages vs This Month
  const monthCatMap = new Map(categoryBreakdown.map((c) => [c.categoryName, c.amount]));
  const avgCategoryNames = new Set([
    ...prior3MoCategoryAvgMap.keys(),
    ...monthCatMap.keys(),
  ]);
  const avgCompareRows = Array.from(avgCategoryNames)
    .map((catName) => {
      const avg3 = prior3MoCategoryAvgMap.get(catName) ?? 0;
      const cur = monthCatMap.get(catName) ?? 0;
      const variance = fromCents(toCents(cur) - toCents(avg3));
      const varPct =
        avg3 > 0
          ? `${variance >= 0 ? '+' : ''}${((variance / avg3) * 100).toFixed(1)}%`
          : cur > 0
            ? 'New'
            : '0.0%';
      return { catName, avg3, cur, variance, varPct };
    })
    .filter((r) => r.avg3 > 0 || r.cur > 0)
    .sort((a, b) => toCents(b.cur) - toCents(a.cur) || toCents(b.avg3) - toCents(a.avg3));

  if (avgCompareRows.length > 0) {
    lines.push('### Prior 3-Month Category Averages vs. This Month');
    lines.push('');
    lines.push(
      buildMarkdownTable(
        ['Category', 'Prior 3-Mo Avg', 'This Month', 'Variance (₱)', 'Variance (%)'],
        avgCompareRows.map((r) => [
          r.catName,
          formatPhp(r.avg3),
          formatPhp(r.cur),
          formatSignedPhp(r.variance),
          r.varPct,
        ]),
      ),
    );
    lines.push('');
  }

  // 2. Cash on Hand Summary
  lines.push('## 2. Cash on Hand Summary');
  lines.push('');
  lines.push(
    buildMarkdownTable(
      ['Metric', 'This Month', 'All Time'],
      [
        [
          'Posted Inflow',
          formatPhp(thisMonthCash.postedInflow),
          formatPhp(allTimeCash.postedInflow),
        ],
        [
          'Unposted Recurring Inflow',
          formatPhp(thisMonthCash.unpostedRecurringInflow),
          formatPhp(allTimeCash.unpostedRecurringInflow),
        ],
        ['Total Inflow', formatPhp(thisMonthCash.inflow), formatPhp(allTimeCash.inflow)],
        [
          'Posted Outflow',
          formatPhp(thisMonthCash.postedOutflow),
          formatPhp(allTimeCash.postedOutflow),
        ],
        [
          'Unposted Recurring Outflow',
          formatPhp(thisMonthCash.unpostedRecurringOutflow),
          formatPhp(allTimeCash.unpostedRecurringOutflow),
        ],
        ['Total Outflow', formatPhp(thisMonthCash.outflow), formatPhp(allTimeCash.outflow)],
        ['Net Balance', formatPhp(thisMonthCash.balance), formatPhp(allTimeCash.balance)],
      ],
    ),
  );
  lines.push('');

  // 3. Monthly Budget Waterfall & Wants Pacing
  const plannedIncome = Number(safePlan.plannedIncome ?? 0) || 0;
  const postedIncome = Number(safePlan.postedIncome ?? 0) || 0;
  const unpostedRecurringIncome = Number(safePlan.unpostedRecurringIncome ?? 0) || 0;
  const priorMonthCarryover = Number(safePlan.priorMonthCarryover ?? 0) || 0;
  const savedForNextMonth = Number(safePlan.savedForNextMonth ?? 0) || 0;
  const committedEssentials = Number(safePlan.committedEssentials ?? 0) || 0;
  const postedEssentialExpenses = Number(safePlan.postedEssentialExpenses ?? 0) || 0;
  const essentialRecurringUnposted = Number(safePlan.essentialRecurringUnposted ?? 0) || 0;
  const essentialVariableBillsReserved =
    Number(safePlan.essentialVariableBillsReserved ?? 0) || 0;
  const sinkingFundMonthly = Number(safePlan.sinkingFundMonthly ?? 0) || 0;

  const extraGroceryIncome = Number(safePlan.extraGroceryIncome ?? 0) || 0;
  const monthGroceryTransferNet = Number(safePlan.monthGroceryTransferNet ?? 0) || 0;
  const effectiveGroceryBudget =
    safePlan.effectiveGroceryBudget != null
      ? Number(safePlan.effectiveGroceryBudget) || 0
      : Math.max(0, baseGroceryCap + extraGroceryIncome + monthGroceryTransferNet);
  const grocerySpent = Number(safePlan.grocerySpent ?? 0) || 0;
  const groceryRemaining =
    safePlan.groceryRemaining != null
      ? Number(safePlan.groceryRemaining) || 0
      : effectiveGroceryBudget - grocerySpent;
  const groceryOverage =
    safePlan.groceryOverage != null
      ? Number(safePlan.groceryOverage) || 0
      : Math.max(0, grocerySpent - effectiveGroceryBudget);

  const effectiveUtilitiesBudget = utilitiesBudgetActive
    ? safePlan.effectiveUtilitiesBudget != null
      ? Number(safePlan.effectiveUtilitiesBudget) || 0
      : Math.max(0, baseUtilitiesCap + extraUtilitiesIncome + monthUtilitiesTransferNet)
    : 0;
  const utilitiesSpent = utilitiesBudgetActive ? Number(safePlan.utilitiesSpent ?? 0) || 0 : 0;
  const utilitiesRemaining = utilitiesBudgetActive
    ? safePlan.utilitiesRemaining != null
      ? Number(safePlan.utilitiesRemaining) || 0
      : Math.max(0, effectiveUtilitiesBudget - utilitiesSpent)
    : 0;
  const utilitiesOverage = utilitiesBudgetActive
    ? safePlan.utilitiesOverage != null
      ? Number(safePlan.utilitiesOverage) || 0
      : Math.max(0, utilitiesSpent - effectiveUtilitiesBudget)
    : 0;

  const moneyLeftToAllocate = Number(safePlan.moneyLeftToAllocate ?? 0) || 0;
  const baseEmergencyAllocation = Number(safePlan.baseEmergencyAllocation ?? 0) || 0;
  const emergencyAllocation = Number(safePlan.emergencyAllocation ?? 0) || 0;
  const autoSweep = safePlan.priorMonthAutoSweep || {};
  const autoSweepTotal = Number(autoSweep.total ?? 0) || 0;
  const autoSweepToWants = Number(autoSweep.toWants ?? 0) || 0;
  const autoSweepToEmergency = Number(autoSweep.toEmergency ?? 0) || 0;

  const extraWantsIncome = Number(safePlan.extraWantsIncome ?? 0) || 0;
  const monthWantsTransferNet = Number(safePlan.monthWantsTransferNet ?? 0) || 0;
  const wantsAllowance = Number(safePlan.wantsAllowance ?? 0) || 0;
  const wantsCommittedAndSpent = Number(safePlan.wantsCommittedAndSpent ?? 0) || 0;
  const postedNonEssentialExpenses = Number(safePlan.postedNonEssentialExpenses ?? 0) || 0;
  const nonEssentialRecurringCommitted =
    Number(safePlan.nonEssentialRecurringCommitted ?? 0) || 0;
  const wantsLeftMonth = Number(safePlan.wantsLeftMonth ?? 0) || 0;
  const wantsPerDay = Number(safePlan.wantsPerDay ?? 0) || 0;
  const wantsPerWeek = Number(safePlan.wantsPerWeek ?? 0) || 0;
  const remainingDaysInMonth = Number(safePlan.remainingDaysInMonth ?? 0) || 0;

  const plannedNotesParts = [
    `Posted ${formatPhp(postedIncome)}`,
    `Unposted Recurring ${formatPhp(unpostedRecurringIncome)}`,
  ];
  if (priorMonthCarryover > 0) {
    plannedNotesParts.push(`Carryover ${formatPhp(priorMonthCarryover)}`);
  }

  const groceryCapNotesParts = [`Base ${formatPhp(baseGroceryCap)}`];
  if (extraGroceryIncome > 0) groceryCapNotesParts.push(`+ Extra ${formatPhp(extraGroceryIncome)}`);
  if (monthGroceryTransferNet !== 0) {
    groceryCapNotesParts.push(
      `Transfers ${monthGroceryTransferNet > 0 ? '+' : ''}${formatPhp(monthGroceryTransferNet)}`,
    );
  }
  const groceryCapNotes =
    groceryCapNotesParts.length > 1 ? groceryCapNotesParts.join(' · ') : 'Base monthly cap';

  const waterfallRows = [
    ['Planned Income', formatPhp(plannedIncome), plannedNotesParts.join(' · ')],
    [
      'Essential Commitments',
      formatPhp(committedEssentials),
      `Posted ${formatPhp(postedEssentialExpenses)} · Unposted ${formatPhp(essentialRecurringUnposted)} · Variable Bills ${formatPhp(essentialVariableBillsReserved)}`,
    ],
    ['Sinking Funds Set-Aside', formatPhp(sinkingFundMonthly), 'Monthly goal contributions'],
    ['Grocery Budget Cap', formatPhp(effectiveGroceryBudget), groceryCapNotes],
    ['Grocery Spent', formatPhp(grocerySpent), 'Posted grocery purchases'],
    [
      groceryOverage > 0 ? 'Grocery Overage' : 'Grocery Remaining',
      groceryOverage > 0 ? formatPhp(-groceryOverage) : formatPhp(groceryRemaining),
      groceryOverage > 0
        ? `Exceeded cap by ${formatPhp(groceryOverage)} (deducted from Wants)`
        : 'Unspent grocery allowance',
    ],
  ];

  if (utilitiesBudgetActive) {
    const utilitiesCapNotesParts = [`Base ${formatPhp(baseUtilitiesCap)}`];
    if (extraUtilitiesIncome > 0) {
      utilitiesCapNotesParts.push(`+ Extra ${formatPhp(extraUtilitiesIncome)}`);
    }
    if (monthUtilitiesTransferNet !== 0) {
      utilitiesCapNotesParts.push(
        `Transfers ${monthUtilitiesTransferNet > 0 ? '+' : ''}${formatPhp(monthUtilitiesTransferNet)}`,
      );
    }
    const utilitiesCapNotes =
      utilitiesCapNotesParts.length > 1 ? utilitiesCapNotesParts.join(' · ') : 'Base monthly cap';

    waterfallRows.push(
      ['Utilities Budget Cap', formatPhp(effectiveUtilitiesBudget), utilitiesCapNotes],
      ['Utilities Spent', formatPhp(utilitiesSpent), 'Posted unlinked bills & utilities'],
      [
        utilitiesOverage > 0 ? 'Utilities Overage' : 'Utilities Remaining',
        utilitiesOverage > 0 ? formatPhp(-utilitiesOverage) : formatPhp(utilitiesRemaining),
        utilitiesOverage > 0
          ? `Exceeded cap by ${formatPhp(utilitiesOverage)} (deducted from Wants)`
          : 'Unspent utilities allowance',
      ],
    );
  }

  waterfallRows.push(
    [
      'Left to Allocate',
      formatPhp(moneyLeftToAllocate),
      baseUtilitiesCap > 0
        ? 'Planned Income - Essentials - Sinking - Base Grocery Cap - Base Utilities Cap'
        : 'Planned Income - Essentials - Sinking - Base Grocery Cap',
    ],
    [
      'Emergency Fund Allocation',
      formatPhp(emergencyAllocation),
      `Base ${formatPhp(baseEmergencyAllocation)}${autoSweepToEmergency > 0 ? ` + Auto-Sweep ${formatPhp(autoSweepToEmergency)}` : ''}`,
    ],
  );

  if (autoSweepTotal > 0) {
    waterfallRows.push([
      'Prior-Month Auto-Sweep',
      formatPhp(autoSweepTotal),
      `To Wants ${formatPhp(autoSweepToWants)} · To Emergency Fund ${formatPhp(autoSweepToEmergency)}`,
    ]);
  }
  if (savedForNextMonth > 0) {
    waterfallRows.push([
      'Saved for Next Month',
      formatPhp(savedForNextMonth),
      'Income allocated to carry over into next month',
    ]);
  }

  const wantsAllowanceNotes = [];
  if (extraWantsIncome > 0) wantsAllowanceNotes.push(`+${formatPhp(extraWantsIncome)} extra Wants`);
  if (autoSweepToWants > 0) wantsAllowanceNotes.push(`+${formatPhp(autoSweepToWants)} auto-sweep`);
  if (monthWantsTransferNet !== 0) {
    wantsAllowanceNotes.push(
      `${monthWantsTransferNet > 0 ? '+' : ''}${formatPhp(monthWantsTransferNet)} bucket transfers`,
    );
  }

  waterfallRows.push(
    [
      'Wants Allowance',
      formatPhp(wantsAllowance),
      wantsAllowanceNotes.length > 0 ? wantsAllowanceNotes.join(' · ') : 'Discretionary pool',
    ],
    [
      'Wants & Subscriptions Spent',
      formatPhp(wantsCommittedAndSpent),
      `Posted ${formatPhp(postedNonEssentialExpenses)} · Scheduled ${formatPhp(nonEssentialRecurringCommitted)}`,
    ],
    [
      'Wants Left This Month',
      formatPhp(wantsLeftMonth),
      `${formatPhp(wantsPerDay)}/day · ${formatPhp(wantsPerWeek)}/week (${remainingDaysInMonth} days left)`,
    ],
  );

  lines.push('## 3. Monthly Budget Waterfall & Wants Pacing');
  lines.push('');
  lines.push(buildMarkdownTable(['Line Item', 'Amount', 'Notes'], waterfallRows));
  lines.push('');

  // Wants Pacing
  const todaySafeBudget = Number(safePlan.todaySafeBudget ?? 0) || 0;
  const wantsSpentToday = Number(safePlan.wantsSpentToday ?? 0) || 0;
  const todayWantsRemaining = Number(safePlan.todayWantsRemaining ?? 0) || 0;
  const weekSafeBudget = Number(safePlan.weekSafeBudget ?? 0) || 0;
  const wantsSpentThisWeek = Number(safePlan.wantsSpentThisWeek ?? 0) || 0;
  const wantsLeftThisWeek = Number(safePlan.wantsLeftThisWeek ?? 0) || 0;
  const weekRange =
    safePlan.weekStartYmd && safePlan.weekEndYmd
      ? ` (${safePlan.weekStartYmd} to ${safePlan.weekEndYmd})`
      : '';
  const wantsPerDayAfterToday = Number(safePlan.wantsPerDayAfterToday ?? 0) || 0;

  lines.push('### Wants Pacing (Today, This Week & Rest of Month)');
  lines.push('');
  lines.push(
    buildMarkdownTable(
      ['Horizon', 'Safe Budget', 'Spent / Committed', 'Remaining', 'Status'],
      [
        [
          'Today',
          formatPhp(todaySafeBudget),
          formatPhp(wantsSpentToday),
          formatPhp(todayWantsRemaining),
          safePlan.isOverToday ? 'Over Today Limit' : 'On Track',
        ],
        [
          `This Week${weekRange}`,
          formatPhp(weekSafeBudget),
          formatPhp(wantsSpentThisWeek),
          formatPhp(wantsLeftThisWeek),
          safePlan.isOverThisWeek ? 'Over Weekly Limit' : 'On Track',
        ],
        [
          `Rest of Month (${remainingDaysInMonth}d)`,
          formatPhp(wantsAllowance),
          formatPhp(wantsCommittedAndSpent),
          formatPhp(wantsLeftMonth),
          `${formatPhp(wantsPerDay)}/day · ${formatPhp(wantsPerWeek)}/wk${wantsPerDayAfterToday > 0 ? ` · ${formatPhp(wantsPerDayAfterToday)}/day after today` : ''}`,
        ],
      ],
    ),
  );
  lines.push('');

  const wantsTodayItems = Array.isArray(safePlan.wantsTodayItems) ? safePlan.wantsTodayItems : [];
  if (wantsTodayItems.length > 0) {
    lines.push(
      `- **Wants Spent Today Breakdown:** ${wantsTodayItems
        .map((it) => `${it.label || it.categoryName || 'Item'} (${formatPhp(it.amount)})`)
        .join(', ')}`,
    );
    lines.push('');
  }

  // Waterfall Line-Item Sub-Breakdowns
  const subBreakdownGroups = [
    ['Budget Income Sources', safePlan.incomeBreakdown],
    ['Essential Commitments Items', safePlan.essentialBreakdown],
    [
      'Grocery Purchases & Adjustments',
      [...(safePlan.groceryBreakdown || []), ...(safePlan.directGroceryItems || [])],
    ],
    ...(utilitiesBudgetActive
      ? [
          [
            'Utilities Purchases & Adjustments',
            [...(safePlan.utilitiesSpentItems || []), ...(safePlan.directUtilitiesItems || [])],
          ],
        ]
      : []),
    ['Wants Allowance Adjustments', safePlan.wantsAllowanceBreakdown],
    ['Wants Spent & Committed Items', safePlan.wantsSpentBreakdown],
    [
      'Prior-Month Auto-Sweep Items',
      (autoSweep.items || []).map((it) => ({
        label: `${it.label} (Wants ${formatPhp(it.toWants)}, EF ${formatPhp(it.toEmergency)})`,
        amount: it.leftover,
        kind: it.kind || 'autosweep',
      })),
    ],
  ].filter(([, list]) => Array.isArray(list) && list.length > 0);

  if (subBreakdownGroups.length > 0) {
    lines.push('### Waterfall Line-Item Breakdowns');
    lines.push('');
    const breakdownRows = [];
    for (const [sectionName, items] of subBreakdownGroups) {
      for (const item of items) {
        breakdownRows.push([
          sectionName,
          item.label || 'Item',
          item.kind || '—',
          formatPhp(item.amount),
        ]);
      }
    }
    lines.push(buildMarkdownTable(['Group', 'Item', 'Kind', 'Amount'], breakdownRows));
    lines.push('');
  }

  const monthBucketTransfers = Array.isArray(safePlan.monthBucketTransfers)
    ? safePlan.monthBucketTransfers
    : [];
  if (monthBucketTransfers.length > 0) {
    lines.push('### Bucket Transfers (This Month)');
    lines.push('');
    lines.push(
      buildMarkdownTable(
        ['Date', 'From Bucket', 'To Bucket', 'Note', 'Amount'],
        monthBucketTransfers.map((t) => [
          String(t.transfer_date ?? t.transferDate ?? '').slice(0, 10) || '—',
          formatBucketEndpoint(
            t.from_bucket ?? t.fromBucket,
            t.from_sinking_fund_id ?? t.fromSinkingFundId,
            sinkingFundMap,
          ),
          formatBucketEndpoint(
            t.to_bucket ?? t.toBucket,
            t.to_sinking_fund_id ?? t.toSinkingFundId,
            sinkingFundMap,
          ),
          t.note || '—',
          formatPhp(t.amount),
        ]),
      ),
    );
    lines.push('');
  }

  if (includeAllTimeHistory && historicalTransfers.length > 0) {
    lines.push('### Historical Bucket Transfers (Other Months)');
    lines.push('');
    lines.push(
      buildMarkdownTable(
        ['Date', 'From Bucket', 'To Bucket', 'Note', 'Amount'],
        historicalTransfers.map((t) => [
          String(t.transfer_date ?? t.transferDate ?? '').slice(0, 10) || '—',
          formatBucketEndpoint(
            t.from_bucket ?? t.fromBucket,
            t.from_sinking_fund_id ?? t.fromSinkingFundId,
            sinkingFundMap,
          ),
          formatBucketEndpoint(
            t.to_bucket ?? t.toBucket,
            t.to_sinking_fund_id ?? t.toSinkingFundId,
            sinkingFundMap,
          ),
          t.note || '—',
          formatPhp(t.amount),
        ]),
      ),
    );
    lines.push('');
  }

  // 4. Month-End Closeout Scorecard & Readiness
  lines.push('## 4. Month-End Closeout Scorecard & Readiness');
  lines.push('');
  if (!effectiveCloseout) {
    lines.push('Closeout scorecard unavailable without a computed monthly budget plan.');
    lines.push('');
  } else {
    const sc = effectiveCloseout.scorecard || {};
    const sw = effectiveCloseout.sweepableLeftovers || {};
    lines.push(
      buildMarkdownTable(
        ['Closeout Metric', 'Value', 'Notes'],
        [
          ['Budgeted Income', formatPhp(sc.income), 'Planned monthly budget income'],
          ['Total Actual Spent', formatPhp(sc.spent), 'Essentials + Variable Bills + Grocery + Utilities + Wants + EF Drawdowns'],
          ['Total Saved / Allocated', formatPhp(sc.saved), 'EF Allocation + Sinking Funds + Direct Savings + Next Month'],
          ['Wants Left', formatPhp(sc.wantsLeft), 'Unspent Wants balance'],
          [
            'Spending vs Prior Month',
            sc.prevSpentDelta != null ? formatSignedPhp(sc.prevSpentDelta) : 'N/A',
            sc.prevSpentDelta != null ? 'Actual spent delta vs prior month' : 'No prior month comparison',
          ],
          [
            'Unsettled Variable Bills',
            String(effectiveCloseout.unsettledVariableBillCount ?? 0),
            (effectiveCloseout.unsettledVariableBillCount ?? 0) > 0
              ? (effectiveCloseout.unsettledVariableBills || [])
                  .map((vb) => vb.rule?.description || 'Variable Bill')
                  .join(', ')
              : 'All settled',
          ],
          [
            'Unsettled Monthly EF Plan to Lock',
            formatPhp(effectiveCloseout.projectedEfRemaining),
            (effectiveCloseout.projectedEfRemaining ?? 0) > 0
              ? 'Pending transfer from Monthly EF Plan -> Emergency Fund'
              : 'Fully locked',
          ],
          [
            'Sweepable Leftovers Total',
            formatPhp(sw.total),
            `Grocery ${formatPhp(sw.grocery)} · Utilities ${formatPhp(sw.utilities)} · Wants ${formatPhp(sw.wants)}`,
          ],
          [
            'Closeout Status',
            effectiveCloseout.isReadyToClose ? 'Ready to Close' : 'Action Needed',
            effectiveCloseout.isReadyToClose
              ? 'All variable bills settled and EF locked'
              : 'Settle open bills or lock remaining EF before closing month',
          ],
        ],
      ),
    );
    lines.push('');
  }

  // 5. Extra, Windfall & Unassigned Income
  lines.push('## 5. Extra, Windfall & Unassigned Income');
  lines.push('');
  lines.push(
    '> Tracked separately outside the base monthly waterfall so windfalls and custom splits do not shift base monthly percentages.',
  );
  lines.push('');

  const extraAllocationItems = Array.isArray(safePlan.extraAllocationItems)
    ? safePlan.extraAllocationItems
    : [];
  const otherCashItems = Array.isArray(safePlan.otherCashItems) ? safePlan.otherCashItems : [];
  const extraAllocationsTotal = Number(safePlan.extraAllocationsTotal ?? 0) || 0;
  const otherCashTotal = Number(safePlan.otherCashTotal ?? 0) || 0;

  if (extraAllocationItems.length === 0 && otherCashItems.length === 0) {
    lines.push('No extra, windfall, or unassigned income recorded for this month.');
    lines.push('');
  } else {
    lines.push(
      `- **Extra / Windfall Allocated Total:** ${formatPhp(extraAllocationsTotal)}`,
    );
    if (savedForNextMonth > 0) {
      lines.push(`- **Saved for Next Month Total:** ${formatPhp(savedForNextMonth)}`);
    }
    lines.push(`- **Unassigned (Decide Later) Total:** ${formatPhp(otherCashTotal)}`);
    lines.push('');

    if (extraAllocationItems.length > 0) {
      lines.push('### Extra & Windfall Allocations');
      lines.push('');
      lines.push(
        buildMarkdownTable(
          ['Date', 'Source / Label', 'Destination Target', 'Amount'],
          extraAllocationItems.map((item) => [
            item.date || '—',
            item.label || 'Extra Income',
            TARGET_LABELS[item.target] || item.target || 'Extra',
            formatPhp(item.amount),
          ]),
        ),
      );
      lines.push('');
    }

    if (otherCashItems.length > 0) {
      lines.push('### Unassigned Cash (Decide Later)');
      lines.push('');
      lines.push(
        buildMarkdownTable(
          ['Date', 'Source / Label', 'Status', 'Amount'],
          otherCashItems.map((item) => [
            item.date || '—',
            item.label || 'Unassigned Income',
            'Unassigned (Outside Waterfall)',
            formatPhp(item.amount),
          ]),
        ),
      );
      lines.push('');
    }
  }

  // 6. Emergency Fund Health, Source Attribution & Runway
  lines.push('## 6. Emergency Fund Health, Source Attribution & Runway');
  lines.push('');

  const allTimeDirectEf = Number(safePlan.allTimeDirectEmergencyIncome ?? 0) || 0;
  const monthDirectEf = Number(safePlan.monthDirectEmergencyIncome ?? 0) || 0;
  const allTimeEfNetTransfer = Number(safePlan.allTimeEfNetTransfer ?? 0) || 0;
  const monthEfLockedFromPlan = Number(safePlan.monthEfLockedFromPlan ?? 0) || 0;
  const monthEfSpent = Number(safePlan.monthEmergencyFundSpent ?? 0) || 0;
  const allTimeEfSpent = Number(safePlan.allTimeEmergencyFundSpent ?? 0) || 0;
  const settledEfBalance =
    safePlan.settledEmergencyBalance != null
      ? Number(safePlan.settledEmergencyBalance) || 0
      : safePlan.effectiveEmergencyBalance != null
        ? Number(safePlan.effectiveEmergencyBalance) || 0
        : efStarting + allTimeDirectEf + allTimeEfNetTransfer - allTimeEfSpent;
  const monthEmergencyPlanRemaining =
    safePlan.monthEmergencyPlanRemaining != null
      ? Number(safePlan.monthEmergencyPlanRemaining) || 0
      : Math.max(0, emergencyAllocation - monthEfLockedFromPlan);
  const projectedEfBalance =
    safePlan.projectedEmergencyBalance != null
      ? Number(safePlan.projectedEmergencyBalance) || 0
      : settledEfBalance + monthEmergencyPlanRemaining;

  const utilitiesBurnPart = utilitiesBudgetActive ? baseUtilitiesCap : 0;
  const monthlyEssentialBurn = committedEssentials + baseGroceryCap + utilitiesBurnPart;
  const runwayMonths =
    monthlyEssentialBurn > 0 ? settledEfBalance / monthlyEssentialBurn : null;
  const projectedRunwayMonths =
    monthlyEssentialBurn > 0 ? projectedEfBalance / monthlyEssentialBurn : null;
  const efFundedPct = efTarget > 0 ? (settledEfBalance / efTarget) * 100 : null;

  const burnDetailParts = [
    `Essentials ${formatPhp(committedEssentials)}`,
    `Grocery Cap ${formatPhp(baseGroceryCap)}`,
  ];
  if (utilitiesBurnPart > 0) {
    burnDetailParts.push(`Utilities Cap ${formatPhp(utilitiesBurnPart)}`);
  }

  lines.push(
    buildMarkdownTable(
      ['Metric', 'Value'],
      [
        ['Starting / Base EF Balance', formatPhp(efStarting)],
        [
          'Direct EF Deposits (All Time)',
          `${formatPhp(allTimeDirectEf)}${monthDirectEf > 0 ? ` (${formatPhp(monthDirectEf)} this month)` : ''}`,
        ],
        [
          'EF Bucket Transfers (All Time Net)',
          `${formatPhp(allTimeEfNetTransfer)}${monthEfLockedFromPlan > 0 ? ` (${formatPhp(monthEfLockedFromPlan)} locked from monthly plan)` : ''}`,
        ],
        ['EF Drawdowns (This Month)', formatPhp(monthEfSpent)],
        ['EF Drawdowns (All Time)', formatPhp(allTimeEfSpent)],
        ['Settled EF Balance', formatPhp(settledEfBalance)],
        [
          'Unsettled Monthly EF Plan Remaining',
          formatPhp(monthEmergencyPlanRemaining),
        ],
        [
          'Projected EF Balance',
          `${formatPhp(projectedEfBalance)} (Settled ${formatPhp(settledEfBalance)} + Unsettled Monthly Plan ${formatPhp(monthEmergencyPlanRemaining)})`,
        ],
        [
          'EF Target & % Funded',
          efTarget > 0
            ? `${formatPhp(efTarget)} (${efFundedPct.toFixed(1)}% funded)`
            : 'Not set',
        ],
        [
          'Monthly Essential Burn',
          `${formatPhp(monthlyEssentialBurn)} (${burnDetailParts.join(' + ')})`,
        ],
        [
          'Estimated Runway in Months (Settled)',
          runwayMonths != null
            ? `${runwayMonths.toFixed(1)} months`
            : 'N/A (₱0.00 monthly essential burn)',
        ],
        [
          'Estimated Runway in Months (Projected)',
          projectedRunwayMonths != null
            ? `${projectedRunwayMonths.toFixed(1)} months`
            : 'N/A (₱0.00 monthly essential burn)',
        ],
      ],
    ),
  );
  lines.push('');

  const efSourceItems = Array.isArray(safePlan.emergencySourceBreakdown)
    ? safePlan.emergencySourceBreakdown
    : [];
  const efDirectItems = Array.isArray(safePlan.emergencyDirectItems)
    ? safePlan.emergencyDirectItems
    : [];
  if (efSourceItems.length > 0 || efDirectItems.length > 0) {
    lines.push('### Emergency Fund Contribution by Income Source');
    lines.push('');
    const sourceRows = [
      ...efSourceItems.map((src) => [
        src.date || '—',
        src.label || 'Income Source',
        src.kind || 'budget',
        formatPhp(src.incomeAmount),
        formatPhp(src.allocatableAmount),
        formatPhp(src.efAmount),
      ]),
      ...efDirectItems.map((d) => [
        d.date || '—',
        d.label || 'Direct EF Deposit',
        'direct',
        formatPhp(d.amount),
        formatPhp(d.amount),
        formatPhp(d.amount),
      ]),
    ];
    lines.push(
      buildMarkdownTable(
        ['Date', 'Source', 'Type', 'Income Amount', 'Allocatable', 'EF Contribution'],
        sourceRows,
      ),
    );
    lines.push('');
  }

  const efSpentItems = Array.isArray(safePlan.emergencyFundSpentItems)
    ? safePlan.emergencyFundSpentItems
    : [];
  if (efSpentItems.length > 0) {
    lines.push('### Emergency Fund Drawdowns (This Month)');
    lines.push('');
    lines.push(
      buildMarkdownTable(
        ['Date', 'Reason / Description', 'Category', 'Amount'],
        efSpentItems.map((item) => [
          item.date || '—',
          item.label || 'Emergency Fund Expense',
          item.categoryName || 'Uncategorized',
          formatPhp(item.amount),
        ]),
      ),
    );
    lines.push('');
  }

  if (includeAllTimeHistory && historicalEfDrawdowns.length > 0) {
    lines.push('### Historical Emergency Fund Drawdowns (Other Months)');
    lines.push('');
    lines.push(
      buildMarkdownTable(
        ['Date', 'Reason / Description', 'Category', 'Amount'],
        historicalEfDrawdowns.map((exp) => [
          String(exp.expense_date ?? exp.expenseDate ?? '').slice(0, 10) || '—',
          exp.description || resolveCategoryName(exp, categoryMap),
          resolveCategoryName(exp, categoryMap),
          formatPhp(exp.amount),
        ]),
      ),
    );
    lines.push('');
  }

  // 7. Category & Payment Method Spending Analysis
  lines.push('## 7. Category & Payment Method Spending Analysis');
  lines.push('');
  lines.push('### All Categories Spending Breakdown (Selected Month)');
  lines.push('');

  if (categoryBreakdown.length === 0) {
    lines.push('No expenses recorded for this month.');
    lines.push('');
  } else {
    lines.push(
      buildMarkdownTable(
        ['Category', 'Amount', '% of Total', 'Count', 'Avg / Tx', 'Prior 3-Mo Avg', 'Bucket'],
        categoryBreakdown.map((row) => [
          row.categoryName,
          formatPhp(row.amount),
          formatPct(row.amount, totalMonthExpense),
          String(row.count),
          formatPhp(row.avgPerTx),
          formatPhp(row.prior3MoAvg),
          row.buckets.join(', '),
        ]),
      ),
    );
    lines.push('');
  }

  const wantsBreakdown = Array.isArray(safePlan.wantsCategoryBreakdown)
    ? safePlan.wantsCategoryBreakdown
    : [];
  lines.push('### Categories Inside Wants');
  lines.push('');
  if (wantsBreakdown.length === 0) {
    lines.push('No Wants spending or non-essential recurring commitments recorded this month.');
    lines.push('');
  } else {
    lines.push(
      buildMarkdownTable(
        ['Category', 'Count', 'Amount', '% of Wants Spent'],
        wantsBreakdown.map((item) => [
          item.categoryName || 'Uncategorized',
          String(item.count ?? 0),
          formatPhp(item.amount),
          formatPct(item.amount, wantsCommittedAndSpent),
        ]),
      ),
    );
    lines.push('');
  }

  lines.push('### Spending by Payment Method (This Month & All Time)');
  lines.push('');
  if (paymentMethodBreakdown.length === 0) {
    lines.push('No payment method spending recorded.');
    lines.push('');
  } else {
    lines.push(
      buildMarkdownTable(
        ['Payment Method', 'Type', 'This Month', '% of Month', 'Month Tx', 'All Time', 'All-Time Tx'],
        paymentMethodBreakdown.map((row) => [
          row.label,
          row.type,
          formatPhp(row.monthAmount),
          formatPct(row.monthAmount, totalMonthExpense),
          String(row.monthCount),
          formatPhp(row.allTimeAmount),
          String(row.allTimeCount),
        ]),
      ),
    );
    lines.push('');
  }

  if (safeExpenses.length > 0) {
    const top10 = [...safeExpenses]
      .sort((a, b) => toCents(b.amount) - toCents(a.amount))
      .slice(0, 10);
    lines.push('### Top 10 Largest Expenses (Selected Month)');
    lines.push('');
    lines.push(
      buildMarkdownTable(
        ['Date', 'Description', 'Category', 'Payment Method', 'Bucket', 'Amount'],
        top10.map((exp) => {
          const catName = resolveCategoryName(exp, categoryMap);
          return [
            String(exp.expense_date ?? exp.expenseDate ?? '').slice(0, 10) || '—',
            exp.description || catName,
            catName,
            resolvePaymentMethodName(exp, paymentMethodMap),
            resolveExpenseBucket(
              exp,
              catName,
              activeVariableBills,
              ruleById,
              utilitiesBudgetActive,
            ),
            formatPhp(exp.amount),
          ];
        }),
      ),
    );
    lines.push('');
  }

  // 8. Recurring Income, Recurring Expenses & Variable Bills
  lines.push('## 8. Recurring Income, Recurring Expenses & Variable Bills');
  lines.push('');

  lines.push('### Recurring Cashflow Summary (Normalized Monthly & Annualized)');
  lines.push('');
  lines.push(
    buildMarkdownTable(
      ['Recurring Group', 'Monthly Equivalent', 'Annualized (×12)', 'Active Rules'],
      [
        [
          'Recurring Income',
          formatPhp(recurringSummary.monthlyIncome),
          formatPhp(fromCents(toCents(recurringSummary.monthlyIncome) * 12)),
          String(activeRecurringIncome.length),
        ],
        [
          'Essential Recurring Expenses',
          formatPhp(recurringSummary.essentialMonthly),
          formatPhp(fromCents(toCents(recurringSummary.essentialMonthly) * 12)),
          String(activeRecurringExpenses.filter((r) => r.classification === 'Essential').length),
        ],
        [
          'Non-Essential / Wants Subscriptions',
          formatPhp(recurringSummary.wantsMonthly),
          formatPhp(fromCents(toCents(recurringSummary.wantsMonthly) * 12)),
          String(
            activeRecurringExpenses.filter((r) => r.classification !== 'Essential').length,
          ),
        ],
        [
          'Total Active Recurring Expenses',
          formatPhp(recurringSummary.totalMonthlyExpense),
          formatPhp(fromCents(toCents(recurringSummary.totalMonthlyExpense) * 12)),
          String(activeRecurringExpenses.length),
        ],
        [
          'Net Recurring Cashflow',
          formatSignedPhp(recurringSummary.netMonthly),
          formatSignedPhp(fromCents(toCents(recurringSummary.netMonthly) * 12)),
          `${recurringSummary.activeCount} active / ${recurringSummary.pausedCount} paused`,
        ],
      ],
    ),
  );
  lines.push('');

  if (recurringSummary.nextUpcomingRule) {
    lines.push(
      `- **Next Upcoming Recurring Rule:** ${recurringSummary.nextUpcomingRule.name} (${recurringSummary.nextUpcomingRule.type}) on ${recurringSummary.nextUpcomingRule.nextDue} · ${formatPhp(recurringSummary.nextUpcomingRule.amount)}`,
    );
    lines.push('');
  }

  lines.push('### Active Recurring Expenses (Essential & Wants / Subscriptions)');
  lines.push('');
  if (activeRecurringExpenses.length === 0) {
    lines.push('No active recurring expense rules.');
    lines.push('');
  } else {
    lines.push(
      buildMarkdownTable(
        [
          'Name',
          'Class',
          'Category',
          'Payment Method',
          'Wallet',
          'Schedule',
          'Raw Amount',
          'Monthly Eq.',
          'Annualized',
          'Bill Type / Spillover',
          'This Month Status',
          'Last Posted',
          'Next Due',
        ],
        activeRecurringExpenses.map((r) => [
          r.name,
          r.classification,
          r.categoryName,
          r.paymentMethodName,
          r.walletName,
          r.schedule,
          formatPhp(r.rawAmount),
          formatPhp(r.monthlyEquivalent),
          formatPhp(r.annualized),
          r.billTypeLabel,
          r.monthStatus,
          r.lastPostedDate,
          r.nextDueDate,
        ]),
      ),
    );
    lines.push('');
  }

  lines.push('### Active Recurring Income');
  lines.push('');
  if (activeRecurringIncome.length === 0) {
    lines.push('No active recurring income rules.');
    lines.push('');
  } else {
    lines.push(
      buildMarkdownTable(
        [
          'Name',
          'Wallet',
          'Schedule',
          'Raw Amount',
          'Monthly Eq.',
          'Annualized',
          'This Month Status',
          'Last Posted',
          'Next Due',
        ],
        activeRecurringIncome.map((r) => [
          r.name,
          r.walletName,
          r.schedule,
          formatPhp(r.rawAmount),
          formatPhp(r.monthlyEquivalent),
          formatPhp(r.annualized),
          r.monthStatus,
          r.lastPostedDate,
          r.nextDueDate,
        ]),
      ),
    );
    lines.push('');
  }

  lines.push('### Paused / Inactive Recurring Rules');
  lines.push('');
  if (pausedRecurringRules.length === 0) {
    lines.push('No paused recurring rules.');
    lines.push('');
  } else {
    lines.push(
      buildMarkdownTable(
        ['Name', 'Type', 'Class', 'Category', 'Schedule', 'Amount', 'Monthly Eq.', 'Last Posted', 'Status'],
        pausedRecurringRules.map((r) => [
          r.name,
          r.type,
          r.classification,
          r.categoryName,
          r.schedule,
          formatPhp(r.rawAmount),
          formatPhp(r.monthlyEquivalent),
          r.lastPostedDate,
          'Paused',
        ]),
      ),
    );
    lines.push('');
  }

  const remainingScheduledRows = [
    ...(monthProjection.projectedIncome || []).map((inc) => ({
      date: String(inc.income_date || '').slice(0, 10) || '—',
      type: 'Income',
      name: inc.description || 'Recurring Income',
      detail: 'Budget Income',
      amount: inc.amount,
    })),
    ...(monthProjection.projectedExpenses || []).map((exp) => {
      const catName = resolveCategoryName(exp, categoryMap);
      return {
        date: String(exp.expense_date || '').slice(0, 10) || '—',
        type: 'Expense',
        name: exp.description || catName,
        detail: `${exp.expense_class === 'essential' ? 'Essential' : 'Wants'} · ${catName}`,
        amount: exp.amount,
      };
    }),
  ].sort((a, b) => a.date.localeCompare(b.date));

  const flexibleItems = monthProjection.flexibleItems || [];
  lines.push("### This Month's Remaining Unposted Recurring & Flexible Checklist");
  lines.push('');
  if (remainingScheduledRows.length === 0 && flexibleItems.length === 0) {
    lines.push('All scheduled recurring items for this month have been posted.');
    lines.push('');
  } else {
    if (remainingScheduledRows.length > 0) {
      lines.push(
        buildMarkdownTable(
          ['Due Date', 'Type', 'Name', 'Class / Category', 'Amount'],
          remainingScheduledRows.map((row) => [
            row.date,
            row.type,
            row.name,
            row.detail,
            formatPhp(row.amount),
          ]),
        ),
      );
      lines.push('');
    }
    if (flexibleItems.length > 0) {
      lines.push(
        buildMarkdownTable(
          ['Flexible Monthly Item', 'Type', 'Class', 'Target', 'Posted This Month', 'Status'],
          flexibleItems.map((fl) => {
            const r = fl.rule || {};
            const isInc = String(r.type || 'expense').toLowerCase() === 'income';
            const catName =
              r.categories?.name ??
              categoryMap.get(r.category_id ?? r.categoryId) ??
              'Uncategorized';
            return [
              r.description || catName,
              isInc ? 'Income' : 'Expense',
              isInc
                ? 'Income'
                : resolveRecurringExpenseClass(r) === 'essential'
                  ? 'Essential'
                  : 'Wants',
              formatPhp(r.amount),
              formatPhp(fl.postedThisMonth),
              fl.isSettledThisMonth ? 'Logged' : 'Pending',
            ];
          }),
        ),
      );
      lines.push('');
    }
  }

  // 9. Credit Card Billing Cycles & Statements
  lines.push('## 9. Credit Card Billing Cycles & Statements');
  lines.push('');
  const configuredStatements = effectiveCardStatements.filter((s) => s.hasBillingCycle);
  if (configuredStatements.length === 0) {
    lines.push('No credit card billing cycles configured.');
    lines.push('');
  } else {
    lines.push('### Credit Card Statements Summary');
    lines.push('');
    lines.push(
      buildMarkdownTable(
        ['Card', 'Statement', 'Coverage', 'Cut-Off', 'Due Date', 'Status', 'Charges', 'Total'],
        configuredStatements.map((s) => [
          s.cardLabel || 'Credit Card',
          s.label || s.statementKey || '—',
          s.coverageStartYmd && s.cutoffYmd
            ? `${s.coverageStartYmd} to ${s.cutoffYmd}`
            : '—',
          s.cutoffYmd || '—',
          s.dueDateYmd ? `${s.dueDateYmd}${s.isDueEstimated ? ' (est.)' : ''}` : 'Not set',
          STATEMENT_STATUS_LABELS[s.status] || s.status || '—',
          String(s.transactionCount ?? 0),
          formatPhp(s.totalAmount),
        ]),
      ),
    );
    lines.push('');

    const activeStmtWithCharges = configuredStatements.filter(
      (s) => !s.isPaid && Number(s.transactionCount || 0) > 0,
    );
    if (activeStmtWithCharges.length > 0) {
      lines.push('### Unpaid / Active Statement Itemized Charges');
      lines.push('');
      const chargeRows = [];
      for (const stmt of activeStmtWithCharges) {
        for (const tx of stmt.transactions || []) {
          const catName = resolveCategoryName(tx, categoryMap);
          chargeRows.push([
            `${stmt.cardLabel || 'Card'} (${stmt.label || stmt.statementKey})`,
            String(tx.expense_date ?? tx.expenseDate ?? '').slice(0, 10) || '—',
            tx.description || catName,
            catName,
            formatPhp(tx.amount),
          ]);
        }
      }
      if (chargeRows.length > 0) {
        lines.push(
          buildMarkdownTable(
            ['Statement', 'Date', 'Description', 'Category', 'Amount'],
            chargeRows,
          ),
        );
        lines.push('');
      }
    }
  }

  const unconfiguredCards = safePaymentMethods.filter(
    (pm) =>
      String(pm.type || '').toLowerCase() === 'credit' &&
      (pm.statement_cutoff_day ?? pm.statementCutoffDay) == null,
  );
  if (unconfiguredCards.length > 0) {
    lines.push(
      `- **Credit Cards Without Billing Cycle Configured:** ${unconfiguredCards.map((c) => c.label).join(', ')}`,
    );
    lines.push('');
  }

  if (safePaymentMethods.length > 0) {
    lines.push('### Configured Payment Methods Directory');
    lines.push('');
    lines.push(
      buildMarkdownTable(
        ['Label', 'Type', 'Cut-Off Day', 'Due Rule'],
        safePaymentMethods.map((pm) => {
          const cutoff = pm.statement_cutoff_day ?? pm.statementCutoffDay;
          return [
            pm.label || 'Payment Method',
            pm.type || 'cash',
            cutoff != null ? `Day ${cutoff}` : '—',
            formatBillingRule(pm),
          ];
        }),
      ),
    );
    lines.push('');
  }

  // 10. Installment Plans Tracker
  lines.push('## 10. Installment Plans Tracker');
  lines.push('');
  const allPlans = effectiveInstallments?.plans || [];
  if (allPlans.length === 0) {
    lines.push('No multi-month installment plans recorded.');
    lines.push('');
  } else {
    const activePlans = effectiveInstallments.activePlans || [];
    const completedPlans = effectiveInstallments.completedPlans || [];
    lines.push(`- **Active Installment Plans:** ${activePlans.length}`);
    lines.push(
      `- **Total Monthly Installment Commitment:** ${formatPhp(effectiveInstallments.totalMonthlyCommitment)}`,
    );
    lines.push(
      `- **Total Remaining Installment Balance:** ${formatPhp(effectiveInstallments.totalRemainingBalance)}`,
    );
    lines.push(`- **Completed Installment Plans:** ${completedPlans.length}`);
    lines.push('');

    if (activePlans.length > 0) {
      lines.push('### Active Installment Plans');
      lines.push('');
      lines.push(
        buildMarkdownTable(
          [
            'Plan',
            'Category',
            'Payment Method',
            'Progress',
            'Monthly',
            'Total Cost',
            'Remaining',
            'Next Due',
            'Payoff Date',
          ],
          activePlans.map((p) => [
            p.title,
            categoryMap.get(p.categoryId) || p.items?.[0]?.categories?.name || 'Uncategorized',
            p.paymentMethodId
              ? paymentMethodMap.get(p.paymentMethodId)?.label || 'Unassigned'
              : 'Unassigned',
            `${p.paidCount}/${p.totalMonths} paid`,
            formatPhp(p.monthlyAmount),
            formatPhp(p.totalAmount),
            formatPhp(p.remainingBalance),
            p.nextDueDate || '—',
            p.endDate || '—',
          ]),
        ),
      );
      lines.push('');
    }

    if (completedPlans.length > 0) {
      lines.push('### Completed Installment Plans');
      lines.push('');
      lines.push(
        buildMarkdownTable(
          ['Plan', 'Months', 'Total Paid', 'Payoff Date'],
          completedPlans.map((p) => [
            p.title,
            `${p.totalMonths} months`,
            formatPhp(p.totalAmount),
            p.endDate || '—',
          ]),
        ),
      );
      lines.push('');
    }
  }

  // 11. Sinking Funds (Active & Paused)
  lines.push('## 11. Sinking Funds (Active & Paused)');
  lines.push('');
  const planSinkingList = Array.isArray(safePlan.sinkingFundContributions)
    ? safePlan.sinkingFundContributions
    : [];
  const planSinkingById = new Map();
  for (const c of planSinkingList) {
    if (c?.fund?.id != null) planSinkingById.set(c.fund.id, c);
  }

  const allSinkingRows = [];
  if (safeSinkingFunds.length > 0) {
    for (const f of safeSinkingFunds) {
      const c = planSinkingById.get(f.id);
      const isActive = f.is_active !== false && f.isActive !== false;
      const target = Number(f.target_amount ?? f.targetAmount ?? 0) || 0;
      const baseSaved = Number(f.saved_amount ?? f.savedAmount ?? 0) || 0;
      const directAdded = Number(c?.directAdded ?? 0) || 0;
      const transferNet = Number(c?.transferNet ?? 0) || 0;
      const effectiveSaved = c ? Number(c.effectiveSaved ?? baseSaved) || 0 : baseSaved;
      const remaining = c ? Number(c.remainingAmount ?? 0) || 0 : Math.max(0, target - effectiveSaved);
      const override = f.monthly_override ?? f.monthlyOverride;
      const monthlySetAside = c
        ? Number(c.monthlySetAside ?? 0) || 0
        : isActive && override != null && override !== ''
          ? Number(override) || 0
          : 0;
      allSinkingRows.push({
        name: f.name || 'Sinking Fund',
        status: isActive ? 'Active' : 'Paused',
        cadence: f.cadence || 'one_time',
        target,
        baseSaved,
        directAdded,
        transferNet,
        effectiveSaved,
        pctFunded: target > 0 ? `${((effectiveSaved / target) * 100).toFixed(1)}%` : '0.0%',
        remaining,
        targetDate: f.target_date ?? f.targetDate ?? '—',
        monthsLeft: c?.monthsRemaining != null ? String(c.monthsRemaining) : '—',
        monthlySetAside,
      });
    }
  } else if (planSinkingList.length > 0) {
    for (const c of planSinkingList) {
      const f = c.fund || {};
      const target = Number(f.target_amount ?? f.targetAmount ?? 0) || 0;
      const baseSaved = Number(f.saved_amount ?? f.savedAmount ?? 0) || 0;
      const effectiveSaved = Number(c.effectiveSaved ?? baseSaved) || 0;
      allSinkingRows.push({
        name: f.name || 'Sinking Fund',
        status: f.is_active !== false && f.isActive !== false ? 'Active' : 'Paused',
        cadence: f.cadence || 'one_time',
        target,
        baseSaved,
        directAdded: Number(c.directAdded ?? 0) || 0,
        transferNet: Number(c.transferNet ?? 0) || 0,
        effectiveSaved,
        pctFunded: target > 0 ? `${((effectiveSaved / target) * 100).toFixed(1)}%` : '0.0%',
        remaining: Number(c.remainingAmount ?? Math.max(0, target - effectiveSaved)) || 0,
        targetDate: f.target_date ?? f.targetDate ?? '—',
        monthsLeft: c.monthsRemaining != null ? String(c.monthsRemaining) : '—',
        monthlySetAside: Number(c.monthlySetAside ?? 0) || 0,
      });
    }
  }

  if (allSinkingRows.length === 0) {
    lines.push('No sinking funds configured.');
    lines.push('');
  } else {
    lines.push(
      buildMarkdownTable(
        [
          'Goal',
          'Status',
          'Cadence',
          'Target',
          'Base Saved',
          'Direct Added',
          'Transfers Net',
          'Effective Saved',
          '% Funded',
          'Remaining',
          'Target Date',
          'Months Left',
          'Monthly Set-Aside',
        ],
        allSinkingRows.map((sf) => [
          sf.name,
          sf.status,
          sf.cadence,
          formatPhp(sf.target),
          formatPhp(sf.baseSaved),
          formatPhp(sf.directAdded),
          formatSignedPhp(sf.transferNet),
          formatPhp(sf.effectiveSaved),
          sf.pctFunded,
          formatPhp(sf.remaining),
          sf.targetDate || '—',
          sf.monthsLeft,
          formatPhp(sf.monthlySetAside),
        ]),
      ),
    );
    lines.push('');
  }

  // 12. Upcoming Bills & Statement Due Reminders (Next 14 Days)
  lines.push('## 12. Upcoming Bills & Statement Due Reminders (Next 14 Days)');
  lines.push('');
  if (effectiveReminders.length === 0) {
    lines.push('No upcoming bill or credit card statement reminders in the next 14 days.');
    lines.push('');
  } else {
    lines.push(
      buildMarkdownTable(
        ['Due Date', 'Kind', 'Item', 'Amount', 'Logged So Far', 'Days Until Due', 'Status'],
        effectiveReminders.map((rem) => [
          rem.dueDateYmd || '—',
          rem.kind || 'bill',
          rem.title || 'Reminder',
          formatPhp(rem.amount),
          rem.loggedAmount != null ? formatPhp(rem.loggedAmount) : '—',
          rem.daysUntilDue != null ? `${rem.daysUntilDue}d` : '—',
          rem.isOverdue ? 'Overdue' : rem.isDueEstimated ? 'Upcoming (est.)' : 'Upcoming',
        ]),
      ),
    );
    lines.push('');
  }

  // 13. Selected Month Complete Transactions Ledger
  const renderIncomeRows = (rows) =>
    [...rows]
      .sort((a, b) =>
        String(b.income_date ?? b.incomeDate ?? '').localeCompare(
          String(a.income_date ?? a.incomeDate ?? ''),
        ),
      )
      .map((inc) => [
        String(inc.income_date ?? inc.incomeDate ?? '').slice(0, 10) || '—',
        inc.description || 'Income',
        resolveWalletName(inc, walletMap),
        inc.recurring_id ?? inc.recurringId ? 'Yes' : 'No',
        formatIncomeAllocationLabel(inc, sinkingFundMap),
        formatPhp(inc.amount),
      ]);

  const renderExpenseRows = (rows) =>
    [...rows]
      .sort((a, b) =>
        String(b.expense_date ?? b.expenseDate ?? '').localeCompare(
          String(a.expense_date ?? a.expenseDate ?? ''),
        ),
      )
      .map((exp) => {
        const catName = resolveCategoryName(exp, categoryMap);
        const bucket = resolveExpenseBucket(
          exp,
          catName,
          activeVariableBills,
          ruleById,
          utilitiesBudgetActive,
        );
        const clsLabel = resolveExpenseClassLabel(exp, catName, activeVariableBills, ruleById);
        return [
          String(exp.expense_date ?? exp.expenseDate ?? '').slice(0, 10) || '—',
          exp.description || catName,
          catName,
          resolvePaymentMethodName(exp, paymentMethodMap),
          resolveWalletName(exp, walletMap),
          bucket,
          clsLabel,
          formatExpenseFlags(exp),
          formatPhp(exp.amount),
        ];
      });

  lines.push('## 13. Selected Month Complete Transactions Ledger');
  lines.push('');

  lines.push('### Income (Selected Month)');
  lines.push('');
  if (safeIncome.length === 0) {
    lines.push('No income transactions recorded for this month.');
    lines.push('');
  } else {
    lines.push(
      buildMarkdownTable(
        ['Date', 'Description', 'Wallet', 'Recurring', 'Allocation / Split', 'Amount'],
        renderIncomeRows(safeIncome),
      ),
    );
    lines.push('');
  }

  lines.push('### Expenses (Selected Month)');
  lines.push('');
  if (safeExpenses.length === 0) {
    lines.push('No expense transactions recorded for this month.');
    lines.push('');
  } else {
    lines.push(
      buildMarkdownTable(
        [
          'Date',
          'Description',
          'Category',
          'Payment Method',
          'Wallet',
          'Bucket',
          'Class',
          'Flags',
          'Amount',
        ],
        renderExpenseRows(safeExpenses),
      ),
    );
    lines.push('');
  }

  // 14. Full Historical Transactions Archive (Other Months)
  lines.push('## 14. Full Historical Transactions Archive (Other Months)');
  lines.push('');
  if (!includeAllTimeHistory) {
    lines.push('Excluded by export option (selected month only).');
    lines.push('');
  } else if (historicalIncome.length === 0 && historicalExpenses.length === 0) {
    lines.push(
      `All recorded transactions fall within ${safePeriodLabel} (see Section 13 above).`,
    );
    lines.push('');
  } else {
    lines.push('### Historical Income (Other Months)');
    lines.push('');
    if (historicalIncome.length === 0) {
      lines.push('No historical income recorded outside this month.');
      lines.push('');
    } else {
      lines.push(
        buildMarkdownTable(
          ['Date', 'Description', 'Wallet', 'Recurring', 'Allocation / Split', 'Amount'],
          renderIncomeRows(historicalIncome),
        ),
      );
      lines.push('');
    }

    lines.push('### Historical Expenses (Other Months)');
    lines.push('');
    if (historicalExpenses.length === 0) {
      lines.push('No historical expenses recorded outside this month.');
      lines.push('');
    } else {
      lines.push(
        buildMarkdownTable(
          [
            'Date',
            'Description',
            'Category',
            'Payment Method',
            'Wallet',
            'Bucket',
            'Class',
            'Flags',
            'Amount',
          ],
          renderExpenseRows(historicalExpenses),
        ),
      );
      lines.push('');
    }
  }

  // Suggested Analysis Prompt for AI
  lines.push('## Suggested Analysis Prompt for AI');
  lines.push('');
  lines.push(
    '> Analyze my complete Wallet Watch financial report above. Please examine: (1) my net cash flow, true savings rate, and multi-month spending trends vs. 3-month category averages; (2) my recurring expenses & subscription burden (essential vs. Wants, annualized cost, and paused/variable bills); (3) my Wants daily/weekly pacing and category leaks; (4) credit card statement cycles, active installment debt, and upcoming 14-day obligations; (5) Emergency Fund runway against essential burn and sinking fund progress; and (6) 5 concrete, peso-specific adjustments I should make next month.',
  );

  return lines.join('\n');
}

/**
 * Generates a structured, secret-free JSON export containing every Dashboard KPI, trend,
 * recurring rule, budget waterfall, statement, installment, sinking fund, and ledger transaction.
 */
export function buildAiFinanceJson(params = {}) {
  const b = computeAiExportBundle(params);
  const {
    safePeriodLabel,
    safeGeneratedDate,
    effectiveYear,
    effectiveMonth,
    monthStartYmd,
    monthEndYmd,
    safePlan,
    settings,
    thisMonthCash,
    allTimeCash,
    dashboardData,
    safeWallets,
    safeCategories,
    safePaymentMethods,
    safeSinkingFunds,
    safeExpenses,
    safeIncome,
    historicalExpenses,
    historicalIncome,
    effectiveBucketTransfers,
    categoryMap,
    walletMap,
    paymentMethodMap,
    sinkingFundMap,
    ruleById,
    activeVariableBills,
    utilitiesBudgetActive,
    effectiveInstallments,
    effectiveCloseout,
    effectiveCardStatements,
    effectiveReminders,
    monthProjection,
    todaySpent,
    trendSeries,
    trendLatest,
    trendPrev,
    paceDeltaText,
    prior3MoCategoryAvgMap,
    monthlyHistory,
    categoryBreakdown,
    totalMonthExpense,
    paymentMethodBreakdown,
    recurringSummary,
    activeRecurringExpenses,
    activeRecurringIncome,
    pausedRecurringRules,
    includeAllTimeHistory,
  } = b;

  const mapExpenseRow = (exp) => {
    const catName = resolveCategoryName(exp, categoryMap);
    return {
      id: exp.id ?? null,
      date: String(exp.expense_date ?? exp.expenseDate ?? '').slice(0, 10) || null,
      description: exp.description || catName,
      amount: Number(exp.amount) || 0,
      category: catName,
      category_id: exp.category_id ?? exp.categoryId ?? null,
      payment_method: resolvePaymentMethodName(exp, paymentMethodMap),
      payment_method_type: resolvePaymentMethodType(exp, paymentMethodMap),
      payment_method_id: exp.payment_method_id ?? exp.paymentMethodId ?? null,
      wallet: resolveWalletName(exp, walletMap),
      wallet_id: exp.wallet_id ?? exp.walletId ?? null,
      bucket: resolveExpenseBucket(
        exp,
        catName,
        activeVariableBills,
        ruleById,
        utilitiesBudgetActive,
      ),
      expense_class: resolveExpenseClassLabel(exp, catName, activeVariableBills, ruleById),
      is_recurring: Boolean(
        exp.is_recurring || exp.isRecurring || exp.recurring_id || exp.recurringId,
      ),
      recurring_id: exp.recurring_id ?? exp.recurringId ?? null,
      variable_bill_id: exp.variable_bill_id ?? exp.variableBillId ?? null,
      use_emergency_fund: isEmergencyFundExpense(exp),
      installment_group_id: exp.installment_group_id ?? exp.installmentGroupId ?? null,
      installment_index: exp.installment_index ?? exp.installmentIndex ?? null,
      installment_total: exp.installment_total ?? exp.installmentTotal ?? null,
    };
  };

  const mapIncomeRow = (inc) => ({
    id: inc.id ?? null,
    date: String(inc.income_date ?? inc.incomeDate ?? '').slice(0, 10) || null,
    description: inc.description || 'Income',
    amount: Number(inc.amount) || 0,
    wallet: resolveWalletName(inc, walletMap),
    wallet_id: inc.wallet_id ?? inc.walletId ?? null,
    is_recurring: Boolean(inc.recurring_id ?? inc.recurringId),
    recurring_id: inc.recurring_id ?? inc.recurringId ?? null,
    budget_allocation: resolveIncomeAllocation(inc),
    allocation_label: formatIncomeAllocationLabel(inc, sinkingFundMap),
    sinking_fund_id: inc.sinking_fund_id ?? inc.sinkingFundId ?? null,
    allocation_splits: inc.allocation_splits ?? inc.allocationSplits ?? null,
  });

  const payload = {
    schema_version: '2.6.0-ai',
    app: 'Money Tracker (Wallet Watch)',
    period_label: safePeriodLabel,
    generated_date: safeGeneratedDate,
    year: effectiveYear,
    month: effectiveMonth,
    period_start: monthStartYmd,
    period_end: monthEndYmd,
    currency: 'PHP',
    include_all_time_history: includeAllTimeHistory,
    dashboard: {
      period_income: Number(thisMonthCash.inflow ?? dashboardData?.periodIncome ?? 0) || 0,
      period_posted_income: Number(thisMonthCash.postedInflow ?? 0) || 0,
      period_scheduled_income: Number(thisMonthCash.unpostedRecurringInflow ?? 0) || 0,
      period_expenses: Number(thisMonthCash.postedOutflow ?? dashboardData?.periodExpenses ?? totalMonthExpense) || 0,
      today_spent: todaySpent,
      all_time_income: Number(dashboardData?.allTotalIncome ?? allTimeCash.postedInflow ?? 0) || 0,
      all_time_expenses: Number(dashboardData?.allTotalExpenses ?? allTimeCash.postedOutflow ?? 0) || 0,
      all_time_net_balance: Number(dashboardData?.netBalance ?? allTimeCash.balance ?? 0) || 0,
      spending_pace: {
        latest: trendLatest,
        previous: trendPrev,
        delta_text: paceDeltaText,
      },
      trend_6_months: trendSeries,
      prior_3_month_category_averages: Array.from(prior3MoCategoryAvgMap.entries()).map(
        ([category, monthly_avg]) => ({ category, monthly_avg }),
      ),
      multi_month_history: monthlyHistory,
      category_breakdown: categoryBreakdown,
      payment_method_breakdown: paymentMethodBreakdown,
      wallets_summary: (dashboardData?.walletsData || []).map((wd) => ({
        id: wd.wallet?.id ?? null,
        name: wd.wallet?.name ?? 'Wallet',
        period_income: Number(wd.periodIncome || 0),
        period_expenses: Number(wd.periodExpenses || 0),
        period_net: Number(wd.periodNet ?? (Number(wd.periodIncome || 0) - Number(wd.periodExpenses || 0))),
        all_time_income: Number(wd.totalIncome || 0),
        all_time_expenses: Number(wd.totalExpenses || 0),
        all_time_balance: Number(wd.totalIncome || 0) - Number(wd.totalExpenses || 0),
      })),
    },
    cash_on_hand: {
      this_month: thisMonthCash,
      all_time: allTimeCash,
    },
    budget_plan: safePlan,
    budget_settings: settings,
    month_closeout: effectiveCloseout,
    recurring: {
      summary: recurringSummary,
      active_expenses: activeRecurringExpenses,
      active_income: activeRecurringIncome,
      paused_rules: pausedRecurringRules,
      remaining_projected_expenses: monthProjection.projectedExpenses || [],
      remaining_projected_income: monthProjection.projectedIncome || [],
      flexible_checklist: (monthProjection.flexibleItems || []).map((fl) => ({
        rule_id: fl.rule?.id ?? null,
        name: fl.rule?.description || fl.rule?.categories?.name || 'Flexible Item',
        type: fl.rule?.type || 'expense',
        target_amount: Number(fl.rule?.amount || 0),
        posted_this_month: Number(fl.postedThisMonth || 0),
        is_settled: Boolean(fl.isSettledThisMonth),
      })),
    },
    credit_cards: {
      payment_methods: safePaymentMethods.map((pm) => ({
        id: pm.id ?? null,
        label: pm.label || '',
        type: pm.type || 'cash',
        statement_cutoff_day: pm.statement_cutoff_day ?? pm.statementCutoffDay ?? null,
        due_days_after_cutoff: pm.due_days_after_cutoff ?? pm.dueDaysAfterCutoff ?? null,
        payment_due_day: pm.payment_due_day ?? pm.paymentDueDay ?? null,
      })),
      statements: effectiveCardStatements.map((s) => ({
        ...s,
        transactions: (s.transactions || []).map(mapExpenseRow),
      })),
    },
    installments: {
      active_count: effectiveInstallments?.activeCount ?? 0,
      total_monthly_commitment: effectiveInstallments?.totalMonthlyCommitment ?? 0,
      total_remaining_balance: effectiveInstallments?.totalRemainingBalance ?? 0,
      active_plans: (effectiveInstallments?.activePlans || []).map((p) => ({
        ...p,
        items: (p.items || []).map(mapExpenseRow),
      })),
      completed_plans: (effectiveInstallments?.completedPlans || []).map((p) => ({
        ...p,
        items: (p.items || []).map(mapExpenseRow),
      })),
    },
    sinking_funds: safeSinkingFunds,
    bucket_transfers: effectiveBucketTransfers,
    upcoming_reminders: effectiveReminders,
    categories: safeCategories,
    wallets: safeWallets,
    ledgers: {
      selected_month_income: safeIncome.map(mapIncomeRow),
      selected_month_expenses: safeExpenses.map(mapExpenseRow),
      historical_income: includeAllTimeHistory ? historicalIncome.map(mapIncomeRow) : [],
      historical_expenses: includeAllTimeHistory ? historicalExpenses.map(mapExpenseRow) : [],
    },
  };

  return JSON.stringify(payload, null, 2);
}

function escapeHtml(value) {
  return String(value ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

function formatInlineMarkdownHtml(rawText) {
  let safe = escapeHtml(rawText);
  // Restore escaped markdown pipes after HTML escaping
  safe = safe.replace(/\\\|/g, '|');
  safe = safe.replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>');
  safe = safe.replace(/`([^`]+)`/g, '<code>$1</code>');
  return safe;
}

function splitMarkdownTableRow(line) {
  const trimmed = line.trim();
  const inner = trimmed.replace(/^\|/, '').replace(/\|$/, '');
  const cells = [];
  let current = '';
  for (let i = 0; i < inner.length; i += 1) {
    if (inner[i] === '\\' && inner[i + 1] === '|') {
      current += '|';
      i += 1;
    } else if (inner[i] === '|') {
      cells.push(current.trim());
      current = '';
    } else {
      current += inner[i];
    }
  }
  cells.push(current.trim());
  return cells;
}

function isMarkdownTableSeparator(line) {
  const cells = splitMarkdownTableRow(line);
  return cells.length > 0 && cells.every((cell) => /^:?-{3,}:?$/.test(cell));
}

/**
 * Converts a Markdown financial report into a self-contained, XSS-safe, print-ready white-background HTML document.
 */
export function buildAiFinancePrintHtml(markdownReport, periodLabel) {
  const safeTitle = escapeHtml(
    periodLabel ? `Wallet Watch — AI Financial Snapshot (${periodLabel})` : 'Wallet Watch — AI Financial Snapshot',
  );
  const rawLines = String(markdownReport ?? '').split(/\r?\n/);
  const htmlParts = [];

  let i = 0;
  while (i < rawLines.length) {
    const line = rawLines[i];
    const trimmed = line.trim();

    if (!trimmed) {
      i += 1;
      continue;
    }

    if (trimmed.startsWith('### ')) {
      htmlParts.push(`<h3>${formatInlineMarkdownHtml(trimmed.slice(4))}</h3>`);
      i += 1;
      continue;
    }
    if (trimmed.startsWith('## ')) {
      htmlParts.push(`<h2>${formatInlineMarkdownHtml(trimmed.slice(3))}</h2>`);
      i += 1;
      continue;
    }
    if (trimmed.startsWith('# ')) {
      htmlParts.push(`<h1>${formatInlineMarkdownHtml(trimmed.slice(2))}</h1>`);
      i += 1;
      continue;
    }

    if (trimmed.startsWith('> ')) {
      const quoteLines = [];
      while (i < rawLines.length && rawLines[i].trim().startsWith('> ')) {
        quoteLines.push(formatInlineMarkdownHtml(rawLines[i].trim().slice(2)));
        i += 1;
      }
      htmlParts.push(`<blockquote>${quoteLines.join('<br/>')}</blockquote>`);
      continue;
    }

    if (
      trimmed.startsWith('|') &&
      i + 1 < rawLines.length &&
      rawLines[i + 1].trim().startsWith('|') &&
      isMarkdownTableSeparator(rawLines[i + 1])
    ) {
      const headers = splitMarkdownTableRow(trimmed);
      i += 2; // Skip header + separator
      const bodyRows = [];
      while (i < rawLines.length && rawLines[i].trim().startsWith('|')) {
        bodyRows.push(splitMarkdownTableRow(rawLines[i]));
        i += 1;
      }
      const thead = `<thead><tr>${headers.map((h) => `<th>${formatInlineMarkdownHtml(h)}</th>`).join('')}</tr></thead>`;
      const tbody = `<tbody>${bodyRows
        .map(
          (row) =>
            `<tr>${headers.map((_, idx) => `<td>${formatInlineMarkdownHtml(row[idx] ?? '')}</td>`).join('')}</tr>`,
        )
        .join('')}</tbody>`;
      htmlParts.push(`<table>${thead}${tbody}</table>`);
      continue;
    }

    if (/^[-*]\s+/.test(trimmed)) {
      const items = [];
      while (i < rawLines.length && /^[-*]\s+/.test(rawLines[i].trim())) {
        items.push(`<li>${formatInlineMarkdownHtml(rawLines[i].trim().replace(/^[-*]\s+/, ''))}</li>`);
        i += 1;
      }
      htmlParts.push(`<ul>${items.join('')}</ul>`);
      continue;
    }

    if (/^\d+\.\s+/.test(trimmed)) {
      const items = [];
      while (i < rawLines.length && /^\d+\.\s+/.test(rawLines[i].trim())) {
        items.push(`<li>${formatInlineMarkdownHtml(rawLines[i].trim().replace(/^\d+\.\s+/, ''))}</li>`);
        i += 1;
      }
      htmlParts.push(`<ol>${items.join('')}</ol>`);
      continue;
    }

    htmlParts.push(`<p>${formatInlineMarkdownHtml(trimmed)}</p>`);
    i += 1;
  }

  return `<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <title>${safeTitle}</title>
  <style>
    @page {
      size: letter;
      margin: 14mm 14mm 16mm 14mm;
    }
    * {
      box-sizing: border-box;
    }
    body {
      margin: 0;
      padding: 24px 28px;
      background: #ffffff;
      color: #111827;
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif;
      font-size: 11.5pt;
      line-height: 1.5;
    }
    h1 {
      margin: 0 0 10px 0;
      padding-bottom: 10px;
      border-bottom: 2px solid #059669;
      font-size: 18pt;
      font-weight: 700;
      color: #064e3b;
      letter-spacing: -0.02em;
    }
    h2 {
      margin: 20px 0 8px 0;
      padding-bottom: 4px;
      border-bottom: 1px solid #d1d5db;
      font-size: 13pt;
      font-weight: 700;
      color: #065f46;
      page-break-after: avoid;
      break-after: avoid;
    }
    h3 {
      margin: 14px 0 6px 0;
      font-size: 10.5pt;
      font-weight: 700;
      color: #1f2937;
      page-break-after: avoid;
      break-after: avoid;
    }
    p {
      margin: 6px 0 10px 0;
    }
    ul, ol {
      margin: 6px 0 12px 0;
      padding-left: 20px;
    }
    li {
      margin: 3px 0;
    }
    blockquote {
      margin: 8px 0 12px 0;
      padding: 10px 14px;
      border-left: 3px solid #059669;
      background: #f0fdf4;
      color: #14532d;
      border-radius: 0 6px 6px 0;
      font-size: 10.5pt;
    }
    code {
      font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
      font-size: 0.9em;
      background: #f3f4f6;
      padding: 1px 4px;
      border-radius: 4px;
    }
    table {
      width: 100%;
      border-collapse: collapse;
      margin: 8px 0 14px 0;
      font-size: 9.5pt;
    }
    thead {
      display: table-header-group;
    }
    tr {
      page-break-inside: avoid;
      break-inside: avoid;
    }
    th, td {
      border: 1px solid #d1d5db;
      padding: 6px 8px;
      text-align: left;
      vertical-align: top;
    }
    th {
      background: #f3f4f6;
      font-weight: 700;
      color: #111827;
    }
    tbody tr:nth-child(even) td {
      background: #fafafa;
    }
    @media print {
      body {
        padding: 0;
      }
      a {
        color: inherit;
        text-decoration: none;
      }
    }
  </style>
</head>
<body>
${htmlParts.join('\n')}
</body>
</html>`;
}
