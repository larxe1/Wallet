import React, { useState, useEffect, useMemo, useCallback } from 'react';
import { useSearchParams } from 'react-router-dom';
import { motion } from 'motion/react';
import {
  Plus,
  Search,
  X,
  Pencil,
  Copy,
  Trash2,
  Receipt,
  ArrowUpDown,
  ArrowUp,
  ArrowDown,
  ShieldCheck,
  Sparkles,
  RotateCcw,
  Globe,
  AlertCircle,
  RefreshCw,
  CheckSquare,
  Square,
  Paperclip,
  Zap,
  CalendarDays,
} from 'lucide-react';
import { format, addMonths } from 'date-fns';
import { useActivePeriod } from '../context/ActivePeriodContext';
import { useExpenses } from '../hooks/useExpenses';
import { useExpenseTemplates } from '../hooks/useExpenseTemplates';
import { createSubmitGuard } from '../utils/submitGuard';
import { useRecurring } from '../hooks/useRecurring';
import { useDebts } from '../hooks/useDebts';
import { useWallets } from '../hooks/useWallets';
import { useCategories } from '../hooks/useCategories';
import { usePaymentMethods } from '../hooks/usePaymentMethods';
import { useBudgetPlan } from '../hooks/useBudgetPlan';
import { useFeedback } from '../context/FeedbackContext';
import { formatCurrency, parseLocalDate, formatDate } from '../utils/format';
import {
  fromCents,
  isEssentialExpense,
  isGroceryBudgetExpense,
  isSinkingFundExpense,
  isUtilitiesBudgetExpense,
  toCents,
  todayLocalYmd,
} from '../utils/budgetMath';
import { getPrimaryWalletId, LEDGER_START_MONTH, LEDGER_START_YEAR } from '../utils/ledgerStart';
import ExpenseForm from '../components/ExpenseForm';
import InstallmentsPanel from '../components/InstallmentsPanel';
import MonthSelector from '../components/MonthSelector';
import MultiSelectDropdown from '../components/MultiSelectDropdown';
import CategoryIcon from '../components/CategoryIcon';
import './Expenses.css';

const BUCKET_FILTERS = [
  { id: 'all', label: 'All' },
  { id: 'essential', label: 'Essential' },
  { id: 'wants', label: 'Wants' },
  { id: 'grocery', label: 'Grocery' },
  { id: 'utilities', label: 'Utilities' },
  { id: 'emergency', label: 'Emergency' },
  { id: 'sinking', label: 'Sinking' },
  { id: 'installment', label: 'Installment' },
];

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

function getInstallmentBadgeText(expense) {
  if (expense?.installment_index && expense?.installment_total) {
    return `Installment ${expense.installment_index}/${expense.installment_total}`;
  }
  const match = String(expense?.description || '').match(/\((\d+)\/(\d+)\)\s*$/);
  if (match) {
    return `Installment ${match[1]}/${match[2]}`;
  }
  return null;
}

function groupByExpenseDate(rows) {
  const groups = [];
  let current = null;
  for (const row of rows) {
    const key = String(row.expense_date || '').slice(0, 10) || 'unknown';
    if (!current || current.dateKey !== key) {
      current = { dateKey: key, subtotalCents: 0, items: [] };
      groups.push(current);
    }
    current.subtotalCents += toCents(row.amount);
    current.items.push(row);
  }
  return groups;
}

const Expenses = () => {
  const {
    selectedMonth,
    selectedYear,
    setPeriod,
    resetToToday,
    isCurrentMonth,
  } = useActivePeriod();

  const [searchParams, setSearchParams] = useSearchParams();
  const urlQuery = searchParams.get('q') || '';

  const [selectedCategoryIds, setSelectedCategoryIds] = useState(new Set());
  const [selectedPaymentMethodIds, setSelectedPaymentMethodIds] = useState(new Set());
  const [bucketFilter, setBucketFilter] = useState('all');
  const [searchQuery, setSearchQuery] = useState(urlQuery);
  const [sortOrder, setSortOrder] = useState('date_desc');
  const [isFormOpen, setIsFormOpen] = useState(false);
  const [editingExpense, setEditingExpense] = useState(null);
  const [allExpenses, setAllExpenses] = useState([]);
  const [allExpensesLoading, setAllExpensesLoading] = useState(false);

  // TS-4 Bulk Selection state
  const [isSelectMode, setIsSelectMode] = useState(false);
  const [selectedRowIds, setSelectedRowIds] = useState(() => new Set());
  const [bulkBusy, setBulkBusy] = useState(false);
  const [bulkCatId, setBulkCatId] = useState('');
  const [bulkPmId, setBulkPmId] = useState('');

  const {
    expenses,
    loading,
    error,
    fetchExpenses,
    fetchAllExpenses,
    deleteExpense,
    addExpense,
    addMultipleExpenses,
    updateExpense,
    bulkUpdateExpenses,
    bulkDeleteExpenses,
    restoreExpensesRows,
    updateInstallmentGroup,
    deleteFutureInstallments,
  } = useExpenses(selectedMonth, selectedYear);
  const { templates, createTemplate } = useExpenseTemplates();
  const { recurring } = useRecurring();
  const { createDebtsBatch } = useDebts();
  const { wallets } = useWallets();
  const { categories, keywordStats, usageMap, recordKeywordUsage } = useCategories();
  const { paymentMethods } = usePaymentMethods();
  const { budgetSettings, sinkingFunds } = useBudgetPlan(selectedMonth, selectedYear);
  const { showToast, confirm } = useFeedback();

  const utilitiesBudgetActive = Number(budgetSettings?.utilities_budget) > 0;

  useEffect(() => {
    setSearchQuery(urlQuery);
  }, [urlQuery]);

  // Clear bulk selection when period changes
  useEffect(() => {
    setSelectedRowIds(new Set());
  }, [selectedMonth, selectedYear]);

  const refreshAllExpenses = useCallback(async () => {
    setAllExpensesLoading(true);
    try {
      const res = await fetchAllExpenses();
      if (!res?.error && Array.isArray(res?.data)) {
        setAllExpenses(res.data);
      }
    } finally {
      setAllExpensesLoading(false);
    }
  }, [fetchAllExpenses]);

  useEffect(() => {
    refreshAllExpenses();
  }, [refreshAllExpenses]);

  const categoryMap = useMemo(() => {
    const map = new Map();
    categories.forEach((c) => map.set(c.id, c));
    return map;
  }, [categories]);

  const paymentMethodMap = useMemo(() => {
    const map = new Map();
    paymentMethods.forEach((p) => map.set(p.id, p));
    return map;
  }, [paymentMethods]);

  const variableBills = useMemo(
    () =>
      (recurring || []).filter(
        (r) => r.is_active !== false && r.type === 'expense' && r.is_variable_bill,
      ),
    [recurring],
  );

  const variableBillMap = useMemo(() => {
    const map = new Map();
    (recurring || []).forEach((r) => map.set(r.id, r));
    return map;
  }, [recurring]);

  const sinkingFundMap = useMemo(() => {
    const map = new Map();
    (sinkingFunds || []).forEach((f) => map.set(f.id, f));
    return map;
  }, [sinkingFunds]);

  const quickLogDate = useMemo(() => {
    if (isCurrentMonth) return todayLocalYmd();
    return `${String(selectedYear).padStart(4, '0')}-${String(selectedMonth + 1).padStart(2, '0')}-01`;
  }, [isCurrentMonth, selectedYear, selectedMonth]);

  const [quickLogGuard] = useState(() => createSubmitGuard());
  const [loggingTemplateId, setLoggingTemplateId] = useState(null);

  const handleQuickLogTemplate = async (tpl) => {
    if (quickLogGuard.isInFlight) return;
    const walletId = getPrimaryWalletId(wallets);
    if (!walletId) {
      showToast('No active wallet found to log this template.', 'error');
      return;
    }
    const categoryId = tpl.category_id || categories[0]?.id || null;
    const pmId = tpl.payment_method_id || paymentMethods[0]?.id || null;
    if (!categoryId || !pmId) {
      handlePrefillTemplate(tpl);
      return;
    }
    if (!quickLogGuard.tryAcquire()) return;
    setLoggingTemplateId(tpl.id);
    const payload = {
      amount: Number(tpl.amount),
      description: tpl.description || tpl.name,
      wallet_id: walletId,
      category_id: categoryId,
      payment_method_id: pmId,
      expense_date: quickLogDate,
      expense_class: tpl.expense_class === 'essential' ? 'essential' : 'non_essential',
    };
    try {
      const res = await addExpense(payload);
      if (res?.error) {
        showToast(`Failed to log template: ${res.error}`, 'error');
        return;
      }
      const createdId = res?.data?.id;
      refreshAllExpenses();
      showToast(`Logged ${tpl.name} (${formatCurrency(tpl.amount)})`, 'success', {
        actionLabel: createdId ? 'Undo' : undefined,
        onAction: createdId
          ? async () => {
              const delRes = await deleteExpense(createdId);
              if (!delRes?.error) {
                showToast('Template expense undone', 'info');
                refreshAllExpenses();
              }
            }
          : undefined,
      });
    } finally {
      quickLogGuard.release();
      setLoggingTemplateId(null);
    }
  };

  const handlePrefillTemplate = (tpl) => {
    setEditingExpense({
      amount: tpl.amount,
      description: tpl.description || tpl.name || '',
      wallet_id: getPrimaryWalletId(wallets) || '',
      category_id: tpl.category_id || '',
      payment_method_id: tpl.payment_method_id || '',
      expense_date: quickLogDate,
      expense_class: tpl.expense_class === 'essential' ? 'essential' : 'non_essential',
    });
    setIsFormOpen(true);
  };

  const handleEdit = (expense) => {
    setEditingExpense(expense);
    setIsFormOpen(true);
  };

  const handleDuplicate = (expense) => {
    setEditingExpense({
      amount: expense.amount,
      description: expense.description || '',
      wallet_id: expense.wallet_id || '',
      category_id: expense.category_id || '',
      payment_method_id: expense.payment_method_id || '',
      expense_date: todayLocalYmd(),
      expense_class: 'non_essential',
      variable_bill_id: expense.variable_bill_id || null,
      use_emergency_fund: Boolean(expense.use_emergency_fund),
      sinking_fund_id: expense.sinking_fund_id || null,
      is_recurring: false,
      recurring_id: null,
    });
    setIsFormOpen(true);
  };

  const handleDelete = async (expense) => {
    const cat = categoryMap.get(expense.category_id);
    const label = expense.description || (cat ? cat.name : 'this expense');
    const isInstallmentRow = Boolean(expense.installment_group_id);

    if (isInstallmentRow) {
      const confirmed = await confirm({
        title: 'Delete Installment Expense',
        message: `Remove "${label}" (${formatCurrency(expense.amount)})? This action cannot be undone.`,
        confirmText: 'Delete',
        cancelText: 'Cancel',
        variant: 'danger',
      });
      if (!confirmed) return;

      const result = await deleteExpense(expense.id);
      if (result?.error) {
        showToast(`Failed to delete expense: ${result.error}`, 'error');
      } else {
        showToast('Expense deleted', 'success');
        refreshAllExpenses();
      }
      return;
    }

    const snapshot = {
      amount: expense.amount,
      description: expense.description || '',
      wallet_id: expense.wallet_id,
      category_id: expense.category_id,
      payment_method_id: expense.payment_method_id,
      expense_date: expense.expense_date,
      expense_class: expense.expense_class,
      variable_bill_id: expense.variable_bill_id || null,
      use_emergency_fund: Boolean(expense.use_emergency_fund),
      sinking_fund_id: expense.sinking_fund_id || null,
      is_recurring: Boolean(expense.is_recurring),
      recurring_id: expense.recurring_id || null,
      recurring_occurrence_date: expense.recurring_occurrence_date || null,
      receipt_path: expense.receipt_path || null,
    };

    const result = await deleteExpense(expense.id);
    if (result?.error) {
      showToast(`Failed to delete expense: ${result.error}`, 'error');
      return;
    }
    refreshAllExpenses();
    showToast('Expense deleted', 'info', {
      actionLabel: 'Undo',
      onAction: async () => {
        const restoreRes = await addExpense(snapshot);
        if (restoreRes?.error) {
          showToast(`Could not restore expense: ${restoreRes.error}`, 'error');
        } else {
          showToast('Expense restored', 'success');
          refreshAllExpenses();
        }
      },
    });
  };

  const handleCloseForm = () => {
    setIsFormOpen(false);
    setEditingExpense(null);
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
    setSelectedCategoryIds(new Set());
    setSelectedPaymentMethodIds(new Set());
    setBucketFilter('all');
    handleClearSearch();
  };

  const hasActiveFilters = Boolean(
    selectedCategoryIds.size > 0 ||
      selectedPaymentMethodIds.size > 0 ||
      bucketFilter !== 'all' ||
      searchQuery.trim(),
  );

  const toggleHeaderSort = (field) => {
    setSortOrder((prev) => {
      if (field === 'date') return prev === 'date_desc' ? 'date_asc' : 'date_desc';
      if (field === 'desc') return prev === 'desc_asc' ? 'desc_desc' : 'desc_asc';
      if (field === 'cat') return prev === 'cat_asc' ? 'cat_desc' : 'cat_asc';
      if (field === 'amount') return prev === 'amount_desc' ? 'amount_asc' : 'amount_desc';
      return prev;
    });
  };

  const getAriaSort = (field) => {
    if (sortOrder === `${field}_asc`) return 'ascending';
    if (sortOrder === `${field}_desc`) return 'descending';
    return 'none';
  };

  const renderSortIcon = (field) => {
    if (sortOrder === `${field}_asc`) return <ArrowUp size={13} aria-hidden="true" />;
    if (sortOrder === `${field}_desc`) return <ArrowDown size={13} aria-hidden="true" />;
    return <ArrowUpDown size={13} className="exp-th-sort-idle" aria-hidden="true" />;
  };

  const filteredExpenses = useMemo(() => {
    const query = searchQuery.trim().toLowerCase();
    const list = expenses.filter((e) => {
      const matchCategory =
        selectedCategoryIds.size === 0 || selectedCategoryIds.has(e.category_id);
      const matchPaymentMethod =
        selectedPaymentMethodIds.size === 0 ||
        selectedPaymentMethodIds.has(e.payment_method_id);

      if (!matchCategory || !matchPaymentMethod) return false;

      const cat = categoryMap.get(e.category_id);
      const catName = cat?.name || e.categories?.name;
      const isEmergencyFund = Boolean(e.use_emergency_fund);
      const isSinkingFund = isSinkingFundExpense(e);
      const isEssential =
        !isEmergencyFund && !isSinkingFund && isEssentialExpense(e, catName);
      const isGrocery =
        !isEmergencyFund && !isSinkingFund && isGroceryBudgetExpense(e, catName);
      const isUtilities =
        !isEmergencyFund &&
        !isSinkingFund &&
        utilitiesBudgetActive &&
        isUtilitiesBudgetExpense(e, catName);
      const isInstallment = Boolean(e.installment_group_id || getInstallmentBadgeText(e));

      if (bucketFilter !== 'all') {
        if (bucketFilter === 'emergency' && !isEmergencyFund) return false;
        if (bucketFilter === 'sinking' && !isSinkingFund) return false;
        if (bucketFilter === 'essential' && !isEssential) return false;
        if (bucketFilter === 'grocery' && !isGrocery) return false;
        if (bucketFilter === 'utilities' && !isUtilities) return false;
        if (bucketFilter === 'installment' && !isInstallment) return false;
        if (
          bucketFilter === 'wants' &&
          (isEmergencyFund || isSinkingFund || isEssential || isGrocery || isUtilities)
        ) {
          return false;
        }
      }

      if (!query) return true;
      const method = paymentMethodMap.get(e.payment_method_id);
      const haystack = [
        e.description,
        cat?.name,
        method?.label,
        String(e.amount),
        formatCurrency(e.amount),
      ]
        .filter(Boolean)
        .join(' ')
        .toLowerCase();

      return haystack.includes(query);
    });

    list.sort((a, b) => {
      if (sortOrder === 'date_desc') {
        const dateCmp = (b.expense_date || '').localeCompare(a.expense_date || '');
        if (dateCmp !== 0) return dateCmp;
        const createdCmp = compareCreatedAt(a.created_at, b.created_at, true);
        if (createdCmp !== 0) return createdCmp;
        return String(a.id || '').localeCompare(String(b.id || ''));
      }
      if (sortOrder === 'date_asc') {
        const dateCmp = (a.expense_date || '').localeCompare(b.expense_date || '');
        if (dateCmp !== 0) return dateCmp;
        const createdCmp = compareCreatedAt(a.created_at, b.created_at, false);
        if (createdCmp !== 0) return createdCmp;
        return String(a.id || '').localeCompare(String(b.id || ''));
      }
      if (sortOrder === 'desc_asc') {
        return String(a.description || '').localeCompare(String(b.description || ''));
      }
      if (sortOrder === 'desc_desc') {
        return String(b.description || '').localeCompare(String(a.description || ''));
      }
      if (sortOrder === 'cat_asc') {
        const ca = categoryMap.get(a.category_id)?.name || a.categories?.name || '';
        const cb = categoryMap.get(b.category_id)?.name || b.categories?.name || '';
        return ca.localeCompare(cb);
      }
      if (sortOrder === 'cat_desc') {
        const ca = categoryMap.get(a.category_id)?.name || a.categories?.name || '';
        const cb = categoryMap.get(b.category_id)?.name || b.categories?.name || '';
        return cb.localeCompare(ca);
      }
      if (sortOrder === 'amount_desc') return Number(b.amount) - Number(a.amount);
      if (sortOrder === 'amount_asc') return Number(a.amount) - Number(b.amount);
      return 0;
    });

    return list;
  }, [
    expenses,
    selectedCategoryIds,
    selectedPaymentMethodIds,
    bucketFilter,
    utilitiesBudgetActive,
    searchQuery,
    sortOrder,
    categoryMap,
    paymentMethodMap,
  ]);

  const useDateGrouping = sortOrder === 'date_desc' || sortOrder === 'date_asc';

  const dateGroups = useMemo(
    () => (useDateGrouping ? groupByExpenseDate(filteredExpenses) : []),
    [useDateGrouping, filteredExpenses],
  );

  const { totalAmount, essentialTotal, wantsTotal } = useMemo(() => {
    let total = 0;
    let essential = 0;
    let wants = 0;
    filteredExpenses.forEach((e) => {
      const amt = Number(e.amount || 0);
      total += amt;
      if (e.use_emergency_fund || isSinkingFundExpense(e)) return;
      const cat = categoryMap.get(e.category_id);
      const catName = cat?.name || e.categories?.name;
      if (isEssentialExpense(e, catName)) {
        essential += amt;
      } else if (
        !isGroceryBudgetExpense(e, catName) &&
        !(utilitiesBudgetActive && isUtilitiesBudgetExpense(e, catName))
      ) {
        wants += amt;
      }
    });
    return { totalAmount: total, essentialTotal: essential, wantsTotal: wants };
  }, [filteredExpenses, categoryMap, utilitiesBudgetActive]);

  // Bulk handlers
  const toggleRowSelection = (id) => {
    setSelectedRowIds((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  };

  const allVisibleSelected =
    filteredExpenses.length > 0 &&
    filteredExpenses.every((e) => selectedRowIds.has(e.id));

  const toggleSelectAllVisible = () => {
    if (allVisibleSelected) {
      setSelectedRowIds(new Set());
    } else {
      setSelectedRowIds(new Set(filteredExpenses.map((e) => e.id)));
    }
  };

  const exitSelectMode = () => {
    setIsSelectMode(false);
    setSelectedRowIds(new Set());
  };

  const runBulkPatch = async (patch, successLabel) => {
    const ids = Array.from(selectedRowIds);
    if (ids.length === 0 || bulkBusy) return;
    setBulkBusy(true);
    try {
      const res = await bulkUpdateExpenses(ids, patch);
      if (res?.error) {
        showToast(res.error, 'error');
        return;
      }
      showToast(`${successLabel} (${res?.updatedCount ?? ids.length} updated)`, 'success');
      setSelectedRowIds(new Set());
      refreshAllExpenses();
    } finally {
      setBulkBusy(false);
    }
  };

  const handleBulkDelete = async () => {
    const ids = Array.from(selectedRowIds);
    if (ids.length === 0 || bulkBusy) return;
    const confirmed = await confirm({
      title: 'Delete Selected Expenses',
      message: `Remove ${ids.length} selected expense${ids.length === 1 ? '' : 's'}? You can undo right after.`,
      confirmText: 'Delete Selected',
      cancelText: 'Cancel',
      variant: 'danger',
    });
    if (!confirmed) return;

    setBulkBusy(true);
    try {
      const res = await bulkDeleteExpenses(ids);
      if (res?.error) {
        showToast(res.error, 'error');
        return;
      }
      const deletedRows = res?.deletedRows || [];
      setSelectedRowIds(new Set());
      refreshAllExpenses();
      showToast(`Deleted ${deletedRows.length} expense${deletedRows.length === 1 ? '' : 's'}`, 'info', {
        actionLabel: deletedRows.length > 0 ? 'Undo' : undefined,
        onAction:
          deletedRows.length > 0
            ? async () => {
                const restoreRes = await restoreExpensesRows(deletedRows);
                if (restoreRes?.error) {
                  showToast(`Failed to restore: ${restoreRes.error}`, 'error');
                } else {
                  showToast(`Restored ${restoreRes.insertedCount} expense(s)`, 'success');
                  refreshAllExpenses();
                }
              }
            : undefined,
      });
    } finally {
      setBulkBusy(false);
    }
  };

  const renderExpenseBadges = (expense) => {
    const cat = categoryMap.get(expense.category_id);
    const catName = cat?.name || expense.categories?.name;
    const isEmergencyFund = Boolean(expense.use_emergency_fund);
    const isSinkingFund = isSinkingFundExpense(expense);
    const linkedFund = isSinkingFund ? sinkingFundMap.get(expense.sinking_fund_id) : null;
    const isEssential = !isEmergencyFund && !isSinkingFund && isEssentialExpense(expense, catName);
    const isGrocery = !isEmergencyFund && !isSinkingFund && isGroceryBudgetExpense(expense, catName);
    const isUtilities =
      !isEmergencyFund &&
      !isSinkingFund &&
      utilitiesBudgetActive &&
      isUtilitiesBudgetExpense(expense, catName);
    const linkedBill =
      !isEmergencyFund && !isSinkingFund && expense.variable_bill_id
        ? variableBillMap.get(expense.variable_bill_id)
        : null;
    const installmentBadge = getInstallmentBadgeText(expense);

    return (
      <>
        {isEmergencyFund ? (
          <span
            className="exp-class-pill"
            style={{
              background: 'rgba(142, 124, 248, 0.16)',
              border: '1px solid rgba(142, 124, 248, 0.34)',
              color: '#B4A8FC',
            }}
          >
            Emergency Fund
          </span>
        ) : isSinkingFund ? (
          <span
            className="exp-class-pill"
            style={{
              background: 'rgba(40, 201, 145, 0.14)',
              border: '1px solid rgba(40, 201, 145, 0.32)',
              color: '#35D49A',
            }}
          >
            {linkedFund ? `Sinking: ${linkedFund.name}` : 'Sinking Fund'}
          </span>
        ) : isEssential ? (
          <span className="exp-class-pill is-essential">Essential</span>
        ) : isGrocery ? (
          <span
            className="exp-class-pill"
            style={{
              background: 'rgba(56, 189, 248, 0.14)',
              border: '1px solid rgba(56, 189, 248, 0.28)',
              color: '#38BDF8',
            }}
          >
            Grocery
          </span>
        ) : isUtilities ? (
          <span
            className="exp-class-pill"
            style={{
              background: 'rgba(45, 212, 191, 0.14)',
              border: '1px solid rgba(45, 212, 191, 0.28)',
              color: '#2DD4BF',
            }}
          >
            Utilities
          </span>
        ) : (
          <span className="exp-class-pill is-wants">Wants</span>
        )}
        {linkedBill && (
          <span className="exp-bill-pill">{linkedBill.description || 'Variable Bill'}</span>
        )}
        {installmentBadge && <span className="exp-installment-pill">{installmentBadge}</span>}
        {expense.receipt_path && (
          <span className="exp-receipt-pill" title="Receipt attached" aria-label="Has receipt photo">
            <Paperclip size={11} aria-hidden="true" />
          </span>
        )}
      </>
    );
  };

  const renderDesktopRow = (expense, idx) => {
    const cat = categoryMap.get(expense.category_id);
    const method = paymentMethodMap.get(expense.payment_method_id);
    const isChecked = selectedRowIds.has(expense.id);

    return (
      <motion.tr
        key={expense.id}
        className={isChecked ? 'is-selected' : ''}
        initial={{ opacity: 0, y: 6 }}
        animate={{ opacity: 1, y: 0 }}
        transition={{
          duration: 0.2,
          delay: Math.min(idx * 0.015, 0.18),
          ease: [0.16, 1, 0.3, 1],
        }}
      >
        {isSelectMode && (
          <td className="exp-col-check">
            <input
              type="checkbox"
              checked={isChecked}
              onChange={() => toggleRowSelection(expense.id)}
              aria-label={`Select ${expense.description || 'expense'}`}
            />
          </td>
        )}
        <td className="exp-date-cell">{formatDate(expense.expense_date, 'MMM dd, yyyy')}</td>
        <td className="exp-desc-cell">
          <div className="exp-desc-wrap">
            <span>
              {expense.description || <span className="exp-muted-text">No description</span>}
            </span>
            <div className="exp-tag-row">{renderExpenseBadges(expense)}</div>
          </div>
        </td>
        <td>
          {cat ? (
            <span className="exp-category-pill">
              <span className="exp-category-emoji" aria-hidden="true">
                <CategoryIcon categoryName={cat.name} storedIcon={cat.icon} size={14} />
              </span>
              <span>{cat.name}</span>
            </span>
          ) : (
            <span className="exp-muted-text">Unknown</span>
          )}
        </td>
        <td>
          {method ? (
            <span className="exp-method-cell">
              <span className={`exp-pm-tag exp-pm-tag--${method.type || 'cash'}`}>
                {method.type || 'other'}
              </span>
              <span className="exp-method-label">{method.label}</span>
            </span>
          ) : (
            <span className="exp-muted-text">-</span>
          )}
        </td>
        <td className="exp-col-right exp-amount-cell">{formatCurrency(expense.amount)}</td>
        <td className="exp-col-right">
          <div className="exp-row-actions">
            <button
              type="button"
              className="exp-icon-btn exp-icon-btn--dup"
              onClick={() => handleDuplicate(expense)}
              aria-label={`Duplicate ${expense.description || 'expense'}`}
              title="Duplicate expense"
            >
              <Copy size={14} />
            </button>
            <button
              type="button"
              className="exp-icon-btn exp-icon-btn--edit"
              onClick={() => handleEdit(expense)}
              aria-label={`Edit ${expense.description || 'expense'}`}
              title="Edit expense"
            >
              <Pencil size={15} />
            </button>
            <button
              type="button"
              className="exp-icon-btn exp-icon-btn--delete"
              onClick={() => handleDelete(expense)}
              aria-label={`Delete ${expense.description || 'expense'}`}
              title="Delete expense"
            >
              <Trash2 size={15} />
            </button>
          </div>
        </td>
      </motion.tr>
    );
  };

  const renderMobileCard = (expense, idx) => {
    const cat = categoryMap.get(expense.category_id);
    const method = paymentMethodMap.get(expense.payment_method_id);
    const isChecked = selectedRowIds.has(expense.id);

    return (
      <motion.article
        key={expense.id}
        className={`exp-mobile-card ${isChecked ? 'is-selected' : ''}`}
        initial={{ opacity: 0, y: 6 }}
        animate={{ opacity: 1, y: 0 }}
        transition={{
          duration: 0.2,
          delay: Math.min(idx * 0.015, 0.18),
          ease: [0.16, 1, 0.3, 1],
        }}
      >
        <div className="exp-mobile-top">
          <div className="exp-mobile-title-wrap">
            {isSelectMode && (
              <input
                type="checkbox"
                className="exp-mobile-check"
                checked={isChecked}
                onChange={() => toggleRowSelection(expense.id)}
                aria-label={`Select ${expense.description || 'expense'}`}
              />
            )}
            <div className="exp-mobile-title">
              {expense.description || <span className="exp-muted-text">No description</span>}
            </div>
          </div>
          <div className="exp-mobile-amount">{formatCurrency(expense.amount)}</div>
        </div>

        <div className="exp-mobile-meta">
          {cat && (
            <span className="exp-category-pill">
              <span className="exp-category-emoji" aria-hidden="true">
                <CategoryIcon categoryName={cat.name} storedIcon={cat.icon} size={14} />
              </span>
              <span>{cat.name}</span>
            </span>
          )}
          {renderExpenseBadges(expense)}
        </div>

        <div className="exp-mobile-bottom">
          <div className="exp-mobile-sub">
            <span>{formatDate(expense.expense_date, 'MMM dd, yyyy')}</span>
            {method && (
              <>
                <span aria-hidden="true">•</span>
                <span>{method.label}</span>
              </>
            )}
          </div>
          <div className="exp-row-actions">
            <button
              type="button"
              className="exp-icon-btn exp-icon-btn--dup"
              onClick={() => handleDuplicate(expense)}
              aria-label={`Duplicate ${expense.description || 'expense'}`}
              title="Duplicate expense"
            >
              <Copy size={14} />
            </button>
            <button
              type="button"
              className="exp-icon-btn exp-icon-btn--edit"
              onClick={() => handleEdit(expense)}
              aria-label={`Edit ${expense.description || 'expense'}`}
            >
              <Pencil size={15} />
            </button>
            <button
              type="button"
              className="exp-icon-btn exp-icon-btn--delete"
              onClick={() => handleDelete(expense)}
              aria-label={`Delete ${expense.description || 'expense'}`}
            >
              <Trash2 size={15} />
            </button>
          </div>
        </div>
      </motion.article>
    );
  };

  const colCount = isSelectMode ? 7 : 6;

  return (
    <div className="expenses-page">
      <header className="exp-header">
        <h1>Expenses</h1>
        <div className="exp-header-actions">
          <MonthSelector
            month={selectedMonth}
            year={selectedYear}
            minMonth={LEDGER_START_MONTH}
            minYear={LEDGER_START_YEAR}
            onChange={(m, y) => setPeriod(m, y)}
          />
          {!isCurrentMonth && (
            <button
              type="button"
              className="exp-today-pill"
              onClick={resetToToday}
              title="Jump back to current month"
            >
              <CalendarDays size={13} aria-hidden="true" />
              <span>Today</span>
            </button>
          )}
          <button
            type="button"
            className="exp-add-btn"
            onClick={() => {
              setEditingExpense(null);
              setIsFormOpen(true);
            }}
          >
            <Plus size={16} strokeWidth={2.4} aria-hidden="true" />
            <span>Add Expense</span>
          </button>
        </div>
      </header>

      {error && (
        <div className="exp-error-banner" role="alert">
          <div className="exp-error-copy">
            <AlertCircle size={18} aria-hidden="true" />
            <div>
              <strong>Unable to load expenses</strong>
              <span>{error}</span>
            </div>
          </div>
          <button
            type="button"
            className="exp-retry-btn"
            onClick={() => {
              fetchExpenses({ month: selectedMonth + 1, year: selectedYear });
              refreshAllExpenses();
            }}
          >
            <RefreshCw size={14} aria-hidden="true" />
            <span>Retry</span>
          </button>
        </div>
      )}

      <section className="exp-kpi-strip" aria-label="Expense summary">
        <div className="exp-kpi-card">
          <div className="exp-kpi-top">
            <span className="exp-kpi-label">
              {hasActiveFilters ? 'Matching Total' : 'Total Spent'}
            </span>
            <span className="exp-kpi-icon exp-kpi-icon--danger" aria-hidden="true">
              <Receipt size={16} />
            </span>
          </div>
          <div className="exp-kpi-value exp-kpi-value--danger">
            {formatCurrency(totalAmount)}
          </div>
        </div>

        <div className="exp-kpi-card">
          <div className="exp-kpi-top">
            <span className="exp-kpi-label">Essential</span>
            <span className="exp-kpi-icon exp-kpi-icon--emerald" aria-hidden="true">
              <ShieldCheck size={16} />
            </span>
          </div>
          <div className="exp-kpi-value">{formatCurrency(essentialTotal)}</div>
        </div>

        <div className="exp-kpi-card">
          <div className="exp-kpi-top">
            <span className="exp-kpi-label">Wants</span>
            <span className="exp-kpi-icon exp-kpi-icon--violet" aria-hidden="true">
              <Sparkles size={16} />
            </span>
          </div>
          <div className="exp-kpi-value">{formatCurrency(wantsTotal)}</div>
        </div>
      </section>

      {templates.length > 0 && (
        <section className="exp-templates-bar" aria-label="Quick expense templates">
          <span className="exp-templates-label">
            <Zap size={13} aria-hidden="true" />
            <span>Quick Log</span>
          </span>
          <div className="exp-templates-scroll">
            {templates.map((tpl) => (
              <div key={tpl.id} className="exp-template-chip">
                <button
                  type="button"
                  className="exp-template-log-btn"
                  onClick={() => handleQuickLogTemplate(tpl)}
                  disabled={Boolean(loggingTemplateId)}
                  title={`1-tap log ${tpl.name} (${formatCurrency(tpl.amount)}) on ${quickLogDate}`}
                >
                  <span className="exp-template-name">
                    {loggingTemplateId === tpl.id ? 'Logging...' : tpl.name}
                  </span>
                  <span className="exp-template-amt tabular-nums">
                    {formatCurrency(tpl.amount)}
                  </span>
                </button>
                <button
                  type="button"
                  className="exp-template-edit-btn"
                  onClick={() => handlePrefillTemplate(tpl)}
                  disabled={Boolean(loggingTemplateId)}
                  aria-label={`Prefill form with ${tpl.name}`}
                  title="Edit before saving"
                >
                  <Pencil size={11} aria-hidden="true" />
                </button>
              </div>
            ))}
          </div>
        </section>
      )}

      <InstallmentsPanel
        allExpenses={allExpenses}
        loading={allExpensesLoading}
        categories={categories}
        paymentMethods={paymentMethods}
        onUpdatePlan={async (groupId, updates) => {
          const res = await updateInstallmentGroup(groupId, updates);
          if (!res?.error) {
            refreshAllExpenses();
          }
          return res;
        }}
        onCancelFuture={async (groupId, fromDateYmd) => {
          const res = await deleteFutureInstallments(groupId, fromDateYmd);
          if (!res?.error) {
            refreshAllExpenses();
          }
          return res;
        }}
      />

      <section className="exp-filters-panel" aria-label="Expense filters">
        <div className="exp-controls-row">
          <div className="exp-search-wrap">
            <Search size={15} className="exp-search-icon" aria-hidden="true" />
            <input
              type="search"
              className="exp-search-input"
              placeholder="Search description, category, method..."
              aria-label="Search expenses"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
            />
            {searchQuery && (
              <button
                type="button"
                className="exp-search-clear"
                onClick={handleClearSearch}
                aria-label="Clear search"
              >
                <X size={14} />
              </button>
            )}
          </div>

          <button
            type="button"
            className="exp-all-months-btn"
            onClick={() =>
              window.dispatchEvent(
                new CustomEvent('moneytracker:open-global-search', {
                  detail: { query: searchQuery.trim() },
                }),
              )
            }
            title="Search across all months and income"
          >
            <Globe size={14} aria-hidden="true" />
            <span>All Months</span>
          </button>

          <button
            type="button"
            className={`exp-select-toggle-btn ${isSelectMode ? 'is-active' : ''}`}
            aria-pressed={isSelectMode}
            onClick={() => (isSelectMode ? exitSelectMode() : setIsSelectMode(true))}
          >
            {isSelectMode ? (
              <CheckSquare size={14} aria-hidden="true" />
            ) : (
              <Square size={14} aria-hidden="true" />
            )}
            <span>{isSelectMode ? 'Done' : 'Select'}</span>
          </button>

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

          <div className="exp-sort-wrap">
            <ArrowUpDown size={14} className="exp-sort-icon" aria-hidden="true" />
            <select
              className="exp-sort-select"
              aria-label="Sort expenses"
              value={sortOrder}
              onChange={(e) => setSortOrder(e.target.value)}
            >
              <option value="date_desc">Date (Newest First)</option>
              <option value="date_asc">Date (Oldest First)</option>
              <option value="desc_asc">Description (A–Z)</option>
              <option value="desc_desc">Description (Z–A)</option>
              <option value="cat_asc">Category (A–Z)</option>
              <option value="cat_desc">Category (Z–A)</option>
              <option value="amount_desc">Amount (Highest First)</option>
              <option value="amount_asc">Amount (Lowest First)</option>
            </select>
          </div>

          {hasActiveFilters && (
            <button type="button" className="exp-reset-btn" onClick={handleResetFilters}>
              <RotateCcw size={14} aria-hidden="true" />
              <span>Reset filters</span>
            </button>
          )}
        </div>

        <div className="exp-bucket-chips" role="group" aria-label="Filter by budget bucket">
          {BUCKET_FILTERS.map((bucket) => {
            const isActive = bucketFilter === bucket.id;
            return (
              <button
                key={bucket.id}
                type="button"
                className={`exp-bucket-chip ${isActive ? 'is-active' : ''}`}
                aria-pressed={isActive}
                onClick={() => setBucketFilter(bucket.id)}
              >
                {bucket.label}
              </button>
            );
          })}
        </div>
      </section>

      {isSelectMode && selectedRowIds.size > 0 && (
        <div className="exp-bulk-bar" role="region" aria-label="Bulk expense actions">
          <div className="exp-bulk-info">
            <strong className="tabular-nums">{selectedRowIds.size} selected</strong>
            <button
              type="button"
              className="exp-bulk-clear"
              onClick={() => setSelectedRowIds(new Set())}
              disabled={bulkBusy}
            >
              Clear
            </button>
          </div>

          <div className="exp-bulk-controls">
            <div className="exp-bulk-group">
              <select
                className="exp-bulk-select"
                aria-label="Bulk category"
                value={bulkCatId}
                onChange={(e) => setBulkCatId(e.target.value)}
                disabled={bulkBusy}
              >
                <option value="">Change Category...</option>
                {categories.map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.name}
                  </option>
                ))}
              </select>
              <button
                type="button"
                className="exp-bulk-btn"
                disabled={!bulkCatId || bulkBusy}
                onClick={() => runBulkPatch({ category_id: bulkCatId }, 'Category updated')}
              >
                Apply
              </button>
            </div>

            <div className="exp-bulk-group">
              <button
                type="button"
                className="exp-bulk-btn"
                disabled={bulkBusy}
                onClick={() =>
                  runBulkPatch({ expense_class: 'essential' }, 'Marked Essential')
                }
              >
                Essential
              </button>
              <button
                type="button"
                className="exp-bulk-btn"
                disabled={bulkBusy}
                onClick={() =>
                  runBulkPatch({ expense_class: 'non_essential' }, 'Marked Wants')
                }
              >
                Wants
              </button>
            </div>

            <div className="exp-bulk-group">
              <select
                className="exp-bulk-select"
                aria-label="Bulk payment method"
                value={bulkPmId}
                onChange={(e) => setBulkPmId(e.target.value)}
                disabled={bulkBusy}
              >
                <option value="">Change Method...</option>
                {paymentMethods.map((pm) => (
                  <option key={pm.id} value={pm.id}>
                    {pm.label}
                  </option>
                ))}
              </select>
              <button
                type="button"
                className="exp-bulk-btn"
                disabled={!bulkPmId || bulkBusy}
                onClick={() =>
                  runBulkPatch({ payment_method_id: bulkPmId }, 'Payment method updated')
                }
              >
                Apply
              </button>
            </div>

            <button
              type="button"
              className="exp-bulk-btn exp-bulk-btn--danger"
              disabled={bulkBusy}
              onClick={handleBulkDelete}
            >
              <Trash2 size={13} aria-hidden="true" />
              <span>Delete Selected</span>
            </button>
          </div>
        </div>
      )}

      {loading && expenses.length === 0 ? (
        <div className="exp-table-shell">
          <div className="exp-skeleton-list" aria-busy="true" aria-label="Loading expenses">
            {[0, 1, 2, 3, 4].map((row) => (
              <div key={row} className="exp-skeleton-row skeleton" />
            ))}
          </div>
        </div>
      ) : filteredExpenses.length === 0 ? (
        <div className="exp-empty-card">
          <div className="exp-empty-icon" aria-hidden="true">
            <Receipt size={26} />
          </div>
          <h2>No expenses found</h2>
          <p>
            {hasActiveFilters
              ? 'No entries match your active search or filter criteria.'
              : 'No expenses recorded for this month yet.'}
          </p>
          {hasActiveFilters ? (
            <button type="button" className="exp-secondary-btn" onClick={handleResetFilters}>
              Clear filters
            </button>
          ) : (
            <button
              type="button"
              className="exp-add-btn"
              onClick={() => setIsFormOpen(true)}
            >
              <Plus size={16} strokeWidth={2.4} aria-hidden="true" />
              <span>Add first expense</span>
            </button>
          )}
        </div>
      ) : (
        <>
          <div className="exp-table-shell">
            <table className="exp-table">
              <thead>
                <tr>
                  {isSelectMode && (
                    <th className="exp-col-check">
                      <input
                        type="checkbox"
                        checked={allVisibleSelected}
                        onChange={toggleSelectAllVisible}
                        aria-label="Select all visible expenses"
                      />
                    </th>
                  )}
                  <th aria-sort={getAriaSort('date')}>
                    <button
                      type="button"
                      className="exp-th-sort-btn"
                      onClick={() => toggleHeaderSort('date')}
                    >
                      <span>Date</span>
                      {renderSortIcon('date')}
                    </button>
                  </th>
                  <th aria-sort={getAriaSort('desc')}>
                    <button
                      type="button"
                      className="exp-th-sort-btn"
                      onClick={() => toggleHeaderSort('desc')}
                    >
                      <span>Description</span>
                      {renderSortIcon('desc')}
                    </button>
                  </th>
                  <th aria-sort={getAriaSort('cat')}>
                    <button
                      type="button"
                      className="exp-th-sort-btn"
                      onClick={() => toggleHeaderSort('cat')}
                    >
                      <span>Category</span>
                      {renderSortIcon('cat')}
                    </button>
                  </th>
                  <th>Payment Method</th>
                  <th className="exp-col-right" aria-sort={getAriaSort('amount')}>
                    <button
                      type="button"
                      className="exp-th-sort-btn is-right"
                      onClick={() => toggleHeaderSort('amount')}
                    >
                      <span>Amount</span>
                      {renderSortIcon('amount')}
                    </button>
                  </th>
                  <th className="exp-col-right">Actions</th>
                </tr>
              </thead>
              <tbody>
                {useDateGrouping
                  ? dateGroups.map((group) => (
                      <React.Fragment key={group.dateKey}>
                        <tr className="exp-date-group-row">
                          <td colSpan={colCount}>
                            <div className="exp-date-group-inner">
                              <span className="exp-date-group-title">
                                {group.dateKey === 'unknown'
                                  ? 'Undated'
                                  : formatDate(group.dateKey, 'EEE, MMM dd, yyyy')}
                              </span>
                              <span className="exp-date-group-subtotal tabular-nums">
                                {formatCurrency(fromCents(group.subtotalCents))}
                              </span>
                            </div>
                          </td>
                        </tr>
                        {group.items.map((exp, idx) => renderDesktopRow(exp, idx))}
                      </React.Fragment>
                    ))
                  : filteredExpenses.map((exp, idx) => renderDesktopRow(exp, idx))}
              </tbody>
              <tfoot>
                <tr>
                  <td colSpan={isSelectMode ? 5 : 4} className="exp-total-label">
                    Total
                  </td>
                  <td className="exp-col-right exp-total-value">
                    {formatCurrency(totalAmount)}
                  </td>
                  <td />
                </tr>
              </tfoot>
            </table>
          </div>

          <div className="exp-mobile-list" aria-label="Expenses list">
            {useDateGrouping
              ? dateGroups.map((group) => (
                  <section key={group.dateKey} className="exp-mobile-date-group">
                    <div className="exp-mobile-date-header">
                      <span>
                        {group.dateKey === 'unknown'
                          ? 'Undated'
                          : formatDate(group.dateKey, 'EEE, MMM dd, yyyy')}
                      </span>
                      <span className="exp-mobile-date-subtotal tabular-nums">
                        {formatCurrency(fromCents(group.subtotalCents))}
                      </span>
                    </div>
                    {group.items.map((exp, idx) => renderMobileCard(exp, idx))}
                  </section>
                ))
              : filteredExpenses.map((exp, idx) => renderMobileCard(exp, idx))}

            <div className="exp-mobile-total">
              <span>Total</span>
              <span className="exp-mobile-total-val">{formatCurrency(totalAmount)}</span>
            </div>
          </div>
        </>
      )}

      <ExpenseForm
        isOpen={isFormOpen}
        expense={editingExpense}
        onClose={handleCloseForm}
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
            if (
              cleanExpense.description &&
              cleanExpense.category_id &&
              (cleanExpense.category_id !== editingExpense.category_id ||
                cleanExpense.description !== editingExpense.description)
            ) {
              recordKeywordUsage(cleanExpense.description, cleanExpense.category_id);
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
              showToast(`Failed to create installments: ${res.error}`, 'error');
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
          refreshAllExpenses();
          if (!options?.keepOpen) {
            handleCloseForm();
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
        templates={templates}
        onCreateTemplate={createTemplate}
      />
    </div>
  );
};

export default Expenses;
