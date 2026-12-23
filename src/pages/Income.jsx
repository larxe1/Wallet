import React, { useState, useEffect, useMemo } from 'react';
import { useSearchParams } from 'react-router-dom';
import { motion } from 'motion/react';
import {
  Plus,
  Search,
  X,
  Pencil,
  Copy,
  Trash2,
  TrendingUp,
  ArrowUpDown,
  CalendarClock,
  RotateCcw,
  AlertCircle,
  RefreshCw,
} from 'lucide-react';
import { useIncome } from '../hooks/useIncome';
import { useRecurring } from '../hooks/useRecurring';
import { useWallets } from '../hooks/useWallets';
import { useBudgetPlan } from '../hooks/useBudgetPlan';
import { useFeedback } from '../context/FeedbackContext';
import { formatCurrency, formatDate } from '../utils/format';
import { computeBudgetPlan, resolveIncomeAllocation, todayLocalYmd } from '../utils/budgetMath';
import {
  LEDGER_START_MONTH,
  LEDGER_START_YEAR,
  clampToLedgerStart,
} from '../utils/ledgerStart';
import IncomeForm from '../components/IncomeForm';
import MonthSelector from '../components/MonthSelector';
import './Income.css';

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

const Income = () => {
  const currentDate = new Date();
  const initialPeriod = clampToLedgerStart(
    currentDate.getMonth(),
    currentDate.getFullYear(),
  );
  const [searchParams, setSearchParams] = useSearchParams();
  const urlQuery = searchParams.get('q') || '';
  const urlMonthParam = searchParams.get('month');
  const urlYearParam = searchParams.get('year');

  const [selectedMonth, setSelectedMonth] = useState(() => {
    if (urlMonthParam !== null && urlYearParam !== null) {
      const m = Number(urlMonthParam);
      const y = Number(urlYearParam);
      if (Number.isInteger(m) && m >= 0 && m <= 11 && Number.isInteger(y)) {
        return clampToLedgerStart(m, y).month;
      }
    }
    return initialPeriod.month;
  });
  const [selectedYear, setSelectedYear] = useState(() => {
    if (urlMonthParam !== null && urlYearParam !== null) {
      const m = Number(urlMonthParam);
      const y = Number(urlYearParam);
      if (Number.isInteger(m) && m >= 0 && m <= 11 && Number.isInteger(y)) {
        return clampToLedgerStart(m, y).year;
      }
    }
    return initialPeriod.year;
  });
  const [searchQuery, setSearchQuery] = useState(urlQuery);
  const [sortOrder, setSortOrder] = useState('date_desc');
  const [isFormOpen, setIsFormOpen] = useState(false);
  const [editingIncome, setEditingIncome] = useState(null);

  const { income, loading, error, fetchIncome, deleteIncome, addIncome, updateIncome } = useIncome(
    selectedMonth,
    selectedYear,
  );
  const { recurring } = useRecurring();
  const { wallets } = useWallets();
  const { sinkingFunds } = useBudgetPlan(selectedMonth, selectedYear);
  const { showToast } = useFeedback();

  const sinkingFundMap = useMemo(() => {
    const map = new Map();
    (sinkingFunds || []).forEach((sf) => map.set(sf.id, sf.name));
    return map;
  }, [sinkingFunds]);

  const formatAllocationBadge = (inc) => {
    const alloc = resolveIncomeAllocation(inc);
    if (alloc === 'budget') return { text: 'Budget', cls: 'is-budget' };
    if (alloc === 'wants') return { text: 'Wants', cls: 'is-wants' };
    if (alloc === 'emergency') return { text: 'Emergency', cls: 'is-emergency' };
    if (alloc === 'grocery') {
      return {
        text: 'Grocery',
        cls: 'is-grocery',
        style: {
          background: 'rgba(56, 189, 248, 0.14)',
          color: '#38BDF8',
        },
      };
    }
    if (alloc === 'utilities') {
      return {
        text: 'Utilities / Bills',
        cls: 'is-utilities',
        style: {
          background: 'rgba(45, 212, 191, 0.14)',
          color: '#2DD4BF',
        },
      };
    }
    if (alloc === 'next_month') {
      return {
        text: 'Next Month',
        cls: 'is-next-month',
        style: {
          background: 'rgba(240, 180, 74, 0.16)',
          color: '#F0B44A',
        },
      };
    }
    if (alloc === 'sinking') {
      const name = sinkingFundMap.get(inc.sinking_fund_id);
      return { text: name ? `Sinking · ${name}` : 'Sinking', cls: 'is-sinking' };
    }
    if (alloc === 'split') {
      const s = inc.allocation_splits || {};
      const parts = [];
      if (Number(s.wants) > 0) parts.push('Wants');
      if (Number(s.grocery) > 0) parts.push('Grocery');
      if (Number(s.utilities) > 0) parts.push('Utilities');
      if (Number(s.emergency) > 0) parts.push('EF');
      if (Number(s.sinking) > 0) parts.push('Sinking');
      if (Number(s.next_month) > 0) parts.push('Next Mo');
      const text =
        parts.length === 1 || parts.length === 2
          ? `Split · ${parts.join(' + ')}`
          : 'Custom Split';
      return {
        text,
        cls: 'is-split',
        style: {
          background: 'rgba(40, 201, 145, 0.16)',
          color: '#35D49A',
          border: '1px solid rgba(40, 201, 145, 0.28)',
        },
      };
    }
    return { text: 'Unassigned', cls: 'is-exclude' };
  };

  useEffect(() => {
    setSearchQuery(urlQuery);
  }, [urlQuery]);

  useEffect(() => {
    if (urlMonthParam !== null && urlYearParam !== null) {
      const m = Number(urlMonthParam);
      const y = Number(urlYearParam);
      if (Number.isInteger(m) && m >= 0 && m <= 11 && Number.isInteger(y)) {
        const clamped = clampToLedgerStart(m, y);
        setSelectedMonth(clamped.month);
        setSelectedYear(clamped.year);
      }
    }
  }, [urlMonthParam, urlYearParam]);

  const handleEdit = (inc) => {
    setEditingIncome(inc);
    setIsFormOpen(true);
  };

  const handleDuplicate = (inc) => {
    setEditingIncome({
      amount: inc.amount,
      description: inc.description || '',
      wallet_id: inc.wallet_id || '',
      income_date: todayLocalYmd(),
      budget_allocation: inc.budget_allocation || 'exclude',
      sinking_fund_id: inc.sinking_fund_id || null,
      allocation_splits: inc.allocation_splits || null,
      recurring_id: null,
    });
    setIsFormOpen(true);
  };

  const handleDelete = async (inc) => {
    const snapshot = {
      amount: inc.amount,
      description: inc.description || '',
      wallet_id: inc.wallet_id,
      income_date: inc.income_date,
      budget_allocation: inc.budget_allocation || 'exclude',
      sinking_fund_id: inc.sinking_fund_id || null,
      allocation_splits: inc.allocation_splits || null,
      recurring_id: inc.recurring_id || null,
    };

    const result = await deleteIncome(inc.id);
    if (result?.error) {
      showToast(`Failed to delete income: ${result.error}`, 'error');
      return;
    }

    showToast('Income deleted', 'info', {
      actionLabel: 'Undo',
      onAction: async () => {
        const restoreRes = await addIncome(snapshot);
        if (restoreRes?.error) {
          showToast(`Could not restore income: ${restoreRes.error}`, 'error');
        } else {
          showToast('Income restored', 'success');
        }
      },
    });
  };

  const handleCloseForm = () => {
    setIsFormOpen(false);
    setEditingIncome(null);
  };

  const handleClearSearch = () => {
    setSearchQuery('');
    if (searchParams.has('q')) {
      const next = new URLSearchParams(searchParams);
      next.delete('q');
      setSearchParams(next, { replace: true });
    }
  };

  const handleResetFilters = () => {
    handleClearSearch();
  };

  const hasActiveFilters = Boolean(searchQuery.trim());

  const filteredIncome = useMemo(() => {
    const query = searchQuery.trim().toLowerCase();
    const list = income.filter((inc) => {
      if (!query) return true;

      const alloc = resolveIncomeAllocation(inc);
      const allocKeywords = [];
      if (alloc === 'wants') allocKeywords.push('wants');
      else if (alloc === 'emergency') allocKeywords.push('emergency');
      else if (alloc === 'grocery') allocKeywords.push('grocery');
      else if (alloc === 'utilities') allocKeywords.push('utilities', 'bills');
      else if (alloc === 'budget') allocKeywords.push('budget', 'monthly budget');
      else if (alloc === 'next_month') allocKeywords.push('next month');
      else if (alloc === 'sinking') allocKeywords.push('sinking', 'sinking fund');
      else if (alloc === 'split') {
        allocKeywords.push('split');
        const s = inc.allocation_splits || {};
        if (Number(s.wants) > 0) allocKeywords.push('wants');
        if (Number(s.grocery) > 0) allocKeywords.push('grocery');
        if (Number(s.utilities) > 0) allocKeywords.push('utilities', 'bills');
        if (Number(s.emergency) > 0) allocKeywords.push('emergency');
        if (Number(s.sinking) > 0) allocKeywords.push('sinking');
        if (Number(s.next_month) > 0) allocKeywords.push('next month');
        if (s.sinking_fund_id) {
          const splitFundName = sinkingFundMap.get(s.sinking_fund_id);
          if (splitFundName) allocKeywords.push(splitFundName);
        }
      } else {
        allocKeywords.push('cash only', 'exclude', 'unassigned', 'decide later');
      }

      if (inc.sinking_fund_id) {
        const fundName = sinkingFundMap.get(inc.sinking_fund_id);
        if (fundName) allocKeywords.push(fundName);
      }

      const haystack = [
        inc.description,
        String(inc.amount),
        formatCurrency(inc.amount),
        ...allocKeywords,
      ]
        .filter(Boolean)
        .join(' ')
        .toLowerCase();
      return haystack.includes(query);
    });

    list.sort((a, b) => {
      if (sortOrder === 'date_desc') {
        const dateCmp = (b.income_date || '').localeCompare(a.income_date || '');
        if (dateCmp !== 0) return dateCmp;
        const createdCmp = compareCreatedAt(a.created_at, b.created_at, true);
        if (createdCmp !== 0) return createdCmp;
        return String(a.id || '').localeCompare(String(b.id || ''));
      }
      if (sortOrder === 'date_asc') {
        const dateCmp = (a.income_date || '').localeCompare(b.income_date || '');
        if (dateCmp !== 0) return dateCmp;
        const createdCmp = compareCreatedAt(a.created_at, b.created_at, false);
        if (createdCmp !== 0) return createdCmp;
        return String(a.id || '').localeCompare(String(b.id || ''));
      }
      if (sortOrder === 'amount_desc') return Number(b.amount) - Number(a.amount);
      if (sortOrder === 'amount_asc') return Number(a.amount) - Number(b.amount);
      return 0;
    });

    return list;
  }, [income, searchQuery, sortOrder, sinkingFundMap]);

  const totalAmount = useMemo(
    () => filteredIncome.reduce((sum, i) => sum + Number(i.amount || 0), 0),
    [filteredIncome],
  );

  const expectedRemaining = useMemo(
    () =>
      computeBudgetPlan({
        year: selectedYear,
        month: selectedMonth + 1,
        monthIncome: income,
        recurring,
      }).unpostedRecurringIncome,
    [selectedYear, selectedMonth, income, recurring],
  );

  return (
    <div className="income-page">
      <header className="inc-header">
        <h1>Income</h1>
        <div className="inc-header-actions">
          <MonthSelector
            month={selectedMonth}
            year={selectedYear}
            minMonth={LEDGER_START_MONTH}
            minYear={LEDGER_START_YEAR}
            onChange={(m, y) => {
              setSelectedMonth(m);
              setSelectedYear(y);
            }}
          />
          <button
            type="button"
            className="inc-add-btn"
            onClick={() => {
              setEditingIncome(null);
              setIsFormOpen(true);
            }}
          >
            <Plus size={16} strokeWidth={2.4} aria-hidden="true" />
            <span>Add Income</span>
          </button>
        </div>
      </header>

      {error && (
        <div className="inc-error-banner" role="alert">
          <div className="inc-error-copy">
            <AlertCircle size={18} aria-hidden="true" />
            <div>
              <strong>Unable to load income</strong>
              <span>{error}</span>
            </div>
          </div>
          <button
            type="button"
            className="inc-retry-btn"
            onClick={() => fetchIncome({ month: selectedMonth + 1, year: selectedYear })}
          >
            <RefreshCw size={14} aria-hidden="true" />
            <span>Retry</span>
          </button>
        </div>
      )}

      <section className="inc-kpi-strip" aria-label="Income summary">
        <div className="inc-kpi-card">
          <div className="inc-kpi-top">
            <span className="inc-kpi-label">
              {hasActiveFilters ? 'Matching Total' : 'Total Income'}
            </span>
            <span className="inc-kpi-icon inc-kpi-icon--emerald" aria-hidden="true">
              <TrendingUp size={16} />
            </span>
          </div>
          <div className="inc-kpi-value inc-kpi-value--emerald">
            {formatCurrency(totalAmount)}
          </div>
        </div>

        <div className="inc-kpi-card">
          <div className="inc-kpi-top">
            <span className="inc-kpi-label">Expected Remaining</span>
            <span className="inc-kpi-icon inc-kpi-icon--violet" aria-hidden="true">
              <CalendarClock size={16} />
            </span>
          </div>
          <div className="inc-kpi-value">{formatCurrency(expectedRemaining)}</div>
        </div>
      </section>

      <section className="inc-filters-panel" aria-label="Income filters">
        <div className="inc-controls-row">
          <div className="inc-search-wrap">
            <Search size={15} className="inc-search-icon" aria-hidden="true" />
            <input
              type="search"
              className="inc-search-input"
              placeholder="Search description, allocation, sinking fund..."
              aria-label="Search income"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
            />
            {searchQuery && (
              <button
                type="button"
                className="inc-search-clear"
                onClick={handleClearSearch}
                aria-label="Clear search"
              >
                <X size={14} />
              </button>
            )}
          </div>

          <div className="inc-sort-wrap">
            <ArrowUpDown size={14} className="inc-sort-icon" aria-hidden="true" />
            <select
              className="inc-sort-select"
              aria-label="Sort income"
              value={sortOrder}
              onChange={(e) => setSortOrder(e.target.value)}
            >
              <option value="date_desc">Date (Newest First)</option>
              <option value="date_asc">Date (Oldest First)</option>
              <option value="amount_desc">Amount (Highest First)</option>
              <option value="amount_asc">Amount (Lowest First)</option>
            </select>
          </div>

          {hasActiveFilters && (
            <button
              type="button"
              className="inc-reset-btn"
              onClick={handleResetFilters}
            >
              <RotateCcw size={14} aria-hidden="true" />
              <span>Reset filters</span>
            </button>
          )}
        </div>
      </section>

      {loading && income.length === 0 ? (
        <div className="inc-table-shell">
          <div className="inc-skeleton-list" aria-busy="true" aria-label="Loading income">
            {[0, 1, 2, 3].map((row) => (
              <div key={row} className="inc-skeleton-row skeleton" />
            ))}
          </div>
        </div>
      ) : filteredIncome.length === 0 ? (
        <div className="inc-empty-card">
          <div className="inc-empty-icon" aria-hidden="true">
            <TrendingUp size={26} />
          </div>
          <h2>No income found</h2>
          <p>
            {hasActiveFilters
              ? 'No income records match your active search.'
              : 'No income recorded for this month yet.'}
          </p>
          {hasActiveFilters ? (
            <button type="button" className="inc-secondary-btn" onClick={handleResetFilters}>
              Clear filters
            </button>
          ) : (
            <button
              type="button"
              className="inc-add-btn"
              onClick={() => setIsFormOpen(true)}
            >
              <Plus size={16} strokeWidth={2.4} aria-hidden="true" />
              <span>Add first income</span>
            </button>
          )}
        </div>
      ) : (
        <>
          <div className="inc-table-shell">
            <table className="inc-table">
              <thead>
                <tr>
                  <th>Date</th>
                  <th>Description</th>
                  <th className="inc-col-right">Amount</th>
                  <th className="inc-col-right">Actions</th>
                </tr>
              </thead>
              <tbody>
                {filteredIncome.map((inc, idx) => (
                  <motion.tr
                    key={inc.id}
                    initial={{ opacity: 0, y: 6 }}
                    animate={{ opacity: 1, y: 0 }}
                    transition={{
                      duration: 0.2,
                      delay: Math.min(idx * 0.02, 0.2),
                      ease: [0.16, 1, 0.3, 1],
                    }}
                  >
                    <td className="inc-date-cell">
                      {formatDate(inc.income_date, 'MMM dd, yyyy')}
                    </td>
                    <td className="inc-desc-cell">
                      <div className="inc-desc-wrap">
                        <span>
                          {inc.description || (
                            <span className="inc-muted-text">No description</span>
                          )}
                        </span>
                        {(() => {
                          const badge = formatAllocationBadge(inc);
                          return (
                            <span
                              className={`inc-alloc-pill ${badge.cls}`}
                              style={badge.style}
                            >
                              {badge.text}
                            </span>
                          );
                        })()}
                      </div>
                    </td>
                    <td className="inc-col-right inc-amount-cell">
                      +{formatCurrency(inc.amount)}
                    </td>
                    <td className="inc-col-right">
                      <div className="inc-row-actions">
                        <button
                          type="button"
                          className="inc-icon-btn inc-icon-btn--dup"
                          onClick={() => handleDuplicate(inc)}
                          aria-label={`Duplicate ${inc.description || 'income'}`}
                          title="Duplicate income"
                        >
                          <Copy size={14} />
                        </button>
                        <button
                          type="button"
                          className="inc-icon-btn inc-icon-btn--edit"
                          onClick={() => handleEdit(inc)}
                          aria-label={`Edit ${inc.description || 'income'}`}
                          title="Edit income"
                        >
                          <Pencil size={15} />
                        </button>
                        <button
                          type="button"
                          className="inc-icon-btn inc-icon-btn--delete"
                          onClick={() => handleDelete(inc)}
                          aria-label={`Delete ${inc.description || 'income'}`}
                          title="Delete income"
                        >
                          <Trash2 size={15} />
                        </button>
                      </div>
                    </td>
                  </motion.tr>
                ))}
              </tbody>
              <tfoot>
                <tr>
                  <td colSpan={2} className="inc-total-label">
                    Total
                  </td>
                  <td className="inc-col-right inc-total-value">
                    +{formatCurrency(totalAmount)}
                  </td>
                  <td />
                </tr>
              </tfoot>
            </table>
          </div>

          <div className="inc-mobile-list" aria-label="Income list">
            {filteredIncome.map((inc, idx) => (
              <motion.article
                key={inc.id}
                className="inc-mobile-card"
                initial={{ opacity: 0, y: 6 }}
                animate={{ opacity: 1, y: 0 }}
                transition={{
                  duration: 0.2,
                  delay: Math.min(idx * 0.02, 0.2),
                  ease: [0.16, 1, 0.3, 1],
                }}
              >
                <div className="inc-mobile-top">
                  <div className="inc-mobile-title">
                    {inc.description || (
                      <span className="inc-muted-text">No description</span>
                    )}
                  </div>
                  <div className="inc-mobile-amount">+{formatCurrency(inc.amount)}</div>
                </div>

                <div className="inc-mobile-bottom">
                  <div className="inc-mobile-meta">
                    <span className="inc-mobile-date">
                      {formatDate(inc.income_date, 'MMM dd, yyyy')}
                    </span>
                    {(() => {
                      const badge = formatAllocationBadge(inc);
                      return (
                        <span className={`inc-alloc-pill ${badge.cls}`} style={badge.style}>
                          {badge.text}
                        </span>
                      );
                    })()}
                  </div>

                  <div className="inc-row-actions">
                    <button
                      type="button"
                      className="inc-icon-btn inc-icon-btn--dup"
                      onClick={() => handleDuplicate(inc)}
                      aria-label={`Duplicate ${inc.description || 'income'}`}
                      title="Duplicate income"
                    >
                      <Copy size={14} />
                    </button>
                    <button
                      type="button"
                      className="inc-icon-btn inc-icon-btn--edit"
                      onClick={() => handleEdit(inc)}
                      aria-label={`Edit ${inc.description || 'income'}`}
                    >
                      <Pencil size={15} />
                    </button>
                    <button
                      type="button"
                      className="inc-icon-btn inc-icon-btn--delete"
                      onClick={() => handleDelete(inc)}
                      aria-label={`Delete ${inc.description || 'income'}`}
                    >
                      <Trash2 size={15} />
                    </button>
                  </div>
                </div>
              </motion.article>
            ))}

            <div className="inc-mobile-total">
              <span>Total</span>
              <span className="inc-mobile-total-val">+{formatCurrency(totalAmount)}</span>
            </div>
          </div>
        </>
      )}

      <IncomeForm
        isOpen={isFormOpen}
        income={editingIncome}
        onClose={handleCloseForm}
        onSave={async (data, options = {}) => {
          const isEditingExisting = Boolean(editingIncome?.id);
          if (isEditingExisting) {
            const res = await updateIncome(editingIncome.id, data);
            if (res?.error) {
              showToast(`Failed to update income: ${res.error}`, 'error');
              return;
            }
            showToast('Income updated', 'success');
          } else {
            const res = await addIncome(data);
            if (res?.error) {
              showToast(`Failed to add income: ${res.error}`, 'error');
              return;
            }
            showToast('Income added', 'success');
          }
          if (!options?.keepOpen) {
            handleCloseForm();
          }
        }}
        wallets={wallets}
        sinkingFunds={sinkingFunds}
      />
    </div>
  );
};

export default Income;
