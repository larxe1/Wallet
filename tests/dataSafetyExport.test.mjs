import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {
  BACKUP_SCHEMA_VERSION,
  buildFullBackupJson,
  buildTransactionsCsv,
  sanitizeCsvCell,
  validateBackupJson,
} from '../src/utils/dataSafetyExport.js';
import { buildAllocationSplitsPayload } from '../src/utils/budgetMath.js';
import { fetchAllPages } from '../src/utils/supabasePagination.js';

test('sanitizeCsvCell blocks spreadsheet formula injection and applies RFC 4180 escaping', () => {
  assert.equal(sanitizeCsvCell('=SUM(A1:A5)'), "'=SUM(A1:A5)");
  assert.equal(sanitizeCsvCell('+cmd|calc'), "'+cmd|calc");
  assert.equal(sanitizeCsvCell('-2+3'), "'-2+3");
  assert.equal(sanitizeCsvCell('@SUM(1+1)'), "'@SUM(1+1)");
  assert.equal(sanitizeCsvCell('\t=1+1'), "'\t=1+1");
  assert.equal(sanitizeCsvCell('\r=1+1'), "\"'\r=1+1\"");
  assert.equal(sanitizeCsvCell('   =HYPERLINK("http://evil")'), "\"'   =HYPERLINK(\"\"http://evil\"\")\"");
  assert.equal(sanitizeCsvCell('=1,2'), "\"'=1,2\"");
  assert.equal(sanitizeCsvCell('Lunch, "Special"\nSet'), '"Lunch, ""Special""\nSet"');

  // Safe values remain unprefixed
  assert.equal(sanitizeCsvCell('Grocery Run'), 'Grocery Run');
  assert.equal(sanitizeCsvCell('2026-12-06'), '2026-12-06');
  assert.equal(sanitizeCsvCell(1250.5), '1250.5');
  assert.equal(sanitizeCsvCell(null), '');
  assert.equal(sanitizeCsvCell(undefined), '');
});

test('buildTransactionsCsv exports sorted expenses and income with formula-injection protection', () => {
  const csv = buildTransactionsCsv({
    expenses: [
      {
        id: 'e1',
        expense_date: '2026-12-05',
        description: '=CMD("evil"), coffee',
        category_id: 'c1',
        payment_method_id: 'pm1',
        wallet_id: 'w1',
        amount: 185.5,
        expense_class: 'non_essential',
        is_recurring: false,
        use_emergency_fund: false,
        installment_index: 1,
        installment_total: 3,
      },
    ],
    income: [
      {
        id: 'i1',
        income_date: '2026-12-06',
        description: '+Bonus Pay',
        wallet_id: 'w1',
        amount: 25000,
        budget_allocation: 'split',
        recurring_id: null,
      },
    ],
    categories: [{ id: 'c1', name: 'Restaurant' }],
    paymentMethods: [{ id: 'pm1', label: 'RCBC Credit Card' }],
    wallets: [{ id: 'w1', name: 'My Wallet' }],
  });

  const lines = csv.split('\r\n');
  assert.equal(lines.length, 3);
  assert.equal(
    lines[0],
    'Date,Type,Description,Category,Payment Method,Wallet,Amount,Allocation / Class,Recurring,Emergency Fund,Installment',
  );
  // Income on 2026-12-06 sorts before Expense on 2026-12-05
  assert.equal(lines[1], "2026-12-06,income,'+Bonus Pay,,,My Wallet,25000.00,split,No,No,");
  assert.equal(
    lines[2],
    '2026-12-05,expense,"\'=CMD(""evil""), coffee",Restaurant,RCBC Credit Card,My Wallet,185.50,non_essential,No,No,1/3',
  );
});

test('buildFullBackupJson and validateBackupJson round-trip cleanly and catch invalid payloads', () => {
  const jsonText = buildFullBackupJson({
    exportedAt: '2026-12-06T12:00:00.000Z',
    appVersion: '2.5.0',
    wallets: [{ id: 'w1', name: 'My Wallet' }],
    categories: [{ id: 'c1', name: 'Grocery' }],
    paymentMethods: [{ id: 'pm1', label: 'RCBC', type: 'credit', statement_cutoff_day: 8 }],
    expenses: [{ id: 'e1', amount: 500, expense_date: '2026-12-06' }],
    income: [{ id: 'i1', amount: 10000, income_date: '2026-12-01' }],
    recurring: [{ id: 'r1', type: 'expense', amount: 12000 }],
    budgetSettings: { emergency_mode: 'percent', emergency_value: 20, utilities_budget: 3000 },
    sinkingFunds: [{ id: 'sf1', name: 'Insurance', target_amount: 12000 }],
    variableBillMonths: [{ id: 'vbm1', recurring_id: 'r1', year: 2026, month: 12, is_settled: true }],
    bucketTransfers: [{ id: 'bt1', from_bucket: 'monthly_ef_plan', to_bucket: 'emergency', amount: 2000 }],
  });

  const validRes = validateBackupJson(jsonText);
  assert.equal(validRes.valid, true);
  assert.deepEqual(validRes.errors, []);
  assert.deepEqual(validRes.warnings, []);
  assert.equal(validRes.summary.schemaVersion, BACKUP_SCHEMA_VERSION);
  assert.equal(validRes.summary.appVersion, '2.5.0');
  assert.equal(validRes.summary.hasBudgetSettings, true);
  assert.equal(validRes.summary.counts.expenses, 1);
  assert.equal(validRes.summary.counts.bucket_transfers, 1);
  assert.equal(validRes.summary.totalRecords, 9);

  // Invalid JSON syntax
  const badSyntax = validateBackupJson('{not-json');
  assert.equal(badSyntax.valid, false);
  assert.ok(badSyntax.errors[0].includes('Invalid JSON'));

  // Missing required collections
  const missingCollections = validateBackupJson(JSON.stringify({ schema_version: '2.5.0', data: { wallets: [] } }));
  assert.equal(missingCollections.valid, false);
  assert.ok(missingCollections.errors.some((e) => e.includes('data.expenses')));

  // Malformed expense row
  const badRow = validateBackupJson(
    JSON.stringify({
      schema_version: '2.5.0',
      data: {
        wallets: [],
        categories: [],
        payment_methods: [],
        expenses: [{ id: 'bad', amount: 'NaN-nope' }],
        income: [],
      },
    }),
  );
  assert.equal(badRow.valid, false);
  assert.ok(badRow.errors.some((e) => e.includes('Malformed expense row')));

  // Count mismatch produces warning while staying valid
  const parsedObj = JSON.parse(jsonText);
  parsedObj.counts.expenses = 99;
  const mismatch = validateBackupJson(parsedObj);
  assert.equal(mismatch.valid, true);
  assert.equal(mismatch.warnings.length, 1);
  assert.ok(mismatch.warnings[0].includes('Count mismatch for "expenses"'));
});

test('utilities split preservation in buildAllocationSplitsPayload and useIncome.js', () => {
  // Amount-capped split preserves utilities cleanly
  const capped = buildAllocationSplitsPayload(
    { wants: 1000, grocery: 1500, utilities: 2000, emergency: 500, sinking: 0, next_month: 0 },
    5000,
  );
  assert.equal(capped.wants, 1000);
  assert.equal(capped.grocery, 1500);
  assert.equal(capped.utilities, 2000);
  assert.equal(capped.emergency, 500);

  // Clamping order respects wants -> grocery -> utilities -> emergency
  const clamped = buildAllocationSplitsPayload(
    { wants: 1000, grocery: 1000, utilities: 1500, emergency: 1000 },
    3000,
  );
  assert.equal(clamped.wants, 1000);
  assert.equal(clamped.grocery, 1000);
  assert.equal(clamped.utilities, 1000);
  assert.equal(clamped.emergency, 0);

  // Uncapped (amountRef = null) preserves utilities cleanly
  const uncapped = buildAllocationSplitsPayload({ utilities: 3250.75, wants: 500 }, null);
  assert.equal(uncapped.utilities, 3250.75);
  assert.equal(uncapped.wants, 500);

  // Verify useIncome.js includes utilities: norm.utilities in both split normalization branches
  const useIncomeSrc = fs.readFileSync(new URL('../src/hooks/useIncome.js', import.meta.url), 'utf8');
  const utilityMatches = useIncomeSrc.match(/utilities:\s*norm\.utilities/g) || [];
  assert.ok(
    utilityMatches.length >= 2,
    `Expected utilities: norm.utilities in both branches of useIncome.js, found ${utilityMatches.length}`,
  );
});

test('fetchAllPages paginates across multiple pages, handles exact boundary, and propagates errors', async () => {
  const dataset = Array.from({ length: 25 }, (_, i) => ({ id: i + 1 }));
  const calls = [];

  const res = await fetchAllPages(() => ({
    range(from, to) {
      calls.push([from, to]);
      return Promise.resolve({ data: dataset.slice(from, to + 1), error: null });
    },
  }), 10);

  assert.equal(res.error, null);
  assert.equal(res.data.length, 25);
  assert.deepEqual(calls, [
    [0, 9],
    [10, 19],
    [20, 29],
  ]);

  // Exact multiple of pageSize terminates cleanly after empty final page
  const exactDataset = Array.from({ length: 20 }, (_, i) => ({ id: i + 1 }));
  const exactCalls = [];
  const exactRes = await fetchAllPages(() => ({
    range(from, to) {
      exactCalls.push([from, to]);
      return Promise.resolve({ data: exactDataset.slice(from, to + 1), error: null });
    },
  }), 10);
  assert.equal(exactRes.error, null);
  assert.equal(exactRes.data.length, 20);
  assert.deepEqual(exactCalls, [
    [0, 9],
    [10, 19],
    [20, 29],
  ]);

  // Error propagation halts pagination immediately
  const errRes = await fetchAllPages(() => ({
    range(from) {
      if (from === 10) {
        return Promise.resolve({ data: null, error: { message: 'Network timeout' } });
      }
      return Promise.resolve({ data: Array.from({ length: 10 }, (_, i) => ({ id: i })), error: null });
    },
  }), 10);
  assert.equal(errRes.data, null);
  assert.equal(errRes.error.message, 'Network timeout');
});

test('buildFullBackupJson and validateBackupJson round-trip debts and debt_payments cleanly', () => {
  const jsonText = buildFullBackupJson({
    exportedAt: '2026-12-13T12:00:00.000Z',
    appVersion: '2.8.0',
    wallets: [{ id: 'w1', name: 'My Wallet' }],
    categories: [{ id: 'c1', name: 'Grocery' }],
    paymentMethods: [{ id: 'pm1', label: 'Cash', type: 'cash' }],
    expenses: [{ id: 'e1', amount: 250, expense_date: '2026-12-13' }],
    income: [{ id: 'i1', amount: 5000, income_date: '2026-12-13' }],
    debts: [
      { id: 'd1', borrower_name: 'Juan', amount: 3000, paid_amount: 1000, status: 'partial' },
    ],
    debtPayments: [
      { id: 'dp1', debt_id: 'd1', amount: 1000, paid_date: '2026-12-13', track_as_income: false },
    ],
  });

  const res = validateBackupJson(jsonText);
  assert.equal(res.valid, true);
  assert.deepEqual(res.errors, []);
  assert.deepEqual(res.warnings, []);
  assert.equal(res.summary.counts.debts, 1);
  assert.equal(res.summary.counts.debt_payments, 1);
  assert.equal(res.summary.counts.category_keyword_stats, 0);
  assert.equal(res.summary.totalRecords, 7);
});

test('buildFullBackupJson and validateBackupJson round-trip category_keyword_stats and remain backward compatible', () => {
  const jsonText = buildFullBackupJson({
    exportedAt: '2026-12-21T12:00:00.000Z',
    appVersion: '1.8.0',
    wallets: [{ id: 'w1', name: 'My Wallet' }],
    categories: [{ id: 'c1', name: 'Grocery' }],
    paymentMethods: [{ id: 'pm1', label: 'Cash', type: 'cash' }],
    expenses: [],
    income: [],
    categoryKeywordStats: [
      { keyword: 'savemore', category_id: 'c1', hit_count: 5 },
      { keyword: 'puregold', category_id: 'c1', hit_count: 3 },
    ],
  });

  const res = validateBackupJson(jsonText);
  assert.equal(res.valid, true);
  assert.deepEqual(res.errors, []);
  assert.deepEqual(res.warnings, []);
  assert.equal(res.summary.counts.category_keyword_stats, 2);
  assert.equal(res.summary.totalRecords, 5);
  assert.equal(res.parsed.data.category_keyword_stats.length, 2);

  // Older backup missing category_keyword_stats stays valid with count 0
  const legacyObj = JSON.parse(jsonText);
  delete legacyObj.data.category_keyword_stats;
  delete legacyObj.counts.category_keyword_stats;
  const legacyRes = validateBackupJson(legacyObj);
  assert.equal(legacyRes.valid, true);
  assert.deepEqual(legacyRes.errors, []);
  assert.equal(legacyRes.summary.counts.category_keyword_stats, 0);
  assert.equal(legacyRes.summary.totalRecords, 3);

  // Non-array category_keyword_stats fails validation cleanly
  const badObj = JSON.parse(jsonText);
  badObj.data.category_keyword_stats = { bad: true };
  const badRes = validateBackupJson(badObj);
  assert.equal(badRes.valid, false);
  assert.ok(badRes.errors.some((e) => e.includes('category_keyword_stats')));
});
