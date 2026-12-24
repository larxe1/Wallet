import React, { useState, useEffect, useId, useMemo, useRef } from 'react';
import { motion, AnimatePresence } from 'motion/react';
import {
  X,
  Upload,
  FileSpreadsheet,
  AlertTriangle,
  CheckCircle2,
  ClipboardPaste,
} from 'lucide-react';
import { parseStatementCsv, detectStatementDuplicates } from '../utils/dataSafetyExport';
import { fromCents, toCents } from '../utils/budgetMath';
import { formatCurrency } from '../utils/format';
import { getPrimaryWalletId } from '../utils/ledgerStart';
import './CsvImportModal.css';

const COLUMN_FIELDS = [
  { key: 'date', label: 'Date' },
  { key: 'description', label: 'Description' },
  { key: 'amount', label: 'Amount' },
  { key: 'debit', label: 'Debit' },
  { key: 'credit', label: 'Credit' },
  { key: 'type', label: 'Type' },
  { key: 'category', label: 'Category' },
  { key: 'paymentMethod', label: 'Payment Method' },
];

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

function parseOverrideDate(rawValue) {
  const s = String(rawValue || '').trim();
  if (!s) return null;
  const isoMatch = s.match(/^(\d{4})[-/](\d{1,2})[-/](\d{1,2})/);
  if (isoMatch) {
    const [, y, m, d] = isoMatch;
    return `${y}-${String(Number(m)).padStart(2, '0')}-${String(Number(d)).padStart(2, '0')}`;
  }
  const slashMatch = s.match(/^(\d{1,2})[/-](\d{1,2})[/-](\d{4})$/);
  if (slashMatch) {
    const a = Number(slashMatch[1]);
    const b = Number(slashMatch[2]);
    const y = Number(slashMatch[3]);
    const m = a > 12 ? b : a;
    const d = a > 12 ? a : b;
    if (m >= 1 && m <= 12 && d >= 1 && d <= 31) {
      return `${String(y).padStart(4, '0')}-${String(m).padStart(2, '0')}-${String(d).padStart(2, '0')}`;
    }
  }
  const mdyText = s.match(/^([A-Za-z]+)\.?\s+(\d{1,2}),?\s+(\d{4})$/);
  if (mdyText) {
    const m = MONTH_NAME_MAP[mdyText[1].toLowerCase()];
    if (m) {
      return `${mdyText[3]}-${String(m).padStart(2, '0')}-${String(Number(mdyText[2])).padStart(2, '0')}`;
    }
  }
  const dmyText = s.match(/^(\d{1,2})\s+([A-Za-z]+)\.?,?\s+(\d{4})$/);
  if (dmyText) {
    const m = MONTH_NAME_MAP[dmyText[2].toLowerCase()];
    if (m) {
      return `${dmyText[3]}-${String(m).padStart(2, '0')}-${String(Number(dmyText[1])).padStart(2, '0')}`;
    }
  }
  return null;
}

function parseOverrideMoney(rawValue) {
  let s = String(rawValue ?? '').trim();
  if (!s) return { ok: false, absCents: 0, hasPlus: false };
  if (/^'[+\-(]/.test(s)) s = s.slice(1).trim();
  if (s.startsWith('(') && s.endsWith(')')) s = s.slice(1, -1).trim();
  s = s.replace(/₱/g, '').replace(/php/gi, '').replace(/,/g, '').replace(/\s+/g, '');
  let hasPlus = false;
  if (s.startsWith('+')) {
    hasPlus = true;
    s = s.slice(1);
  } else if (s.startsWith('-')) {
    s = s.slice(1);
  }
  if (!/^(?:\d+(?:\.\d+)?|\.\d+)$/.test(s)) return { ok: false, absCents: 0, hasPlus };
  const n = Number(s);
  return Number.isFinite(n) ? { ok: true, absCents: toCents(Math.abs(n)), hasPlus } : { ok: false, absCents: 0, hasPlus };
}

function remapParsedRows(parsed, colMap) {
  if (!parsed || !Array.isArray(parsed.headers) || !Array.isArray(parsed.rows)) return [];
  const hdr = (idx) => (idx !== null && idx !== undefined && idx >= 0 ? parsed.headers[idx] : null);
  return parsed.rows.map((row) => {
    const raw = row.raw || {};
    const errors = [];
    const dateKey = hdr(colMap.date);
    const date = dateKey ? parseOverrideDate(raw[dateKey]) : null;
    if (!date) errors.push('Invalid or missing date.');

    const descKey = hdr(colMap.description);
    const description = descKey ? String(raw[descKey] ?? '').trim() : '';
    const catKey = hdr(colMap.category);
    const categoryName = catKey ? String(raw[catKey] ?? '').trim() : '';
    const pmKey = hdr(colMap.paymentMethod);
    const paymentMethodLabel = pmKey ? String(raw[pmKey] ?? '').trim() : '';

    const typeKey = hdr(colMap.type);
    const rawType = typeKey ? String(raw[typeKey] ?? '').trim().toLowerCase() : '';
    const explicitType = ['income', 'credit', 'cr', 'deposit', 'inflow'].includes(rawType)
      ? 'income'
      : ['expense', 'debit', 'dr', 'withdrawal', 'outflow', 'charge'].includes(rawType)
        ? 'expense'
        : null;

    let amountCents = 0;
    let type = explicitType || 'expense';
    const amtKey = hdr(colMap.amount);
    const debitKey = hdr(colMap.debit);
    const creditKey = hdr(colMap.credit);

    const rawAmt = amtKey ? String(raw[amtKey] ?? '').trim() : '';
    if (amtKey && rawAmt !== '') {
      const m = parseOverrideMoney(rawAmt);
      if (!m.ok || m.absCents <= 0) {
        errors.push('Invalid or missing amount.');
      } else {
        amountCents = m.absCents;
        if (!explicitType) type = m.hasPlus ? 'income' : 'expense';
      }
    } else if (debitKey || creditKey) {
      const dr = debitKey ? parseOverrideMoney(raw[debitKey]) : { ok: false, absCents: 0 };
      const cr = creditKey ? parseOverrideMoney(raw[creditKey]) : { ok: false, absCents: 0 };
      const hasDr = dr.ok && dr.absCents > 0;
      const hasCr = cr.ok && cr.absCents > 0;
      if (hasDr && hasCr) {
        errors.push('Both debit and credit present.');
      } else if (hasDr) {
        amountCents = dr.absCents;
        type = explicitType || 'expense';
      } else if (hasCr) {
        amountCents = cr.absCents;
        type = explicitType || 'income';
      } else {
        errors.push('Invalid or missing amount.');
      }
    } else {
      errors.push('Invalid or missing amount.');
    }

    return {
      ...row,
      date,
      description,
      amount: fromCents(amountCents),
      amountCents,
      type,
      categoryName,
      paymentMethodLabel,
      error: errors.length > 0 ? errors.join(' ') : null,
    };
  });
}

const CsvImportModal = ({
  isOpen,
  onClose,
  categories = [],
  paymentMethods = [],
  wallets = [],
  existingExpenses = [],
  existingIncome = [],
  insertExpensesBatch,
  importIncomeBatch,
  onImportComplete,
}) => {
  const uid = useId();
  const titleId = `csv-import-title-${uid}`;
  const fileInputRef = useRef(null);

  const [rawCsv, setRawCsv] = useState('');
  const [fileName, setFileName] = useState('');
  const [parsed, setParsed] = useState(null);
  const [columnMap, setColumnMap] = useState({});
  const [columnOverridden, setColumnOverridden] = useState(false);
  const [defaultCategoryId, setDefaultCategoryId] = useState('');
  const [defaultPaymentMethodId, setDefaultPaymentMethodId] = useState('');
  const [defaultWalletId, setDefaultWalletId] = useState('');
  const [selectedSet, setSelectedSet] = useState(() => new Set());
  const [importing, setImporting] = useState(false);
  const [importResult, setImportResult] = useState(null);
  const [importError, setImportError] = useState('');

  useEffect(() => {
    if (!isOpen) return undefined;
    const handleKeyDown = (e) => {
      if (e.key === 'Escape' && !importing) onClose();
    };
    document.addEventListener('keydown', handleKeyDown);
    return () => document.removeEventListener('keydown', handleKeyDown);
  }, [isOpen, onClose, importing]);

  useEffect(() => {
    if (!isOpen) {
      setRawCsv('');
      setFileName('');
      setParsed(null);
      setColumnMap({});
      setColumnOverridden(false);
      setSelectedSet(new Set());
      setImporting(false);
      setImportResult(null);
      setImportError('');
      return;
    }
    setDefaultCategoryId((prev) => prev || categories[0]?.id || '');
    setDefaultPaymentMethodId((prev) => prev || paymentMethods[0]?.id || '');
    setDefaultWalletId((prev) => prev || getPrimaryWalletId(wallets) || '');
  }, [isOpen, categories, paymentMethods, wallets]);

  const categoryNameMap = useMemo(() => {
    const map = new Map();
    categories.forEach((c) => map.set(String(c.name || '').trim().toLowerCase(), c));
    return map;
  }, [categories]);

  const pmLabelMap = useMemo(() => {
    const map = new Map();
    paymentMethods.forEach((p) => map.set(String(p.label || '').trim().toLowerCase(), p));
    return map;
  }, [paymentMethods]);

  const detectedRows = useMemo(() => {
    if (!parsed) return [];
    const baseRows = columnOverridden ? remapParsedRows(parsed, columnMap) : parsed.rows;
    return detectStatementDuplicates({
      parsedRows: baseRows,
      existingExpenses,
      existingIncome,
    });
  }, [parsed, columnOverridden, columnMap, existingExpenses, existingIncome]);

  const applyParsed = (text, name = '') => {
    setImportError('');
    setImportResult(null);
    const next = parseStatementCsv(text);
    setRawCsv(text);
    setFileName(name);
    setParsed(next);
    setColumnMap({ ...next.columnMap });
    setColumnOverridden(false);
    const withDupes = detectStatementDuplicates({
      parsedRows: next.rows,
      existingExpenses,
      existingIncome,
    });
    const nextSel = new Set();
    withDupes.forEach((r) => {
      if (r.selected) nextSel.add(r.rowIndex);
    });
    setSelectedSet(nextSel);
  };

  const handleFileChange = async (e) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    try {
      const text = await file.text();
      applyParsed(text, file.name);
    } catch (err) {
      setImportError(err?.message || 'Unable to read CSV file.');
    }
  };

  const handleColumnOverride = (fieldKey, value) => {
    const idx = value === '' ? null : Number(value);
    const nextMap = { ...columnMap, [fieldKey]: idx };
    setColumnMap(nextMap);
    setColumnOverridden(true);
    if (parsed) {
      const remapped = remapParsedRows(parsed, nextMap);
      const withDupes = detectStatementDuplicates({
        parsedRows: remapped,
        existingExpenses,
        existingIncome,
      });
      const nextSel = new Set();
      withDupes.forEach((r) => {
        if (r.selected) nextSel.add(r.rowIndex);
      });
      setSelectedSet(nextSel);
    }
  };

  const toggleRow = (rowIndex) => {
    setSelectedSet((prev) => {
      const next = new Set(prev);
      if (next.has(rowIndex)) next.delete(rowIndex);
      else next.add(rowIndex);
      return next;
    });
  };

  const stats = useMemo(() => {
    let dupCount = 0;
    let errCount = 0;
    let selectedCount = 0;
    let selectedExp = 0;
    let selectedInc = 0;
    detectedRows.forEach((r) => {
      if (r.isDuplicate) dupCount += 1;
      if (r.error) errCount += 1;
      if (!r.error && selectedSet.has(r.rowIndex)) {
        selectedCount += 1;
        if (r.type === 'income') selectedInc += 1;
        else selectedExp += 1;
      }
    });
    return { total: detectedRows.length, dupCount, errCount, selectedCount, selectedExp, selectedInc };
  }, [detectedRows, selectedSet]);

  const handleImport = async () => {
    if (importing || stats.selectedCount === 0) return;
    setImportError('');
    setImporting(true);
    try {
      const walletId = defaultWalletId || getPrimaryWalletId(wallets);
      const chosenRows = detectedRows.filter((r) => !r.error && selectedSet.has(r.rowIndex));
      const expensePayloads = [];
      const incomePayloads = [];

      chosenRows.forEach((row) => {
        if (row.type === 'income') {
          incomePayloads.push({
            amount: fromCents(row.amountCents),
            description: row.description || 'Imported Income',
            income_date: row.date,
            wallet_id: walletId,
            budget_allocation: 'exclude',
          });
        } else {
          const matchedCat = row.categoryName
            ? categoryNameMap.get(row.categoryName.toLowerCase())
            : null;
          const matchedPm = row.paymentMethodLabel
            ? pmLabelMap.get(row.paymentMethodLabel.toLowerCase())
            : null;
          expensePayloads.push({
            amount: fromCents(row.amountCents),
            description: row.description || 'Imported Expense',
            expense_date: row.date,
            wallet_id: walletId,
            category_id: matchedCat?.id || defaultCategoryId || null,
            payment_method_id: matchedPm?.id || defaultPaymentMethodId || null,
            expense_class: 'non_essential',
          });
        }
      });

      let expInserted = 0;
      let incInserted = 0;
      const errors = [];

      if (expensePayloads.length > 0 && typeof insertExpensesBatch === 'function') {
        const expRes = await insertExpensesBatch(expensePayloads, { defaultWalletId: walletId });
        expInserted = Number(expRes?.insertedCount || 0);
        if (expRes?.error) errors.push(`Expenses: ${expRes.error}`);
      }

      if (incomePayloads.length > 0 && typeof importIncomeBatch === 'function') {
        const incRes = await importIncomeBatch(incomePayloads);
        incInserted = Number(incRes?.insertedCount || 0);
        if (incRes?.error) errors.push(`Income: ${incRes.error}`);
      }

      setImportResult({
        ok: errors.length === 0,
        expensesInserted: expInserted,
        incomeInserted: incInserted,
        errors,
      });
      window.dispatchEvent(new Event('moneytracker:refresh-data'));
      onImportComplete?.({ expensesInserted: expInserted, incomeInserted: incInserted, errors });
    } catch (err) {
      setImportError(err?.message || 'Import failed.');
    } finally {
      setImporting(false);
    }
  };

  return (
    <AnimatePresence>
      {isOpen && (
        <motion.div
          className="csv-backdrop"
          onClick={(e) => {
            if (e.target === e.currentTarget && !importing) onClose();
          }}
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          exit={{ opacity: 0 }}
          transition={{ duration: 0.18 }}
        >
          <motion.div
            role="dialog"
            aria-modal="true"
            aria-labelledby={titleId}
            className="csv-panel"
            initial={{ opacity: 0, y: 14, scale: 0.97 }}
            animate={{ opacity: 1, y: 0, scale: 1 }}
            exit={{ opacity: 0, y: 10, scale: 0.97 }}
            transition={{ duration: 0.22, ease: [0.16, 1, 0.3, 1] }}
          >
            <div className="csv-header">
              <div className="csv-title-wrap">
                <span className="csv-header-icon" aria-hidden="true">
                  <FileSpreadsheet size={18} />
                </span>
                <div>
                  <h2 id={titleId}>Import Bank / GCash CSV</h2>
                  <p className="csv-subtitle">
                    Review statement rows, override column mapping, and skip duplicates automatically.
                  </p>
                </div>
              </div>
              <button
                type="button"
                className="csv-close-btn"
                onClick={onClose}
                disabled={importing}
                aria-label="Close CSV import dialog"
              >
                <X size={18} aria-hidden="true" />
              </button>
            </div>

            <div className="csv-body">
              <div className="csv-source-row">
                <button
                  type="button"
                  className="csv-btn-secondary"
                  disabled={importing}
                  onClick={() => fileInputRef.current?.click()}
                >
                  <Upload size={14} aria-hidden="true" />
                  <span>{fileName || 'Upload CSV File'}</span>
                </button>
                <input
                  ref={fileInputRef}
                  type="file"
                  accept=".csv,text/csv"
                  className="sr-only"
                  onChange={handleFileChange}
                  aria-label="Upload statement CSV file"
                />
                {parsed && (
                  <button
                    type="button"
                    className="csv-btn-ghost"
                    disabled={importing}
                    onClick={() => {
                      setParsed(null);
                      setRawCsv('');
                      setFileName('');
                      setSelectedSet(new Set());
                      setImportResult(null);
                    }}
                  >
                    Clear &amp; Start Over
                  </button>
                )}
              </div>

              {!parsed && (
                <div className="csv-paste-box">
                  <label htmlFor={`csv-paste-${uid}`}>Or paste CSV content directly</label>
                  <textarea
                    id={`csv-paste-${uid}`}
                    rows={6}
                    value={rawCsv}
                    onChange={(e) => setRawCsv(e.target.value)}
                    placeholder="Date,Description,Amount,Type&#10;2026-12-20,Jollibee,245.00,expense&#10;2026-12-21,Payroll,25000.00,income"
                  />
                  <div className="csv-paste-actions">
                    <button
                      type="button"
                      className="csv-btn-primary"
                      disabled={!rawCsv.trim()}
                      onClick={() => applyParsed(rawCsv, 'Pasted CSV')}
                    >
                      <ClipboardPaste size={14} aria-hidden="true" />
                      <span>Parse Statement</span>
                    </button>
                  </div>
                </div>
              )}

              {importError && (
                <div className="csv-alert is-error" role="alert">
                  <AlertTriangle size={16} aria-hidden="true" />
                  <span>{importError}</span>
                </div>
              )}

              {parsed && parsed.errors?.length > 0 && (
                <div className="csv-alert is-warning" role="status">
                  <AlertTriangle size={16} aria-hidden="true" />
                  <div>
                    <strong>Column detection notes</strong>
                    <span>{parsed.errors.join(' ')} — adjust the dropdowns below to map columns.</span>
                  </div>
                </div>
              )}

              {parsed && parsed.headers.length > 0 && (
                <>
                  <div className="csv-config-box">
                    <div className="csv-config-title">Column Mapping</div>
                    <div className="csv-map-grid">
                      {COLUMN_FIELDS.map((field) => (
                        <label key={field.key} className="csv-field">
                          <span>{field.label}</span>
                          <select
                            value={columnMap[field.key] ?? ''}
                            onChange={(e) => handleColumnOverride(field.key, e.target.value)}
                          >
                            <option value="">(None)</option>
                            {parsed.headers.map((h, i) => (
                              <option key={`${field.key}-${i}`} value={i}>
                                {h || `Column ${i + 1}`}
                              </option>
                            ))}
                          </select>
                        </label>
                      ))}
                    </div>

                    <div className="csv-defaults-grid">
                      <label className="csv-field">
                        <span>Default Category</span>
                        <select
                          value={defaultCategoryId}
                          onChange={(e) => setDefaultCategoryId(e.target.value)}
                        >
                          <option value="">Uncategorized</option>
                          {categories.map((c) => (
                            <option key={c.id} value={c.id}>
                              {c.name}
                            </option>
                          ))}
                        </select>
                      </label>

                      <label className="csv-field">
                        <span>Default Payment Method</span>
                        <select
                          value={defaultPaymentMethodId}
                          onChange={(e) => setDefaultPaymentMethodId(e.target.value)}
                        >
                          <option value="">None</option>
                          {paymentMethods.map((p) => (
                            <option key={p.id} value={p.id}>
                              {p.label}
                            </option>
                          ))}
                        </select>
                      </label>

                      {wallets.length > 0 && (
                        <label className="csv-field">
                          <span>Wallet</span>
                          <select
                            value={defaultWalletId}
                            onChange={(e) => setDefaultWalletId(e.target.value)}
                          >
                            {wallets.map((w) => (
                              <option key={w.id} value={w.id}>
                                {w.name}
                              </option>
                            ))}
                          </select>
                        </label>
                      )}
                    </div>
                  </div>

                  <div className="csv-preview-toolbar">
                    <div className="csv-stat-pills tabular-nums">
                      <span className="csv-pill">{stats.total} rows</span>
                      <span className="csv-pill is-selected">{stats.selectedCount} selected</span>
                      {stats.dupCount > 0 && (
                        <span className="csv-pill is-dup">{stats.dupCount} duplicates</span>
                      )}
                      {stats.errCount > 0 && (
                        <span className="csv-pill is-err">{stats.errCount} errors</span>
                      )}
                    </div>

                    <div className="csv-quick-actions">
                      <button
                        type="button"
                        className="csv-btn-ghost"
                        onClick={() => {
                          const s = new Set();
                          detectedRows.forEach((r) => {
                            if (!r.error) s.add(r.rowIndex);
                          });
                          setSelectedSet(s);
                        }}
                      >
                        Select Valid
                      </button>
                      <button
                        type="button"
                        className="csv-btn-ghost"
                        onClick={() => {
                          const s = new Set();
                          detectedRows.forEach((r) => {
                            if (!r.error && !r.isDuplicate) s.add(r.rowIndex);
                          });
                          setSelectedSet(s);
                        }}
                      >
                        Skip Duplicates
                      </button>
                      <button
                        type="button"
                        className="csv-btn-ghost"
                        onClick={() => setSelectedSet(new Set())}
                      >
                        Clear
                      </button>
                    </div>
                  </div>

                  <div className="csv-table-wrap">
                    <table className="csv-table">
                      <thead>
                        <tr>
                          <th className="csv-col-check">
                            <span className="sr-only">Include row</span>
                          </th>
                          <th>Date</th>
                          <th>Description</th>
                          <th>Type</th>
                          <th className="csv-col-right">Amount</th>
                          <th>Status</th>
                        </tr>
                      </thead>
                      <tbody>
                        {detectedRows.map((row) => {
                          const checked = !row.error && selectedSet.has(row.rowIndex);
                          return (
                            <tr
                              key={row.rowIndex}
                              className={`${row.error ? 'is-error' : row.isDuplicate ? 'is-dup' : ''}`}
                            >
                              <td className="csv-col-check">
                                <input
                                  type="checkbox"
                                  checked={checked}
                                  disabled={Boolean(row.error) || importing}
                                  onChange={() => toggleRow(row.rowIndex)}
                                  aria-label={`Import row ${row.rowIndex}`}
                                />
                              </td>
                              <td className="tabular-nums csv-nowrap">{row.date || '—'}</td>
                              <td className="csv-desc-cell">
                                {row.description || <span className="csv-muted">No description</span>}
                                {row.error && <div className="csv-row-err">{row.error}</div>}
                              </td>
                              <td>
                                <span
                                  className={`csv-type-badge ${
                                    row.type === 'income' ? 'is-income' : 'is-expense'
                                  }`}
                                >
                                  {row.type === 'income' ? 'Income' : 'Expense'}
                                </span>
                              </td>
                              <td className="csv-col-right tabular-nums csv-nowrap">
                                {row.amountCents > 0 ? formatCurrency(row.amount) : '—'}
                              </td>
                              <td>
                                {row.error ? (
                                  <span className="csv-status-badge is-err">Error</span>
                                ) : row.isDuplicate ? (
                                  <span className="csv-status-badge is-dup">Duplicate</span>
                                ) : (
                                  <span className="csv-status-badge is-new">New</span>
                                )}
                              </td>
                            </tr>
                          );
                        })}
                      </tbody>
                    </table>
                  </div>
                </>
              )}

              {importResult && (
                <div
                  className={`csv-alert ${importResult.ok ? 'is-ok' : 'is-error'}`}
                  role="status"
                >
                  {importResult.ok ? (
                    <CheckCircle2 size={16} aria-hidden="true" />
                  ) : (
                    <AlertTriangle size={16} aria-hidden="true" />
                  )}
                  <div>
                    <strong>
                      {importResult.ok ? 'Import complete' : 'Import finished with errors'}
                    </strong>
                    <span className="tabular-nums">
                      {' '}
                      {importResult.expensesInserted} expense(s), {importResult.incomeInserted}{' '}
                      income row(s) added.
                    </span>
                    {importResult.errors.length > 0 && (
                      <ul>
                        {importResult.errors.map((e, i) => (
                          <li key={i}>{e}</li>
                        ))}
                      </ul>
                    )}
                  </div>
                </div>
              )}
            </div>

            <div className="csv-footer">
              <button
                type="button"
                className="csv-btn-secondary"
                onClick={onClose}
                disabled={importing}
              >
                {importResult ? 'Done' : 'Cancel'}
              </button>

              {!importResult && parsed && (
                <button
                  type="button"
                  className="csv-btn-primary"
                  disabled={importing || stats.selectedCount === 0}
                  onClick={handleImport}
                >
                  {importing
                    ? 'Importing...'
                    : `Import ${stats.selectedCount} Row${stats.selectedCount === 1 ? '' : 's'}`}
                </button>
              )}
            </div>
          </motion.div>
        </motion.div>
      )}
    </AnimatePresence>
  );
};

export default CsvImportModal;
