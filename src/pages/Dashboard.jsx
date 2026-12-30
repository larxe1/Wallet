import React, { useState, useEffect, useMemo, useRef } from 'react';
import { Link } from 'react-router-dom';
import { format, addMonths, addDays, isSameDay } from 'date-fns';
import { motion, AnimatePresence, useReducedMotion } from 'motion/react';
import {
  SlidersHorizontal,
  ChevronRight,
  ArrowDownLeft,
  ArrowDownRight,
  ArrowUpRight,
  Receipt,
  Repeat,
  TrendingUp,
  AlertCircle,
  RefreshCw,
  Plus,
  CalendarClock,
  CreditCard,
  HandCoins,
  Minus,
} from 'lucide-react';
import { useDashboard } from '../hooks/useDashboard';
import { useExpenses } from '../hooks/useExpenses';
import { useIncome } from '../hooks/useIncome';
import { useRecurring } from '../hooks/useRecurring';
import { useDebts } from '../hooks/useDebts';
import { useBudgetPlan } from '../hooks/useBudgetPlan';
import { useWallets } from '../hooks/useWallets';
import { useCategories } from '../hooks/useCategories';
import { usePaymentMethods } from '../hooks/usePaymentMethods';
import { useFeedback } from '../context/FeedbackContext';
import { useActivePeriod } from '../context/ActivePeriodContext';
import { formatCurrency, formatDate, parseLocalDate } from '../utils/format';
import {
  computeBudgetPlan,
  computeMonthComparisonCallouts,
  computeNextRecurringDate as computeNextRecurringYmd,
  fromCents,
  isRecurringEndedForMonth,
  isRecurringStartedForMonth,
  listCreditCardStatements,
  parseYmd,
  resolveRecurringExpenseClass,
  toCents,
  todayLocalYmd,
} from '../utils/budgetMath';
import {
  LEDGER_START_MONTH,
  LEDGER_START_YEAR,
  getPrimaryWalletId,
} from '../utils/ledgerStart';
import BalanceCard from '../components/BalanceCard';
import BudgetPlanPanel from '../components/BudgetPlanPanel';
import CreditCardStatementsModal, {
  formatStatementCoverage,
  getStatementBadgeMeta,
  pickSummaryStatementForCard,
} from '../components/CreditCardStatementsModal';
import MonthCloseoutModal from '../components/MonthCloseoutModal';
import SpendingChart from '../components/SpendingChart';
import TrendChart from '../components/TrendChart';
import CategoryPieChart from '../components/CategoryPieChart';
import AnimatedNumber from '../components/AnimatedNumber';
import MonthSelector from '../components/MonthSelector';
import CategoryFilter from '../components/CategoryFilter';
import ExpenseForm from '../components/ExpenseForm';
import IncomeForm from '../components/IncomeForm';
import CategoryIcon from '../components/CategoryIcon';
import './Dashboard.css';

const EXCLUDED_CATEGORIES_STORAGE_KEY = 'wallet_watch_excluded_category_ids';

function loadExcludedCategoryIds() {
  try {
    const raw = window.localStorage.getItem(EXCLUDED_CATEGORIES_STORAGE_KEY);
    if (!raw) return new Set();
    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) return new Set();
    return new Set(parsed.filter((id) => typeof id === 'string' || typeof id === 'number'));
  } catch {
    return new Set();
  }
}

function startOfLocalDay(date) {
  return new Date(date.getFullYear(), date.getMonth(), date.getDate());
}

function buildSparklineGeometry(trendData) {
  const width = 220;
  const height = 66;
  const padX = 8;
  const padTop = 10;
  const padBottom = 10;
  const values = (trendData || []).map((d) => Math.max(0, Number(d.total) || 0));

  if (values.length === 0) {
    const linePath = `M ${padX} ${height - 14} L ${width - padX} ${height - 14}`;
    const areaPath = `${linePath} L ${width - padX} ${height} L ${padX} ${height} Z`;
    return {
      linePath,
      areaPath,
      endX: width - padX,
      endY: height - 14,
      hasData: false,
    };
  }

  const maxVal = Math.max(...values);
  const minVal = Math.min(...values);
  const span = maxVal - minVal;
  const plotW = width - padX * 2;
  const plotH = height - padTop - padBottom;

  const points = values.map((val, idx) => {
    const x =
      values.length === 1
        ? width / 2
        : padX + (idx / (values.length - 1)) * plotW;
    const norm = maxVal === 0 ? 0 : span === 0 ? 0.5 : (val - minVal) / span;
    const y = padTop + plotH - norm * plotH;
    return { x, y };
  });

  if (points.length === 1) {
    const p = points[0];
    const linePath = `M ${padX} ${p.y} L ${width - padX} ${p.y}`;
    const areaPath = `${linePath} L ${width - padX} ${height} L ${padX} ${height} Z`;
    return { linePath, areaPath, endX: width - padX, endY: p.y, hasData: maxVal > 0 };
  }

  let linePath = `M ${points[0].x.toFixed(1)} ${points[0].y.toFixed(1)}`;
  for (let i = 0; i < points.length - 1; i++) {
    const curr = points[i];
    const next = points[i + 1];
    const midX = ((curr.x + next.x) / 2).toFixed(1);
    linePath += ` C ${midX} ${curr.y.toFixed(1)}, ${midX} ${next.y.toFixed(1)}, ${next.x.toFixed(1)} ${next.y.toFixed(1)}`;
  }

  const last = points[points.length - 1];
  const areaPath = `${linePath} L ${last.x.toFixed(1)} ${height} L ${points[0].x.toFixed(1)} ${height} Z`;

  return {
    linePath,
    areaPath,
    endX: last.x,
    endY: last.y,
    hasData: maxVal > 0,
  };
}

const CHART_VIEWS = [
  { id: 'trend', label: 'Trend' },
  { id: 'categories', label: 'Categories' },
  { id: 'averages', label: 'Averages' },
];

const Dashboard = () => {
  const {
    selectedMonth,
    selectedYear,
    setPeriod,
    resetToToday,
    isCurrentMonth,
  } = useActivePeriod();
  const [timeframe, setTimeframe] = useState('monthly'); // 'monthly' | 'annual'
  const [excludedCategoryIds, setExcludedCategoryIds] = useState(loadExcludedCategoryIds);
  const [activeChartView, setActiveChartView] = useState('trend'); // 'trend' | 'categories' | 'averages'
  const [isCatFilterOpen, setIsCatFilterOpen] = useState(false);

  const [quickAddType, setQuickAddType] = useState(null); // 'expense' | 'income' | null
  const [editingIncome, setEditingIncome] = useState(null);
  const [statementsModalOpen, setStatementsModalOpen] = useState(false);
  const [selectedCardIdForModal, setSelectedCardIdForModal] = useState(null);
  const [closeoutOpen, setCloseoutOpen] = useState(false);

  const catPopoverRef = useRef(null);
  const shouldReduceMotion = useReducedMotion();

  const { fetchDashboardData, data: dashboardData, loading, error } = useDashboard();
  const {
    expenses,
    fetchExpenses,
    addExpense,
    addMultipleExpenses,
  } = useExpenses(selectedMonth, selectedYear);
  const { income, fetchIncome, addIncome, updateIncome } = useIncome(selectedMonth, selectedYear);
  const { recurring, updateRecurring } = useRecurring();
  const { debts, createDebtsBatch } = useDebts();
  const {
    budgetSettings,
    sinkingFunds,
    variableBillMonths,
    bucketTransfers,
    schemaMigrationRequired,
    loading: budgetSaving,
    saveBudgetSettings,
    addSinkingFund,
    updateSinkingFund,
    deleteSinkingFund,
    addBucketTransfer,
    deleteBucketTransfer,
    setVariableBillSettled,
    computePlan,
  } = useBudgetPlan(selectedMonth, selectedYear);
  const { wallets } = useWallets();
  const { categories, keywordStats, usageMap, recordKeywordUsage } = useCategories();
  const { paymentMethods, updatePaymentMethod } = usePaymentMethods();
  const { showToast, confirm } = useFeedback();

  useEffect(() => {
    fetchDashboardData(selectedMonth, selectedYear, timeframe);
  }, [selectedMonth, selectedYear, timeframe, fetchDashboardData]);

  useEffect(() => {
    try {
      window.localStorage.setItem(
        EXCLUDED_CATEGORIES_STORAGE_KEY,
        JSON.stringify(Array.from(excludedCategoryIds)),
      );
    } catch {
      // Ignore storage errors in restricted environments
    }
  }, [excludedCategoryIds]);

  useEffect(() => {
    if (!isCatFilterOpen) return;
    const handleClickOutside = (e) => {
      if (catPopoverRef.current && !catPopoverRef.current.contains(e.target)) {
        setIsCatFilterOpen(false);
      }
    };
    const handleEsc = (e) => {
      if (e.key === 'Escape') setIsCatFilterOpen(false);
    };
    document.addEventListener('mousedown', handleClickOutside);
    document.addEventListener('keydown', handleEsc);
    return () => {
      document.removeEventListener('mousedown', handleClickOutside);
      document.removeEventListener('keydown', handleEsc);
    };
  }, [isCatFilterOpen]);

  const walletsData = dashboardData?.walletsData || [];

  const primaryWalletColor = useMemo(() => {
    const primaryId = getPrimaryWalletId(wallets);
    const matched = wallets.find((w) => w.id === primaryId) || walletsData[0]?.wallet;
    return matched?.color || '#28C991';
  }, [wallets, walletsData]);

  const aggregated = useMemo(() => {
    const allTotalIncome = walletsData.reduce(
      (sum, w) => sum + (Number(w.totalIncome) || 0),
      0
    );
    const allTotalExpenses = walletsData.reduce(
      (sum, w) => sum + (Number(w.totalExpenses) || 0),
      0
    );

    const catMap = {};
    walletsData.forEach((w) => {
      (w.expenses || []).forEach((exp) => {
        const key = exp.category_id || exp.categoryName || exp.name;
        if (!catMap[key]) {
          catMap[key] = { ...exp, totalAmount: 0, value: 0 };
        }
        catMap[key].totalAmount += Number(exp.totalAmount ?? exp.value) || 0;
        catMap[key].value += Number(exp.value ?? exp.totalAmount) || 0;
      });
    });

    const combinedExpenses = Object.values(catMap).sort((a, b) => b.value - a.value);

    const templateTrend = walletsData[0]?.trendData || [];
    const combinedTrend = templateTrend.map((point, idx) => ({
      label: point.label,
      total: walletsData.reduce(
        (sum, w) => sum + (Number(w.trendData?.[idx]?.total) || 0),
        0
      ),
    }));

    const avgMap = {};
    walletsData.forEach((w) => {
      (w.averages || []).forEach((avg) => {
        const key = avg.category_id || avg.category_name;
        if (!avgMap[key]) {
          avgMap[key] = { ...avg, amount: 0 };
        }
        avgMap[key].amount += Number(avg.amount) || 0;
      });
    });
    const combinedAverages = Object.values(avgMap)
      .sort((a, b) => b.amount - a.amount)
      .slice(0, 5);

    return {
      totalIncome: allTotalIncome,
      totalExpenses: allTotalExpenses,
      rawCategoryExpenses: combinedExpenses,
      trendData: combinedTrend,
      averages: combinedAverages,
    };
  }, [walletsData]);

  const filteredCategoryExpenses = useMemo(
    () =>
      aggregated.rawCategoryExpenses.filter(
        (item) => !excludedCategoryIds.has(item.category_id || item.name || item.categoryName)
      ),
    [aggregated.rawCategoryExpenses, excludedCategoryIds]
  );

  const handleToggleExcludeCategory = (categoryId) => {
    if (categoryId === null || categoryId === undefined || categoryId === '') return;
    setExcludedCategoryIds((prev) => {
      const next = new Set(prev);
      if (next.has(categoryId)) {
        next.delete(categoryId);
      } else {
        next.add(categoryId);
      }
      return next;
    });
  };

  const handleResetCategoryFilter = () => {
    setExcludedCategoryIds(new Set());
  };

  // Recent transactions for selected month
  const recentTransactions = useMemo(() => {
    const expRows = (expenses || []).map((e) => ({
      id: `exp-${e.id}`,
      type: 'expense',
      amount: Number(e.amount) || 0,
      description: e.description || e.categories?.name || 'Expense',
      dateStr: e.expense_date,
      createdAt: e.created_at || '',
      categoryName: e.categories?.name || null,
      categoryIcon: e.categories?.icon,
    }));

    const incRows = (income || []).map((i) => ({
      id: `inc-${i.id}`,
      type: 'income',
      amount: Number(i.amount) || 0,
      description: i.description || 'Income',
      dateStr: i.income_date,
      createdAt: i.created_at || '',
      categoryIcon: null,
    }));

    return [...expRows, ...incRows]
      .sort((a, b) => {
        const diff =
          parseLocalDate(b.dateStr).getTime() - parseLocalDate(a.dateStr).getTime();
        if (diff !== 0) return diff;
        return String(b.createdAt).localeCompare(String(a.createdAt));
      })
      .slice(0, 5);
  }, [expenses, income]);

  // Recurring summary widget
  const recurringSummary = useMemo(() => {
    const now = new Date();
    const nowYear = now.getFullYear();
    const nowMonth = now.getMonth() + 1;
    const todayStart = startOfLocalDay(now);
    const todayYmd = todayLocalYmd(now);
    const activeItems = (recurring || []).filter((r) => r.is_active !== false);

    const withNext = activeItems
      .map((item) => {
        const nextYmd = computeNextRecurringYmd(item, todayYmd);
        if (!nextYmd) return null;
        return {
          ...item,
          nextDate: parseLocalDate(nextYmd),
        };
      })
      .filter(Boolean)
      .sort((a, b) => a.nextDate.getTime() - b.nextDate.getTime());

    let essentialMonthly = 0;
    let wantsMonthly = 0;
    activeItems.forEach((item) => {
      if (!isRecurringStartedForMonth(item, nowYear, nowMonth)) return;
      if (isRecurringEndedForMonth(item, nowYear, nowMonth)) return;
      if (String(item.type || 'expense').toLowerCase() === 'income') return;
      const amt = Number(item.amount) || 0;
      const freq = String(item.frequency_type || 'monthly').toLowerCase();
      let monthlyVal = amt;
      if (freq === 'interval' && Number(item.interval_days) > 0) {
        monthlyVal = amt * (30 / Number(item.interval_days));
      } else if (freq === 'semi_annual') {
        monthlyVal = amt / 6;
      } else if (freq === 'annual') {
        monthlyVal = amt / 12;
      }
      if (resolveRecurringExpenseClass(item) === 'essential') {
        essentialMonthly += monthlyVal;
      } else {
        wantsMonthly += monthlyVal;
      }
    });

    return {
      essentialMonthly,
      wantsMonthly,
      totalMonthlyExpense: essentialMonthly + wantsMonthly,
      nextItem: withNext[0] || null,
      todayStart,
    };
  }, [recurring]);

  const budgetPlan = useMemo(
    () =>
      computePlan({
        monthExpenses: expenses,
        monthIncome: income,
        allIncome: dashboardData?.allIncome,
        allExpenses: dashboardData?.allExpenses,
        recurring,
        todayYmd: todayLocalYmd(),
      }),
    [
      computePlan,
      expenses,
      income,
      dashboardData?.allIncome,
      dashboardData?.allExpenses,
      recurring,
    ],
  );

  const variableBills = useMemo(
    () =>
      (recurring || []).filter(
        (r) => r.is_active !== false && r.type === 'expense' && r.is_variable_bill,
      ),
    [recurring],
  );

  const creditCardBillingSummary = useMemo(() => {
    const creditCards = (paymentMethods || []).filter(
      (pm) => String(pm?.type || '').toLowerCase() === 'credit',
    );
    if (creditCards.length === 0) {
      return { hasCreditCards: false, configuredCards: [], unconfiguredCount: 0 };
    }
    const todayYmd = todayLocalYmd();
    const allExpenses = dashboardData?.allExpenses || expenses || [];
    const configured = creditCards
      .filter((pm) => pm.statement_cutoff_day != null)
      .map((card) => {
        const statement = pickSummaryStatementForCard({
          card,
          expenses: allExpenses,
          todayYmd,
        });
        return {
          card,
          statement,
          badge: getStatementBadgeMeta(statement),
        };
      });

    return {
      hasCreditCards: true,
      configuredCards: configured,
      unconfiguredCount: creditCards.length - configured.length,
    };
  }, [paymentMethods, dashboardData?.allExpenses, expenses]);

  const prevBudgetPlan = useMemo(() => {
    if (!closeoutOpen) return null;
    const prevMonth0 = selectedMonth === 0 ? 11 : selectedMonth - 1;
    const prevYear = selectedMonth === 0 ? selectedYear - 1 : selectedYear;
    const inLedger =
      prevYear > LEDGER_START_YEAR ||
      (prevYear === LEDGER_START_YEAR && prevMonth0 >= LEDGER_START_MONTH);
    if (!inLedger || !dashboardData?.allExpenses || !dashboardData?.allIncome) {
      return null;
    }
    return computeBudgetPlan({
      year: prevYear,
      month: prevMonth0 + 1,
      monthExpenses: dashboardData.allExpenses,
      monthIncome: dashboardData.allIncome,
      allExpenses: dashboardData.allExpenses,
      allIncome: dashboardData.allIncome,
      recurring,
      budgetSettings,
      sinkingFunds,
      variableBillMonths,
      bucketTransfers,
      todayYmd: todayLocalYmd(),
    });
  }, [
    closeoutOpen,
    selectedMonth,
    selectedYear,
    dashboardData?.allExpenses,
    dashboardData?.allIncome,
    recurring,
    budgetSettings,
    sinkingFunds,
    variableBillMonths,
    bucketTransfers,
  ]);

  const debtsSummary = useMemo(() => {
    const todayYmd = todayLocalYmd();
    let owedToMeCents = 0;
    let iOweCents = 0;
    let openCount = 0;
    let overdueCount = 0;
    for (const d of debts || []) {
      if (!d || d.status === 'paid') continue;
      const remainingCents = Math.max(0, toCents(d.amount) - toCents(d.paid_amount));
      if (remainingCents <= 0) continue;
      openCount += 1;
      if (String(d.direction || 'owed_to_me').toLowerCase() === 'i_owe') {
        iOweCents += remainingCents;
      } else {
        owedToMeCents += remainingCents;
      }
      if (d.due_date && String(d.due_date).slice(0, 10) < todayYmd) {
        overdueCount += 1;
      }
    }
    return {
      openOwedToMe: fromCents(owedToMeCents),
      openIOwe: fromCents(iOweCents),
      openCount,
      overdueCount,
      hasOverdue: overdueCount > 0,
    };
  }, [debts]);

  const unpaidCreditCardStatementsTotal = useMemo(() => {
    const creditCards = (paymentMethods || []).filter(
      (pm) => String(pm?.type || '').toLowerCase() === 'credit' && pm.statement_cutoff_day != null,
    );
    if (creditCards.length === 0) return 0;
    const todayYmd = todayLocalYmd();
    const todayParts = parseYmd(todayYmd);
    if (!todayParts) return 0;
    const allExp = dashboardData?.allExpenses || expenses || [];
    let totalCents = 0;
    for (const card of creditCards) {
      const statements = listCreditCardStatements({
        card,
        anchorYear: todayParts.year,
        anchorMonth: todayParts.month,
        expenses: allExp,
        todayYmd,
        monthsBack: 6,
        monthsForward: 0,
      });
      for (const stmt of statements) {
        if (!stmt || stmt.isPaid) continue;
        if (stmt.status === 'overdue' || stmt.status === 'statement_closed') {
          totalCents += Math.max(0, toCents(stmt.totalAmount));
        }
      }
    }
    return fromCents(totalCents);
  }, [paymentMethods, dashboardData?.allExpenses, expenses]);

  const prevMonthExpenses = useMemo(() => {
    const prevM = selectedMonth === 0 ? 11 : selectedMonth - 1;
    const prevY = selectedMonth === 0 ? selectedYear - 1 : selectedYear;
    const prefix = `${prevY}-${String(prevM + 1).padStart(2, '0')}`;
    return (dashboardData?.allExpenses || []).filter(
      (e) => String(e?.expense_date || '').slice(0, 7) === prefix,
    );
  }, [dashboardData?.allExpenses, selectedMonth, selectedYear]);

  const comparisonCallouts = useMemo(
    () =>
      computeMonthComparisonCallouts({
        currentExpenses: expenses,
        previousExpenses: prevMonthExpenses,
        categories,
      }),
    [expenses, prevMonthExpenses, categories],
  );

  const periodIncome = Number(dashboardData?.periodIncome) || 0;
  const periodExpenses = Number(dashboardData?.periodExpenses) || 0;
  const cashOnHand = dashboardData?.cashOnHand ?? null;
  const isMonthlyTimeframe = timeframe === 'monthly';
  const displayedPeriodIncome =
    isMonthlyTimeframe && cashOnHand?.thisMonth
      ? Number(cashOnHand.thisMonth.inflow) || 0
      : periodIncome;
  const postedPeriodIncome =
    isMonthlyTimeframe && cashOnHand?.thisMonth
      ? Number(cashOnHand.thisMonth.postedInflow) || 0
      : periodIncome;
  const scheduledPeriodIncome =
    isMonthlyTimeframe && cashOnHand?.thisMonth
      ? Number(cashOnHand.thisMonth.unpostedRecurringInflow) || 0
      : 0;

  // Spending Pace sparkline & delta
  const paceSummary = useMemo(() => {
    const geom = buildSparklineGeometry(aggregated.trendData);
    const series = aggregated.trendData || [];
    const latest = series.length > 0 ? Number(series[series.length - 1]?.total) || 0 : 0;
    const prev = series.length > 1 ? Number(series[series.length - 2]?.total) || 0 : 0;
    let deltaText = 'Steady';
    let deltaTone = 'neutral';

    if (prev > 0) {
      const pct = Math.round(((latest - prev) / prev) * 100);
      if (pct > 0) {
        deltaText = `+${pct}%`;
        deltaTone = 'up';
      } else if (pct < 0) {
        deltaText = `${pct}%`;
        deltaTone = 'down';
      }
    } else if (latest > 0) {
      deltaText = 'Active';
      deltaTone = 'up';
    }

    return { ...geom, latest, deltaText, deltaTone };
  }, [aggregated.trendData]);

  // KPI Pill Badges (period-scoped)
  const incomeBadgeText = useMemo(() => {
    if (displayedPeriodIncome <= 0) return timeframe === 'annual' ? 'Year' : 'Month';
    if (displayedPeriodIncome >= periodExpenses) {
      const netRate = Math.round(
        ((displayedPeriodIncome - periodExpenses) / displayedPeriodIncome) * 100,
      );
      return `+${netRate}% net`;
    }
    return 'Inflow';
  }, [displayedPeriodIncome, periodExpenses, timeframe]);

  const expenseBadgeText = useMemo(() => {
    if (displayedPeriodIncome > 0) {
      const ratio = Math.round((periodExpenses / displayedPeriodIncome) * 100);
      return `${ratio}% of income`;
    }
    return 'Outflow';
  }, [displayedPeriodIncome, periodExpenses]);

  const defaultQuickDate = useMemo(() => {
    const now = new Date();
    if (selectedMonth === now.getMonth() && selectedYear === now.getFullYear()) {
      return format(now, 'yyyy-MM-dd');
    }
    return format(new Date(selectedYear, selectedMonth, 1), 'yyyy-MM-dd');
  }, [selectedMonth, selectedYear]);

  const monthLabel = useMemo(
    () => format(new Date(selectedYear, selectedMonth, 1), 'MMM yyyy'),
    [selectedYear, selectedMonth],
  );

  const handleQuickAdd = (type) => {
    if (type === 'income') {
      setEditingIncome(null);
    }
    setQuickAddType(type);
  };

  const handleAssignIncome = (incomeId) => {
    if (!incomeId) return;
    const found =
      (income || []).find((i) => i.id === incomeId) ||
      (dashboardData?.allIncome || []).find((i) => i.id === incomeId) ||
      null;
    if (!found) {
      showToast('Income record not found in current view.', 'error');
      return;
    }
    setQuickAddType(null);
    setEditingIncome(found);
  };

  const handleSaveQuickExpense = async (formData, options = {}) => {
    try {
      const {
        _groupSplitDebts,
        is_installment,
        installment_months,
        ...expenseData
      } = formData || {};
      let res;
      if (is_installment && installment_months > 1) {
        const startDate = parseLocalDate(expenseData.expense_date);
        const installmentGroupId =
          typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function'
            ? crypto.randomUUID()
            : 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (c) => {
                const r = (Math.random() * 16) | 0;
                const v = c === 'x' ? r : (r & 0x3) | 0x8;
                return v.toString(16);
              });
        const batch = [];
        for (let i = 0; i < installment_months; i++) {
          batch.push({
            ...expenseData,
            description: `${expenseData.description || 'Expense'} (Installment ${i + 1}/${installment_months})`,
            expense_date: format(addMonths(startDate, i), 'yyyy-MM-dd'),
            installment_group_id: installmentGroupId,
            installment_index: i + 1,
            installment_total: installment_months,
          });
        }
        res = await addMultipleExpenses(batch);
        if (res?.error) {
          showToast(res.error, 'error');
          return false;
        }
        if (expenseData.description && expenseData.category_id) {
          recordKeywordUsage(expenseData.description, expenseData.category_id);
        }
        showToast(
          `Added ${installment_months}-month installment plan`,
          'success'
        );
      } else {
        res = await addExpense(expenseData);
        if (res?.error) {
          showToast(res.error, 'error');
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
              'warning'
            );
          } else {
            showToast(
              `Expense saved + ${createdCount} split debt(s) created`,
              'success'
            );
          }
        } else {
          showToast('Expense added', 'success');
        }
      }

      if (!options?.keepOpen) {
        setQuickAddType(null);
      }
      await Promise.all([
        fetchDashboardData(selectedMonth, selectedYear, timeframe),
        fetchExpenses({ month: selectedMonth + 1, year: selectedYear }),
      ]);
      return true;
    } catch (err) {
      showToast(err.message || 'Failed to save expense', 'error');
      return false;
    }
  };

  const handleSaveQuickIncome = async (formData, options = {}) => {
    try {
      if (editingIncome) {
        const res = await updateIncome(editingIncome.id, formData);
        if (res?.error) {
          showToast(res.error, 'error');
          return;
        }
        showToast('Income updated', 'success');
        setEditingIncome(null);
      } else {
        const res = await addIncome(formData);
        if (res?.error) {
          showToast(res.error, 'error');
          return;
        }
        showToast('Income added', 'success');
        if (!options?.keepOpen) {
          setQuickAddType(null);
        }
      }
      await Promise.all([
        fetchDashboardData(selectedMonth, selectedYear, timeframe),
        fetchIncome({ month: selectedMonth + 1, year: selectedYear }),
      ]);
    } catch (err) {
      showToast(err.message || 'Failed to save income', 'error');
    }
  };

  const handleSaveBudgetSettings = async (updates) => {
    const res = await saveBudgetSettings(updates);
    if (res?.error) {
      showToast(res.error, 'error');
    } else {
      showToast('Budget settings saved', 'success');
    }
    return res;
  };

  const handleAddSinkingFund = async (fund) => {
    const res = await addSinkingFund(fund);
    if (res?.error) {
      showToast(res.error, 'error');
    } else {
      showToast('Sinking fund added', 'success');
    }
    return res;
  };

  const handleUpdateSinkingFund = async (id, updates) => {
    const res = await updateSinkingFund(id, updates);
    if (res?.error) {
      showToast(res.error, 'error');
    } else {
      showToast('Sinking fund updated', 'success');
    }
    return res;
  };

  const handleDeleteSinkingFund = async (fund) => {
    const confirmed = await confirm({
      title: 'Delete Sinking Fund',
      message: `Remove "${fund.name}"?`,
      confirmText: 'Delete',
      cancelText: 'Cancel',
      variant: 'danger',
    });
    if (!confirmed) return { error: 'Cancelled' };
    const res = await deleteSinkingFund(fund.id);
    if (res?.error) {
      showToast(res.error, 'error');
    } else {
      await Promise.all([
        fetchIncome({ month: selectedMonth + 1, year: selectedYear }),
        fetchDashboardData(selectedMonth, selectedYear, timeframe),
      ]);
      showToast('Sinking fund removed', 'success');
    }
    return res;
  };

  const handleToggleVariableBillSettled = async (recurringId, nextSettled) => {
    const res = await setVariableBillSettled(recurringId, nextSettled);
    if (res?.error) {
      showToast(res.error, 'error');
    } else {
      showToast(nextSettled ? 'Variable bill marked settled' : 'Variable bill reopened', 'success');
    }
    return res;
  };

  const handleAddBucketTransfer = async (transfer) => {
    const res = await addBucketTransfer(transfer);
    if (res?.error) {
      showToast(res.error, 'error');
    } else {
      showToast('Bucket transfer saved', 'success');
    }
    return res;
  };

  const handleDeleteBucketTransfer = async (idOrTransfer) => {
    const transferId = typeof idOrTransfer === 'string' ? idOrTransfer : idOrTransfer?.id;
    if (!transferId) return { error: 'Missing transfer ID' };
    const res = await deleteBucketTransfer(transferId);
    if (res?.error) {
      showToast(res.error, 'error');
    } else {
      showToast('Bucket transfer removed', 'success');
    }
    return res;
  };

  const handleUpdatePaymentMethod = async (id, updates) => {
    const res = await updatePaymentMethod(id, updates);
    if (res?.error) {
      showToast(res.error, 'error');
    } else {
      showToast('Statement updated', 'success');
    }
    return res;
  };

  const handleLogFlexibleRecurring = async (rule, amount, dateStr) => {
    const walletId = rule.wallet_id || getPrimaryWalletId(wallets);
    if (!walletId) {
      showToast('No active wallet found', 'error');
      return { error: 'No active wallet found' };
    }
    const targetDate = dateStr || todayLocalYmd();
    const isIncome = String(rule.type || 'expense').toLowerCase() === 'income';
    if (isIncome) {
      const res = await addIncome({
        amount,
        description: rule.description || 'Flexible Income',
        wallet_id: walletId,
        income_date: targetDate,
        recurring_id: rule.id,
        budget_allocation: 'budget',
      });
      if (res?.error) {
        showToast(res.error, 'error');
        return res;
      }
      if (!rule.last_posted_date || targetDate >= rule.last_posted_date) {
        await updateRecurring(rule.id, { last_posted_date: targetDate });
      }
      showToast('Income logged', 'success');
      await Promise.all([
        fetchDashboardData(selectedMonth, selectedYear, timeframe),
        fetchIncome({ month: selectedMonth + 1, year: selectedYear }),
      ]);
      return res;
    }

    const res = await addExpense({
      amount,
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
      return res;
    }
    if (!rule.last_posted_date || targetDate >= rule.last_posted_date) {
      await updateRecurring(rule.id, { last_posted_date: targetDate });
    }
    showToast('Expense logged', 'success');
    await Promise.all([
      fetchDashboardData(selectedMonth, selectedYear, timeframe),
      fetchExpenses({ month: selectedMonth + 1, year: selectedYear }),
    ]);
    return res;
  };

  const formatDueBadge = (nextDate) => {
    if (!nextDate) return '';
    if (isSameDay(nextDate, recurringSummary.todayStart)) return 'Today';
    if (isSameDay(nextDate, addDays(recurringSummary.todayStart, 1))) return 'Tomorrow';
    return formatDate(nextDate, 'MMM d');
  };

  // Error State
  if (error && !dashboardData) {
    return (
      <div className="dash-state-card" role="alert">
        <div className="dash-error-icon" aria-hidden="true">
          <AlertCircle size={26} />
        </div>
        <h2>Unable to load dashboard</h2>
        <p>{error}</p>
        <button
          type="button"
          className="btn btn-primary"
          onClick={() => fetchDashboardData(selectedMonth, selectedYear, timeframe)}
        >
          <RefreshCw size={15} />
          <span>Retry</span>
        </button>
      </div>
    );
  }

  // Initial Skeleton State
  if (loading && !dashboardData) {
    return (
      <div className="dash-page" aria-busy="true" aria-label="Loading dashboard">
        <div className="dash-shell-grid">
          <div className="dash-left-col">
            <div className="dash-header-row">
              <div className="skeleton" style={{ width: 190, height: 34 }} />
              <div className="skeleton" style={{ width: 320, height: 38, borderRadius: 999 }} />
            </div>
            <div className="skeleton" style={{ width: '100%', height: 332, borderRadius: 22 }} />
            <div className="dash-bottom-split">
              <div className="skeleton" style={{ width: '100%', height: 236, borderRadius: 22 }} />
              <div className="dash-kpi-stack">
                <div className="skeleton" style={{ width: '100%', height: 111, borderRadius: 20 }} />
                <div className="skeleton" style={{ width: '100%', height: 111, borderRadius: 20 }} />
              </div>
            </div>
          </div>
          <div className="dash-right-col">
            <div className="skeleton" style={{ width: '100%', height: 270, borderRadius: 22 }} />
            <div className="skeleton" style={{ width: '100%', height: 290, borderRadius: 22 }} />
            <div className="dash-mini-grid">
              <div className="skeleton" style={{ width: '100%', height: 132, borderRadius: 18 }} />
              <div className="skeleton" style={{ width: '100%', height: 132, borderRadius: 18 }} />
            </div>
          </div>
        </div>
      </div>
    );
  }

  const maxAverageAmount = Math.max(
    ...(aggregated.averages || []).map((a) => Number(a.amount) || 0),
    1
  );

  const chartCardTitle =
    activeChartView === 'trend'
      ? 'Spending Trend'
      : activeChartView === 'categories'
        ? 'Category Spend'
        : 'Category Averages';

  const chartPeriodCaption =
    activeChartView === 'trend'
      ? timeframe === 'monthly'
        ? '6-month trend'
        : `${selectedYear} monthly`
      : activeChartView === 'averages'
        ? timeframe === 'monthly'
          ? 'Prior 3-mo avg'
          : `${selectedYear} 12-mo avg`
        : timeframe === 'monthly'
          ? format(new Date(selectedYear, selectedMonth, 1), 'MMMM yyyy')
          : `${selectedYear} total`;

  return (
    <div className="dash-page">
      <div className="dash-shell-grid">
        {/* LEFT COLUMN: My Dashboard */}
        <div className="dash-left-col">
          {/* Top Header Row */}
          <header className="dash-header-row">
            <div className="dash-title-group">
              <h1 className="dash-page-title">My Dashboard</h1>
              {loading && (
                <span className="dash-sync-dot" title="Syncing latest data" aria-label="Updating" />
              )}
            </div>

            <div className="dash-header-controls">
              <MonthSelector
                month={selectedMonth}
                year={selectedYear}
                minMonth={LEDGER_START_MONTH}
                minYear={LEDGER_START_YEAR}
                hideMonth={timeframe === 'annual'}
                onChange={(m, y) => {
                  setPeriod(m, y);
                }}
              />

              {!isCurrentMonth && (
                <button
                  type="button"
                  className="dash-today-pill"
                  onClick={resetToToday}
                  title="Jump to current month"
                >
                  Today
                </button>
              )}

              <div className="dash-timeframe-switch" role="group" aria-label="Timeframe">
                {['monthly', 'annual'].map((mode) => {
                  const isActive = timeframe === mode;
                  return (
                    <button
                      key={mode}
                      type="button"
                      className={`dash-timeframe-btn ${isActive ? 'active' : ''}`}
                      aria-pressed={isActive}
                      onClick={() => setTimeframe(mode)}
                    >
                      {isActive && (
                        <motion.span
                          layoutId="dash-timeframe-pill"
                          className="dash-timeframe-pill"
                          transition={
                            shouldReduceMotion
                              ? { duration: 0.01 }
                              : { type: 'spring', stiffness: 420, damping: 32 }
                          }
                        />
                      )}
                      <span className="dash-timeframe-label">
                        {mode === 'monthly' ? 'Monthly' : 'Annual'}
                      </span>
                    </button>
                  );
                })}
              </div>

              <div className="dash-cat-filter-anchor" ref={catPopoverRef}>
                <button
                  type="button"
                  className={`dash-cat-trigger ${isCatFilterOpen || excludedCategoryIds.size > 0 ? 'has-active' : ''}`}
                  onClick={() => setIsCatFilterOpen((prev) => !prev)}
                  aria-expanded={isCatFilterOpen}
                  aria-haspopup="dialog"
                  aria-label="Filter categories"
                >
                  <SlidersHorizontal size={14} />
                  <span>Categories</span>
                  {excludedCategoryIds.size > 0 && (
                    <span className="dash-cat-badge">{excludedCategoryIds.size}</span>
                  )}
                </button>

                <AnimatePresence>
                  {isCatFilterOpen && (
                    <motion.div
                      className="dash-cat-popover"
                      role="dialog"
                      aria-label="Category filters"
                      initial={{ opacity: 0, y: -6, scale: 0.97 }}
                      animate={{ opacity: 1, y: 0, scale: 1 }}
                      exit={{ opacity: 0, y: -6, scale: 0.97 }}
                      transition={{ duration: 0.16, ease: [0.16, 1, 0.3, 1] }}
                    >
                      <CategoryFilter
                        categories={categories}
                        excludedIds={excludedCategoryIds}
                        onChange={setExcludedCategoryIds}
                      />
                    </motion.div>
                  )}
                </AnimatePresence>
              </div>
            </div>
          </header>

          {/* SM-4: Compact Month-over-Month Comparison Pills (numbers + label only) */}
          {timeframe === 'monthly' &&
            comparisonCallouts.hasPreviousData &&
            comparisonCallouts.pills.length > 0 && (
              <div className="dash-compare-row" aria-label="Month comparison">
                {comparisonCallouts.pills.slice(0, 3).map((pill) => (
                  <span
                    key={`${pill.kind}-${pill.label}`}
                    className={`dash-compare-pill tabular-nums is-${pill.direction}`}
                  >
                    {pill.direction === 'up' ? (
                      <ArrowUpRight size={13} aria-hidden="true" />
                    ) : pill.direction === 'down' ? (
                      <ArrowDownRight size={13} aria-hidden="true" />
                    ) : (
                      <Minus size={13} aria-hidden="true" />
                    )}
                    <span>{pill.shortText}</span>
                  </span>
                ))}
              </div>
            )}

          {/* Primary Chart Card (NO double-nested glass cards) */}
          <section className="dash-chart-card" aria-label="Spending trend and overview">
            <div className="dash-chart-header">
              <div className="dash-chart-title-block">
                <h2 className="dash-chart-title">{chartCardTitle}</h2>
                <span className="dash-chart-caption">{chartPeriodCaption}</span>
              </div>

              <div className="dash-chart-header-right">
                <div className="dash-chart-tabs" role="tablist" aria-label="Chart view">
                  {CHART_VIEWS.map((tab) => {
                    const isActive = activeChartView === tab.id;
                    return (
                      <button
                        key={tab.id}
                        type="button"
                        role="tab"
                        aria-selected={isActive}
                        className={`dash-chart-tab ${isActive ? 'active' : ''}`}
                        onClick={() => setActiveChartView(tab.id)}
                      >
                        {isActive && (
                          <motion.span
                            layoutId="dash-chart-view"
                            className="dash-chart-tab-bg"
                            transition={
                              shouldReduceMotion
                                ? { duration: 0.01 }
                                : { type: 'spring', stiffness: 420, damping: 32 }
                            }
                          />
                        )}
                        <span className="dash-chart-tab-label">{tab.label}</span>
                      </button>
                    );
                  })}
                </div>

                <Link to="/expenses" className="dash-section-link">
                  <span>View All</span>
                  <ChevronRight size={14} />
                </Link>
              </div>
            </div>

            <div className="dash-chart-body">
              {activeChartView === 'trend' && (
                <TrendChart
                  data={aggregated.trendData}
                />
              )}

              {activeChartView === 'categories' && (
                <SpendingChart
                  data={filteredCategoryExpenses}
                  hasActiveFilter={excludedCategoryIds.size > 0}
                  onResetFilter={() => setExcludedCategoryIds(new Set())}
                />
              )}

              {activeChartView === 'averages' && (
                <div className="dash-averages-wrap">
                  {aggregated.averages.length === 0 ? (
                    <div className="dash-averages-empty">
                      No historical spending data for{' '}
                      {timeframe === 'monthly' ? 'prior 3 months' : `${selectedYear}`}.
                    </div>
                  ) : (
                    <table className="dash-averages-table">
                      <thead>
                        <tr>
                          <th>Category</th>
                          <th className="dash-avg-track-col">Share</th>
                          <th className="dash-avg-val-col">Monthly Avg</th>
                        </tr>
                      </thead>
                      <tbody>
                        {aggregated.averages.map((avg, idx) => {
                          const pct = Math.max(
                            6,
                            Math.round(((Number(avg.amount) || 0) / maxAverageAmount) * 100)
                          );
                          return (
                            <tr key={avg.category_id || avg.category_name}>
                              <td className="dash-avg-name">{avg.category_name}</td>
                              <td className="dash-avg-track-col">
                                <div className="dash-avg-track" aria-hidden="true">
                                  <motion.div
                                    className="dash-avg-fill"
                                    initial={
                                      shouldReduceMotion
                                        ? { width: `${pct}%` }
                                        : { width: '0%' }
                                    }
                                    animate={{ width: `${pct}%` }}
                                    transition={
                                      shouldReduceMotion
                                        ? { duration: 0.01 }
                                        : {
                                            duration: 0.45,
                                            delay: idx * 0.04,
                                            ease: [0.16, 1, 0.3, 1],
                                          }
                                    }
                                  />
                                </div>
                              </td>
                              <td className="dash-avg-val-col">
                                {formatCurrency(avg.amount)}
                              </td>
                            </tr>
                          );
                        })}
                      </tbody>
                    </table>
                  )}
                </div>
              )}
            </div>
          </section>

          {/* Bottom Split Row: Category Donut (1.15fr) + Stacked KPI Cards (0.85fr) */}
          <div className="dash-bottom-split">
            <CategoryPieChart
              data={filteredCategoryExpenses}
              allCategories={aggregated.rawCategoryExpenses}
              excludedCategoryIds={excludedCategoryIds}
              onToggleExcludeCategory={handleToggleExcludeCategory}
              onResetFilter={handleResetCategoryFilter}
              title="Category Breakdown"
              hasActiveFilter={excludedCategoryIds.size > 0}
            />

            <div className="dash-kpi-stack">
              {/* Period Income KPI Card */}
              <div className="dash-kpi-card">
                <div className="dash-kpi-top">
                  <div className="dash-kpi-label-group">
                    <span className="dash-kpi-icon income" aria-hidden="true">
                      <ArrowDownLeft size={15} />
                    </span>
                    <span className="dash-kpi-title">
                      {timeframe === 'annual' ? 'Annual Income' : 'Monthly Income'}
                    </span>
                  </div>
                  <span className="dash-kpi-badge emerald">{incomeBadgeText}</span>
                </div>
                <div className="dash-kpi-value">
                  <AnimatedNumber value={displayedPeriodIncome} />
                </div>
                <p
                  className="dash-kpi-subtitle"
                  title={
                    timeframe === 'annual'
                      ? `${selectedYear} posted inflow`
                      : scheduledPeriodIncome > 0
                        ? `${formatCurrency(postedPeriodIncome)} posted · ${formatCurrency(scheduledPeriodIncome)} scheduled`
                        : format(new Date(selectedYear, selectedMonth, 1), 'MMMM yyyy')
                  }
                >
                  {timeframe === 'annual'
                    ? `${selectedYear} posted inflow`
                    : scheduledPeriodIncome > 0
                      ? `${formatCurrency(postedPeriodIncome)} posted · ${formatCurrency(scheduledPeriodIncome)} scheduled`
                      : format(new Date(selectedYear, selectedMonth, 1), 'MMMM yyyy')}
                </p>
              </div>

              {/* Period Spent KPI Card */}
              <div className="dash-kpi-card">
                <div className="dash-kpi-top">
                  <div className="dash-kpi-label-group">
                    <span className="dash-kpi-icon expense" aria-hidden="true">
                      <ArrowUpRight size={15} />
                    </span>
                    <span className="dash-kpi-title">
                      {timeframe === 'annual' ? 'Annual Spent' : 'Monthly Spent'}
                    </span>
                  </div>
                  <span className="dash-kpi-badge violet">{expenseBadgeText}</span>
                </div>
                <div className="dash-kpi-value">
                  <AnimatedNumber value={periodExpenses} />
                </div>
                <p className="dash-kpi-subtitle">
                  {timeframe === 'annual'
                    ? `${selectedYear} posted outflow`
                    : format(new Date(selectedYear, selectedMonth, 1), 'MMMM yyyy')}
                </p>
              </div>
            </div>
          </div>
        </div>

        {/* RIGHT COLUMN: Balance Card + Overlapping Glass Transactions + Mini Widgets */}
        <aside className="dash-right-col" aria-label="Balance and activity">
          <BalanceCard
            walletName="Cash on Hand"
            walletColor={primaryWalletColor}
            cashOnHand={dashboardData?.cashOnHand}
            monthLabel={monthLabel}
            totalIncome={aggregated.totalIncome}
            totalExpenses={aggregated.totalExpenses}
            onQuickAdd={handleQuickAdd}
          />

          {/* Overlapping Frosted Glass Transactions Panel */}
          <section
            className="dash-transactions-panel"
            aria-label="Recent transactions"
          >
            <div className="dash-tx-header">
              <h2 className="dash-tx-title">Transactions</h2>
              <Link to="/expenses" className="dash-section-link">
                <span>View All</span>
                <ChevronRight size={14} />
              </Link>
            </div>

            {recentTransactions.length === 0 ? (
              <div className="dash-tx-empty">
                <p>No transactions recorded for this period.</p>
                <button
                  type="button"
                  className="dash-tx-add-btn"
                  onClick={() => handleQuickAdd('expense')}
                >
                  <Plus size={14} />
                  <span>Add Expense</span>
                </button>
              </div>
            ) : (
              <ul className="dash-tx-list">
                {recentTransactions.map((tx) => {
                  const isIncome = tx.type === 'income';
                  const txTarget = `${isIncome ? '/income' : '/expenses'}?month=${selectedMonth}&year=${selectedYear}&q=${encodeURIComponent(tx.description)}`;

                  return (
                    <li key={tx.id}>
                      <Link
                        to={txTarget}
                        className="dash-tx-row dash-tx-row-link"
                        title={`View "${tx.description}" in ${isIncome ? 'Income' : 'Expenses'}`}
                      >
                        <div
                          className={`dash-tx-avatar ${isIncome ? 'is-income' : 'is-expense'}`}
                          aria-hidden="true"
                        >
                          {isIncome ? (
                            <ArrowDownLeft size={16} />
                          ) : (
                            <CategoryIcon
                              categoryName={tx.categoryName}
                              storedIcon={tx.categoryIcon}
                              size={16}
                            />
                          )}
                        </div>

                        <div className="dash-tx-meta">
                          <span className="dash-tx-desc" title={tx.description}>
                            {tx.description}
                          </span>
                          <span className="dash-tx-sub">
                            {formatDate(tx.dateStr, 'MMM d')}
                          </span>
                        </div>

                        <span
                          className={`dash-tx-amount ${isIncome ? 'is-income' : 'is-expense'}`}
                        >
                          {`${isIncome ? '+' : '-'}${formatCurrency(tx.amount)}`}
                        </span>
                      </Link>
                    </li>
                  );
                })}
              </ul>
            )}
          </section>

          {/* Bottom Right 2-Column Mini Widgets */}
          <div className="dash-mini-grid">
            {/* Recurring Widget */}
            <Link to="/recurring" className="dash-mini-card dash-mini-link">
              <div className="dash-mini-top">
                <span className="dash-mini-title">
                  <Repeat size={14} className="dash-mini-icon emerald" aria-hidden="true" />
                  <span>Recurring</span>
                </span>
                <span className="dash-mini-count">
                  {`${formatCurrency(recurringSummary.totalMonthlyExpense, { compact: true })}/mo`}
                </span>
              </div>

              <div className="dash-rec-split">
                <span>
                  Ess.{' '}
                  {formatCurrency(recurringSummary.essentialMonthly, {
                    compact: true,
                  })}
                </span>
                <span aria-hidden="true">·</span>
                <span>
                  Wants{' '}
                  {formatCurrency(recurringSummary.wantsMonthly, {
                    compact: true,
                  })}
                </span>
              </div>

              {recurringSummary.nextItem ? (
                <div className="dash-mini-body">
                  <div className="dash-rec-next-desc" title={recurringSummary.nextItem.description}>
                    {recurringSummary.nextItem.description || 'Scheduled item'}
                  </div>
                  <div className="dash-rec-next-meta">
                    <span className="dash-rec-due">
                      <CalendarClock size={12} aria-hidden="true" />
                      <span>{formatDueBadge(recurringSummary.nextItem.nextDate)}</span>
                    </span>
                    <span
                      className={`dash-rec-amount ${
                        recurringSummary.nextItem.type === 'income' ? 'is-income' : ''
                      }`}
                    >
                      {formatCurrency(recurringSummary.nextItem.amount)}
                    </span>
                  </div>
                </div>
              ) : (
                <div className="dash-mini-empty">No upcoming schedules</div>
              )}
            </Link>

            {/* Spending Pace Animated SVG Bezier Sparkline Widget */}
            <div className="dash-mini-card">
              <div className="dash-mini-top">
                <span className="dash-mini-title">
                  <TrendingUp size={14} className="dash-mini-icon violet" aria-hidden="true" />
                  <span>Spending Pace</span>
                </span>
                <span className={`dash-pace-badge ${paceSummary.deltaTone}`}>
                  {paceSummary.deltaText}
                </span>
              </div>

              <div className="dash-pace-chart-wrap" aria-hidden="true">
                <svg
                  className="dash-pace-svg"
                  viewBox="0 0 220 66"
                  preserveAspectRatio="none"
                >
                  <defs>
                    <linearGradient id="paceAreaGrad" x1="0" y1="0" x2="0" y2="1">
                      <stop offset="0%" stopColor="rgba(40, 201, 145, 0.34)" />
                      <stop offset="100%" stopColor="rgba(40, 201, 145, 0)" />
                    </linearGradient>
                    <linearGradient id="paceLineGrad" x1="0" y1="0" x2="1" y2="0">
                      <stop offset="0%" stopColor="#8E7CF8" />
                      <stop offset="100%" stopColor="#35D49A" />
                    </linearGradient>
                  </defs>
                  <path d={paceSummary.areaPath} fill="url(#paceAreaGrad)" />
                  <motion.path
                    key={`${timeframe}-${selectedMonth}-${selectedYear}`}
                    d={paceSummary.linePath}
                    fill="none"
                    stroke="url(#paceLineGrad)"
                    strokeWidth="2.5"
                    strokeLinecap="round"
                    initial={
                      shouldReduceMotion
                        ? { pathLength: 1, opacity: 1 }
                        : { pathLength: 0, opacity: 0.35 }
                    }
                    animate={{ pathLength: 1, opacity: 1 }}
                    transition={
                      shouldReduceMotion
                        ? { duration: 0.01 }
                        : { duration: 0.85, ease: [0.16, 1, 0.3, 1] }
                    }
                  />
                  <circle
                    cx={paceSummary.endX}
                    cy={paceSummary.endY}
                    r="4"
                    fill="#35D49A"
                    stroke="#09110F"
                    strokeWidth="1.5"
                  />
                </svg>
              </div>

              <div className="dash-pace-foot">
                <span className="dash-pace-caption">Latest period</span>
                <span className="dash-pace-val">
                  <AnimatedNumber
                    value={paceSummary.latest}
                    compact={paceSummary.latest >= 100000}
                  />
                </span>
              </div>
            </div>
          </div>

          {/* UI-2: Compact Debts Shortcut Card */}
          <Link to="/debts" className="dash-mini-card dash-mini-link dash-debts-card">
            <div className="dash-mini-top">
              <span className="dash-mini-title">
                <HandCoins size={14} className="dash-mini-icon emerald" aria-hidden="true" />
                <span>Debts</span>
              </span>
              <span
                className={`dash-debts-badge tabular-nums ${
                  debtsSummary.hasOverdue ? 'is-overdue' : ''
                }`}
              >
                {debtsSummary.hasOverdue
                  ? `${debtsSummary.overdueCount} overdue`
                  : debtsSummary.openCount > 0
                    ? `${debtsSummary.openCount} open`
                    : 'Settled'}
              </span>
            </div>

            <div className="dash-debts-grid tabular-nums">
              <div className="dash-debts-col">
                <span className="dash-debts-label">Owed to Me</span>
                <span className="dash-debts-val is-income">
                  {formatCurrency(debtsSummary.openOwedToMe)}
                </span>
              </div>
              <div className="dash-debts-col">
                <span className="dash-debts-label">I Owe</span>
                <span
                  className={`dash-debts-val ${
                    debtsSummary.openIOwe > 0
                      ? debtsSummary.hasOverdue
                        ? 'is-danger'
                        : 'is-violet'
                      : ''
                  }`}
                >
                  {formatCurrency(debtsSummary.openIOwe)}
                </span>
              </div>
            </div>
          </Link>
        </aside>
      </div>

      {/* Credit Card Billing Cycles Summary */}
      {creditCardBillingSummary.hasCreditCards && (
        <section className="dash-cc-card" aria-label="Credit Card Billing Cycles">
          <div className="dash-cc-header">
            <div className="dash-cc-title-group">
              <span className="dash-cc-icon" aria-hidden="true">
                <CreditCard size={16} />
              </span>
              <div>
                <h2 className="dash-cc-title">Credit Card Billing Cycles</h2>
                <p className="dash-cc-sub">
                  Statement cut-off windows, due dates, and cycle spend
                </p>
              </div>
            </div>

            {creditCardBillingSummary.configuredCards.length > 0 ? (
              <button
                type="button"
                className="dash-cc-view-btn"
                onClick={() => {
                  setSelectedCardIdForModal(
                    creditCardBillingSummary.configuredCards[0]?.card?.id || null,
                  );
                  setStatementsModalOpen(true);
                }}
              >
                <span>View Statements</span>
                <ChevronRight size={14} aria-hidden="true" />
              </button>
            ) : (
              <Link to="/settings" className="dash-cc-view-btn">
                <span>Configure in Settings</span>
                <ChevronRight size={14} aria-hidden="true" />
              </Link>
            )}
          </div>

          {creditCardBillingSummary.configuredCards.length === 0 ? (
            <div className="dash-cc-prompt">
              <p>
                Set a statement cut-off day on your credit card(s) in Settings to track billing
                windows and due dates automatically.
              </p>
            </div>
          ) : (
            <div className="dash-cc-grid">
              {creditCardBillingSummary.configuredCards.map(({ card, statement, badge }) => {
                if (!statement) return null;
                return (
                  <div key={card.id} className={`dash-cc-item is-${badge.tone}`}>
                    <div className="dash-cc-item-top">
                      <div className="dash-cc-item-title">
                        <strong>{card.label}</strong>
                        <span className={`dash-cc-status is-${badge.tone}`}>{badge.label}</span>
                      </div>
                      <span className="dash-cc-amount tabular-nums">
                        {formatCurrency(statement.totalAmount)}
                      </span>
                    </div>

                    <div className="dash-cc-item-meta">
                      <div>
                        <span className="dash-cc-meta-label">Coverage</span>
                        <span className="dash-cc-meta-val">
                          {formatStatementCoverage(statement.coverageStartYmd, statement.cutoffYmd)}
                        </span>
                      </div>
                      <div>
                        <span className="dash-cc-meta-label">Cut-Off</span>
                        <span className="dash-cc-meta-val">
                          {statement.cutoffYmd ? formatDate(statement.cutoffYmd, 'MMM d, yyyy') : '—'}
                        </span>
                      </div>
                      <div>
                        <span className="dash-cc-meta-label">Due Date</span>
                        <span className="dash-cc-meta-val dash-cc-due-wrap">
                          <span>
                            {statement.dueDateYmd
                              ? formatDate(statement.dueDateYmd, 'MMM d, yyyy')
                              : 'Not set'}
                          </span>
                          {statement.dueDateYmd && statement.isDueEstimated && (
                            <span className="dash-cc-est-pill">(est.)</span>
                          )}
                        </span>
                      </div>
                    </div>

                    <div className="dash-cc-item-foot">
                      <span className="dash-cc-tx-count">
                        {statement.transactionCount}{' '}
                        {statement.transactionCount === 1 ? 'charge' : 'charges'} in cycle
                      </span>
                      <button
                        type="button"
                        className="dash-cc-item-btn"
                        onClick={() => {
                          setSelectedCardIdForModal(card.id);
                          setStatementsModalOpen(true);
                        }}
                      >
                        View Statements
                      </button>
                    </div>
                  </div>
                );
              })}
            </div>
          )}

          {creditCardBillingSummary.configuredCards.length > 0 &&
            creditCardBillingSummary.unconfiguredCount > 0 && (
              <p className="dash-cc-footnote">
                {creditCardBillingSummary.unconfiguredCount} credit{' '}
                {creditCardBillingSummary.unconfiguredCount === 1 ? 'card has' : 'cards have'} no
                cut-off day set. <Link to="/settings">Configure in Settings</Link>
              </p>
            )}
        </section>
      )}

      {/* Zero-Based Budget Plan & Money Left Waterfall */}
      <div className="dash-budget-wrap">
        <BudgetPlanPanel
          plan={budgetPlan}
          budgetSettings={budgetSettings}
          sinkingFunds={sinkingFunds}
          recurring={recurring}
          categories={categories}
          monthExpenses={expenses}
          allIncome={dashboardData?.allIncome || income}
          allExpenses={dashboardData?.allExpenses || expenses}
          bucketTransfers={bucketTransfers}
          cashOnHandBalance={
            cashOnHand?.allTime?.balance ?? cashOnHand?.thisMonth?.balance ?? 0
          }
          unpaidCreditCardStatementsTotal={unpaidCreditCardStatementsTotal}
          openOwedToMeTotal={debtsSummary.openOwedToMe}
          openIOweTotal={debtsSummary.openIOwe}
          schemaMigrationRequired={schemaMigrationRequired}
          saving={budgetSaving}
          onSaveBudgetSettings={handleSaveBudgetSettings}
          onAddSinkingFund={handleAddSinkingFund}
          onUpdateSinkingFund={handleUpdateSinkingFund}
          onDeleteSinkingFund={handleDeleteSinkingFund}
          onAddBucketTransfer={handleAddBucketTransfer}
          onDeleteBucketTransfer={handleDeleteBucketTransfer}
          onToggleVariableBillSettled={handleToggleVariableBillSettled}
          onLogFlexibleRecurring={handleLogFlexibleRecurring}
          onAssignIncome={handleAssignIncome}
          onOpenCloseout={() => setCloseoutOpen(true)}
        />
      </div>

      <CreditCardStatementsModal
        isOpen={statementsModalOpen}
        onClose={() => setStatementsModalOpen(false)}
        paymentMethods={paymentMethods}
        initialCardId={selectedCardIdForModal}
        allExpenses={dashboardData?.allExpenses || expenses || []}
        categories={categories}
        anchorYear={selectedYear}
        anchorMonth={selectedMonth + 1}
        onUpdatePaymentMethod={handleUpdatePaymentMethod}
      />

      <MonthCloseoutModal
        isOpen={closeoutOpen}
        onClose={() => setCloseoutOpen(false)}
        plan={budgetPlan}
        prevPlan={prevBudgetPlan}
        bucketTransfers={bucketTransfers}
        sinkingFunds={sinkingFunds}
        saving={budgetSaving}
        onToggleVariableBillSettled={handleToggleVariableBillSettled}
        onAddBucketTransfer={handleAddBucketTransfer}
      />

      {/* Quick-Add Expense / Income Modals */}
      <ExpenseForm
        isOpen={quickAddType === 'expense'}
        onClose={() => setQuickAddType(null)}
        onSave={handleSaveQuickExpense}
        wallets={wallets}
        categories={categories}
        paymentMethods={paymentMethods}
        variableBills={variableBills}
        sinkingFunds={sinkingFunds}
        defaultDate={defaultQuickDate}
        utilitiesBudgetActive={Boolean(
          budgetPlan?.utilitiesBudgetActive || Number(budgetSettings?.utilities_budget) > 0,
        )}
        keywordStats={keywordStats}
        usageMap={usageMap}
        autoSortEnabled={budgetSettings?.auto_sort_categories !== false}
      />

      <IncomeForm
        isOpen={quickAddType === 'income' || Boolean(editingIncome)}
        income={editingIncome}
        onClose={() => {
          setQuickAddType(null);
          setEditingIncome(null);
        }}
        onSave={handleSaveQuickIncome}
        wallets={wallets}
        sinkingFunds={sinkingFunds}
        defaultDate={defaultQuickDate}
      />
    </div>
  );
};

export default Dashboard;
