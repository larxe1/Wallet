import React, { useState, useMemo, useEffect, useCallback } from 'react';
import { motion, AnimatePresence } from 'motion/react';
import {
  Plus,
  X,
  Pencil,
  Trash2,
  Repeat,
  TrendingUp,
  CalendarDays,
  CalendarCheck2,
  Check,
  AlertCircle,
  RefreshCw,
} from 'lucide-react';
import { format, addMonths } from 'date-fns';
import { useExpenses } from '../hooks/useExpenses';
import { useIncome } from '../hooks/useIncome';
import { useDebts } from '../hooks/useDebts';
import { useWallets } from '../hooks/useWallets';
import { useCategories } from '../hooks/useCategories';
import { usePaymentMethods } from '../hooks/usePaymentMethods';
import { useRecurring } from '../hooks/useRecurring';
import { useBudgetPlan } from '../hooks/useBudgetPlan';
import { useFeedback } from '../context/FeedbackContext';
import { useActivePeriod } from '../context/ActivePeriodContext';
import { formatCurrency, parseLocalDate, formatDate } from '../utils/format';
import {
  formatYmd,
  isEssentialExpense,
  isGroceryBudgetExpense,
  isSinkingFundExpense,
  isUtilitiesBudgetExpense,
  projectRecurringForMonth,
  resolveRecurringExpenseClass,
  todayLocalYmd,
} from '../utils/budgetMath';
import {
  LEDGER_START_MONTH,
  LEDGER_START_YEAR,
  getPrimaryWalletId,
} from '../utils/ledgerStart';
import { createSubmitGuard } from '../utils/submitGuard';
import CalendarView from '../components/CalendarView';
import ExpenseForm from '../components/ExpenseForm';
import IncomeForm from '../components/IncomeForm';
import MarkRecurringPaidModal from '../components/MarkRecurringPaidModal';
import MonthSelector from '../components/MonthSelector';
import CategoryIcon from '../components/CategoryIcon';
import './Calendar.css';

const Calendar = () => {
  const {
    selectedMonth,
    selectedYear,
    setPeriod,
    resetToToday,
    isCurrentMonth,
  } = useActivePeriod();
  const [selectedDate, setSelectedDate] = useState(null);

  const [showExpenseForm, setShowExpenseForm] = useState(false);
  const [showIncomeForm, setShowIncomeForm] = useState(false);
  const [editingExpense, setEditingExpense] = useState(null);
  const [editingIncome, setEditingIncome] = useState(null);
  const [markingTarget, setMarkingTarget] = useState(null);
  const [confirmFlexId, setConfirmFlexId] = useState(null);
  const [flexAmount, setFlexAmount] = useState('');
  const [flexDate, setFlexDate] = useState(todayLocalYmd());

  const {
    expenses,
    loading: expensesLoading,
    error: expensesError,
    fetchExpenses,
    fetchAllExpenses,
    addExpense,
    addMultipleExpenses,
    updateExpense,
    deleteExpense,
  } = useExpenses(selectedMonth, selectedYear);
  const {
    income,
    loading: incomeLoading,
    error: incomeError,
    fetchIncome,
    fetchAllIncome,
    addIncome,
    updateIncome,
    deleteIncome,
  } = useIncome(selectedMonth, selectedYear);
  const { createDebtsBatch } = useDebts();
  const { recurring, updateRecurring, markRecurringPaid } = useRecurring();
  const { wallets } = useWallets();
  const { budgetSettings, sinkingFunds } = useBudgetPlan(selectedMonth, selectedYear);
  const { categories, keywordStats, usageMap, recordKeywordUsage } = useCategories();
  const { paymentMethods } = usePaymentMethods();
  const { showToast, confirm } = useFeedback();

  const [suppressionExpenses, setSuppressionExpenses] = useState(null);
  const [suppressionIncome, setSuppressionIncome] = useState(null);

  const utilitiesBudgetActive = Number(budgetSettings?.utilities_budget) > 0;
  const pageError = expensesError || incomeError;
  const isInitialLoading = (expensesLoading || incomeLoading) && expenses.length === 0 && income.length === 0;

  const refreshSuppression = useCallback(async () => {
    const [expRes, incRes] = await Promise.all([fetchAllExpenses(), fetchAllIncome()]);
    if (Array.isArray(expRes?.data)) setSuppressionExpenses(expRes.data);
    if (Array.isArray(incRes?.data)) setSuppressionIncome(incRes.data);
  }, [fetchAllExpenses, fetchAllIncome]);

  useEffect(() => {
    let active = true;
    Promise.all([fetchAllExpenses(), fetchAllIncome()]).then(([expRes, incRes]) => {
      if (!active) return;
      if (Array.isArray(expRes?.data)) setSuppressionExpenses(expRes.data);
      if (Array.isArray(incRes?.data)) setSuppressionIncome(incRes.data);
    });
    return () => {
      active = false;
    };
  }, [fetchAllExpenses, fetchAllIncome]);

  useEffect(() => {
    const handleRefresh = () => {
      refreshSuppression();
    };
    window.addEventListener('moneytracker:refresh-data', handleRefresh);
    return () => window.removeEventListener('moneytracker:refresh-data', handleRefresh);
  }, [refreshSuppression]);

  const handleJumpToday = () => {
    const now = new Date();
    resetToToday();
    setSelectedDate(todayLocalYmd(now));
  };

  useEffect(() => {
    const handleKeyDown = (e) => {
      if (e.key === 'Escape' && selectedDate && !showExpenseForm && !showIncomeForm && !markingTarget) {
        setSelectedDate(null);
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [selectedDate, showExpenseForm, showIncomeForm, markingTarget]);

  const recurringById = useMemo(() => {
    const map = new Map();
    (recurring || []).forEach((r) => {
      if (r?.id) map.set(r.id, r);
    });
    return map;
  }, [recurring]);

  const { projectedExpenses, projectedIncome, flexibleItems } = useMemo(
    () =>
      projectRecurringForMonth(
        recurring,
        selectedYear,
        selectedMonth + 1,
        suppressionExpenses ?? expenses,
        suppressionIncome ?? income,
      ),
    [recurring, selectedYear, selectedMonth, suppressionExpenses, suppressionIncome, expenses, income],
  );

  const variableBills = useMemo(
    () =>
      (recurring || []).filter(
        (r) => r.is_active !== false && r.type === 'expense' && r.is_variable_bill,
      ),
    [recurring],
  );

  const allExpenses = useMemo(
    () => [...expenses, ...projectedExpenses],
    [expenses, projectedExpenses],
  );

  const allIncome = useMemo(
    () => [...income, ...projectedIncome],
    [income, projectedIncome],
  );

  const selectedDateObj = useMemo(
    () => (selectedDate ? parseLocalDate(selectedDate) : null),
    [selectedDate],
  );

  const dayExpenses = useMemo(
    () =>
      selectedDate
        ? allExpenses.filter(
            (e) => String(e.expense_date || '').substring(0, 10) === selectedDate,
          )
        : [],
    [allExpenses, selectedDate],
  );

  const dayIncome = useMemo(
    () =>
      selectedDate
        ? allIncome.filter(
            (i) => String(i.income_date || '').substring(0, 10) === selectedDate,
          )
        : [],
    [allIncome, selectedDate],
  );

  const totalDayExpense = dayExpenses.reduce((sum, e) => sum + Number(e.amount || 0), 0);
  const totalDayIncome = dayIncome.reduce((sum, i) => sum + Number(i.amount || 0), 0);
  const netDay = totalDayIncome - totalDayExpense;

  const handleDeleteIncome = async (inc) => {
    const confirmed = await confirm({
      title: 'Delete Income',
      message: `Remove "${inc.description || 'Income'}" (${formatCurrency(inc.amount)})?`,
      confirmText: 'Delete',
      cancelText: 'Cancel',
      variant: 'danger',
    });
    if (!confirmed) return;

    const res = await deleteIncome(inc.id);
    if (res?.error) {
      showToast(`Failed to delete income: ${res.error}`, 'error');
    } else {
      showToast('Income deleted', 'success');
      refreshSuppression();
    }
  };

  const handleDeleteExpense = async (exp) => {
    const label = exp.description || exp.categories?.name || 'Expense';
    const confirmed = await confirm({
      title: 'Delete Expense',
      message: `Remove "${label}" (${formatCurrency(exp.amount)})?`,
      confirmText: 'Delete',
      cancelText: 'Cancel',
      variant: 'danger',
    });
    if (!confirmed) return;

    const res = await deleteExpense(exp.id);
    if (res?.error) {
      showToast(`Failed to delete expense: ${res.error}`, 'error');
    } else {
      showToast('Expense deleted', 'success');
      refreshSuppression();
    }
  };

  const getDefaultFlexDate = () => {
    const now = new Date();
    if (selectedYear === now.getFullYear() && selectedMonth === now.getMonth()) {
      return todayLocalYmd(now);
    }
    return formatYmd(selectedYear, selectedMonth + 1, 1);
  };

  const handleOpenFlexConfirm = (item) => {
    setConfirmFlexId(item.rule.id);
    setFlexAmount(String(item.rule.amount ?? ''));
    setFlexDate(getDefaultFlexDate());
  };

  const [flexSubmitGuard] = useState(() => createSubmitGuard());
  const [savingFlexId, setSavingFlexId] = useState(null);

  const handleConfirmFlex = async (item) => {
    if (flexSubmitGuard.isInFlight) return;
    const amt = Number(flexAmount);
    if (!amt || amt <= 0) return;
    const rule = item.rule;
    const walletId = rule.wallet_id || getPrimaryWalletId(wallets);
    if (!walletId) {
      showToast('No active wallet available', 'error');
      return;
    }

    if (!flexSubmitGuard.tryAcquire()) return;
    setSavingFlexId(rule.id);

    const isIncome = String(rule.type || 'expense').toLowerCase() === 'income';
    const targetDate = flexDate || getDefaultFlexDate();

    try {
      if (isIncome) {
        const res = await addIncome({
          amount: amt,
          description: rule.description || 'Flexible Income',
          wallet_id: walletId,
          income_date: targetDate,
          recurring_id: rule.id,
          budget_allocation: 'budget',
        });
        if (res?.error) {
          showToast(res.error, 'error');
          return;
        }
        if (!rule.last_posted_date || targetDate >= rule.last_posted_date) {
          await updateRecurring(rule.id, { last_posted_date: targetDate });
        }
        showToast('Income logged', 'success');
        refreshSuppression();
      } else {
        const res = await addExpense({
          amount: amt,
          description: rule.description || rule.categories?.name || 'Flexible Expense',
          wallet_id: walletId,
          category_id: rule.category_id || categories[0]?.id || null,
          payment_method_id: rule.payment_method_id || paymentMethods[0]?.id || null,
          expense_date: targetDate,
          is_recurring: true,
          recurring_id: rule.id,
          expense_class: resolveRecurringExpenseClass(rule),
          variable_bill_id: rule.is_variable_bill ? rule.id : null,
        });
        if (res?.error) {
          showToast(res.error, 'error');
          return;
        }
        if (!rule.last_posted_date || targetDate >= rule.last_posted_date) {
          await updateRecurring(rule.id, { last_posted_date: targetDate });
        }
        showToast('Expense logged', 'success');
        refreshSuppression();
      }
      setConfirmFlexId(null);
      setFlexAmount('');
    } finally {
      flexSubmitGuard.release();
      setSavingFlexId(null);
    }
  };

  return (
    <div className="calendar-page">
      <header className="calendar-page-header">
        <h1>Calendar</h1>
        <div className="calendar-page-controls">
          <MonthSelector
            month={selectedMonth}
            year={selectedYear}
            minMonth={LEDGER_START_MONTH}
            minYear={LEDGER_START_YEAR}
            onChange={(m, y) => {
              setPeriod(m, y);
            }}
          />

          {!isCurrentMonth && (
            <button
              type="button"
              className="cal-today-btn"
              onClick={handleJumpToday}
              title="Jump to today"
            >
              <CalendarDays size={14} aria-hidden="true" />
              <span>Today</span>
            </button>
          )}

          <div className="calendar-page-actions">
            <button
              type="button"
              className="cal-action-btn cal-action-btn--expense"
              onClick={() => {
                setEditingExpense(null);
                setShowExpenseForm(true);
              }}
            >
              <Plus size={15} strokeWidth={2.4} aria-hidden="true" />
              <span>Expense</span>
            </button>
            <button
              type="button"
              className="cal-action-btn cal-action-btn--income"
              onClick={() => {
                setEditingIncome(null);
                setShowIncomeForm(true);
              }}
            >
              <Plus size={15} strokeWidth={2.4} aria-hidden="true" />
              <span>Income</span>
            </button>
          </div>
        </div>
      </header>

      {pageError && (
        <div className="cal-error-banner" role="alert">
          <div className="cal-error-copy">
            <AlertCircle size={18} aria-hidden="true" />
            <div>
              <strong>Unable to load calendar transactions</strong>
              <span>{pageError}</span>
            </div>
          </div>
          <button
            type="button"
            className="cal-retry-btn"
            onClick={() => {
              fetchExpenses({ month: selectedMonth + 1, year: selectedYear });
              fetchIncome({ month: selectedMonth + 1, year: selectedYear });
              refreshSuppression();
            }}
          >
            <RefreshCw size={14} aria-hidden="true" />
            <span>Retry</span>
          </button>
        </div>
      )}

      {flexibleItems.length > 0 && (
        <section className="cal-flexible-strip" aria-label="Anytime this month checklist">
          <div className="cal-flex-header">
            <CalendarCheck2 size={16} className="cal-flex-icon" aria-hidden="true" />
            <div>
              <h2>Anytime This Month</h2>
              <p>Flexible monthly items with no fixed calendar date</p>
            </div>
          </div>

          <div className="cal-flex-list">
            {flexibleItems.map((item) => {
              const isIncome = String(item.rule.type || 'expense').toLowerCase() === 'income';
              const isConfirming = confirmFlexId === item.rule.id;

              return (
                <div key={item.rule.id} className="cal-flex-item">
                  <div className="cal-flex-item-top">
                    <div className="cal-flex-item-meta">
                      <span className="cal-flex-item-title">
                        {item.rule.description ||
                          item.rule.categories?.name ||
                          (isIncome ? 'Flexible Income' : 'Flexible Expense')}
                      </span>
                      <span className="cal-flex-item-sub tabular-nums">
                        {item.isSettledThisMonth
                          ? `Logged ${formatCurrency(item.postedThisMonth)}`
                          : `Expected ${formatCurrency(item.rule.amount)}`}
                      </span>
                    </div>

                    {item.isSettledThisMonth ? (
                      <span className="cal-flex-done-pill">
                        {isIncome ? 'Received' : 'Paid'}
                      </span>
                    ) : (
                      <button
                        type="button"
                        className="cal-flex-action-btn"
                        disabled={Boolean(savingFlexId)}
                        onClick={() =>
                          isConfirming
                            ? setConfirmFlexId(null)
                            : handleOpenFlexConfirm(item)
                        }
                      >
                        {isIncome ? 'Mark Received' : 'Mark Paid'}
                      </button>
                    )}
                  </div>

                  {isConfirming && (
                    <div className="cal-flex-confirm">
                      <input
                        type="number"
                        min="0.01"
                        step="0.01"
                        aria-label="Amount"
                        value={flexAmount}
                        onChange={(e) => setFlexAmount(e.target.value)}
                      />
                      <input
                        type="date"
                        aria-label="Date"
                        value={flexDate}
                        onChange={(e) => setFlexDate(e.target.value)}
                      />
                      <button
                        type="button"
                        className="cal-flex-save-btn"
                        disabled={Boolean(savingFlexId)}
                        onClick={() => handleConfirmFlex(item)}
                      >
                        <Check size={14} aria-hidden="true" />
                        <span>{savingFlexId === item.rule.id ? 'Saving...' : 'Confirm'}</span>
                      </button>
                      <button
                        type="button"
                        className="cal-flex-cancel-btn"
                        disabled={Boolean(savingFlexId)}
                        onClick={() => setConfirmFlexId(null)}
                      >
                        Cancel
                      </button>
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        </section>
      )}

      <div className="calendar-page-layout">
        <div className="calendar-page-main">
          {isInitialLoading ? (
            <div className="cal-skeleton-shell" aria-busy="true" aria-label="Loading calendar">
              <div className="cal-skeleton-header skeleton" />
              <div className="cal-skeleton-grid">
                {Array.from({ length: 35 }).map((_, i) => (
                  <div key={i} className="cal-skeleton-cell skeleton" />
                ))}
              </div>
            </div>
          ) : (
            <CalendarView
              month={selectedMonth + 1}
              year={selectedYear}
              expenses={allExpenses}
              income={allIncome}
              onDayClick={(dateStr) => setSelectedDate(dateStr)}
              selectedDate={selectedDate}
            />
          )}
        </div>

        <AnimatePresence>
          {selectedDate && selectedDateObj && (
            <motion.aside
              key="day-detail-drawer"
              className="calendar-page-drawer"
              initial={{ opacity: 0, x: 24 }}
              animate={{ opacity: 1, x: 0 }}
              exit={{ opacity: 0, x: 24 }}
              transition={{ duration: 0.24, ease: [0.16, 1, 0.3, 1] }}
              aria-label={`Transactions for ${formatDate(selectedDate, 'MMMM d, yyyy')}`}
            >
              <div className="cal-drawer-header">
                <div>
                  <h2>{format(selectedDateObj, 'MMM d, yyyy')}</h2>
                  <p className="cal-drawer-weekday">{format(selectedDateObj, 'EEEE')}</p>
                </div>
                <button
                  type="button"
                  className="cal-drawer-close"
                  onClick={() => setSelectedDate(null)}
                  aria-label="Close day details"
                >
                  <X size={16} />
                </button>
              </div>

              <div className="cal-drawer-summary">
                <div className="cal-drawer-row">
                  <span>Income</span>
                  <span className="cal-val-income">+{formatCurrency(totalDayIncome)}</span>
                </div>
                <div className="cal-drawer-row">
                  <span>Expenses</span>
                  <span className="cal-val-expense">-{formatCurrency(totalDayExpense)}</span>
                </div>
                <div className="cal-drawer-row cal-drawer-row--total">
                  <span>Net</span>
                  <span className={netDay >= 0 ? 'cal-val-income' : 'cal-val-expense'}>
                    {netDay >= 0 ? '+' : ''}
                    {formatCurrency(netDay)}
                  </span>
                </div>
              </div>

              <div className="cal-drawer-quick">
                <button
                  type="button"
                  className="cal-drawer-quick-btn cal-drawer-quick-btn--expense"
                  onClick={() => {
                    setEditingExpense(null);
                    setShowExpenseForm(true);
                  }}
                >
                  <Plus size={14} aria-hidden="true" />
                  <span>Add Expense</span>
                </button>
                <button
                  type="button"
                  className="cal-drawer-quick-btn cal-drawer-quick-btn--income"
                  onClick={() => {
                    setEditingIncome(null);
                    setShowIncomeForm(true);
                  }}
                >
                  <Plus size={14} aria-hidden="true" />
                  <span>Add Income</span>
                </button>
              </div>

              <div className="cal-drawer-tx-section">
                <h3>Transactions</h3>
                {dayIncome.length === 0 && dayExpenses.length === 0 ? (
                  <div className="cal-drawer-empty">
                    <CalendarDays size={20} aria-hidden="true" />
                    <p>No transactions recorded for this date.</p>
                  </div>
                ) : (
                  <div className="cal-drawer-tx-list">
                    {dayIncome.map((inc) => (
                      <div
                        key={inc.id}
                        className={`cal-drawer-tx cal-drawer-tx--income ${
                          inc.isProjected ? 'is-projected' : ''
                        }`}
                      >
                        <div className="cal-tx-left">
                          <span className="cal-tx-badge cal-tx-badge--income" aria-hidden="true">
                            {inc.isProjected ? <Repeat size={14} /> : <TrendingUp size={14} />}
                          </span>
                          <div className="cal-tx-text">
                            <span className="cal-tx-desc">{inc.description || 'Income'}</span>
                            {inc.isProjected && (
                              <div className="cal-tx-sub">
                                <span className="cal-projected-pill">
                                  <Repeat size={10} aria-hidden="true" />
                                  Scheduled
                                </span>
                              </div>
                            )}
                          </div>
                        </div>

                        <div className="cal-tx-right">
                          <span className="cal-tx-amount cal-val-income">
                            +{formatCurrency(inc.amount)}
                          </span>
                          {inc.isProjected ? (
                            (() => {
                              const matchedRule = recurringById.get(inc.recurring_id);
                              return matchedRule && matchedRule.is_active !== false ? (
                                <button
                                  type="button"
                                  className="cal-flex-action-btn"
                                  onClick={() =>
                                    setMarkingTarget({
                                      rule: matchedRule,
                                      occurrenceDate: String(inc.income_date || '').slice(0, 10),
                                    })
                                  }
                                >
                                  Mark Paid
                                </button>
                              ) : null;
                            })()
                          ) : (
                            <div className="cal-tx-actions">
                              <button
                                type="button"
                                className="cal-tx-edit"
                                onClick={() => {
                                  setEditingIncome(inc);
                                  setShowIncomeForm(true);
                                }}
                                aria-label={`Edit ${inc.description || 'income'}`}
                                title="Edit income"
                              >
                                <Pencil size={13} />
                              </button>
                              <button
                                type="button"
                                className="cal-tx-delete"
                                onClick={() => handleDeleteIncome(inc)}
                                aria-label={`Delete ${inc.description || 'income'}`}
                                title="Delete income"
                              >
                                <Trash2 size={14} />
                              </button>
                            </div>
                          )}
                        </div>
                      </div>
                    ))}

                    {dayExpenses.map((exp) => {
                      const catName = exp.categories?.name;
                      const isEmergencyFund = Boolean(exp.use_emergency_fund);
                      const isSinkingFund = isSinkingFundExpense(exp);
                      const isEssential =
                        !isEmergencyFund && !isSinkingFund && isEssentialExpense(exp, catName);
                      const isGrocery =
                        !isEmergencyFund && !isSinkingFund && isGroceryBudgetExpense(exp, catName);
                      const isUtilities =
                        !isEmergencyFund &&
                        !isSinkingFund &&
                        utilitiesBudgetActive &&
                        isUtilitiesBudgetExpense(exp, catName);
                      return (
                        <div
                          key={exp.id}
                          className={`cal-drawer-tx cal-drawer-tx--expense ${
                            exp.isProjected ? 'is-projected' : ''
                          }`}
                        >
                          <div className="cal-tx-left">
                            <span className="cal-tx-badge cal-tx-badge--expense" aria-hidden="true">
                              {exp.isProjected ? (
                                <Repeat size={14} />
                              ) : (
                                <CategoryIcon
                                  categoryName={exp.categories?.name}
                                  storedIcon={exp.categories?.icon}
                                  size={14}
                                />
                              )}
                            </span>
                            <div className="cal-tx-text">
                              <span className="cal-tx-desc">
                                {exp.description || exp.categories?.name || 'Expense'}
                              </span>
                              <div className="cal-tx-sub">
                                {exp.categories?.name && <span>{exp.categories.name}</span>}
                                {isEmergencyFund ? (
                                  <span
                                    className="cal-class-pill"
                                    style={{
                                      background: 'rgba(142, 124, 248, 0.16)',
                                      color: '#B4A8FC',
                                    }}
                                  >
                                    Emergency Fund
                                  </span>
                                ) : isSinkingFund ? (
                                  <span
                                    className="cal-class-pill"
                                    style={{
                                      background: 'rgba(40, 201, 145, 0.14)',
                                      color: '#35D49A',
                                    }}
                                  >
                                    Sinking Fund
                                  </span>
                                ) : isEssential ? (
                                  <span className="cal-class-pill is-essential">Essential</span>
                                ) : isGrocery ? (
                                  <span
                                    className="cal-class-pill"
                                    style={{
                                      background: 'rgba(56, 189, 248, 0.14)',
                                      color: '#38BDF8',
                                    }}
                                  >
                                    Grocery
                                  </span>
                                ) : isUtilities ? (
                                  <span
                                    className="cal-class-pill"
                                    style={{
                                      background: 'rgba(45, 212, 191, 0.14)',
                                      color: '#2DD4BF',
                                    }}
                                  >
                                    Utilities
                                  </span>
                                ) : (
                                  <span className="cal-class-pill is-wants">Wants</span>
                                )}
                                {exp.isProjected && (
                                  <span className="cal-projected-pill">
                                    <Repeat size={10} aria-hidden="true" />
                                    Scheduled
                                  </span>
                                )}
                              </div>
                            </div>
                          </div>

                          <div className="cal-tx-right">
                            <span className="cal-tx-amount cal-val-expense">
                              -{formatCurrency(exp.amount)}
                            </span>
                            {exp.isProjected ? (
                              (() => {
                                const matchedRule = recurringById.get(exp.recurring_id);
                                return matchedRule && matchedRule.is_active !== false ? (
                                  <button
                                    type="button"
                                    className="cal-flex-action-btn"
                                    onClick={() =>
                                      setMarkingTarget({
                                        rule: matchedRule,
                                        occurrenceDate: String(exp.expense_date || '').slice(0, 10),
                                      })
                                    }
                                  >
                                    Mark Paid
                                  </button>
                                ) : null;
                              })()
                            ) : (
                              <div className="cal-tx-actions">
                                <button
                                  type="button"
                                  className="cal-tx-edit"
                                  onClick={() => {
                                    setEditingExpense(exp);
                                    setShowExpenseForm(true);
                                  }}
                                  aria-label={`Edit ${
                                    exp.description || exp.categories?.name || 'expense'
                                  }`}
                                  title="Edit expense"
                                >
                                  <Pencil size={13} />
                                </button>
                                <button
                                  type="button"
                                  className="cal-tx-delete"
                                  onClick={() => handleDeleteExpense(exp)}
                                  aria-label={`Delete ${
                                    exp.description || exp.categories?.name || 'expense'
                                  }`}
                                  title="Delete expense"
                                >
                                  <Trash2 size={14} />
                                </button>
                              </div>
                            )}
                          </div>
                        </div>
                      );
                    })}
                  </div>
                )}
              </div>
            </motion.aside>
          )}
        </AnimatePresence>
      </div>

      <ExpenseForm
        isOpen={showExpenseForm}
        expense={editingExpense}
        defaultDate={selectedDate || undefined}
        onClose={() => {
          setShowExpenseForm(false);
          setEditingExpense(null);
        }}
        onSave={async (data, options = {}) => {
          const {
            _groupSplitDebts,
            is_installment,
            installment_months,
            ...cleanExpense
          } = data || {};
          const isEditingExisting = Boolean(editingExpense?.id);

          if (isEditingExisting) {
            const res = await updateExpense(editingExpense.id, cleanExpense);
            if (res?.error) {
              showToast(`Failed to update expense: ${res.error}`, 'error');
              return false;
            }
            showToast('Expense updated', 'success');
          } else if (is_installment && installment_months > 1) {
            const startDate = parseLocalDate(cleanExpense.expense_date);
            const groupId = crypto.randomUUID();
            const baseDesc = (cleanExpense.description || '').trim() || 'Installment';
            const expensesToCreate = [];

            for (let i = 0; i < installment_months; i++) {
              const installmentDate = format(addMonths(startDate, i), 'yyyy-MM-dd');
              expensesToCreate.push({
                ...cleanExpense,
                description: `${baseDesc} (${i + 1}/${installment_months})`,
                expense_date: installmentDate,
                installment_group_id: groupId,
                installment_index: i + 1,
                installment_total: installment_months,
              });
            }

            const res = await addMultipleExpenses(expensesToCreate);
            if (res?.error) {
              showToast(`Failed to add installments: ${res.error}`, 'error');
              return false;
            }
            if (cleanExpense.description && cleanExpense.category_id) {
              recordKeywordUsage(cleanExpense.description, cleanExpense.category_id);
            }
            showToast(`Added ${installment_months} monthly installments`, 'success');
          } else {
            const res = await addExpense(cleanExpense);
            if (res?.error) {
              showToast(`Failed to add expense: ${res.error}`, 'error');
              return false;
            }
            if (Array.isArray(_groupSplitDebts) && _groupSplitDebts.length > 0) {
              const debtRes = await createDebtsBatch(_groupSplitDebts);
              const createdCount = debtRes?.created?.length || 0;
              const failedList = debtRes?.failed || [];
              if (failedList.length > 0) {
                const names = failedList.map((f) => f.borrower_name).join(', ');
                showToast(
                  `Expense saved, but ${failedList.length} split debt(s) failed: ${names}`,
                  'warning',
                );
              } else {
                showToast(
                  `Expense saved + ${createdCount} split debt(s) created`,
                  'success',
                );
              }
            } else {
              showToast('Expense added', 'success');
            }
          }
          refreshSuppression();
          if (!options?.keepOpen) {
            setShowExpenseForm(false);
            setEditingExpense(null);
          }
          return true;
        }}
        wallets={wallets}
        categories={categories}
        paymentMethods={paymentMethods}
        variableBills={variableBills}
        sinkingFunds={sinkingFunds}
        utilitiesBudgetActive={utilitiesBudgetActive}
        keywordStats={keywordStats}
        usageMap={usageMap}
        autoSortEnabled={budgetSettings?.auto_sort_categories !== false}
      />

      <IncomeForm
        isOpen={showIncomeForm}
        income={editingIncome}
        defaultDate={selectedDate || undefined}
        onClose={() => {
          setShowIncomeForm(false);
          setEditingIncome(null);
        }}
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
          refreshSuppression();
          if (!options?.keepOpen) {
            setShowIncomeForm(false);
            setEditingIncome(null);
          }
        }}
        wallets={wallets}
        sinkingFunds={sinkingFunds}
      />

      <MarkRecurringPaidModal
        isOpen={Boolean(markingTarget)}
        rule={markingTarget?.rule || null}
        occurrenceDate={markingTarget?.occurrenceDate || null}
        paymentMethods={paymentMethods}
        onClose={() => setMarkingTarget(null)}
        onConfirm={async (payload) => {
          if (!markingTarget?.rule) return { error: 'No recurring rule selected.' };
          const res = await markRecurringPaid(markingTarget.rule, payload);
          if (res?.error) {
            showToast(res.error, 'error');
            return res;
          }
          const isInc = String(markingTarget.rule.type || 'expense').toLowerCase() === 'income';
          await Promise.all([
            isInc
              ? fetchIncome({ month: selectedMonth + 1, year: selectedYear })
              : fetchExpenses({ month: selectedMonth + 1, year: selectedYear }),
            refreshSuppression(),
          ]);
          showToast(
            isInc ? 'Recurring income recorded' : 'Recurring bill marked paid',
            'success',
          );
          setMarkingTarget(null);
          return res;
        }}
      />
    </div>
  );
};

export default Calendar;
