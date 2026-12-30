import React, { useEffect, useMemo, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  Sparkles,
  ShieldCheck,
  PiggyBank,
  Gauge,
  CalendarCheck2,
  AlertTriangle,
  Plus,
  Pencil,
  Trash2,
  Check,
  X,
  Settings2,
  ArrowUpCircle,
  CheckCircle2,
  RotateCcw,
  ArrowLeftRight,
  Lock,
  LineChart,
  Pause,
  Play,
  ChevronDown,
  ChevronRight,
  Wallet,
  Target,
} from 'lucide-react';
import { formatCurrency, formatDate } from '../utils/format';
import {
  computeCategoryCapStatuses,
  computeNetCashPosition,
  formatYmd,
  fromCents,
  normalizeWantsSweepMode,
  toCents,
  todayLocalYmd,
} from '../utils/budgetMath';
import CategoryIcon from './CategoryIcon';
import { createSubmitGuard } from '../utils/submitGuard';
import BucketTransferModal, { BUCKET_LABELS } from './BucketTransferModal';
import MonthCloseoutModal from './MonthCloseoutModal';
import BudgetForecastModal from './BudgetForecastModal';
import './BudgetPlanPanel.css';

const COLLAPSED_SECTIONS_KEY = 'mt_budget_collapsed_v1';

function readCollapsedSections() {
  try {
    const raw = window.localStorage.getItem(COLLAPSED_SECTIONS_KEY);
    if (!raw) return {};
    const parsed = JSON.parse(raw);
    return parsed && typeof parsed === 'object' && !Array.isArray(parsed) ? parsed : {};
  } catch {
    return {};
  }
}

function defaultDateForViewedMonth(year, month1Based) {
  const now = new Date();
  if (Number(year) === now.getFullYear() && Number(month1Based) === now.getMonth() + 1) {
    return todayLocalYmd(now);
  }
  return formatYmd(year, month1Based, 1);
}

const SHORT_MONTHS = [
  'Jan',
  'Feb',
  'Mar',
  'Apr',
  'May',
  'Jun',
  'Jul',
  'Aug',
  'Sep',
  'Oct',
  'Nov',
  'Dec',
];

function formatWeekRangeLabel(startYmd, endYmd) {
  if (!startYmd || !endYmd) return '';
  const [, sm, sd] = String(startYmd).split('-').map(Number);
  const [, em, ed] = String(endYmd).split('-').map(Number);
  if (!sm || !sd || !em || !ed) return '';
  const sMon = SHORT_MONTHS[sm - 1] || '';
  const eMon = SHORT_MONTHS[em - 1] || '';
  if (sm === em) {
    return sd === ed ? `${sMon} ${sd}` : `${sMon} ${sd}–${ed}`;
  }
  return `${sMon} ${sd}–${eMon} ${ed}`;
}

const CADENCE_LABELS = {
  one_time: 'One-time',
  semi_annual: 'Semi-Annual',
  annual: 'Annual',
};

const WANTS_SWEEP_MODE_OPTIONS = [
  { value: 'split_50_50', label: '50/50 Wants & Emergency' },
  { value: 'emergency_100', label: '100% Emergency Fund' },
  { value: 'wants_100', label: '100% Next Month Wants' },
  { value: 'manual', label: 'Manual Only (Close Month)' },
];

const EMPTY_FUND_FORM = {
  name: '',
  target_amount: '',
  saved_amount: '0',
  start_date: '',
  target_date: '',
  cadence: 'one_time',
  monthly_override: '',
};

export default function BudgetPlanPanel({
  plan,
  budgetSettings,
  sinkingFunds = [],
  recurring = [],
  categories = [],
  monthExpenses = [],
  allIncome = [],
  allExpenses = [],
  bucketTransfers = [],
  cashOnHandBalance = 0,
  unpaidCreditCardStatementsTotal = 0,
  openOwedToMeTotal = 0,
  openIOweTotal = 0,
  schemaMigrationRequired = false,
  saving = false,
  onSaveBudgetSettings,
  onAddSinkingFund,
  onUpdateSinkingFund,
  onDeleteSinkingFund,
  onToggleVariableBillSettled,
  onLogFlexibleRecurring,
  onAssignIncome,
  onAddBucketTransfer,
  onDeleteBucketTransfer,
  onOpenCloseout,
}) {
  const [editingEmergency, setEditingEmergency] = useState(false);
  const [emergencyDraft, setEmergencyDraft] = useState({
    emergency_mode: budgetSettings?.emergency_mode || 'percent',
    emergency_value: String(budgetSettings?.emergency_value ?? 20),
    emergency_current_balance: String(budgetSettings?.emergency_current_balance ?? 0),
    emergency_target: String(budgetSettings?.emergency_target ?? 0),
    default_spillover_wants_pct: String(budgetSettings?.default_spillover_wants_pct ?? 50),
    grocery_budget: String(budgetSettings?.grocery_budget ?? 8000),
    utilities_budget: String(budgetSettings?.utilities_budget ?? 0),
    wants_sweep_mode: normalizeWantsSweepMode(budgetSettings?.wants_sweep_mode),
  });

  const [fundFormOpen, setFundFormOpen] = useState(false);
  const [editingFundId, setEditingFundId] = useState(null);
  const [fundDraft, setFundDraft] = useState(EMPTY_FUND_FORM);
  const [topUpFundId, setTopUpFundId] = useState(null);
  const [topUpAmount, setTopUpAmount] = useState('');

  const [confirmFlexId, setConfirmFlexId] = useState(null);
  const [flexAmount, setFlexAmount] = useState('');
  const [flexDate, setFlexDate] = useState(todayLocalYmd());
  const [flexSubmitGuard] = useState(() => createSubmitGuard());
  const [savingFlexId, setSavingFlexId] = useState(null);

  const [hoveredPopoverKey, setHoveredPopoverKey] = useState(null);
  const [pinnedPopoverKey, setPinnedPopoverKey] = useState(null);
  const [flippedPopoverKeys, setFlippedPopoverKeys] = useState(() => ({}));
  const closeTimerRef = useRef(null);
  const triggerRefs = useRef({});

  const [transferModalOpen, setTransferModalOpen] = useState(false);
  const [transferInitialFrom, setTransferInitialFrom] = useState('emergency');
  const [transferInitialTo, setTransferInitialTo] = useState('wants');
  const [closeoutModalOpen, setCloseoutModalOpen] = useState(false);
  const [forecastModalOpen, setForecastModalOpen] = useState(false);
  const [pausedFundsOpen, setPausedFundsOpen] = useState(false);
  const [collapsedSections, setCollapsedSections] = useState(readCollapsedSections);

  const toggleSection = (key) => {
    setCollapsedSections((prev) => {
      const next = { ...prev, [key]: !prev[key] };
      try {
        window.localStorage.setItem(COLLAPSED_SECTIONS_KEY, JSON.stringify(next));
      } catch {
        // ignore storage errors
      }
      return next;
    });
  };

  const categoryCapStatuses = useMemo(
    () =>
      computeCategoryCapStatuses({
        expenses: monthExpenses,
        categories,
      }),
    [monthExpenses, categories],
  );

  const sinkingFundsTotalSaved = useMemo(() => {
    const contribById = new Map();
    for (const c of plan?.sinkingFundContributions || []) {
      if (c?.fund?.id) {
        contribById.set(
          c.fund.id,
          Math.max(0, Number(c.effectiveSaved ?? c.fund.saved_amount) || 0),
        );
      }
    }
    let total = 0;
    for (const sf of sinkingFunds || []) {
      if (!sf) continue;
      total += contribById.has(sf.id)
        ? contribById.get(sf.id)
        : Math.max(0, Number(sf.saved_amount) || 0);
    }
    return fromCents(toCents(total));
  }, [plan?.sinkingFundContributions, sinkingFunds]);

  const emergencyFundBalanceForNet = Number(
    plan?.settledEmergencyBalance ??
      plan?.effectiveEmergencyBalance ??
      budgetSettings?.emergency_current_balance ??
      0,
  );

  const netCashPosition = useMemo(
    () =>
      computeNetCashPosition({
        cashOnHand: cashOnHandBalance,
        emergencyFundBalance: emergencyFundBalanceForNet,
        sinkingFundsTotalSaved,
        unpaidCreditCardStatementsTotal,
        openOwedToMeTotal,
        openIOweTotal,
      }),
    [
      cashOnHandBalance,
      emergencyFundBalanceForNet,
      sinkingFundsTotalSaved,
      unpaidCreditCardStatementsTotal,
      openOwedToMeTotal,
      openIOweTotal,
    ],
  );

  const clearCloseTimer = () => {
    if (closeTimerRef.current) {
      clearTimeout(closeTimerRef.current);
      closeTimerRef.current = null;
    }
  };

  useEffect(() => () => clearCloseTimer(), []);

  useEffect(() => {
    if (!pinnedPopoverKey && !hoveredPopoverKey) return undefined;
    const handleKeyDown = (event) => {
      if (event.key === 'Escape') {
        clearCloseTimer();
        setPinnedPopoverKey(null);
        setHoveredPopoverKey(null);
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [pinnedPopoverKey, hoveredPopoverKey]);

  useEffect(() => {
    if (!pinnedPopoverKey) return undefined;
    const handleOutsideClick = (event) => {
      const container = triggerRefs.current[pinnedPopoverKey];
      if (container && !container.contains(event.target)) {
        setPinnedPopoverKey(null);
      }
    };
    document.addEventListener('mousedown', handleOutsideClick);
    return () => document.removeEventListener('mousedown', handleOutsideClick);
  }, [pinnedPopoverKey]);

  if (!plan) return null;

  const fmt = (val) => formatCurrency(val);

  const shouldFlipUp = (keyId, defaultFlipUp = false) => {
    if (defaultFlipUp) return true;
    const el = triggerRefs.current[keyId];
    if (!el || typeof window === 'undefined') return false;
    const rect = el.getBoundingClientRect();
    const spaceBelow = window.innerHeight - rect.bottom;
    const spaceAbove = rect.top;
    return spaceBelow < 280 && spaceAbove > spaceBelow;
  };

  const openHoverPopover = (keyId, defaultFlipUp = false) => {
    clearCloseTimer();
    const nextFlip = shouldFlipUp(keyId, defaultFlipUp);
    setFlippedPopoverKeys((prev) =>
      prev[keyId] === nextFlip ? prev : { ...prev, [keyId]: nextFlip },
    );
    setHoveredPopoverKey(keyId);
  };

  const scheduleCloseHoverPopover = (keyId) => {
    clearCloseTimer();
    closeTimerRef.current = setTimeout(() => {
      setHoveredPopoverKey((prev) => (prev === keyId ? null : prev));
    }, 160);
  };

  const togglePinnedPopover = (keyId, defaultFlipUp = false) => {
    clearCloseTimer();
    const nextFlip = shouldFlipUp(keyId, defaultFlipUp);
    setFlippedPopoverKeys((prev) =>
      prev[keyId] === nextFlip ? prev : { ...prev, [keyId]: nextFlip },
    );
    setPinnedPopoverKey((prev) => (prev === keyId ? null : keyId));
  };

  const getPopoverHandlers = (keyId, hasItems, defaultFlipUp = false) => {
    if (!hasItems) return {};
    return {
      onMouseEnter: () => openHoverPopover(keyId, defaultFlipUp),
      onMouseLeave: () => scheduleCloseHoverPopover(keyId),
      onFocus: () => openHoverPopover(keyId, defaultFlipUp),
      onBlur: (e) => {
        if (!e.currentTarget.contains(e.relatedTarget)) {
          scheduleCloseHoverPopover(keyId);
        }
      },
      onClick: () => togglePinnedPopover(keyId, defaultFlipUp),
      onKeyDown: (e) => {
        if (e.target === e.currentTarget && (e.key === 'Enter' || e.key === ' ')) {
          e.preventDefault();
          togglePinnedPopover(keyId, defaultFlipUp);
        }
      },
    };
  };

  const renderBudgetRow = ({
    keyId,
    label,
    note,
    noteClass = '',
    value,
    valueClass = '',
    rowClass = '',
    items = [],
    popoverTitle,
    secondaryTitle,
    secondaryItems = [],
    customPopover = null,
    defaultFlipUp = false,
  }) => {
    const hasPrimary = Array.isArray(items) && items.length > 0;
    const hasSecondary = Array.isArray(secondaryItems) && secondaryItems.length > 0;
    const hasItems = Boolean(customPopover) || hasPrimary || hasSecondary;
    const isOpen = hasItems && (pinnedPopoverKey === keyId || hoveredPopoverKey === keyId);
    const isFlippedUp = Boolean(flippedPopoverKeys[keyId] || defaultFlipUp);

    const formatPopoverAmt = (amt) => {
      const n = Number(amt) || 0;
      return n < 0 ? `-${fmt(Math.abs(n))}` : fmt(n);
    };

    return (
      <div
        key={keyId}
        ref={(node) => {
          if (node) triggerRefs.current[keyId] = node;
          else delete triggerRefs.current[keyId];
        }}
        className={`bp-wf-row ${rowClass} ${hasItems ? 'bp-wf-row--interactive' : ''} ${
          isOpen ? 'is-popover-open' : ''
        }`.trim()}
        tabIndex={hasItems ? 0 : undefined}
        aria-expanded={hasItems ? isOpen : undefined}
        {...getPopoverHandlers(keyId, hasItems, defaultFlipUp)}
      >
        <div className="bp-wf-label">
          <span>{label}</span>
          {note && <span className={`bp-wf-note tabular-nums ${noteClass}`.trim()}>{note}</span>}
        </div>
        <span className={`bp-wf-val tabular-nums ${valueClass}`}>{value}</span>

        {isOpen && (
          <div
            className={`bp-wf-popover ${isFlippedUp ? 'bp-wf-popover--up' : ''}`.trim()}
            role="region"
            aria-label={popoverTitle || label}
            onMouseEnter={() => openHoverPopover(keyId, defaultFlipUp)}
            onMouseLeave={() => scheduleCloseHoverPopover(keyId)}
            onClick={(e) => e.stopPropagation()}
          >
            <div className="bp-wf-popover-scroll">
              {customPopover ? (
                customPopover
              ) : (
                <>
                  {hasPrimary && (
                    <>
                      <div className="bp-wf-popover-title">{popoverTitle || label}</div>
                      <ul className="bp-wf-popover-list">
                        {items.map((item, idx) => (
                          <li key={`${keyId}-${idx}`} className="bp-wf-popover-item">
                            <span className="bp-wf-popover-name">{item.label}</span>
                            <span
                              className={`bp-wf-popover-amt tabular-nums ${
                                Number(item.amount) < 0 ? 'is-danger' : ''
                              }`}
                            >
                              {formatPopoverAmt(item.amount)}
                            </span>
                          </li>
                        ))}
                      </ul>
                    </>
                  )}
                  {hasSecondary && (
                    <div className={hasPrimary ? 'bp-wf-popover-section' : ''}>
                      <div className="bp-wf-popover-title">{secondaryTitle || 'Summary'}</div>
                      <ul className="bp-wf-popover-list">
                        {secondaryItems.map((item, idx) => (
                          <li key={`${keyId}-sec-${idx}`} className="bp-wf-popover-item">
                            <span className="bp-wf-popover-name">{item.label}</span>
                            <span
                              className={`bp-wf-popover-amt tabular-nums ${
                                Number(item.amount) < 0 ? 'is-danger' : ''
                              }`}
                            >
                              {formatPopoverAmt(item.amount)}
                            </span>
                          </li>
                        ))}
                      </ul>
                    </div>
                  )}
                </>
              )}
            </div>
          </div>
        )}
      </div>
    );
  };

  const openEmergencyEditor = () => {
    setEmergencyDraft({
      emergency_mode: budgetSettings?.emergency_mode || 'percent',
      emergency_value: String(budgetSettings?.emergency_value ?? 20),
      emergency_current_balance: String(budgetSettings?.emergency_current_balance ?? 0),
      emergency_target: String(budgetSettings?.emergency_target ?? 0),
      default_spillover_wants_pct: String(budgetSettings?.default_spillover_wants_pct ?? 50),
      grocery_budget: String(budgetSettings?.grocery_budget ?? 8000),
      utilities_budget: String(budgetSettings?.utilities_budget ?? 0),
      wants_sweep_mode: normalizeWantsSweepMode(budgetSettings?.wants_sweep_mode),
    });
    setEditingEmergency((prev) => !prev);
  };

  const handleSaveEmergency = async (e) => {
    e.preventDefault();
    if (!onSaveBudgetSettings) return;
    const rawSpillover = emergencyDraft.default_spillover_wants_pct;
    const parsedSpillover =
      rawSpillover !== '' && rawSpillover != null && Number.isFinite(Number(rawSpillover))
        ? Number(rawSpillover)
        : 50;
    const rawGrocery = emergencyDraft.grocery_budget;
    const parsedGrocery =
      rawGrocery !== '' && rawGrocery != null && Number.isFinite(Number(rawGrocery))
        ? Math.max(0, Number(rawGrocery))
        : 8000;
    const rawUtilities = emergencyDraft.utilities_budget;
    const parsedUtilities =
      rawUtilities !== '' && rawUtilities != null && Number.isFinite(Number(rawUtilities))
        ? Math.max(0, Number(rawUtilities))
        : 0;
    const res = await onSaveBudgetSettings({
      emergency_mode: emergencyDraft.emergency_mode,
      emergency_value: Math.max(0, Number(emergencyDraft.emergency_value) || 0),
      emergency_current_balance: Math.max(
        0,
        Number(emergencyDraft.emergency_current_balance) || 0,
      ),
      emergency_target: Math.max(0, Number(emergencyDraft.emergency_target) || 0),
      default_spillover_wants_pct: Math.min(100, Math.max(0, parsedSpillover)),
      grocery_budget: parsedGrocery,
      utilities_budget: parsedUtilities,
      wants_sweep_mode: normalizeWantsSweepMode(emergencyDraft.wants_sweep_mode),
    });
    if (!res?.error) {
      setEditingEmergency(false);
    }
  };

  const handleOpenAddFund = () => {
    setEditingFundId(null);
    setFundDraft({
      ...EMPTY_FUND_FORM,
      start_date: '',
      target_date: todayLocalYmd(),
    });
    setFundFormOpen(true);
  };

  const handleOpenEditFund = (fund) => {
    setEditingFundId(fund.id);
    setFundDraft({
      name: fund.name || '',
      target_amount: String(fund.target_amount ?? ''),
      saved_amount: String(fund.saved_amount ?? 0),
      start_date: fund.start_date ? String(fund.start_date).slice(0, 10) : '',
      target_date: String(fund.target_date || '').slice(0, 10),
      cadence: fund.cadence || 'one_time',
      monthly_override:
        fund.monthly_override != null && fund.monthly_override !== ''
          ? String(fund.monthly_override)
          : '',
    });
    setFundFormOpen(true);
  };

  const handleSaveFund = async (e) => {
    e.preventDefault();
    const targetAmt = Number(fundDraft.target_amount);
    if (!fundDraft.name.trim() || !targetAmt || targetAmt <= 0 || !fundDraft.target_date) {
      return;
    }
    const payload = {
      name: fundDraft.name.trim(),
      target_amount: targetAmt,
      saved_amount: Math.max(0, Number(fundDraft.saved_amount) || 0),
      start_date: fundDraft.start_date || null,
      target_date: fundDraft.target_date,
      cadence: fundDraft.cadence || 'one_time',
      monthly_override:
        fundDraft.monthly_override === '' ? null : Math.max(0, Number(fundDraft.monthly_override)),
    };
    const res = editingFundId
      ? await onUpdateSinkingFund?.(editingFundId, payload)
      : await onAddSinkingFund?.(payload);
    if (!res?.error) {
      setFundFormOpen(false);
      setEditingFundId(null);
      setFundDraft(EMPTY_FUND_FORM);
    }
  };

  const handleConfirmTopUp = async (fund) => {
    const addAmt = Number(topUpAmount);
    if (!addAmt || addAmt <= 0) return;
    const nextSaved = Math.max(0, (Number(fund.saved_amount) || 0) + addAmt);
    const res = await onUpdateSinkingFund?.(fund.id, { saved_amount: nextSaved });
    if (!res?.error) {
      setTopUpFundId(null);
      setTopUpAmount('');
    }
  };

  const handleOpenFlexConfirm = (item) => {
    setConfirmFlexId(item.rule.id);
    setFlexAmount(String(item.rule.amount ?? ''));
    setFlexDate(defaultDateForViewedMonth(plan.year, plan.month));
  };

  const handleConfirmFlex = async (item) => {
    if (flexSubmitGuard.isInFlight) return;
    const amt = Number(flexAmount);
    if (!amt || amt <= 0) return;
    if (!flexSubmitGuard.tryAcquire()) return;
    setSavingFlexId(item.rule.id);
    const targetDate = flexDate || defaultDateForViewedMonth(plan.year, plan.month);
    try {
      const res = await onLogFlexibleRecurring?.(item.rule, amt, targetDate);
      if (!res?.error) {
        setConfirmFlexId(null);
        setFlexAmount('');
      }
    } finally {
      flexSubmitGuard.release();
      setSavingFlexId(null);
    }
  };

  const wantsNegative = plan.wantsLeftMonth < 0;
  const isCurrentMonth = Boolean(plan.isCurrentMonth);
  const wantsSpentToday = Number(plan.wantsSpentToday) || 0;
  const todaySafeBudget = Number(plan.todaySafeBudget) || 0;
  const todayWantsRemaining = Number(plan.todayWantsRemaining) || 0;
  const isOverToday = Boolean(plan.isOverToday);
  const wantsTodayItems = Array.isArray(plan.wantsTodayItems) ? plan.wantsTodayItems : [];
  const hasTodayItems = isCurrentMonth && wantsTodayItems.length > 0;
  const isTodayPopoverOpen =
    hasTodayItems && (pinnedPopoverKey === 'today-wants' || hoveredPopoverKey === 'today-wants');
  const isTodayFlippedUp = Boolean(flippedPopoverKeys['today-wants']);

  const wantsSpentThisWeek = Number(plan.wantsSpentThisWeek) || 0;
  const weekSafeBudget = Number(plan.weekSafeBudget) || 0;
  const wantsLeftThisWeek = Number(plan.wantsLeftThisWeek) || 0;
  const isOverThisWeek = Boolean(plan.isOverThisWeek);
  const weekRangeLabel = formatWeekRangeLabel(plan.weekStartYmd, plan.weekEndYmd);

  const remainingDaysAfterToday = Number(plan.remainingDaysAfterToday) || 0;
  const wantsPerDayAfterToday = Number(plan.wantsPerDayAfterToday) || 0;

  const formatSigned = (val) => {
    const n = Number(val) || 0;
    return n < 0 ? `-${fmt(Math.abs(n))}` : fmt(n);
  };

  let wantsStatusText = 'On Track';
  let wantsStatusClass = 'is-emerald';
  if (wantsNegative) {
    wantsStatusText = 'Over Wants';
    wantsStatusClass = 'is-danger';
  } else if (isCurrentMonth && isOverThisWeek) {
    wantsStatusText = 'Over This Week';
    wantsStatusClass = 'is-danger';
  } else if (isCurrentMonth && isOverToday) {
    wantsStatusText = 'Over Today';
    wantsStatusClass = 'is-warning';
  }

  const todayBarRatio =
    todaySafeBudget <= 0
      ? wantsSpentToday > 0
        ? 1
        : 0
      : Math.min(1, Math.max(0, wantsSpentToday / Math.max(todaySafeBudget, 1)));
  const weekBarRatio =
    weekSafeBudget <= 0
      ? wantsSpentThisWeek > 0
        ? 1
        : 0
      : Math.min(1, Math.max(0, wantsSpentThisWeek / Math.max(weekSafeBudget, 1)));
  const groceryBudget = Number(plan.groceryBudget ?? budgetSettings?.grocery_budget ?? 8000);
  const extraGroceryIncome = Number(plan.extraGroceryIncome ?? 0);
  const monthGroceryTransferNet = Number(plan.monthGroceryTransferNet ?? 0);
  const effectiveGroceryBudget = Number(
    plan.effectiveGroceryBudget ??
      Math.max(0, groceryBudget + extraGroceryIncome + monthGroceryTransferNet),
  );
  const grocerySpent = Number(plan.grocerySpent ?? 0);
  const groceryRemaining = Number(
    plan.groceryRemaining ?? effectiveGroceryBudget - grocerySpent,
  );
  const groceryOverage = Number(
    plan.groceryOverage ?? Math.max(0, grocerySpent - effectiveGroceryBudget),
  );
  const groceryStatusText =
    groceryOverage > 0
      ? `${fmt(grocerySpent)} spent · ${fmt(groceryOverage)} over → Wants`
      : `${fmt(grocerySpent)} spent · ${fmt(Math.max(0, groceryRemaining))} left`;
  const groceryAdjustParts = [`Base ${fmt(groceryBudget)}`];
  if (extraGroceryIncome > 0) {
    groceryAdjustParts.push(`+${fmt(extraGroceryIncome)} extra`);
  }
  if (monthGroceryTransferNet !== 0) {
    groceryAdjustParts.push(
      `${monthGroceryTransferNet > 0 ? '+' : '-'}${fmt(Math.abs(monthGroceryTransferNet))} transfer`,
    );
  }
  const grocerySubtext =
    extraGroceryIncome > 0 || monthGroceryTransferNet !== 0
      ? `${groceryAdjustParts.join(' ')} = ${fmt(effectiveGroceryBudget)} · ${groceryStatusText}`
      : groceryStatusText;
  const grocerySecondaryItems = [
    ...(extraGroceryIncome > 0 ? plan.directGroceryItems || [] : []),
    ...(monthGroceryTransferNet !== 0
      ? [
          {
            label:
              monthGroceryTransferNet > 0 ? 'Bucket Transfers (In)' : 'Bucket Transfers (Out)',
            amount: monthGroceryTransferNet,
          },
        ]
      : []),
  ];

  const utilitiesBudget = Number(plan.utilitiesBudget ?? budgetSettings?.utilities_budget ?? 0);
  const extraUtilitiesIncome = Number(plan.extraUtilitiesIncome ?? 0);
  const monthUtilitiesTransferNet = Number(plan.monthUtilitiesTransferNet ?? 0);
  const showUtilitiesRow = Boolean(plan.utilitiesBudgetActive) || utilitiesBudget > 0;
  const effectiveUtilitiesBudget = Number(
    plan.effectiveUtilitiesBudget ??
      Math.max(0, utilitiesBudget + extraUtilitiesIncome + monthUtilitiesTransferNet),
  );
  const utilitiesSpent = Number(plan.utilitiesSpent ?? 0);
  const utilitiesRemaining = Number(
    plan.utilitiesRemaining ?? Math.max(0, effectiveUtilitiesBudget - utilitiesSpent),
  );
  const utilitiesOverage = Number(
    plan.utilitiesOverage ?? Math.max(0, utilitiesSpent - effectiveUtilitiesBudget),
  );
  const utilitiesStatusText =
    utilitiesOverage > 0
      ? `${fmt(utilitiesSpent)} spent · ${fmt(utilitiesOverage)} over → Wants`
      : `${fmt(utilitiesSpent)} spent · ${fmt(Math.max(0, utilitiesRemaining))} left`;
  const utilitiesAdjustParts = [`Base ${fmt(utilitiesBudget)}`];
  if (extraUtilitiesIncome > 0) {
    utilitiesAdjustParts.push(`+${fmt(extraUtilitiesIncome)} extra`);
  }
  if (monthUtilitiesTransferNet !== 0) {
    utilitiesAdjustParts.push(
      `${monthUtilitiesTransferNet > 0 ? '+' : '-'}${fmt(Math.abs(monthUtilitiesTransferNet))} transfer`,
    );
  }
  const utilitiesSubtext =
    extraUtilitiesIncome > 0 || monthUtilitiesTransferNet !== 0
      ? `${utilitiesAdjustParts.join(' ')} = ${fmt(effectiveUtilitiesBudget)} · ${utilitiesStatusText}`
      : utilitiesStatusText;
  const utilitiesSpentItems = Array.isArray(plan.utilitiesSpentItems)
    ? plan.utilitiesSpentItems
    : [];
  const utilitiesSecondaryItems = [
    ...(extraUtilitiesIncome > 0 ? plan.directUtilitiesItems || [] : []),
    ...(monthUtilitiesTransferNet !== 0
      ? [
          {
            label:
              monthUtilitiesTransferNet > 0 ? 'Bucket Transfers (In)' : 'Bucket Transfers (Out)',
            amount: monthUtilitiesTransferNet,
          },
        ]
      : []),
  ];
  const utilitiesPopoverItems =
    utilitiesSpentItems.length > 0
      ? utilitiesSpentItems
      : utilitiesSecondaryItems.length === 0
        ? [{ label: 'Remaining Utilities / Bills Budget', amount: utilitiesRemaining }]
        : [];

  const baseWantsBreakdown = Array.isArray(plan.wantsAllowanceBreakdown)
    ? plan.wantsAllowanceBreakdown
    : [];
  const hasGroceryOverageItem = baseWantsBreakdown.some(
    (item) =>
      item?.kind === 'grocery_overage' ||
      String(item?.label || '').toLowerCase().includes('grocery'),
  );
  const hasUtilitiesOverageItem = baseWantsBreakdown.some(
    (item) =>
      item?.kind === 'utilities_overage' ||
      String(item?.label || '').toLowerCase().includes('utilities'),
  );
  let wantsAllowanceItems =
    groceryOverage > 0 && !hasGroceryOverageItem
      ? [
          ...baseWantsBreakdown,
          { label: '- Grocery Overage', amount: -groceryOverage, kind: 'grocery_overage' },
        ]
      : baseWantsBreakdown;
  if (utilitiesOverage > 0 && !hasUtilitiesOverageItem) {
    wantsAllowanceItems = [
      ...wantsAllowanceItems,
      { label: '- Utilities Overage', amount: -utilitiesOverage, kind: 'utilities_overage' },
    ];
  }
  const wantsOverageNoteParts = [];
  if (groceryOverage > 0) {
    wantsOverageNoteParts.push(`Grocery (${fmt(groceryOverage)})`);
  }
  if (utilitiesOverage > 0) {
    wantsOverageNoteParts.push(`Utilities (${fmt(utilitiesOverage)})`);
  }
  const wantsOverageNote =
    wantsOverageNoteParts.length > 0
      ? `- ${wantsOverageNoteParts.join(' & ')} overage deducted`
      : undefined;

  const wantsCategories = Array.isArray(plan.wantsCategoryBreakdown)
    ? plan.wantsCategoryBreakdown
    : [];
  const wantsCategoryPopoverItems = wantsCategories.map((c) => ({
    label: `${c.categoryName} (${c.count})`,
    amount: c.amount,
  }));
  const wantsCategoryNote =
    wantsCategories.length > 0
      ? `Categories: ${wantsCategories
          .slice(0, 3)
          .map((c) => c.categoryName)
          .join(', ')}${wantsCategories.length > 3 ? ` +${wantsCategories.length - 3} more` : ''}`
      : undefined;

  const emergencyTarget = Number(budgetSettings?.emergency_target) || 0;
  const startingEmergencyBalance = Number(budgetSettings?.emergency_current_balance ?? 0);
  const settledEmergencyBalance = Number(
    plan.settledEmergencyBalance ?? plan.effectiveEmergencyBalance ?? startingEmergencyBalance,
  );
  const monthEfLockedFromPlan = Number(plan.monthEfLockedFromPlan ?? 0);
  const monthEmergencyPlanRemaining = Number(
    plan.monthEmergencyPlanRemaining ??
      Math.max(0, (Number(plan.emergencyAllocation) || 0) - monthEfLockedFromPlan),
  );
  const projectedEmergencyBalance = Number(
    plan.projectedEmergencyBalance ?? settledEmergencyBalance + monthEmergencyPlanRemaining,
  );
  const emergencyPctProgress =
    emergencyTarget > 0
      ? Math.min(100, Math.round((settledEmergencyBalance / emergencyTarget) * 100))
      : 0;
  const monthDirectEmergency = Number(plan.monthDirectEmergencyIncome ?? 0);
  const monthEmergencySpent = Number(plan.monthEmergencyFundSpent ?? 0);
  const baseEmergencyAmount = Number(plan.baseEmergencyAllocation ?? 0);
  const isFixedEmergencyMode = budgetSettings?.emergency_mode === 'fixed';
  const emergencyNonBaseItems = (plan.emergencyBreakdown || []).filter(
    (item) => item?.kind !== 'base',
  );
  const autoSweepToEf = Number(plan.priorMonthAutoSweep?.toEmergency ?? 0);
  const spilloverToEf = Number(
    plan.totalSpilloverToEmergency ??
      emergencyNonBaseItems
        .filter((item) => item?.kind === 'spillover')
        .reduce((sum, item) => sum + (Number(item?.amount) || 0), 0),
  );
  const hasSeparateEfAdditions = autoSweepToEf > 0 || spilloverToEf > 0;
  const efSplitParts = [];
  if (hasSeparateEfAdditions) {
    efSplitParts.push(
      isFixedEmergencyMode
        ? `Fixed ${fmt(baseEmergencyAmount)}`
        : `${Number(budgetSettings?.emergency_value ?? 20)}% (${fmt(baseEmergencyAmount)})`,
    );
    if (spilloverToEf > 0) {
      efSplitParts.push(`${fmt(spilloverToEf)} Spillover`);
    }
    if (autoSweepToEf > 0) {
      efSplitParts.push(`${fmt(autoSweepToEf)} Auto-Sweep`);
    }
  }
  const efNoteParts = [];
  if (efSplitParts.length > 0) {
    efNoteParts.push(efSplitParts.join(' + '));
  }
  efNoteParts.push(
    `Settled EF: ${fmt(settledEmergencyBalance)}`,
    `Projected: ${fmt(projectedEmergencyBalance)}`,
  );
  if (emergencyTarget > 0) {
    efNoteParts.push(`${emergencyPctProgress}% of ${fmt(emergencyTarget)}`);
  }
  if (monthEmergencySpent > 0) {
    efNoteParts.push(`-${fmt(monthEmergencySpent)} used this month`);
  }
  const emergencySubtext = efNoteParts.join(' · ');
  const emergencySpentItems = Array.isArray(plan.emergencyFundSpentItems)
    ? plan.emergencyFundSpentItems
    : [];
  const emergencySources = Array.isArray(plan.emergencySourceBreakdown)
    ? plan.emergencySourceBreakdown
    : [];
  const emergencyDirectItems = Array.isArray(plan.emergencyDirectItems)
    ? plan.emergencyDirectItems
    : [];
  const monthEfTransferItems = Array.isArray(plan.monthEfTransferItems)
    ? plan.monthEfTransferItems
    : [];
  const normalizedEfTransfers = monthEfTransferItems.map((tr) => {
    const hasBuckets = Boolean(tr.from_bucket || tr.to_bucket);
    const rawAmt = Number(tr.amount) || 0;
    const signedAmt = hasBuckets
      ? tr.to_bucket === 'emergency'
        ? Math.abs(rawAmt)
        : -Math.abs(rawAmt)
      : rawAmt;
    let label = tr.label;
    if (!label) {
      if (tr.from_bucket === 'monthly_ef_plan' && tr.to_bucket === 'emergency') {
        label = 'Locked from Monthly EF Plan';
      } else if (tr.to_bucket === 'emergency') {
        label = `Transfer from ${BUCKET_LABELS[tr.from_bucket] || tr.from_bucket || 'Bucket'}`;
      } else {
        label = `Transfer to ${BUCKET_LABELS[tr.to_bucket] || tr.to_bucket || 'Bucket'}`;
      }
      if (tr.note && tr.note !== 'Lock monthly EF plan') {
        label = `${label} (${tr.note})`;
      }
    }
    return {
      label,
      amount: signedAmt,
    };
  });
  const monthEfTransfersNet = normalizedEfTransfers.reduce((sum, item) => sum + item.amount, 0);
  const priorMonthsNetEf =
    settledEmergencyBalance -
    (startingEmergencyBalance + monthDirectEmergency + monthEfTransfersNet - monthEmergencySpent);

  const baseEmergencyRowLabel = isFixedEmergencyMode
    ? 'Fixed Emergency Allocation'
    : `${Number(budgetSettings?.emergency_value ?? 20)}% of Left to Allocate`;
  const showBaseEmergencySection = baseEmergencyAmount > 0 || emergencySources.length > 0;

  const formatSignedEf = (val) => {
    const n = Number(val) || 0;
    return n < 0 ? `-${fmt(Math.abs(n))}` : `+${fmt(n)}`;
  };

  const emergencyPopoverContent = (
    <>
      <div className="bp-wf-popover-title">SETTLED EF BALANCE</div>
      <ul className="bp-wf-popover-list">
        {startingEmergencyBalance > 0 && (
          <li className="bp-wf-popover-item">
            <span className="bp-wf-popover-name">Starting Balance</span>
            <span className="bp-wf-popover-amt tabular-nums">
              {fmt(startingEmergencyBalance)}
            </span>
          </li>
        )}

        {emergencyDirectItems.length > 0
          ? emergencyDirectItems.map((item, idx) => (
              <li key={`ef-dir-${idx}`} className="bp-wf-popover-item">
                <span className="bp-wf-popover-name">{`+ ${item.label} (Direct/Split)`}</span>
                <span className="bp-wf-popover-amt tabular-nums">{`+${fmt(item.amount)}`}</span>
              </li>
            ))
          : monthDirectEmergency > 0 && (
              <li className="bp-wf-popover-item">
                <span className="bp-wf-popover-name">+ Direct EF Income (this month)</span>
                <span className="bp-wf-popover-amt tabular-nums">
                  {`+${fmt(monthDirectEmergency)}`}
                </span>
              </li>
            )}

        {normalizedEfTransfers.map((tr, idx) => (
          <li key={`ef-tr-${idx}`} className="bp-wf-popover-item">
            <span className="bp-wf-popover-name">
              {`${tr.amount >= 0 ? '+' : '-'} ${tr.label}`}
            </span>
            <span
              className={`bp-wf-popover-amt tabular-nums ${
                tr.amount < 0 ? 'is-danger' : ''
              }`}
            >
              {formatSignedEf(tr.amount)}
            </span>
          </li>
        ))}

        {Math.abs(priorMonthsNetEf) >= 0.01 && (
          <li className="bp-wf-popover-item">
            <span className="bp-wf-popover-name">Prior Months Net EF Activity</span>
            <span
              className={`bp-wf-popover-amt tabular-nums ${
                priorMonthsNetEf < 0 ? 'is-danger' : ''
              }`}
            >
              {formatSignedEf(priorMonthsNetEf)}
            </span>
          </li>
        )}

        {monthEmergencySpent > 0 &&
          (emergencySpentItems.length > 0 ? (
            emergencySpentItems.map((it, idx) => (
              <li key={`ef-spent-${idx}`} className="bp-wf-popover-item">
                <span className="bp-wf-popover-name">
                  {`- ${it.label || 'EF Expense'}${
                    it.categoryName ? ` (${it.categoryName})` : ''
                  }`}
                </span>
                <span className="bp-wf-popover-amt tabular-nums is-danger">
                  {`-${fmt(Math.abs(Number(it.amount) || 0))}`}
                </span>
              </li>
            ))
          ) : (
            <li className="bp-wf-popover-item">
              <span className="bp-wf-popover-name">- EF Used This Month</span>
              <span className="bp-wf-popover-amt tabular-nums is-danger">
                {`-${fmt(monthEmergencySpent)}`}
              </span>
            </li>
          ))}

        <li className="bp-wf-popover-item bp-wf-popover-item--total">
          <span className="bp-wf-popover-name">Settled EF Balance</span>
          <span className="bp-wf-popover-amt tabular-nums">{fmt(settledEmergencyBalance)}</span>
        </li>

        {emergencyTarget > 0 && (
          <li className="bp-wf-popover-item">
            <span className="bp-wf-popover-name">
              {`Target (${emergencyPctProgress}% funded)`}
            </span>
            <span className="bp-wf-popover-amt tabular-nums is-muted">
              {fmt(emergencyTarget)}
            </span>
          </li>
        )}
      </ul>

      <div className="bp-wf-popover-section">
        <div className="bp-wf-popover-title">THIS MONTH&apos;S PLANNED EF</div>
        {showBaseEmergencySection && (
          <>
            <ul className="bp-wf-popover-list">
              <li className="bp-wf-popover-item bp-wf-popover-item--header">
                <span className="bp-wf-popover-name">{baseEmergencyRowLabel}</span>
                <span className="bp-wf-popover-amt tabular-nums">{fmt(baseEmergencyAmount)}</span>
              </li>
            </ul>
            {emergencySources.length > 0 && (
              <div className="bp-wf-popover-subblock">
                <div className="bp-wf-popover-subtitle">BY INCOME SOURCE</div>
                <ul className="bp-wf-popover-list bp-wf-popover-sublist">
                  {emergencySources.map((src, idx) => {
                    const incomeAmt = Number(src.incomeAmount) || 0;
                    const allocAmt = Number(src.allocatableAmount) || 0;
                    const efAmt = Number(src.efAmount) || 0;
                    let subTag = null;
                    if (allocAmt > 0 && allocAmt < incomeAmt) {
                      subTag = 'after fixed bills';
                    } else if (incomeAmt > 0 && efAmt === 0 && allocAmt === 0) {
                      subTag = 'covered fixed bills';
                    }
                    return (
                      <li
                        key={`ef-src-${idx}`}
                        className="bp-wf-popover-item bp-wf-popover-subitem"
                      >
                        <span className="bp-wf-popover-name-wrap">
                          <span className="bp-wf-popover-name">{src.label}</span>
                          {subTag && <span className="bp-wf-popover-tag">{subTag}</span>}
                        </span>
                        <span
                          className={`bp-wf-popover-amt tabular-nums ${
                            efAmt === 0 ? 'is-muted' : ''
                          }`}
                        >
                          {fmt(efAmt)}
                        </span>
                      </li>
                    );
                  })}
                </ul>
              </div>
            )}
          </>
        )}

        <ul className="bp-wf-popover-list">
          {hasSeparateEfAdditions && showBaseEmergencySection && (
            <li className="bp-wf-popover-subtitle bp-wf-popover-subtitle--spaced">
              SEPARATE ADDITIONS (ON TOP OF BASE RESERVE)
            </li>
          )}
          {emergencyNonBaseItems.map((item, idx) => (
            <li key={`ef-extra-${idx}`} className="bp-wf-popover-item">
              <span className="bp-wf-popover-name">{item.label}</span>
              <span className="bp-wf-popover-amt tabular-nums">{fmt(item.amount)}</span>
            </li>
          ))}

          {monthEfLockedFromPlan > 0 && (
            <li className="bp-wf-popover-item">
              <span className="bp-wf-popover-name">- Already locked into Settled EF</span>
              <span className="bp-wf-popover-amt tabular-nums is-muted">
                {`-${fmt(monthEfLockedFromPlan)}`}
              </span>
            </li>
          )}

          <li className="bp-wf-popover-item bp-wf-popover-item--header">
            <span className="bp-wf-popover-name">Remaining Planned EF</span>
            <span className="bp-wf-popover-amt tabular-nums">
              {fmt(monthEmergencyPlanRemaining)}
            </span>
          </li>
        </ul>

        {monthEmergencyPlanRemaining > 0 && onAddBucketTransfer && (
          <button
            type="button"
            className="bp-popover-lock-btn"
            disabled={saving}
            onClick={() =>
              onAddBucketTransfer({
                transfer_date: defaultDateForViewedMonth(plan.year, plan.month),
                from_bucket: 'monthly_ef_plan',
                to_bucket: 'emergency',
                amount: monthEmergencyPlanRemaining,
                note: 'Lock monthly EF plan',
              })
            }
          >
            <Lock size={12} aria-hidden="true" />
            <span>{`Lock ${fmt(monthEmergencyPlanRemaining)} into Settled EF`}</span>
          </button>
        )}
      </div>

      <div className="bp-wf-popover-section">
        <ul className="bp-wf-popover-list">
          <li className="bp-wf-popover-item bp-wf-popover-item--total">
            <span className="bp-wf-popover-name">Projected EF (incl. this month)</span>
            <span className="bp-wf-popover-amt tabular-nums">
              {fmt(projectedEmergencyBalance)}
            </span>
          </li>
        </ul>
        <div className="bp-popover-footer-actions">
          <button
            type="button"
            className="bp-popover-link-btn"
            onClick={() => {
              clearCloseTimer();
              setPinnedPopoverKey(null);
              setHoveredPopoverKey(null);
              setTransferInitialFrom('emergency');
              setTransferInitialTo('wants');
              setTransferModalOpen(true);
            }}
          >
            <ArrowLeftRight size={12} aria-hidden="true" />
            <span>Transfer EF...</span>
          </button>
        </div>
      </div>
    </>
  );

  const autoSweep = plan.priorMonthAutoSweep;
  const extraAllocationItems = Array.isArray(plan.extraAllocationItems)
    ? plan.extraAllocationItems
    : [];
  const otherCashItems = Array.isArray(plan.otherCashItems) ? plan.otherCashItems : [];
  const hasExtraOrWindfall =
    Number(plan.extraAllocationsTotal || 0) > 0 ||
    Number(plan.otherCashTotal || 0) > 0 ||
    extraAllocationItems.length > 0 ||
    otherCashItems.length > 0;
  const extraAndWindfallTotal =
    (Number(plan.extraAllocationsTotal) || 0) + (Number(plan.otherCashTotal) || 0);

  const TARGET_BADGE_MAP = {
    wants: { label: 'Wants', cls: 'is-wants' },
    grocery: { label: 'Grocery', cls: 'is-grocery' },
    utilities: { label: 'Utilities', cls: 'is-utilities' },
    emergency: { label: 'Emergency', cls: 'is-emergency' },
    sinking: { label: 'Sinking Fund', cls: 'is-sinking' },
    next_month: { label: 'Next Month', cls: 'is-next-month' },
  };
  const grocerySliderVal = Math.min(
    30000,
    Math.max(0, Number(emergencyDraft.grocery_budget) || 0),
  );
  const utilitiesSliderVal = Math.min(
    30000,
    Math.max(0, Number(emergencyDraft.utilities_budget) || 0),
  );
  const pausedFunds = (sinkingFunds || []).filter((f) => f && f.is_active === false);

  const emergencyPctSliderVal = Math.min(
    100,
    Math.max(0, Number(emergencyDraft.emergency_value) || 0),
  );

  return (
    <section className="bp-section" aria-label="Monthly budget plan">
      {schemaMigrationRequired && (
        <div className="bp-migration-banner" role="status">
          <AlertTriangle size={16} aria-hidden="true" />
          <span>
            Run <code>supabase/migrations/20261201_v2_budget_sinking_calendar.sql</code> in
            Supabase SQL Editor to persist budget settings, sinking funds, and variable bill
            settlements.
          </span>
        </div>
      )}

      {/* Wants Budget Hero + Monthly Money Left Waterfall */}
      <div className="bp-top-grid">
        {/* Wants Budget Hero Card */}
        <article className="surface-card bp-hero-card">
          <div className="bp-card-header">
            <div className="bp-card-title-group">
              <span className="bp-icon-badge bp-icon-badge--emerald" aria-hidden="true">
                <Sparkles size={16} />
              </span>
              <div>
                <h2 className="bp-card-title">Wants Budget</h2>
                <p className="bp-card-sub">
                  {plan.remainingDaysInMonth}{' '}
                  {plan.remainingDaysInMonth === 1 ? 'day' : 'days'} remaining in period
                </p>
              </div>
            </div>
            <span className={`bp-status-pill ${wantsStatusClass}`}>
              {wantsStatusText}
            </span>
          </div>

          <div className="bp-hero-metrics">
            <div className="bp-hero-primary">
              <span className="bp-metric-label">Left This Month</span>
              <span
                className={`bp-hero-amount tabular-nums ${wantsNegative ? 'is-danger' : 'is-emerald'}`}
              >
                {fmt(plan.wantsLeftMonth)}
              </span>
            </div>

            {isCurrentMonth ? (
              <div className="bp-hero-pacing-grid">
                <div
                  ref={(node) => {
                    if (node) triggerRefs.current['today-wants'] = node;
                    else delete triggerRefs.current['today-wants'];
                  }}
                  className={`bp-pacing-tile ${
                    hasTodayItems ? 'bp-pacing-tile--interactive' : ''
                  } ${isTodayPopoverOpen ? 'is-popover-open' : ''}`.trim()}
                  tabIndex={hasTodayItems ? 0 : undefined}
                  aria-expanded={hasTodayItems ? isTodayPopoverOpen : undefined}
                  {...getPopoverHandlers('today-wants', hasTodayItems, false)}
                >
                  <div className="bp-pacing-tile-head">
                    <span className="bp-metric-label">Today</span>
                    <span
                      className={`bp-tile-badge tabular-nums ${
                        isOverToday ? 'is-danger' : 'is-emerald'
                      }`}
                    >
                      {isOverToday
                        ? `Over ${fmt(Math.abs(todayWantsRemaining))}`
                        : `${fmt(todayWantsRemaining)} left`}
                    </span>
                  </div>
                  <span
                    className={`bp-pacing-val tabular-nums ${
                      todayWantsRemaining < 0 ? 'is-danger' : 'is-emerald'
                    }`}
                  >
                    {formatSigned(todayWantsRemaining)}
                  </span>
                  <div className="bp-tile-bar" aria-hidden="true">
                    <div
                      className={`bp-tile-bar-fill ${isOverToday ? 'is-danger' : 'is-emerald'}`}
                      style={{ width: `${Math.round(todayBarRatio * 1000) / 10}%` }}
                    />
                  </div>
                  <span className="bp-tile-sub tabular-nums">
                    Spent {fmt(wantsSpentToday)} of {fmt(todaySafeBudget)} limit
                  </span>

                  {isTodayPopoverOpen && (
                    <div
                      className={`bp-wf-popover bp-wf-popover--today ${
                        isTodayFlippedUp ? 'bp-wf-popover--up' : ''
                      }`.trim()}
                      role="region"
                      aria-label="Today's Wants Spend"
                      onMouseEnter={() => openHoverPopover('today-wants', false)}
                      onMouseLeave={() => scheduleCloseHoverPopover('today-wants')}
                      onClick={(e) => e.stopPropagation()}
                    >
                      <div className="bp-wf-popover-scroll">
                        <div className="bp-wf-popover-title">Today&apos;s Wants Spend</div>
                        <ul className="bp-wf-popover-list">
                          {wantsTodayItems.map((item, idx) => (
                            <li key={`today-want-${idx}`} className="bp-wf-popover-item">
                              <span className="bp-wf-popover-name-wrap">
                                <span className="bp-wf-popover-name">{item.label}</span>
                                {item.categoryName && (
                                  <span className="bp-wf-popover-tag">{item.categoryName}</span>
                                )}
                              </span>
                              <span className="bp-wf-popover-amt tabular-nums">
                                {fmt(item.amount)}
                              </span>
                            </li>
                          ))}
                        </ul>
                      </div>
                    </div>
                  )}
                </div>

                <div className="bp-pacing-tile">
                  <div className="bp-pacing-tile-head">
                    <span className="bp-metric-label">This Week</span>
                    {isOverThisWeek ? (
                      <span className="bp-tile-badge is-danger">Over</span>
                    ) : (
                      weekRangeLabel && (
                        <span className="bp-tile-badge is-muted tabular-nums">{weekRangeLabel}</span>
                      )
                    )}
                  </div>
                  <span
                    className={`bp-pacing-val tabular-nums ${
                      wantsLeftThisWeek < 0 ? 'is-danger' : 'is-emerald'
                    }`}
                  >
                    {formatSigned(wantsLeftThisWeek)}
                  </span>
                  <div className="bp-tile-bar" aria-hidden="true">
                    <div
                      className={`bp-tile-bar-fill ${isOverThisWeek ? 'is-danger' : 'is-emerald'}`}
                      style={{ width: `${Math.round(weekBarRatio * 1000) / 10}%` }}
                    />
                  </div>
                  <span className="bp-tile-sub tabular-nums">
                    Spent {fmt(wantsSpentThisWeek)} of {fmt(weekSafeBudget)} wk limit
                  </span>
                </div>
              </div>
            ) : (
              <div className="bp-hero-pacing-grid">
                <div className="bp-pacing-tile">
                  <span className="bp-metric-label">Safe / Day</span>
                  <span className={`bp-pacing-val tabular-nums ${wantsNegative ? 'is-danger' : ''}`}>
                    {fmt(plan.wantsPerDay)}
                  </span>
                </div>
                <div className="bp-pacing-tile">
                  <span className="bp-metric-label">Safe / Week</span>
                  <span className={`bp-pacing-val tabular-nums ${wantsNegative ? 'is-danger' : ''}`}>
                    {fmt(plan.wantsPerWeek)}
                  </span>
                </div>
              </div>
            )}
          </div>

          <div className="bp-hero-foot">
            <div className="bp-foot-stat">
              <span>Wants Allowance</span>
              <strong className="tabular-nums">{fmt(plan.wantsAllowance)}</strong>
            </div>
            <div className="bp-foot-stat">
              <span>Non-Essential Scheduled & Spent</span>
              <strong className="tabular-nums">{fmt(plan.wantsCommittedAndSpent)}</strong>
            </div>
            {isCurrentMonth && remainingDaysAfterToday > 0 && (
              <div className="bp-foot-stat">
                <span>Tomorrow+ Pace</span>
                <strong
                  className={`tabular-nums ${wantsPerDayAfterToday < 0 ? 'is-danger' : ''}`}
                >
                  {formatSigned(wantsPerDayAfterToday)}/day
                </strong>
              </div>
            )}
          </div>
        </article>

        {/* Budget Card */}
        <article className="surface-card bp-waterfall-card">
          <div className="bp-card-header">
            <div className="bp-card-title-group">
              <span className="bp-icon-badge bp-icon-badge--violet" aria-hidden="true">
                <ShieldCheck size={16} />
              </span>
              <div>
                <h2 className="bp-card-title">Budget</h2>
              </div>
            </div>
            <div className="bp-header-actions">
              <button
                type="button"
                className="bp-btn-ghost"
                onClick={() => setForecastModalOpen(true)}
              >
                <LineChart size={14} aria-hidden="true" />
                <span>Forecast</span>
              </button>
              <button
                type="button"
                className="bp-btn-closeout"
                onClick={() => {
                  if (onOpenCloseout) onOpenCloseout();
                  else setCloseoutModalOpen(true);
                }}
              >
                <CheckCircle2 size={14} aria-hidden="true" />
                <span>Close Month</span>
              </button>
              <button
                type="button"
                className="bp-btn-ghost"
                onClick={() => {
                  setTransferInitialFrom('emergency');
                  setTransferInitialTo('wants');
                  setTransferModalOpen(true);
                }}
              >
                <ArrowLeftRight size={14} aria-hidden="true" />
                <span>Transfer</span>
              </button>
              <button
                type="button"
                className="bp-btn-ghost"
                onClick={openEmergencyEditor}
                aria-expanded={editingEmergency}
              >
                <Settings2 size={14} aria-hidden="true" />
                <span>Budget Settings</span>
              </button>
            </div>
          </div>

          <div className="bp-waterfall-list">
            {renderBudgetRow({
              keyId: 'income',
              label: 'Budget Income',
              value: fmt(plan.plannedIncome),
              valueClass: 'is-income',
              items: plan.incomeBreakdown,
              popoverTitle: 'Budget Income',
            })}

            {renderBudgetRow({
              keyId: 'essentials',
              label: '- Essential Commitments',
              value: `-${fmt(plan.committedEssentials)}`,
              valueClass: 'is-deduct',
              items: plan.essentialBreakdown,
              popoverTitle: 'Essential Commitments',
            })}

            {renderBudgetRow({
              keyId: 'sinking',
              label: '- Sinking Funds',
              value: `-${fmt(plan.sinkingFundMonthly)}`,
              valueClass: 'is-deduct',
              items: plan.sinkingBreakdown,
              popoverTitle: 'Sinking Funds',
            })}

            {renderBudgetRow({
              keyId: 'grocery',
              label: '- Grocery Budget',
              note: grocerySubtext,
              noteClass: groceryOverage > 0 ? 'is-danger' : '',
              value: `-${fmt(groceryBudget)}`,
              valueClass: groceryOverage > 0 ? 'is-danger' : 'is-deduct',
              items: plan.groceryBreakdown || [],
              popoverTitle: 'Grocery Budget',
              secondaryTitle:
                grocerySecondaryItems.length > 0 ? 'Budget Adjustments' : undefined,
              secondaryItems: grocerySecondaryItems,
            })}

            {showUtilitiesRow &&
              renderBudgetRow({
                keyId: 'utilities',
                label: '- Utilities / Bills Budget',
                note: utilitiesSubtext,
                noteClass: utilitiesOverage > 0 ? 'is-danger' : '',
                value: `-${fmt(utilitiesBudget)}`,
                valueClass: utilitiesOverage > 0 ? 'is-danger' : 'is-deduct',
                items: utilitiesPopoverItems,
                popoverTitle: 'Utilities / Bills Budget',
                secondaryTitle:
                  utilitiesSecondaryItems.length > 0 ? 'Budget Adjustments' : undefined,
                secondaryItems: utilitiesSecondaryItems,
              })}

            <div className="bp-wf-row is-subtotal">
              <span className="bp-wf-label">= Left to Allocate</span>
              <span className="bp-wf-val tabular-nums">{fmt(plan.moneyLeftToAllocate)}</span>
            </div>

            {renderBudgetRow({
              keyId: 'emergency',
              label: `- Emergency Fund (${
                isFixedEmergencyMode
                  ? 'Fixed'
                  : `${Number(budgetSettings?.emergency_value ?? 20)}%`
              })`,
              note: emergencySubtext,
              noteClass: monthEmergencySpent > 0 ? 'is-violet' : '',
              value: `-${fmt(plan.emergencyAllocation)}`,
              valueClass: 'is-violet',
              customPopover: emergencyPopoverContent,
            })}

            {autoSweep?.total > 0 &&
              renderBudgetRow({
                keyId: 'prior-autosweep',
                label: '+ Prior-Month Auto-Sweep',
                note: `+${fmt(autoSweep.toWants)} Wants · +${fmt(autoSweep.toEmergency)} Emergency`,
                value: `+${fmt(autoSweep.total)}`,
                valueClass: 'is-income',
                items: (autoSweep.items || []).map((it) => ({
                  label: `${it.label} (+${fmt(it.toWants)} Wants / +${fmt(it.toEmergency)} EF)`,
                  amount: it.leftover,
                })),
                popoverTitle: 'Prior-Month Auto-Sweep',
              })}

            {renderBudgetRow({
              keyId: 'wants-allowance',
              label: '= Wants Allowance',
              note: wantsOverageNote,
              noteClass: wantsOverageNote ? 'is-danger' : '',
              value: fmt(plan.wantsAllowance),
              items: wantsAllowanceItems,
              popoverTitle: 'Wants Allowance',
              defaultFlipUp: true,
            })}

            {renderBudgetRow({
              keyId: 'wants-spent',
              label: '- Wants & Subscriptions',
              note: wantsCategoryNote,
              value: `-${fmt(plan.wantsCommittedAndSpent)}`,
              valueClass: 'is-deduct',
              items: plan.wantsSpentBreakdown,
              popoverTitle: 'Wants & Subscriptions',
              secondaryTitle: 'Categories in Wants',
              secondaryItems: wantsCategoryPopoverItems,
              defaultFlipUp: true,
            })}

            <div className="bp-wf-row is-total">
              <span className="bp-wf-label">= Wants Left</span>
              <span
                className={`bp-wf-val tabular-nums ${wantsNegative ? 'is-danger' : 'is-emerald'}`}
              >
                {fmt(plan.wantsLeftMonth)}
              </span>
            </div>
          </div>

          {editingEmergency && (
            <form className="bp-inline-editor" onSubmit={handleSaveEmergency}>
              <div className="bp-editor-header">
                <h3>Budget &amp; Allocation Settings</h3>
                <button
                  type="button"
                  className="bp-icon-close"
                  onClick={() => setEditingEmergency(false)}
                  aria-label="Close budget settings"
                >
                  <X size={15} />
                </button>
              </div>

              <div className="bp-editor-grid">
                <div className="bp-field">
                  <div className="bp-slider-header">
                    <span>Grocery Monthly Budget (₱)</span>
                    <span className="bp-slider-hint tabular-nums">
                      Deducted before Emergency Fund &amp; Wants
                    </span>
                  </div>
                  <div className="bp-slider-row">
                    <input
                      type="range"
                      min={0}
                      max={30000}
                      step={500}
                      aria-label="Grocery Budget slider"
                      value={grocerySliderVal}
                      onChange={(e) =>
                        setEmergencyDraft((prev) => ({ ...prev, grocery_budget: e.target.value }))
                      }
                    />
                    <input
                      type="number"
                      min="0"
                      step="0.01"
                      className="bp-slider-num"
                      aria-label="Grocery Monthly Budget amount"
                      value={emergencyDraft.grocery_budget}
                      onChange={(e) =>
                        setEmergencyDraft((prev) => ({ ...prev, grocery_budget: e.target.value }))
                      }
                      required
                    />
                  </div>
                </div>

                <div className="bp-field">
                  <div className="bp-slider-header">
                    <span>Utilities / Bills Monthly Budget (₱)</span>
                    <span className="bp-slider-hint tabular-nums">
                      Covers unlinked Bills / Utilities expenses like Meralco &amp; water
                    </span>
                  </div>
                  <div className="bp-slider-row">
                    <input
                      type="range"
                      min={0}
                      max={30000}
                      step={500}
                      aria-label="Utilities / Bills Budget slider"
                      value={utilitiesSliderVal}
                      onChange={(e) =>
                        setEmergencyDraft((prev) => ({ ...prev, utilities_budget: e.target.value }))
                      }
                    />
                    <input
                      type="number"
                      min="0"
                      step="0.01"
                      className="bp-slider-num"
                      aria-label="Utilities / Bills Monthly Budget amount"
                      value={emergencyDraft.utilities_budget}
                      onChange={(e) =>
                        setEmergencyDraft((prev) => ({ ...prev, utilities_budget: e.target.value }))
                      }
                    />
                  </div>
                </div>
              </div>

              <div className="bp-mode-toggle" role="group" aria-label="Emergency mode">
                <button
                  type="button"
                  className={`bp-mode-btn ${
                    emergencyDraft.emergency_mode === 'percent' ? 'active' : ''
                  }`}
                  onClick={() =>
                    setEmergencyDraft((prev) => ({ ...prev, emergency_mode: 'percent' }))
                  }
                >
                  % of Money Left
                </button>
                <button
                  type="button"
                  className={`bp-mode-btn ${
                    emergencyDraft.emergency_mode === 'fixed' ? 'active' : ''
                  }`}
                  onClick={() =>
                    setEmergencyDraft((prev) => ({ ...prev, emergency_mode: 'fixed' }))
                  }
                >
                  Fixed ₱ Amount
                </button>
              </div>

              <div className="bp-editor-grid">
                <label
                  className={`bp-field ${
                    emergencyDraft.emergency_mode === 'percent' ? 'bp-field-full' : ''
                  }`}
                >
                  <span>
                    {emergencyDraft.emergency_mode === 'percent'
                      ? 'Emergency Fund Allocation (%)'
                      : 'Monthly Amount (₱)'}
                  </span>
                  {emergencyDraft.emergency_mode === 'percent' ? (
                    <div className="bp-slider-row">
                      <input
                        type="range"
                        min={0}
                        max={100}
                        step={1}
                        aria-label="Emergency Fund allocation percentage slider"
                        value={emergencyPctSliderVal}
                        onChange={(e) =>
                          setEmergencyDraft((prev) => ({
                            ...prev,
                            emergency_value: e.target.value,
                          }))
                        }
                      />
                      <input
                        type="number"
                        min="0"
                        max="100"
                        step="1"
                        className="bp-slider-num"
                        aria-label="Emergency Fund allocation percentage"
                        value={emergencyDraft.emergency_value}
                        onChange={(e) =>
                          setEmergencyDraft((prev) => ({
                            ...prev,
                            emergency_value: e.target.value,
                          }))
                        }
                        required
                      />
                    </div>
                  ) : (
                    <input
                      type="number"
                      min="0"
                      step="0.01"
                      value={emergencyDraft.emergency_value}
                      onChange={(e) =>
                        setEmergencyDraft((prev) => ({ ...prev, emergency_value: e.target.value }))
                      }
                      required
                    />
                  )}
                </label>

                <label className="bp-field">
                  <span>Default Bill Leftover to Wants (%)</span>
                  <input
                    type="number"
                    min="0"
                    max="100"
                    step="1"
                    value={emergencyDraft.default_spillover_wants_pct}
                    onChange={(e) =>
                      setEmergencyDraft((prev) => ({
                        ...prev,
                        default_spillover_wants_pct: e.target.value,
                      }))
                    }
                  />
                </label>

                <label className="bp-field">
                  <span>Current Emergency Balance (₱)</span>
                  <input
                    type="number"
                    min="0"
                    step="0.01"
                    value={emergencyDraft.emergency_current_balance}
                    onChange={(e) =>
                      setEmergencyDraft((prev) => ({
                        ...prev,
                        emergency_current_balance: e.target.value,
                      }))
                    }
                  />
                </label>

                <label className="bp-field">
                  <span>Emergency Target (₱)</span>
                  <input
                    type="number"
                    min="0"
                    step="0.01"
                    value={emergencyDraft.emergency_target}
                    onChange={(e) =>
                      setEmergencyDraft((prev) => ({ ...prev, emergency_target: e.target.value }))
                    }
                  />
                </label>

                <div className="bp-field bp-field-full">
                  <span>Prior-Month Wants Leftover</span>
                  <div
                    className="bp-mode-toggle bp-mode-toggle--quad"
                    role="group"
                    aria-label="Prior-Month Wants Leftover"
                  >
                    {WANTS_SWEEP_MODE_OPTIONS.map((opt) => (
                      <button
                        key={opt.value}
                        type="button"
                        className={`bp-mode-btn ${
                          emergencyDraft.wants_sweep_mode === opt.value ? 'active' : ''
                        }`}
                        onClick={() =>
                          setEmergencyDraft((prev) => ({ ...prev, wants_sweep_mode: opt.value }))
                        }
                      >
                        {opt.label}
                      </button>
                    ))}
                  </div>
                  <p className="bp-field-helper">
                    Any swept Emergency amount is tracked separately on top of your flat or
                    percentage monthly Emergency Fund reserve.
                  </p>
                </div>
              </div>

              <div className="bp-editor-actions">
                <button
                  type="button"
                  className="bp-btn-secondary"
                  onClick={() => setEditingEmergency(false)}
                >
                  Cancel
                </button>
                <button type="submit" className="bp-btn-primary" disabled={saving}>
                  Save Settings
                </button>
              </div>
            </form>
          )}
        </article>
      </div>

      {/* Separate Extra & Windfall Income Panel */}
      {hasExtraOrWindfall && (
        <article className="surface-card bp-windfall-card" aria-label="Extra and windfall income">
          <div className="bp-card-header">
            <div className="bp-card-title-group">
              <span className="bp-icon-badge bp-icon-badge--emerald" aria-hidden="true">
                <Sparkles size={16} />
              </span>
              <div>
                <h2 className="bp-card-title">Extra &amp; Windfall Income</h2>
                <p className="bp-card-sub">
                  Tracked separately — does not shift your base monthly percentages
                </p>
              </div>
            </div>
            <span className="bp-windfall-total tabular-nums">
              +{fmt(extraAndWindfallTotal)}
            </span>
          </div>

          <div className="bp-windfall-list">
            {extraAllocationItems.map((item, idx) => {
              const badge = TARGET_BADGE_MAP[item.target] || {
                label: item.target || 'Extra',
                cls: 'is-wants',
              };
              return (
                <div key={`extra-${item.id || idx}-${item.target}`} className="bp-windfall-row">
                  <div className="bp-windfall-meta">
                    <span className="bp-windfall-name">{item.label || 'Extra Income'}</span>
                    <div className="bp-windfall-tags">
                      <span className={`bp-windfall-pill ${badge.cls}`}>{badge.label}</span>
                      {item.date && (
                        <span className="bp-windfall-date">
                          {formatDate(item.date, 'MMM d')}
                        </span>
                      )}
                    </div>
                  </div>
                  <span className="bp-windfall-amt tabular-nums">+{fmt(item.amount)}</span>
                </div>
              );
            })}

            {otherCashItems.map((item, idx) => (
              <div
                key={`unassigned-${item.id || idx}`}
                className="bp-windfall-row is-unassigned"
              >
                <div className="bp-windfall-meta">
                  <span className="bp-windfall-name">{item.label || 'Unassigned Income'}</span>
                  <div className="bp-windfall-tags">
                    <span className="bp-windfall-pill is-unassigned">Unassigned</span>
                    {item.date && (
                      <span className="bp-windfall-date">
                        {formatDate(item.date, 'MMM d')}
                      </span>
                    )}
                  </div>
                </div>
                <div className="bp-windfall-right">
                  <span className="bp-windfall-amt is-muted tabular-nums">
                    +{fmt(item.amount)}
                  </span>
                  {item.id && (
                    <button
                      type="button"
                      className="bp-assign-btn"
                      onClick={() => onAssignIncome?.(item.id)}
                    >
                      Assign
                    </button>
                  )}
                </div>
              </div>
            ))}
          </div>
        </article>
      )}

      {/* Lower Budget Cards: Variable Bills + Sinking Funds + Due This Month + Category Caps + Free Cash */}
      <div className="bp-bottom-grid">
        {/* Variable / Capped Bills */}
        {plan.variableBills.length > 0 && (() => {
          const isCollapsed = Boolean(collapsedSections.variableBills);
          return (
            <article className={`surface-card bp-sub-card ${isCollapsed ? 'is-collapsed' : ''}`}>
              <div className="bp-card-header bp-card-header--collapsible">
                <button
                  type="button"
                  className="bp-collapse-trigger"
                  aria-expanded={!isCollapsed}
                  onClick={() => toggleSection('variableBills')}
                >
                  <div className="bp-card-title-group">
                    <span className="bp-icon-badge bp-icon-badge--warning" aria-hidden="true">
                      <Gauge size={16} />
                    </span>
                    <div className="bp-collapse-text">
                      <h2 className="bp-card-title">Variable Bills</h2>
                      <p className="bp-card-sub">
                        {isCollapsed
                          ? `${plan.variableBills.length} tracked`
                          : 'Monthly caps with instant overage tracking'}
                      </p>
                    </div>
                  </div>
                  <span className="bp-collapse-chevron" aria-hidden="true">
                    {isCollapsed ? <ChevronRight size={16} /> : <ChevronDown size={16} />}
                  </span>
                </button>
              </div>

              {!isCollapsed && (
                <div className="bp-list">
                  {plan.variableBills.map((vb) => {
                    const ratio = vb.cap > 0 ? Math.min(100, Math.round((vb.actual / vb.cap) * 100)) : 0;
                    const isOver = vb.overage > 0;
                    return (
                      <div key={vb.rule.id} className="bp-item-well">
                        <div className="bp-item-top">
                          <div className="bp-item-title-wrap">
                            <span className="bp-item-title">
                              {vb.rule.description || vb.rule.categories?.name || 'Variable Bill'}
                            </span>
                            <span className="bp-item-sub tabular-nums">
                              {fmt(vb.actual)} of {fmt(vb.cap)} cap
                            </span>
                          </div>
                          <button
                            type="button"
                            className={`bp-settle-btn ${vb.isSettled ? 'is-settled' : ''}`}
                            onClick={() => onToggleVariableBillSettled?.(vb.rule.id, !vb.isSettled)}
                            disabled={saving}
                          >
                            {vb.isSettled ? (
                              <>
                                <RotateCcw size={13} aria-hidden="true" />
                                <span>Reopen</span>
                              </>
                            ) : (
                              <>
                                <CheckCircle2 size={13} aria-hidden="true" />
                                <span>Mark Settled</span>
                              </>
                            )}
                          </button>
                        </div>

                        <div className="bp-progress-track" aria-hidden="true">
                          <div
                            className={`bp-progress-fill ${
                              isOver ? 'is-danger' : vb.isSettled ? 'is-emerald' : 'is-violet'
                            }`}
                            style={{ width: `${ratio}%` }}
                          />
                        </div>

                        {isOver ? (
                          <p className="bp-warning-line">
                            <AlertTriangle size={13} aria-hidden="true" />
                            <span className="tabular-nums">
                              Over cap by {fmt(vb.overage)} — deducted from Wants immediately
                            </span>
                          </p>
                        ) : vb.isSettled && vb.leftover > 0 ? (
                          <p className="bp-settled-line tabular-nums">
                            Settled: {fmt(vb.spilloverToWants)} to Wants ({vb.spilloverWantsPct}%) ·{' '}
                            {fmt(vb.spilloverToEmergency)} to Emergency
                          </p>
                        ) : (
                          <p className="bp-muted-line tabular-nums">
                            Full cap reserved until marked settled ({vb.spilloverWantsPct}% Wants /{' '}
                            {100 - vb.spilloverWantsPct}% Emergency split)
                          </p>
                        )}
                      </div>
                    );
                  })}
                </div>
              )}
            </article>
          );
        })()}

        {/* Sinking Funds */}
        {(() => {
          const isCollapsed = Boolean(collapsedSections.sinkingFunds);
          return (
            <article className={`surface-card bp-sub-card ${isCollapsed ? 'is-collapsed' : ''}`}>
              <div className="bp-card-header bp-card-header--collapsible">
                <button
                  type="button"
                  className="bp-collapse-trigger"
                  aria-expanded={!isCollapsed}
                  onClick={() => toggleSection('sinkingFunds')}
                >
                  <div className="bp-card-title-group">
                    <span className="bp-icon-badge bp-icon-badge--emerald" aria-hidden="true">
                      <PiggyBank size={16} />
                    </span>
                    <div className="bp-collapse-text">
                      <h2 className="bp-card-title">Sinking Funds</h2>
                      <p className="bp-card-sub tabular-nums">
                        {fmt(plan.sinkingFundMonthly)} / month reserved
                      </p>
                    </div>
                  </div>
                  <span className="bp-collapse-chevron" aria-hidden="true">
                    {isCollapsed ? <ChevronRight size={16} /> : <ChevronDown size={16} />}
                  </span>
                </button>
                {!isCollapsed && (
                  <button type="button" className="bp-btn-ghost" onClick={handleOpenAddFund}>
                    <Plus size={14} aria-hidden="true" />
                    <span>Add Fund</span>
                  </button>
                )}
              </div>

              {!isCollapsed && (
                <>
          {fundFormOpen && (
            <form className="bp-inline-editor" onSubmit={handleSaveFund}>
              <div className="bp-editor-header">
                <h3>{editingFundId ? 'Edit Sinking Fund' : 'New Sinking Fund'}</h3>
                <button
                  type="button"
                  className="bp-icon-close"
                  onClick={() => setFundFormOpen(false)}
                  aria-label="Close sinking fund form"
                >
                  <X size={15} />
                </button>
              </div>

              <div className="bp-editor-grid">
                <label className="bp-field bp-field-full">
                  <span>Fund Name</span>
                  <input
                    type="text"
                    placeholder="e.g. Car PMS, Insurance"
                    value={fundDraft.name}
                    onChange={(e) => setFundDraft((prev) => ({ ...prev, name: e.target.value }))}
                    required
                  />
                </label>

                <label className="bp-field">
                  <span>Target Amount (₱)</span>
                  <input
                    type="number"
                    min="1"
                    step="0.01"
                    value={fundDraft.target_amount}
                    onChange={(e) =>
                      setFundDraft((prev) => ({ ...prev, target_amount: e.target.value }))
                    }
                    required
                  />
                </label>

                <label className="bp-field">
                  <span>Saved So Far (₱)</span>
                  <input
                    type="number"
                    min="0"
                    step="0.01"
                    value={fundDraft.saved_amount}
                    onChange={(e) =>
                      setFundDraft((prev) => ({ ...prev, saved_amount: e.target.value }))
                    }
                  />
                </label>

                <label className="bp-field">
                  <span>Start Date (optional)</span>
                  <input
                    type="date"
                    value={fundDraft.start_date}
                    onChange={(e) =>
                      setFundDraft((prev) => ({ ...prev, start_date: e.target.value }))
                    }
                  />
                </label>

                <label className="bp-field">
                  <span>Target Date</span>
                  <input
                    type="date"
                    min={fundDraft.start_date || undefined}
                    value={fundDraft.target_date}
                    onChange={(e) =>
                      setFundDraft((prev) => ({ ...prev, target_date: e.target.value }))
                    }
                    required
                  />
                </label>

                <label className="bp-field">
                  <span>Cadence</span>
                  <select
                    value={fundDraft.cadence}
                    onChange={(e) =>
                      setFundDraft((prev) => ({ ...prev, cadence: e.target.value }))
                    }
                  >
                    <option value="one_time">One-time</option>
                    <option value="semi_annual">Semi-Annual</option>
                    <option value="annual">Annual</option>
                  </select>
                </label>

                <label className="bp-field">
                  <span>Monthly Override (₱, optional)</span>
                  <input
                    type="number"
                    min="0"
                    step="0.01"
                    placeholder="Auto-divide"
                    value={fundDraft.monthly_override}
                    onChange={(e) =>
                      setFundDraft((prev) => ({ ...prev, monthly_override: e.target.value }))
                    }
                  />
                </label>
              </div>

              <div className="bp-editor-actions">
                <button
                  type="button"
                  className="bp-btn-secondary"
                  onClick={() => setFundFormOpen(false)}
                >
                  Cancel
                </button>
                <button type="submit" className="bp-btn-primary" disabled={saving}>
                  {editingFundId ? 'Save Fund' : 'Create Fund'}
                </button>
              </div>
            </form>
          )}

          {plan.sinkingFundContributions.length === 0 ? (
            <p className="bp-empty-note">
              {pausedFunds.length > 0
                ? 'No active sinking funds. Resume a paused fund below or add a new one.'
                : 'No sinking funds yet. Add upcoming annual or semi-annual goals like Insurance or Car PMS to reserve a steady monthly amount.'}
            </p>
          ) : (
            <div className="bp-list">
              {plan.sinkingFundContributions.map((contrib) => {
                const {
                  fund,
                  effectiveSaved,
                  monthsRemaining,
                  monthlySetAside,
                  spentFromFund = 0,
                  isNotStartedYet = false,
                  isPastTarget = false,
                } = contrib;
                const target = Math.max(1, Number(fund.target_amount) || 1);
                const saved = Math.max(0, Number(effectiveSaved ?? fund.saved_amount) || 0);
                const remaining = Math.max(0, target - saved);
                const pct = Math.min(100, Math.round((saved / target) * 100));
                const isTopUpOpen = topUpFundId === fund.id;
                const isFunded = remaining === 0;
                const startsLabel =
                  isNotStartedYet && fund.start_date
                    ? `Starts ${formatDate(fund.start_date, 'MMM yyyy')}`
                    : null;

                return (
                  <div key={fund.id} className="bp-item-well">
                    <div className="bp-item-top">
                      <div className="bp-item-title-wrap">
                        <div className="bp-fund-title-row">
                          <span className="bp-item-title">{fund.name}</span>
                          {startsLabel && (
                            <span className="bp-fund-badge is-upcoming">{startsLabel}</span>
                          )}
                          {isPastTarget && (
                            <span className="bp-fund-badge is-warning">Past target</span>
                          )}
                          {isFunded && (
                            <span className="bp-fund-badge is-funded">Funded</span>
                          )}
                          {Number(spentFromFund) > 0 && (
                            <span className="bp-fund-badge is-spent tabular-nums">
                              Spent {fmt(spentFromFund)}
                            </span>
                          )}
                        </div>
                        <span className="bp-item-sub tabular-nums">
                          {CADENCE_LABELS[fund.cadence] || 'One-time'} · Due{' '}
                          {formatDate(fund.target_date, 'MMM d, yyyy')} ({monthsRemaining} mo)
                        </span>
                      </div>

                      <div className="bp-item-actions">
                        <button
                          type="button"
                          className="bp-topup-btn"
                          onClick={() => {
                            setTopUpFundId(isTopUpOpen ? null : fund.id);
                            setTopUpAmount(String(Math.round(monthlySetAside * 100) / 100 || ''));
                          }}
                        >
                          <ArrowUpCircle size={13} aria-hidden="true" />
                          <span>Top Up</span>
                        </button>
                        <button
                          type="button"
                          className="bp-icon-action"
                          onClick={() => onUpdateSinkingFund?.(fund.id, { is_active: false })}
                          disabled={saving}
                          aria-label={`Pause ${fund.name}`}
                          title="Pause fund"
                        >
                          <Pause size={13} />
                        </button>
                        <button
                          type="button"
                          className="bp-icon-action"
                          onClick={() => handleOpenEditFund(fund)}
                          aria-label={`Edit ${fund.name}`}
                        >
                          <Pencil size={13} />
                        </button>
                        <button
                          type="button"
                          className="bp-icon-action is-danger"
                          onClick={() => onDeleteSinkingFund?.(fund)}
                          aria-label={`Delete ${fund.name}`}
                        >
                          <Trash2 size={13} />
                        </button>
                      </div>
                    </div>

                    <div className="bp-progress-track" aria-hidden="true">
                      <div className="bp-progress-fill is-emerald" style={{ width: `${pct}%` }} />
                    </div>

                    <div className="bp-fund-foot tabular-nums">
                      <span>
                        {fmt(saved)} / {fmt(target)} ({pct}%)
                      </span>
                      <strong>{fmt(monthlySetAside)} / mo</strong>
                    </div>

                    {isTopUpOpen && (
                      <div className="bp-topup-row">
                        <input
                          type="number"
                          min="0.01"
                          step="0.01"
                          placeholder="Amount to add"
                          aria-label={`Top up amount for ${fund.name}`}
                          value={topUpAmount}
                          onChange={(e) => setTopUpAmount(e.target.value)}
                        />
                        <button
                          type="button"
                          className="bp-btn-primary"
                          onClick={() => handleConfirmTopUp(fund)}
                          disabled={saving}
                        >
                          <Check size={14} aria-hidden="true" />
                          <span>Add</span>
                        </button>
                        <button
                          type="button"
                          className="bp-btn-secondary"
                          onClick={() => setTopUpFundId(null)}
                        >
                          Cancel
                        </button>
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          )}

          {pausedFunds.length > 0 && (
            <div className="bp-paused-section">
              <button
                type="button"
                className="bp-paused-toggle"
                aria-expanded={pausedFundsOpen}
                onClick={() => setPausedFundsOpen((prev) => !prev)}
              >
                {pausedFundsOpen ? (
                  <ChevronDown size={14} aria-hidden="true" />
                ) : (
                  <ChevronRight size={14} aria-hidden="true" />
                )}
                <span>Paused Funds ({pausedFunds.length})</span>
              </button>

              {pausedFundsOpen && (
                <div className="bp-paused-list">
                  {pausedFunds.map((fund) => (
                    <div key={fund.id} className="bp-item-well is-paused">
                      <div className="bp-item-top">
                        <div className="bp-item-title-wrap">
                          <span className="bp-item-title">{fund.name}</span>
                          <span className="bp-item-sub tabular-nums">
                            {fmt(fund.saved_amount || 0)} / {fmt(fund.target_amount || 0)} · Due{' '}
                            {formatDate(fund.target_date, 'MMM d, yyyy')}
                          </span>
                        </div>
                        <div className="bp-item-actions">
                          <button
                            type="button"
                            className="bp-topup-btn"
                            onClick={() => onUpdateSinkingFund?.(fund.id, { is_active: true })}
                            disabled={saving}
                            aria-label={`Resume ${fund.name}`}
                          >
                            <Play size={12} aria-hidden="true" />
                            <span>Resume</span>
                          </button>
                          <button
                            type="button"
                            className="bp-icon-action is-danger"
                            onClick={() => onDeleteSinkingFund?.(fund)}
                            aria-label={`Delete ${fund.name}`}
                          >
                            <Trash2 size={13} />
                          </button>
                        </div>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>
          )}
                </>
              )}
            </article>
          );
        })()}

        {/* Flexible Monthly ("Due This Month") */}
        {plan.flexiblePendingItems.length > 0 && (() => {
          const isCollapsed = Boolean(collapsedSections.dueThisMonth);
          return (
            <article className={`surface-card bp-sub-card ${isCollapsed ? 'is-collapsed' : ''}`}>
              <div className="bp-card-header bp-card-header--collapsible">
                <button
                  type="button"
                  className="bp-collapse-trigger"
                  aria-expanded={!isCollapsed}
                  onClick={() => toggleSection('dueThisMonth')}
                >
                  <div className="bp-card-title-group">
                    <span className="bp-icon-badge bp-icon-badge--violet" aria-hidden="true">
                      <CalendarCheck2 size={16} />
                    </span>
                    <div className="bp-collapse-text">
                      <h2 className="bp-card-title">Due This Month</h2>
                      <p className="bp-card-sub">
                        {isCollapsed
                          ? `${plan.flexiblePendingItems.length} flexible items`
                          : 'Flexible monthly rules (1-tap log)'}
                      </p>
                    </div>
                  </div>
                  <span className="bp-collapse-chevron" aria-hidden="true">
                    {isCollapsed ? <ChevronRight size={16} /> : <ChevronDown size={16} />}
                  </span>
                </button>
              </div>

              {!isCollapsed && (
                <div className="bp-list">
                  {plan.flexiblePendingItems.map((item) => {
                    const isIncome = String(item.rule.type || 'expense').toLowerCase() === 'income';
                    const isConfirming = confirmFlexId === item.rule.id;

                    return (
                      <div key={item.rule.id} className="bp-item-well">
                        <div className="bp-item-top">
                          <div className="bp-item-title-wrap">
                            <span className="bp-item-title">
                              {item.rule.description ||
                                item.rule.categories?.name ||
                                (isIncome ? 'Flexible Income' : 'Flexible Expense')}
                            </span>
                            <span className="bp-item-sub tabular-nums">
                              {item.isSettledThisMonth
                                ? `Logged ${fmt(item.postedThisMonth)} this month`
                                : `Expected ${fmt(item.rule.amount)} · Anytime this month`}
                            </span>
                          </div>

                          {item.isSettledThisMonth ? (
                            <span className="bp-status-pill is-emerald">
                              {isIncome ? 'Received' : 'Paid'}
                            </span>
                          ) : (
                            <button
                              type="button"
                              className="bp-btn-primary"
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
                          <div className="bp-flex-confirm">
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
                              className="bp-btn-primary"
                              onClick={() => handleConfirmFlex(item)}
                              disabled={saving || Boolean(savingFlexId)}
                            >
                              <Check size={14} aria-hidden="true" />
                              <span>{savingFlexId === item.rule.id ? 'Saving...' : 'Confirm'}</span>
                            </button>
                            <button
                              type="button"
                              className="bp-btn-secondary"
                              onClick={() => setConfirmFlexId(null)}
                              disabled={Boolean(savingFlexId)}
                            >
                              Cancel
                            </button>
                          </div>
                        )}
                      </div>
                    );
                  })}
                </div>
              )}
            </article>
          );
        })()}

        {/* SM-1: Category Caps Card */}
        {(() => {
          const isCollapsed = Boolean(collapsedSections.categoryCaps);
          const overCount = categoryCapStatuses.filter((c) => c.isOverBudget).length;
          return (
            <article className={`surface-card bp-sub-card ${isCollapsed ? 'is-collapsed' : ''}`}>
              <div className="bp-card-header bp-card-header--collapsible">
                <button
                  type="button"
                  className="bp-collapse-trigger"
                  aria-expanded={!isCollapsed}
                  onClick={() => toggleSection('categoryCaps')}
                >
                  <div className="bp-card-title-group">
                    <span className="bp-icon-badge bp-icon-badge--emerald" aria-hidden="true">
                      <Target size={16} />
                    </span>
                    <div className="bp-collapse-text">
                      <h2 className="bp-card-title">Category Caps</h2>
                      <p className="bp-card-sub tabular-nums">
                        {categoryCapStatuses.length === 0
                          ? 'No monthly caps configured'
                          : overCount > 0
                            ? `${overCount} over cap · ${categoryCapStatuses.length} active`
                            : `${categoryCapStatuses.length} capped`}
                      </p>
                    </div>
                  </div>
                  <span className="bp-collapse-chevron" aria-hidden="true">
                    {isCollapsed ? <ChevronRight size={16} /> : <ChevronDown size={16} />}
                  </span>
                </button>
              </div>

              {!isCollapsed && (
                categoryCapStatuses.length === 0 ? (
                  <div className="bp-cap-empty">
                    <p>No monthly category caps set yet.</p>
                    <Link to="/settings" className="bp-cap-settings-link">
                      Set caps in Settings → Categories
                    </Link>
                  </div>
                ) : (
                  <div className="bp-list">
                    {categoryCapStatuses.map((cap) => {
                      const fillWidth = Math.min(100, Math.max(0, cap.pct));
                      const tone = cap.isOverBudget
                        ? 'is-danger'
                        : cap.isNearLimit
                          ? 'is-warning'
                          : 'is-emerald';
                      return (
                        <div key={cap.categoryId} className="bp-item-well bp-cap-item">
                          <div className="bp-cap-top">
                            <span className="bp-cap-name">
                              <CategoryIcon
                                categoryName={cap.categoryName}
                                storedIcon={cap.categoryIcon}
                                size={14}
                              />
                              <span>{cap.categoryName}</span>
                            </span>
                            <span className={`bp-cap-pct tabular-nums ${tone}`}>
                              {cap.isOverBudget
                                ? `Over ${fmt(Math.abs(cap.remainingAmount))}`
                                : `${cap.pct}%`}
                            </span>
                          </div>
                          <div className="bp-progress-track" aria-hidden="true">
                            <div
                              className={`bp-progress-fill ${tone}`}
                              style={{ width: `${fillWidth}%` }}
                            />
                          </div>
                          <div className="bp-cap-foot tabular-nums">
                            <span>
                              {fmt(cap.spentAmount)} / {fmt(cap.capAmount)}
                            </span>
                            <span>
                              {cap.isOverBudget
                                ? `${cap.pct}%`
                                : `${fmt(cap.remainingAmount)} left`}
                            </span>
                          </div>
                        </div>
                      );
                    })}
                  </div>
                )
              )}
            </article>
          );
        })()}

        {/* SM-2: Free Cash Net Position Card */}
        {(() => {
          const isCollapsed = Boolean(collapsedSections.freeCash);
          const freeNegative = netCashPosition.freeCash < 0;
          return (
            <article className={`surface-card bp-sub-card ${isCollapsed ? 'is-collapsed' : ''}`}>
              <div className="bp-card-header bp-card-header--collapsible">
                <button
                  type="button"
                  className="bp-collapse-trigger"
                  aria-expanded={!isCollapsed}
                  onClick={() => toggleSection('freeCash')}
                >
                  <div className="bp-card-title-group">
                    <span className="bp-icon-badge bp-icon-badge--violet" aria-hidden="true">
                      <Wallet size={16} />
                    </span>
                    <div className="bp-collapse-text">
                      <h2 className="bp-card-title">Free Cash</h2>
                      <p className="bp-card-sub tabular-nums">
                        {formatSigned(netCashPosition.freeCash)} net position
                      </p>
                    </div>
                  </div>
                  <span className="bp-collapse-chevron" aria-hidden="true">
                    {isCollapsed ? <ChevronRight size={16} /> : <ChevronDown size={16} />}
                  </span>
                </button>
              </div>

              {!isCollapsed && (
                <div className="bp-net-rows tabular-nums">
                  <div className="bp-net-row">
                    <span>Cash on Hand</span>
                    <strong className="is-income">{fmt(netCashPosition.cashOnHand)}</strong>
                  </div>
                  <div className="bp-net-row">
                    <span>
                      - Earmarked (EF + SF)
                      <small className="bp-net-sub">
                        {fmt(netCashPosition.emergencyFund)} EF · {fmt(netCashPosition.sinkingFunds)} SF
                      </small>
                    </span>
                    <span className="is-deduct">-{fmt(netCashPosition.earmarkedTotal)}</span>
                  </div>
                  <div className="bp-net-row">
                    <span>- Unpaid CC</span>
                    <span className="is-deduct">-{fmt(netCashPosition.unpaidCreditCards)}</span>
                  </div>
                  <div className="bp-net-row">
                    <span>- I Owe</span>
                    <span className="is-deduct">-{fmt(netCashPosition.iOwe)}</span>
                  </div>
                  <div className="bp-net-divider" />
                  <div className="bp-net-row bp-net-row--total">
                    <span>= Free Cash</span>
                    <strong className={freeNegative ? 'is-danger' : 'is-emerald'}>
                      {formatSigned(netCashPosition.freeCash)}
                    </strong>
                  </div>
                  <div className="bp-net-row bp-net-secondary">
                    <span>+ Owed to Me</span>
                    <span>
                      +{fmt(netCashPosition.owedToMe)}
                      <small className="bp-net-sub-inline">
                        ({formatSigned(netCashPosition.freeCashWithReceivables)} incl.)
                      </small>
                    </span>
                  </div>
                </div>
              )}
            </article>
          );
        })()}
      </div>

      <BucketTransferModal
        isOpen={transferModalOpen}
        onClose={() => setTransferModalOpen(false)}
        plan={plan}
        budgetSettings={budgetSettings}
        bucketTransfers={bucketTransfers}
        initialFromBucket={transferInitialFrom}
        initialToBucket={transferInitialTo}
        saving={saving}
        onAddBucketTransfer={onAddBucketTransfer}
        onDeleteBucketTransfer={onDeleteBucketTransfer}
      />

      <BudgetForecastModal
        isOpen={forecastModalOpen}
        onClose={() => setForecastModalOpen(false)}
        plan={plan}
        budgetSettings={budgetSettings}
        sinkingFunds={sinkingFunds}
        recurring={recurring}
        allIncome={allIncome}
        allExpenses={allExpenses}
        bucketTransfers={bucketTransfers}
      />

      {!onOpenCloseout && (
        <MonthCloseoutModal
          isOpen={closeoutModalOpen}
          onClose={() => setCloseoutModalOpen(false)}
          plan={plan}
          bucketTransfers={bucketTransfers}
          saving={saving}
          onToggleVariableBillSettled={onToggleVariableBillSettled}
          onAddBucketTransfer={onAddBucketTransfer}
        />
      )}
    </section>
  );
}
