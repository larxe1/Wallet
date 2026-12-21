import { fromCents, toCents } from './budgetMath.js';

export const BACKUP_SCHEMA_VERSION = '2.5.0';

const FORMULA_INJECTION_RE = /^[\t\r=+\-@]|^\s+[=+\-@]/;
const CSV_NEEDS_QUOTE_RE = /[",\r\n]/;

const REQUIRED_BACKUP_COLLECTIONS = [
  'wallets',
  'categories',
  'payment_methods',
  'expenses',
  'income',
];

const OPTIONAL_BACKUP_COLLECTIONS = [
  'recurring_transactions',
  'sinking_funds',
  'variable_bill_months',
  'bucket_transfers',
  'debts',
  'debt_payments',
  'category_keyword_stats',
];

/**
 * Neutralizes spreadsheet CSV formula injection (=, +, -, @, \t, \r, including after leading spaces)
 * and applies RFC 4180 double-quote escaping.
 */
export function sanitizeCsvCell(value) {
  if (value === null || value === undefined) return '';
  let str = String(value);

  if (FORMULA_INJECTION_RE.test(str)) {
    str = `'${str}`;
  }

  if (CSV_NEEDS_QUOTE_RE.test(str)) {
    return `"${str.replace(/"/g, '""')}"`;
  }

  return str;
}

function formatAmountFixed(amount) {
  return fromCents(toCents(amount)).toFixed(2);
}

/**
 * Builds an RFC 4180 CSV export combining expenses and income, sanitized against formula injection.
 */
export function buildTransactionsCsv({
  expenses = [],
  income = [],
  categories = [],
  paymentMethods = [],
  wallets = [],
} = {}) {
  const categoryMap = new Map(
    (categories || []).map((c) => [c.id, c.name || '']),
  );
  const paymentMethodMap = new Map(
    (paymentMethods || []).map((pm) => [pm.id, pm.label || '']),
  );
  const walletMap = new Map(
    (wallets || []).map((w) => [w.id, w.name || '']),
  );

  const rows = [];

  for (const exp of expenses || []) {
    if (!exp) continue;
    const date = String(exp.expense_date || '').slice(0, 10);
    const categoryName =
      exp.categories?.name ??
      exp.categoryName ??
      (exp.category_id ? categoryMap.get(exp.category_id) : '') ??
      '';
    const paymentMethodLabel =
      exp.payment_methods?.label ??
      exp.paymentMethodLabel ??
      (exp.payment_method_id ? paymentMethodMap.get(exp.payment_method_id) : '') ??
      '';
    const walletName =
      exp.wallets?.name ??
      exp.walletName ??
      (exp.wallet_id ? walletMap.get(exp.wallet_id) : '') ??
      '';
    const installmentLabel =
      exp.installment_index && exp.installment_total
        ? `${exp.installment_index}/${exp.installment_total}`
        : '';

    rows.push({
      sortDate: date,
      sortType: 'expense',
      sortId: String(exp.id || ''),
      cells: [
        date,
        'expense',
        exp.description || '',
        categoryName,
        paymentMethodLabel,
        walletName,
        formatAmountFixed(exp.amount),
        exp.expense_class || '',
        exp.is_recurring || exp.recurring_id ? 'Yes' : 'No',
        exp.use_emergency_fund ? 'Yes' : 'No',
        installmentLabel,
      ],
    });
  }

  for (const inc of income || []) {
    if (!inc) continue;
    const date = String(inc.income_date || '').slice(0, 10);
    const walletName =
      inc.wallets?.name ??
      inc.walletName ??
      (inc.wallet_id ? walletMap.get(inc.wallet_id) : '') ??
      '';

    rows.push({
      sortDate: date,
      sortType: 'income',
      sortId: String(inc.id || ''),
      cells: [
        date,
        'income',
        inc.description || '',
        '',
        '',
        walletName,
        formatAmountFixed(inc.amount),
        inc.budget_allocation || 'exclude',
        inc.recurring_id ? 'Yes' : 'No',
        'No',
        '',
      ],
    });
  }

  rows.sort((a, b) => {
    if (b.sortDate !== a.sortDate) return b.sortDate.localeCompare(a.sortDate);
    if (a.sortType !== b.sortType) return a.sortType.localeCompare(b.sortType);
    return a.sortId.localeCompare(b.sortId);
  });

  const headers = [
    'Date',
    'Type',
    'Description',
    'Category',
    'Payment Method',
    'Wallet',
    'Amount',
    'Allocation / Class',
    'Recurring',
    'Emergency Fund',
    'Installment',
  ];

  const lines = [
    headers.map(sanitizeCsvCell).join(','),
    ...rows.map((r) => r.cells.map(sanitizeCsvCell).join(',')),
  ];

  return lines.join('\r\n');
}

/**
 * Builds a complete, schema-versioned WalletWatch JSON backup string.
 */
export function buildFullBackupJson({
  exportedAt = new Date().toISOString(),
  appVersion = BACKUP_SCHEMA_VERSION,
  wallets = [],
  categories = [],
  paymentMethods = [],
  expenses = [],
  income = [],
  recurring = [],
  budgetSettings = null,
  sinkingFunds = [],
  variableBillMonths = [],
  bucketTransfers = [],
  debts = [],
  debtPayments = [],
  categoryKeywordStats = [],
} = {}) {
  const safeWallets = Array.isArray(wallets) ? wallets : [];
  const safeCategories = Array.isArray(categories) ? categories : [];
  const safePaymentMethods = Array.isArray(paymentMethods) ? paymentMethods : [];
  const safeExpenses = Array.isArray(expenses) ? expenses : [];
  const safeIncome = Array.isArray(income) ? income : [];
  const safeRecurring = Array.isArray(recurring) ? recurring : [];
  const safeSinkingFunds = Array.isArray(sinkingFunds) ? sinkingFunds : [];
  const safeVariableBillMonths = Array.isArray(variableBillMonths) ? variableBillMonths : [];
  const safeBucketTransfers = Array.isArray(bucketTransfers) ? bucketTransfers : [];
  const safeDebts = Array.isArray(debts) ? debts : [];
  const safeDebtPayments = Array.isArray(debtPayments) ? debtPayments : [];
  const safeCategoryKeywordStats = Array.isArray(categoryKeywordStats) ? categoryKeywordStats : [];

  const payload = {
    schema_version: BACKUP_SCHEMA_VERSION,
    app: 'WalletWatch',
    app_version: String(appVersion || BACKUP_SCHEMA_VERSION),
    exported_at: String(exportedAt || new Date().toISOString()),
    counts: {
      wallets: safeWallets.length,
      categories: safeCategories.length,
      payment_methods: safePaymentMethods.length,
      expenses: safeExpenses.length,
      income: safeIncome.length,
      recurring_transactions: safeRecurring.length,
      sinking_funds: safeSinkingFunds.length,
      variable_bill_months: safeVariableBillMonths.length,
      bucket_transfers: safeBucketTransfers.length,
      debts: safeDebts.length,
      debt_payments: safeDebtPayments.length,
      category_keyword_stats: safeCategoryKeywordStats.length,
    },
    data: {
      wallets: safeWallets,
      categories: safeCategories,
      payment_methods: safePaymentMethods,
      expenses: safeExpenses,
      income: safeIncome,
      recurring_transactions: safeRecurring,
      budget_settings: budgetSettings ?? null,
      sinking_funds: safeSinkingFunds,
      variable_bill_months: safeVariableBillMonths,
      bucket_transfers: safeBucketTransfers,
      debts: safeDebts,
      debt_payments: safeDebtPayments,
      category_keyword_stats: safeCategoryKeywordStats,
    },
  };

  return JSON.stringify(payload, null, 2);
}

/**
 * Validates a raw JSON backup string (or parsed object) and returns validation status,
 * errors, warnings, and a row-count summary.
 */
export function validateBackupJson(rawText) {
  const errors = [];
  const warnings = [];

  let parsed = null;
  if (typeof rawText === 'string') {
    if (!rawText.trim()) {
      return {
        valid: false,
        errors: ['Backup JSON is empty.'],
        warnings,
        summary: null,
        parsed: null,
      };
    }
    try {
      parsed = JSON.parse(rawText);
    } catch (err) {
      return {
        valid: false,
        errors: [`Invalid JSON syntax: ${err.message}`],
        warnings,
        summary: null,
        parsed: null,
      };
    }
  } else if (rawText && typeof rawText === 'object' && !Array.isArray(rawText)) {
    parsed = rawText;
  } else {
    return {
      valid: false,
      errors: ['Backup must be a JSON string or object.'],
      warnings,
      summary: null,
      parsed: null,
    };
  }

  if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
    return {
      valid: false,
      errors: ['Backup root must be a JSON object.'],
      warnings,
      summary: null,
      parsed: null,
    };
  }

  if (typeof parsed.schema_version !== 'string' || !parsed.schema_version.trim()) {
    errors.push('Missing or invalid schema_version.');
  }

  const data = parsed.data;
  if (!data || typeof data !== 'object' || Array.isArray(data)) {
    errors.push('Missing or invalid top-level "data" object.');
    return {
      valid: false,
      errors,
      warnings,
      summary: null,
      parsed: null,
    };
  }

  for (const key of REQUIRED_BACKUP_COLLECTIONS) {
    if (!Array.isArray(data[key])) {
      errors.push(`Missing or invalid required array "data.${key}".`);
    }
  }

  for (const key of OPTIONAL_BACKUP_COLLECTIONS) {
    if (data[key] !== undefined && !Array.isArray(data[key])) {
      errors.push(`Invalid collection "data.${key}": expected an array.`);
    }
  }

  if (
    data.budget_settings !== undefined &&
    data.budget_settings !== null &&
    (typeof data.budget_settings !== 'object' || Array.isArray(data.budget_settings))
  ) {
    errors.push('Invalid "data.budget_settings": expected an object or null.');
  }

  // Spot-check expense and income row shapes
  if (Array.isArray(data.expenses)) {
    const badExpenseIdx = data.expenses.findIndex(
      (row) =>
        !row ||
        typeof row !== 'object' ||
        !Number.isFinite(Number(row.amount)) ||
        typeof row.expense_date !== 'string',
    );
    if (badExpenseIdx !== -1) {
      errors.push(
        `Malformed expense row at index ${badExpenseIdx}: requires numeric amount and expense_date string.`,
      );
    }
  }

  if (Array.isArray(data.income)) {
    const badIncomeIdx = data.income.findIndex(
      (row) =>
        !row ||
        typeof row !== 'object' ||
        !Number.isFinite(Number(row.amount)) ||
        typeof row.income_date !== 'string',
    );
    if (badIncomeIdx !== -1) {
      errors.push(
        `Malformed income row at index ${badIncomeIdx}: requires numeric amount and income_date string.`,
      );
    }
  }

  const actualCounts = {
    wallets: Array.isArray(data.wallets) ? data.wallets.length : 0,
    categories: Array.isArray(data.categories) ? data.categories.length : 0,
    payment_methods: Array.isArray(data.payment_methods) ? data.payment_methods.length : 0,
    expenses: Array.isArray(data.expenses) ? data.expenses.length : 0,
    income: Array.isArray(data.income) ? data.income.length : 0,
    recurring_transactions: Array.isArray(data.recurring_transactions)
      ? data.recurring_transactions.length
      : 0,
    sinking_funds: Array.isArray(data.sinking_funds) ? data.sinking_funds.length : 0,
    variable_bill_months: Array.isArray(data.variable_bill_months)
      ? data.variable_bill_months.length
      : 0,
    bucket_transfers: Array.isArray(data.bucket_transfers) ? data.bucket_transfers.length : 0,
    debts: Array.isArray(data.debts) ? data.debts.length : 0,
    debt_payments: Array.isArray(data.debt_payments) ? data.debt_payments.length : 0,
    category_keyword_stats: Array.isArray(data.category_keyword_stats)
      ? data.category_keyword_stats.length
      : 0,
  };

  if (parsed.counts && typeof parsed.counts === 'object' && !Array.isArray(parsed.counts)) {
    for (const [key, actual] of Object.entries(actualCounts)) {
      if (parsed.counts[key] !== undefined && Number(parsed.counts[key]) !== actual) {
        warnings.push(
          `Count mismatch for "${key}": header says ${parsed.counts[key]}, actual rows ${actual}.`,
        );
      }
    }
  }

  const valid = errors.length === 0;
  const summary = {
    schemaVersion: parsed.schema_version || null,
    appVersion: parsed.app_version || null,
    exportedAt: parsed.exported_at || null,
    hasBudgetSettings: Boolean(data.budget_settings && typeof data.budget_settings === 'object'),
    counts: actualCounts,
    totalRecords: Object.values(actualCounts).reduce((sum, n) => sum + n, 0),
  };

  return {
    valid,
    errors,
    warnings,
    summary,
    parsed: valid ? parsed : null,
  };
}
