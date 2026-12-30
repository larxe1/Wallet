import React, { useEffect, useMemo, useRef, useState } from 'react';
import { Link, Outlet, useLocation, useNavigate } from 'react-router-dom';
import { AnimatePresence, motion } from 'motion/react';
import { addMonths, format } from 'date-fns';
import {
  ArrowRight,
  Bell,
  CalendarDays,
  CheckCircle2,
  HandCoins,
  LayoutGrid,
  LogOut,
  Plus,
  Receipt,
  Repeat,
  Search,
  SlidersHorizontal,
  TrendingUp,
  X,
  Globe,
} from 'lucide-react';
import Sidebar from './Sidebar';
import ChangelogModal from './ChangelogModal';
import GlobalSearchModal from './GlobalSearchModal';
import ExpenseForm from './ExpenseForm';
import CategoryIcon from './CategoryIcon';
import versionInfo from '../../version.json';
import { useAutoPost } from '../hooks/useAutoPost';
import { useAuth } from '../context/AuthContext';
import { useFeedback } from '../context/FeedbackContext';
import { useExpenses } from '../hooks/useExpenses';
import { useIncome } from '../hooks/useIncome';
import { useRecurring } from '../hooks/useRecurring';
import { usePaymentMethods } from '../hooks/usePaymentMethods';
import { useDebts } from '../hooks/useDebts';
import { useBudgetPlan } from '../hooks/useBudgetPlan';
import { useCategories } from '../hooks/useCategories';
import { useWallets } from '../hooks/useWallets';
import { computeUpcomingBillReminders, todayLocalYmd } from '../utils/budgetMath';
import { formatCurrency, formatDate, parseLocalDate } from '../utils/format';
import { clampToLedgerStart } from '../utils/ledgerStart';
import './Layout.css';

const QUICK_PAGES = [
  { path: '/dashboard', label: 'Dashboard', hint: 'Overview & balance', icon: LayoutGrid },
  { path: '/expenses', label: 'Expenses', hint: 'Spending ledger', icon: Receipt },
  { path: '/income', label: 'Income', hint: 'Earnings ledger', icon: TrendingUp },
  { path: '/calendar', label: 'Calendar', hint: 'Daily schedule & projections', icon: CalendarDays },
  { path: '/recurring', label: 'Recurring', hint: 'Automated rules', icon: Repeat },
  { path: '/debts', label: 'Debts', hint: 'Money owed to me', icon: HandCoins },
  { path: '/settings', label: 'Settings', hint: 'Cards & categories', icon: SlidersHorizontal },
];

function deriveGreetingName(email) {
  if (!email) return { name: 'Friend', initials: 'MT' };
  const localPart = email.split('@')[0] || 'Friend';
  const tokens = localPart.split(/[._\-+]+/).filter(Boolean);
  const rawFirst = tokens[0] || localPart;
  const formattedName = rawFirst.charAt(0).toUpperCase() + rawFirst.slice(1);
  const initials =
    tokens.length >= 2
      ? `${tokens[0].charAt(0)}${tokens[1].charAt(0)}`.toUpperCase()
      : rawFirst.slice(0, 2).toUpperCase();
  return { name: formattedName, initials };
}

const REFRESH_COOLDOWN_MS = 20000;
const WEB_NOTIF_PREF_KEY = 'mt_web_bill_notifications';

function isMacPlatform() {
  if (typeof navigator === 'undefined') return false;
  return /Mac|iPhone|iPad|iPod/i.test(navigator.platform || navigator.userAgent || '');
}

function readJsonArrayStorage(key) {
  try {
    const raw = localStorage.getItem(key);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

function writeJsonArrayStorage(key, list) {
  try {
    localStorage.setItem(key, JSON.stringify(list));
  } catch {
    // ignore storage errors
  }
}

function getReminderRoute(reminder) {
  if (reminder?.kind === 'credit_card_due') return '/dashboard';
  if (reminder?.kind === 'debt_due') return '/debts';
  return '/recurring';
}

function formatDueBadge(reminder) {
  if (reminder?.isOverdue) {
    const days = Math.abs(Number(reminder.daysUntilDue) || 0);
    return days === 1 ? '1d overdue' : `${days}d overdue`;
  }
  const d = Number(reminder?.daysUntilDue);
  if (d === 0) return 'Due today';
  if (d === 1) return 'Due tomorrow';
  return `In ${d}d`;
}

const Layout = () => {
  useAutoPost();

  const { user, signOut } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();

  const now = useMemo(() => new Date(), []);
  const { month: currentMonth, year: currentYear } = useMemo(
    () => clampToLedgerStart(now.getMonth(), now.getFullYear()),
    [now]
  );

  const todayYmd = todayLocalYmd();
  const dismissedStorageKey = `mt_dismissed_reminders_${todayYmd}`;
  const notifiedStorageKey = `mt_notified_reminders_${todayYmd}`;

  const { expenses, fetchExpenses, fetchAllExpenses, addExpense, addMultipleExpenses } = useExpenses(currentMonth, currentYear);
  const { income, fetchIncome, fetchAllIncome } = useIncome(currentMonth, currentYear);
  const { recurring } = useRecurring();
  const { paymentMethods } = usePaymentMethods();
  const { debts, createDebtsBatch } = useDebts();
  const { budgetSettings, sinkingFunds, variableBillMonths } = useBudgetPlan(currentMonth, currentYear);
  const { categories, keywordStats, usageMap, recordKeywordUsage } = useCategories();
  const { wallets } = useWallets();
  const { showToast } = useFeedback();

  const [isChangelogOpen, setIsChangelogOpen] = useState(false);
  const [isGlobalSearchOpen, setIsGlobalSearchOpen] = useState(false);
  const [isQuickAddOpen, setIsQuickAddOpen] = useState(false);
  const [globalSearchInitialQuery, setGlobalSearchInitialQuery] = useState('');
  const [searchQuery, setSearchQuery] = useState('');
  const [isSearchOpen, setIsSearchOpen] = useState(false);
  const [activeIndex, setActiveIndex] = useState(-1);
  const [isAlertsOpen, setIsAlertsOpen] = useState(false);
  const [dismissedReminderIds, setDismissedReminderIds] = useState(() =>
    readJsonArrayStorage(dismissedStorageKey),
  );
  const [webNotifEnabled, setWebNotifEnabled] = useState(() => {
    try {
      return localStorage.getItem(WEB_NOTIF_PREF_KEY) === 'true';
    } catch {
      return false;
    }
  });

  const searchContainerRef = useRef(null);
  const searchInputRef = useRef(null);
  const alertsContainerRef = useRef(null);
  const hasRefreshedOnFocusRef = useRef(false);
  const lastRefreshDispatchRef = useRef(0);

  const shortcutLabel = useMemo(() => (isMacPlatform() ? '⌘K' : 'Ctrl K'), []);

  const upcomingReminders = useMemo(
    () =>
      computeUpcomingBillReminders({
        recurring,
        paymentMethods,
        monthExpenses: expenses,
        variableBillMonths,
        debts,
        todayYmd,
      }),
    [recurring, paymentMethods, expenses, variableBillMonths, debts, todayYmd],
  );

  const activeReminders = useMemo(() => {
    const dismissedSet = new Set(dismissedReminderIds);
    return upcomingReminders.filter((r) => !dismissedSet.has(r.id));
  }, [upcomingReminders, dismissedReminderIds]);

  useEffect(() => {
    setDismissedReminderIds(readJsonArrayStorage(dismissedStorageKey));
  }, [dismissedStorageKey]);

  // Optional browser notifications (once per day per reminder ID)
  useEffect(() => {
    if (
      !webNotifEnabled ||
      typeof Notification === 'undefined' ||
      Notification.permission !== 'granted' ||
      activeReminders.length === 0
    ) {
      return;
    }
    const alreadyNotified = new Set(readJsonArrayStorage(notifiedStorageKey));
    let changed = false;
    for (const r of activeReminders) {
      if (alreadyNotified.has(r.id)) continue;
      try {
        // eslint-disable-next-line no-new
        new Notification(`Money Tracker: ${r.title}`, {
          body: `${formatCurrency(r.amount)} · ${formatDueBadge(r)}`,
          tag: r.id,
        });
        alreadyNotified.add(r.id);
        changed = true;
      } catch {
        // ignore notification errors in restricted contexts
      }
    }
    if (changed) {
      writeJsonArrayStorage(notifiedStorageKey, Array.from(alreadyNotified));
    }
  }, [webNotifEnabled, activeReminders, notifiedStorageKey]);

  const handleDismissReminder = (reminderId) => {
    setDismissedReminderIds((prev) => {
      if (prev.includes(reminderId)) return prev;
      const next = [...prev, reminderId];
      writeJsonArrayStorage(dismissedStorageKey, next);
      return next;
    });
  };

  const handleToggleWebNotifications = async () => {
    if (typeof Notification === 'undefined') return;
    if (webNotifEnabled) {
      setWebNotifEnabled(false);
      try {
        localStorage.setItem(WEB_NOTIF_PREF_KEY, 'false');
      } catch {
        // ignore
      }
      return;
    }
    let perm = Notification.permission;
    if (perm === 'default') {
      try {
        perm = await Notification.requestPermission();
      } catch {
        perm = 'denied';
      }
    }
    const nextEnabled = perm === 'granted';
    setWebNotifEnabled(nextEnabled);
    try {
      localStorage.setItem(WEB_NOTIF_PREF_KEY, nextEnabled ? 'true' : 'false');
    } catch {
      // ignore
    }
  };

  const { name: greetingName, initials } = useMemo(
    () => deriveGreetingName(user?.email),
    [user?.email]
  );

  const navigateWithTransition = (path) => {
    const prefersReducedMotion =
      typeof window !== 'undefined' &&
      window.matchMedia('(prefers-reduced-motion: reduce)').matches;

    if (typeof document !== 'undefined' && document.startViewTransition && !prefersReducedMotion) {
      document.startViewTransition(() => {
        navigate(path);
      });
    } else {
      navigate(path);
    }
  };

  const variableBills = useMemo(
    () =>
      (recurring || []).filter(
        (r) => r.is_active !== false && r.type === 'expense' && r.is_variable_bill,
      ),
    [recurring],
  );

  const debtsBadge = useMemo(() => {
    let openCount = 0;
    let overdueCount = 0;
    for (const d of debts || []) {
      if (!d || d.status === 'paid') continue;
      const remaining = (Number(d.amount) || 0) - (Number(d.paid_amount) || 0);
      if (remaining <= 0.005) continue;
      openCount += 1;
      if (d.due_date && String(d.due_date).slice(0, 10) < todayYmd) {
        overdueCount += 1;
      }
    }
    return { openCount, overdueCount, hasOverdue: overdueCount > 0 };
  }, [debts, todayYmd]);

  const handleSaveGlobalExpense = async (formData, options = {}) => {
    try {
      const {
        _groupSplitDebts,
        is_installment,
        installment_months,
        ...expenseData
      } = formData || {};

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
        for (let i = 0; i < installment_months; i += 1) {
          batch.push({
            ...expenseData,
            description: `${expenseData.description || 'Expense'} (Installment ${i + 1}/${installment_months})`,
            expense_date: format(addMonths(startDate, i), 'yyyy-MM-dd'),
            installment_group_id: installmentGroupId,
            installment_index: i + 1,
            installment_total: installment_months,
          });
        }
        const res = await addMultipleExpenses(batch);
        if (res?.error) {
          showToast(res.error, 'error');
          return false;
        }
        if (expenseData.description && expenseData.category_id) {
          recordKeywordUsage(expenseData.description, expenseData.category_id);
        }
        showToast(`Added ${installment_months}-month installment plan`, 'success');
      } else {
        const res = await addExpense(expenseData);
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
              'warning',
            );
          } else {
            showToast(`Expense saved + ${createdCount} split debt(s) created`, 'success');
          }
        } else {
          showToast('Expense added', 'success');
        }
      }

      window.dispatchEvent(new CustomEvent('moneytracker:refresh-data'));
      if (!options?.keepOpen) {
        setIsQuickAddOpen(false);
      }
      return true;
    } catch (err) {
      showToast(err?.message || 'Failed to save expense', 'error');
      return false;
    }
  };

  // Global Cmd/Ctrl+K, '/', and 'N' quick-add shortcuts (guarded when any modal/dialog or input is focused)
  useEffect(() => {
    const isEditableFocused = () => {
      const el = document.activeElement;
      if (!el) return false;
      const tag = el.tagName;
      return tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT' || Boolean(el.isContentEditable);
    };

    const hasOpenDialog = () =>
      Boolean(
        isQuickAddOpen ||
          isGlobalSearchOpen ||
          isChangelogOpen ||
          document.querySelector('dialog[open], [role="dialog"]'),
      );

    const handleGlobalKeyDown = (e) => {
      if (hasOpenDialog()) return;
      if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        searchInputRef.current?.focus();
        setIsSearchOpen(true);
      } else if (e.key === '/' && !e.metaKey && !e.ctrlKey && !e.altKey && !isEditableFocused()) {
        e.preventDefault();
        searchInputRef.current?.focus();
        setIsSearchOpen(true);
      } else if (
        e.key.toLowerCase() === 'n' &&
        !e.repeat &&
        !e.metaKey &&
        !e.ctrlKey &&
        !e.altKey &&
        !isEditableFocused()
      ) {
        e.preventDefault();
        setIsQuickAddOpen(true);
      }
    };
    window.addEventListener('keydown', handleGlobalKeyDown);
    return () => window.removeEventListener('keydown', handleGlobalKeyDown);
  }, [isQuickAddOpen, isGlobalSearchOpen, isChangelogOpen]);

  // Cross-device auto-refresh on focus / visible (throttled to 20s cooldown)
  useEffect(() => {
    const dispatchRefresh = () => {
      const nowMs = Date.now();
      if (nowMs - lastRefreshDispatchRef.current < REFRESH_COOLDOWN_MS) return;
      lastRefreshDispatchRef.current = nowMs;
      window.dispatchEvent(new CustomEvent('moneytracker:refresh-data'));
    };

    const handleVisibilityChange = () => {
      if (document.visibilityState === 'visible') {
        dispatchRefresh();
      }
    };

    window.addEventListener('focus', dispatchRefresh);
    document.addEventListener('visibilitychange', handleVisibilityChange);
    return () => {
      window.removeEventListener('focus', dispatchRefresh);
      document.removeEventListener('visibilitychange', handleVisibilityChange);
    };
  }, []);

  // CustomEvent listener to launch All-Time Global Search from anywhere (e.g. Expenses page)
  useEffect(() => {
    const handleOpenGlobalSearch = (event) => {
      const nextQuery = typeof event?.detail?.query === 'string' ? event.detail.query : '';
      setGlobalSearchInitialQuery(nextQuery);
      setIsSearchOpen(false);
      setActiveIndex(-1);
      setIsGlobalSearchOpen(true);
    };
    window.addEventListener('moneytracker:open-global-search', handleOpenGlobalSearch);
    return () => window.removeEventListener('moneytracker:open-global-search', handleOpenGlobalSearch);
  }, []);

  // Outside click / Escape closes search & alerts popovers
  useEffect(() => {
    const handleClickOutside = (e) => {
      if (searchContainerRef.current && !searchContainerRef.current.contains(e.target)) {
        setIsSearchOpen(false);
        setActiveIndex(-1);
        hasRefreshedOnFocusRef.current = false;
      }
      if (alertsContainerRef.current && !alertsContainerRef.current.contains(e.target)) {
        setIsAlertsOpen(false);
      }
    };
    const handleEsc = (e) => {
      if (e.key === 'Escape' && isAlertsOpen) {
        setIsAlertsOpen(false);
      }
    };
    document.addEventListener('mousedown', handleClickOutside);
    document.addEventListener('keydown', handleEsc);
    return () => {
      document.removeEventListener('mousedown', handleClickOutside);
      document.removeEventListener('keydown', handleEsc);
    };
  }, [isAlertsOpen]);

  const handleSearchFocus = () => {
    setIsSearchOpen(true);
    if (!hasRefreshedOnFocusRef.current) {
      hasRefreshedOnFocusRef.current = true;
      fetchExpenses({ month: currentMonth + 1, year: currentYear });
      fetchIncome({ month: currentMonth + 1, year: currentYear });
    }
  };

  const searchResults = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();

    const matchedPages = QUICK_PAGES.filter((p) => {
      if (!q) return true;
      return p.label.toLowerCase().includes(q) || p.hint.toLowerCase().includes(q);
    }).slice(0, q ? 4 : 3);

    const combinedTx = [
      ...(expenses || []).map((e) => ({
        id: `exp-${e.id}`,
        kind: 'expense',
        title: e.description || e.categories?.name || 'Expense',
        subtitle: e.categories?.name || 'Uncategorized',
        iconText: e.categories?.icon || null,
        date: e.expense_date,
        amount: e.amount,
        targetPath: `/expenses?q=${encodeURIComponent(e.description || e.categories?.name || '')}`,
      })),
      ...(income || []).map((inc) => ({
        id: `inc-${inc.id}`,
        kind: 'income',
        title: inc.description || 'Income',
        subtitle: 'Income',
        iconText: null,
        date: inc.income_date,
        amount: inc.amount,
        targetPath: `/income?q=${encodeURIComponent(inc.description || '')}`,
      })),
    ].sort((a, b) => String(b.date || '').localeCompare(String(a.date || '')));

    const matchedTransactions = combinedTx
      .filter((tx) => {
        if (!q) return true;
        return (
          tx.title.toLowerCase().includes(q) ||
          tx.subtitle.toLowerCase().includes(q) ||
          String(tx.amount).includes(q)
        );
      })
      .slice(0, 5);

    const flatItems = [
      ...matchedPages.map((p) => ({ type: 'page', key: `page-${p.path}`, path: p.path, data: p })),
      ...matchedTransactions.map((tx) => ({
        type: 'tx',
        key: tx.id,
        path: tx.targetPath,
        data: tx,
      })),
    ];

    return { matchedPages, matchedTransactions, flatItems };
  }, [searchQuery, expenses, income]);

  const handleSelectItem = (path) => {
    setIsSearchOpen(false);
    setActiveIndex(-1);
    searchInputRef.current?.blur();
    navigateWithTransition(path);
  };

  const handleSearchKeyDown = (e) => {
    const total = searchResults.flatItems.length;
    if (e.key === 'Escape') {
      setIsSearchOpen(false);
      setActiveIndex(-1);
      searchInputRef.current?.blur();
    } else if (e.key === 'ArrowDown' && total > 0) {
      e.preventDefault();
      setIsSearchOpen(true);
      setActiveIndex((prev) => (prev + 1) % total);
    } else if (e.key === 'ArrowUp' && total > 0) {
      e.preventDefault();
      setIsSearchOpen(true);
      setActiveIndex((prev) => (prev <= 0 ? total - 1 : prev - 1));
    } else if (e.key === 'Enter' && total > 0) {
      e.preventDefault();
      const chosen =
        activeIndex >= 0 && activeIndex < total
          ? searchResults.flatItems[activeIndex]
          : searchResults.flatItems[0];
      if (chosen) {
        handleSelectItem(chosen.path);
      }
    }
  };

  const pageCount = searchResults.matchedPages.length;

  return (
    <div className="app-layout">
      <Sidebar onOpenChangelog={() => setIsChangelogOpen(true)} />

      <div className="main-content">
        <div className="shell-container">
          <header className="shell-topbar">
            {/* Left: Geometric Mark + Wordmark + Version */}
            <div className="topbar-brand">
              <Link
                to="/dashboard"
                className="topbar-logo-link"
                onClick={(e) => {
                  if (location.pathname !== '/dashboard') {
                    e.preventDefault();
                    navigateWithTransition('/dashboard');
                  }
                }}
              >
                <span className="topbar-logo-mark" aria-hidden="true">
                  <svg width="22" height="22" viewBox="0 0 24 24" fill="none">
                    <path
                      d="M4 16.5L9.5 9L13.5 13.5L19.5 6"
                      stroke="#051A13"
                      strokeWidth="2.5"
                      strokeLinecap="round"
                      strokeLinejoin="round"
                    />
                    <circle cx="19.5" cy="6" r="2.2" fill="#C8F865" />
                  </svg>
                </span>
                <span className="topbar-wordmark">Money Tracker</span>
              </Link>

              <button
                type="button"
                className="topbar-version-pill tabular-nums"
                onClick={() => setIsChangelogOpen(true)}
                title="View release notes"
                aria-label={`Version ${versionInfo.version} release notes`}
              >
                v{versionInfo.version}
              </button>
            </div>

            {/* Center: Global Quick Search */}
            <div className="topbar-search-wrap" ref={searchContainerRef}>
              <div className={`topbar-search-pill ${isSearchOpen ? 'is-focused' : ''}`}>
                <Search className="topbar-search-icon" size={16} aria-hidden="true" />
                <input
                  ref={searchInputRef}
                  type="search"
                  className="topbar-search-input"
                  placeholder="Search transactions or jump to page..."
                  aria-label="Search transactions or jump to page"
                  aria-expanded={isSearchOpen}
                  aria-controls="topbar-search-listbox"
                  role="combobox"
                  aria-autocomplete="list"
                  value={searchQuery}
                  onFocus={handleSearchFocus}
                  onChange={(e) => {
                    setSearchQuery(e.target.value);
                    setIsSearchOpen(true);
                    setActiveIndex(-1);
                  }}
                  onKeyDown={handleSearchKeyDown}
                />
                {searchQuery ? (
                  <button
                    type="button"
                    className="topbar-search-clear"
                    onClick={() => {
                      setSearchQuery('');
                      setActiveIndex(-1);
                      searchInputRef.current?.focus();
                    }}
                    aria-label="Clear search"
                  >
                    <X size={14} />
                  </button>
                ) : (
                  <kbd className="topbar-search-kbd" aria-hidden="true">
                    {shortcutLabel}
                  </kbd>
                )}
                <button
                  type="button"
                  className="topbar-alltime-trigger"
                  onClick={() => {
                    setGlobalSearchInitialQuery(searchQuery.trim());
                    setIsSearchOpen(false);
                    setIsGlobalSearchOpen(true);
                  }}
                  title="Open All-Time Search across all months"
                >
                  <Globe size={13} aria-hidden="true" />
                  <span>All-Time Search</span>
                </button>
              </div>

              <AnimatePresence>
                {isSearchOpen && (
                  <motion.div
                    id="topbar-search-listbox"
                    role="listbox"
                    initial={{ opacity: 0, y: 6, scale: 0.985 }}
                    animate={{ opacity: 1, y: 0, scale: 1 }}
                    exit={{ opacity: 0, y: 4, scale: 0.985 }}
                    transition={{ duration: 0.16, ease: [0.16, 1, 0.3, 1] }}
                    className="topbar-search-dropdown"
                  >
                    {searchResults.matchedPages.length > 0 && (
                      <div className="search-group">
                        <div className="search-group-label">Pages</div>
                        {searchResults.matchedPages.map((page, idx) => {
                          const PageIcon = page.icon;
                          const isHighlighted = activeIndex === idx;
                          return (
                            <button
                              key={page.path}
                              type="button"
                              role="option"
                              aria-selected={isHighlighted}
                              className={`search-result-row ${isHighlighted ? 'is-highlighted' : ''}`}
                              onClick={() => handleSelectItem(page.path)}
                            >
                              <span className="search-result-badge">
                                <PageIcon size={15} />
                              </span>
                              <span className="search-result-main">
                                <span className="search-result-title">{page.label}</span>
                                <span className="search-result-sub">{page.hint}</span>
                              </span>
                              <ArrowRight className="search-result-arrow" size={14} aria-hidden="true" />
                            </button>
                          );
                        })}
                      </div>
                    )}

                    {searchResults.matchedTransactions.length > 0 && (
                      <div className="search-group">
                        <div className="search-group-label">This Month&apos;s Activity</div>
                        {searchResults.matchedTransactions.map((tx, txIdx) => {
                          const flatIdx = pageCount + txIdx;
                          const isHighlighted = activeIndex === flatIdx;
                          return (
                            <button
                              key={tx.id}
                              type="button"
                              role="option"
                              aria-selected={isHighlighted}
                              className={`search-result-row ${isHighlighted ? 'is-highlighted' : ''}`}
                              onClick={() => handleSelectItem(tx.targetPath)}
                            >
                              <span
                                className={`search-result-badge ${
                                  tx.kind === 'income' ? 'is-income' : 'is-expense'
                                }`}
                              >
                                {tx.iconText ? (
                                  <CategoryIcon
                                    categoryName={tx.subtitle}
                                    storedIcon={tx.iconText}
                                    size={15}
                                  />
                                ) : tx.kind === 'income' ? (
                                  <TrendingUp size={15} />
                                ) : (
                                  <Receipt size={15} />
                                )}
                              </span>
                              <span className="search-result-main">
                                <span className="search-result-title">{tx.title}</span>
                                <span className="search-result-sub">
                                  {tx.subtitle} • {formatDate(tx.date, 'MMM d')}
                                </span>
                              </span>
                              <span
                                className={`search-result-amount amount ${
                                  tx.kind === 'income' ? 'amount-positive' : 'amount-negative'
                                }`}
                              >
                                {tx.kind === 'income' ? '+' : '-'}
                                {formatCurrency(tx.amount)}
                              </span>
                            </button>
                          );
                        })}
                      </div>
                    )}

                    {searchResults.flatItems.length === 0 && (
                      <div className="search-empty-state">
                        No pages or current-month transactions match &ldquo;{searchQuery}&rdquo;
                      </div>
                    )}

                    <div className="search-alltime-footer">
                      <button
                        type="button"
                        className="search-alltime-btn"
                        onClick={() => {
                          setGlobalSearchInitialQuery(searchQuery.trim());
                          setIsSearchOpen(false);
                          setIsGlobalSearchOpen(true);
                        }}
                      >
                        <Globe size={14} aria-hidden="true" />
                        <span>
                          All-Time Search
                          {searchQuery.trim() ? ` for "${searchQuery.trim()}"` : ' & CSV Export'}
                        </span>
                        <ArrowRight size={14} aria-hidden="true" />
                      </button>
                    </div>
                  </motion.div>
                )}
              </AnimatePresence>
            </div>

            {/* Right: Quick Add + Mobile Debts/Settings + Bill Alerts + User Greeting + Avatar + Mobile Sign Out */}
            <div className="topbar-user">
              <button
                type="button"
                className="topbar-quickadd-btn"
                onClick={() => setIsQuickAddOpen(true)}
                aria-label="Quick add expense (N)"
                title="Quick add expense (N)"
              >
                <Plus size={18} strokeWidth={2.5} aria-hidden="true" />
              </button>

              <Link
                to="/debts"
                className={`topbar-mobile-nav-btn ${location.pathname === '/debts' ? 'is-active' : ''}`}
                aria-label={
                  debtsBadge.openCount > 0
                    ? `Debts, ${debtsBadge.openCount} open${debtsBadge.hasOverdue ? `, ${debtsBadge.overdueCount} overdue` : ''}`
                    : 'Debts'
                }
                title="Debts"
              >
                <HandCoins size={17} aria-hidden="true" />
                {debtsBadge.openCount > 0 && (
                  <span
                    className={`topbar-mobile-badge tabular-nums ${debtsBadge.hasOverdue ? 'is-overdue' : ''}`}
                    aria-hidden="true"
                  >
                    {debtsBadge.openCount > 9 ? '9+' : debtsBadge.openCount}
                  </span>
                )}
              </Link>

              <Link
                to="/settings"
                className={`topbar-mobile-nav-btn ${location.pathname === '/settings' ? 'is-active' : ''}`}
                aria-label="Settings"
                title="Settings"
              >
                <SlidersHorizontal size={17} aria-hidden="true" />
              </Link>

              <div className="topbar-alerts-wrap" ref={alertsContainerRef}>
                <button
                  type="button"
                  className={`topbar-alerts-btn ${isAlertsOpen ? 'is-open' : ''}`}
                  onClick={() => setIsAlertsOpen((prev) => !prev)}
                  aria-label={
                    activeReminders.length > 0
                      ? `Upcoming bill alerts, ${activeReminders.length} active`
                      : 'Upcoming bill alerts'
                  }
                  aria-expanded={isAlertsOpen}
                  aria-haspopup="true"
                  title="Upcoming bill alerts"
                >
                  <Bell size={17} aria-hidden="true" />
                  {activeReminders.length > 0 && (
                    <span className="topbar-alerts-badge tabular-nums" aria-hidden="true">
                      {activeReminders.length > 9 ? '9+' : activeReminders.length}
                    </span>
                  )}
                </button>

                <AnimatePresence>
                  {isAlertsOpen && (
                    <motion.div
                      className="topbar-alerts-popover"
                      role="region"
                      aria-label="Upcoming bill alerts"
                      initial={{ opacity: 0, y: 6, scale: 0.98 }}
                      animate={{ opacity: 1, y: 0, scale: 1 }}
                      exit={{ opacity: 0, y: 4, scale: 0.98 }}
                      transition={{ duration: 0.16, ease: [0.16, 1, 0.3, 1] }}
                    >
                      <div className="topbar-alerts-head">
                        <span>Upcoming Alerts</span>
                        {typeof Notification !== 'undefined' && (
                          <button
                            type="button"
                            className={`topbar-alerts-notif-toggle ${webNotifEnabled ? 'active' : ''}`}
                            onClick={handleToggleWebNotifications}
                          >
                            {webNotifEnabled ? 'Alerts On' : 'Notify Me'}
                          </button>
                        )}
                      </div>

                      {activeReminders.length === 0 ? (
                        <div className="topbar-alerts-empty">
                          <CheckCircle2 size={18} aria-hidden="true" />
                          <span>No upcoming bills or overdue debts right now.</span>
                        </div>
                      ) : (
                        <div className="topbar-alerts-list">
                          {activeReminders.map((rem) => (
                            <div key={rem.id} className="topbar-alert-item">
                              <button
                                type="button"
                                className="topbar-alert-main"
                                onClick={() => {
                                  setIsAlertsOpen(false);
                                  navigateWithTransition(getReminderRoute(rem));
                                }}
                              >
                                <span className="topbar-alert-title">{rem.title}</span>
                                <span className="topbar-alert-meta tabular-nums">
                                  <span className={rem.isOverdue ? 'is-overdue' : ''}>
                                    {formatDueBadge(rem)}
                                  </span>
                                  <span aria-hidden="true">·</span>
                                  <span>{formatCurrency(rem.amount)}</span>
                                </span>
                              </button>
                              <button
                                type="button"
                                className="topbar-alert-dismiss"
                                onClick={() => handleDismissReminder(rem.id)}
                                title="Dismiss today"
                                aria-label={`Dismiss ${rem.title} for today`}
                              >
                                Dismiss today
                              </button>
                            </div>
                          ))}
                        </div>
                      )}
                    </motion.div>
                  )}
                </AnimatePresence>
              </div>

              <div className="topbar-greeting">
                <span className="topbar-greeting-text">Hi, {greetingName}</span>
                <span className="topbar-avatar" aria-hidden="true">
                  {initials}
                </span>
              </div>

              <button
                type="button"
                className="topbar-mobile-logout"
                onClick={signOut}
                aria-label="Sign Out"
                title="Sign Out"
              >
                <LogOut size={17} />
              </button>
            </div>
          </header>

          <main className="shell-main">
            <Outlet />
          </main>
        </div>
      </div>

      <ChangelogModal isOpen={isChangelogOpen} onClose={() => setIsChangelogOpen(false)} />

      <GlobalSearchModal
        isOpen={isGlobalSearchOpen}
        initialQuery={globalSearchInitialQuery}
        onClose={() => setIsGlobalSearchOpen(false)}
        onNavigate={navigateWithTransition}
        fetchAllExpenses={fetchAllExpenses}
        fetchAllIncome={fetchAllIncome}
      />

      <ExpenseForm
        isOpen={isQuickAddOpen}
        onClose={() => setIsQuickAddOpen(false)}
        onSave={handleSaveGlobalExpense}
        wallets={wallets}
        categories={categories}
        paymentMethods={paymentMethods}
        variableBills={variableBills}
        sinkingFunds={sinkingFunds}
        defaultDate={todayYmd}
        utilitiesBudgetActive={Number(budgetSettings?.utilities_budget) > 0}
        keywordStats={keywordStats}
        usageMap={usageMap}
        autoSortEnabled={budgetSettings?.auto_sort_categories !== false}
      />
    </div>
  );
};

export default Layout;
