import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {
  computeBudgetForecast,
  computeBudgetPlan,
  computeCashOnHand,
  computeCategoryCapStatuses,
  computeCreditCardStatement,
  computeGroupSplitDebts,
  computeInstallmentPlans,
  computeMonthCloseoutSummary,
  computeMonthComparisonCallouts,
  computeNetCashPosition,
  computeNextRecurringDate,
  computeNextScheduledAfter,
  computeTodaySpent,
  computeUpcomingBillReminders,
  DEFAULT_BUDGET_SETTINGS,
  defaultExpenseClassForCategory,
  formatPesoCompact,
  fromCents,
  getRecurringOccurrencesInMonth,
  INCOME_ALLOCATIONS,
  inferSplitRefundAllocation,
  isEmergencyFundExpense,
  isEssentialExpense,
  isGroceryBudgetExpense,
  isGroceryCategory,
  isIncomeAllocationConstraintError,
  isLinkedRecurringExpense,
  isOnOrAfterLedgerStart,
  isRecurringEndedForMonth,
  isRecurringStartedForMonth,
  isSchemaMissingError,
  isSinkingFundExpense,
  isUtilitiesBudgetExpense,
  isUtilitiesCategory,
  listCreditCardStatements,
  matchesRecurringExpenseRow,
  matchesRecurringIncomeRow,
  monthsInclusive,
  normalizeAllocationSplits,
  normalizeWantsSweepMode,
  projectRecurringForMonth,
  resolveExpenseClass,
  resolveIncomeAllocation,
  resolveUniqueVariableBillForCategory,
  toCents,
  V2_5_MIGRATION_REQUIRED_ERROR,
  V2_7_MIGRATION_REQUIRED_ERROR,
  V2_8_MIGRATION_REQUIRED_ERROR,
  V2_10_MIGRATION_REQUIRED_ERROR,
  WANTS_SWEEP_MODES,
} from '../src/utils/budgetMath.js';

const GOLDEN = JSON.parse(
  fs.readFileSync(new URL('./fixtures/budget_golden_cases.json', import.meta.url), 'utf8'),
);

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

  // Percent emergency mode (20%) with explicit grocery_budget = 3000 matching the 3000 Grocery expense
  // plannedIncome = 50,000
  // committedEssentials = 12,000 (posted linked Rent; Grocery is now tracked under Grocery Budget, not Essentials)
  // sinkingFundMonthly = 3,000 + 2,000 = 5,000
  // groceryBudget = 3,000 (spent = 3,000, remaining = 0, overage = 0)
  // moneyLeftToAllocate = 50,000 - 12,000 - 5,000 - 3,000 = 30,000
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
    budgetSettings: { emergency_mode: 'percent', emergency_value: 20, grocery_budget: 3000 },
    sinkingFunds,
    variableBillMonths: [],
    todayYmd: '2027-01-12',
  });

  assertNear(planPct.plannedIncome, 50000);
  assertNear(planPct.committedEssentials, 12000);
  assertNear(planPct.groceryBudget, 3000);
  assertNear(planPct.grocerySpent, 3000);
  assertNear(planPct.groceryRemaining, 0);
  assertNear(planPct.groceryOverage, 0);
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
    budgetSettings: { emergency_mode: 'fixed', emergency_value: 8000, grocery_budget: 0 },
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
  const settings = { emergency_mode: 'percent', emergency_value: 20, grocery_budget: 0 };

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
    budgetSettings: { emergency_mode: 'percent', emergency_value: 20, grocery_budget: 0 },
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
    budgetSettings: {
      emergency_mode: 'percent',
      emergency_value: 20,
      emergency_current_balance: 10000,
      grocery_budget: 0,
    },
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

test('centavo-exact waterfall reconciliation: zero 1-centavo drift on 31049.44 @ 20%, 100.05 @ 10%, and 41000 / 9 sinking fund', () => {
  assert.equal(toCents(31049.44), 3104944);
  assert.equal(fromCents(3104944), 31049.44);
  assert.equal(DEFAULT_BUDGET_SETTINGS.grocery_budget, 8000);

  // User exact real-world numbers: 76977 income - 41372 essentials - (41000 / 9 = 4555.56) sinking = 31049.44
  const recurring = [
    {
      id: 'r-ess',
      type: 'expense',
      amount: 41372,
      description: 'Essential Commitments',
      wallet_id: 'w1',
      frequency_type: 'monthly',
      day_of_month: 5,
      expense_class: 'essential',
      is_active: true,
    },
  ];
  const sinkingFunds = [
    {
      id: 'sf-9m',
      name: '9-Month Fund',
      target_amount: 41000,
      saved_amount: 0,
      target_date: '2027-08-31', // Dec 2026 .. Aug 2027 = 9 months inclusive -> 41000 / 9 = 4555.555... -> 4555.56
      is_active: true,
    },
  ];
  const monthIncome = [
    { id: 'inc-1', wallet_id: 'w1', amount: 76977, income_date: '2026-12-01', budget_allocation: 'budget' },
  ];

  // With grocery_budget = 0 -> moneyLeftToAllocate = 31049.44 -> 20% EF = 6209.89 + Wants = 24839.55 = 31049.44 exact!
  const planExact = computeBudgetPlan({
    year: 2026,
    month: 12,
    monthExpenses: [],
    monthIncome,
    recurring,
    budgetSettings: { emergency_mode: 'percent', emergency_value: 20, grocery_budget: 0 },
    sinkingFunds,
    todayYmd: '2026-12-01',
  });

  assert.equal(planExact.sinkingFundMonthly, 4555.56);
  assert.equal(planExact.moneyLeftToAllocate, 31049.44);
  assert.equal(planExact.emergencyAllocation, 6209.89);
  assert.equal(planExact.wantsAllowance, 24839.55);
  assert.equal(
    toCents(planExact.emergencyAllocation) + toCents(planExact.wantsAllowance),
    toCents(planExact.moneyLeftToAllocate),
  );
  assert.equal(
    toCents(planExact.committedEssentials) +
      toCents(planExact.sinkingFundMonthly) +
      toCents(planExact.groceryBudget) +
      toCents(planExact.emergencyAllocation) +
      toCents(planExact.wantsAllowance),
    toCents(planExact.plannedIncome),
  );

  // Classic 0.005 half-centavo trap: 100.05 at 10% -> 10.01 EF + 90.04 Wants = 100.05 exact!
  const planTrap = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses: [],
    monthIncome: [
      { id: 'i-trap', wallet_id: 'w1', amount: 100.05, income_date: '2027-01-01', budget_allocation: 'budget' },
    ],
    recurring: [],
    budgetSettings: { emergency_mode: 'percent', emergency_value: 10, grocery_budget: 0 },
    todayYmd: '2027-01-01',
  });
  assert.equal(planTrap.moneyLeftToAllocate, 100.05);
  assert.equal(planTrap.emergencyAllocation, 10.01);
  assert.equal(planTrap.wantsAllowance, 90.04);
  assert.equal(
    toCents(planTrap.emergencyAllocation) + toCents(planTrap.wantsAllowance),
    toCents(planTrap.moneyLeftToAllocate),
  );

  // Odd centavo variable-bill spillover split: leftover 100.05 at 50% -> 50.03 Wants + 50.02 EF = 100.05 exact!
  const oddVarPlan = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses: [
      { id: 'e-v', wallet_id: 'w1', amount: 100, expense_date: '2027-01-10', variable_bill_id: 'r-v', expense_class: 'essential' },
    ],
    monthIncome: [
      { id: 'i-v', wallet_id: 'w1', amount: 1000, income_date: '2027-01-01', budget_allocation: 'budget' },
    ],
    recurring: [
      {
        id: 'r-v',
        type: 'expense',
        amount: 200.05,
        wallet_id: 'w1',
        frequency_type: 'monthly',
        day_of_month: 10,
        expense_class: 'essential',
        is_variable_bill: true,
        spillover_wants_pct: 50,
        is_active: true,
      },
    ],
    budgetSettings: { emergency_mode: 'percent', emergency_value: 20, grocery_budget: 0 },
    variableBillMonths: [{ recurring_id: 'r-v', year: 2027, month: 1, is_settled: true }],
    todayYmd: '2027-01-10',
  });
  assert.equal(oddVarPlan.totalSpilloverToWants, 50.03);
  assert.equal(oddVarPlan.totalSpilloverToEmergency, 50.02);
  assert.equal(
    toCents(oddVarPlan.committedEssentials) +
      toCents(oddVarPlan.emergencyAllocation) +
      toCents(oddVarPlan.wantsAllowance),
    toCents(oddVarPlan.plannedIncome),
  );
});

test('grocery budget: default 8000 post-grocery EF, underspend reserves full budget, overspend cuts Wants, matches Grocery & Groceries', () => {
  assert.equal(isGroceryCategory('Grocery'), true);
  assert.equal(isGroceryCategory('  groceries '), true);
  assert.equal(isGroceryCategory('Dining'), false);

  const monthIncome = [
    { id: 'i1', wallet_id: 'w1', amount: 40000, income_date: '2027-01-01', budget_allocation: 'budget' },
  ];

  // 1. Default 8000 grocery_budget (omitted in settings), underspent (3500 Grocery + 2000 Groceries = 5500)
  // moneyLeftToAllocate = 40000 - 8000 = 32000 (full 8000 reserved before EF!)
  // EF (20% post-grocery) = 6400; Wants = 25600; groceryRemaining = 2500; groceryOverage = 0
  const underPlan = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses: [
      { id: 'g1', wallet_id: 'w1', amount: 3500, expense_date: '2027-01-05', expense_class: 'non_essential', categories: { name: 'Grocery' } },
      { id: 'g2', wallet_id: 'w1', amount: 2000, expense_date: '2027-01-12', expense_class: 'essential', categories: { name: 'Groceries' } },
    ],
    monthIncome,
    recurring: [],
    budgetSettings: { emergency_mode: 'percent', emergency_value: 20 },
    todayYmd: '2027-01-15',
  });

  assert.equal(underPlan.groceryBudget, 8000);
  assert.equal(underPlan.grocerySpent, 5500);
  assert.equal(underPlan.groceryRemaining, 2500);
  assert.equal(underPlan.groceryOverage, 0);
  assert.equal(underPlan.committedEssentials, 0);
  assert.equal(underPlan.postedNonEssentialExpenses, 0);
  assert.equal(underPlan.moneyLeftToAllocate, 32000);
  assert.equal(underPlan.emergencyAllocation, 6400);
  assert.equal(underPlan.wantsAllowance, 25600);
  assert.equal(underPlan.wantsLeftMonth, 25600);

  // 2. Overspending: 9500 spent vs 8000 budget -> 1500 overage deducted from Wants Allowance, EF untouched!
  const overPlan = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses: [
      { id: 'g1', wallet_id: 'w1', amount: 6000, expense_date: '2027-01-05', categories: { name: 'Grocery' } },
      { id: 'g2', wallet_id: 'w1', amount: 3500, expense_date: '2027-01-15', categories: { name: 'Groceries' } },
    ],
    monthIncome,
    recurring: [],
    budgetSettings: { emergency_mode: 'percent', emergency_value: 20, grocery_budget: 8000 },
    todayYmd: '2027-01-15',
  });

  assert.equal(overPlan.groceryBudget, 8000);
  assert.equal(overPlan.grocerySpent, 9500);
  assert.equal(overPlan.groceryRemaining, -1500);
  assert.equal(overPlan.groceryOverage, 1500);
  assert.equal(overPlan.emergencyAllocation, 6400); // untouched
  assert.equal(overPlan.wantsAllowance, 24100); // 25600 - 1500
  assert.equal(overPlan.wantsLeftMonth, 24100);
  assert.ok(
    overPlan.wantsAllowanceBreakdown.some(
      (b) => b.label === 'Grocery Overage' && b.amount === -1500,
    ),
  );
  // Zero-based conservation with actual grocery spend: 9500 + 6400 + 24100 = 40000
  assert.equal(
    toCents(overPlan.grocerySpent) + toCents(overPlan.emergencyAllocation) + toCents(overPlan.wantsAllowance),
    toCents(overPlan.plannedIncome),
  );

  // 3. Custom grocery budget (e.g., 12500)
  const customPlan = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses: [],
    monthIncome,
    budgetSettings: { emergency_mode: 'percent', emergency_value: 20, grocery_budget: 12500 },
    todayYmd: '2027-01-15',
  });
  assert.equal(customPlan.groceryBudget, 12500);
  assert.equal(customPlan.moneyLeftToAllocate, 27500);
  assert.equal(customPlan.emergencyAllocation, 5500);
  assert.equal(customPlan.wantsAllowance, 22000);
});

test('recurring-only Essential Commitments: one-time essential rows flow to Wants, linked recurring & variable bills stay Essential', () => {
  const oneTimeLegacyEssential = {
    id: 'e-legacy',
    wallet_id: 'w1',
    amount: 2500,
    expense_date: '2027-01-05',
    expense_class: 'essential', // old DB row with NO recurring_id / is_recurring / variable_bill_id
    categories: { name: 'Healthcare' },
  };
  const oneTimeGrocery = {
    id: 'e-groc',
    wallet_id: 'w1',
    amount: 1800,
    expense_date: '2027-01-06',
    expense_class: 'essential',
    categories: { name: 'Grocery' },
  };
  const linkedRecurringEssential = {
    id: 'e-rec-ess',
    wallet_id: 'w1',
    amount: 10000,
    expense_date: '2027-01-05',
    is_recurring: true,
    recurring_id: 'r-rent',
    expense_class: 'essential',
    categories: { name: 'Rent' },
  };
  const linkedVarBillEssential = {
    id: 'e-vb-ess',
    wallet_id: 'w1',
    amount: 3200,
    expense_date: '2027-01-10',
    variable_bill_id: 'r-meralco',
    expense_class: 'essential',
    categories: { name: 'Bills' },
  };
  const linkedRecurringWants = {
    id: 'e-rec-wants',
    wallet_id: 'w1',
    amount: 550,
    expense_date: '2027-01-12',
    is_recurring: true,
    recurring_id: 'r-netflix',
    expense_class: 'non_essential',
    categories: { name: 'Subscriptions' },
  };

  assert.equal(isLinkedRecurringExpense(oneTimeLegacyEssential), false);
  assert.equal(isEssentialExpense(oneTimeLegacyEssential, 'Healthcare'), false);
  assert.equal(isGroceryBudgetExpense(oneTimeLegacyEssential, 'Healthcare'), false);

  assert.equal(isEssentialExpense(oneTimeGrocery, 'Grocery'), false);
  assert.equal(isGroceryBudgetExpense(oneTimeGrocery, 'Grocery'), true);

  assert.equal(isLinkedRecurringExpense(linkedRecurringEssential), true);
  assert.equal(isEssentialExpense(linkedRecurringEssential, 'Rent'), true);

  assert.equal(isLinkedRecurringExpense(linkedVarBillEssential), true);
  assert.equal(isEssentialExpense(linkedVarBillEssential, 'Bills'), true);

  assert.equal(isLinkedRecurringExpense(linkedRecurringWants), true);
  assert.equal(isEssentialExpense(linkedRecurringWants, 'Subscriptions'), false);

  const recurring = [
    {
      id: 'r-rent',
      type: 'expense',
      amount: 10000,
      description: 'Rent',
      wallet_id: 'w1',
      frequency_type: 'monthly',
      day_of_month: 5,
      expense_class: 'essential',
      is_active: true,
    },
    {
      id: 'r-meralco',
      type: 'expense',
      amount: 4000,
      description: 'Meralco',
      wallet_id: 'w1',
      frequency_type: 'monthly',
      day_of_month: 10,
      expense_class: 'essential',
      is_variable_bill: true,
      is_active: true,
    },
    {
      id: 'r-netflix',
      type: 'expense',
      amount: 550,
      description: 'Netflix',
      wallet_id: 'w1',
      frequency_type: 'monthly',
      day_of_month: 12,
      expense_class: 'non_essential',
      is_active: true,
    },
  ];

  const plan = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses: [
      oneTimeLegacyEssential,
      oneTimeGrocery,
      linkedRecurringEssential,
      linkedVarBillEssential,
      linkedRecurringWants,
    ],
    monthIncome: [
      { id: 'i1', wallet_id: 'w1', amount: 50000, income_date: '2027-01-01', budget_allocation: 'budget' },
    ],
    recurring,
    budgetSettings: { emergency_mode: 'percent', emergency_value: 20, grocery_budget: 8000 },
    todayYmd: '2027-01-15',
  });

  // Essentials: Rent (10,000 posted) + Meralco (4,000 cap) = 14,000 (legacy one-time 2,500 excluded!)
  assert.equal(plan.postedEssentialExpenses, 10000);
  assert.equal(plan.essentialVariableBillsReserved, 4000);
  assert.equal(plan.committedEssentials, 14000);
  // Grocery: 1,800 tracked in Grocery Budget
  assert.equal(plan.grocerySpent, 1800);
  // Wants spent: legacy one-time 2,500 + posted Netflix 550 = 3,050
  assert.equal(plan.postedNonEssentialExpenses, 3050);
  assert.equal(plan.wantsCommittedAndSpent, 3050);
});

test('computeCashOnHand: thisMonth & allTime include unposted recurring without double-counting once posted', () => {
  const recurringTransactions = [
    {
      id: 'r-padala',
      type: 'income',
      amount: 60000,
      description: 'Padala',
      wallet_id: 'w1',
      frequency_type: 'flexible_monthly',
      is_active: true,
    },
    {
      id: 'r-bonus-inc',
      type: 'income',
      amount: 5000,
      description: 'Midmonth Stipend',
      wallet_id: 'w1',
      frequency_type: 'monthly',
      day_of_month: 25,
      is_active: true,
    },
    {
      id: 'r-loan',
      type: 'expense',
      amount: 19498,
      description: 'Car Loan',
      wallet_id: 'w1',
      frequency_type: 'monthly',
      day_of_month: 17,
      expense_class: 'essential',
      is_active: true,
    },
    {
      id: 'r-meralco',
      type: 'expense',
      amount: 5000,
      description: 'Meralco',
      wallet_id: 'w1',
      frequency_type: 'monthly',
      day_of_month: 20,
      expense_class: 'essential',
      is_variable_bill: true,
      is_active: true,
    },
  ];

  // Prior month history + current month posted cash (before recurring income/bills are posted)
  const incomeBefore = [
    { id: 'i-nov', wallet_id: 'w1', amount: 10000, description: 'Nov Income', income_date: '2026-11-15', budget_allocation: 'budget' },
    { id: 'i-cur', wallet_id: 'w1', amount: 16926, description: 'Current Money', income_date: '2026-12-01', budget_allocation: 'exclude' },
  ];
  const expensesBefore = [
    { id: 'e-nov', wallet_id: 'w1', amount: 4000, description: 'Nov Food', expense_date: '2026-11-20' },
    { id: 'e-dec-var-partial', wallet_id: 'w1', amount: 3000, description: 'Meralco Part 1', expense_date: '2026-12-05', variable_bill_id: 'r-meralco' },
  ];

  const before = computeCashOnHand({
    income: incomeBefore,
    expenses: expensesBefore,
    recurringTransactions,
    selectedYear: 2026,
    selectedMonth: 12,
    nowYear: 2026,
    nowMonth: 12,
  });

  // thisMonth (Dec 2026):
  // postedInflow = 16,926; unpostedInflow = 60,000 + 5,000 = 65,000 -> inflow = 81,926
  // postedOutflow = 3,000 (partial Meralco); unpostedOutflow = 19,498 (Loan) + 2,000 (Meralco remaining 5000-3000) = 21,498 -> outflow = 24,498
  // balance = 81,926 - 24,498 = 57,428
  assert.equal(before.thisMonth.postedInflow, 16926);
  assert.equal(before.thisMonth.unpostedRecurringInflow, 65000);
  assert.equal(before.thisMonth.inflow, 81926);
  assert.equal(before.thisMonth.postedOutflow, 3000);
  assert.equal(before.thisMonth.unpostedRecurringOutflow, 21498);
  assert.equal(before.thisMonth.outflow, 24498);
  assert.equal(before.thisMonth.balance, 57428);
  assert.equal(before.thisMonth.hasUnpostedRecurring, true);

  // allTime: posted history (10,000 + 16,926 = 26,926; 4,000 + 3,000 = 7,000) + current month unposted (65,000 in, 21,498 out)
  assert.equal(before.allTime.postedInflow, 26926);
  assert.equal(before.allTime.unpostedRecurringInflow, 65000);
  assert.equal(before.allTime.inflow, 91926);
  assert.equal(before.allTime.postedOutflow, 7000);
  assert.equal(before.allTime.unpostedRecurringOutflow, 21498);
  assert.equal(before.allTime.outflow, 28498);
  assert.equal(before.allTime.balance, 63428);
  assert.equal(before.allTime.hasUnpostedRecurring, true);

  // After posting Padala (via recurring_id), Stipend (via fallback description+amount), Car Loan, and overpaying Meralco (+3200 -> 6200 total > 5000 cap):
  const after = computeCashOnHand({
    income: [
      ...incomeBefore,
      { id: 'i-padala', wallet_id: 'w1', amount: 60000, description: 'Padala', income_date: '2026-12-03', recurring_id: 'r-padala', budget_allocation: 'budget' },
      { id: 'i-stipend', wallet_id: 'w1', amount: 5000, description: 'midmonth stipend', income_date: '2026-12-25', budget_allocation: 'wants' },
    ],
    expenses: [
      ...expensesBefore,
      { id: 'e-loan', wallet_id: 'w1', amount: 19498, description: 'Car Loan', expense_date: '2026-12-17', recurring_id: 'r-loan' },
      { id: 'e-meralco-2', wallet_id: 'w1', amount: 3200, description: 'Meralco Part 2', expense_date: '2026-12-20', variable_bill_id: 'r-meralco' },
    ],
    recurringTransactions,
    selectedYear: 2026,
    selectedMonth: 12,
    nowYear: 2026,
    nowMonth: 12,
  });

  // Zero double-counting! Unposted recurring drops to 0 for both inflow and outflow.
  assert.equal(after.thisMonth.postedInflow, 81926);
  assert.equal(after.thisMonth.unpostedRecurringInflow, 0);
  assert.equal(after.thisMonth.inflow, 81926);
  assert.equal(after.thisMonth.postedOutflow, 25698); // 3000 + 19498 + 3200
  assert.equal(after.thisMonth.unpostedRecurringOutflow, 0);
  assert.equal(after.thisMonth.outflow, 25698);
  assert.equal(after.thisMonth.balance, 56228);
  assert.equal(after.thisMonth.hasUnpostedRecurring, false);

  // Viewing a future month (Jan 2027 while now is Dec 2026):
  // allTime STILL uses Dec 2026 (nowYear/nowMonth) unposted recurring only — never projects future months!
  const viewingFuture = computeCashOnHand({
    income: [
      ...incomeBefore,
      { id: 'i-padala', wallet_id: 'w1', amount: 60000, description: 'Padala', income_date: '2026-12-03', recurring_id: 'r-padala', budget_allocation: 'budget' },
      { id: 'i-stipend', wallet_id: 'w1', amount: 5000, description: 'Midmonth Stipend', income_date: '2026-12-25', recurring_id: 'r-bonus-inc' },
    ],
    expenses: [
      ...expensesBefore,
      { id: 'e-loan', wallet_id: 'w1', amount: 19498, description: 'Car Loan', expense_date: '2026-12-17', recurring_id: 'r-loan' },
      { id: 'e-meralco-2', wallet_id: 'w1', amount: 2000, description: 'Meralco Part 2', expense_date: '2026-12-20', variable_bill_id: 'r-meralco' },
    ],
    recurringTransactions,
    selectedYear: 2027,
    selectedMonth: 1,
    nowYear: 2026,
    nowMonth: 12,
  });

  // Jan 2027 thisMonth projects Jan 2027 unposted recurring (65,000 in, 24,498 out)
  assert.equal(viewingFuture.thisMonth.inflow, 65000);
  assert.equal(viewingFuture.thisMonth.outflow, 24498);
  assert.equal(viewingFuture.thisMonth.hasUnpostedRecurring, true);
  // allTime uses Dec 2026 (already fully posted -> 0 unposted!)
  assert.equal(viewingFuture.allTime.unpostedRecurringInflow, 0);
  assert.equal(viewingFuture.allTime.unpostedRecurringOutflow, 0);
  assert.equal(viewingFuture.allTime.hasUnpostedRecurring, false);

  // Fallback matching parity: exact centavo equality for fixed rules, description + optional category_id for variable bills
  const fixedIncRule = { id: 'r-fi', description: 'Stipend', amount: 100.01 };
  assert.equal(matchesRecurringIncomeRow({ description: 'stipend', amount: 100.01 }, fixedIncRule), true);
  assert.equal(matchesRecurringIncomeRow({ description: 'stipend', amount: 100.02 }, fixedIncRule), false);

  const fixedExpRule = { id: 'r-fe', description: 'Spotify', amount: 100.01, is_variable_bill: false };
  assert.equal(matchesRecurringExpenseRow({ description: 'spotify', amount: 100.01 }, fixedExpRule), true);
  assert.equal(matchesRecurringExpenseRow({ description: 'spotify', amount: 100.02 }, fixedExpRule), false);

  const varExpRule = { id: 'r-ve', description: 'Meralco', amount: 5000, category_id: 'cat-bills', is_variable_bill: true };
  assert.equal(
    matchesRecurringExpenseRow({ description: 'meralco', amount: 3800, category_id: 'cat-bills' }, varExpRule),
    true,
  );
  assert.equal(
    matchesRecurringExpenseRow({ description: 'meralco', amount: 3800, category_id: null }, varExpRule),
    true,
  );
  assert.equal(
    matchesRecurringExpenseRow({ description: 'meralco', amount: 3800, category_id: 'cat-other' }, varExpRule),
    false,
  );
});

test('v2.3 income allocations: 50/50 split, custom split with remainder, clamping, and frozen base waterfall', () => {
  assert.deepEqual(INCOME_ALLOCATIONS, [
    'exclude',
    'budget',
    'wants',
    'emergency',
    'sinking',
    'split',
    'grocery',
    'utilities',
    'next_month',
  ]);
  assert.equal(resolveIncomeAllocation({ budget_allocation: 'split' }), 'split');
  assert.equal(resolveIncomeAllocation({ budget_allocation: 'grocery' }), 'grocery');
  assert.equal(resolveIncomeAllocation({ budget_allocation: 'next_month' }), 'next_month');
  assert.equal(isIncomeAllocationConstraintError({ code: '23514' }), true);
  assert.equal(
    isIncomeAllocationConstraintError({ message: 'violates check constraint "income_budget_allocation_check"' }),
    true,
  );
  assert.equal(isIncomeAllocationConstraintError({ code: '23505' }), false);

  // Clamping negative values and strict greedy order cap (wants -> grocery -> emergency -> sinking -> next_month)
  const clamped = normalizeAllocationSplits(
    { wants: -50, grocery: 600, emergency: 500, sinking: 300, next_month: 200, sinking_fund_id: 'sf-1' },
    100000, // ₱1,000.00
  );
  assert.equal(clamped.wantsCents, 0);
  assert.equal(clamped.groceryCents, 60000);
  assert.equal(clamped.emergencyCents, 40000); // capped to remaining ₱400
  assert.equal(clamped.sinkingCents, 0);
  assert.equal(clamped.nextMonthCents, 0);
  assert.equal(clamped.allocatedCents, 100000);
  assert.equal(clamped.unallocatedCents, 0);

  const sinkingFunds = [
    {
      id: 'sf-car',
      name: 'Car Maintenance',
      target_amount: 12000,
      saved_amount: 1000,
      target_date: '2027-06-01',
      monthly_override: 2000,
      is_active: true,
    },
  ];
  const baseSalary = {
    id: 'inc-sal',
    wallet_id: 'w1',
    amount: 50000,
    description: 'Salary',
    income_date: '2026-12-01',
    budget_allocation: 'budget',
  };

  // Baseline plan without any windfalls
  const baseline = computeBudgetPlan({
    year: 2026,
    month: 12,
    monthExpenses: [],
    monthIncome: [baseSalary],
    allIncome: [baseSalary],
    recurring: [],
    budgetSettings: {
      emergency_mode: 'percent',
      emergency_value: 20,
      emergency_current_balance: 10000,
      grocery_budget: 8000,
    },
    sinkingFunds,
    todayYmd: '2026-12-10',
  });

  // Add 50/50 split (₱1,000.01 -> ₱500.01 wants / ₱500.00 emergency) + custom split (₱10,000 across all 5 + ₱1,000 remainder)
  const split5050 = {
    id: 'inc-5050',
    wallet_id: 'w1',
    amount: 1000.01,
    description: 'Side Gig 50/50',
    income_date: '2026-12-05',
    budget_allocation: 'split',
    allocation_splits: { wants: 500.01, emergency: 500 },
  };
  const customSplit = {
    id: 'inc-custom',
    wallet_id: 'w1',
    amount: 10000,
    description: 'Year-End Bonus',
    income_date: '2026-12-10',
    budget_allocation: 'split',
    allocation_splits: {
      wants: 2000,
      grocery: 1500,
      emergency: 2500,
      sinking: 2000,
      sinking_fund_id: 'sf-car',
      next_month: 1000,
    },
  };
  const allMonthIncome = [baseSalary, split5050, customSplit];

  const withSplits = computeBudgetPlan({
    year: 2026,
    month: 12,
    monthExpenses: [],
    monthIncome: allMonthIncome,
    allIncome: allMonthIncome,
    recurring: [],
    budgetSettings: {
      emergency_mode: 'percent',
      emergency_value: 20,
      emergency_current_balance: 10000,
      grocery_budget: 8000,
    },
    sinkingFunds,
    todayYmd: '2026-12-10',
  });

  // Base waterfall MUST NOT shift!
  assert.equal(withSplits.plannedIncome, baseline.plannedIncome); // 50,000
  assert.equal(withSplits.moneyLeftToAllocate, baseline.moneyLeftToAllocate); // 40,000
  assert.equal(withSplits.baseEmergencyAllocation, baseline.baseEmergencyAllocation); // 8,000
  assert.equal(withSplits.emergencyAllocation, baseline.emergencyAllocation); // 8,000

  // Windfall buckets populated accurately
  assert.equal(withSplits.extraWantsIncome, 2500.01);
  assert.equal(withSplits.wantsAllowance, fromCents(toCents(baseline.wantsAllowance) + 250001));
  assert.equal(withSplits.extraGroceryIncome, 1500);
  assert.equal(withSplits.effectiveGroceryBudget, 9500); // 8000 base + 1500 extra
  assert.equal(withSplits.monthDirectEmergencyIncome, 3000); // 500 + 2500
  assert.equal(withSplits.allTimeDirectEmergencyIncome, 3000);
  assert.equal(withSplits.effectiveEmergencyBalance, 13000); // 10000 + 3000
  assert.equal(withSplits.monthDirectSinkingIncome, 2000);
  assert.equal(withSplits.sinkingFundContributions[0].directAdded, 2000);
  assert.equal(withSplits.sinkingFundContributions[0].effectiveSaved, 3000); // 1000 + 2000
  assert.equal(withSplits.savedForNextMonth, 1000);
  assert.equal(withSplits.extraAllocationsTotal, 10000.01); // 1000.01 + 9000 allocated

  // Unallocated remainder (10000 - 9000 = 1000) lands in otherCashTotal with row id preserved
  assert.equal(withSplits.otherCashTotal, 1000);
  assert.equal(withSplits.otherCashItems.length, 1);
  assert.equal(withSplits.otherCashItems[0].id, 'inc-custom');
  assert.equal(withSplits.otherCashItems[0].amount, 1000);
  assert.ok(withSplits.extraAllocationItems.every((item) => Boolean(item.id)));
});

test('v2.3 grocery windfall raises effectiveGroceryBudget without shifting moneyLeftToAllocate', () => {
  const monthIncome = [
    { id: 'i-sal', wallet_id: 'w1', amount: 40000, description: 'Salary', income_date: '2026-12-01', budget_allocation: 'budget' },
    { id: 'i-groc', wallet_id: 'w1', amount: 3000, description: 'Grocery Voucher', income_date: '2026-12-05', budget_allocation: 'grocery' },
  ];
  const monthExpenses = [
    { id: 'e-g1', wallet_id: 'w1', amount: 9500, description: 'Supermarket', expense_date: '2026-12-10', categories: { name: 'Grocery' } },
  ];

  const plan = computeBudgetPlan({
    year: 2026,
    month: 12,
    monthExpenses,
    monthIncome,
    allIncome: monthIncome,
    budgetSettings: { emergency_mode: 'percent', emergency_value: 20, grocery_budget: 8000 },
    todayYmd: '2026-12-15',
  });

  // Base grocery_budget = 8,000 -> moneyLeftToAllocate = 40,000 - 8,000 = 32,000 (NOT 29,000!)
  assert.equal(plan.groceryBudget, 8000);
  assert.equal(plan.extraGroceryIncome, 3000);
  assert.equal(plan.effectiveGroceryBudget, 11000);
  assert.equal(plan.grocerySpent, 9500);
  assert.equal(plan.groceryRemaining, 1500);
  assert.equal(plan.groceryOverage, 0); // covered by extra grocery income!
  assert.equal(plan.directGroceryItems.length, 1);
  assert.equal(plan.moneyLeftToAllocate, 32000);
  assert.equal(plan.baseEmergencyAllocation, 6400);
  assert.equal(plan.wantsAllowance, 25600);
});

test('v2.3 next_month allocation parks in Dec and carries over into Jan plannedIncome', () => {
  const allIncome = [
    { id: 'i-dec-sal', wallet_id: 'w1', amount: 50000, description: 'Dec Salary', income_date: '2026-12-01', budget_allocation: 'budget' },
    { id: 'i-dec-next', wallet_id: 'w1', amount: 7500, description: 'Early Jan Freelance', income_date: '2026-12-20', budget_allocation: 'next_month' },
    {
      id: 'i-dec-split',
      wallet_id: 'w1',
      amount: 4000,
      description: 'Split Bonus',
      income_date: '2026-12-22',
      budget_allocation: 'split',
      allocation_splits: { wants: 1500, next_month: 2500 },
    },
    { id: 'i-jan-sal', wallet_id: 'w1', amount: 50000, description: 'Jan Salary', income_date: '2027-01-01', budget_allocation: 'budget' },
  ];

  const decPlan = computeBudgetPlan({
    year: 2026,
    month: 12,
    monthExpenses: [],
    monthIncome: allIncome.slice(0, 3),
    allIncome,
    budgetSettings: { emergency_mode: 'percent', emergency_value: 20, grocery_budget: 8000 },
    todayYmd: '2026-12-25',
  });
  assert.equal(decPlan.plannedIncome, 50000);
  assert.equal(decPlan.savedForNextMonth, 10000); // 7500 + 2500
  assert.equal(decPlan.priorMonthCarryover, 0);

  const janPlan = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses: [],
    monthIncome: [allIncome[3]],
    allIncome,
    budgetSettings: { emergency_mode: 'percent', emergency_value: 20, grocery_budget: 8000 },
    todayYmd: '2027-01-05',
  });
  assert.equal(janPlan.priorMonthCarryover, 10000);
  assert.equal(janPlan.plannedIncome, 60000); // 50,000 + 10,000 carryover
  assert.ok(
    janPlan.incomeBreakdown.some(
      (item) => item.label === 'Carryover from Dec' && item.amount === 10000 && item.kind === 'carryover',
    ),
  );
});

test('v2.3 month-end auto-sweep: Dec unspent grocery + unsettled bill sweep 50/50 into Jan; guards prevent double-sweep, pre-ledger, and premature sweep', () => {
  const meralcoRule = {
    id: 'r-meralco',
    type: 'expense',
    amount: 4000,
    description: 'Meralco',
    wallet_id: 'w1',
    category_id: 'cat-bills',
    frequency_type: 'monthly',
    day_of_month: 20,
    expense_class: 'essential',
    is_variable_bill: true,
    spillover_wants_pct: 50,
    is_active: true,
  };
  const allExpenses = [
    { id: 'e-dec-groc', wallet_id: 'w1', amount: 6000, description: 'Dec Grocery', expense_date: '2026-12-10', categories: { name: 'Grocery' } },
    { id: 'e-dec-bill', wallet_id: 'w1', amount: 3200, description: 'Dec Meralco', expense_date: '2026-12-18', variable_bill_id: 'r-meralco', categories: { name: 'Bills' } },
  ];
  const janIncome = [
    { id: 'i-jan', wallet_id: 'w1', amount: 50000, description: 'Jan Salary', income_date: '2027-01-01', budget_allocation: 'budget' },
  ];
  const settings = {
    emergency_mode: 'percent',
    emergency_value: 20,
    default_spillover_wants_pct: 50,
    grocery_budget: 8000,
  };

  // 1. Jan 2027 after Dec ended (todayYmd = '2027-01-01'):
  // Dec unspent grocery: 8000 - 6000 = 2000 -> +1000 Wants, +1000 EF
  // Dec unsettled Meralco: 4000 - 3200 = 800 -> +400 Wants, +400 EF
  // Total auto-sweep = 2800 (+1400 Wants / +1400 EF)
  // Jan base waterfall: 50,000 - 4,000 (Meralco cap) - 8,000 (Grocery) = 38,000 moneyLeftToAllocate
  // Jan base EF = 20% of 38,000 = 7,600; Jan base Wants = 30,400
  const janSwept = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses: [],
    monthIncome: janIncome,
    allExpenses,
    allIncome: janIncome,
    recurring: [meralcoRule],
    budgetSettings: settings,
    variableBillMonths: [], // Meralco NOT settled in Dec
    todayYmd: '2027-01-01',
  });

  assert.equal(janSwept.moneyLeftToAllocate, 38000); // NOT reduced by sweep!
  assert.equal(janSwept.baseEmergencyAllocation, 7600);
  assert.equal(janSwept.priorMonthAutoSweep.groceryLeftover, 2000);
  assert.equal(janSwept.priorMonthAutoSweep.billsLeftover, 800);
  assert.equal(janSwept.priorMonthAutoSweep.total, 2800);
  assert.equal(janSwept.priorMonthAutoSweep.toWants, 1400);
  assert.equal(janSwept.priorMonthAutoSweep.toEmergency, 1400);
  assert.equal(janSwept.priorMonthAutoSweep.items.length, 2);
  assert.equal(janSwept.emergencyAllocation, 9000); // 7600 + 1400
  assert.equal(janSwept.wantsAllowance, 31800); // 30400 + 1400
  assert.ok(janSwept.wantsAllowanceBreakdown.some((b) => b.kind === 'autosweep'));

  // 2. Settled variable bill in Dec MUST NOT be double-swept!
  const janWithSettledDecBill = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses: [],
    monthIncome: janIncome,
    allExpenses,
    allIncome: janIncome,
    recurring: [meralcoRule],
    budgetSettings: settings,
    variableBillMonths: [{ recurring_id: 'r-meralco', year: 2026, month: 12, is_settled: true }],
    todayYmd: '2027-01-05',
  });
  assert.equal(janWithSettledDecBill.priorMonthAutoSweep.groceryLeftover, 2000);
  assert.equal(janWithSettledDecBill.priorMonthAutoSweep.billsLeftover, 0);
  assert.equal(janWithSettledDecBill.priorMonthAutoSweep.total, 2000);
  assert.equal(janWithSettledDecBill.priorMonthAutoSweep.toWants, 1000);
  assert.equal(janWithSettledDecBill.priorMonthAutoSweep.toEmergency, 1000);

  // 3. Active month before prev month ends (todayYmd <= '2026-12-31') -> NOT swept!
  const janBeforeDecEnds = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses: [],
    monthIncome: janIncome,
    allExpenses,
    allIncome: janIncome,
    recurring: [meralcoRule],
    budgetSettings: settings,
    variableBillMonths: [],
    todayYmd: '2026-12-31',
  });
  assert.equal(janBeforeDecEnds.priorMonthAutoSweep.total, 0);
  assert.equal(janBeforeDecEnds.wantsAllowance, 30400);
  assert.equal(janBeforeDecEnds.emergencyAllocation, 7600);

  // 4. Pre-ledger Nov 2026 NEVER swept into Dec 2026!
  const decPlan = computeBudgetPlan({
    year: 2026,
    month: 12,
    monthExpenses: [],
    monthIncome: [{ id: 'i-dec', wallet_id: 'w1', amount: 50000, income_date: '2026-12-01', budget_allocation: 'budget' }],
    allExpenses: [],
    recurring: [meralcoRule],
    budgetSettings: settings,
    variableBillMonths: [],
    todayYmd: '2026-12-15',
  });
  assert.equal(decPlan.priorMonthAutoSweep.total, 0);
  assert.equal(decPlan.priorMonthAutoSweep.items.length, 0);
});

test('v2.3 unified variable bill unique-category auto-matching vs ambiguous multi-bill category', () => {
  const meralco = {
    id: 'vb-meralco',
    type: 'expense',
    amount: 4000,
    description: 'Meralco',
    wallet_id: 'w1',
    category_id: 'cat-bills',
    frequency_type: 'monthly',
    day_of_month: 20,
    expense_class: 'essential',
    is_variable_bill: true,
    is_active: true,
  };
  const maynilad = {
    id: 'vb-maynilad',
    type: 'expense',
    amount: 1200,
    description: 'Maynilad',
    wallet_id: 'w1',
    category_id: 'cat-bills',
    frequency_type: 'monthly',
    day_of_month: 22,
    expense_class: 'essential',
    is_variable_bill: true,
    is_active: true,
  };

  // Helper check: unique match vs ambiguous (2 bills in same category)
  assert.equal(resolveUniqueVariableBillForCategory('cat-bills', [meralco])?.id, 'vb-meralco');
  assert.equal(resolveUniqueVariableBillForCategory('cat-bills', [meralco, maynilad]), null);
  assert.equal(resolveUniqueVariableBillForCategory('cat-other', [meralco]), null);

  const unlinkedBillsExpense = {
    id: 'e-unlinked-bill',
    wallet_id: 'w1',
    amount: 3100,
    description: 'Electric Bill',
    expense_date: '2027-01-15',
    category_id: 'cat-bills',
    categories: { name: 'Bills' },
  };
  const monthIncome = [
    { id: 'i1', wallet_id: 'w1', amount: 30000, income_date: '2027-01-01', budget_allocation: 'budget' },
  ];

  // Unique category -> auto-matches Meralco and is NOT double-counted in Wants!
  const uniquePlan = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses: [unlinkedBillsExpense],
    monthIncome,
    recurring: [meralco],
    budgetSettings: { emergency_mode: 'percent', emergency_value: 20, grocery_budget: 0 },
    todayYmd: '2027-01-16',
  });
  assert.equal(uniquePlan.variableBills[0].actual, 3100);
  assert.equal(uniquePlan.postedNonEssentialExpenses, 0);

  // Ambiguous (Meralco + Maynilad share cat-bills) -> does NOT auto-match either bill!
  const ambiguousPlan = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses: [unlinkedBillsExpense],
    monthIncome,
    recurring: [meralco, maynilad],
    budgetSettings: { emergency_mode: 'percent', emergency_value: 20, grocery_budget: 0 },
    todayYmd: '2027-01-16',
  });
  assert.equal(ambiguousPlan.variableBills[0].actual, 0);
  assert.equal(ambiguousPlan.variableBills[1].actual, 0);
  assert.equal(ambiguousPlan.postedNonEssentialExpenses, 3100);
});

test('v2.3 emergency fund expense tag (use_emergency_fund) and wantsCategoryBreakdown', () => {
  const recurring = [
    {
      id: 'r-netflix',
      type: 'expense',
      amount: 550,
      description: 'Netflix',
      wallet_id: 'w1',
      frequency_type: 'monthly',
      day_of_month: 15,
      expense_class: 'non_essential',
      categories: { name: 'Subscriptions' },
      is_active: true,
    },
  ];
  const monthIncome = [
    { id: 'i-sal', wallet_id: 'w1', amount: 40000, description: 'Salary', income_date: '2027-01-01', budget_allocation: 'budget' },
    { id: 'i-ef', wallet_id: 'w1', amount: 5000, description: 'EF Topup', income_date: '2027-01-02', budget_allocation: 'emergency' },
  ];
  const efErExpense = {
    id: 'e-ef-er',
    wallet_id: 'w1',
    amount: 4500,
    description: 'ER Visit',
    expense_date: '2027-01-08',
    use_emergency_fund: true,
    categories: { name: 'Healthcare' },
  };
  const efGroceryExpense = {
    id: 'e-ef-groc',
    wallet_id: 'w1',
    amount: 1500,
    description: 'Emergency Typhoon Supplies',
    expense_date: '2027-01-09',
    use_emergency_fund: true,
    categories: { name: 'Grocery' },
  };
  const priorEfExpense = {
    id: 'e-ef-prior',
    wallet_id: 'w1',
    amount: 2000,
    description: 'Dec Tire Repair',
    expense_date: '2026-12-20',
    use_emergency_fund: true,
    categories: { name: 'Transportation' },
  };
  const regularExpenses = [
    { id: 'e-groc', wallet_id: 'w1', amount: 3000, description: 'Weekly Groceries', expense_date: '2027-01-05', categories: { name: 'Grocery' } },
    { id: 'e-dine-1', wallet_id: 'w1', amount: 1200, description: 'Dinner', expense_date: '2027-01-06', categories: { name: 'Dining' } },
    { id: 'e-dine-2', wallet_id: 'w1', amount: 800, description: 'Lunch', expense_date: '2027-01-07', categories: { name: 'Dining' } },
    { id: 'e-shop', wallet_id: 'w1', amount: 900, description: 'Sneakers', expense_date: '2027-01-10', categories: { name: 'Shopping' } },
  ];
  const monthExpenses = [...regularExpenses, efErExpense, efGroceryExpense];
  const allExpenses = [priorEfExpense, ...monthExpenses];

  assert.equal(isEmergencyFundExpense(efErExpense), true);
  assert.equal(isGroceryBudgetExpense(efGroceryExpense, 'Grocery'), false);

  const plan = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses,
    monthIncome,
    allExpenses,
    allIncome: monthIncome,
    recurring,
    budgetSettings: {
      emergency_mode: 'percent',
      emergency_value: 20,
      emergency_current_balance: 20000,
      grocery_budget: 8000,
    },
    todayYmd: '2026-12-31', // disable Dec->Jan auto-sweep to isolate EF & Wants checks cleanly
  });

  // EF balance = 20,000 starting + 5,000 direct EF income - (2,000 + 4,500 + 1,500) all-time EF spent = 17,000
  assert.equal(plan.monthEmergencyFundSpent, 6000);
  assert.equal(plan.allTimeEmergencyFundSpent, 8000);
  assert.equal(plan.effectiveEmergencyBalance, 17000);
  assert.equal(plan.emergencyFundSpentItems.length, 2);
  assert.equal(plan.emergencyFundSpentItems[0].categoryName, 'Healthcare');

  // EF expenses MUST NOT reduce groceryRemaining or wantsLeftMonth!
  assert.equal(plan.grocerySpent, 3000);
  assert.equal(plan.groceryRemaining, 5000);
  assert.equal(plan.postedNonEssentialExpenses, 2900); // 1200 + 800 + 900
  assert.equal(plan.nonEssentialRecurringCommitted, 550); // Netflix
  assert.equal(plan.wantsCommittedAndSpent, 3450);
  // Base waterfall: 40,000 - 8,000 = 32,000; EF 20% = 6,400; Wants allowance = 25,600; Wants left = 25,600 - 3,450 = 22,150
  assert.equal(plan.wantsLeftMonth, 22150);

  // wantsCategoryBreakdown sorted descending, centavo-exact, excludes EF & Grocery
  assert.deepEqual(plan.wantsCategoryBreakdown, [
    { categoryName: 'Dining', amount: 2000, count: 2 },
    { categoryName: 'Shopping', amount: 900, count: 1 },
    { categoryName: 'Subscriptions', amount: 550, count: 1 },
  ]);

  // EF expenses STILL count as real cash outflow in computeCashOnHand!
  const cash = computeCashOnHand({
    income: monthIncome,
    expenses: allExpenses,
    recurringTransactions: [],
    selectedYear: 2027,
    selectedMonth: 1,
    nowYear: 2027,
    nowMonth: 1,
  });
  assert.equal(cash.thisMonth.postedOutflow, 11900); // 3000 + 1200 + 800 + 900 + 4500 + 1500
  assert.equal(cash.allTime.postedOutflow, 13900); // + 2000 prior EF
});

test('v2.4 emergencySourceBreakdown: marginal sequential attribution, recurring-first stability, centavo conservation, fixed mode, and emergencyDirectItems', () => {
  const padalaRule = {
    id: 'r-padala',
    type: 'income',
    amount: 60000,
    description: 'Padala',
    wallet_id: 'w1',
    frequency_type: 'monthly',
    day_of_month: 15,
    is_active: true,
  };
  const rentRule = {
    id: 'r-rent',
    type: 'expense',
    amount: 40000,
    description: 'Rent',
    wallet_id: 'w1',
    frequency_type: 'monthly',
    day_of_month: 5,
    expense_class: 'essential',
    is_active: true,
  };
  const sinkingFunds = [
    {
      id: 'sf-1',
      name: 'Annual Fund',
      target_amount: 6000,
      saved_amount: 0,
      target_date: '2026-12-31',
      monthly_override: 6000,
      is_active: true,
    },
  ];
  // Fixed deductions = 40,000 (Rent) + 6,000 (Sinking) + 8,000 (Grocery) = 54,000
  const settings = {
    emergency_mode: 'percent',
    emergency_value: 10,
    grocery_budget: 8000,
  };

  const oldCarryover = {
    id: 'i-carry',
    wallet_id: 'w1',
    amount: 15000,
    description: 'Old Carryover',
    income_date: '2026-12-01',
    budget_allocation: 'budget',
  };
  const minorIncome = {
    id: 'i-minor',
    wallet_id: 'w1',
    amount: 1000,
    description: 'Minor Income',
    income_date: '2026-12-10',
    budget_allocation: 'budget',
  };
  const padalaPosted = {
    id: 'i-padala',
    wallet_id: 'w1',
    amount: 60000,
    description: 'Padala',
    income_date: '2026-12-15',
    recurring_id: 'r-padala',
    budget_allocation: 'budget',
  };

  // 1. Before Minor Income arrives & while Padala is still expected (unposted)
  const beforeMinorPlan = computeBudgetPlan({
    year: 2026,
    month: 12,
    monthExpenses: [],
    monthIncome: [oldCarryover],
    recurring: [padalaRule, rentRule],
    budgetSettings: settings,
    sinkingFunds,
    todayYmd: '2026-12-05',
  });
  assert.equal(beforeMinorPlan.baseEmergencyAllocation, 2100);
  assert.deepEqual(
    beforeMinorPlan.emergencySourceBreakdown.map((s) => ({
      label: s.label,
      incomeAmount: s.incomeAmount,
      allocatableAmount: s.allocatableAmount,
      efAmount: s.efAmount,
      kind: s.kind,
    })),
    [
      { label: 'Padala', incomeAmount: 60000, allocatableAmount: 6000, efAmount: 600, kind: 'expected' },
      { label: 'Old Carryover', incomeAmount: 15000, allocatableAmount: 15000, efAmount: 1500, kind: 'posted' },
    ],
  );

  // 2. Minor Income arrives Dec 10 (Padala still unposted): prior sources MUST remain 600 & 1500!
  const withMinorUnpostedPlan = computeBudgetPlan({
    year: 2026,
    month: 12,
    monthExpenses: [],
    monthIncome: [oldCarryover, minorIncome],
    recurring: [padalaRule, rentRule],
    budgetSettings: settings,
    sinkingFunds,
    todayYmd: '2026-12-10',
  });
  assert.equal(withMinorUnpostedPlan.baseEmergencyAllocation, 2200);
  assert.deepEqual(
    withMinorUnpostedPlan.emergencySourceBreakdown.map((s) => ({
      label: s.label,
      incomeAmount: s.incomeAmount,
      allocatableAmount: s.allocatableAmount,
      efAmount: s.efAmount,
    })),
    [
      { label: 'Padala', incomeAmount: 60000, allocatableAmount: 6000, efAmount: 600 },
      { label: 'Old Carryover', incomeAmount: 15000, allocatableAmount: 15000, efAmount: 1500 },
      { label: 'Minor Income', incomeAmount: 1000, allocatableAmount: 1000, efAmount: 100 },
    ],
  );

  // 3. Padala posts on Dec 15 (recurring_id set): ALL source EF amounts remain 100% identical!
  const withPadalaPostedPlan = computeBudgetPlan({
    year: 2026,
    month: 12,
    monthExpenses: [],
    monthIncome: [oldCarryover, minorIncome, padalaPosted],
    recurring: [padalaRule, rentRule],
    budgetSettings: settings,
    sinkingFunds,
    todayYmd: '2026-12-15',
  });
  assert.equal(withPadalaPostedPlan.baseEmergencyAllocation, 2200);
  assert.deepEqual(
    withPadalaPostedPlan.emergencySourceBreakdown.map((s) => ({
      label: s.label,
      incomeAmount: s.incomeAmount,
      allocatableAmount: s.allocatableAmount,
      efAmount: s.efAmount,
      kind: s.kind,
    })),
    [
      { label: 'Padala', incomeAmount: 60000, allocatableAmount: 6000, efAmount: 600, kind: 'posted' },
      { label: 'Old Carryover', incomeAmount: 15000, allocatableAmount: 15000, efAmount: 1500, kind: 'posted' },
      { label: 'Minor Income', incomeAmount: 1000, allocatableAmount: 1000, efAmount: 100, kind: 'posted' },
    ],
  );
  assert.equal(
    withPadalaPostedPlan.incomeBreakdown.find((i) => i.label === 'Padala')?.isRecurring,
    true,
  );
  assert.equal(
    withPadalaPostedPlan.incomeBreakdown.find((i) => i.label === 'Old Carryover')?.isRecurring,
    false,
  );

  // 4. Exact centavo conservation on awkward fractional amounts & percentage (e.g., 15% & 13%)
  for (const pct of [10, 13, 15, 17]) {
    const awkwardPlan = computeBudgetPlan({
      year: 2027,
      month: 1,
      monthExpenses: [],
      monthIncome: [
        { id: 'a1', wallet_id: 'w1', amount: 12345.67, description: 'Salary', income_date: '2027-01-15', recurring_id: 'r-sal', budget_allocation: 'budget' },
        { id: 'a2', wallet_id: 'w1', amount: 3333.33, description: 'Side Gig', income_date: '2027-01-10', budget_allocation: 'budget' },
        { id: 'a3', wallet_id: 'w1', amount: 777.77, description: 'Refund', income_date: '2027-01-03', budget_allocation: 'budget' },
      ],
      allIncome: [
        { id: 'prev-co', wallet_id: 'w1', amount: 444.44, description: 'Dec Carry', income_date: '2026-12-28', budget_allocation: 'next_month' },
        { id: 'a1', wallet_id: 'w1', amount: 12345.67, description: 'Salary', income_date: '2027-01-15', recurring_id: 'r-sal', budget_allocation: 'budget' },
        { id: 'a2', wallet_id: 'w1', amount: 3333.33, description: 'Side Gig', income_date: '2027-01-10', budget_allocation: 'budget' },
        { id: 'a3', wallet_id: 'w1', amount: 777.77, description: 'Refund', income_date: '2027-01-03', budget_allocation: 'budget' },
      ],
      recurring: [
        { id: 'r-sal', type: 'income', amount: 12345.67, description: 'Salary', wallet_id: 'w1', frequency_type: 'monthly', day_of_month: 15, is_active: true },
        { id: 'r-bill', type: 'expense', amount: 13000.11, description: 'Fixed Bill', wallet_id: 'w1', frequency_type: 'monthly', day_of_month: 5, expense_class: 'essential', is_active: true },
      ],
      budgetSettings: { emergency_mode: 'percent', emergency_value: pct, grocery_budget: 0 },
      todayYmd: '2027-01-20',
    });

    // Salary (12345.67) is completely absorbed by Fixed Bill (13000.11) -> efAmount = 0, allocatable = 0;
    // Carryover from Dec (444.44) absorbs remaining 654.44 -> 444.44 absorbed, allocatable = 0;
    // Refund (Jan 3, 777.77) absorbs remaining 210.00 -> allocatable = 567.77;
    // Side Gig (Jan 10, 3333.33) -> allocatable = 3333.33.
    assert.deepEqual(
      awkwardPlan.emergencySourceBreakdown.map((s) => s.label),
      ['Salary', 'Carryover from Dec', 'Refund', 'Side Gig'],
    );
    assert.equal(awkwardPlan.emergencySourceBreakdown[0].allocatableAmount, 0);
    assert.equal(awkwardPlan.emergencySourceBreakdown[0].efAmount, 0);
    assert.equal(awkwardPlan.emergencySourceBreakdown[1].allocatableAmount, 0);
    assert.equal(awkwardPlan.emergencySourceBreakdown[1].efAmount, 0);

    const sumEfCents = awkwardPlan.emergencySourceBreakdown.reduce(
      (sum, s) => sum + toCents(s.efAmount),
      0,
    );
    assert.equal(sumEfCents, toCents(awkwardPlan.baseEmergencyAllocation));
  }

  // 5. Fixed emergency mode sequential cap fill + emergencyDirectItems (direct + split)
  const fixedAndDirectPlan = computeBudgetPlan({
    year: 2027,
    month: 2,
    monthExpenses: [],
    monthIncome: [
      { id: 'f1', wallet_id: 'w1', amount: 15000, description: 'Salary', income_date: '2027-02-05', recurring_id: 'r-f1', budget_allocation: 'budget' },
      { id: 'f2', wallet_id: 'w1', amount: 8000, description: 'Bonus', income_date: '2027-02-12', budget_allocation: 'budget' },
      { id: 'd1', wallet_id: 'w1', amount: 2500, description: 'EF Direct', income_date: '2027-02-07', budget_allocation: 'emergency' },
      {
        id: 'd2',
        wallet_id: 'w1',
        amount: 5000,
        description: 'Tax Refund',
        income_date: '2027-02-14',
        budget_allocation: 'split',
        allocation_splits: { wants: 3000, emergency: 2000 },
      },
    ],
    allIncome: [
      { id: 'prior-ef', wallet_id: 'w1', amount: 9000, description: 'Jan EF', income_date: '2027-01-20', budget_allocation: 'emergency' },
      { id: 'f1', wallet_id: 'w1', amount: 15000, description: 'Salary', income_date: '2027-02-05', recurring_id: 'r-f1', budget_allocation: 'budget' },
      { id: 'f2', wallet_id: 'w1', amount: 8000, description: 'Bonus', income_date: '2027-02-12', budget_allocation: 'budget' },
      { id: 'd1', wallet_id: 'w1', amount: 2500, description: 'EF Direct', income_date: '2027-02-07', budget_allocation: 'emergency' },
      {
        id: 'd2',
        wallet_id: 'w1',
        amount: 5000,
        description: 'Tax Refund',
        income_date: '2027-02-14',
        budget_allocation: 'split',
        allocation_splits: { wants: 3000, emergency: 2000 },
      },
    ],
    recurring: [
      { id: 'r-f1', type: 'income', amount: 15000, description: 'Salary', wallet_id: 'w1', frequency_type: 'monthly', day_of_month: 5, is_active: true },
      { id: 'r-rent', type: 'expense', amount: 10000, description: 'Rent', wallet_id: 'w1', frequency_type: 'monthly', day_of_month: 5, expense_class: 'essential', is_active: true },
    ],
    budgetSettings: { emergency_mode: 'fixed', emergency_value: 7000, grocery_budget: 0 },
    todayYmd: '2027-02-15',
  });
  // Salary (15k) absorbs Rent (10k) -> allocatable 5k -> takes 5k of 7k fixed cap;
  // Bonus (8k) -> allocatable 8k -> takes remaining 2k of 7k fixed cap.
  assert.equal(fixedAndDirectPlan.baseEmergencyAllocation, 7000);
  assert.deepEqual(
    fixedAndDirectPlan.emergencySourceBreakdown.map((s) => ({
      label: s.label,
      allocatableAmount: s.allocatableAmount,
      efAmount: s.efAmount,
    })),
    [
      { label: 'Salary', allocatableAmount: 5000, efAmount: 5000 },
      { label: 'Bonus', allocatableAmount: 8000, efAmount: 2000 },
    ],
  );
  assert.deepEqual(fixedAndDirectPlan.emergencyDirectItems, [
    { label: 'EF Direct', amount: 2500, date: '2027-02-07' },
    { label: 'Tax Refund', amount: 2000, date: '2027-02-14' },
  ]);
});

test('Feature 3 Wants pacing: under-limit today, overspend today, overspend week, Mon-Sun clamping, non-Wants exclusion, non-current month, negative invariant', () => {
  const baseSettings = { emergency_mode: 'fixed', emergency_value: 0, grocery_budget: 5000 };
  const baseIncome = [
    // 36,000 - 5,000 grocery = 31,000 Wants allowance for Dec 2026 (31 days) -> 1,000/day
    { id: 'i-base', wallet_id: 'w1', amount: 36000, income_date: '2026-12-01', budget_allocation: 'budget' },
  ];

  // 1. Under-limit today (Dec 2, 2026, Wednesday: remainingDaysInMonth = 30, wantsLeftStartOfToday = 31000? Wait: use 35000 income -> 30000 Wants -> 1000/day!)
  const income35k = [
    { id: 'i-35k', wallet_id: 'w1', amount: 35000, income_date: '2026-12-01', budget_allocation: 'budget' },
  ];
  const underLimitPlan = computeBudgetPlan({
    year: 2026,
    month: 12,
    monthExpenses: [
      { id: 'e-coffee', wallet_id: 'w1', amount: 350, description: 'Coffee', expense_date: '2026-12-02', categories: { name: 'Dining' } },
    ],
    monthIncome: income35k,
    budgetSettings: baseSettings,
    todayYmd: '2026-12-02',
  });
  // wantsLeftStartOfToday = 30000, remainingDaysInMonth = 30 -> todaySafeBudget = 1000 (anchored!)
  assert.equal(underLimitPlan.isCurrentMonth, true);
  assert.equal(underLimitPlan.todaySafeBudget, 1000);
  assert.equal(underLimitPlan.wantsSpentToday, 350);
  assert.equal(underLimitPlan.todayWantsRemaining, 650);
  assert.equal(underLimitPlan.isOverToday, false);
  assert.deepEqual(underLimitPlan.wantsTodayItems, [
    { label: 'Coffee', amount: 350, categoryName: 'Dining', date: '2026-12-02' },
  ]);
  // Dec 2, 2026 (Wed) -> Mon-Sun clamped to month start Dec 1..Dec 6 (6 days of 31 remaining)
  assert.equal(underLimitPlan.weekStartYmd, '2026-12-01');
  assert.equal(underLimitPlan.weekEndYmd, '2026-12-06');
  assert.equal(underLimitPlan.weekDaysInMonth, 6);
  // weekSafeBudget = round(30000 * 6 / 31) = round(5806.4516) = 5806.45
  assert.equal(underLimitPlan.weekSafeBudget, 5806.45);
  assert.equal(underLimitPlan.wantsSpentThisWeek, 350);
  assert.equal(underLimitPlan.wantsLeftThisWeek, 5456.45);
  assert.equal(underLimitPlan.isOverThisWeek, false);
  assert.equal(underLimitPlan.remainingDaysAfterToday, 29);
  assertNear(underLimitPlan.wantsPerDayAfterToday, 29650 / 29);

  // 2. Overspending today (spent 1500 when todaySafeBudget = 1000)
  const overTodayPlan = computeBudgetPlan({
    year: 2026,
    month: 12,
    monthExpenses: [
      { id: 'e-splurge', wallet_id: 'w1', amount: 1500, description: 'Gadget', expense_date: '2026-12-02', categories: { name: 'Shopping' } },
    ],
    monthIncome: income35k,
    budgetSettings: baseSettings,
    todayYmd: '2026-12-02',
  });
  assert.equal(overTodayPlan.todaySafeBudget, 1000);
  assert.equal(overTodayPlan.wantsSpentToday, 1500);
  assert.equal(overTodayPlan.todayWantsRemaining, -500);
  assert.equal(overTodayPlan.isOverToday, true);
  // wantsLeftThisWeek reduced by exact overspend relative to underLimitPlan (1500 - 350 = 1150)
  assert.equal(overTodayPlan.weekSafeBudget, 5806.45);
  assert.equal(overTodayPlan.wantsLeftThisWeek, 5806.45 - 1500);
  assert.equal(overTodayPlan.isOverThisWeek, false);
  // wantsPerDayAfterToday lowered: (30000 - 1500) / 29 = 28500 / 29 < 29650 / 29
  assertNear(overTodayPlan.wantsPerDayAfterToday, 28500 / 29);
  assert.ok(overTodayPlan.wantsPerDayAfterToday < underLimitPlan.wantsPerDayAfterToday);

  // 3. Overspending entire week (spend 7000 this week against 5806.45 weekSafeBudget)
  const overWeekPlan = computeBudgetPlan({
    year: 2026,
    month: 12,
    monthExpenses: [
      { id: 'e-wk1', wallet_id: 'w1', amount: 4000, description: 'Shoes', expense_date: '2026-12-01', categories: { name: 'Shopping' } },
      { id: 'e-wk2', wallet_id: 'w1', amount: 3000, description: 'Dinner', expense_date: '2026-12-02', categories: { name: 'Dining' } },
    ],
    monthIncome: income35k,
    budgetSettings: baseSettings,
    todayYmd: '2026-12-02',
  });
  assert.equal(overWeekPlan.wantsSpentThisWeek, 7000);
  assert.equal(overWeekPlan.weekSafeBudget, 5806.45);
  assert.equal(overWeekPlan.wantsLeftThisWeek, -1193.55);
  assert.equal(overWeekPlan.isOverThisWeek, true);
  assert.equal(overWeekPlan.isOverToday, true);

  // 4. Mon-Sun week clamping at month end (Dec 31, 2026 -> Thursday, Mon Dec 28..Thu Dec 31)
  const monthEndPlan = computeBudgetPlan({
    year: 2026,
    month: 12,
    monthExpenses: [],
    monthIncome: income35k,
    budgetSettings: baseSettings,
    todayYmd: '2026-12-31',
  });
  assert.equal(monthEndPlan.isCurrentMonth, true);
  assert.equal(monthEndPlan.weekStartYmd, '2026-12-28');
  assert.equal(monthEndPlan.weekEndYmd, '2026-12-31');
  assert.equal(monthEndPlan.weekDaysInMonth, 4);
  assert.equal(monthEndPlan.remainingDaysAfterToday, 0);
  assert.equal(monthEndPlan.wantsPerDayAfterToday, 0);

  // 5. Non-Wants expenses logged today (Grocery, Essential Recurring, Emergency Fund) do NOT count toward wantsSpentToday
  const nonWantsTodayPlan = computeBudgetPlan({
    year: 2026,
    month: 12,
    monthExpenses: [
      { id: 'e-groc', wallet_id: 'w1', amount: 1200, description: 'Supermarket', expense_date: '2026-12-02', categories: { name: 'Grocery' } },
      { id: 'e-rent', wallet_id: 'w1', amount: 8000, description: 'Rent', expense_date: '2026-12-02', recurring_id: 'r-rent', expense_class: 'essential', categories: { name: 'Rent' } },
      { id: 'e-ef', wallet_id: 'w1', amount: 2500, description: 'ER Visit', expense_date: '2026-12-02', use_emergency_fund: true, categories: { name: 'Healthcare' } },
      { id: 'e-want', wallet_id: 'w1', amount: 200, description: 'Matcha', expense_date: '2026-12-02', categories: { name: 'Cafe' } },
    ],
    monthIncome: income35k,
    recurring: [
      { id: 'r-rent', type: 'expense', amount: 8000, description: 'Rent', wallet_id: 'w1', frequency_type: 'monthly', day_of_month: 2, expense_class: 'essential', is_active: true },
    ],
    budgetSettings: baseSettings,
    todayYmd: '2026-12-02',
  });
  assert.equal(nonWantsTodayPlan.wantsSpentToday, 200);
  assert.equal(nonWantsTodayPlan.wantsSpentThisWeek, 200);
  assert.deepEqual(nonWantsTodayPlan.wantsTodayItems, [
    { label: 'Matcha', amount: 200, categoryName: 'Cafe', date: '2026-12-02' },
  ]);

  // 6. Non-current month fallback (viewing Jan 2027 while today is Dec 2, 2026)
  const nonCurrentMonthPlan = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses: [
      { id: 'e-jan', wallet_id: 'w1', amount: 500, description: 'New Year', expense_date: '2027-01-01', categories: { name: 'Dining' } },
    ],
    monthIncome: [
      { id: 'i-jan', wallet_id: 'w1', amount: 36000, income_date: '2027-01-01', budget_allocation: 'budget' },
    ],
    budgetSettings: baseSettings,
    todayYmd: '2026-12-02',
  });
  assert.equal(nonCurrentMonthPlan.isCurrentMonth, false);
  assert.equal(nonCurrentMonthPlan.wantsSpentToday, 0);
  assert.deepEqual(nonCurrentMonthPlan.wantsTodayItems, []);
  assert.equal(nonCurrentMonthPlan.isOverToday, false);
  assert.equal(nonCurrentMonthPlan.wantsSpentThisWeek, 0);
  assert.equal(nonCurrentMonthPlan.isOverThisWeek, false);
  assert.equal(nonCurrentMonthPlan.weekStartYmd, '');
  assert.equal(nonCurrentMonthPlan.weekEndYmd, '');
  assert.equal(nonCurrentMonthPlan.weekDaysInMonth, 0);
  assert.equal(nonCurrentMonthPlan.remainingDaysAfterToday, 0);
  assert.equal(nonCurrentMonthPlan.wantsPerDayAfterToday, 0);
  // wantsLeftMonth = 36000 - 5000 - 500 = 30500, remainingDaysInMonth = 31
  assert.equal(nonCurrentMonthPlan.todaySafeBudget, Math.round(3050000 / 31) / 100);
  assert.equal(nonCurrentMonthPlan.todayWantsRemaining, nonCurrentMonthPlan.todaySafeBudget);
  assert.equal(nonCurrentMonthPlan.weekSafeBudget, Math.round(3050000 / (31 / 7)) / 100);
  assert.equal(
    nonCurrentMonthPlan.wantsLeftThisWeek,
    Math.min(nonCurrentMonthPlan.weekSafeBudget, nonCurrentMonthPlan.wantsLeftMonth),
  );

  // 7. Invariant: wantsLeftThisWeek <= wantsLeftMonth even when wantsLeftMonth is negative
  const negativeWantsPlan = computeBudgetPlan({
    year: 2026,
    month: 12,
    monthExpenses: [
      { id: 'e-huge-earlier', wallet_id: 'w1', amount: 33000, description: 'Prior Month Week Overspend', expense_date: '2026-12-01', categories: { name: 'Travel' } },
    ],
    monthIncome: income35k,
    budgetSettings: baseSettings,
    todayYmd: '2026-12-15', // Week is Dec 14..20 (0 spent this week, weekSafeBudget would be 0, wantsLeftMonth = -3000)
  });
  assert.equal(negativeWantsPlan.wantsLeftMonth, -3000);
  assert.equal(negativeWantsPlan.weekSafeBudget, 0);
  assert.equal(negativeWantsPlan.wantsLeftThisWeek, -3000);
  assert.ok(negativeWantsPlan.wantsLeftThisWeek <= negativeWantsPlan.wantsLeftMonth);
  assert.equal(negativeWantsPlan.isOverThisWeek, true);

  // Also verify invariant in non-current month when wantsLeftMonth < 0
  const negativeNonCurrentPlan = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses: [
      { id: 'e-neg-jan', wallet_id: 'w1', amount: 35000, description: 'Overspend', expense_date: '2027-01-05', categories: { name: 'Travel' } },
    ],
    monthIncome: [
      { id: 'i-neg-jan', wallet_id: 'w1', amount: 36000, income_date: '2027-01-01', budget_allocation: 'budget' },
    ],
    budgetSettings: baseSettings,
    todayYmd: '2026-12-02',
  });
  assert.equal(negativeNonCurrentPlan.wantsLeftMonth, -4000);
  assert.equal(negativeNonCurrentPlan.wantsLeftThisWeek, -4000);
  assert.ok(negativeNonCurrentPlan.wantsLeftThisWeek <= negativeNonCurrentPlan.wantsLeftMonth);
});

test('v2.4 EF Option 1B: settled vs projected balance and locking monthly_ef_plan -> emergency without double-counting', () => {
  const baseInput = {
    year: 2026,
    month: 12,
    monthExpenses: [
      { id: 'e-ef', wallet_id: 'w1', amount: 500, expense_date: '2026-12-04', use_emergency_fund: true, categories: { name: 'Healthcare' } },
    ],
    allExpenses: [
      { id: 'e-ef', wallet_id: 'w1', amount: 500, expense_date: '2026-12-04', use_emergency_fund: true, categories: { name: 'Healthcare' } },
    ],
    monthIncome: [
      { id: 'i-sal', wallet_id: 'w1', amount: 50000, description: 'Salary', income_date: '2026-12-01', budget_allocation: 'budget' },
      { id: 'i-ef', wallet_id: 'w1', amount: 1000, description: 'Direct EF', income_date: '2026-12-02', budget_allocation: 'emergency' },
    ],
    allIncome: [
      { id: 'i-sal', wallet_id: 'w1', amount: 50000, description: 'Salary', income_date: '2026-12-01', budget_allocation: 'budget' },
      { id: 'i-ef', wallet_id: 'w1', amount: 1000, description: 'Direct EF', income_date: '2026-12-02', budget_allocation: 'emergency' },
    ],
    budgetSettings: {
      emergency_mode: 'percent',
      emergency_value: 20,
      emergency_current_balance: 40000,
      grocery_budget: 10000,
      utilities_budget: 0,
    },
    todayYmd: '2026-12-10',
  };

  // moneyLeftToAllocate = 50,000 - 10,000 = 40,000; emergencyAllocation = 20% = 8,000
  // Before locking: settled = 40,000 + 1,000 - 500 = 40,500; remaining plan = 8,000; projected = 48,500
  const unlocked = computeBudgetPlan({ ...baseInput, bucketTransfers: [] });
  assert.equal(unlocked.emergencyAllocation, 8000);
  assert.equal(unlocked.settledEmergencyBalance, 40500);
  assert.equal(unlocked.effectiveEmergencyBalance, 40500);
  assert.equal(unlocked.monthEfLockedFromPlan, 0);
  assert.equal(unlocked.monthEmergencyPlanRemaining, 8000);
  assert.equal(unlocked.projectedEmergencyBalance, 48500);
  assert.equal(unlocked.allTimeEfNetTransfer, 0);

  // Partial lock: transfer ₱3,000 from monthly_ef_plan -> emergency
  // settled rises +3,000 -> 43,500; planRemaining drops -3,000 -> 5,000; projected stays 48,500 (zero double-counting!)
  const partialLock = computeBudgetPlan({
    ...baseInput,
    bucketTransfers: [
      {
        id: 't-lock-1',
        transfer_date: '2026-12-08',
        from_bucket: 'monthly_ef_plan',
        to_bucket: 'emergency',
        amount: 3000,
        note: 'Lock partial EF',
        created_at: '2026-12-08T10:00:00Z',
      },
    ],
  });
  assert.equal(partialLock.settledEmergencyBalance, 43500);
  assert.equal(partialLock.effectiveEmergencyBalance, 43500);
  assert.equal(partialLock.allTimeEfNetTransfer, 3000);
  assert.equal(partialLock.monthEfLockedFromPlan, 3000);
  assert.equal(partialLock.monthEmergencyPlanRemaining, 5000);
  assert.equal(partialLock.projectedEmergencyBalance, 48500);
  assert.equal(partialLock.monthEfTransferItems.length, 1);

  // Full + over-lock: lock ₱8,500 (> ₱8,000 plan) -> planRemaining clamps to 0; settled = 49,000; projected = 49,000
  const overLock = computeBudgetPlan({
    ...baseInput,
    bucketTransfers: [
      {
        id: 't-lock-1',
        transfer_date: '2026-12-08',
        from_bucket: 'monthly_ef_plan',
        to_bucket: 'emergency',
        amount: 3000,
        created_at: '2026-12-08T10:00:00Z',
      },
      {
        id: 't-lock-2',
        transfer_date: '2026-12-10',
        from_bucket: 'monthly_ef_plan',
        to_bucket: 'emergency',
        amount: 5500,
        created_at: '2026-12-10T10:00:00Z',
      },
    ],
  });
  assert.equal(overLock.settledEmergencyBalance, 49000);
  assert.equal(overLock.monthEfLockedFromPlan, 8500);
  assert.equal(overLock.monthEmergencyPlanRemaining, 0);
  assert.equal(overLock.projectedEmergencyBalance, 49000);
  assert.deepEqual(
    overLock.monthEfTransferItems.map((t) => t.id),
    ['t-lock-2', 't-lock-1'],
  );
});

test('v2.4 bucket transfers: cumulative EF/sinking vs monthly grocery/utilities/wants, ledger-start guard, wallet independence, and prior-month auto-sweep', () => {
  assert.equal(isOnOrAfterLedgerStart('2026-11-30'), false);
  assert.equal(isOnOrAfterLedgerStart('2026-12-01'), true);
  assert.equal(isOnOrAfterLedgerStart('2027-01-15'), true);
  assert.equal(isOnOrAfterLedgerStart(null), false);

  const sinkingFunds = [
    {
      id: 'sf-travel',
      name: 'Travel',
      target_amount: 20000,
      saved_amount: 5000,
      target_date: '2027-05-01', // Jan..May = 5 months
      monthly_override: 2000,
      is_active: true,
    },
  ];

  const bucketTransfers = [
    // Pre-ledger transfer -> MUST be ignored everywhere
    {
      id: 't-pre',
      transfer_date: '2026-11-25',
      from_bucket: 'wants',
      to_bucket: 'emergency',
      amount: 9999,
      created_at: '2026-11-25T09:00:00Z',
    },
    // Prior month (Dec 2026) transfers:
    // - Wants -> EF (1000): cumulative -> still in Jan settledEmergencyBalance! Does NOT affect Jan monthWantsTransferNet!
    {
      id: 't-dec-ef',
      transfer_date: '2026-12-15',
      from_bucket: 'wants',
      to_bucket: 'emergency',
      amount: 1000,
      created_at: '2026-12-15T12:00:00Z',
    },
    // - EF -> Sinking (1500): cumulative -> EF -1500, Sinking +1500
    {
      id: 't-dec-sf',
      transfer_date: '2026-12-18',
      from_bucket: 'emergency',
      to_bucket: 'sinking',
      to_sinking_fund_id: 'sf-travel',
      amount: 1500,
      created_at: '2026-12-18T12:00:00Z',
    },
    // - Wants -> Grocery (1200) in Dec: raises Dec effective grocery cap from 8000 -> 9200 for Jan auto-sweep!
    {
      id: 't-dec-groc',
      transfer_date: '2026-12-20',
      from_bucket: 'wants',
      to_bucket: 'grocery',
      amount: 1200,
      created_at: '2026-12-20T12:00:00Z',
    },
    // - Utilities -> Wants (500) in Dec: lowers Dec effective utilities cap from 4000 -> 3500 for Jan auto-sweep!
    {
      id: 't-dec-util',
      transfer_date: '2026-12-22',
      from_bucket: 'utilities',
      to_bucket: 'wants',
      amount: 500,
      created_at: '2026-12-22T12:00:00Z',
    },
    // Viewed month (Jan 2027) transfers:
    // - Wants -> Grocery (800)
    {
      id: 't-jan-groc',
      transfer_date: '2027-01-05',
      from_bucket: 'wants',
      to_bucket: 'grocery',
      amount: 800,
      created_at: '2027-01-05T08:00:00Z',
    },
    // - Sinking -> Utilities (600)
    {
      id: 't-jan-util',
      transfer_date: '2027-01-10',
      from_bucket: 'sinking',
      from_sinking_fund_id: 'sf-travel',
      to_bucket: 'utilities',
      amount: 600,
      created_at: '2027-01-10T09:00:00Z',
    },
    // - Emergency -> Wants (2000)
    {
      id: 't-jan-ef-out',
      transfer_date: '2027-01-10',
      from_bucket: 'emergency',
      to_bucket: 'wants',
      amount: 2000,
      created_at: '2027-01-10T15:00:00Z',
    },
  ];

  // Dec expenses: Grocery 7000 (vs 8000+1200 = 9200 -> 2200 leftover), Bills 2500 (vs 4000-500 = 3500 -> 1000 leftover)
  const allExpenses = [
    { id: 'e-dec-g', wallet_id: 'w1', amount: 7000, expense_date: '2026-12-12', categories: { name: 'Grocery' } },
    { id: 'e-dec-u', wallet_id: 'w1', amount: 2500, expense_date: '2026-12-19', categories: { name: 'Bills' } },
  ];
  const janIncome = [
    { id: 'i-jan', wallet_id: 'w1', amount: 50000, income_date: '2027-01-01', budget_allocation: 'budget' },
  ];

  const janPlan = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses: [],
    allExpenses,
    monthIncome: janIncome,
    allIncome: janIncome,
    sinkingFunds,
    bucketTransfers,
    budgetSettings: {
      emergency_mode: 'percent',
      emergency_value: 20,
      emergency_current_balance: 30000,
      default_spillover_wants_pct: 50,
      grocery_budget: 8000,
      utilities_budget: 4000,
    },
    todayYmd: '2027-01-12',
    visibleWalletIds: ['w1'], // transfers still apply (user-scoped)!
  });

  // Cumulative EF net = +1000 (dec) - 1500 (dec) - 2000 (jan) = -2500 -> settled = 30000 - 2500 = 27500
  assert.equal(janPlan.allTimeEfNetTransfer, -2500);
  assert.equal(janPlan.settledEmergencyBalance, 27500);
  assert.equal(janPlan.effectiveEmergencyBalance, 27500);

  // Cumulative Sinking net = +1500 (dec) - 600 (jan) = +900 -> effectiveSaved = 5000 + 900 = 5900
  assert.equal(janPlan.sinkingFundContributions[0].effectiveSaved, 5900);

  // Monthly transfer nets for Jan only:
  // Grocery: +800 -> effectiveGroceryBudget = 8000 + 800 = 8800
  // Utilities: +600 -> effectiveUtilitiesBudget = 4000 + 600 = 4600
  // Wants: -800 + 2000 = +1200
  assert.equal(janPlan.monthGroceryTransferNet, 800);
  assert.equal(janPlan.effectiveGroceryBudget, 8800);
  assert.equal(janPlan.monthUtilitiesTransferNet, 600);
  assert.equal(janPlan.effectiveUtilitiesBudget, 4600);
  assert.equal(janPlan.monthWantsTransferNet, 1200);
  assert.ok(
    janPlan.wantsAllowanceBreakdown.some(
      (b) => b.kind === 'transfer' && b.label === 'Bucket Transfers In' && b.amount === 1200,
    ),
  );

  // Desc sort check on monthBucketTransfers & monthEfTransferItems
  assert.deepEqual(
    janPlan.monthBucketTransfers.map((t) => t.id),
    ['t-jan-ef-out', 't-jan-util', 't-jan-groc'],
  );
  assert.deepEqual(
    janPlan.monthEfTransferItems.map((t) => t.id),
    ['t-jan-ef-out'],
  );

  // Prior-month auto-sweep accuracy:
  // Dec Grocery leftover = (8000 + 1200) - 7000 = 2200 -> 1100 Wants / 1100 EF
  // Dec Utilities leftover = (4000 - 500) - 2500 = 1000 -> 500 Wants / 500 EF
  assert.equal(janPlan.priorMonthAutoSweep.groceryLeftover, 2200);
  assert.equal(janPlan.priorMonthAutoSweep.utilitiesLeftover, 1000);
  assert.equal(janPlan.priorMonthAutoSweep.total, 3200);
  assert.equal(janPlan.priorMonthAutoSweep.toWants, 1600);
  assert.equal(janPlan.priorMonthAutoSweep.toEmergency, 1600);
  assert.ok(janPlan.priorMonthAutoSweep.items.some((i) => i.kind === 'utilities' && i.leftover === 1000));

  // Waterfall exact centavo check:
  // moneyLeftToAllocate = 50000 - 2000 (sinking) - 8000 (grocery) - 4000 (utilities) = 36000
  // baseEF = 20% of 36000 = 7200; total EF alloc = 7200 + 1600 (sweep) = 8800
  // baseWants = 28800; wantsAllowance = 28800 + 1600 (sweep) + 1200 (transfer net) = 31600
  assert.equal(janPlan.moneyLeftToAllocate, 36000);
  assert.equal(janPlan.baseEmergencyAllocation, 7200);
  assert.equal(janPlan.emergencyAllocation, 8800);
  assert.equal(janPlan.wantsAllowance, 31600);
  assert.equal(janPlan.projectedEmergencyBalance, 27500 + 8800);
});

test('v2.4 Utilities Budget (Option 4A): active vs inactive fallback, variable bill precedence, overage trimming Wants, and utilities income allocation/split', () => {
  assert.equal(DEFAULT_BUDGET_SETTINGS.utilities_budget, 0);
  assert.equal(isUtilitiesCategory('Bills'), true);
  assert.equal(isUtilitiesCategory('  utility '), true);
  assert.equal(isUtilitiesCategory('Utilities'), true);
  assert.equal(isUtilitiesCategory('bill'), true);
  assert.equal(isUtilitiesCategory('Grocery'), false);

  assert.equal(
    isUtilitiesBudgetExpense({ categories: { name: 'Bills' } }),
    true,
  );
  assert.equal(
    isUtilitiesBudgetExpense({ use_emergency_fund: true, categories: { name: 'Bills' } }),
    false,
  );
  assert.equal(
    isUtilitiesBudgetExpense({ recurring_id: 'r1', categories: { name: 'Bills' } }),
    false,
  );

  // Strict normalizeAllocationSplits order: wants -> grocery -> utilities -> emergency -> sinking -> next_month
  const splitOrder = normalizeAllocationSplits(
    { wants: 200, grocery: 300, utilities: 400, emergency: 300 },
    100000, // ₱1,000 cap
  );
  assert.equal(splitOrder.wantsCents, 20000);
  assert.equal(splitOrder.groceryCents, 30000);
  assert.equal(splitOrder.utilitiesCents, 40000);
  assert.equal(splitOrder.emergencyCents, 10000); // clamped to remaining ₱100
  assert.equal(splitOrder.utilities, 400);

  const monthIncome = [
    { id: 'i1', wallet_id: 'w1', amount: 40000, income_date: '2027-01-01', budget_allocation: 'budget' },
  ];

  // 1. INACTIVE fallback (utilities_budget = 0, no utilities income/transfer):
  // Unlinked Bills expense stays in Wants!
  const inactivePlan = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses: [
      { id: 'e-meralco', wallet_id: 'w1', amount: 3200, description: 'Meralco', expense_date: '2027-01-10', categories: { name: 'Bills' } },
    ],
    monthIncome,
    budgetSettings: { emergency_mode: 'percent', emergency_value: 20, grocery_budget: 0, utilities_budget: 0 },
    todayYmd: '2027-01-15',
  });
  assert.equal(inactivePlan.utilitiesBudgetActive, false);
  assert.equal(inactivePlan.effectiveUtilitiesBudget, 0);
  assert.equal(inactivePlan.utilitiesSpent, 0);
  assert.equal(inactivePlan.utilitiesRemaining, 0);
  assert.equal(inactivePlan.utilitiesOverage, 0);
  assert.deepEqual(inactivePlan.utilitiesSpentItems, []);
  assert.equal(inactivePlan.postedNonEssentialExpenses, 3200);
  assert.equal(inactivePlan.moneyLeftToAllocate, 40000);

  // 2. ACTIVE (utilities_budget = 6000) + Variable Bill precedence (NO double-counting!):
  // Meralco & Water are unlinked Bills -> Utilities Spent (3200 + 800 = 4000)
  // Internet is a variable bill in category Bills with explicit variable_bill_id -> Essential Variable Bill (2000), NOT Utilities!
  const internetVarRule = {
    id: 'r-net',
    type: 'expense',
    amount: 2000,
    description: 'PLDT Fiber',
    wallet_id: 'w1',
    category_id: 'cat-bills',
    categories: { name: 'Bills' },
    frequency_type: 'monthly',
    day_of_month: 15,
    expense_class: 'essential',
    is_variable_bill: true,
    is_active: true,
  };
  const activePlan = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses: [
      { id: 'e-meralco', wallet_id: 'w1', amount: 3200, description: 'Meralco', expense_date: '2027-01-10', categories: { name: 'Bills' } },
      { id: 'e-water', wallet_id: 'w1', amount: 800, description: 'Maynilad', expense_date: '2027-01-12', categories: { name: 'Utilities' } },
      { id: 'e-net', wallet_id: 'w1', amount: 2000, description: 'PLDT Fiber', expense_date: '2027-01-15', category_id: 'cat-bills', variable_bill_id: 'r-net', categories: { name: 'Bills' } },
    ],
    monthIncome,
    recurring: [internetVarRule],
    budgetSettings: { emergency_mode: 'percent', emergency_value: 20, grocery_budget: 0, utilities_budget: 6000 },
    todayYmd: '2027-01-20',
  });
  assert.equal(activePlan.utilitiesBudgetActive, true);
  assert.equal(activePlan.utilitiesBudget, 6000);
  assert.equal(activePlan.effectiveUtilitiesBudget, 6000);
  assert.equal(activePlan.utilitiesSpent, 4000);
  assert.equal(activePlan.utilitiesRemaining, 2000);
  assert.equal(activePlan.utilitiesOverage, 0);
  assert.equal(activePlan.utilitiesSpentItems.length, 2);
  assert.equal(activePlan.committedEssentials, 2000);
  assert.equal(activePlan.postedNonEssentialExpenses, 0);
  // moneyLeftToAllocate = 40000 - 2000 (PLDT) - 6000 (Utilities) = 32000; EF = 6400; Wants = 25600
  assert.equal(activePlan.moneyLeftToAllocate, 32000);
  assert.equal(activePlan.baseEmergencyAllocation, 6400);
  assert.equal(activePlan.wantsAllowance, 25600);
  // Verify emergencySourceBreakdown includes utilitiesBudget in fixedDeductions (zero centavo drift!)
  const sumSourceEf = activePlan.emergencySourceBreakdown.reduce((s, r) => s + toCents(r.efAmount), 0);
  assert.equal(sumSourceEf, toCents(activePlan.baseEmergencyAllocation));

  // 3. Overage trimming Wants + 'utilities' income allocation/split activating Utilities even when base cap is 0:
  const overAndDirectPlan = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses: [
      { id: 'e-u1', wallet_id: 'w1', amount: 4500, description: 'Meralco Surge', expense_date: '2027-01-18', categories: { name: 'Bills' } },
    ],
    monthIncome: [
      ...monthIncome,
      { id: 'i-u-direct', wallet_id: 'w1', amount: 2000, description: 'Roommate Electric Share', income_date: '2027-01-05', budget_allocation: 'utilities' },
      {
        id: 'i-u-split',
        wallet_id: 'w1',
        amount: 3000,
        description: 'Side Split',
        income_date: '2027-01-08',
        budget_allocation: 'split',
        allocation_splits: { wants: 1500, utilities: 1500 },
      },
    ],
    budgetSettings: { emergency_mode: 'percent', emergency_value: 20, grocery_budget: 0, utilities_budget: 0 },
    todayYmd: '2027-01-20',
  });
  // utilities_budget = 0, extraUtilitiesIncome = 2000 + 1500 = 3500 -> utilitiesBudgetActive = true!
  // spent = 4500 -> utilitiesRemaining = 0, utilitiesOverage = 1000 (cuts Wants!)
  assert.equal(overAndDirectPlan.utilitiesBudgetActive, true);
  assert.equal(overAndDirectPlan.extraUtilitiesIncome, 3500);
  assert.equal(overAndDirectPlan.directUtilitiesItems.length, 2);
  assert.equal(overAndDirectPlan.extraAllocationsTotal, 5000); // 2000 + 1500 + 1500
  assert.equal(overAndDirectPlan.effectiveUtilitiesBudget, 3500);
  assert.equal(overAndDirectPlan.utilitiesSpent, 4500);
  assert.equal(overAndDirectPlan.utilitiesRemaining, 0);
  assert.equal(overAndDirectPlan.utilitiesOverage, 1000);
  // Base waterfall untouched: moneyLeft = 40000, EF = 8000, baseWants = 32000;
  // wantsAllowance = 32000 + 1500 (split wants) - 1000 (utilities overage) = 32500
  assert.equal(overAndDirectPlan.moneyLeftToAllocate, 40000);
  assert.equal(overAndDirectPlan.emergencyAllocation, 8000);
  assert.equal(overAndDirectPlan.wantsAllowance, 32500);
  assert.ok(
    overAndDirectPlan.wantsAllowanceBreakdown.some(
      (b) => b.label === 'Utilities Overage' && b.amount === -1000,
    ),
  );
});

test('v2.5 golden: RCBC 2026-09..2027-01 statements, overdue status, and listCreditCardStatements', () => {
  assert.ok(V2_5_MIGRATION_REQUIRED_ERROR.includes('20261206_v2_5_billing_installments_safety.sql'));

  const { card, expenses, todayYmd, cases } = GOLDEN.rcbcStatements;
  for (const c of cases) {
    const stmt = computeCreditCardStatement({
      card,
      statementYear: c.statementYear,
      statementMonth: c.statementMonth,
      expenses,
      todayYmd,
    });
    assert.equal(stmt.hasBillingCycle, true);
    assert.equal(stmt.statementKey, c.expected.statementKey);
    assert.equal(stmt.coverageStartYmd, c.expected.coverageStartYmd);
    assert.equal(stmt.cutoffYmd, c.expected.cutoffYmd);
    assert.equal(stmt.dueDateYmd, c.expected.dueDateYmd);
    assert.equal(stmt.isDueEstimated, c.expected.isDueEstimated);
    assert.equal(stmt.isPaid, c.expected.isPaid);
    assert.equal(stmt.status, c.expected.status);
    assertNear(stmt.totalAmount, c.expected.totalAmount, `totalAmount ${c.expected.statementKey}`);
    assert.equal(stmt.transactionCount, c.expected.transactionCount);
  }

  // Overdue check when todayYmd > dueDateYmd and unpaid
  const overdueStmt = computeCreditCardStatement({
    card,
    statementYear: 2026,
    statementMonth: 12,
    expenses,
    todayYmd: '2027-01-05',
  });
  assert.equal(overdueStmt.status, 'overdue');

  // Unconfigured card returns graceful unconfigured state
  const unconfigured = computeCreditCardStatement({
    card: { id: 'pm-cash', label: 'Cash', type: 'cash' },
    statementYear: 2026,
    statementMonth: 12,
    expenses,
    todayYmd,
  });
  assert.equal(unconfigured.hasBillingCycle, false);
  assert.equal(unconfigured.status, 'unconfigured');

  // listCreditCardStatements anchor 2026-12 with monthsBack=2, monthsForward=1 -> Oct, Nov, Dec, Jan
  const listed = listCreditCardStatements({
    card,
    anchorYear: 2026,
    anchorMonth: 12,
    expenses,
    todayYmd,
    monthsBack: 2,
    monthsForward: 1,
  });
  assert.deepEqual(
    listed.map((s) => s.statementKey),
    ['2026-10', '2026-11', '2026-12', '2027-01'],
  );
});

test('v2.5 golden: short-month cut-off clamping (Jan/Feb/Mar, leap & non-leap) and weekend Monday roll-forward', () => {
  for (const c of GOLDEN.shortMonthCutoffClamping) {
    const stmt = computeCreditCardStatement({
      card: { id: 'pm-clamp', type: 'credit', label: c.label, statement_cutoff_day: c.cutoffDay },
      statementYear: c.statementYear,
      statementMonth: c.statementMonth,
      expenses: [],
      todayYmd: '2027-01-15',
    });
    assert.equal(stmt.coverageStartYmd, c.expectedCoverageStartYmd, c.label);
    assert.equal(stmt.cutoffYmd, c.expectedCutoffYmd, c.label);
  }

  for (const c of GOLDEN.weekendDueDateRollForward) {
    const stmt = computeCreditCardStatement({
      card: c.card,
      statementYear: c.statementYear,
      statementMonth: c.statementMonth,
      expenses: [],
      todayYmd: c.todayYmd,
    });
    assert.equal(stmt.dueDateYmd, c.expectedDueDateYmd, c.label);
    assert.equal(stmt.isDueEstimated, c.expectedIsDueEstimated, c.label);
  }
});

test('v2.5 golden: computeInstallmentPlans (explicit group, legacy fallback, completed, decoy rejection)', () => {
  const { expenses, todayYmd, expected } = GOLDEN.installmentPlans;
  const result = computeInstallmentPlans(expenses, todayYmd);

  assert.equal(result.plans.length, expected.totalPlans);
  assert.equal(result.activeCount, expected.activeCount);
  assert.equal(result.activePlans.length, expected.activeCount);
  assert.equal(result.completedPlans.length, expected.completedCount);
  assertNear(result.totalMonthlyCommitment, expected.totalMonthlyCommitment);
  assertNear(result.totalRemainingBalance, expected.totalRemainingBalance);

  const macbook = result.plans.find((p) => p.groupId === 'grp-macbook');
  assert.ok(macbook);
  assert.equal(macbook.title, expected.macbook.title);
  assert.equal(macbook.totalMonths, expected.macbook.totalMonths);
  assert.equal(macbook.paidCount, expected.macbook.paidCount);
  assert.equal(macbook.remainingCount, expected.macbook.remainingCount);
  assertNear(macbook.monthlyAmount, expected.macbook.monthlyAmount);
  assertNear(macbook.totalAmount, expected.macbook.totalAmount);
  assertNear(macbook.remainingBalance, expected.macbook.remainingBalance);
  assert.equal(macbook.nextDueDate, expected.macbook.nextDueDate);
  assert.equal(macbook.endDate, expected.macbook.endDate);
  assert.equal(macbook.isCompleted, expected.macbook.isCompleted);
  assert.equal(macbook.isLegacyGroup, expected.macbook.isLegacyGroup);
  assert.equal(macbook.items.length, 6);

  const desk = result.plans.find((p) => p.title === 'Standing Desk');
  assert.ok(desk);
  assert.equal(desk.totalMonths, expected.standingDesk.totalMonths);
  assert.equal(desk.paidCount, expected.standingDesk.paidCount);
  assert.equal(desk.remainingCount, expected.standingDesk.remainingCount);
  assertNear(desk.monthlyAmount, expected.standingDesk.monthlyAmount);
  assertNear(desk.totalAmount, expected.standingDesk.totalAmount);
  assertNear(desk.remainingBalance, expected.standingDesk.remainingBalance);
  assert.equal(desk.nextDueDate, expected.standingDesk.nextDueDate);
  assert.equal(desk.endDate, expected.standingDesk.endDate);
  assert.equal(desk.isCompleted, expected.standingDesk.isCompleted);
  assert.equal(desk.isLegacyGroup, expected.standingDesk.isLegacyGroup);

  const airpods = result.plans.find((p) => p.groupId === 'grp-airpods');
  assert.ok(airpods);
  assert.equal(airpods.paidCount, expected.airpods.paidCount);
  assert.equal(airpods.remainingCount, expected.airpods.remainingCount);
  assertNear(airpods.remainingBalance, expected.airpods.remainingBalance);
  assert.equal(airpods.nextDueDate, expected.airpods.nextDueDate);
  assert.equal(airpods.endDate, expected.airpods.endDate);
  assert.equal(airpods.isCompleted, expected.airpods.isCompleted);
  assert.equal(airpods.isLegacyGroup, expected.airpods.isLegacyGroup);

  // Decoy with same-month dates must NOT be grouped as a monthly installment plan
  assert.equal(result.plans.some((p) => p.title === 'Not Monthly'), false);
});

test('v2.5 golden: computeMonthCloseoutSummary', () => {
  const { currentInput, prevInput, todayYmd, expected } = GOLDEN.monthCloseout;
  const plan = computeBudgetPlan({ ...currentInput, todayYmd });
  const prevPlan = computeBudgetPlan({ ...prevInput, todayYmd: '2026-12-31' });
  const closeout = computeMonthCloseoutSummary({
    plan,
    prevPlan,
    bucketTransfers: currentInput.bucketTransfers,
    todayYmd,
  });

  assert.equal(closeout.unsettledVariableBillCount, expected.unsettledVariableBillCount);
  assert.equal(closeout.unsettledVariableBills.length, expected.unsettledVariableBillCount);
  assertNear(closeout.projectedEfRemaining, expected.projectedEfRemaining);
  assertNear(closeout.sweepableLeftovers.grocery, expected.sweepableLeftovers.grocery);
  assertNear(closeout.sweepableLeftovers.utilities, expected.sweepableLeftovers.utilities);
  assertNear(closeout.sweepableLeftovers.wants, expected.sweepableLeftovers.wants);
  assertNear(closeout.sweepableLeftovers.total, expected.sweepableLeftovers.total);
  assertNear(closeout.scorecard.income, expected.scorecard.income);
  assertNear(closeout.scorecard.spent, expected.scorecard.spent);
  assertNear(closeout.scorecard.saved, expected.scorecard.saved);
  assertNear(closeout.scorecard.wantsLeft, expected.scorecard.wantsLeft);
  assertNear(closeout.scorecard.prevSpentDelta, expected.scorecard.prevSpentDelta);
  assert.equal(closeout.isReadyToClose, expected.isReadyToClose);
});

test('v2.5 golden: computeUpcomingBillReminders (bills & CC due only, ZERO pacing warnings)', () => {
  const br = GOLDEN.billReminders;
  const reminders = computeUpcomingBillReminders({
    recurring: br.recurring,
    paymentMethods: br.paymentMethods,
    monthExpenses: br.monthExpenses,
    allExpenses: br.allExpenses,
    variableBillMonths: br.variableBillMonths,
    todayYmd: br.todayYmd,
    leadDays: br.leadDays,
  });

  assert.deepEqual(
    reminders.map((r) => r.id),
    br.expectedIds,
  );
  assert.deepEqual(
    reminders.map((r) => r.kind),
    br.expectedKinds,
  );

  // Strictly verify ZERO pacing warnings
  const allowedKinds = new Set([
    'recurring_expense',
    'variable_bill',
    'flexible_expense',
    'credit_card_due',
  ]);
  for (const r of reminders) {
    assert.ok(allowedKinds.has(r.kind), `Unexpected reminder kind: ${r.kind}`);
    assert.equal(String(r.title).toLowerCase().includes('pacing'), false);
  }

  // Flexible monthly appears near end of month or when includeFlexible=true
  const eomReminders = computeUpcomingBillReminders({
    recurring: br.recurring,
    paymentMethods: br.paymentMethods,
    monthExpenses: br.monthExpenses,
    allExpenses: br.allExpenses,
    variableBillMonths: br.variableBillMonths,
    todayYmd: '2027-01-28',
    leadDays: 2,
  });
  assert.ok(eomReminders.some((r) => r.kind === 'flexible_expense' && r.ruleId === 'r-flex'));
});

test('v2.5 golden: core budget waterfall exact reconciliation', () => {
  const { input, expected } = GOLDEN.coreBudgetWaterfall;
  const plan = computeBudgetPlan(input);

  assert.equal(plan.plannedIncome, expected.plannedIncome);
  assert.equal(plan.committedEssentials, expected.committedEssentials);
  assert.equal(plan.sinkingFundMonthly, expected.sinkingFundMonthly);
  assert.equal(plan.groceryBudget, expected.groceryBudget);
  assert.equal(plan.utilitiesBudget, expected.utilitiesBudget);
  assert.equal(plan.moneyLeftToAllocate, expected.moneyLeftToAllocate);
  assert.equal(plan.emergencyAllocation, expected.emergencyAllocation);
  assert.equal(plan.wantsAllowance, expected.wantsAllowance);
  assert.equal(plan.wantsLeftMonth, expected.wantsLeftMonth);
});

test('v2.6: monthly recurring expense & income with future start_date (2027-01-02 viewed in 2026-12 vs 2027-01)', () => {
  const futureExpense = {
    id: 'r-fut-exp',
    type: 'expense',
    amount: 4500,
    description: 'Future Gym',
    wallet_id: 'w1',
    frequency_type: 'monthly',
    day_of_month: 2,
    start_date: '2027-01-02',
    expense_class: 'essential',
    is_active: true,
  };
  const futureIncome = {
    id: 'r-fut-inc',
    type: 'income',
    amount: 25000,
    description: 'Future Retainer',
    wallet_id: 'w1',
    frequency_type: 'monthly',
    day_of_month: 2,
    start_date: '2027-01-02',
    is_active: true,
  };
  const activeNowIncome = {
    id: 'r-now-inc',
    type: 'income',
    amount: 50000,
    description: 'Current Salary',
    wallet_id: 'w1',
    frequency_type: 'monthly',
    day_of_month: 1,
    start_date: null,
    is_active: true,
  };
  const recurring = [futureExpense, futureIncome, activeNowIncome];

  assert.equal(isRecurringStartedForMonth(futureExpense, 2026, 12), false);
  assert.equal(isRecurringStartedForMonth(futureExpense, 2027, 1), true);
  assert.equal(isRecurringStartedForMonth(activeNowIncome, 2026, 12), true);

  assert.deepEqual(getRecurringOccurrencesInMonth(futureExpense, 2026, 12), []);
  assert.deepEqual(getRecurringOccurrencesInMonth(futureExpense, 2027, 1), ['2027-01-02']);
  assert.deepEqual(getRecurringOccurrencesInMonth(futureIncome, 2026, 12), []);
  assert.deepEqual(getRecurringOccurrencesInMonth(futureIncome, 2027, 1), ['2027-01-02']);

  // computeBudgetPlan: Dec 2026 excludes future rules; Jan 2027 includes them
  const decPlan = computeBudgetPlan({
    year: 2026,
    month: 12,
    recurring,
    budgetSettings: { emergency_mode: 'fixed', emergency_value: 0, grocery_budget: 0 },
    todayYmd: '2026-12-20',
  });
  assertNear(decPlan.plannedIncome, 50000);
  assertNear(decPlan.committedEssentials, 0);

  const janPlan = computeBudgetPlan({
    year: 2027,
    month: 1,
    recurring,
    budgetSettings: { emergency_mode: 'fixed', emergency_value: 0, grocery_budget: 0 },
    todayYmd: '2027-01-01',
  });
  assertNear(janPlan.plannedIncome, 75000);
  assertNear(janPlan.committedEssentials, 4500);

  // computeCashOnHand: Dec 2026 excludes future rules; Jan 2027 includes them
  const decCash = computeCashOnHand({
    recurringTransactions: recurring,
    selectedYear: 2026,
    selectedMonth: 12,
    nowYear: 2026,
    nowMonth: 12,
  });
  assertNear(decCash.thisMonth.unpostedRecurringInflow, 50000);
  assertNear(decCash.thisMonth.unpostedRecurringOutflow, 0);
  assertNear(decCash.allTime.unpostedRecurringInflow, 50000);
  assertNear(decCash.allTime.unpostedRecurringOutflow, 0);

  const janCash = computeCashOnHand({
    recurringTransactions: recurring,
    selectedYear: 2027,
    selectedMonth: 1,
    nowYear: 2027,
    nowMonth: 1,
  });
  assertNear(janCash.thisMonth.unpostedRecurringInflow, 75000);
  assertNear(janCash.thisMonth.unpostedRecurringOutflow, 4500);

  // projectRecurringForMonth
  const decProj = projectRecurringForMonth(recurring, 2026, 12);
  assert.equal(decProj.projectedExpenses.length, 0);
  assert.deepEqual(
    decProj.projectedIncome.map((i) => i.recurring_id),
    ['r-now-inc'],
  );

  const janProj = projectRecurringForMonth(recurring, 2027, 1);
  assert.deepEqual(
    janProj.projectedExpenses.map((e) => e.expense_date),
    ['2027-01-02'],
  );
  assert.deepEqual(
    janProj.projectedIncome.map((i) => `${i.recurring_id}:${i.income_date}`),
    ['r-fut-inc:2027-01-02', 'r-now-inc:2027-01-01'],
  );

  // computeNextRecurringDate
  assert.equal(computeNextRecurringDate(futureExpense, '2026-12-20'), '2027-01-02');
  assert.equal(computeNextRecurringDate(futureIncome, '2026-12-31'), '2027-01-02');
  assert.equal(computeNextRecurringDate(futureExpense, '2027-01-02'), '2027-01-02');
  // If start_date is 2027-01-15 but day_of_month is 5, candidate < start_date advances to Feb
  assert.equal(
    computeNextRecurringDate(
      { ...futureExpense, day_of_month: 5, start_date: '2027-01-15' },
      '2026-12-20',
    ),
    '2027-02-05',
  );

  // computeUpcomingBillReminders
  const decReminders = computeUpcomingBillReminders({
    recurring: [futureExpense],
    todayYmd: '2026-12-31',
    leadDays: 2,
  });
  // Window [2026-12-31, 2027-01-02] overlaps Jan 2027 where 2027-01-02 is due, whereas Dec 29 window excludes it
  assert.equal(decReminders.length, 1);
  assert.equal(decReminders[0].dueDateYmd, '2027-01-02');

  const earlierDecReminders = computeUpcomingBillReminders({
    recurring: [futureExpense],
    todayYmd: '2026-12-20',
    leadDays: 5,
  });
  assert.equal(earlierDecReminders.length, 0);
});

test('v2.6: monthly recurring with same-month start_date (2026-12-27) and start_date: null', () => {
  const sameDayRule = {
    id: 'r-dec27',
    type: 'expense',
    amount: 1200,
    description: 'Dec 27 Sub',
    wallet_id: 'w1',
    frequency_type: 'monthly',
    day_of_month: 27,
    start_date: '2026-12-27',
    expense_class: 'essential',
    is_active: true,
  };
  const earlierDomSameMonth = {
    id: 'r-dec15-after-27',
    type: 'expense',
    amount: 800,
    description: 'Starts Dec 27 billed 15th',
    wallet_id: 'w1',
    frequency_type: 'monthly',
    day_of_month: 15,
    start_date: '2026-12-27',
    expense_class: 'essential',
    is_active: true,
  };
  const nullStartRule = {
    id: 'r-null-start',
    type: 'expense',
    amount: 500,
    description: 'Legacy Sub',
    wallet_id: 'w1',
    frequency_type: 'monthly',
    day_of_month: 10,
    start_date: null,
    expense_class: 'essential',
    is_active: true,
  };

  assert.equal(isRecurringStartedForMonth(sameDayRule, 2026, 12), true);
  assert.equal(isRecurringStartedForMonth(nullStartRule, 2026, 12), true);

  assert.deepEqual(getRecurringOccurrencesInMonth(sameDayRule, 2026, 12), ['2026-12-27']);
  assert.deepEqual(getRecurringOccurrencesInMonth(earlierDomSameMonth, 2026, 12), []);
  assert.deepEqual(getRecurringOccurrencesInMonth(earlierDomSameMonth, 2027, 1), ['2027-01-15']);
  assert.deepEqual(getRecurringOccurrencesInMonth(nullStartRule, 2026, 12), ['2026-12-10']);

  assert.equal(computeNextRecurringDate(sameDayRule, '2026-12-20'), '2026-12-27');
  assert.equal(computeNextRecurringDate(earlierDomSameMonth, '2026-12-20'), '2027-01-15');
  assert.equal(computeNextRecurringDate(nullStartRule, '2026-12-20'), '2027-01-10');
});

test('v2.6: monthly & flexible_monthly variable bills + flexible_monthly rules respect future start_date', () => {
  const futureMonthlyVarBill = {
    id: 'vb-monthly-fut',
    type: 'expense',
    amount: 3000,
    description: 'Future Water',
    wallet_id: 'w1',
    frequency_type: 'monthly',
    day_of_month: 15,
    start_date: '2027-01-15',
    is_variable_bill: true,
    expense_class: 'essential',
    is_active: true,
  };
  const futureFlexVarBill = {
    id: 'vb-flex-fut',
    type: 'expense',
    amount: 2000,
    description: 'Future Internet',
    wallet_id: 'w1',
    frequency_type: 'flexible_monthly',
    start_date: '2027-01-01',
    is_variable_bill: true,
    expense_class: 'essential',
    is_active: true,
  };
  const futureFlexIncome = {
    id: 'r-flex-inc-fut',
    type: 'income',
    amount: 10000,
    description: 'Future Flex Stipend',
    wallet_id: 'w1',
    frequency_type: 'flexible_monthly',
    start_date: '2027-01-01',
    is_active: true,
  };
  const futureFlexExpense = {
    id: 'r-flex-exp-fut',
    type: 'expense',
    amount: 1500,
    description: 'Future Flex Allowance',
    wallet_id: 'w1',
    frequency_type: 'flexible_monthly',
    start_date: '2027-01-01',
    expense_class: 'non_essential',
    is_active: true,
  };
  const rules = [
    futureMonthlyVarBill,
    futureFlexVarBill,
    futureFlexIncome,
    futureFlexExpense,
  ];

  // Dec 2026: all future rules inactive for month -> isDue = false
  const decPlan = computeBudgetPlan({
    year: 2026,
    month: 12,
    recurring: rules,
    budgetSettings: { emergency_mode: 'fixed', emergency_value: 0, grocery_budget: 0 },
    todayYmd: '2026-12-28',
  });
  assert.equal(decPlan.variableBills.length, 0);
  assert.equal(decPlan.flexiblePendingItems.length, 0);
  assertNear(decPlan.plannedIncome, 0);
  assertNear(decPlan.committedEssentials, 0);
  assertNear(decPlan.nonEssentialRecurringCommitted, 0);

  const decProj = projectRecurringForMonth(rules, 2026, 12);
  assert.equal(decProj.flexibleItems.length, 0);
  assert.equal(decProj.projectedExpenses.length, 0);

  const decCash = computeCashOnHand({
    recurringTransactions: rules,
    selectedYear: 2026,
    selectedMonth: 12,
    nowYear: 2026,
    nowMonth: 12,
  });
  assertNear(decCash.thisMonth.unpostedRecurringInflow, 0);
  assertNear(decCash.thisMonth.unpostedRecurringOutflow, 0);

  const decReminders = computeUpcomingBillReminders({
    recurring: rules,
    todayYmd: '2026-12-28',
    leadDays: 2,
    includeFlexible: true,
  });
  assert.equal(decReminders.length, 0);

  assert.equal(computeNextRecurringDate(futureFlexVarBill, '2026-12-28'), '2027-01-01');
  assert.equal(computeNextRecurringDate(futureMonthlyVarBill, '2026-12-28'), '2027-01-15');

  // Jan 2027: all future rules started -> isDue = true
  const janPlan = computeBudgetPlan({
    year: 2027,
    month: 1,
    recurring: rules,
    budgetSettings: { emergency_mode: 'fixed', emergency_value: 0, grocery_budget: 0 },
    todayYmd: '2027-01-10',
  });
  assert.deepEqual(
    janPlan.variableBills.map((v) => v.rule.id),
    ['vb-monthly-fut', 'vb-flex-fut'],
  );
  assert.deepEqual(
    janPlan.flexiblePendingItems.map((f) => f.rule.id),
    ['vb-flex-fut', 'r-flex-inc-fut', 'r-flex-exp-fut'],
  );
  assertNear(janPlan.plannedIncome, 10000);
  assertNear(janPlan.committedEssentials, 5000);
  assertNear(janPlan.nonEssentialRecurringCommitted, 1500);

  const janProj = projectRecurringForMonth(rules, 2027, 1);
  assert.equal(janProj.flexibleItems.length, 3);
  assert.equal(janProj.projectedExpenses.length, 1);

  const janCash = computeCashOnHand({
    recurringTransactions: rules,
    selectedYear: 2027,
    selectedMonth: 1,
    nowYear: 2027,
    nowMonth: 1,
  });
  assertNear(janCash.thisMonth.unpostedRecurringInflow, 10000);
  assertNear(janCash.thisMonth.unpostedRecurringOutflow, 6500);

  const janReminders = computeUpcomingBillReminders({
    recurring: rules,
    todayYmd: '2027-01-29',
    leadDays: 2,
    includeFlexible: true,
  });
  assert.deepEqual(
    janReminders.map((r) => r.ruleId),
    ['vb-monthly-fut', 'r-flex-exp-fut', 'vb-flex-fut'],
  );
});

test('v2.6: orphaned sinking-fund bucket_transfers, direct income, and split sinking portion', () => {
  const existingFund = {
    id: 'sf-alive',
    name: 'Alive Fund',
    target_amount: 10000,
    saved_amount: 1000,
    target_date: '2027-03-01',
    monthly_override: 2000,
    is_active: true,
  };

  const bucketTransfers = [
    // Orphaned: to_bucket 'sinking' with deleted fund ID
    {
      id: 'bt-orphan-to-deleted',
      transfer_date: '2026-12-10',
      from_bucket: 'emergency',
      to_bucket: 'sinking',
      to_sinking_fund_id: 'sf-deleted',
      amount: 1500,
    },
    // Orphaned: to_bucket 'sinking' with null fund ID
    {
      id: 'bt-orphan-to-null',
      transfer_date: '2026-12-11',
      from_bucket: 'wants',
      to_bucket: 'sinking',
      to_sinking_fund_id: null,
      amount: 700,
    },
    // Orphaned: from_bucket 'sinking' with deleted fund ID
    {
      id: 'bt-orphan-from-deleted',
      transfer_date: '2026-12-12',
      from_bucket: 'sinking',
      from_sinking_fund_id: 'sf-deleted',
      to_bucket: 'emergency',
      amount: 900,
    },
    // Orphaned: from_bucket 'sinking' with null fund ID
    {
      id: 'bt-orphan-from-null',
      transfer_date: '2026-12-13',
      from_bucket: 'sinking',
      from_sinking_fund_id: null,
      to_bucket: 'grocery',
      amount: 400,
    },
    // Valid transfer to alive fund
    {
      id: 'bt-valid',
      transfer_date: '2026-12-14',
      from_bucket: 'emergency',
      to_bucket: 'sinking',
      to_sinking_fund_id: 'sf-alive',
      amount: 500,
    },
  ];

  const monthIncome = [
    {
      id: 'inc-budget',
      wallet_id: 'w1',
      amount: 30000,
      description: 'Salary',
      income_date: '2026-12-01',
      budget_allocation: 'budget',
    },
    // Orphaned direct sinking (deleted fund)
    {
      id: 'inc-sinking-deleted',
      wallet_id: 'w1',
      amount: 2500,
      description: 'Bonus to Deleted Fund',
      income_date: '2026-12-05',
      budget_allocation: 'sinking',
      sinking_fund_id: 'sf-deleted',
    },
    // Orphaned direct sinking (null fund)
    {
      id: 'inc-sinking-null',
      wallet_id: 'w1',
      amount: 1200,
      description: 'Bonus to Null Fund',
      income_date: '2026-12-06',
      budget_allocation: 'sinking',
      sinking_fund_id: null,
    },
    // Split with orphaned sinking portion (deleted fund) + valid wants portion
    {
      id: 'inc-split-orphan',
      wallet_id: 'w1',
      amount: 4000,
      description: 'Freelance Split',
      income_date: '2026-12-07',
      budget_allocation: 'split',
      allocation_splits: {
        wants: 1000,
        sinking: 3000,
        sinking_fund_id: 'sf-deleted',
      },
    },
    // Valid direct sinking to alive fund
    {
      id: 'inc-sinking-valid',
      wallet_id: 'w1',
      amount: 800,
      description: 'Topup Alive Fund',
      income_date: '2026-12-08',
      budget_allocation: 'sinking',
      sinking_fund_id: 'sf-alive',
    },
  ];

  const plan = computeBudgetPlan({
    year: 2026,
    month: 12,
    monthIncome,
    allIncome: monthIncome,
    sinkingFunds: [existingFund],
    bucketTransfers,
    budgetSettings: {
      emergency_mode: 'fixed',
      emergency_value: 1000,
      emergency_current_balance: 5000,
      grocery_budget: 0,
    },
    todayYmd: '2026-12-15',
  });

  // Orphaned transfers must be completely skipped:
  // - EF transfer net = -500 (from bt-valid only; bt-orphan-to-deleted -1500 & bt-orphan-from-deleted +900 ignored)
  assertNear(plan.allTimeEfNetTransfer, -500);
  assertNear(plan.settledEmergencyBalance, 4500);
  assertNear(plan.monthWantsTransferNet, 0);
  assertNear(plan.monthGroceryTransferNet, 0);
  assert.deepEqual(
    plan.monthBucketTransfers.map((t) => t.id),
    ['bt-valid'],
  );

  // Alive fund gets 500 transfer + 800 direct = 1300 added -> 2300 effectiveSaved
  assertNear(plan.sinkingFundContributions[0].transferNet, 500);
  assertNear(plan.sinkingFundContributions[0].directAdded, 800);
  assertNear(plan.sinkingFundContributions[0].effectiveSaved, 2300);

  // Orphaned direct sinking (2500 + 1200) and orphaned split sinking (3000) -> otherCashTotal = 6700
  assertNear(plan.otherCashTotal, 6700);
  assert.deepEqual(
    plan.otherCashItems.map((i) => `${i.id}:${i.amount}`),
    ['inc-sinking-deleted:2500', 'inc-sinking-null:1200', 'inc-split-orphan:3000'],
  );

  // Only valid direct sinking (800) counts in monthDirectSinkingIncome; split wants (1000) still routes to wants
  assertNear(plan.monthDirectSinkingIncome, 800);
  assertNear(plan.extraWantsIncome, 1000);
  assert.deepEqual(
    plan.extraAllocationItems.map((i) => `${i.id}:${i.target}:${i.amount}`),
    ['inc-split-orphan:wants:1000', 'inc-sinking-valid:sinking:800'],
  );

  // Scorecard saved excludes orphaned sinking amounts:
  // emergencyAllocation (1000) + sinkingFundMonthly (2000) + monthDirectSinkingIncome (800) = 3800
  const closeout = computeMonthCloseoutSummary({
    plan,
    bucketTransfers,
    todayYmd: '2026-12-15',
  });
  assertNear(closeout.scorecard.saved, 3800);
});

test('v2.7: recurring end_date across monthly, interval, annual, flexible, reminders, and computeNextRecurringDate returning null', () => {
  assert.ok(V2_7_MIGRATION_REQUIRED_ERROR.includes('20261207_v2_7'));

  const monthlyLoan = {
    id: 'r-loan-end',
    type: 'expense',
    amount: 15000,
    description: 'Car Loan',
    wallet_id: 'w1',
    frequency_type: 'monthly',
    day_of_month: 17,
    start_date: '2026-01-17',
    end_date: '2027-02-20',
    expense_class: 'essential',
    is_active: true,
  };
  const midMonthEnded = {
    id: 'r-mid-end',
    type: 'expense',
    amount: 1200,
    description: 'Ends Before Day 25',
    wallet_id: 'w1',
    frequency_type: 'monthly',
    day_of_month: 25,
    end_date: '2027-02-15',
    expense_class: 'essential',
    is_active: true,
  };
  const biweeklyRule = {
    id: 'r-biweekly-end',
    type: 'income',
    amount: 10000,
    description: 'Contract Stipend',
    wallet_id: 'w1',
    frequency_type: 'interval',
    start_date: '2027-02-01',
    interval_days: 14,
    end_date: '2027-02-20', // hits 2027-02-01 and 2027-02-15, drops 2027-03-01
    is_active: true,
  };
  const annualRule = {
    id: 'r-annual-end',
    type: 'expense',
    amount: 5000,
    description: 'Annual Sub',
    wallet_id: 'w1',
    frequency_type: 'annual',
    start_date: '2026-03-10',
    end_date: '2027-03-10',
    expense_class: 'non_essential',
    is_active: true,
  };
  const flexRule = {
    id: 'r-flex-end',
    type: 'expense',
    amount: 800,
    description: 'Flex Ending Feb',
    wallet_id: 'w1',
    frequency_type: 'flexible_monthly',
    start_date: '2027-01-01',
    end_date: '2027-02-28',
    expense_class: 'non_essential',
    is_active: true,
  };
  const flexVarBill = {
    id: 'r-flex-vb-end',
    type: 'expense',
    amount: 2500,
    description: 'Temp Internet',
    wallet_id: 'w1',
    frequency_type: 'flexible_monthly',
    is_variable_bill: true,
    start_date: '2027-01-01',
    end_date: '2027-02-28',
    expense_class: 'essential',
    is_active: true,
  };

  // isRecurringEndedForMonth
  assert.equal(isRecurringEndedForMonth({ end_date: null }, 2030, 1), false);
  assert.equal(isRecurringEndedForMonth({ end_date: 'invalid' }, 2030, 1), false);
  assert.equal(isRecurringEndedForMonth(monthlyLoan, 2027, 2), false);
  assert.equal(isRecurringEndedForMonth(monthlyLoan, 2027, 3), true);

  // getRecurringOccurrencesInMonth
  assert.deepEqual(getRecurringOccurrencesInMonth(monthlyLoan, 2027, 2), ['2027-02-17']);
  assert.deepEqual(getRecurringOccurrencesInMonth(monthlyLoan, 2027, 3), []);
  assert.deepEqual(getRecurringOccurrencesInMonth(midMonthEnded, 2027, 2), []); // Feb 25 > Feb 15
  assert.deepEqual(getRecurringOccurrencesInMonth(biweeklyRule, 2027, 2), [
    '2027-02-01',
    '2027-02-15',
  ]);
  assert.deepEqual(getRecurringOccurrencesInMonth(biweeklyRule, 2027, 3), []);
  assert.deepEqual(getRecurringOccurrencesInMonth(annualRule, 2027, 3), ['2027-03-10']);
  assert.deepEqual(getRecurringOccurrencesInMonth(annualRule, 2028, 3), []);

  // computeNextRecurringDate returns null when candidate > end_date
  assert.equal(computeNextRecurringDate(monthlyLoan, '2027-02-10'), '2027-02-17');
  assert.equal(
    computeNextRecurringDate({ ...monthlyLoan, last_posted_date: '2027-02-17' }, '2027-02-17'),
    null,
  );
  assert.equal(computeNextRecurringDate(monthlyLoan, '2027-02-18'), null);
  assert.equal(computeNextRecurringDate(midMonthEnded, '2027-02-01'), null);
  assert.equal(computeNextRecurringDate(biweeklyRule, '2027-02-10'), '2027-02-15');
  assert.equal(computeNextRecurringDate(biweeklyRule, '2027-02-16'), null);
  assert.equal(computeNextRecurringDate(annualRule, '2027-03-10'), '2027-03-10');
  assert.equal(computeNextRecurringDate(annualRule, '2027-03-11'), null);
  assert.equal(computeNextRecurringDate(flexRule, '2027-02-10'), '2027-02-10');
  assert.equal(
    computeNextRecurringDate({ ...flexRule, last_posted_date: '2027-02-05' }, '2027-02-10'),
    null,
  );
  assert.equal(computeNextRecurringDate(flexRule, '2027-03-01'), null);

  // projectRecurringForMonth, computeBudgetPlan, computeCashOnHand, computeUpcomingBillReminders in Mar 2027
  const allRules = [monthlyLoan, biweeklyRule, annualRule, flexRule, flexVarBill];
  const marProj = projectRecurringForMonth(allRules, 2027, 3);
  assert.deepEqual(
    marProj.projectedExpenses.map((e) => e.recurring_id),
    ['r-annual-end'],
  );
  assert.equal(marProj.projectedIncome.length, 0);
  assert.equal(marProj.flexibleItems.length, 0);

  const marPlan = computeBudgetPlan({
    year: 2027,
    month: 3,
    recurring: allRules,
    budgetSettings: { emergency_mode: 'fixed', emergency_value: 0, grocery_budget: 0 },
    todayYmd: '2027-03-05',
  });
  assertNear(marPlan.plannedIncome, 0);
  assertNear(marPlan.committedEssentials, 0);
  assertNear(marPlan.nonEssentialRecurringCommitted, 5000);
  assert.equal(marPlan.variableBills.length, 0);
  assert.equal(marPlan.flexiblePendingItems.length, 0);

  const marCash = computeCashOnHand({
    recurringTransactions: allRules,
    selectedYear: 2027,
    selectedMonth: 3,
    nowYear: 2027,
    nowMonth: 3,
  });
  assertNear(marCash.thisMonth.unpostedRecurringInflow, 0);
  assertNear(marCash.thisMonth.unpostedRecurringOutflow, 5000);

  const marReminders = computeUpcomingBillReminders({
    recurring: [monthlyLoan, flexRule, flexVarBill],
    todayYmd: '2027-03-16',
    leadDays: 5,
    includeFlexible: true,
  });
  assert.equal(marReminders.length, 0);

  // In Feb 2027 (before end_date), flexRule and flexVarBill are active
  const febReminders = computeUpcomingBillReminders({
    recurring: [monthlyLoan, flexRule, flexVarBill],
    todayYmd: '2027-02-15',
    leadDays: 14,
    includeFlexible: true,
  });
  assert.deepEqual(
    febReminders.map((r) => r.ruleId),
    ['r-loan-end', 'r-flex-end', 'r-flex-vb-end'],
  );
});

test('v2.7: spend from sinking fund deducts effectiveSaved without touching Wants/Grocery/Utilities/Essentials', () => {
  const fund = {
    id: 'sf-car-maint',
    name: 'Car Maintenance',
    target_amount: 10000,
    saved_amount: 6000,
    target_date: '2027-06-01', // Jan..Jun = 6 months
    cadence: 'one_time',
    is_active: true,
  };

  assert.equal(isSinkingFundExpense({ sinking_fund_id: 'sf-car-maint', use_emergency_fund: false }), true);
  assert.equal(isSinkingFundExpense({ sinking_fund_id: 'sf-car-maint', use_emergency_fund: true }), false);
  assert.equal(isSinkingFundExpense({ sinking_fund_id: null, use_emergency_fund: false }), false);

  const monthIncome = [
    { id: 'i-sal', wallet_id: 'w1', amount: 50000, income_date: '2027-01-01', budget_allocation: 'budget' },
  ];
  const monthExpenses = [
    {
      id: 'e-sf-pms',
      wallet_id: 'w1',
      amount: 4000,
      description: '10k PMS',
      expense_date: '2027-01-10',
      sinking_fund_id: 'sf-car-maint',
      use_emergency_fund: false,
      categories: { name: 'Grocery' }, // even if category is Grocery/Bills, sinking_fund_id isolates it!
    },
    {
      id: 'e-dine',
      wallet_id: 'w1',
      amount: 1000,
      description: 'Lunch',
      expense_date: '2027-01-12',
      categories: { name: 'Restaurant' },
    },
  ];

  // Prior Dec sinking fund spend of 1,000 + Jan spend of 4,000 = 5,000 allTime spent
  // effectiveSaved = 6,000 - 5,000 = 1,000 -> remaining = 9,000 -> 9,000 / 6 = 1,500/mo
  // (Include full Dec grocery/utilities spend so priorMonthAutoSweep is 0 and numbers isolate cleanly)
  const allExpenses = [
    {
      id: 'e-sf-prev',
      wallet_id: 'w1',
      amount: 1000,
      description: 'Wiper blades',
      expense_date: '2026-12-20',
      sinking_fund_id: 'sf-car-maint',
    },
    {
      id: 'e-dec-groc',
      wallet_id: 'w1',
      amount: 8000,
      expense_date: '2026-12-10',
      categories: { name: 'Grocery' },
    },
    {
      id: 'e-dec-util',
      wallet_id: 'w1',
      amount: 2000,
      expense_date: '2026-12-10',
      categories: { name: 'Bills' },
    },
    ...monthExpenses,
  ];

  const plan = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses,
    allExpenses,
    monthIncome,
    allIncome: monthIncome,
    sinkingFunds: [fund],
    budgetSettings: {
      emergency_mode: 'percent',
      emergency_value: 20,
      grocery_budget: 8000,
      utilities_budget: 2000,
    },
    todayYmd: '2027-01-15',
  });

  assertNear(plan.sinkingFundContributions[0].spentFromFund, 5000);
  assertNear(plan.sinkingFundContributions[0].effectiveSaved, 1000);
  assertNear(plan.sinkingFundContributions[0].remainingAmount, 9000);
  assertNear(plan.sinkingFundContributions[0].monthlySetAside, 1500);
  assertNear(plan.monthSinkingFundSpent, 4000);
  assert.equal(plan.sinkingFundSpentItems.length, 1);
  assert.equal(plan.sinkingFundSpentItems[0].fundName, 'Car Maintenance');
  assertNear(plan.sinkingFundSpentItems[0].amount, 4000);

  // Grocery, Utilities, Essentials, and Wants are completely untouched by e-sf-pms
  assertNear(plan.grocerySpent, 0);
  assertNear(plan.utilitiesSpent, 0);
  assertNear(plan.committedEssentials, 0);
  assertNear(plan.postedNonEssentialExpenses, 1000);
  // moneyLeftToAllocate = 50,000 - 1,500 (sinking) - 8,000 (grocery) - 2,000 (utilities) = 38,500
  // EF = 20% * 38,500 = 7,700; Wants Allowance = 30,800; Wants Left = 29,800
  assertNear(plan.moneyLeftToAllocate, 38500);
  assertNear(plan.emergencyAllocation, 7700);
  assertNear(plan.wantsAllowance, 30800);
  assertNear(plan.wantsLeftMonth, 29800);

  // Real cash outflow in Cash on Hand & Closeout still counts all expenses (4,000 + 1,000 = 5,000)
  const cash = computeCashOnHand({
    income: monthIncome,
    expenses: allExpenses,
    selectedYear: 2027,
    selectedMonth: 1,
    nowYear: 2027,
    nowMonth: 1,
  });
  assertNear(cash.thisMonth.postedOutflow, 5000);
  assertNear(cash.thisMonth.balance, 45000);

  const closeout = computeMonthCloseoutSummary({ plan, todayYmd: '2027-01-15' });
  assertNear(closeout.scorecard.spent, 5000);
});

test('v2.7: sinking fund start_date, one_time past-target stop, funded override stop, and semi_annual/annual rollover', () => {
  const funds = [
    {
      id: 'sf-future',
      name: 'Future Vacation',
      target_amount: 12000,
      saved_amount: 0,
      start_date: '2027-04-01',
      target_date: '2027-09-01', // Apr..Sep = 6 months
      cadence: 'one_time',
      is_active: true,
    },
    {
      id: 'sf-past-onetime',
      name: 'Old Gadget',
      target_amount: 10000,
      saved_amount: 2000,
      target_date: '2026-12-15', // Past target in Jan 2027
      cadence: 'one_time',
      is_active: true,
    },
    {
      id: 'sf-semi',
      name: 'Semi-Annual HOA',
      target_amount: 6000,
      saved_amount: 0,
      target_date: '2026-12-01', // Rolls +6 -> 2027-06 (Jan..Jun = 6 months -> 1,000/mo)
      cadence: 'semi_annual',
      is_active: true,
    },
    {
      id: 'sf-annual',
      name: 'Annual Insurance',
      target_amount: 12000,
      saved_amount: 0,
      target_date: '2026-12-01', // Rolls +12 -> 2027-12 (Jan..Dec = 12 months -> 1,000/mo)
      cadence: 'annual',
      is_active: true,
    },
    {
      id: 'sf-funded',
      name: 'Already Funded',
      target_amount: 5000,
      saved_amount: 5000,
      target_date: '2027-05-01',
      cadence: 'one_time',
      monthly_override: 1000,
      is_active: true,
    },
  ];

  const janPlan = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthIncome: [{ id: 'i1', wallet_id: 'w1', amount: 30000, income_date: '2027-01-01', budget_allocation: 'budget' }],
    sinkingFunds: funds,
    budgetSettings: { emergency_mode: 'fixed', emergency_value: 0, grocery_budget: 0 },
    todayYmd: '2027-01-05',
  });

  const byId = Object.fromEntries(janPlan.sinkingFundContributions.map((c) => [c.fund.id, c]));

  assert.equal(byId['sf-future'].isNotStartedYet, true);
  assert.equal(byId['sf-future'].isPastTarget, false);
  assertNear(byId['sf-future'].monthlySetAside, 0);
  assert.equal(byId['sf-future'].monthsRemaining, 6);

  assert.equal(byId['sf-past-onetime'].isPastTarget, true);
  assert.equal(byId['sf-past-onetime'].isNotStartedYet, false);
  assertNear(byId['sf-past-onetime'].monthlySetAside, 0);
  assert.equal(byId['sf-past-onetime'].monthsRemaining, 0);

  assert.equal(byId['sf-semi'].isPastTarget, false);
  assert.equal(byId['sf-semi'].monthsRemaining, 6);
  assertNear(byId['sf-semi'].monthlySetAside, 1000);

  assert.equal(byId['sf-annual'].isPastTarget, false);
  assert.equal(byId['sf-annual'].monthsRemaining, 12);
  assertNear(byId['sf-annual'].monthlySetAside, 1000);

  assertNear(byId['sf-funded'].monthlySetAside, 0);
  assertNear(janPlan.sinkingFundMonthly, 2000);

  // In Apr 2027, sf-future starts! Apr..Sep = 6 months -> 12,000 / 6 = 2,000/mo
  const aprPlan = computeBudgetPlan({
    year: 2027,
    month: 4,
    monthIncome: [{ id: 'i2', wallet_id: 'w1', amount: 30000, income_date: '2027-04-01', budget_allocation: 'budget' }],
    sinkingFunds: funds,
    budgetSettings: { emergency_mode: 'fixed', emergency_value: 0, grocery_budget: 0 },
    todayYmd: '2027-01-05',
  });
  const aprFuture = aprPlan.sinkingFundContributions.find((c) => c.fund.id === 'sf-future');
  assert.equal(aprFuture.isNotStartedYet, false);
  assert.equal(aprFuture.monthsRemaining, 6);
  assertNear(aprFuture.monthlySetAside, 2000);
});

test('v2.7: computeBudgetForecast clean baseline (Next Month + 12-month simulation with start/end dates, rollover, EF, deficit)', () => {
  const recurring = [
    {
      id: 'r-sal',
      type: 'income',
      amount: 60000,
      description: 'Salary',
      wallet_id: 'w1',
      frequency_type: 'monthly',
      day_of_month: 25,
      is_active: true,
    },
    {
      id: 'r-loan',
      type: 'expense',
      amount: 15000,
      description: 'Car Loan',
      wallet_id: 'w1',
      frequency_type: 'monthly',
      day_of_month: 15,
      start_date: '2026-01-15',
      end_date: '2027-02-28', // Active Jan & Feb 2027, ends Mar 2027
      expense_class: 'essential',
      is_active: true,
    },
    {
      id: 'r-rent',
      type: 'expense',
      amount: 20000,
      description: 'Future Rent',
      wallet_id: 'w1',
      frequency_type: 'monthly',
      day_of_month: 5,
      start_date: '2027-04-01', // Starts Apr 2027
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
      day_of_month: 10,
      expense_class: 'non_essential',
      is_active: true,
    },
  ];

  const sinkingFunds = [
    {
      id: 'sf-annual',
      name: 'Annual Car Reg',
      target_amount: 12000,
      saved_amount: 6000,
      target_date: '2027-02-28', // Dec 2026..Feb 2027 = 3 months -> 2,000/mo in Dec, Jan, Feb; rolls to 2028-02 in Mar -> 1,000/mo
      cadence: 'annual',
      is_active: true,
    },
    {
      id: 'sf-onetime',
      name: 'Laptop Fund',
      target_amount: 3000,
      saved_amount: 0,
      target_date: '2027-02-28', // Dec, Jan, Feb = 3 months -> 1,000/mo, then 0/mo from Mar onward
      cadence: 'one_time',
      is_active: true,
    },
  ];

  // Noise that MUST be ignored by clean baseline forecast:
  const allIncome = [
    { id: 'i-windfall', wallet_id: 'w1', amount: 50000, income_date: '2026-12-10', budget_allocation: 'wants' },
    { id: 'i-ef', wallet_id: 'w1', amount: 2000, income_date: '2026-12-05', budget_allocation: 'emergency' },
  ];
  const allExpenses = [
    { id: 'e-adhoc', wallet_id: 'w1', amount: 9000, expense_date: '2026-12-15', categories: { name: 'Grocery' } },
    { id: 'e-ef-spend', wallet_id: 'w1', amount: 1000, expense_date: '2026-12-16', use_emergency_fund: true },
  ];
  const bucketTransfers = [
    { id: 'bt-1', transfer_date: '2026-12-12', from_bucket: 'wants', to_bucket: 'grocery', amount: 1500 },
  ];

  // 1. Next Month (Jan 2027) starting from currentMonth Dec 2026
  // Initial settled EF = 10,000 + 2,000 - 1,000 = 11,000
  // Intervening month Dec 2026 advances sf-annual: 6,000 + 2,000 = 8,000; sf-onetime: 0 + 1,000 = 1,000
  // Jan 2027:
  // - recurringIncome = 60,000
  // - essentialCommitments = 15,000 (Loan only; Rent starts Apr)
  // - sinkingFundMonthly = 2,000 (sf-annual: 4000/2) + 1,000 (sf-onetime: 2000/2) = 3,000
  // - groceryBudget = 8,000, utilitiesBudget = 2,000
  // - leftToAllocate = 60,000 - 15,000 - 3,000 - 8,000 - 2,000 = 32,000
  // - emergencyAllocation (20%) = 6,400 -> projectedEfBalance = 11,000 + 6,400 = 17,400
  // - nonEssentialRecurring = 550
  // - wantsAllowance = 32,000 - 6,400 - 550 = 25,050
  const nextMonthForecast = computeBudgetForecast({
    startYear: 2027,
    startMonth: 1,
    monthsCount: 1,
    currentYear: 2026,
    currentMonth: 12,
    recurring,
    budgetSettings: {
      emergency_mode: 'percent',
      emergency_value: 20,
      emergency_current_balance: 10000,
      grocery_budget: 8000,
      utilities_budget: 2000,
    },
    sinkingFunds,
    allIncome,
    allExpenses,
    bucketTransfers,
  });

  assert.equal(nextMonthForecast.months.length, 1);
  const jan = nextMonthForecast.months[0];
  assert.equal(jan.label, 'Jan 2027');
  assertNear(jan.recurringIncome, 60000);
  assertNear(jan.essentialCommitments, 15000);
  assertNear(jan.sinkingFundMonthly, 3000);
  assertNear(jan.groceryBudget, 8000);
  assertNear(jan.utilitiesBudget, 2000);
  assertNear(jan.leftToAllocate, 32000);
  assertNear(jan.emergencyAllocation, 6400);
  assertNear(jan.nonEssentialRecurring, 550);
  assertNear(jan.wantsAllowance, 25050);
  assertNear(jan.wantsPerDay, 25050 / 31);
  assertNear(jan.wantsPerWeek, 25050 / (31 / 7));
  assertNear(jan.projectedEfBalance, 17400);
  assert.equal(jan.isDeficit, false);

  // 2. 6-month forecast (Jan..Jun 2027) verifies loan ending, annual sinking rollover, one-time stop, Rent starting, & cumulative EF
  const sixMo = computeBudgetForecast({
    startYear: 2027,
    startMonth: 1,
    monthsCount: 6,
    currentYear: 2026,
    currentMonth: 12,
    recurring,
    budgetSettings: {
      emergency_mode: 'percent',
      emergency_value: 20,
      emergency_current_balance: 10000,
      grocery_budget: 8000,
      utilities_budget: 2000,
    },
    sinkingFunds,
    allIncome,
    allExpenses,
    bucketTransfers,
  });

  const [mJan, mFeb, mMar, mApr] = sixMo.months;
  assert.equal(mFeb.label, 'Feb 2027');
  assertNear(mFeb.essentialCommitments, 15000);
  assertNear(mFeb.sinkingFundMonthly, 3000);
  assertNear(mFeb.projectedEfBalance, 17400 + 6400); // 23,800

  // Mar 2027: Loan ended (0), Rent not started (0), sf-annual rolls to 2028-02 (12,000 / 12 = 1,000/mo), sf-onetime stops (0/mo)
  // leftToAllocate = 60,000 - 0 - 1,000 - 8,000 - 2,000 = 49,000; EF = 9,800; Wants = 49,000 - 9,800 - 550 = 38,650
  assert.equal(mMar.label, 'Mar 2027');
  assertNear(mMar.essentialCommitments, 0);
  assertNear(mMar.sinkingFundMonthly, 1000);
  assertNear(mMar.leftToAllocate, 49000);
  assertNear(mMar.emergencyAllocation, 9800);
  assertNear(mMar.wantsAllowance, 38650);
  assertNear(mMar.projectedEfBalance, 23800 + 9800);

  // Apr 2027: Future Rent starts (20,000)! sf-annual still 1,000 (11,000 / 11 = 1,000)
  // leftToAllocate = 60,000 - 20,000 - 1,000 - 8,000 - 2,000 = 29,000; EF = 5,800; Wants = 29,000 - 5,800 - 550 = 22,650
  assert.equal(mApr.label, 'Apr 2027');
  assertNear(mApr.essentialCommitments, 20000);
  assertNear(mApr.sinkingFundMonthly, 1000);
  assertNear(mApr.leftToAllocate, 29000);
  assertNear(mApr.emergencyAllocation, 5800);
  assertNear(mApr.wantsAllowance, 22650);
  assert.equal(sixMo.lowestWantsMonth.label, 'Apr 2027');
  assert.equal(sixMo.deficitMonthCount, 0);
  assertNear(sixMo.endingProjectedEfBalance, sixMo.months[5].projectedEfBalance);

  // 3. Deficit month detection when commitments exceed income
  const deficitForecast = computeBudgetForecast({
    startYear: 2027,
    startMonth: 1,
    monthsCount: 1,
    currentYear: 2027,
    currentMonth: 1,
    recurring: [
      { id: 'r-i', type: 'income', amount: 10000, wallet_id: 'w1', frequency_type: 'monthly', day_of_month: 1, is_active: true },
      { id: 'r-e', type: 'expense', amount: 12000, wallet_id: 'w1', frequency_type: 'monthly', day_of_month: 5, expense_class: 'essential', is_active: true },
    ],
    budgetSettings: { emergency_mode: 'percent', emergency_value: 20, grocery_budget: 3000, utilities_budget: 0 },
  });
  assert.equal(deficitForecast.deficitMonthCount, 1);
  assert.equal(deficitForecast.months[0].isDeficit, true);
  assertNear(deficitForecast.months[0].emergencyAllocation, 0);
  assertNear(deficitForecast.months[0].wantsAllowance, -5000);
});

test('v2.8: early recurring pay (same-month, cross-month Dec 29 -> Jan 2, 30-day interval anchor, no double projection)', () => {
  assert.equal(DEFAULT_BUDGET_SETTINGS.auto_sort_categories, true);
  assert.ok(V2_8_MIGRATION_REQUIRED_ERROR.includes('20261213_v2_8_debts_early_pay_smart_categories.sql'));

  // 1. Same-month early pay: monthly bill due Dec 15 paid early on Dec 10
  const sameMonthRule = {
    id: 'r-same-early',
    type: 'expense',
    amount: 4500,
    description: 'PLDT Fiber',
    wallet_id: 'w1',
    frequency_type: 'monthly',
    day_of_month: 15,
    expense_class: 'essential',
    is_active: true,
    last_posted_date: '2026-12-15',
  };
  const sameMonthExpense = {
    id: 'e-same-early',
    wallet_id: 'w1',
    amount: 4500,
    description: 'PLDT Fiber',
    expense_date: '2026-12-10',
    is_recurring: true,
    recurring_id: 'r-same-early',
    recurring_occurrence_date: '2026-12-15',
    expense_class: 'essential',
  };

  assert.equal(computeNextRecurringDate(sameMonthRule, '2026-12-10'), '2027-01-15');
  assert.equal(computeNextScheduledAfter(sameMonthRule, '2026-12-15'), '2027-01-15');

  const decSameProj = projectRecurringForMonth([sameMonthRule], 2026, 12, [sameMonthExpense], []);
  assert.equal(decSameProj.projectedExpenses.length, 0);
  const janSameProj = projectRecurringForMonth([sameMonthRule], 2027, 1, [sameMonthExpense], []);
  assert.equal(janSameProj.projectedExpenses.length, 1);
  assert.equal(janSameProj.projectedExpenses[0].expense_date, '2027-01-15');

  const decSamePlan = computeBudgetPlan({
    year: 2026,
    month: 12,
    monthExpenses: [sameMonthExpense],
    allExpenses: [sameMonthExpense],
    monthIncome: [{ id: 'i1', wallet_id: 'w1', amount: 20000, income_date: '2026-12-01', budget_allocation: 'budget' }],
    recurring: [sameMonthRule],
    budgetSettings: { emergency_mode: 'fixed', emergency_value: 0, grocery_budget: 0 },
    todayYmd: '2026-12-10',
  });
  assertNear(decSamePlan.essentialRecurringUnposted, 0);
  assertNear(decSamePlan.postedEssentialExpenses, 4500);
  assertNear(decSamePlan.committedEssentials, 4500);

  const decReminders = computeUpcomingBillReminders({
    recurring: [sameMonthRule],
    monthExpenses: [sameMonthExpense],
    todayYmd: '2026-12-10',
    leadDays: 7,
  });
  assert.equal(decReminders.length, 0);

  // Stale last_posted_date with NO posted expense row must still produce a reminder
  const staleReminders = computeUpcomingBillReminders({
    recurring: [sameMonthRule],
    monthExpenses: [],
    allExpenses: [],
    todayYmd: '2026-12-10',
    leadDays: 7,
  });
  assert.equal(staleReminders.length, 1);

  // 2. Cross-month early pay: monthly bill due Jan 2 paid early on Dec 29
  const crossMonthRule = {
    id: 'r-cross-early',
    type: 'expense',
    amount: 12000,
    description: 'Condo Rent',
    wallet_id: 'w1',
    frequency_type: 'monthly',
    day_of_month: 2,
    expense_class: 'essential',
    is_active: true,
    last_posted_date: '2027-01-02',
  };
  const crossMonthExpense = {
    id: 'e-cross-early',
    wallet_id: 'w1',
    amount: 12000,
    description: 'Condo Rent',
    expense_date: '2026-12-29',
    is_recurring: true,
    recurring_id: 'r-cross-early',
    recurring_occurrence_date: '2027-01-02',
    expense_class: 'essential',
  };

  assert.equal(computeNextRecurringDate(crossMonthRule, '2026-12-29'), '2027-02-02');
  assert.equal(computeNextScheduledAfter(crossMonthRule, '2027-01-02'), '2027-02-02');

  // Jan 2027 projection suppresses Jan 2 when the early-paid Dec 29 transaction row is passed (matched by recurring_occurrence_date)
  const janCrossProj = projectRecurringForMonth(
    [crossMonthRule],
    2027,
    1,
    [crossMonthExpense],
    [],
  );
  assert.equal(janCrossProj.projectedExpenses.length, 0);
  // Also suppressed by recurring_occurrence_date even if last_posted_date were unset
  const janCrossProjByOcc = projectRecurringForMonth(
    [{ ...crossMonthRule, last_posted_date: null }],
    2027,
    1,
    [crossMonthExpense],
    [],
  );
  assert.equal(janCrossProjByOcc.projectedExpenses.length, 0);
  // Feb 2027 still projects Feb 2
  const febCrossProj = projectRecurringForMonth([crossMonthRule], 2027, 2, [crossMonthExpense], []);
  assert.equal(febCrossProj.projectedExpenses.length, 1);
  assert.equal(febCrossProj.projectedExpenses[0].expense_date, '2027-02-02');

  // Jan 2027 budget plan does NOT reserve unposted 12,000 again
  const janCrossPlan = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses: [],
    allExpenses: [crossMonthExpense],
    monthIncome: [{ id: 'i2', wallet_id: 'w1', amount: 30000, income_date: '2027-01-01', budget_allocation: 'budget' }],
    recurring: [crossMonthRule],
    budgetSettings: { emergency_mode: 'fixed', emergency_value: 0, grocery_budget: 0 },
    todayYmd: '2027-01-01',
  });
  assertNear(janCrossPlan.essentialRecurringUnposted, 0);
  assertNear(janCrossPlan.committedEssentials, 0);

  // 3. 30-day interval anchor preservation when paying Jan 2 early on Dec 29
  const intervalRule = {
    id: 'r-int-30',
    type: 'expense',
    amount: 2500,
    description: 'Gym 30-Day Pass',
    wallet_id: 'w1',
    frequency_type: 'interval',
    start_date: '2026-12-03',
    interval_days: 30,
    expense_class: 'non_essential',
    is_active: true,
    last_posted_date: '2027-01-02',
  };
  const intervalEarlyExpense = {
    id: 'e-int-early',
    wallet_id: 'w1',
    amount: 2500,
    description: 'Gym 30-Day Pass',
    expense_date: '2026-12-29',
    is_recurring: true,
    recurring_id: 'r-int-30',
    recurring_occurrence_date: '2027-01-02',
    expense_class: 'non_essential',
  };
  assert.equal(computeNextRecurringDate(intervalRule, '2026-12-29'), '2027-02-01');
  assert.equal(computeNextScheduledAfter(intervalRule, '2027-01-02'), '2027-02-01');

  const janIntProj = projectRecurringForMonth([intervalRule], 2027, 1, [intervalEarlyExpense], []);
  assert.equal(janIntProj.projectedExpenses.length, 0);
  const febIntProj = projectRecurringForMonth([intervalRule], 2027, 2, [intervalEarlyExpense], []);
  assert.equal(febIntProj.projectedExpenses.length, 1);
  assert.equal(febIntProj.projectedExpenses[0].expense_date, '2027-02-01');

  // 4. Regression: stale last_posted_date with NO posted transaction row must NOT hide Padala or Rent from Budget or Calendar!
  const padalaRule = {
    id: 'r-padala-dec',
    type: 'income',
    amount: 60000,
    description: 'Padala',
    wallet_id: 'w1',
    frequency_type: 'monthly',
    day_of_month: 1,
    is_active: true,
    last_posted_date: '2026-12-01',
  };
  const rentRule = {
    id: 'r-rent-dec',
    type: 'expense',
    amount: 19000,
    description: 'Rent',
    wallet_id: 'w1',
    frequency_type: 'monthly',
    day_of_month: 2,
    expense_class: 'essential',
    is_active: true,
    last_posted_date: '2026-12-02',
  };
  const decNoRowsPlan = computeBudgetPlan({
    year: 2026,
    month: 12,
    monthExpenses: [],
    allExpenses: [],
    monthIncome: [{ id: 'i-ytb', wallet_id: 'w1', amount: 252, income_date: '2026-12-07', budget_allocation: 'budget' }],
    allIncome: [{ id: 'i-ytb', wallet_id: 'w1', amount: 252, income_date: '2026-12-07', budget_allocation: 'budget' }],
    recurring: [padalaRule, rentRule],
    budgetSettings: { emergency_mode: 'fixed', emergency_value: 0, grocery_budget: 6500, utilities_budget: 5000 },
    todayYmd: '2026-12-13',
  });
  assertNear(decNoRowsPlan.plannedIncome, 60252);
  assertNear(decNoRowsPlan.essentialRecurringUnposted, 19000);
  assertNear(decNoRowsPlan.committedEssentials, 19000);

  const decNoRowsProj = projectRecurringForMonth([padalaRule, rentRule], 2026, 12, [], []);
  assert.equal(decNoRowsProj.projectedIncome.length, 1);
  assert.equal(decNoRowsProj.projectedIncome[0].amount, 60000);
  assert.equal(decNoRowsProj.projectedExpenses.length, 1);
  assert.equal(decNoRowsProj.projectedExpenses[0].amount, 19000);

  // 4. Semi-annual, flexible_monthly early pay, and end_date cap on computeNextScheduledAfter
  const annualRule = {
    id: 'r-ann-early',
    type: 'expense',
    amount: 10000,
    wallet_id: 'w1',
    frequency_type: 'annual',
    start_date: '2026-03-10',
    day_of_month: 10,
    is_active: true,
    last_posted_date: '2027-03-10',
  };
  assert.equal(computeNextRecurringDate(annualRule, '2027-02-20'), '2028-03-10');
  assert.equal(computeNextScheduledAfter(annualRule, '2027-03-10'), '2028-03-10');
  assert.equal(
    computeNextScheduledAfter({ ...annualRule, end_date: '2027-12-31' }, '2027-03-10'),
    null,
  );

  const flexEarlyRule = {
    id: 'r-flex-early',
    type: 'expense',
    amount: 1500,
    wallet_id: 'w1',
    frequency_type: 'flexible_monthly',
    is_active: true,
    last_posted_date: '2027-01-01',
  };
  assert.equal(computeNextRecurringDate(flexEarlyRule, '2026-12-29'), '2027-02-01');
});

test('v1.8.0: inferSplitRefundAllocation maps source buckets accurately', () => {
  assert.equal(
    inferSplitRefundAllocation({ useEmergencyFund: true, categoryName: 'Grocery' }),
    'emergency',
  );
  assert.equal(
    inferSplitRefundAllocation({ useSinkingFund: true, categoryName: 'Bills' }),
    'sinking',
  );
  assert.equal(
    inferSplitRefundAllocation({ categoryName: 'Grocery', expenseClass: 'non_essential' }),
    'grocery',
  );
  assert.equal(
    inferSplitRefundAllocation({ categoryName: 'Groceries' }),
    'grocery',
  );
  assert.equal(
    inferSplitRefundAllocation({ categoryName: 'Utilities' }),
    'utilities',
  );
  assert.equal(
    inferSplitRefundAllocation({ categoryName: 'Bills' }),
    'utilities',
  );
  assert.equal(
    inferSplitRefundAllocation({ categoryName: 'Internet', isVariableBill: true }),
    'utilities',
  );
  assert.equal(
    inferSplitRefundAllocation({ categoryName: 'Restaurant', expenseClass: 'non_essential' }),
    'wants',
  );
  assert.equal(inferSplitRefundAllocation({}), 'wants');
});

test('v1.8.0: computeGroupSplitDebts matches centavo-exact rules across modes', () => {
  // 4-way PHP 500 group split (includeMe = true)
  const group500 = computeGroupSplitDebts({
    totalAmount: 500,
    mode: 'group',
    totalPeople: 4,
    includeMe: true,
    groupName: 'Dinner Barkada',
    description: 'Samgyup',
    expenseDate: '2026-12-21',
    dueDate: '2026-12-28',
    refundAllocation: 'wants',
  });
  assert.equal(group500.valid, true);
  assert.equal(group500.error, null);
  assert.equal(group500.totalCents, 50000);
  assert.equal(group500.myShareCents, 12500);
  assert.equal(group500.othersTotalCents, 37500);
  assert.equal(group500.debts.length, 1);
  assert.deepEqual(group500.debts[0], {
    borrower_name: 'Dinner Barkada',
    amount: 375,
    description: 'Samgyup',
    lent_date: '2026-12-21',
    due_date: '2026-12-28',
    default_track_as_income: true,
    default_income_allocation: 'wants',
  });

  // 4-way PHP 500 group split with default label
  const groupDefaultLabel = computeGroupSplitDebts({
    totalAmount: 500,
    mode: 'group',
    totalPeople: 4,
    includeMe: true,
    expenseDate: '2026-12-21',
  });
  assert.equal(groupDefaultLabel.valid, true);
  assert.equal(groupDefaultLabel.debts[0].borrower_name, 'Group Split (3 people)');

  // 4-way PHP 500 per-person equal split (includeMe = true)
  const people500 = computeGroupSplitDebts({
    totalAmount: 500,
    mode: 'people',
    includeMe: true,
    equalSplit: true,
    participants: [{ name: 'Ana' }, { name: 'Ben' }, { name: 'Cal' }],
    description: 'Grocery run',
    expenseDate: '2026-12-21',
    refundAllocation: 'grocery',
  });
  assert.equal(people500.valid, true);
  assert.equal(people500.totalCents, 50000);
  assert.equal(people500.myShareCents, 12500);
  assert.equal(people500.othersTotalCents, 37500);
  assert.equal(people500.debts.length, 3);
  assert.deepEqual(
    people500.debts.map((d) => [d.borrower_name, d.amount, d.default_income_allocation]),
    [
      ['Ana', 125, 'grocery'],
      ['Ben', 125, 'grocery'],
      ['Cal', 125, 'grocery'],
    ],
  );

  // 3-way PHP 100 rounding: group mode includeMe = true (myShare absorbs +1 centavo)
  const group100 = computeGroupSplitDebts({
    totalAmount: 100,
    mode: 'group',
    totalPeople: 3,
    includeMe: true,
    expenseDate: '2026-12-21',
  });
  assert.equal(group100.valid, true);
  assert.equal(group100.totalCents, 10000);
  assert.equal(group100.othersTotalCents, 6666);
  assert.equal(group100.myShareCents, 3334);
  assert.equal(group100.debts[0].amount, 66.66);

  // 3-way PHP 100 rounding: people mode includeMe = true
  const people100 = computeGroupSplitDebts({
    totalAmount: 100,
    mode: 'people',
    includeMe: true,
    equalSplit: true,
    participants: [{ name: 'Ana' }, { name: 'Ben' }],
    expenseDate: '2026-12-21',
  });
  assert.equal(people100.valid, true);
  assert.equal(people100.othersTotalCents, 6666);
  assert.equal(people100.myShareCents, 3334);
  assert.deepEqual(
    people100.debts.map((d) => d.amount),
    [33.33, 33.33],
  );

  // 3-way PHP 100 rounding: people mode includeMe = false (first participant gets +1 centavo)
  const people100Excl = computeGroupSplitDebts({
    totalAmount: 100,
    mode: 'people',
    includeMe: false,
    equalSplit: true,
    participants: [{ name: 'Ana' }, { name: 'Ben' }, { name: 'Cal' }],
    expenseDate: '2026-12-21',
  });
  assert.equal(people100Excl.valid, true);
  assert.equal(people100Excl.othersTotalCents, 10000);
  assert.equal(people100Excl.myShareCents, 0);
  assert.deepEqual(
    people100Excl.debts.map((d) => d.amount),
    [33.34, 33.33, 33.33],
  );
  assert.equal(
    people100Excl.debts.reduce((s, d) => s + toCents(d.amount), 0),
    10000,
  );

  // group mode includeMe = false
  const group100Excl = computeGroupSplitDebts({
    totalAmount: 100,
    mode: 'group',
    totalPeople: 3,
    includeMe: false,
    expenseDate: '2026-12-21',
  });
  assert.equal(group100Excl.valid, true);
  assert.equal(group100Excl.othersTotalCents, 10000);
  assert.equal(group100Excl.myShareCents, 0);
  assert.equal(group100Excl.debts[0].amount, 100);

  // Custom amounts (equalSplit = false)
  const customSplit = computeGroupSplitDebts({
    totalAmount: 1000,
    mode: 'people',
    equalSplit: false,
    participants: [
      { name: 'Ana', amount: 300.25 },
      { name: 'Ben', customAmount: 250.5 },
    ],
    expenseDate: '2026-12-21',
    refundAllocation: 'utilities',
  });
  assert.equal(customSplit.valid, true);
  assert.equal(customSplit.othersTotalCents, 55075);
  assert.equal(customSplit.myShareCents, 44925);
  assert.deepEqual(
    customSplit.debts.map((d) => [d.borrower_name, d.amount, d.default_income_allocation]),
    [
      ['Ana', 300.25, 'utilities'],
      ['Ben', 250.5, 'utilities'],
    ],
  );

  // Invalid inputs
  assert.equal(computeGroupSplitDebts({ totalAmount: 0 }).valid, false);
  assert.equal(computeGroupSplitDebts({ totalAmount: -50 }).valid, false);
  assert.equal(computeGroupSplitDebts({ totalAmount: 100, mode: 'group', totalPeople: 1 }).valid, false);
  assert.equal(computeGroupSplitDebts({ totalAmount: 100, mode: 'people', participants: [] }).valid, false);
  assert.equal(computeGroupSplitDebts({ totalAmount: 100, mode: 'people', participants: [{ name: '  ' }] }).valid, false);
  assert.equal(
    computeGroupSplitDebts({
      totalAmount: 100,
      mode: 'people',
      equalSplit: false,
      participants: [{ name: 'Ana', amount: 0 }],
    }).valid,
    false,
  );
  assert.equal(
    computeGroupSplitDebts({
      totalAmount: 100,
      mode: 'people',
      equalSplit: false,
      participants: [
        { name: 'Ana', amount: 60 },
        { name: 'Ben', amount: 50 },
      ],
    }).valid,
    false,
  );
  assert.equal(computeGroupSplitDebts({ totalAmount: 100, mode: 'unknown' }).valid, false);
});

test('v1.8.0: computeUpcomingBillReminders emits open/partial/overdue debts and skips paid/future', () => {
  const debts = [
    { id: 'd-open', borrower_name: 'Juan', amount: 1500, paid_amount: 0, status: 'open', due_date: '2026-12-22' },
    { id: 'd-partial', borrower_name: 'Maria', amount: 1000, paid_amount: 350.25, status: 'partial', due_date: '2026-12-21' },
    { id: 'd-overdue', borrower_name: 'Pedro', amount: 500, paid_amount: 100, status: 'partial', due_date: '2026-12-18' },
    { id: 'd-paid', borrower_name: 'Lito', amount: 800, paid_amount: 800, status: 'paid', due_date: '2026-12-21' },
    { id: 'd-zero', borrower_name: 'Zero', amount: 400, paid_amount: 400, status: 'open', due_date: '2026-12-21' },
    { id: 'd-far', borrower_name: 'Future', amount: 900, paid_amount: 0, status: 'open', due_date: '2026-12-30' },
    { id: 'd-nodue', borrower_name: 'NoDue', amount: 300, paid_amount: 0, status: 'open', due_date: null },
    { id: 'd-fallback', borrower_name: '', description: 'Office lunch', amount: 250, paid_amount: 0, status: 'open', due_date: '2026-12-23' },
  ];

  const reminders = computeUpcomingBillReminders({
    debts,
    todayYmd: '2026-12-21',
    leadDays: 2,
  });

  const debtReminders = reminders.filter((r) => r.kind === 'debt_due');
  assert.equal(debtReminders.length, 4);

  assert.deepEqual(debtReminders[0], {
    id: 'debt:d-overdue:2026-12-18',
    kind: 'debt_due',
    title: 'Pedro',
    amount: 400,
    dueDateYmd: '2026-12-18',
    daysUntilDue: -3,
    isOverdue: true,
    debtId: 'd-overdue',
  });
  assert.deepEqual(debtReminders[1], {
    id: 'debt:d-partial:2026-12-21',
    kind: 'debt_due',
    title: 'Maria',
    amount: 649.75,
    dueDateYmd: '2026-12-21',
    daysUntilDue: 0,
    isOverdue: false,
    debtId: 'd-partial',
  });
  assert.deepEqual(debtReminders[2], {
    id: 'debt:d-open:2026-12-22',
    kind: 'debt_due',
    title: 'Juan',
    amount: 1500,
    dueDateYmd: '2026-12-22',
    daysUntilDue: 1,
    isOverdue: false,
    debtId: 'd-open',
  });
  assert.deepEqual(debtReminders[3], {
    id: 'debt:d-fallback:2026-12-23',
    kind: 'debt_due',
    title: 'Office lunch',
    amount: 250,
    dueDateYmd: '2026-12-23',
    daysUntilDue: 2,
    isOverdue: false,
    debtId: 'd-fallback',
  });
});

test('v1.9.0: configurable prior-month leftover Wants auto-sweep (all 4 modes, odd centavos, fixed EF separation, manual transfer no double-count, null allIncome, non-recursive)', () => {
  assert.deepEqual(WANTS_SWEEP_MODES, ['split_50_50', 'emergency_100', 'wants_100', 'manual']);
  assert.equal(DEFAULT_BUDGET_SETTINGS.wants_sweep_mode, 'split_50_50');
  assert.equal(normalizeWantsSweepMode('split_50_50'), 'split_50_50');
  assert.equal(normalizeWantsSweepMode('  EMERGENCY_100 '), 'emergency_100');
  assert.equal(normalizeWantsSweepMode('wants_100'), 'wants_100');
  assert.equal(normalizeWantsSweepMode('manual'), 'manual');
  assert.equal(normalizeWantsSweepMode('invalid'), 'split_50_50');
  assert.equal(normalizeWantsSweepMode(null), 'split_50_50');
  assert.equal(normalizeWantsSweepMode(undefined), 'split_50_50');

  // Dec 2026 setup:
  // Budget income = 20,000; grocery_budget = 5,000; utilities_budget = 0; fixed EF = 3,000
  // Dec base Wants = 20,000 - 5,000 - 3,000 = 12,000
  // Dec expenses: Grocery = 4,000 (1,000 leftover), Dining (Wants) = 11,899.95 -> Dec unspent Wants = 100.05 (10005 cents!)
  const allExpenses = [
    { id: 'e-dec-groc', wallet_id: 'w1', amount: 4000, expense_date: '2026-12-10', categories: { name: 'Grocery' } },
    { id: 'e-dec-dine', wallet_id: 'w1', amount: 11899.95, expense_date: '2026-12-15', categories: { name: 'Restaurant' } },
  ];
  const decIncome = { id: 'i-dec', wallet_id: 'w1', amount: 20000, income_date: '2026-12-01', budget_allocation: 'budget' };
  const janIncome = { id: 'i-jan', wallet_id: 'w1', amount: 20000, income_date: '2027-01-01', budget_allocation: 'budget' };
  const allIncome = [decIncome, janIncome];

  const baseSettings = {
    emergency_mode: 'fixed',
    emergency_value: 3000,
    default_spillover_wants_pct: 50,
    grocery_budget: 5000,
    utilities_budget: 0,
  };

  // 1. split_50_50 with odd centavo (100.05 -> 50.03 Wants / 50.02 EF) + fixed EF separation!
  const splitPlan = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses: [],
    monthIncome: [janIncome],
    allExpenses,
    allIncome,
    budgetSettings: { ...baseSettings, wants_sweep_mode: 'split_50_50' },
    todayYmd: '2027-01-05',
  });
  assert.equal(splitPlan.priorMonthAutoSweep.wantsSweepMode, 'split_50_50');
  assert.equal(splitPlan.priorMonthAutoSweep.groceryLeftover, 1000);
  assert.equal(splitPlan.priorMonthAutoSweep.wantsLeftover, 100.05);
  assert.equal(splitPlan.priorMonthAutoSweep.wantsToWants, 50.03);
  assert.equal(splitPlan.priorMonthAutoSweep.wantsToEmergency, 50.02);
  // Total sweep = 1000 (grocery: 500/500) + 100.05 (wants: 50.03/50.02) = 1100.05 (550.03 Wants / 550.02 EF)
  assert.equal(splitPlan.priorMonthAutoSweep.total, 1100.05);
  assert.equal(splitPlan.priorMonthAutoSweep.toWants, 550.03);
  assert.equal(splitPlan.priorMonthAutoSweep.toEmergency, 550.02);
  const wantsSweepItem = splitPlan.priorMonthAutoSweep.items.find((i) => i.kind === 'wants');
  assert.deepEqual(wantsSweepItem, {
    label: 'Unspent Wants (Dec)',
    leftover: 100.05,
    toWants: 50.03,
    toEmergency: 50.02,
    kind: 'wants',
  });
  // Fixed EF reserve (3,000) is NOT capped or swallowed by auto-sweep; swept EF added separately on top!
  assert.equal(splitPlan.baseEmergencyAllocation, 3000);
  assert.equal(splitPlan.emergencyAllocation, 3550.02);
  assert.equal(splitPlan.wantsAllowance, 12550.03);
  assert.deepEqual(
    splitPlan.emergencyBreakdown.map((b) => [b.kind, b.label, b.amount]),
    [
      ['base', 'Fixed Monthly Reserve', 3000],
      ['autosweep', 'Auto-Sweep: Unspent Grocery (Dec)', 500],
      ['autosweep', 'Auto-Sweep: Unspent Wants (Dec)', 50.02],
    ],
  );
  assert.ok(
    splitPlan.wantsAllowanceBreakdown.some(
      (b) => b.kind === 'autosweep' && b.label === 'Auto-Sweep: Unspent Wants (Dec)' && b.amount === 50.03,
    ),
  );

  // 2. emergency_100: 100% of Dec unspent Wants (100.05) -> EF, 0 -> Wants
  const ef100Plan = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses: [],
    monthIncome: [janIncome],
    allExpenses,
    allIncome,
    budgetSettings: { ...baseSettings, wants_sweep_mode: 'emergency_100' },
    todayYmd: '2027-01-05',
  });
  assert.equal(ef100Plan.priorMonthAutoSweep.wantsSweepMode, 'emergency_100');
  assert.equal(ef100Plan.priorMonthAutoSweep.wantsLeftover, 100.05);
  assert.equal(ef100Plan.priorMonthAutoSweep.wantsToWants, 0);
  assert.equal(ef100Plan.priorMonthAutoSweep.wantsToEmergency, 100.05);
  assert.equal(ef100Plan.emergencyAllocation, 3600.05); // 3000 flat + 500 groc + 100.05 wants
  assert.equal(ef100Plan.wantsAllowance, 12500); // 12000 base + 500 groc
  assert.ok(
    ef100Plan.emergencyBreakdown.some(
      (b) => b.kind === 'autosweep' && b.label === 'Auto-Sweep: Unspent Wants (Dec)' && b.amount === 100.05,
    ),
  );
  assert.ok(
    !ef100Plan.wantsAllowanceBreakdown.some((b) => b.label === 'Auto-Sweep: Unspent Wants (Dec)'),
  );

  // 3. wants_100: 100% of Dec unspent Wants (100.05) -> Wants, 0 -> EF
  const wants100Plan = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses: [],
    monthIncome: [janIncome],
    allExpenses,
    allIncome,
    budgetSettings: { ...baseSettings, wants_sweep_mode: 'wants_100' },
    todayYmd: '2027-01-05',
  });
  assert.equal(wants100Plan.priorMonthAutoSweep.wantsSweepMode, 'wants_100');
  assert.equal(wants100Plan.priorMonthAutoSweep.wantsLeftover, 100.05);
  assert.equal(wants100Plan.priorMonthAutoSweep.wantsToWants, 100.05);
  assert.equal(wants100Plan.priorMonthAutoSweep.wantsToEmergency, 0);
  assert.equal(wants100Plan.emergencyAllocation, 3500); // 3000 flat + 500 groc
  assert.equal(wants100Plan.wantsAllowance, 12600.05); // 12000 base + 500 groc + 100.05 wants
  assert.ok(
    !wants100Plan.emergencyBreakdown.some((b) => b.label === 'Auto-Sweep: Unspent Wants (Dec)'),
  );

  // 4. manual: skips Wants auto-sweep, while Grocery still sweeps!
  const manualPlan = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses: [],
    monthIncome: [janIncome],
    allExpenses,
    allIncome,
    budgetSettings: { ...baseSettings, wants_sweep_mode: 'manual' },
    todayYmd: '2027-01-05',
  });
  assert.equal(manualPlan.priorMonthAutoSweep.wantsSweepMode, 'manual');
  assert.equal(manualPlan.priorMonthAutoSweep.wantsLeftover, 0);
  assert.equal(manualPlan.priorMonthAutoSweep.wantsToWants, 0);
  assert.equal(manualPlan.priorMonthAutoSweep.wantsToEmergency, 0);
  assert.equal(manualPlan.priorMonthAutoSweep.groceryLeftover, 1000);
  assert.equal(manualPlan.priorMonthAutoSweep.total, 1000);
  assert.ok(!manualPlan.priorMonthAutoSweep.items.some((i) => i.kind === 'wants'));
  assert.equal(manualPlan.emergencyAllocation, 3500);
  assert.equal(manualPlan.wantsAllowance, 12500);

  // 5. Manual Close Month `wants -> emergency` transfer in prevMonth prevents double-counting!
  const partialCloseoutTransfers = [
    {
      id: 'bt-close-dec',
      transfer_date: '2026-12-31',
      from_bucket: 'wants',
      to_bucket: 'emergency',
      amount: 60.05,
    },
  ];
  const afterPartialCloseout = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses: [],
    monthIncome: [janIncome],
    allExpenses,
    allIncome,
    bucketTransfers: partialCloseoutTransfers,
    budgetSettings: { ...baseSettings, wants_sweep_mode: 'split_50_50' },
    todayYmd: '2027-01-05',
  });
  // Remaining Dec unspent Wants = 100.05 - 60.05 = 40.00 -> 20 Wants / 20 EF (ZERO double-counting!)
  assert.equal(afterPartialCloseout.priorMonthAutoSweep.wantsLeftover, 40);
  assert.equal(afterPartialCloseout.priorMonthAutoSweep.wantsToWants, 20);
  assert.equal(afterPartialCloseout.priorMonthAutoSweep.wantsToEmergency, 20);

  const fullCloseoutTransfers = [
    {
      id: 'bt-close-dec-full',
      transfer_date: '2026-12-31',
      from_bucket: 'wants',
      to_bucket: 'emergency',
      amount: 100.05,
    },
  ];
  const afterFullCloseout = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses: [],
    monthIncome: [janIncome],
    allExpenses,
    allIncome,
    bucketTransfers: fullCloseoutTransfers,
    budgetSettings: { ...baseSettings, wants_sweep_mode: 'split_50_50' },
    todayYmd: '2027-01-05',
  });
  assert.equal(afterFullCloseout.priorMonthAutoSweep.wantsLeftover, 0);
  assert.ok(!afterFullCloseout.priorMonthAutoSweep.items.some((i) => i.kind === 'wants'));

  // 6. allIncome == null safely skips Wants auto-sweep while keeping Grocery auto-sweep intact
  const nullIncomePlan = computeBudgetPlan({
    year: 2027,
    month: 1,
    monthExpenses: [],
    monthIncome: [janIncome],
    allExpenses,
    allIncome: null,
    budgetSettings: { ...baseSettings, wants_sweep_mode: 'split_50_50' },
    todayYmd: '2027-01-05',
  });
  assert.equal(nullIncomePlan.priorMonthAutoSweep.wantsLeftover, 0);
  assert.equal(nullIncomePlan.priorMonthAutoSweep.groceryLeftover, 1000);
  assert.equal(nullIncomePlan.priorMonthAutoSweep.total, 1000);
  assert.ok(!nullIncomePlan.priorMonthAutoSweep.items.some((i) => i.kind === 'wants'));

  // 7. Non-recursive single-pass check: Feb 2027 sweeps ONLY Jan's own unspent Wants (12,000), NOT Dec's swept +550.03!
  const febIncome = { id: 'i-feb', wallet_id: 'w1', amount: 20000, income_date: '2027-02-01', budget_allocation: 'budget' };
  const febPlan = computeBudgetPlan({
    year: 2027,
    month: 2,
    monthExpenses: [],
    monthIncome: [febIncome],
    allExpenses,
    allIncome: [decIncome, janIncome, febIncome],
    budgetSettings: { ...baseSettings, wants_sweep_mode: 'wants_100' },
    todayYmd: '2027-02-05',
  });
  assert.equal(febPlan.priorMonthAutoSweep.wantsLeftover, 12000);
  assert.equal(febPlan.priorMonthAutoSweep.wantsToWants, 12000);

  // 8. computeBudgetForecast still excludes prior-month auto-sweeps
  const forecast = computeBudgetForecast({
    startYear: 2027,
    startMonth: 1,
    monthsCount: 1,
    currentYear: 2027,
    currentMonth: 1,
    recurring: [
      { id: 'r-sal', type: 'income', amount: 20000, wallet_id: 'w1', frequency_type: 'monthly', day_of_month: 1, is_active: true },
    ],
    budgetSettings: { ...baseSettings, wants_sweep_mode: 'emergency_100' },
    allIncome,
    allExpenses,
  });
  assert.equal(forecast.months[0].emergencyAllocation, 3000);
  assert.equal(forecast.months[0].wantsAllowance, 12000);
});

test('v2.10: V2_10_MIGRATION_REQUIRED_ERROR references 20261224_v2_10_v2_release.sql', () => {
  assert.ok(V2_10_MIGRATION_REQUIRED_ERROR.includes('20261224_v2_10_v2_release.sql'));
});

test('v2.10: computeCategoryCapStatuses filters capped categories, uses exact centavos, and sorts over-budget -> pct desc -> name asc', () => {
  // Empty inputs
  assert.deepEqual(computeCategoryCapStatuses(), []);
  assert.deepEqual(computeCategoryCapStatuses({ expenses: [], categories: [] }), []);

  const categories = [
    { id: 'c-nocap', name: 'Uncapped', icon: 'x', monthly_cap: null },
    { id: 'c-zero', name: 'ZeroCap', icon: 'x', monthly_cap: 0 },
    { id: 'c-neg', name: 'NegCap', icon: 'x', monthly_cap: -100 },
    { id: 'c-dining', name: 'Dining', icon: 'utensils', monthly_cap: 5000 },
    { id: 'c-coffee', name: 'Coffee', icon: 'coffee', monthly_cap: 1000 },
    { id: 'c-transport', name: 'Transport', icon: 'car', monthly_cap: 2000 },
    { id: 'c-books', name: 'Books', icon: 'book', monthly_cap: 1000 },
    { id: 'c-apps', name: 'Apps', icon: 'grid', monthly_cap: 1000 },
    { id: 'c-exact', name: 'ExactCap', icon: 'check', monthly_cap: 1000 },
    { id: 'c-tinyover', name: 'TinyOver', icon: 'alert', monthly_cap: 1000 },
  ];

  const expenses = [
    // Dining: 5,500.35 / 5,000 (110%, over budget)
    { id: 'e1', category_id: 'c-dining', amount: 2500.10 },
    { id: 'e2', category_id: 'c-dining', amount: 3000.25 },
    // Soft-deleted & null expenses must be ignored
    { id: 'e-del1', category_id: 'c-dining', amount: 9999, deleted_at: '2026-12-20T00:00:00Z' },
    { id: 'e-del2', category_id: 'c-coffee', amount: 9999, is_deleted: true },
    null,
    { id: 'e-nocat', category_id: null, amount: 500 },
    // Coffee: 850 / 1,000 (85%, near limit)
    { id: 'e3', category_id: 'c-coffee', amount: 850 },
    // Transport: 1,680 / 2,000 (84%, NOT near limit)
    { id: 'e4', category_id: 'c-transport', amount: 1680 },
    // Books & Apps: both 500 / 1,000 (50%, tie-break by name ascending -> Apps before Books)
    { id: 'e5', category_id: 'c-books', amount: 500 },
    { id: 'e6', category_id: 'c-apps', amount: 500 },
    // ExactCap: 1,000 / 1,000 (100%, NOT over budget, IS near limit)
    { id: 'e7', category_id: 'c-exact', amount: 1000 },
    // TinyOver: 1,000.01 / 1,000 (rounds to 100%, IS over budget -> must sort before ExactCap)
    { id: 'e8', category_id: 'c-tinyover', amount: 1000.01 },
  ];

  const statuses = computeCategoryCapStatuses({ expenses, categories });
  assert.deepEqual(
    statuses.map((s) => s.categoryName),
    ['Dining', 'TinyOver', 'ExactCap', 'Coffee', 'Transport', 'Apps', 'Books'],
  );

  // Over budget item check (centavo-exact)
  assert.deepEqual(statuses[0], {
    categoryId: 'c-dining',
    categoryName: 'Dining',
    categoryIcon: 'utensils',
    capAmount: 5000,
    spentAmount: 5500.35,
    remainingAmount: -500.35,
    capCents: 500000,
    spentCents: 550035,
    remainingCents: -50035,
    pct: 110,
    isOverBudget: true,
    isNearLimit: false,
  });

  // Tiny over budget (1 centavo over)
  assert.equal(statuses[1].categoryName, 'TinyOver');
  assert.equal(statuses[1].remainingCents, -1);
  assert.equal(statuses[1].pct, 100);
  assert.equal(statuses[1].isOverBudget, true);
  assert.equal(statuses[1].isNearLimit, false);

  // Exact 100% cap is near limit, not over budget
  assert.equal(statuses[2].categoryName, 'ExactCap');
  assert.equal(statuses[2].remainingCents, 0);
  assert.equal(statuses[2].pct, 100);
  assert.equal(statuses[2].isOverBudget, false);
  assert.equal(statuses[2].isNearLimit, true);

  // 85% boundary is near limit
  assert.equal(statuses[3].categoryName, 'Coffee');
  assert.equal(statuses[3].pct, 85);
  assert.equal(statuses[3].isNearLimit, true);
  assert.equal(statuses[3].isOverBudget, false);

  // 84% is neither near limit nor over budget
  assert.equal(statuses[4].categoryName, 'Transport');
  assert.equal(statuses[4].pct, 84);
  assert.equal(statuses[4].isNearLimit, false);
  assert.equal(statuses[4].isOverBudget, false);
});

test('v2.10: computeNetCashPosition computes exact centavo earmarked, freeCash, and freeCashWithReceivables', () => {
  // Zero / default inputs
  const zero = computeNetCashPosition();
  assert.equal(zero.freeCash, 0);
  assert.equal(zero.freeCashCents, 0);
  assert.equal(zero.freeCashWithReceivables, 0);
  assert.equal(zero.earmarkedTotalCents, 0);

  // Positive free cash with fractional centavos (0.1 + 0.2 precision check)
  const pos = computeNetCashPosition({
    cashOnHand: 50000.30,
    emergencyFundBalance: 15000.10,
    sinkingFundsTotalSaved: 5000.20,
    unpaidCreditCardStatementsTotal: 8500.50,
    openOwedToMeTotal: 3200.75,
    openIOweTotal: 1500.00,
  });
  assert.equal(pos.cashOnHandCents, 5000030);
  assert.equal(pos.emergencyFundCents, 1500010);
  assert.equal(pos.sinkingFundsCents, 500020);
  assert.equal(pos.earmarkedTotalCents, 2000030);
  assert.equal(pos.earmarkedTotal, 20000.3);
  assert.equal(pos.unpaidCreditCardsCents, 850050);
  assert.equal(pos.iOweCents, 150000);
  assert.equal(pos.owedToMeCents, 320075);
  // freeCash = 50000.30 - 20000.30 - 8500.50 - 1500.00 = 19999.50
  assert.equal(pos.freeCashCents, 1999950);
  assert.equal(pos.freeCash, 19999.5);
  // freeCashWithReceivables = 19999.50 + 3200.75 = 23200.25
  assert.equal(pos.freeCashWithReceivablesCents, 2320025);
  assert.equal(pos.freeCashWithReceivables, 23200.25);

  // Negative free cash when liabilities + earmarked exceed cash on hand
  const neg = computeNetCashPosition({
    cashOnHand: 10000,
    emergencyFundBalance: 8000,
    sinkingFundsTotalSaved: 3000,
    unpaidCreditCardStatementsTotal: 4000,
    openOwedToMeTotal: 6000,
    openIOweTotal: 1000,
  });
  assert.equal(neg.freeCashCents, -600000);
  assert.equal(neg.freeCash, -6000);
  assert.equal(neg.freeCashWithReceivablesCents, 0);
  assert.equal(neg.freeCashWithReceivables, 0);
});

test('v2.10: formatPesoCompact and computeMonthComparisonCallouts emit strictly compact pills with zero prose', () => {
  assert.equal(formatPesoCompact(82000), '₱820');
  assert.equal(formatPesoCompact(124000), '₱1,240');
  assert.equal(formatPesoCompact(124050), '₱1,240.50');
  assert.equal(formatPesoCompact(124005), '₱1,240.05');
  assert.equal(formatPesoCompact(0), '₱0');
  assert.equal(formatPesoCompact(-82000), '-₱820');

  // Empty previous month -> hasPreviousData false, zero pills
  assert.deepEqual(
    computeMonthComparisonCallouts({
      currentExpenses: [{ id: 'e1', category_id: 'c1', amount: 1000 }],
      previousExpenses: [],
      categories: [{ id: 'c1', name: 'Dining' }],
    }),
    { hasPreviousData: false, pills: [] },
  );

  const categories = [
    { id: 'c-dining', name: 'Dining' },
    { id: 'c-bills', name: 'Bills' },
    { id: 'c-small', name: 'Snacks' },
    { id: 'c-new', name: 'Travel' },
  ];

  // Previous total: 20,500 (Dining 4,400 + Bills 7,500 + Snacks 8,600)
  // Current total:  21,290 (Dining 5,640 + Bills 7,050 + Snacks 8,600)
  // => Total +790 (+4%), Dining +1,240 (+28%), Bills -450 (-6%)
  const res = computeMonthComparisonCallouts({
    previousExpenses: [
      { id: 'p1', category_id: 'c-dining', amount: 4400 },
      { id: 'p2', category_id: 'c-bills', amount: 7500 },
      { id: 'p3', category_id: 'c-small', amount: 8600 },
    ],
    currentExpenses: [
      { id: 'n1', category_id: 'c-dining', amount: 5640 },
      { id: 'n2', category_id: 'c-bills', amount: 7050 },
      { id: 'n3', category_id: 'c-small', amount: 8600 },
    ],
    categories,
  });

  assert.equal(res.hasPreviousData, true);
  assert.equal(res.pills.length, 3);
  assert.deepEqual(res.pills[0], {
    kind: 'total',
    label: 'Total',
    deltaAmount: 790,
    deltaCents: 79000,
    pctChange: 4,
    direction: 'up',
    shortText: 'Total +₱790 (+4%)',
  });
  assert.deepEqual(res.pills[1], {
    kind: 'increase',
    label: 'Dining',
    deltaAmount: 1240,
    deltaCents: 124000,
    pctChange: 28,
    direction: 'up',
    shortText: 'Dining +₱1,240 (+28%)',
  });
  assert.deepEqual(res.pills[2], {
    kind: 'decrease',
    label: 'Bills',
    deltaAmount: -450,
    deltaCents: -45000,
    pctChange: -6,
    direction: 'down',
    shortText: 'Bills -₱450 (-6%)',
  });

  // Flat total (0 delta) + brand-new category with null pctChange (no parenthetical %)
  const flatRes = computeMonthComparisonCallouts({
    previousExpenses: [
      { id: 'p1', category_id: 'c-bills', amount: 500 },
      { id: 'p2', category_id: 'c-small', amount: 50 },
    ],
    currentExpenses: [
      { id: 'n1', category_id: 'c-new', amount: 500 },
      { id: 'n2', category_id: 'c-small', amount: 50 },
    ],
    categories,
  });
  assert.equal(flatRes.pills[0].direction, 'flat');
  assert.equal(flatRes.pills[0].shortText, 'Total ₱0 (0%)');
  assert.equal(flatRes.pills[1].kind, 'increase');
  assert.equal(flatRes.pills[1].pctChange, null);
  assert.equal(flatRes.pills[1].shortText, 'Travel +₱500');
  assert.equal(flatRes.pills[2].kind, 'decrease');
  assert.equal(flatRes.pills[2].shortText, 'Bills -₱500 (-100%)');

  // Verify strict no-prose invariant: shortText never ends with period or contains prose words
  for (const pill of [...res.pills, ...flatRes.pills]) {
    assert.ok(!pill.shortText.includes('. '), `Unexpected sentence in "${pill.shortText}"`);
    assert.ok(pill.shortText.split(/\s+/).length <= 4, `Too verbose: "${pill.shortText}"`);
  }

  // Category deltas below ₱100 (10000 cents) are omitted
  const tinyDelta = computeMonthComparisonCallouts({
    previousExpenses: [{ id: 'p1', category_id: 'c-small', amount: 500 }],
    currentExpenses: [{ id: 'n1', category_id: 'c-small', amount: 599.99 }],
    categories,
  });
  assert.equal(tinyDelta.pills.length, 1);
  assert.equal(tinyDelta.pills[0].kind, 'total');
  assert.equal(tinyDelta.pills[0].shortText, 'Total +₱99.99 (+20%)');
});

test('v2.10: computeUpcomingBillReminders distinguishes i_owe vs owed_to_me while preserving legacy rows without direction', () => {
  const debts = [
    {
      id: 'd-iowe',
      borrower_name: 'Carlos',
      direction: 'i_owe',
      amount: 2500,
      paid_amount: 500,
      status: 'partial',
      due_date: '2026-12-22',
    },
    {
      id: 'd-owed',
      borrower_name: 'Ana',
      direction: 'owed_to_me',
      amount: 1200,
      paid_amount: 0,
      status: 'open',
      due_date: '2026-12-23',
    },
    {
      id: 'd-legacy',
      borrower_name: 'LegacyFriend',
      amount: 800,
      paid_amount: 0,
      status: 'open',
      due_date: '2026-12-21',
    },
  ];

  const reminders = computeUpcomingBillReminders({
    debts,
    todayYmd: '2026-12-21',
    leadDays: 3,
  });
  const debtReminders = reminders.filter((r) => r.kind === 'debt_due');
  assert.equal(debtReminders.length, 3);

  // Legacy row has no direction/subtitle/badge and keeps exact legacy title
  assert.deepEqual(debtReminders[0], {
    id: 'debt:d-legacy:2026-12-21',
    kind: 'debt_due',
    title: 'LegacyFriend',
    amount: 800,
    dueDateYmd: '2026-12-21',
    daysUntilDue: 0,
    isOverdue: false,
    debtId: 'd-legacy',
  });

  // i_owe row clearly says You owe
  assert.deepEqual(debtReminders[1], {
    id: 'debt:d-iowe:2026-12-22',
    kind: 'debt_due',
    title: 'You owe Carlos',
    subtitle: 'You owe',
    badge: 'You owe',
    direction: 'i_owe',
    amount: 2000,
    dueDateYmd: '2026-12-22',
    daysUntilDue: 1,
    isOverdue: false,
    debtId: 'd-iowe',
  });

  // owed_to_me row clearly says Owed to you
  assert.deepEqual(debtReminders[2], {
    id: 'debt:d-owed:2026-12-23',
    kind: 'debt_due',
    title: 'Ana (Owed to you)',
    subtitle: 'Owed to you',
    badge: 'Owed to you',
    direction: 'owed_to_me',
    amount: 1200,
    dueDateYmd: '2026-12-23',
    daysUntilDue: 2,
    isOverdue: false,
    debtId: 'd-owed',
  });
});
