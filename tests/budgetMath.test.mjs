import test from 'node:test';
import assert from 'node:assert/strict';
import {
  computeBudgetPlan,
  computeCashOnHand,
  computeNextRecurringDate,
  computeTodaySpent,
  DEFAULT_BUDGET_SETTINGS,
  defaultExpenseClassForCategory,
  fromCents,
  getRecurringOccurrencesInMonth,
  isEssentialExpense,
  isGroceryBudgetExpense,
  isGroceryCategory,
  isLinkedRecurringExpense,
  isSchemaMissingError,
  matchesRecurringExpenseRow,
  matchesRecurringIncomeRow,
  monthsInclusive,
  projectRecurringForMonth,
  resolveExpenseClass,
  toCents,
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
