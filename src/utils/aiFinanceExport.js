import {
  DEFAULT_BUDGET_SETTINGS,
  isEmergencyFundExpense,
  isGroceryCategory,
  isLinkedRecurringExpense,
  isUtilitiesCategory,
  resolveExpenseClass,
  resolveIncomeAllocation,
  resolveRecurringExpenseClass,
  resolveUniqueVariableBillForCategory,
  toCents,
} from './budgetMath.js';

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

function formatFrequency(rule) {
  const freq = String(rule?.frequency_type ?? rule?.frequencyType ?? 'monthly').toLowerCase();
  if (freq === 'flexible_monthly') return 'Flexible Monthly';
  if (freq === 'semi_annual') return 'Semi-Annual';
  if (freq === 'annual') return 'Annual';
  if (freq === 'interval') {
    const days = Number(rule?.interval_days ?? rule?.intervalDays ?? 0);
    return days > 0 ? `Every ${days} days` : 'Interval';
  }
  if (rule?.end_of_month ?? rule?.endOfMonth) return 'Monthly (End of Month)';
  const dom = rule?.day_of_month ?? rule?.dayOfMonth;
  return dom ? `Monthly (Day ${dom})` : 'Monthly';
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

/**
 * Generates a structured Markdown financial report suitable for pasting into Gemini Web App
 * or downloading as a `.md` snapshot. Pure deterministic function with zero DOM dependencies.
 */
export function buildAiFinanceMarkdown({
  periodLabel,
  generatedDate,
  plan,
  budgetSettings,
  cashOnHand,
  recurring = [],
  sinkingFunds = [],
  monthExpenses = [],
  monthIncome = [],
  categories = [],
} = {}) {
  const safePeriodLabel = String(periodLabel || '').trim() || 'Selected Period';
  const safeGeneratedDate =
    String(generatedDate || '').trim() || new Date().toISOString().slice(0, 10);
  const safePlan = plan && typeof plan === 'object' ? plan : {};
  const settings = {
    ...DEFAULT_BUDGET_SETTINGS,
    ...(safePlan.budgetSettings && typeof safePlan.budgetSettings === 'object'
      ? safePlan.budgetSettings
      : {}),
    ...(budgetSettings && typeof budgetSettings === 'object' ? budgetSettings : {}),
  };

  const safeCash = cashOnHand && typeof cashOnHand === 'object' ? cashOnHand : {};
  const thisMonthCash = safeCash.thisMonth || {};
  const allTimeCash = safeCash.allTime || {};

  const safeRecurring = Array.isArray(recurring) ? recurring.filter(Boolean) : [];
  const safeSinkingFunds = Array.isArray(sinkingFunds) ? sinkingFunds.filter(Boolean) : [];
  const safeExpenses = Array.isArray(monthExpenses) ? monthExpenses.filter(Boolean) : [];
  const safeIncome = Array.isArray(monthIncome) ? monthIncome.filter(Boolean) : [];
  const safeCategories = Array.isArray(categories) ? categories.filter(Boolean) : [];

  const categoryMap = new Map();
  for (const cat of safeCategories) {
    if (cat?.id != null) categoryMap.set(cat.id, cat.name || 'Uncategorized');
  }

  const sinkingFundMap = new Map();
  for (const sf of safeSinkingFunds) {
    if (sf?.id != null) sinkingFundMap.set(sf.id, sf);
  }

  const activeRecurring = safeRecurring.filter(
    (r) => r.is_active !== false && r.isActive !== false,
  );
  const ruleById = new Map();
  const activeVariableBills = [];
  for (const r of activeRecurring) {
    if (r.id != null) ruleById.set(r.id, r);
    const isExpense = String(r.type || 'expense').toLowerCase() === 'expense';
    const isVar = Boolean(r.is_variable_bill ?? r.isVariableBill);
    if (isExpense && isVar) activeVariableBills.push(r);
  }

  const lines = [];

  // Header & Settings
  lines.push(`# Wallet Watch — AI Financial Snapshot (${safePeriodLabel})`);
  lines.push('');
  lines.push(`- **Generated Date:** ${safeGeneratedDate}`);

  const efMode = String(settings.emergency_mode ?? settings.emergencyMode ?? 'percent').toLowerCase();
  const efValue = Number(settings.emergency_value ?? settings.emergencyValue ?? 20) || 0;
  const efModeDesc =
    efMode === 'fixed'
      ? `Fixed ${formatPhp(efValue)} / month`
      : `${efValue}% of Left to Allocate`;
  const baseGroceryCap = Number(
    safePlan.groceryBudget ?? settings.grocery_budget ?? settings.groceryBudget ?? 8000,
  ) || 0;
  const baseUtilitiesCap = Number(
    safePlan.utilitiesBudget ?? settings.utilities_budget ?? settings.utilitiesBudget ?? 0,
  ) || 0;
  const extraUtilitiesIncome = Number(safePlan.extraUtilitiesIncome ?? 0) || 0;
  const monthUtilitiesTransferNet = Number(safePlan.monthUtilitiesTransferNet ?? 0) || 0;
  const utilitiesBudgetActive = Boolean(
    safePlan.utilitiesBudgetActive ??
      (baseUtilitiesCap > 0 || extraUtilitiesIncome > 0 || monthUtilitiesTransferNet > 0),
  );
  const defaultSpilloverWants =
    Number(
      settings.default_spillover_wants_pct ?? settings.defaultSpilloverWantsPct ?? 50,
    ) || 0;
  const efTarget = Number(settings.emergency_target ?? settings.emergencyTarget ?? 0) || 0;

  lines.push(`- **Emergency Fund Rule:** ${efModeDesc}`);
  lines.push(`- **Base Grocery Budget Cap:** ${formatPhp(baseGroceryCap)}`);
  if (utilitiesBudgetActive) {
    lines.push(`- **Base Utilities Budget Cap:** ${formatPhp(baseUtilitiesCap)}`);
  }
  lines.push(
    `- **Default Spillover / Auto-Sweep Split:** ${defaultSpilloverWants}% Wants / ${Math.max(0, 100 - defaultSpilloverWants)}% Emergency Fund`,
  );
  lines.push(
    `- **Emergency Fund Target:** ${efTarget > 0 ? formatPhp(efTarget) : 'Not set'}`,
  );
  lines.push('');

  // 1. Cash on Hand Summary
  lines.push('## 1. Cash on Hand Summary');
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

  // 2. Monthly Budget Waterfall
  const plannedIncome = Number(safePlan.plannedIncome ?? 0) || 0;
  const postedIncome = Number(safePlan.postedIncome ?? 0) || 0;
  const unpostedRecurringIncome = Number(safePlan.unpostedRecurringIncome ?? 0) || 0;
  const priorMonthCarryover = Number(safePlan.priorMonthCarryover ?? 0) || 0;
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

  lines.push('## 2. Monthly Budget Waterfall');
  lines.push('');
  lines.push(buildMarkdownTable(['Line Item', 'Amount', 'Notes'], waterfallRows));
  lines.push('');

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

  // 3. Extra, Windfall & Unassigned Income
  lines.push('## 3. Extra, Windfall & Unassigned Income');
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

  // 4. Emergency Fund Health & Runway
  lines.push('## 4. Emergency Fund Health & Runway');
  lines.push('');

  const startingEfBalance =
    Number(settings.emergency_current_balance ?? settings.emergencyCurrentBalance ?? 0) || 0;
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
        : startingEfBalance + allTimeDirectEf + allTimeEfNetTransfer - allTimeEfSpent;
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
        ['Starting / Base EF Balance', formatPhp(startingEfBalance)],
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
          'Estimated Runway in Months',
          runwayMonths != null
            ? `${runwayMonths.toFixed(1)} months`
            : 'N/A (₱0.00 monthly essential burn)',
        ],
      ],
    ),
  );
  lines.push('');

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

  // 5. Category Spending Breakdown & Bucket Mapping
  lines.push('## 5. Category Spending Breakdown & Bucket Mapping');
  lines.push('');

  const catTotalsMap = new Map();
  let totalMonthExpenseCents = 0;

  for (const exp of safeExpenses) {
    const cents = toCents(exp.amount);
    totalMonthExpenseCents += cents;
    const catName =
      exp.categories?.name ??
      exp.categoryName ??
      categoryMap.get(exp.category_id ?? exp.categoryId) ??
      'Uncategorized';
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

  const categoryRows = Array.from(catTotalsMap.values()).sort((a, b) => {
    if (b.cents !== a.cents) return b.cents - a.cents;
    return a.categoryName.localeCompare(b.categoryName);
  });

  if (categoryRows.length === 0) {
    lines.push('No expenses recorded for this month.');
    lines.push('');
  } else {
    const totalMonthExpense = totalMonthExpenseCents / 100;
    lines.push(
      buildMarkdownTable(
        ['Category', 'Amount', '% of Total', 'Count', 'Bucket'],
        categoryRows.map((row) => {
          const amt = row.cents / 100;
          return [
            row.categoryName,
            formatPhp(amt),
            formatPct(amt, totalMonthExpense),
            String(row.count),
            Array.from(row.buckets).join(', '),
          ];
        }),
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

  // 6. Recurring Commitments & Variable Bills
  lines.push('## 6. Recurring Commitments & Variable Bills');
  lines.push('');

  const vbStatusByRuleId = new Map();
  for (const vb of Array.isArray(safePlan.variableBills) ? safePlan.variableBills : []) {
    if (vb?.rule?.id != null) {
      vbStatusByRuleId.set(vb.rule.id, vb);
    }
  }

  if (activeRecurring.length === 0) {
    lines.push('No active recurring commitments.');
    lines.push('');
  } else {
    lines.push(
      buildMarkdownTable(
        ['Name', 'Type', 'Frequency', 'Amount / Cap', 'Classification', 'Variable Bill Status'],
        activeRecurring.map((rule) => {
          const isIncome = String(rule.type || 'expense').toLowerCase() === 'income';
          const isVar = Boolean(rule.is_variable_bill ?? rule.isVariableBill);
          const vb = vbStatusByRuleId.get(rule.id);
          const name =
            rule.description ||
            rule.categories?.name ||
            categoryMap.get(rule.category_id ?? rule.categoryId) ||
            (isIncome ? 'Recurring Income' : 'Recurring Expense');
          const classification = isIncome
            ? 'Income'
            : resolveRecurringExpenseClass(rule) === 'essential'
              ? 'Essential'
              : 'Wants / Non-Essential';
          let vbStatusText = 'Fixed';
          if (isVar && !isIncome) {
            if (vb) {
              const statusTag = vb.isSettled ? 'Settled' : 'Open';
              const tail =
                Number(vb.overage || 0) > 0
                  ? `Overage ${formatPhp(vb.overage)}`
                  : `Leftover ${formatPhp(vb.leftover)}`;
              vbStatusText = `${statusTag} · Actual ${formatPhp(vb.actual)} · ${tail}`;
            } else {
              vbStatusText = 'Variable Bill (Not due this month)';
            }
          }
          return [
            name,
            isIncome ? 'Income' : 'Expense',
            formatFrequency(rule),
            formatPhp(rule.amount),
            classification,
            vbStatusText,
          ];
        }),
      ),
    );
    lines.push('');
  }

  // 7. Sinking Funds
  lines.push('## 7. Sinking Funds');
  lines.push('');

  const planSinkingList = Array.isArray(safePlan.sinkingFundContributions)
    ? safePlan.sinkingFundContributions
    : [];
  const activeSinkingRows =
    planSinkingList.length > 0
      ? planSinkingList.map((c) => ({
          name: c.fund?.name || 'Sinking Fund',
          target: c.fund?.target_amount ?? c.fund?.targetAmount ?? 0,
          saved: c.effectiveSaved ?? c.fund?.saved_amount ?? c.fund?.savedAmount ?? 0,
          remaining: c.remainingAmount ?? 0,
          targetDate: c.fund?.target_date ?? c.fund?.targetDate ?? '—',
          monthlySetAside: c.monthlySetAside ?? 0,
        }))
      : safeSinkingFunds
          .filter((f) => f.is_active !== false && f.isActive !== false)
          .map((f) => {
            const target = Number(f.target_amount ?? f.targetAmount ?? 0) || 0;
            const saved = Number(f.saved_amount ?? f.savedAmount ?? 0) || 0;
            const override = f.monthly_override ?? f.monthlyOverride;
            return {
              name: f.name || 'Sinking Fund',
              target,
              saved,
              remaining: Math.max(0, target - saved),
              targetDate: f.target_date ?? f.targetDate ?? '—',
              monthlySetAside: override != null && override !== '' ? Number(override) || 0 : 0,
            };
          });

  if (activeSinkingRows.length === 0) {
    lines.push('No active sinking funds.');
    lines.push('');
  } else {
    lines.push(
      buildMarkdownTable(
        ['Goal', 'Target', 'Saved', 'Remaining', 'Target Date', 'Monthly Set-Aside'],
        activeSinkingRows.map((sf) => [
          sf.name,
          formatPhp(sf.target),
          formatPhp(sf.saved),
          formatPhp(sf.remaining),
          sf.targetDate || '—',
          formatPhp(sf.monthlySetAside),
        ]),
      ),
    );
    lines.push('');
  }

  // 8. Month Transactions Ledger
  lines.push('## 8. Month Transactions Ledger');
  lines.push('');

  lines.push('### Income');
  lines.push('');
  if (safeIncome.length === 0) {
    lines.push('No income transactions recorded for this month.');
    lines.push('');
  } else {
    const sortedIncome = [...safeIncome].sort((a, b) =>
      String(b.income_date ?? b.incomeDate ?? '').localeCompare(
        String(a.income_date ?? a.incomeDate ?? ''),
      ),
    );
    lines.push(
      buildMarkdownTable(
        ['Date', 'Description', 'Allocation / Split', 'Amount'],
        sortedIncome.map((inc) => [
          String(inc.income_date ?? inc.incomeDate ?? '').slice(0, 10) || '—',
          inc.description || 'Income',
          formatIncomeAllocationLabel(inc, sinkingFundMap),
          formatPhp(inc.amount),
        ]),
      ),
    );
    lines.push('');
  }

  lines.push('### Expenses');
  lines.push('');
  if (safeExpenses.length === 0) {
    lines.push('No expense transactions recorded for this month.');
    lines.push('');
  } else {
    const sortedExpenses = [...safeExpenses].sort((a, b) =>
      String(b.expense_date ?? b.expenseDate ?? '').localeCompare(
        String(a.expense_date ?? a.expenseDate ?? ''),
      ),
    );
    lines.push(
      buildMarkdownTable(
        ['Date', 'Description', 'Category', 'Bucket / Tag', 'Amount'],
        sortedExpenses.map((exp) => {
          const catName =
            exp.categories?.name ??
            exp.categoryName ??
            categoryMap.get(exp.category_id ?? exp.categoryId) ??
            'Uncategorized';
          const bucket = resolveExpenseBucket(
            exp,
            catName,
            activeVariableBills,
            ruleById,
            utilitiesBudgetActive,
          );
          return [
            String(exp.expense_date ?? exp.expenseDate ?? '').slice(0, 10) || '—',
            exp.description || catName,
            catName,
            bucket,
            formatPhp(exp.amount),
          ];
        }),
      ),
    );
    lines.push('');
  }

  // 9. Suggested Prompt for Gemini
  lines.push('## Suggested Prompt for Gemini');
  lines.push('');
  lines.push(
    '> Analyze my Wallet Watch snapshot above. Please review: (1) my net cash flow and true savings rate (base budget vs extra/windfall allocations), (2) my Emergency Fund health and runway months against my monthly essential burn, (3) any subscription or Wants category spending leaks, and (4) 3 concrete, peso-specific adjustments I should make next month (caps, variable bills, sinking funds, or unassigned cash).',
  );

  return lines.join('\n');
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
