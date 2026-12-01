import test from 'node:test';
import assert from 'node:assert/strict';
import {
  computeBudgetPlan,
  computeNextRecurringDate,
  computeTodaySpent,
  defaultExpenseClassForCategory,
  getRecurringOccurrencesInMonth,
  isSchemaMissingError,
  monthsInclusive,
  projectRecurringForMonth,
  resolveExpenseClass,
} from '../src/utils/budgetMath.js';

const EPS = 1e-6;
function assertNear(actual, expected, msg) {
  assert.ok(
    Math.abs(actual - expected) <= EPS,
    `${msg || 'assertNear'}: expected ${expected}, got ${actual}`,
  );
}

test('leap year Feb 29 vs non-leap Feb 28, 30-day clamping, and end_of_month', () => {
  const day31Rule = {
    id: 'r-31',
    type: 'expense',
    amount: 10000,
    wallet_id: 'w1',
    frequency_type: 'monthly',
    day_of_month: 31,
    end_of_month: false,
    is_active: true,
  };
  const eomRule = {
    id: 'r-eom',
    type: 'income',
    amount: 25000,
    wallet_id: 'w1',
    frequency_type: 'monthly',
    day_of_month: 15,
    end_of_month: true,
    is_active: true,
  };

  // Non-leap year Feb 2027 -> 28
  assert.deepEqual(getRecurringOccurrencesInMonth(day31Rule, 2027, 2), ['2027-02-28']);
  assert.deepEqual(getRecurringOccurrencesInMonth(eomRule, 2027, 2), ['2027-02-28']);

  // Leap year Feb 2028 -> 29
  assert.deepEqual(getRecurringOccurrencesInMonth(day31Rule, 2028, 2), ['2028-02-29']);
  assert.deepEqual(getRecurringOccurrencesInMonth(eomRule, 2028, 2), ['2028-02-29']);

  // 30-day month (April 2027) -> 30
  assert.deepEqual(getRecurringOccurrencesInMonth(day31Rule, 2027, 4), ['2027-04-30']);
  assert.deepEqual(getRecurringOccurrencesInMonth(eomRule, 2027, 4), ['2027-04-30']);

  // 31-day month (January 2027) -> 31
  assert.deepEqual(getRecurringOccurrencesInMonth(eomRule, 2027, 1), ['2027-01-31']);

  // Next recurring date respects end_of_month across Feb
  assert.equal(computeNextRecurringDate(eomRule, '2027-02-01'), '2027-02-28');
  assert.equal(computeNextRecurringDate(eomRule, '2028-02-01'), '2028-02-29');
});

test('semi_annual and annual anchoring with leap year clamping', () => {
  const semiAnnual = {
    id: 'r-semi',
    type: 'expense',
    amount: 6000,
    wallet_id: 'w1',
    frequency_type: 'semi_annual',
    start_date: '2026-08-31',
    day_of_month: 31,
    is_active: true,
  };

  assert.deepEqual(getRecurringOccurrencesInMonth(semiAnnual, 2026, 8), ['2026-08-31']);
  assert.deepEqual(getRecurringOccurrencesInMonth(semiAnnual, 2026, 9), []);
  assert.deepEqual(getRecurringOccurrencesInMonth(semiAnnual, 2027, 2), ['2027-02-28']);
  assert.deepEqual(getRecurringOccurrencesInMonth(semiAnnual, 2027, 8), ['2027-08-31']);
  assert.deepEqual(getRecurringOccurrencesInMonth(semiAnnual, 2028, 2), ['2028-02-29']);

  const annualLeap = {
    id: 'r-annual',
    type: 'expense',
    amount: 12000,
    wallet_id: 'w1',
    frequency_type: 'annual',
    start_date: '2028-02-29',
    is_active: true,
  };

  assert.deepEqual(getRecurringOccurrencesInMonth(annualLeap, 2027, 2), []); // before start_date
  assert.deepEqual(getRecurringOccurrencesInMonth(annualLeap, 2028, 2), ['2028-02-29']);
  assert.deepEqual(getRecurringOccurrencesInMonth(annualLeap, 2029, 2), ['2029-02-28']);
  assert.deepEqual(getRecurringOccurrencesInMonth(annualLeap, 2029, 3), []);
  assert.deepEqual(getRecurringOccurrencesInMonth(annualLeap, 2032, 2), ['2032-02-29']);
  assert.equal(computeNextRecurringDate(annualLeap, '2028-03-01'), '2029-02-28');
});

test('flexible_monthly returned separately and calendar suppresses posted recurring duplicates', () => {
  const rules = [
    {
      id: 'r-rent',
      type: 'expense',
      amount: 12000,
      description: 'Rent',
      wallet_id: 'w1',
      frequency_type: 'monthly',
      day_of_month: 5,
      is_active: true,
    },
    {
      id: 'r-salary',
      type: 'income',
      amount: 20000,
      description: 'Biweekly Salary',
      wallet_id: 'w1',
      frequency_type: 'interval',
      start_date: '2026-08-01',
      interval_days: 14,
      is_active: true,
    },
    {
      id: 'r-flex',
      type: 'expense',
      amount: 1500,
      description: 'Water Delivery',
      wallet_id: 'w1',
      frequency_type: 'flexible_monthly',
      is_active: true,
    },
  ];

  const postedExpenses = [
    {
      id: 'e-rent-posted',
      wallet_id: 'w1',
      amount: 12000,
      expense_date: '2026-09-05',
      recurring_id: 'r-rent',
    },
  ];
  const postedIncome = [
    {
      id: 'i-sal-1',
      wallet_id: 'w1',
      amount: 20000,
      income_date: '2026-09-12',
      recurring_id: 'r-salary',
    },
  ];

  // Sep 2026: Rent already posted -> suppressed; Biweekly Salary has Sep 12 (posted) & Sep 26 (still projected);
  // Flexible monthly is in flexibleItems (unsettled) and NOT in projectedExpenses.
  const proj = projectRecurringForMonth(rules, 2026, 9, postedExpenses, postedIncome);
  assert.equal(proj.projectedExpenses.length, 0);
  assert.equal(proj.projectedIncome.length, 1);
  assert.equal(proj.projectedIncome[0].income_date, '2026-09-26');
  assert.equal(proj.flexibleItems.length, 1);
  assert.equal(proj.flexibleItems[0].rule.id, 'r-flex');
  assert.equal(proj.flexibleItems[0].isSettledThisMonth, false);
  assert.equal(proj.flexibleItems[0].postedThisMonth, 0);

  // Once flexible item is posted, it marks settled
  const projAfterFlex = projectRecurringForMonth(
    rules,
    2026,
    9,
    [
      ...postedExpenses,
      { id: 'e-flex-1', wallet_id: 'w1', amount: 1450, expense_date: '2026-09-18', recurring_id: 'r-flex' },
    ],
    postedIncome,
  );
  assert.equal(projAfterFlex.flexibleItems[0].isSettledThisMonth, true);
  assert.equal(projAfterFlex.flexibleItems[0].postedThisMonth, 1450);
});

test('computeBudgetPlan: essential vs non-essential recurring, sinking funds, emergency % vs fixed, pacing', () => {
  const recurring = [
    {
      id: 'r-inc',
      type: 'income',
      amount: 50000,
      description: 'Monthly Salary',
      wallet_id: 'w1',
      frequency_type: 'monthly',
      day_of_month: 25,
      is_active: true,
    },
    {
      id: 'r-rent',
      type: 'expense',
      amount: 12000,
      description: 'Rent',
      wallet_id: 'w1',
      frequency_type: 'monthly',
      day_of_month: 5,
      expense_class: 'essential',
      is_active: true,
    },
    {
      id: 'r-netflix',
      type: 'expense',
      amount: 550,
      description: 'Netflix',
      wallet_id: 'w1',
      frequency_type: 'monthly',
      day_of_month: 15,
      expense_class: 'non_essential',
      is_active: true,
    },
  ];

  // Rent already posted; Salary & Netflix not yet posted; plus one grocery (essential via inference) and one dining (non-essential)
  const monthExpenses = [
    {
      id: 'e-rent',
      wallet_id: 'w1',
      amount: 12000,
      expense_date: '2027-01-05',
      recurring_id: 'r-rent',
      expense_class: 'essential',
    },
    {
      id: 'e-groc',
      wallet_id: 'w1',
      amount: 3000,
      expense_date: '2027-01-08',
      expense_class: null, // pre-migration row inferred from category
      categories: { name: 'Grocery' },
    },
    {
      id: 'e-dine',
      wallet_id: 'w1',
      amount: 1450,
      expense_date: '2027-01-10',
      expense_class: 'non_essential',
      categories: { name: 'Restaurant' },
    },
  ];

  const sinkingFunds = [
    {
      id: 'sf-1',
      name: 'Annual Car Reg',
      target_amount: 12000,
      saved_amount: 3000,
      target_date: '2027-03-20', // Jan, Feb, Mar = 3 months inclusive -> 9000 / 3 = 3000
      cadence: 'annual',
      monthly_override: null,
      is_active: true,
    },
    {
      id: 'sf-2',
      name: 'Travel Override',
      target_amount: 20000,
      saved_amount: 0,
      target_date: '2027-12-01',
      cadence: 'one_time',
      monthly_override: 2000,
      is_active: true,
    },
    {
      id: 'sf-inactive',
      name: 'Paused',
      target_amount: 5000,
      saved_amount: 0,
      target_date: '2027-02-01',
      is_active: false,
    },
  ];

  assert.equal(monthsInclusive(2027, 1, 2027, 3), 3);

  // Percent emergency mode (20%)
  // plannedIncome = 50,000
  // committedEssentials = 0 (rent already posted) + 12,000 + 3,000 = 15,000
  // sinkingFundMonthly = 3,000 + 2,000 = 5,000
  // moneyLeftToAllocate = 50,000 - 15,000 - 5,000 = 30,000
  // emergencyAllocation = 30,000 * 20% = 6,000
  // wantsAllowance = 30,000 - 6,000 = 24,000
  // wantsCommittedAndSpent = 550 (unposted Netflix) + 1,450 (dining) = 2,000
  // wantsLeftMonth = 24,000 - 2,000 = 22,000
  // today = 2027-01-12 -> remainingDaysInMonth = 31 - 12 + 1 = 20
  const planPct = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses,
    monthIncome: [],
    recurring,
    budgetSettings: { emergency_mode: 'percent', emergency_value: 20 },
    sinkingFunds,
    variableBillMonths: [],
    todayYmd: '2027-01-12',
  });

  assertNear(planPct.plannedIncome, 50000);
  assertNear(planPct.committedEssentials, 15000);
  assertNear(planPct.sinkingFundMonthly, 5000);
  assertNear(planPct.moneyLeftToAllocate, 30000);
  assertNear(planPct.emergencyAllocation, 6000);
  assertNear(planPct.wantsAllowance, 24000);
  assertNear(planPct.nonEssentialRecurringCommitted, 550);
  assertNear(planPct.postedNonEssentialExpenses, 1450);
  assertNear(planPct.wantsLeftMonth, 22000);
  assert.equal(planPct.remainingDaysInMonth, 20);
  assertNear(planPct.wantsPerDay, 1100);
  assertNear(planPct.wantsPerWeek, 22000 / (20 / 7));

  // Fixed emergency mode (₱8,000) and future month pacing (full 28 days of Feb 2027)
  const planFixed = computeBudgetPlan({
    year: 2027,
    month: 2,
    monthExpenses: [],
    monthIncome: [],
    recurring,
    budgetSettings: { emergency_mode: 'fixed', emergency_value: 8000 },
    sinkingFunds: [],
    variableBillMonths: [],
    todayYmd: '2027-01-12',
  });
  // plannedIncome=50000, committedEssentials=12000 (unposted Rent), moneyLeft=38000
  // emergency=8000, wantsAllowance=30000, nonEssentialRecurring=550, wantsLeft=29450
  assertNear(planFixed.committedEssentials, 12000);
  assertNear(planFixed.emergencyAllocation, 8000);
  assertNear(planFixed.wantsAllowance, 30000);
  assertNear(planFixed.wantsLeftMonth, 29450);
  assert.equal(planFixed.remainingDaysInMonth, 28);
  assertNear(planFixed.wantsPerDay, 29450 / 28);
  assertNear(planFixed.wantsPerWeek, 29450 / 4);
});

test('computeBudgetPlan: variable bill open vs settled 50/50 spillover vs overage cutting Wants', () => {
  const meralcoRule = {
    id: 'r-meralco',
    type: 'expense',
    amount: 5000, // cap
    description: 'Meralco',
    wallet_id: 'w1',
    frequency_type: 'monthly',
    day_of_month: 20,
    expense_class: 'essential',
    is_variable_bill: true,
    spillover_wants_pct: 50,
    is_active: true,
  };
  const monthIncome = [{ id: 'i1', wallet_id: 'w1', amount: 20000, income_date: '2027-01-01', budget_allocation: 'budget' }];
  const settings = { emergency_mode: 'percent', emergency_value: 20 };

  // Case 1: OPEN under budget (actual = 3,800, cap = 5,000) -> reserves full 5,000, no spillover yet
  const openPlan = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses: [
      { id: 'e1', wallet_id: 'w1', amount: 3800, expense_date: '2027-01-15', variable_bill_id: 'r-meralco', expense_class: 'essential' },
    ],
    monthIncome,
    recurring: [meralcoRule],
    budgetSettings: settings,
    variableBillMonths: [],
    todayYmd: '2027-01-20',
  });
  assertNear(openPlan.committedEssentials, 5000);
  assertNear(openPlan.totalSpilloverToWants, 0);
  assertNear(openPlan.totalSpilloverToEmergency, 0);
  assertNear(openPlan.emergencyAllocation, 3000); // 20% of 15,000
  assertNear(openPlan.wantsAllowance, 12000);
  assertNear(openPlan.wantsLeftMonth, 12000);

  // Case 2: SETTLED under budget (actual = 3,800, cap = 5,000, leftover = 1,200 -> +600 Wants, +600 EF)
  const settledPlan = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses: [
      { id: 'e1', wallet_id: 'w1', amount: 3800, expense_date: '2027-01-15', variable_bill_id: 'r-meralco', expense_class: 'essential' },
    ],
    monthIncome,
    recurring: [meralcoRule],
    budgetSettings: settings,
    variableBillMonths: [{ recurring_id: 'r-meralco', year: 2027, month: 1, is_settled: true }],
    todayYmd: '2027-01-20',
  });
  assertNear(settledPlan.committedEssentials, 3800);
  assertNear(settledPlan.totalSpilloverToWants, 600);
  assertNear(settledPlan.totalSpilloverToEmergency, 600);
  assertNear(settledPlan.emergencyAllocation, 3600); // 3,000 + 600
  assertNear(settledPlan.wantsAllowance, 12600); // 12,000 + 600
  // Exact zero-based conservation: 3,800 + 3,600 + 12,600 = 20,000
  assertNear(
    settledPlan.committedEssentials + settledPlan.emergencyAllocation + settledPlan.wantsAllowance,
    20000,
  );

  // Case 3: OVERAGE while OPEN (actual = 6,200, cap = 5,000, overage = 1,200 -> cuts Wants immediately!)
  const overagePlan = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses: [
      { id: 'e1', wallet_id: 'w1', amount: 6200, expense_date: '2027-01-15', variable_bill_id: 'r-meralco', expense_class: 'essential' },
    ],
    monthIncome,
    recurring: [meralcoRule],
    budgetSettings: settings,
    variableBillMonths: [],
    todayYmd: '2027-01-20',
  });
  assertNear(overagePlan.committedEssentials, 5000);
  assertNear(overagePlan.totalVariableBillOverages, 1200);
  assertNear(overagePlan.emergencyAllocation, 3000); // EF untouched
  assertNear(overagePlan.wantsAllowance, 10800); // 12,000 - 1,200
  // Conservation with actual spend: 6,200 + 3,000 + 10,800 = 20,000
  assertNear(6200 + overagePlan.emergencyAllocation + overagePlan.wantsAllowance, 20000);

  // Case 4: Non-essential variable bill SETTLED under cap preserves exact zero-based conservation
  const gamingCap = {
    id: 'r-gaming',
    type: 'expense',
    amount: 5000,
    description: 'Gaming Cap',
    wallet_id: 'w1',
    frequency_type: 'monthly',
    day_of_month: 20,
    expense_class: 'non_essential',
    is_variable_bill: true,
    spillover_wants_pct: 50,
    is_active: true,
  };
  const nonEssSettled = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses: [
      { id: 'e-g1', wallet_id: 'w1', amount: 3000, expense_date: '2027-01-15', variable_bill_id: 'r-gaming', expense_class: 'non_essential' },
    ],
    monthIncome: [{ id: 'i-g', wallet_id: 'w1', amount: 50000, income_date: '2027-01-01', budget_allocation: 'budget' }],
    recurring: [gamingCap],
    budgetSettings: { emergency_mode: 'percent', emergency_value: 20 },
    variableBillMonths: [{ recurring_id: 'r-gaming', year: 2027, month: 1, is_settled: true }],
    todayYmd: '2027-01-20',
  });
  // Base EF=10k + 1k spillover = 11k; actual spend=3k; Wants Left=36k (35k open + 1k spillover) -> 11k+3k+36k = 50k
  assertNear(nonEssSettled.emergencyAllocation, 11000);
  assertNear(nonEssSettled.wantsAllowance, 39000);
  assertNear(nonEssSettled.wantsCommittedAndSpent, 3000);
  assertNear(nonEssSettled.wantsLeftMonth, 36000);
  assertNear(
    nonEssSettled.emergencyAllocation + nonEssSettled.wantsCommittedAndSpent + nonEssSettled.wantsLeftMonth,
    50000,
  );
});

test('category inference, schema-missing detection, and computeTodaySpent', () => {
  assert.equal(defaultExpenseClassForCategory('Bills'), 'essential');
  assert.equal(defaultExpenseClassForCategory('  transportation '), 'essential');
  assert.equal(defaultExpenseClassForCategory('Restaurant'), 'non_essential');
  assert.equal(resolveExpenseClass(null, 'Healthcare'), 'essential');
  assert.equal(resolveExpenseClass('essential', 'Restaurant'), 'essential');

  assert.equal(isSchemaMissingError({ status: 404 }), true);
  assert.equal(isSchemaMissingError({ code: 'PGRST205', message: 'table missing' }), true);
  assert.equal(isSchemaMissingError({ code: '42P01' }), true);
  assert.equal(isSchemaMissingError({ code: '23505', message: 'duplicate key' }), false);

  const expenses = [
    { wallet_id: 'w1', amount: 250, expense_date: '2027-01-15' },
    { wallet_id: 'w1', amount: 150, expense_date: '2027-01-15' },
    { wallet_id: 'w2', amount: 999, expense_date: '2027-01-15' },
    { wallet_id: 'w1', amount: 500, expense_date: '2027-01-14' },
  ];
  assertNear(computeTodaySpent(expenses, '2027-01-15', new Set(['w1'])), 400);
  assertNear(computeTodaySpent(expenses, '2027-01-15'), 1399);
});

test('income allocation routing: exclude (Current Money), budget, wants, emergency, sinking, and breakdowns', () => {
  const recurring = [
    {
      id: 'r-padala',
      type: 'income',
      amount: 60000,
      description: 'Padala',
      wallet_id: 'w1',
      frequency_type: 'monthly',
      day_of_month: 1,
      is_active: true,
    },
    {
      id: 'r-loan',
      type: 'expense',
      amount: 19498,
      description: 'BYD Seagull Loan',
      wallet_id: 'w1',
      frequency_type: 'monthly',
      day_of_month: 17,
      expense_class: 'essential',
      is_active: true,
    },
  ];
  const sinkingFunds = [
    {
      id: 'sf-ins',
      name: 'Insurance',
      target_amount: 20000,
      saved_amount: 0,
      target_date: '2027-04-01', // Dec..Apr = 5 months
      cadence: 'annual',
      monthly_override: 4000,
      is_active: true,
    },
  ];
  const monthIncome = [
    { id: 'i-cur', wallet_id: 'w1', amount: 16725, description: 'Current Money', income_date: '2026-12-01' }, // defaults to exclude!
    { id: 'i-side', wallet_id: 'w1', amount: 2000, description: 'Refund', income_date: '2026-12-02', budget_allocation: 'wants' },
    { id: 'i-ef', wallet_id: 'w1', amount: 3000, description: 'Bonus to EF', income_date: '2026-12-03', budget_allocation: 'emergency' },
    { id: 'i-sf', wallet_id: 'w1', amount: 5000, description: 'Bonus to Insurance', income_date: '2026-12-04', budget_allocation: 'sinking', sinking_fund_id: 'sf-ins' },
  ];
  const allIncome = [
    ...monthIncome,
    { id: 'i-prev-ef', wallet_id: 'w1', amount: 1500, description: 'Prior EF topup', income_date: '2026-11-15', budget_allocation: 'emergency' },
  ];

  const plan = computeBudgetPlan({
    year: 2026,
    month: 12,
    monthExpenses: [],
    monthIncome,
    allIncome,
    recurring,
    budgetSettings: { emergency_mode: 'percent', emergency_value: 20, emergency_current_balance: 10000 },
    sinkingFunds,
    todayYmd: '2026-12-01',
  });

  // Only Padala (60k) counts in Budget Income; 16,725 Current Money stays in otherCashTotal
  assertNear(plan.plannedIncome, 60000);
  assertNear(plan.otherCashTotal, 16725);
  assert.equal(plan.otherCashItems.length, 1);
  assert.equal(plan.otherCashItems[0].label, 'Current Money');
  // Left to allocate = 60,000 - 19,498 - 4,000 = 36,502
  assertNear(plan.moneyLeftToAllocate, 36502);
  // Base EF = 20% of 36,502 = 7,300.40; effectiveEmergencyBalance = 10,000 + 3,000 + 1,500 = 14,500
  assertNear(plan.emergencyAllocation, 7300.4);
  assertNear(plan.effectiveEmergencyBalance, 14500);
  // Wants Allowance = (36,502 - 7,300.40) + 2,000 direct to wants = 31,201.60
  assertNear(plan.extraWantsIncome, 2000);
  assertNear(plan.wantsAllowance, 31201.6);
  // Sinking fund direct contribution = 5,000 -> effectiveSaved = 5,000
  assertNear(plan.sinkingFundContributions[0].directAdded, 5000);
  assertNear(plan.sinkingFundContributions[0].effectiveSaved, 5000);
  // Breakdowns populated
  assert.equal(plan.incomeBreakdown.length, 1);
  assert.equal(plan.essentialBreakdown.length, 1);
  assert.equal(plan.sinkingBreakdown.length, 1);
});
