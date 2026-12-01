import test from 'node:test';
import assert from 'node:assert/strict';
import {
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

test('buildAiFinanceMarkdown renders all 10 sections, EF runway, bucket tags, and windfall separation', () => {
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
    committedEssentials: 16000, // 12,000 rent + 4,000 variable bill cap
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
      },
    ],
    groceryBudget: 8000,
    extraGroceryIncome: 1000,
    effectiveGroceryBudget: 9000,
    grocerySpent: 4500,
    groceryRemaining: 4500,
    groceryOverage: 0,
    moneyLeftToAllocate: 21000, // 50k - 16k - 5k - 8k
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
    effectiveEmergencyBalance: 100000, // 100k + 5k - 5k = 100k; burn = 16k + 8k = 24k -> 4.166 -> 4.2 months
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

  // Verify all 10 required sections
  assert.match(md, /^# Wallet Watch — AI Financial Snapshot \(December 2026\)/m);
  assert.match(md, /^## 1\. Cash on Hand Summary/m);
  assert.match(md, /^## 2\. Monthly Budget Waterfall/m);
  assert.match(md, /^## 3\. Extra, Windfall & Unassigned Income/m);
  assert.match(md, /^## 4\. Emergency Fund Health & Runway/m);
  assert.match(md, /^## 5\. Category Spending Breakdown & Bucket Mapping/m);
  assert.match(md, /^## 6\. Recurring Commitments & Variable Bills/m);
  assert.match(md, /^## 7\. Sinking Funds/m);
  assert.match(md, /^## 8\. Month Transactions Ledger/m);
  assert.match(md, /^## Suggested Prompt for Gemini/m);

  // Verify EF Runway calculation: 100,000 / (16,000 + 8,000) = 4.1666 -> 4.2 months
  assert.ok(md.includes('₱24,000.00'), 'Monthly essential burn should be ₱24,000.00');
  assert.ok(md.includes('4.2 months'), 'Runway should be 4.2 months');
  assert.ok(md.includes('66.7% funded'), 'EF target % should be 66.7% funded');
  assert.ok(md.includes('Urgent Dental Checkup'), 'EF drawdown reason must be listed');

  // Verify bucket tags & Wants category breakdown
  assert.ok(md.includes('| Healthcare | ₱2,000.00 | 7.8% | 1 | Emergency Fund |'));
  assert.ok(md.includes('| Grocery | ₱4,500.00 | 17.6% | 1 | Grocery Budget |'));
  assert.ok(md.includes('| Restaurant | ₱3,800.00 | 14.9% | 1 | Wants |'));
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

  assert.ok(emptyMd.includes('# Wallet Watch — AI Financial Snapshot (Selected Period)'));
  assert.ok(emptyMd.includes('No extra, windfall, or unassigned income recorded for this month.'));
  assert.ok(emptyMd.includes('No expenses recorded for this month.'));
  assert.ok(emptyMd.includes('No active recurring commitments.'));
  assert.ok(emptyMd.includes('No active sinking funds.'));
  assert.ok(emptyMd.includes('## Suggested Prompt for Gemini'));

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
