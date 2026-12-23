import React, { useEffect, useId, useMemo, useState } from 'react';
import { motion, AnimatePresence } from 'motion/react';
import {
  Search,
  X,
  Download,
  Receipt,
  TrendingUp,
  ArrowUpRight,
  Calendar,
  RotateCcw,
  Globe,
} from 'lucide-react';
import { useCategories } from '../hooks/useCategories';
import { usePaymentMethods } from '../hooks/usePaymentMethods';
import { useWallets } from '../hooks/useWallets';
import { useFeedback } from '../context/FeedbackContext';
import { buildTransactionsCsv } from '../utils/dataSafetyExport';
import { fromCents, toCents, todayLocalYmd } from '../utils/budgetMath';
import { formatCurrency, formatDate } from '../utils/format';
import { LEDGER_START_MONTH, LEDGER_START_YEAR } from '../utils/ledgerStart';
import MultiSelectDropdown from './MultiSelectDropdown';
import CategoryIcon from './CategoryIcon';
import './GlobalSearchModal.css';

function compareCreatedAt(aVal, bVal, descending = true) {
  const aStr = String(aVal || '').trim();
  const bStr = String(bVal || '').trim();
  if (!aStr && !bStr) return 0;
  if (!aStr) return 1;
  if (!bStr) return -1;
  const aMs = Date.parse(aStr);
  const bMs = Date.parse(bStr);
  if (Number.isFinite(aMs) && Number.isFinite(bMs)) {
    if (aMs !== bMs) return descending ? bMs - aMs : aMs - bMs;
    return 0;
  }
  return descending ? bStr.localeCompare(aStr) : aStr.localeCompare(bStr);
}

function downloadCsvFile(csvString, filename) {
  const blob = new Blob(['\uFEFF' + csvString], { type: 'text/csv;charset=utf-8;' });
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = filename;
  document.body.appendChild(link);
  link.click();
  document.body.removeChild(link);
  URL.revokeObjectURL(url);
}

const GlobalSearchModalContent = ({
  initialQuery = '',
  onClose,
  onNavigate,
  fetchAllExpenses,
  fetchAllIncome,
}) => {
  const uid = useId();
  const titleId = `global-search-title-${uid}`;
  const queryInputId = `global-search-input-${uid}`;
  const fromDateId = `global-search-from-${uid}`;
  const toDateId = `global-search-to-${uid}`;

  const { categories } = useCategories();
  const { paymentMethods } = usePaymentMethods();
  const { wallets } = useWallets();
  const { showToast } = useFeedback();

  const [allExpenses, setAllExpenses] = useState([]);
  const [allIncome, setAllIncome] = useState([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState(null);

  const [query, setQuery] = useState(initialQuery || '');
  const [typeFilter, setTypeFilter] = useState('all'); // 'all' | 'expense' | 'income'
  const [fromDate, setFromDate] = useState('');
  const [toDate, setToDate] = useState('');
  const [selectedCategoryIds, setSelectedCategoryIds] = useState(new Set());
  const [selectedPaymentMethodIds, setSelectedPaymentMethodIds] = useState(new Set());
  const [showAllRows, setShowAllRows] = useState(false);

  useEffect(() => {
    setQuery(initialQuery || '');
  }, [initialQuery]);

  useEffect(() => {
    let active = true;
    const loadAll = async () => {
      setLoading(true);
      setLoadError(null);
      try {
        const [expRes, incRes] = await Promise.all([
          fetchAllExpenses ? fetchAllExpenses() : Promise.resolve({ data: [], error: null }),
          fetchAllIncome ? fetchAllIncome() : Promise.resolve({ data: [], error: null }),
        ]);
        if (!active) return;
        if (expRes?.error || incRes?.error) {
          setLoadError(expRes?.error || incRes?.error || 'Failed to load transactions.');
        }
        setAllExpenses(Array.isArray(expRes?.data) ? expRes.data : []);
        setAllIncome(Array.isArray(incRes?.data) ? incRes.data : []);
      } catch (err) {
        if (active) setLoadError(err?.message || 'Failed to load transactions.');
      } finally {
        if (active) setLoading(false);
      }
    };
    loadAll();
    return () => {
      active = false;
    };
  }, [fetchAllExpenses, fetchAllIncome]);

  useEffect(() => {
    const handleKeyDown = (e) => {
      if (e.key === 'Escape') {
        onClose();
      }
    };
    document.addEventListener('keydown', handleKeyDown);
    return () => document.removeEventListener('keydown', handleKeyDown);
  }, [onClose]);

  const categoryMap = useMemo(() => {
    const m = new Map();
    (categories || []).forEach((c) => m.set(c.id, c));
    return m;
  }, [categories]);

  const paymentMethodMap = useMemo(() => {
    const m = new Map();
    (paymentMethods || []).forEach((p) => m.set(p.id, p));
    return m;
  }, [paymentMethods]);

  const walletMap = useMemo(() => {
    const m = new Map();
    (wallets || []).forEach((w) => m.set(w.id, w));
    return m;
  }, [wallets]);

  const { matchedRows, matchedExpenses, matchedIncome, totalSpent, totalIncome, netSum } =
    useMemo(() => {
      const q = query.trim().toLowerCase();
      const hasCatFilter = selectedCategoryIds.size > 0;
      const hasPmFilter = selectedPaymentMethodIds.size > 0;

      const expMatches = [];
      const incMatches = [];
      const rows = [];
      let spentCents = 0;
      let incomeCents = 0;

      if (typeFilter === 'all' || typeFilter === 'expense') {
        for (const exp of allExpenses || []) {
          if (!exp) continue;
          const date = String(exp.expense_date || '').slice(0, 10);
          if (fromDate && date < fromDate) continue;
          if (toDate && date > toDate) continue;
          if (hasCatFilter && !selectedCategoryIds.has(exp.category_id)) continue;
          if (hasPmFilter && !selectedPaymentMethodIds.has(exp.payment_method_id)) continue;

          const cat = categoryMap.get(exp.category_id);
          const pm = paymentMethodMap.get(exp.payment_method_id);
          const wallet = walletMap.get(exp.wallet_id);
          const catName = cat?.name || exp.categories?.name || '';
          const pmLabel = pm?.label || exp.payment_methods?.label || '';
          const walletName = wallet?.name || exp.wallets?.name || '';

          if (q) {
            const haystack = [
              exp.description,
              catName,
              pmLabel,
              walletName,
              date,
              String(exp.amount ?? ''),
              formatCurrency(exp.amount),
            ]
              .filter(Boolean)
              .join(' ')
              .toLowerCase();
            if (!haystack.includes(q)) continue;
          }

          const cents = toCents(exp.amount);
          spentCents += cents;
          expMatches.push(exp);
          rows.push({
            id: `exp-${exp.id}`,
            kind: 'expense',
            date,
            created_at: exp.created_at || '',
            title: exp.description || catName || 'Expense',
            categoryName: catName || 'Uncategorized',
            categoryIcon: cat?.icon || exp.categories?.icon || null,
            paymentMethodLabel: pmLabel,
            amount: Number(exp.amount || 0),
            raw: exp,
          });
        }
      }

      if ((typeFilter === 'all' || typeFilter === 'income') && !hasCatFilter && !hasPmFilter) {
        for (const inc of allIncome || []) {
          if (!inc) continue;
          const date = String(inc.income_date || '').slice(0, 10);
          if (fromDate && date < fromDate) continue;
          if (toDate && date > toDate) continue;

          const wallet = walletMap.get(inc.wallet_id);
          const walletName = wallet?.name || inc.wallets?.name || '';

          if (q) {
            const haystack = [
              inc.description,
              'income',
              inc.budget_allocation,
              walletName,
              date,
              String(inc.amount ?? ''),
              formatCurrency(inc.amount),
            ]
              .filter(Boolean)
              .join(' ')
              .toLowerCase();
            if (!haystack.includes(q)) continue;
          }

          const cents = toCents(inc.amount);
          incomeCents += cents;
          incMatches.push(inc);
          rows.push({
            id: `inc-${inc.id}`,
            kind: 'income',
            date,
            created_at: inc.created_at || '',
            title: inc.description || 'Income',
            categoryName: 'Income',
            categoryIcon: null,
            paymentMethodLabel: inc.budget_allocation ? `Alloc: ${inc.budget_allocation}` : '',
            amount: Number(inc.amount || 0),
            raw: inc,
          });
        }
      }

      rows.sort((a, b) => {
        if (b.date !== a.date) return b.date.localeCompare(a.date);
        const createdCmp = compareCreatedAt(a.created_at, b.created_at, true);
        if (createdCmp !== 0) return createdCmp;
        if (a.kind !== b.kind) return a.kind.localeCompare(b.kind);
        return String(a.id).localeCompare(String(b.id));
      });

      return {
        matchedRows: rows,
        matchedExpenses: expMatches,
        matchedIncome: incMatches,
        totalSpent: fromCents(spentCents),
        totalIncome: fromCents(incomeCents),
        netSum: fromCents(incomeCents - spentCents),
      };
    }, [
      allExpenses,
      allIncome,
      query,
      typeFilter,
      fromDate,
      toDate,
      selectedCategoryIds,
      selectedPaymentMethodIds,
      categoryMap,
      paymentMethodMap,
      walletMap,
    ]);

  const hasActiveFilters = Boolean(
    query.trim() ||
      typeFilter !== 'all' ||
      fromDate ||
      toDate ||
      selectedCategoryIds.size > 0 ||
      selectedPaymentMethodIds.size > 0,
  );

  const handleResetFilters = () => {
    setQuery('');
    setTypeFilter('all');
    setFromDate('');
    setToDate('');
    setSelectedCategoryIds(new Set());
    setSelectedPaymentMethodIds(new Set());
    setShowAllRows(false);
  };

  const handleRowClick = (row) => {
    const parts = String(row.date || '').split('-');
    const yearNum = Number(parts[0]);
    const month0 = Number(parts[1]) - 1;
    const isArchived =
      Number.isInteger(yearNum) &&
      Number.isInteger(month0) &&
      (yearNum < LEDGER_START_YEAR ||
        (yearNum === LEDGER_START_YEAR && month0 < LEDGER_START_MONTH));

    if (isArchived) {
      showToast(
        `Archived entry from ${formatDate(row.date, 'MMM yyyy')} (pre-Dec 2026 history is read-only here).`,
        'info',
      );
      return;
    }

    const searchQ = encodeURIComponent(row.raw?.description || row.categoryName || '');
    if (row.kind === 'expense') {
      const target =
        Number.isInteger(yearNum) && Number.isInteger(month0)
          ? `/expenses?month=${month0}&year=${yearNum}&q=${searchQ}`
          : `/expenses?q=${searchQ}`;
      onClose();
      onNavigate?.(target);
    } else {
      const incomeQ = encodeURIComponent(row.raw?.description || '');
      const target =
        Number.isInteger(yearNum) && Number.isInteger(month0)
          ? `/income?month=${month0}&year=${yearNum}&q=${incomeQ}`
          : `/income?q=${incomeQ}`;
      onClose();
      onNavigate?.(target);
    }
  };

  const handleExportCsv = () => {
    if (matchedRows.length === 0) {
      showToast('No matching transactions to export.', 'warning');
      return;
    }
    const csv = buildTransactionsCsv({
      expenses: matchedExpenses,
      income: matchedIncome,
      categories,
      paymentMethods,
      wallets,
    });
    const today = todayLocalYmd();
    downloadCsvFile(csv, `money-tracker-search-${today}.csv`);
    showToast(`Exported ${matchedRows.length} matching transactions to CSV`, 'success');
  };

  const visibleRows = showAllRows ? matchedRows : matchedRows.slice(0, 150);

  return (
    <motion.div
      className="ww-gs-backdrop"
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose();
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
        className="ww-gs-panel"
        initial={{ opacity: 0, y: 14, scale: 0.98 }}
        animate={{ opacity: 1, y: 0, scale: 1 }}
        exit={{ opacity: 0, y: 10, scale: 0.98 }}
        transition={{ duration: 0.2, ease: [0.16, 1, 0.3, 1] }}
      >
        <div className="ww-gs-header">
          <div className="ww-gs-title-wrap">
            <span className="ww-gs-badge-icon" aria-hidden="true">
              <Globe size={18} />
            </span>
            <div>
              <h2 id={titleId}>All-Time Global Search</h2>
              <p className="ww-gs-subtitle">
                Search every expense and income entry across all months
              </p>
            </div>
          </div>

          <button
            type="button"
            className="ww-gs-close"
            onClick={onClose}
            aria-label="Close global search"
          >
            <X size={18} />
          </button>
        </div>

        <div className="ww-gs-filters">
          <div className="ww-gs-search-row">
            <div className="ww-gs-input-wrap">
              <Search size={16} className="ww-gs-input-icon" aria-hidden="true" />
              <label htmlFor={queryInputId} className="sr-only">
                Search all transactions
              </label>
              <input
                id={queryInputId}
                type="search"
                className="ww-gs-search-input"
                placeholder="Search description, category, card, amount, or YYYY-MM-DD..."
                value={query}
                onChange={(e) => setQuery(e.target.value)}
                autoFocus
              />
              {query && (
                <button
                  type="button"
                  className="ww-gs-clear-btn"
                  onClick={() => setQuery('')}
                  aria-label="Clear search query"
                >
                  <X size={14} />
                </button>
              )}
            </div>

            <div className="ww-gs-type-pills" role="group" aria-label="Transaction type filter">
              {[
                { key: 'all', label: 'All' },
                { key: 'expense', label: 'Expenses' },
                { key: 'income', label: 'Income' },
              ].map((opt) => (
                <button
                  key={opt.key}
                  type="button"
                  className={`ww-gs-type-pill ${typeFilter === opt.key ? 'active' : ''}`}
                  aria-pressed={typeFilter === opt.key}
                  onClick={() => setTypeFilter(opt.key)}
                >
                  {opt.label}
                </button>
              ))}
            </div>
          </div>

          <div className="ww-gs-filter-grid">
            <div className="ww-gs-date-field">
              <label htmlFor={fromDateId}>
                <Calendar size={12} aria-hidden="true" /> From
              </label>
              <input
                id={fromDateId}
                type="date"
                value={fromDate}
                onChange={(e) => setFromDate(e.target.value)}
              />
            </div>

            <div className="ww-gs-date-field">
              <label htmlFor={toDateId}>
                <Calendar size={12} aria-hidden="true" /> To
              </label>
              <input
                id={toDateId}
                type="date"
                value={toDate}
                onChange={(e) => setToDate(e.target.value)}
              />
            </div>

            <MultiSelectDropdown
              options={categories.map((c) => ({ id: c.id, label: c.name }))}
              selectedIds={selectedCategoryIds}
              onChange={setSelectedCategoryIds}
              placeholder="All Categories"
            />

            <MultiSelectDropdown
              options={paymentMethods.map((p) => ({ id: p.id, label: p.label }))}
              selectedIds={selectedPaymentMethodIds}
              onChange={setSelectedPaymentMethodIds}
              placeholder="All Payment Methods"
            />
          </div>
        </div>

        <div className="ww-gs-summary-bar">
          <div className="ww-gs-summary-stats">
            <div className="ww-gs-stat">
              <span className="ww-gs-stat-label">Matches</span>
              <span className="ww-gs-stat-val tabular-nums">{matchedRows.length}</span>
            </div>
            <div className="ww-gs-stat">
              <span className="ww-gs-stat-label">Spent</span>
              <span className="ww-gs-stat-val is-danger tabular-nums">
                {formatCurrency(totalSpent)}
              </span>
            </div>
            <div className="ww-gs-stat">
              <span className="ww-gs-stat-label">Income</span>
              <span className="ww-gs-stat-val is-emerald tabular-nums">
                {formatCurrency(totalIncome)}
              </span>
            </div>
            <div className="ww-gs-stat">
              <span className="ww-gs-stat-label">Net Sum</span>
              <span
                className={`ww-gs-stat-val tabular-nums ${
                  netSum >= 0 ? 'is-emerald' : 'is-danger'
                }`}
              >
                {netSum >= 0 ? '+' : ''}
                {formatCurrency(netSum)}
              </span>
            </div>
          </div>

          <div className="ww-gs-summary-actions">
            {hasActiveFilters && (
              <button type="button" className="ww-gs-btn-ghost" onClick={handleResetFilters}>
                <RotateCcw size={13} aria-hidden="true" />
                <span>Reset</span>
              </button>
            )}
            <button
              type="button"
              className="ww-gs-btn-export"
              onClick={handleExportCsv}
              disabled={loading || matchedRows.length === 0}
            >
              <Download size={14} aria-hidden="true" />
              <span>Export Filtered CSV</span>
            </button>
          </div>
        </div>

        <div className="ww-gs-results">
          {loadError && (
            <div className="ww-gs-error" role="alert">
              {loadError}
            </div>
          )}

          {loading ? (
            <div className="ww-gs-empty">Loading all-time transaction history...</div>
          ) : matchedRows.length === 0 ? (
            <div className="ww-gs-empty">
              No transactions match your current filters.
            </div>
          ) : (
            <>
              <div className="ww-gs-list" role="list">
                {visibleRows.map((row) => (
                  <button
                    key={row.id}
                    type="button"
                    role="listitem"
                    className="ww-gs-row"
                    onClick={() => handleRowClick(row)}
                  >
                    <span
                      className={`ww-gs-row-icon ${
                        row.kind === 'income' ? 'is-income' : 'is-expense'
                      }`}
                      aria-hidden="true"
                    >
                      {row.categoryIcon ? (
                        <CategoryIcon
                          categoryName={row.categoryName}
                          storedIcon={row.categoryIcon}
                          size={15}
                        />
                      ) : row.kind === 'income' ? (
                        <TrendingUp size={15} />
                      ) : (
                        <Receipt size={15} />
                      )}
                    </span>

                    <span className="ww-gs-row-main">
                      <span className="ww-gs-row-title">{row.title}</span>
                      <span className="ww-gs-row-meta">
                        <span>{formatDate(row.date, 'MMM d, yyyy')}</span>
                        <span aria-hidden="true">·</span>
                        <span>{row.categoryName}</span>
                        {row.paymentMethodLabel && (
                          <>
                            <span aria-hidden="true">·</span>
                            <span>{row.paymentMethodLabel}</span>
                          </>
                        )}
                      </span>
                    </span>

                    <span className="ww-gs-row-right">
                      <span
                        className={`ww-gs-row-amount tabular-nums ${
                          row.kind === 'income' ? 'is-income' : 'is-expense'
                        }`}
                      >
                        {row.kind === 'income' ? '+' : '-'}
                        {formatCurrency(row.amount)}
                      </span>
                      <ArrowUpRight size={14} className="ww-gs-row-arrow" aria-hidden="true" />
                    </span>
                  </button>
                ))}
              </div>

              {!showAllRows && matchedRows.length > 150 && (
                <div className="ww-gs-more-wrap">
                  <button
                    type="button"
                    className="ww-gs-btn-ghost"
                    onClick={() => setShowAllRows(true)}
                  >
                    Show all {matchedRows.length} matching rows
                  </button>
                </div>
              )}
            </>
          )}
        </div>
      </motion.div>
    </motion.div>
  );
};

const GlobalSearchModal = ({ isOpen, ...props }) => (
  <AnimatePresence>
    {isOpen && <GlobalSearchModalContent {...props} />}
  </AnimatePresence>
);

export default GlobalSearchModal;
