import { fromCents, toCents } from './budgetMath.js';

export const BACKUP_SCHEMA_VERSION = '2.6.0';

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
  'expense_templates',
];

export const RESTORE_INSERT_ORDER = [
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
];

const JOINED_SUBOBJECT_KEYS = ['categories', 'payment_methods', 'wallets'];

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
  expenseTemplates = [],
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
  const safeExpenseTemplates = Array.isArray(expenseTemplates) ? expenseTemplates : [];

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
      expense_templates: safeExpenseTemplates.length,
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
      expense_templates: safeExpenseTemplates,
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
    expense_templates: Array.isArray(data.expense_templates)
      ? data.expense_templates.length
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

function sanitizeRowForRestore(row, userId) {
  const copy = { ...row };
  for (const key of JOINED_SUBOBJECT_KEYS) {
    if (key in copy) {
      delete copy[key];
    }
  }
  if (userId) {
    copy.user_id = userId;
  }
  return copy;
}

/**
 * Plans a foreign-key-safe backup restore in either `merge` (skip existing IDs)
 * or `replace` (delete in reverse dependency order, then insert all rows) mode.
 */
export function planBackupRestore({
  parsedBackup,
  existingIdsByTable = {},
  mode = 'merge',
  userId = null,
} = {}) {
  const normalizedMode =
    String(mode || 'merge').trim().toLowerCase() === 'replace' ? 'replace' : 'merge';
  const data =
    parsedBackup?.data && typeof parsedBackup.data === 'object'
      ? parsedBackup.data
      : parsedBackup?.parsed?.data && typeof parsedBackup.parsed.data === 'object'
        ? parsedBackup.parsed.data
        : {};

  const insertOrder = [...RESTORE_INSERT_ORDER];
  const deleteOrder =
    normalizedMode === 'replace'
      ? [...RESTORE_INSERT_ORDER].reverse().filter((t) => t !== 'budget_settings')
      : [];

  const tables = {};
  let totalToInsert = 0;
  let totalSkipped = 0;

  for (const table of insertOrder) {
    const rawExisting = existingIdsByTable?.[table];
    const existingSet = new Set(
      rawExisting instanceof Set
        ? Array.from(rawExisting, (v) => String(v))
        : Array.isArray(rawExisting)
          ? rawExisting.map((v) => String(v))
          : [],
    );

    let sourceRows;
    if (table === 'budget_settings') {
      const rawSettings = data.budget_settings;
      if (Array.isArray(rawSettings)) {
        sourceRows = rawSettings.filter((r) => r && typeof r === 'object' && !Array.isArray(r));
      } else if (rawSettings && typeof rawSettings === 'object') {
        sourceRows = [rawSettings];
      } else {
        sourceRows = [];
      }
    } else {
      sourceRows = Array.isArray(data[table])
        ? data[table].filter((r) => r && typeof r === 'object' && !Array.isArray(r))
        : [];
    }

    const toInsert = [];
    let skippedCount = 0;

    for (const row of sourceRows) {
      if (normalizedMode === 'merge') {
        const hasExistingById = row.id !== undefined && row.id !== null && existingSet.has(String(row.id));
        const hasExistingByKeywordComposite =
          table === 'category_keyword_stats' &&
          existingSet.has(
            `${row.keyword_type || ''}|${row.keyword || ''}|${row.category_id || ''}`,
          );
        if (hasExistingById || hasExistingByKeywordComposite) {
          skippedCount += 1;
          continue;
        }
      }

      toInsert.push(sanitizeRowForRestore(row, userId));
    }

    tables[table] = { toInsert, skippedCount };
    totalToInsert += toInsert.length;
    totalSkipped += skippedCount;
  }

  return {
    mode: normalizedMode,
    deleteOrder,
    insertOrder,
    tables,
    totalToInsert,
    totalSkipped,
  };
}

// =====================================================================
// RFC 4180 Statement CSV Importer & Duplicate Detection
// =====================================================================

function parseRfc4180Rows(rawText) {
  const text = String(rawText ?? '').replace(/^\uFEFF/, '');
  const rows = [];
  let currentRow = [];
  let currentField = '';
  let inQuotes = false;

  for (let i = 0; i < text.length; i += 1) {
    const ch = text[i];

    if (inQuotes) {
      if (ch === '"') {
        if (text[i + 1] === '"') {
          currentField += '"';
          i += 1;
        } else {
          inQuotes = false;
        }
      } else {
        currentField += ch;
      }
      continue;
    }

    if (ch === '"' && currentField.length === 0) {
      inQuotes = true;
    } else if (ch === ',') {
      currentRow.push(currentField);
      currentField = '';
    } else if (ch === '\r' || ch === '\n') {
      if (ch === '\r' && text[i + 1] === '\n') {
        i += 1;
      }
      currentRow.push(currentField);
      rows.push(currentRow);
      currentRow = [];
      currentField = '';
    } else {
      currentField += ch;
    }
  }

  if (currentField.length > 0 || currentRow.length > 0) {
    currentRow.push(currentField);
    rows.push(currentRow);
  }

  // Drop completely blank trailing/empty rows
  return rows.filter((cells) => cells.some((c) => String(c || '').trim() !== ''));
}

const STATEMENT_HEADER_ALIASES = {
  date: [
    'date',
    'transaction date',
    'posting date',
    'trans date',
    'txn date',
    'expense date',
    'income date',
    'value date',
  ],
  description: [
    'description',
    'details',
    'merchant',
    'particulars',
    'memo',
    'narrative',
    'payee',
    'remarks',
    'item',
    'title',
    'name',
  ],
  amount: ['amount', 'amt', 'total', 'value', 'amount php', 'php amount'],
  debit: ['debit', 'withdrawal', 'withdrawals', 'outflow', 'charge', 'debit amount', 'dr'],
  credit: ['credit', 'deposit', 'deposits', 'inflow', 'credit amount', 'cr'],
  type: ['type', 'transaction type', 'txn type', 'kind', 'dr cr', 'direction'],
  category: ['category', 'cat', 'category name'],
  paymentMethod: [
    'payment method',
    'paymentmethod',
    'account',
    'card',
    'method',
    'source',
    'wallet',
  ],
};

function normalizeHeaderName(header) {
  return String(header || '')
    .trim()
    .toLowerCase()
    .replace(/[_/\-()]+/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

function mapStatementHeaders(headers) {
  const normalized = headers.map(normalizeHeaderName);
  const columnMap = {
    date: null,
    description: null,
    amount: null,
    debit: null,
    credit: null,
    type: null,
    category: null,
    paymentMethod: null,
  };
  const used = new Set();

  for (const [field, aliases] of Object.entries(STATEMENT_HEADER_ALIASES)) {
    for (const alias of aliases) {
      const idx = normalized.findIndex((h, i) => !used.has(i) && h === alias);
      if (idx !== -1) {
        columnMap[field] = idx;
        used.add(idx);
        break;
      }
    }
  }

  return columnMap;
}

const MONTH_NAME_MAP = {
  jan: 1,
  january: 1,
  feb: 2,
  february: 2,
  mar: 3,
  march: 3,
  apr: 4,
  april: 4,
  may: 5,
  jun: 6,
  june: 6,
  jul: 7,
  july: 7,
  aug: 8,
  august: 8,
  sep: 9,
  sept: 9,
  september: 9,
  oct: 10,
  october: 10,
  nov: 11,
  november: 11,
  dec: 12,
  december: 12,
};

function isValidCalendarDate(year, month, day) {
  if (!Number.isInteger(year) || !Number.isInteger(month) || !Number.isInteger(day)) return false;
  if (year < 1900 || year > 2200 || month < 1 || month > 12 || day < 1) return false;
  const maxDay = new Date(Date.UTC(year, month, 0)).getUTCDate();
  return day <= maxDay;
}

function formatIsoYmd(year, month, day) {
  return `${String(year).padStart(4, '0')}-${String(month).padStart(2, '0')}-${String(day).padStart(2, '0')}`;
}

function parseStatementDate(rawValue, preferDayFirst = false) {
  const s = String(rawValue || '').trim();
  if (!s) return null;

  // 1. YYYY-MM-DD (or YYYY/MM/DD, with optional timestamp suffix)
  const isoMatch = s.match(/^(\d{4})[-/](\d{1,2})[-/](\d{1,2})(?:[T\s].*)?$/);
  if (isoMatch) {
    const y = Number(isoMatch[1]);
    const m = Number(isoMatch[2]);
    const d = Number(isoMatch[3]);
    return isValidCalendarDate(y, m, d) ? formatIsoYmd(y, m, d) : null;
  }

  // 2. MM/DD/YYYY or DD/MM/YYYY (also supports '-' separator)
  const slashMatch = s.match(/^(\d{1,2})[/-](\d{1,2})[/-](\d{4})$/);
  if (slashMatch) {
    const a = Number(slashMatch[1]);
    const b = Number(slashMatch[2]);
    const y = Number(slashMatch[3]);
    let m;
    let d;
    if (a > 12 && b <= 12) {
      d = a;
      m = b;
    } else if (b > 12 && a <= 12) {
      m = a;
      d = b;
    } else if (preferDayFirst) {
      d = a;
      m = b;
    } else {
      m = a;
      d = b;
    }
    return isValidCalendarDate(y, m, d) ? formatIsoYmd(y, m, d) : null;
  }

  // 3. MMM DD, YYYY (or MMMM DD, YYYY / MMM D YYYY)
  const mdyTextMatch = s.match(/^([A-Za-z]+)\.?\s+(\d{1,2}),?\s+(\d{4})$/);
  if (mdyTextMatch) {
    const m = MONTH_NAME_MAP[mdyTextMatch[1].toLowerCase()];
    const d = Number(mdyTextMatch[2]);
    const y = Number(mdyTextMatch[3]);
    return m && isValidCalendarDate(y, m, d) ? formatIsoYmd(y, m, d) : null;
  }

  // 4. DD MMM YYYY (e.g., 24 Dec 2026)
  const dmyTextMatch = s.match(/^(\d{1,2})\s+([A-Za-z]+)\.?,?\s+(\d{4})$/);
  if (dmyTextMatch) {
    const d = Number(dmyTextMatch[1]);
    const m = MONTH_NAME_MAP[dmyTextMatch[2].toLowerCase()];
    const y = Number(dmyTextMatch[3]);
    return m && isValidCalendarDate(y, m, d) ? formatIsoYmd(y, m, d) : null;
  }

  return null;
}

function parseStatementMoney(rawValue) {
  let s = String(rawValue ?? '').trim();
  if (!s) {
    return { ok: false, empty: true, absCents: 0, isNegative: false, hasExplicitPlus: false };
  }

  // Unwrap optional formula-injection leading apostrophe if followed by sign
  if (/^'[+\-(]/.test(s)) {
    s = s.slice(1).trim();
  }

  let isNegative = false;
  let hasExplicitPlus = false;

  // Accounting negative: (123.45) or (₱1,234.50)
  if (s.startsWith('(') && s.endsWith(')')) {
    isNegative = true;
    s = s.slice(1, -1).trim();
  }

  // Strip currency markers, commas, and spaces
  s = s.replace(/₱/g, '').replace(/php/gi, '').replace(/,/g, '').replace(/\s+/g, '');

  if (s.startsWith('-')) {
    isNegative = true;
    s = s.slice(1);
  } else if (s.startsWith('+')) {
    hasExplicitPlus = true;
    s = s.slice(1);
  }

  if (!/^(?:\d+(?:\.\d+)?|\.\d+)$/.test(s)) {
    return { ok: false, empty: false, absCents: 0, isNegative, hasExplicitPlus };
  }

  const num = Number(s);
  if (!Number.isFinite(num)) {
    return { ok: false, empty: false, absCents: 0, isNegative, hasExplicitPlus };
  }

  const absCents = toCents(Math.abs(num));
  return { ok: true, empty: false, absCents, isNegative, hasExplicitPlus };
}

function resolveStatementType(rawType) {
  const norm = String(rawType || '').trim().toLowerCase();
  if (!norm) return null;
  if (['income', 'credit', 'cr', 'deposit', 'inflow'].includes(norm)) return 'income';
  if (['expense', 'debit', 'dr', 'withdrawal', 'outflow', 'charge'].includes(norm)) return 'expense';
  return null;
}

/**
 * Parses a bank/card/wallet statement CSV (RFC 4180, UTF-8 BOM, quoted fields, multi-format dates,
 * PHP currency/accounting negatives, single Amount or Debit/Credit columns).
 */
export function parseStatementCsv(rawText) {
  const emptyMap = {
    date: null,
    description: null,
    amount: null,
    debit: null,
    credit: null,
    type: null,
    category: null,
    paymentMethod: null,
  };

  if (typeof rawText !== 'string' || !rawText.replace(/^\uFEFF/, '').trim()) {
    return {
      headers: [],
      columnMap: emptyMap,
      rows: [],
      errors: ['CSV input is empty.'],
    };
  }

  const matrix = parseRfc4180Rows(rawText);
  if (matrix.length === 0) {
    return {
      headers: [],
      columnMap: emptyMap,
      rows: [],
      errors: ['CSV input is empty.'],
    };
  }

  const headers = matrix[0].map((h) => String(h || '').trim());
  const columnMap = mapStatementHeaders(headers);
  const errors = [];

  if (columnMap.date === null) {
    errors.push('Missing required "date" column.');
  }
  if (columnMap.amount === null && columnMap.debit === null && columnMap.credit === null) {
    errors.push('Missing required "amount" (or "debit"/"credit") column.');
  }

  const dataRows = matrix.slice(1);

  // Detect file-level DD/MM/YYYY preference if any row has first numeric token > 12
  let preferDayFirst = false;
  if (columnMap.date !== null) {
    for (const cells of dataRows) {
      const m = String(cells[columnMap.date] || '')
        .trim()
        .match(/^(\d{1,2})[/-](\d{1,2})[/-](\d{4})$/);
      if (m && Number(m[1]) > 12 && Number(m[2]) <= 12) {
        preferDayFirst = true;
        break;
      }
    }
  }

  const rows = dataRows.map((cells, idx) => {
    const raw = {};
    for (let c = 0; c < headers.length; c += 1) {
      raw[headers[c]] = cells[c] ?? '';
    }

    const rowErrors = [];
    const dateRaw = columnMap.date !== null ? cells[columnMap.date] ?? '' : '';
    const date = columnMap.date !== null ? parseStatementDate(dateRaw, preferDayFirst) : null;
    if (!date) {
      rowErrors.push('Invalid or missing date.');
    }

    const description =
      columnMap.description !== null ? String(cells[columnMap.description] ?? '').trim() : '';
    const categoryName =
      columnMap.category !== null ? String(cells[columnMap.category] ?? '').trim() : '';
    const paymentMethodLabel =
      columnMap.paymentMethod !== null ? String(cells[columnMap.paymentMethod] ?? '').trim() : '';

    const explicitType =
      columnMap.type !== null ? resolveStatementType(cells[columnMap.type]) : null;

    let amountCents = 0;
    let type = explicitType || 'expense';

    const hasDebitOrCredit = columnMap.debit !== null || columnMap.credit !== null;
    const rawAmountCell = columnMap.amount !== null ? String(cells[columnMap.amount] ?? '').trim() : '';

    if (columnMap.amount !== null && rawAmountCell !== '') {
      const parsedAmt = parseStatementMoney(rawAmountCell);
      if (!parsedAmt.ok || parsedAmt.absCents <= 0) {
        rowErrors.push('Invalid or missing amount.');
      } else {
        amountCents = parsedAmt.absCents;
        if (!explicitType) {
          type = parsedAmt.hasExplicitPlus ? 'income' : 'expense';
        }
      }
    } else if (hasDebitOrCredit) {
      const debitParsed =
        columnMap.debit !== null
          ? parseStatementMoney(cells[columnMap.debit])
          : { ok: false, empty: true, absCents: 0 };
      const creditParsed =
        columnMap.credit !== null
          ? parseStatementMoney(cells[columnMap.credit])
          : { ok: false, empty: true, absCents: 0 };

      const hasDebit = debitParsed.ok && debitParsed.absCents > 0;
      const hasCredit = creditParsed.ok && creditParsed.absCents > 0;

      if (hasDebit && hasCredit) {
        rowErrors.push('Row contains both debit and credit amounts.');
      } else if (hasDebit) {
        amountCents = debitParsed.absCents;
        type = explicitType || 'expense';
      } else if (hasCredit) {
        amountCents = creditParsed.absCents;
        type = explicitType || 'income';
      } else {
        rowErrors.push('Invalid or missing amount.');
      }
    } else {
      rowErrors.push('Invalid or missing amount.');
    }

    return {
      rowIndex: idx + 1,
      date,
      description,
      amount: fromCents(amountCents),
      amountCents,
      type,
      categoryName,
      paymentMethodLabel,
      raw,
      error: rowErrors.length > 0 ? rowErrors.join(' ') : null,
    };
  });

  return {
    headers,
    columnMap,
    rows,
    errors,
  };
}

function normalizeStatementDescription(str) {
  return String(str || '')
    .trim()
    .toLowerCase()
    .replace(/\s+/g, ' ');
}

/**
 * Flags parsed CSV statement rows that duplicate existing expenses or income
 * by matching `(date, amountCents, normalizedDescription)`.
 */
export function detectStatementDuplicates({
  parsedRows = [],
  existingExpenses = [],
  existingIncome = [],
} = {}) {
  const expenseIndex = new Map();
  for (const exp of existingExpenses || []) {
    if (!exp || exp.deleted_at || exp.is_deleted) continue;
    const date = String(exp.expense_date || exp.date || '').slice(0, 10);
    const cents = toCents(exp.amount);
    const desc = normalizeStatementDescription(exp.description);
    if (!date || cents <= 0) continue;
    const key = `${date}|${cents}|${desc}`;
    if (!expenseIndex.has(key)) {
      expenseIndex.set(key, exp.id ?? '');
    }
  }

  const incomeIndex = new Map();
  for (const inc of existingIncome || []) {
    if (!inc || inc.deleted_at || inc.is_deleted) continue;
    const date = String(inc.income_date || inc.date || '').slice(0, 10);
    const cents = toCents(inc.amount);
    const desc = normalizeStatementDescription(inc.description);
    if (!date || cents <= 0) continue;
    const key = `${date}|${cents}|${desc}`;
    if (!incomeIndex.has(key)) {
      incomeIndex.set(key, inc.id ?? '');
    }
  }

  return (parsedRows || []).map((row) => {
    const rowCents = Number.isFinite(row?.amountCents) ? row.amountCents : toCents(row?.amount);
    if (!row || row.error || !row.date || !Number.isFinite(rowCents) || rowCents <= 0) {
      return {
        ...row,
        isDuplicate: false,
        matchedId: null,
        selected: false,
      };
    }

    const key = `${row.date}|${rowCents}|${normalizeStatementDescription(row.description)}`;
    const lookup = row.type === 'income' ? incomeIndex : expenseIndex;
    const hasMatch = lookup.has(key);
    const matchedId = hasMatch ? (lookup.get(key) || null) : null;
    const isDuplicate = hasMatch;

    return {
      ...row,
      isDuplicate,
      matchedId,
      selected: !isDuplicate && !row.error,
    };
  });
}
