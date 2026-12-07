import test from 'node:test';
import assert from 'node:assert/strict';
import {
  buildAiFinanceJson,
  buildAiFinanceMarkdown,
  buildAiFinancePrintHtml,
  formatPhp,
} from '../src/utils/aiFinanceExport.js';

test('formatPhp formats positive, zero, and negative centavo-exact amounts', () => {
  assert.equal(formatPhp(0), '₱0.00');
  assert.equal(formatPhp(-0), '₱0.00');
  assert.equal(formatPhp(1234.5), '₱1,234.50');
  assert.equal(formatPhp(-1234.56), '-₱1,234.56');
  assert.equal(formatPhp(1000000.05), '₱1,000,000.05');
  assert.equal(formatPhp(null), '₱0.00');
  assert.equal(formatPhp(Number.NaN), '₱0.00');
});

test('buildAiFinanceMarkdown renders all 15 sections, EF runway, bucket tags, and windfall separation', () => {
  const categories = [
    { id: 'cat-rent', name: 'Rent' },
    { id: 'cat-groc', name: 'Grocery' },
    { id: 'cat-health', name: 'Healthcare' },
    { id: 'cat-rest', name: 'Restaurant' },
    { id: 'cat-bills', name: 'Bills' },
  ];

  const sinkingFunds = [
    {
      id: 'sf-1',
      name: 'Japan Trip',
      target_amount: 60000,
      saved_amount: 15000,
      target_date: '2027-06-01',
      is_active: true,
    },
  ];

  const recurring = [
    {
      id: 'rec-sal',
      type: 'income',
      description: 'Monthly Salary',
      amount: 50000,
      frequency_type: 'monthly',
      day_of_month: 15,
      is_active: true,
    },
    {
      id: 'rec-rent',
      type: 'expense',
      description: 'Apartment Rent',
      amount: 12000,
      category_id: 'cat-rent',
      categories: { name: 'Rent' },
      frequency_type: 'monthly',
      day_of_month: 1,
      expense_class: 'essential',
      is_active: true,
    },
    {
      id: 'rec-elec',
      type: 'expense',
      description: 'Meralco Electric',
      amount: 4000,
      category_id: 'cat-bills',
      categories: { name: 'Bills' },
      frequency_type: 'monthly',
      day_of_month: 20,
      expense_class: 'essential',
      is_variable_bill: true,
      spillover_wants_pct: 50,
      is_active: true,
    },
  ];

  const budgetSettings = {
    emergency_mode: 'percent',
    emergency_value: 20,
    emergency_current_balance: 100000,
    emergency_target: 150000,
    default_spillover_wants_pct: 50,
    grocery_budget: 8000,
  };

  const cashOnHand = {
    thisMonth: {
      postedInflow: 55000,
      unpostedRecurringInflow: 0,
      inflow: 55000,
      postedOutflow: 23500,
      unpostedRecurringOutflow: 800,
      outflow: 24300,
      balance: 30700,
    },
    allTime: {
      postedInflow: 180000,
      unpostedRecurringInflow: 0,
      inflow: 180000,
      postedOutflow: 92000,
      unpostedRecurringOutflow: 800,
      outflow: 92800,
      balance: 87200,
    },
  };

  const plan = {
    year: 2026,
    month: 12,
    plannedIncome: 50000,
    postedIncome: 50000,
    unpostedRecurringIncome: 0,
    priorMonthCarryover: 0,
    committedEssentials: 16000,
    postedEssentialExpenses: 12000,
    essentialRecurringUnposted: 0,
    essentialVariableBillsReserved: 4000,
    sinkingFundMonthly: 5000,
    sinkingFundContributions: [
      {
        fund: sinkingFunds[0],
        effectiveSaved: 15000,
        remainingAmount: 45000,
        monthlySetAside: 5000,
        monthsRemaining: 7,
      },
    ],
    groceryBudget: 8000,
    extraGroceryIncome: 1000,
    effectiveGroceryBudget: 9000,
    grocerySpent: 4500,
    groceryRemaining: 4500,
    groceryOverage: 0,
    moneyLeftToAllocate: 21000,
    baseEmergencyAllocation: 4200,
    emergencyAllocation: 4700,
    priorMonthAutoSweep: {
      total: 1000,
      toWants: 500,
      toEmergency: 500,
      groceryLeftover: 1000,
      billsLeftover: 0,
    },
    extraWantsIncome: 2000,
    wantsAllowance: 19300,
    nonEssentialRecurringCommitted: 0,
    postedNonEssentialExpenses: 3800,
    wantsCommittedAndSpent: 3800,
    wantsLeftMonth: 15500,
    remainingDaysInMonth: 10,
    wantsPerDay: 1550,
    wantsPerWeek: 10850,
    allTimeDirectEmergencyIncome: 5000,
    monthDirectEmergencyIncome: 1000,
    monthEmergencyFundSpent: 2000,
    allTimeEmergencyFundSpent: 5000,
    effectiveEmergencyBalance: 100000,
    emergencyFundSpentItems: [
      {
        id: 'exp-ef',
        label: 'Urgent Dental Checkup',
        categoryName: 'Healthcare',
        amount: 2000,
        date: '2026-12-10',
      },
    ],
    extraAllocationsTotal: 4000,
    extraAllocationItems: [
      { id: 'inc-split', label: 'Year-End Freelance (Wants)', amount: 2000, target: 'wants', date: '2026-12-08' },
      { id: 'inc-split', label: 'Year-End Freelance (Grocery)', amount: 1000, target: 'grocery', date: '2026-12-08' },
      { id: 'inc-split', label: 'Year-End Freelance (EF)', amount: 1000, target: 'emergency', date: '2026-12-08' },
    ],
    otherCashTotal: 1000,
    otherCashItems: [
      { id: 'inc-unassigned', label: 'Cash Rebate', amount: 1000, date: '2026-12-12' },
    ],
    wantsCategoryBreakdown: [
      { categoryName: 'Restaurant', amount: 3800, count: 2 },
    ],
    variableBills: [
      {
        rule: recurring[2],
        cap: 4000,
        actual: 3200,
        isSettled: false,
        overage: 0,
        leftover: 0,
      },
    ],
    budgetSettings,
  };

  const monthIncome = [
    {
      id: 'inc-sal',
      income_date: '2026-12-15',
      description: 'Monthly Salary',
      amount: 50000,
      budget_allocation: 'budget',
    },
    {
      id: 'inc-split',
      income_date: '2026-12-08',
      description: 'Year-End Freelance',
      amount: 4000,
      budget_allocation: 'split',
      allocation_splits: { wants: 2000, grocery: 1000, emergency: 1000, sinking: 0, next_month: 0 },
    },
    {
      id: 'inc-unassigned',
      income_date: '2026-12-12',
      description: 'Cash Rebate',
      amount: 1000,
      budget_allocation: 'exclude',
    },
  ];

  const monthExpenses = [
    {
      id: 'exp-rent',
      expense_date: '2026-12-01',
      description: 'Apartment Rent',
      amount: 12000,
      category_id: 'cat-rent',
      is_recurring: true,
      recurring_id: 'rec-rent',
      expense_class: 'essential',
    },
    {
      id: 'exp-elec',
      expense_date: '2026-12-20',
      description: 'Meralco Dec',
      amount: 3200,
      category_id: 'cat-bills',
      variable_bill_id: 'rec-elec',
      expense_class: 'essential',
    },
    {
      id: 'exp-groc',
      expense_date: '2026-12-05',
      description: 'S&R Groceries',
      amount: 4500,
      category_id: 'cat-groc',
    },
    {
      id: 'exp-ef',
      expense_date: '2026-12-10',
      description: 'Urgent Dental Checkup',
      amount: 2000,
      category_id: 'cat-health',
      use_emergency_fund: true,
    },
    {
      id: 'exp-dine',
      expense_date: '2026-12-11',
      description: 'Ramen Night',
      amount: 3800,
      category_id: 'cat-rest',
    },
  ];

  const md = buildAiFinanceMarkdown({
    periodLabel: 'December 2026',
    generatedDate: '2026-12-15',
    plan,
    budgetSettings,
    cashOnHand,
    recurring,
    sinkingFunds,
    monthExpenses,
    monthIncome,
    categories,
  });

  // Verify all 15 sections + prompt
  assert.match(md, /^# Wallet Watch — Complete AI Financial Report \(December 2026\)/m);
  assert.match(md, /^## 1\. Dashboard Overview & Key Performance Indicators/m);
  assert.match(md, /^## 2\. Cash on Hand Summary/m);
  assert.match(md, /^## 3\. Monthly Budget Waterfall & Wants Pacing/m);
  assert.match(md, /^## 4\. Month-End Closeout Scorecard & Readiness/m);
  assert.match(md, /^## 5\. Extra, Windfall & Unassigned Income/m);
  assert.match(md, /^## 6\. Emergency Fund Health, Source Attribution & Runway/m);
  assert.match(md, /^## 7\. Category & Payment Method Spending Analysis/m);
  assert.match(md, /^## 8\. Recurring Income, Recurring Expenses & Variable Bills/m);
  assert.match(md, /^## 9\. Credit Card Billing Cycles & Statements/m);
  assert.match(md, /^## 10\. Installment Plans Tracker/m);
  assert.match(md, /^## 11\. Sinking Funds \(Active & Paused\)/m);
  assert.match(md, /^## 12\. Upcoming Bills & Statement Due Reminders \(Next 14 Days\)/m);
  assert.match(md, /^## 13\. Selected Month Complete Transactions Ledger/m);
  assert.match(md, /^## 14\. Full Historical Transactions Archive \(Other Months\)/m);
  assert.match(md, /^## Suggested Analysis Prompt for AI/m);

  // Verify EF Runway calculation: 100,000 / (16,000 + 8,000) = 4.1666 -> 4.2 months
  assert.ok(md.includes('₱24,000.00'), 'Monthly essential burn should be ₱24,000.00');
  assert.ok(md.includes('4.2 months'), 'Runway should be 4.2 months');
  assert.ok(md.includes('66.7% funded'), 'EF target % should be 66.7% funded');
  assert.ok(md.includes('Urgent Dental Checkup'), 'EF drawdown reason must be listed');

  // Verify bucket tags & Wants category breakdown
  assert.ok(md.includes('| Healthcare | ₱2,000.00 | 7.8% | 1 | ₱2,000.00 | ₱0.00 | Emergency Fund |'));
  assert.ok(md.includes('| Grocery | ₱4,500.00 | 17.6% | 1 | ₱4,500.00 | ₱0.00 | Grocery Budget |'));
  assert.ok(md.includes('| Restaurant | ₱3,800.00 | 14.9% | 1 | ₱3,800.00 | ₱0.00 | Wants |'));
  assert.ok(md.includes('### Categories Inside Wants'));
  assert.ok(md.includes('| Restaurant | 2 | ₱3,800.00 | 100.0% |'));

  // Verify Extra/Windfall separation & Custom Split details
  assert.ok(md.includes('Tracked separately outside the base monthly waterfall'));
  assert.ok(md.includes('Year-End Freelance (Wants)'));
  assert.ok(md.includes('Custom Split (Wants ₱2,000.00, Grocery ₱1,000.00, EF ₱1,000.00)'));
  assert.ok(md.includes('Unassigned (Outside Waterfall)'));
  assert.ok(md.includes('Prior-Month Auto-Sweep'));
});

test('buildAiFinanceMarkdown handles negative balances, zero essential burn, and empty/null inputs safely', () => {
  const emptyMd = buildAiFinanceMarkdown({
    periodLabel: '',
    generatedDate: '2026-12-01',
    plan: null,
    budgetSettings: null,
    cashOnHand: null,
    recurring: undefined,
    sinkingFunds: undefined,
    monthExpenses: undefined,
    monthIncome: undefined,
    categories: undefined,
  });

  assert.ok(emptyMd.includes('# Wallet Watch — Complete AI Financial Report (Selected Period)'));
  assert.ok(emptyMd.includes('No extra, windfall, or unassigned income recorded for this month.'));
  assert.ok(emptyMd.includes('No expenses recorded for this month.'));
  assert.ok(emptyMd.includes('No active recurring expense rules.'));
  assert.ok(emptyMd.includes('No sinking funds configured.'));
  assert.ok(emptyMd.includes('## Suggested Analysis Prompt for AI'));

  // Negative grocery remaining & zero burn
  const negMd = buildAiFinanceMarkdown({
    periodLabel: 'January 2027',
    generatedDate: '2027-01-20',
    plan: {
      committedEssentials: 0,
      groceryBudget: 0,
      grocerySpent: 1500,
      groceryRemaining: -1500,
      groceryOverage: 1500,
      wantsLeftMonth: -250.75,
      effectiveEmergencyBalance: 10000,
    },
    cashOnHand: {
      thisMonth: { balance: -500.25 },
      allTime: { balance: 1000 },
    },
  });

  assert.ok(negMd.includes('-₱500.25'));
  assert.ok(negMd.includes('-₱250.75'));
  assert.ok(negMd.includes('-₱1,500.00'));
  assert.ok(negMd.includes('N/A (₱0.00 monthly essential burn)'));
});

test('buildAiFinancePrintHtml renders Markdown tables/headings/lists and escapes HTML against XSS', () => {
  const maliciousMd = [
    '# Wallet Watch — <script>alert("xss")</script>',
    '',
    '- **Note:** <img src=x onerror=alert(1)>',
    '',
    '## 1. Test Table',
    '',
    '| Item | Amount |',
    '| --- | --- |',
    '| Coffee \\| Latte | ₱180.00 |',
    '| <b>Bold</b> | -₱50.00 |',
    '',
    '> Quote & "check"',
  ].join('\n');

  const html = buildAiFinancePrintHtml(maliciousMd, 'Dec <2026>');

  assert.ok(html.includes('<!DOCTYPE html>'));
  assert.ok(html.includes('@media print'));
  assert.ok(html.includes('<table>'));
  assert.ok(html.includes('<th>Item</th><th>Amount</th>'));
  assert.ok(html.includes('<td>Coffee | Latte</td><td>₱180.00</td>'));
  assert.ok(html.includes('<strong>Note:</strong>'));
  assert.ok(html.includes('<blockquote>Quote &amp; &quot;check&quot;</blockquote>'));

  // Must escape dangerous tags/attributes
  assert.ok(!html.includes('<script>alert("xss")</script>'));
  assert.ok(!html.includes('<img src=x onerror=alert(1)>'));
  assert.ok(!html.includes('<b>Bold</b>'));
  assert.ok(html.includes('&lt;script&gt;alert(&quot;xss&quot;)&lt;/script&gt;'));
  assert.ok(html.includes('&lt;img src=x onerror=alert(1)&gt;'));
  assert.ok(html.includes('&lt;b&gt;Bold&lt;/b&gt;'));
  assert.ok(html.includes('Dec &lt;2026&gt;'));

  // Zero external links/scripts
  assert.ok(!/https?:\/\//i.test(html), 'Print HTML must have zero external URLs');
});

test('buildAiFinanceMarkdown renders Utilities Budget (4A), Settled vs Projected EF (1B), and Bucket Transfers', () => {
  const categories = [
    { id: 'cat-bills', name: 'Bills' },
    { id: 'cat-groc', name: 'Grocery' },
  ];
  const sinkingFunds = [
    {
      id: 'sf-car',
      name: 'Car Reg',
      target_amount: 12000,
      saved_amount: 4000,
      target_date: '2027-06-01',
      is_active: true,
    },
  ];
  const budgetSettings = {
    emergency_mode: 'percent',
    emergency_value: 20,
    emergency_current_balance: 50000,
    emergency_target: 100000,
    default_spillover_wants_pct: 50,
    grocery_budget: 8000,
    utilities_budget: 4000,
  };
  const plan = {
    year: 2027,
    month: 1,
    plannedIncome: 50000,
    postedIncome: 50000,
    committedEssentials: 10000,
    sinkingFundMonthly: 2000,
    groceryBudget: 8000,
    effectiveGroceryBudget: 8000,
    grocerySpent: 5000,
    groceryRemaining: 3000,
    groceryOverage: 0,
    utilitiesBudget: 4000,
    utilitiesBudgetActive: true,
    extraUtilitiesIncome: 500,
    monthUtilitiesTransferNet: 500,
    effectiveUtilitiesBudget: 5000,
    utilitiesSpent: 3200,
    utilitiesRemaining: 1800,
    utilitiesOverage: 0,
    moneyLeftToAllocate: 26000,
    baseEmergencyAllocation: 5200,
    emergencyAllocation: 5200,
    allTimeEfNetTransfer: 2000,
    monthEfLockedFromPlan: 2000,
    monthEmergencyPlanRemaining: 3200,
    settledEmergencyBalance: 52000,
    effectiveEmergencyBalance: 52000,
    projectedEmergencyBalance: 55200,
    monthWantsTransferNet: -500,
    wantsAllowance: 20300,
    wantsCommittedAndSpent: 0,
    wantsLeftMonth: 20300,
    remainingDaysInMonth: 15,
    wantsPerDay: 1353.33,
    wantsPerWeek: 9473.33,
    extraAllocationsTotal: 500,
    extraAllocationItems: [
      { id: 'inc-u', label: 'Electric Share', amount: 500, target: 'utilities', date: '2027-01-05' },
    ],
    monthBucketTransfers: [
      {
        id: 'bt-1',
        transfer_date: '2027-01-12',
        from_bucket: 'monthly_ef_plan',
        to_bucket: 'emergency',
        amount: 2000,
        note: 'Locked first payroll EF',
      },
      {
        id: 'bt-2',
        transfer_date: '2027-01-10',
        from_bucket: 'wants',
        to_bucket: 'utilities',
        amount: 500,
        note: 'Summer AC buffer',
      },
      {
        id: 'bt-3',
        transfer_date: '2027-01-08',
        from_bucket: 'sinking',
        from_sinking_fund_id: 'sf-car',
        to_bucket: 'grocery',
        amount: 300,
        note: 'Top up',
      },
    ],
    budgetSettings,
  };

  const md = buildAiFinanceMarkdown({
    periodLabel: 'January 2027',
    generatedDate: '2027-01-15',
    plan,
    budgetSettings,
    cashOnHand: { thisMonth: {}, allTime: {} },
    sinkingFunds,
    categories,
    monthIncome: [
      { id: 'inc-u', income_date: '2027-01-05', description: 'Electric Share', amount: 500, budget_allocation: 'utilities' },
      {
        id: 'inc-s',
        income_date: '2027-01-06',
        description: 'Bonus Split',
        amount: 1000,
        budget_allocation: 'split',
        allocation_splits: { utilities: 600, wants: 400 },
      },
    ],
    monthExpenses: [
      { id: 'exp-b', expense_date: '2027-01-11', description: 'Meralco', amount: 3200, category_id: 'cat-bills' },
    ],
  });

  // Utilities header & waterfall rows
  assert.ok(md.includes('**Base Utilities Budget Cap:** ₱4,000.00'));
  assert.ok(md.includes('| Utilities Budget Cap | ₱5,000.00 |'));
  assert.ok(md.includes('| Utilities Spent | ₱3,200.00 |'));
  assert.ok(md.includes('| Utilities Remaining | ₱1,800.00 |'));
  assert.ok(md.includes('| Bills | ₱3,200.00 | 100.0% | 1 | ₱3,200.00 | ₱0.00 | Utilities Budget |'));
  assert.ok(md.includes('| 2027-01-05 | Electric Share | Utilities | ₱500.00 |'));
  assert.ok(md.includes('Custom Split (Wants ₱400.00, Utilities ₱600.00)'));

  // Monthly Essential Burn includes Utilities Cap: 10,000 + 8,000 + 4,000 = 22,000 -> 52,000 / 22,000 = 2.4 months
  assert.ok(md.includes('₱22,000.00 (Essentials ₱10,000.00 + Grocery Cap ₱8,000.00 + Utilities Cap ₱4,000.00)'));
  assert.ok(md.includes('2.4 months'));

  // Settled vs Projected EF (1B)
  assert.ok(md.includes('| Settled EF Balance | ₱52,000.00 |'));
  assert.ok(md.includes('| Projected EF Balance | ₱55,200.00 (Settled ₱52,000.00 + Unsettled Monthly Plan ₱3,200.00) |'));
  assert.ok(md.includes('₱2,000.00 (₱2,000.00 locked from monthly plan)'));

  // Bucket Transfers table
  assert.ok(md.includes('### Bucket Transfers (This Month)'));
  assert.ok(md.includes('| 2027-01-12 | Monthly EF Plan | Emergency Fund | Locked first payroll EF | ₱2,000.00 |'));
  assert.ok(md.includes('| 2027-01-10 | Wants | Utilities Budget | Summer AC buffer | ₱500.00 |'));
  assert.ok(md.includes('| 2027-01-08 | Sinking Fund (Car Reg) | Grocery Budget | Top up | ₱300.00 |'));
});

test('buildAiFinanceMarkdown and buildAiFinanceJson export full Dashboard, Recurring (active+paused+annualized), Statements, Installments, and History', () => {
  const wallets = [{ id: 'w-main', name: 'Main Wallet' }];
  const categories = [
    { id: 'cat-rent', name: 'Rent' },
    { id: 'cat-sub', name: 'Subscription' },
    { id: 'cat-rest', name: 'Restaurant' },
    { id: 'cat-tech', name: 'Technology' },
  ];
  const paymentMethods = [
    {
      id: 'pm-rcbc',
      type: 'credit',
      label: 'Credit • RCBC Visa 1234',
      statement_cutoff_day: 8,
      due_days_after_cutoff: 25,
      statement_due_overrides: {},
    },
    { id: 'pm-cash', type: 'cash', label: 'GCash' },
  ];
  const recurring = [
    {
      id: 'rec-sal',
      type: 'income',
      description: 'Monthly Payroll',
      amount: 60000,
      wallet_id: 'w-main',
      frequency_type: 'monthly',
      day_of_month: 15,
      last_posted_date: '2027-02-15',
      is_active: true,
    },
    {
      id: 'rec-rent',
      type: 'expense',
      description: 'Condo Rent',
      amount: 15000,
      wallet_id: 'w-main',
      category_id: 'cat-rent',
      payment_method_id: 'pm-cash',
      frequency_type: 'monthly',
      day_of_month: 5,
      expense_class: 'essential',
      last_posted_date: '2027-02-05',
      is_active: true,
    },
    {
      id: 'rec-netflix',
      type: 'expense',
      description: 'Netflix UHD',
      amount: 549,
      wallet_id: 'w-main',
      category_id: 'cat-sub',
      payment_method_id: 'pm-rcbc',
      frequency_type: 'monthly',
      day_of_month: 22,
      expense_class: 'non_essential',
      is_active: true,
    },
    {
      id: 'rec-domain',
      type: 'expense',
      description: 'Domain Renewal',
      amount: 1200,
      wallet_id: 'w-main',
      category_id: 'cat-tech',
      payment_method_id: 'pm-rcbc',
      frequency_type: 'annual',
      start_date: '2026-12-10',
      expense_class: 'non_essential',
      is_active: true,
    },
    {
      id: 'rec-gym',
      type: 'expense',
      description: 'Old Gym Membership',
      amount: 2000,
      wallet_id: 'w-main',
      category_id: 'cat-sub',
      frequency_type: 'monthly',
      day_of_month: 10,
      expense_class: 'non_essential',
      is_active: false,
    },
    {
      id: 'rec-water',
      type: 'expense',
      description: 'Maynilad Water',
      amount: 600,
      wallet_id: 'w-main',
      category_id: 'cat-sub',
      frequency_type: 'flexible_monthly',
      expense_class: 'essential',
      is_active: true,
    },
  ];

  const monthIncome = [
    {
      id: 'inc-feb',
      wallet_id: 'w-main',
      income_date: '2027-02-15',
      description: 'Monthly Payroll',
      amount: 60000,
      recurring_id: 'rec-sal',
      budget_allocation: 'budget',
    },
  ];
  const monthExpenses = [
    {
      id: 'exp-feb-rent',
      wallet_id: 'w-main',
      category_id: 'cat-rent',
      payment_method_id: 'pm-cash',
      expense_date: '2027-02-05',
      description: 'Condo Rent',
      amount: 15000,
      is_recurring: true,
      recurring_id: 'rec-rent',
      expense_class: 'essential',
    },
    {
      id: 'exp-feb-dine',
      wallet_id: 'w-main',
      category_id: 'cat-rest',
      payment_method_id: 'pm-rcbc',
      expense_date: '2027-02-10',
      description: 'Team Dinner',
      amount: 2400,
    },
    {
      id: 'exp-feb-inst-1',
      wallet_id: 'w-main',
      category_id: 'cat-tech',
      payment_method_id: 'pm-rcbc',
      expense_date: '2027-02-02',
      description: 'Monitor (2/3)',
      amount: 3000,
      installment_group_id: 'grp-mon',
      installment_index: 2,
      installment_total: 3,
    },
  ];
  const allIncome = [
    {
      id: 'inc-jan',
      wallet_id: 'w-main',
      income_date: '2027-01-15',
      description: 'Monthly Payroll Jan',
      amount: 60000,
      budget_allocation: 'budget',
    },
    ...monthIncome,
  ];
  const allExpenses = [
    {
      id: 'exp-jan-dine',
      wallet_id: 'w-main',
      category_id: 'cat-rest',
      payment_method_id: 'pm-rcbc',
      expense_date: '2027-01-12',
      description: 'Jan Bistro',
      amount: 3000,
    },
    {
      id: 'exp-jan-inst-0',
      wallet_id: 'w-main',
      category_id: 'cat-tech',
      payment_method_id: 'pm-rcbc',
      expense_date: '2027-01-02',
      description: 'Monitor (1/3)',
      amount: 3000,
      installment_group_id: 'grp-mon',
      installment_index: 1,
      installment_total: 3,
    },
    ...monthExpenses,
    {
      id: 'exp-mar-inst-3',
      wallet_id: 'w-main',
      category_id: 'cat-tech',
      payment_method_id: 'pm-rcbc',
      expense_date: '2027-03-02',
      description: 'Monitor (3/3)',
      amount: 3000,
      installment_group_id: 'grp-mon',
      installment_index: 3,
      installment_total: 3,
    },
  ];

  const plan = {
    year: 2027,
    month: 2,
    plannedIncome: 60000,
    postedIncome: 60000,
    committedEssentials: 15600,
    postedEssentialExpenses: 15000,
    essentialRecurringUnposted: 600,
    essentialVariableBillsReserved: 0,
    sinkingFundMonthly: 0,
    groceryBudget: 8000,
    effectiveGroceryBudget: 8000,
    grocerySpent: 0,
    groceryRemaining: 8000,
    moneyLeftToAllocate: 36400,
    baseEmergencyAllocation: 7280,
    emergencyAllocation: 7280,
    wantsAllowance: 29120,
    nonEssentialRecurringCommitted: 549,
    postedNonEssentialExpenses: 5400,
    wantsCommittedAndSpent: 5949,
    wantsLeftMonth: 23171,
    remainingDaysInMonth: 19,
    wantsPerDay: 1219.53,
    wantsPerWeek: 8536.71,
    todaySafeBudget: 1300,
    wantsSpentToday: 2400,
    todayWantsRemaining: -1100,
    isOverToday: true,
    wantsTodayItems: [{ label: 'Team Dinner', amount: 2400, categoryName: 'Restaurant', date: '2027-02-10' }],
    weekSafeBudget: 8500,
    wantsSpentThisWeek: 2400,
    wantsLeftThisWeek: 6100,
    isOverThisWeek: false,
    weekStartYmd: '2027-02-08',
    weekEndYmd: '2027-02-14',
    incomeBreakdown: [{ label: 'Monthly Payroll', amount: 60000, kind: 'posted' }],
    essentialBreakdown: [{ label: 'Condo Rent', amount: 15000, kind: 'posted' }],
    wantsAllowanceBreakdown: [{ label: 'Remaining Budget Pool', amount: 29120, kind: 'base' }],
    wantsSpentBreakdown: [{ label: 'Team Dinner', amount: 2400, kind: 'posted' }],
    emergencySourceBreakdown: [
      { label: 'Monthly Payroll', incomeAmount: 60000, allocatableAmount: 36400, efAmount: 7280, kind: 'posted', date: '2027-02-15' },
    ],
  };

  const prevPlan = {
    year: 2027,
    month: 1,
    postedEssentialExpenses: 0,
    variableBills: [],
    grocerySpent: 0,
    utilitiesSpent: 0,
    postedNonEssentialExpenses: 6000,
    monthEmergencyFundSpent: 0,
  };

  const md = buildAiFinanceMarkdown({
    periodLabel: 'February 2027',
    generatedDate: '2027-02-10',
    year: 2027,
    month: 2,
    plan,
    prevPlan,
    budgetSettings: { grocery_budget: 8000, emergency_mode: 'percent', emergency_value: 20 },
    cashOnHand: {
      thisMonth: { postedInflow: 60000, inflow: 60000, postedOutflow: 20400, unpostedRecurringOutflow: 1149, outflow: 21549, balance: 38451 },
      allTime: { postedInflow: 120000, inflow: 120000, postedOutflow: 29400, unpostedRecurringOutflow: 1149, outflow: 30549, balance: 89451 },
    },
    recurring,
    monthExpenses,
    monthIncome,
    allExpenses,
    allIncome,
    categories,
    wallets,
    paymentMethods,
    includeAllTimeHistory: true,
  });

  // Dashboard KPIs, Trend, Multi-month history, 3-mo avg
  assert.ok(md.includes('Today\'s Spending'));
  assert.ok(md.includes('₱2,400.00'));
  assert.ok(md.includes('### Wallet Balances'));
  assert.ok(md.includes('### 6-Month Spending Trend & Pace'));
  assert.ok(md.includes('### Multi-Month Cashflow History (All Recorded Months)'));
  assert.ok(md.includes('| 2027-01 | ₱60,000.00 | ₱6,000.00 |'));
  assert.ok(md.includes('### Prior 3-Month Category Averages vs. This Month'));
  assert.ok(md.includes('| Restaurant | ₱1,000.00 | ₱2,400.00 | +₱1,400.00 | +140.0% |'));

  // Wants Pacing & Waterfall sub-breakdowns & Closeout
  assert.ok(md.includes('### Wants Pacing (Today, This Week & Rest of Month)'));
  assert.ok(md.includes('Over Today Limit'));
  assert.ok(md.includes('### Waterfall Line-Item Breakdowns'));
  assert.ok(md.includes('## 4. Month-End Closeout Scorecard & Readiness'));

  // Complete Recurring section: active essential, active wants, annualized, paused, remaining unposted, flexible
  assert.ok(md.includes('### Recurring Cashflow Summary (Normalized Monthly & Annualized)'));
  assert.ok(md.includes('₱15,600.00')); // Essential monthly: 15000 + 600
  assert.ok(md.includes('₱649.00')); // Wants monthly: 549 + 1200/12
  assert.ok(md.includes('Netflix UHD'));
  assert.ok(md.includes('Domain Renewal'));
  assert.ok(md.includes('₱100.00')); // 1200 / 12 monthly eq
  assert.ok(md.includes('Old Gym Membership'));
  assert.ok(md.includes('| Paused |'));
  assert.ok(md.includes('Maynilad Water'));
  assert.ok(md.includes('Pending (Flexible)'));

  // Credit Cards, Payment Method Breakdown & Installments
  assert.ok(md.includes('Credit • RCBC Visa 1234'));
  assert.ok(md.includes('### Spending by Payment Method (This Month & All Time)'));
  assert.ok(md.includes('### Active Installment Plans'));
  assert.ok(md.includes('| Monitor | Technology | Credit • RCBC Visa 1234 | 2/3 paid | ₱3,000.00 | ₱9,000.00 | ₱3,000.00 | 2027-03-02 | 2027-03-02 |'));
  assert.ok(md.includes('Installment 2/3'));

  // Historical Archive (includes Jan & Mar, excludes Feb duplicates)
  assert.ok(md.includes('Monthly Payroll Jan'));
  assert.ok(md.includes('Jan Bistro'));
  assert.ok(!md.includes('### Historical Expenses (Other Months)\n\n| Date | Description | Category | Payment Method | Wallet | Bucket | Class | Flags | Amount |\n| --- | --- | --- | --- | --- | --- | --- | --- | --- |\n| 2027-02-10'));

  // Toggle includeAllTimeHistory: false excludes Section 14 rows
  const monthOnlyMd = buildAiFinanceMarkdown({
    periodLabel: 'February 2027',
    generatedDate: '2027-02-10',
    year: 2027,
    month: 2,
    plan,
    recurring,
    monthExpenses,
    monthIncome,
    allExpenses,
    allIncome,
    categories,
    wallets,
    paymentMethods,
    includeAllTimeHistory: false,
  });
  assert.ok(monthOnlyMd.includes('Excluded by export option (selected month only).'));
  assert.ok(!monthOnlyMd.includes('Monthly Payroll Jan'));

  // JSON export round-trip and secret hygiene
  const jsonStr = buildAiFinanceJson({
    periodLabel: 'February 2027',
    generatedDate: '2027-02-10',
    year: 2027,
    month: 2,
    plan,
    prevPlan,
    recurring,
    monthExpenses,
    monthIncome,
    allExpenses,
    allIncome,
    categories,
    wallets,
    paymentMethods,
    includeAllTimeHistory: true,
  });
  const parsed = JSON.parse(jsonStr);
  assert.equal(parsed.schema_version, '2.6.0-ai');
  assert.equal(parsed.dashboard.today_spent, 2400);
  assert.equal(parsed.recurring.active_expenses.length, 4);
  assert.equal(parsed.recurring.paused_rules.length, 1);
  assert.equal(parsed.installments.active_count, 1);
  assert.equal(parsed.ledgers.selected_month_expenses.length, 3);
  assert.equal(parsed.ledgers.historical_expenses.length, 3);
  assert.ok(!/AIza|GEMINI_API_KEY/i.test(jsonStr));
});
