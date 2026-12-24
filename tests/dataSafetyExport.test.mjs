import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {
  BACKUP_SCHEMA_VERSION,
  buildFullBackupJson,
  buildTransactionsCsv,
  detectStatementDuplicates,
  parseStatementCsv,
  planBackupRestore,
  RESTORE_INSERT_ORDER,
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

test('v2.10: BACKUP_SCHEMA_VERSION 2.6.0 supports expense_templates and remains backward compatible with v2.5.0', () => {
  assert.equal(BACKUP_SCHEMA_VERSION, '2.6.0');

  const jsonText = buildFullBackupJson({
    exportedAt: '2026-12-24T12:00:00.000Z',
    appVersion: '2.0.0',
    wallets: [{ id: 'w1', name: 'Main' }],
    categories: [{ id: 'c1', name: 'Coffee', monthly_cap: 1500 }],
    paymentMethods: [{ id: 'pm1', label: 'GCash', type: 'cash' }],
    expenses: [{ id: 'e1', amount: 150, expense_date: '2026-12-24' }],
    income: [],
    expenseTemplates: [
      { id: 't1', name: 'Morning Coffee', amount: 150, category_id: 'c1', payment_method_id: 'pm1', expense_class: 'non_essential', sort_order: 0 },
      { id: 't2', name: 'Commute', amount: 65, category_id: null, payment_method_id: 'pm1', expense_class: 'essential', sort_order: 1 },
    ],
  });

  const res = validateBackupJson(jsonText);
  assert.equal(res.valid, true);
  assert.deepEqual(res.errors, []);
  assert.deepEqual(res.warnings, []);
  assert.equal(res.summary.schemaVersion, '2.6.0');
  assert.equal(res.summary.counts.expense_templates, 2);
  assert.equal(res.summary.totalRecords, 6);

  // Backward compatibility: v2.5.0 backup missing expense_templates stays valid
  const legacyV25 = JSON.parse(jsonText);
  legacyV25.schema_version = '2.5.0';
  delete legacyV25.data.expense_templates;
  delete legacyV25.counts.expense_templates;
  const legacyRes = validateBackupJson(legacyV25);
  assert.equal(legacyRes.valid, true);
  assert.equal(legacyRes.summary.counts.expense_templates, 0);
  assert.equal(legacyRes.summary.totalRecords, 4);

  // Non-array expense_templates fails validation
  const badTemplates = JSON.parse(jsonText);
  badTemplates.data.expense_templates = 'not-an-array';
  const badRes = validateBackupJson(badTemplates);
  assert.equal(badRes.valid, false);
  assert.ok(badRes.errors.some((e) => e.includes('expense_templates')));
});

test('v2.10: planBackupRestore handles merge vs replace, strips joined sub-objects, stamps user_id, and handles budget_settings', () => {
  assert.deepEqual(RESTORE_INSERT_ORDER, [
    'wallets',
    'categories',
    'payment_methods',
    'sinking_funds',
    'budget_settings',
    'recurring_transactions',
    'variable_bill_months',
    'expenses',
    'income',
    'bucket_transfers',
    'debts',
    'debt_payments',
    'category_keyword_stats',
    'expense_templates',
  ]);

  const parsedBackup = {
    schema_version: '2.6.0',
    data: {
      wallets: [
        { id: 'w1', name: 'Main', user_id: 'old-user' },
        { id: 'w2', name: 'Savings', user_id: 'old-user' },
      ],
      categories: [{ id: 'c1', name: 'Dining', monthly_cap: 5000 }],
      payment_methods: [{ id: 'pm1', label: 'Cash' }],
      sinking_funds: [],
      budget_settings: { id: 'bs1', emergency_value: 20, user_id: 'old-user' },
      recurring_transactions: [],
      variable_bill_months: [],
      expenses: [
        {
          id: 'e1',
          amount: 250,
          expense_date: '2026-12-20',
          categories: { name: 'Dining' },
          payment_methods: { label: 'Cash' },
          wallets: { name: 'Main' },
        },
        {
          id: 'e2',
          amount: 500,
          expense_date: '2026-12-21',
          categories: { name: 'Dining' },
        },
      ],
      income: [{ id: 'i1', amount: 25000, income_date: '2026-12-01', wallets: { name: 'Main' } }],
      bucket_transfers: [],
      debts: [{ id: 'd1', borrower_name: 'Juan', direction: 'i_owe', amount: 1000 }],
      debt_payments: [{ id: 'dp1', debt_id: 'd1', amount: 500 }],
      category_keyword_stats: [{ keyword_type: 'token', keyword: 'coffee', category_id: 'c1', hit_count: 3 }],
      expense_templates: [{ id: 't1', name: 'Coffee', amount: 150 }],
    },
  };

  // 1. Merge mode: skips existing IDs, stamps new userId, strips joined sub-objects
  const mergePlan = planBackupRestore({
    parsedBackup,
    existingIdsByTable: {
      wallets: ['w1'],
      expenses: new Set(['e1']),
    },
    mode: 'merge',
    userId: 'new-user-123',
  });

  assert.equal(mergePlan.mode, 'merge');
  assert.deepEqual(mergePlan.deleteOrder, []);
  assert.deepEqual(mergePlan.insertOrder, RESTORE_INSERT_ORDER);
  assert.equal(mergePlan.tables.wallets.toInsert.length, 1);
  assert.equal(mergePlan.tables.wallets.toInsert[0].id, 'w2');
  assert.equal(mergePlan.tables.wallets.toInsert[0].user_id, 'new-user-123');
  assert.equal(mergePlan.tables.wallets.skippedCount, 1);

  assert.equal(mergePlan.tables.expenses.toInsert.length, 1);
  assert.equal(mergePlan.tables.expenses.skippedCount, 1);
  assert.equal(mergePlan.tables.expenses.toInsert[0].id, 'e2');
  assert.equal('categories' in mergePlan.tables.expenses.toInsert[0], false);
  assert.equal(mergePlan.tables.expenses.toInsert[0].user_id, 'new-user-123');

  // budget_settings single object normalized to array of 1
  assert.equal(mergePlan.tables.budget_settings.toInsert.length, 1);
  assert.equal(mergePlan.tables.budget_settings.toInsert[0].user_id, 'new-user-123');

  // expense_templates included
  assert.equal(mergePlan.tables.expense_templates.toInsert.length, 1);
  assert.equal(mergePlan.tables.expense_templates.toInsert[0].user_id, 'new-user-123');

  assert.equal(mergePlan.totalSkipped, 2);
  assert.equal(mergePlan.totalToInsert, 10);

  // 2. Replace mode: deleteOrder is reversed insertOrder excluding budget_settings; inserts ALL rows
  const replacePlan = planBackupRestore({
    parsedBackup,
    existingIdsByTable: { wallets: ['w1'], expenses: ['e1'] },
    mode: 'replace',
    userId: 'new-user-123',
  });

  assert.equal(replacePlan.mode, 'replace');
  assert.equal(replacePlan.deleteOrder.includes('budget_settings'), false);
  assert.equal(replacePlan.deleteOrder[0], 'expense_templates');
  assert.equal(replacePlan.deleteOrder[replacePlan.deleteOrder.length - 1], 'wallets');
  assert.equal(replacePlan.totalSkipped, 0);
  assert.equal(replacePlan.totalToInsert, 12);
  // Joined sub-objects stripped on e1 too
  const stagedE1 = replacePlan.tables.expenses.toInsert.find((r) => r.id === 'e1');
  assert.equal('categories' in stagedE1, false);
  assert.equal('payment_methods' in stagedE1, false);
  assert.equal('wallets' in stagedE1, false);

  // Null budget_settings produces empty toInsert array
  const nullSettingsPlan = planBackupRestore({
    parsedBackup: { data: { budget_settings: null } },
    mode: 'merge',
  });
  assert.deepEqual(nullSettingsPlan.tables.budget_settings.toInsert, []);
});

test('v2.10: parseStatementCsv handles RFC 4180 quotes/BOM/newlines, multi-format dates, PHP/accounting amounts, and debit/credit columns', () => {
  // Empty input
  const emptyRes = parseStatementCsv('   ');
  assert.equal(emptyRes.rows.length, 0);
  assert.ok(emptyRes.errors.length > 0);

  // 1. BOM + quoted commas/newlines + escaped "" quotes + CRLF + accounting negatives + date formats
  const csv1 =
    '\uFEFFDate,Description,Amount,Type,Category,Payment Method\r\n' +
    '2026-12-01,"Coffee, ""Special""\nIced","₱1,250.50",expense,Dining,BDO Visa\r\n' +
    '12/24/2026,Grab Ride,"(PHP 340.75)",,Transport,GCash\r\n' +
    '"Dec 15, 2026",Freelance Payout,"PHP 25,000.00",income,,BPI\r\n' +
    '2026-02-30,Bad Calendar Date,100.00,expense,,\r\n' +
    '2026-12-05,Bad Amount,N/A,expense,,\r\n';

  const res1 = parseStatementCsv(csv1);
  assert.deepEqual(res1.errors, []);
  assert.equal(res1.columnMap.date, 0);
  assert.equal(res1.columnMap.description, 1);
  assert.equal(res1.columnMap.amount, 2);
  assert.equal(res1.columnMap.type, 3);
  assert.equal(res1.columnMap.category, 4);
  assert.equal(res1.columnMap.paymentMethod, 5);
  assert.equal(res1.rows.length, 5);

  assert.equal(res1.rows[0].date, '2026-12-01');
  assert.equal(res1.rows[0].description, 'Coffee, "Special"\nIced');
  assert.equal(res1.rows[0].amount, 1250.5);
  assert.equal(res1.rows[0].amountCents, 125050);
  assert.equal(res1.rows[0].type, 'expense');
  assert.equal(res1.rows[0].categoryName, 'Dining');
  assert.equal(res1.rows[0].paymentMethodLabel, 'BDO Visa');
  assert.equal(res1.rows[0].error, null);

  assert.equal(res1.rows[1].date, '2026-12-24');
  assert.equal(res1.rows[1].amount, 340.75);
  assert.equal(res1.rows[1].amountCents, 34075);
  assert.equal(res1.rows[1].type, 'expense');
  assert.equal(res1.rows[1].error, null);

  assert.equal(res1.rows[2].date, '2026-12-15');
  assert.equal(res1.rows[2].amount, 25000);
  assert.equal(res1.rows[2].amountCents, 2500000);
  assert.equal(res1.rows[2].type, 'income');
  assert.equal(res1.rows[2].error, null);

  // Invalid date & invalid amount flagged per-row
  assert.ok(res1.rows[3].error && res1.rows[3].error.includes('date'));
  assert.ok(res1.rows[4].error && res1.rows[4].error.includes('amount'));

  // 2. DD/MM/YYYY bank statement with Debit/Credit columns (including file-level disambiguation)
  const csv2 = [
    'Transaction Date,Particulars,Debit,Credit',
    '25/12/2026,SM Supermarket,"PHP1,890.25",',
    '05/12/2026,Payroll Deposit,,"₱42,500.00"',
    '06/12/2026,Both Filled,100,200',
  ].join('\n');

  const res2 = parseStatementCsv(csv2);
  assert.deepEqual(res2.errors, []);
  assert.equal(res2.rows.length, 3);
  assert.equal(res2.rows[0].date, '2026-12-25');
  assert.equal(res2.rows[0].type, 'expense');
  assert.equal(res2.rows[0].amountCents, 189025);
  // Ambiguous 05/12/2026 follows file-level DD/MM/YYYY detected from 25/12/2026
  assert.equal(res2.rows[1].date, '2026-12-05');
  assert.equal(res2.rows[1].type, 'income');
  assert.equal(res2.rows[1].amountCents, 4250000);
  // Both debit and credit populated produces row error
  assert.ok(res2.rows[2].error);
});

test('v2.10: detectStatementDuplicates matches (date, amountCents, normalizedDescription) and sets selected flag', () => {
  const parsedRows = [
    { rowIndex: 1, date: '2026-12-20', description: '  Jollibee   BGC  ', amount: 245.5, amountCents: 24550, type: 'expense', error: null },
    { rowIndex: 2, date: '2026-12-20', description: 'Jollibee BGC', amount: 250, amountCents: 25000, type: 'expense', error: null },
    { rowIndex: 3, date: '2026-12-15', description: 'Monthly   Salary', amount: 30000, amountCents: 3000000, type: 'income', error: null },
    { rowIndex: 4, date: '2026-12-16', description: 'Bonus', amount: 5000, amountCents: 500000, type: 'income', error: null },
    { rowIndex: 5, date: null, description: 'Broken', amount: 0, amountCents: 0, type: 'expense', error: 'Invalid or missing date.' },
  ];

  const existingExpenses = [
    { id: 'exp-1', expense_date: '2026-12-20', amount: 245.5, description: 'jollibee bgc' },
    { id: 'exp-del', expense_date: '2026-12-20', amount: 250, description: 'jollibee bgc', deleted_at: '2026-12-21T00:00:00Z' },
  ];
  const existingIncome = [
    { id: 'inc-1', income_date: '2026-12-15', amount: 30000, description: 'monthly salary' },
  ];

  const marked = detectStatementDuplicates({ parsedRows, existingExpenses, existingIncome });

  // Row 1: duplicate expense -> deselected
  assert.equal(marked[0].isDuplicate, true);
  assert.equal(marked[0].matchedId, 'exp-1');
  assert.equal(marked[0].selected, false);

  // Row 2: different amount (and matching soft-deleted expense ignored) -> not duplicate, selected
  assert.equal(marked[1].isDuplicate, false);
  assert.equal(marked[1].matchedId, null);
  assert.equal(marked[1].selected, true);

  // Row 3: duplicate income -> deselected
  assert.equal(marked[2].isDuplicate, true);
  assert.equal(marked[2].matchedId, 'inc-1');
  assert.equal(marked[2].selected, false);

  // Row 4: new income -> selected
  assert.equal(marked[3].isDuplicate, false);
  assert.equal(marked[3].matchedId, null);
  assert.equal(marked[3].selected, true);

  // Row 5: errored row -> never selected
  assert.equal(marked[4].isDuplicate, false);
  assert.equal(marked[4].matchedId, null);
  assert.equal(marked[4].selected, false);
});
