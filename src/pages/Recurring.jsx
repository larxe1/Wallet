import React, { useState, useMemo } from 'react';
import { motion } from 'motion/react';
import {
  Plus,
  Search,
  X,
  Pencil,
  Trash2,
  Repeat,
  TrendingUp,
  ShieldCheck,
  Sparkles,
  CalendarClock,
  Clock,
  CheckCircle2,
  AlertCircle,
  RefreshCw,
  RotateCcw,
} from 'lucide-react';
import { useRecurring } from '../hooks/useRecurring';
import { useWallets } from '../hooks/useWallets';
import { useCategories } from '../hooks/useCategories';
import { usePaymentMethods } from '../hooks/usePaymentMethods';
import { useFeedback } from '../context/FeedbackContext';
import { formatCurrency, formatDate } from '../utils/format';
import {
  computeNextRecurringDate,
  isRecurringEndedForMonth,
  isRecurringStartedForMonth,
  parseYmd,
  resolveRecurringExpenseClass,
  todayLocalYmd,
} from '../utils/budgetMath';
import RecurringForm from '../components/RecurringForm';
import MarkRecurringPaidModal from '../components/MarkRecurringPaidModal';
import CategoryIcon from '../components/CategoryIcon';
import './Recurring.css';

const getOrdinal = (day) => {
  const num = Number(day) || 1;
  const mod100 = num % 100;
  if (mod100 >= 11 && mod100 <= 13) return `${num}th`;
  switch (num % 10) {
    case 1:
      return `${num}st`;
    case 2:
      return `${num}nd`;
    case 3:
      return `${num}rd`;
    default:
      return `${num}th`;
  }
};

function normalizeToMonthlyAmount(item) {
  const amt = Number(item.amount) || 0;
  const freq = String(item.frequency_type || 'monthly').toLowerCase();
  if (freq === 'interval' && Number(item.interval_days) > 0) {
    return amt * (30 / Number(item.interval_days));
  }
  if (freq === 'semi_annual') return amt / 6;
  if (freq === 'annual') return amt / 12;
  return amt;
}

function describeSchedule(item) {
  const freq = String(item.frequency_type || 'monthly').toLowerCase();
  let baseText;
  if (freq === 'flexible_monthly') {
    baseText = 'Flexible monthly — 1-tap checklist anytime each month';
  } else if (freq === 'interval') {
    const intervalDays = Number(item.interval_days) || 30;
    const base = `Every ${intervalDays} ${intervalDays === 1 ? 'day' : 'days'}`;
    baseText = item.start_date
      ? `${base} • from ${formatDate(item.start_date, 'MMM d, yyyy')}`
      : base;
  } else if (freq === 'semi_annual') {
    const anchor = parseYmd(item.start_date);
    const dayLabel = item.end_of_month
      ? 'last day'
      : getOrdinal(item.day_of_month || anchor?.day || 1);
    baseText = item.start_date
      ? `Every 6 months (${dayLabel}) • from ${formatDate(item.start_date, 'MMM d, yyyy')}`
      : `Every 6 months on the ${dayLabel}`;
  } else if (freq === 'annual') {
    if (item.end_of_month && item.start_date) {
      baseText = `Yearly on the last day of ${formatDate(item.start_date, 'MMMM')}`;
    } else {
      baseText = item.start_date
        ? `Yearly on ${formatDate(item.start_date, 'MMMM d')}`
        : `Yearly on the ${getOrdinal(item.day_of_month || 1)}`;
    }
  } else if (item.end_of_month) {
    baseText = 'Last day of every month';
  } else {
    const dom = Number(item.day_of_month || parseYmd(item.start_date)?.day || 1);
    baseText = `Posts on the ${getOrdinal(dom)} of every month`;
  }

  return item.end_date ? `${baseText} • until ${formatDate(item.end_date, 'MMM d, yyyy')}` : baseText;
}

const FILTER_PILLS = [
  { id: 'all', label: 'All' },
  { id: 'active', label: 'Active' },
  { id: 'paused', label: 'Paused' },
  { id: 'expense', label: 'Expense' },
  { id: 'income', label: 'Income' },
];

const Recurring = () => {
  const {
    recurring,
    loading,
    error,
    fetchRecurring,
    addRecurring,
    updateRecurring,
    deleteRecurring,
    toggleRecurringStatus,
    markRecurringPaid,
  } = useRecurring();
  const { wallets } = useWallets();
  const { categories } = useCategories();
  const { paymentMethods } = usePaymentMethods();
  const { showToast, confirm } = useFeedback();

  const [isFormOpen, setIsFormOpen] = useState(false);
  const [editingItem, setEditingItem] = useState(null);
  const [markingTarget, setMarkingTarget] = useState(null);
  const [searchQuery, setSearchQuery] = useState('');
  const [filterPill, setFilterPill] = useState('all');

  const handleEdit = (item) => {
    setEditingItem(item);
    setIsFormOpen(true);
  };

  const handleDelete = async (item) => {
    const label = item.description || item.categories?.name || 'this recurring rule';
    const confirmed = await confirm({
      title: 'Delete Recurring Rule',
      message: `Remove "${label}" (${formatCurrency(item.amount)})? Future automatic postings will stop.`,
      confirmText: 'Delete',
      cancelText: 'Cancel',
      variant: 'danger',
    });
    if (!confirmed) return;

    const result = await deleteRecurring(item.id);
    if (result?.error) {
      showToast(`Failed to delete recurring rule: ${result.error}`, 'error');
    } else {
      showToast('Recurring rule deleted', 'success');
    }
  };

  const handleToggleStatus = async (item) => {
    const nextActive = !item.is_active;
    const result = await toggleRecurringStatus(item.id, nextActive);
    if (result?.error) {
      showToast(`Failed to update status: ${result.error}`, 'error');
    } else {
      showToast(
        nextActive ? 'Automation resumed' : 'Automation paused',
        nextActive ? 'success' : 'info',
      );
    }
  };

  const handleCloseForm = () => {
    setIsFormOpen(false);
    setEditingItem(null);
  };

  const summary = useMemo(() => {
    const now = new Date();
    const nowYear = now.getFullYear();
    const nowMonth = now.getMonth() + 1;
    let monthlyIncome = 0;
    let essentialCommitments = 0;
    let nonEssentialWants = 0;

    recurring.forEach((item) => {
      if (item.is_active === false) return;
      if (!isRecurringStartedForMonth(item, nowYear, nowMonth)) return;
      if (isRecurringEndedForMonth(item, nowYear, nowMonth)) return;
      const monthlyVal = normalizeToMonthlyAmount(item);

      if (item.type === 'income') {
        monthlyIncome += monthlyVal;
      } else if (resolveRecurringExpenseClass(item) === 'essential') {
        essentialCommitments += monthlyVal;
      } else {
        nonEssentialWants += monthlyVal;
      }
    });

    return {
      monthlyIncome,
      essentialCommitments,
      nonEssentialWants,
    };
  }, [recurring]);

  const todayYmd = todayLocalYmd();

  const hasActiveFilters = Boolean(searchQuery.trim() || filterPill !== 'all');

  const filteredRecurring = useMemo(() => {
    const query = searchQuery.trim().toLowerCase();
    return recurring.filter((item) => {
      const isActive = item.is_active !== false;
      const isIncome = item.type === 'income';
      if (filterPill === 'active' && !isActive) return false;
      if (filterPill === 'paused' && isActive) return false;
      if (filterPill === 'expense' && isIncome) return false;
      if (filterPill === 'income' && !isIncome) return false;

      if (!query) return true;
      const haystack = [
        item.description,
        item.categories?.name,
        item.type,
        isActive ? 'active' : 'paused',
        item.is_variable_bill ? 'variable bill cap' : '',
        describeSchedule(item),
        String(item.amount),
        formatCurrency(item.amount),
      ]
        .filter(Boolean)
        .join(' ')
        .toLowerCase();
      return haystack.includes(query);
    });
  }, [recurring, searchQuery, filterPill]);

  const handleResetFilters = () => {
    setSearchQuery('');
    setFilterPill('all');
  };

  return (
    <div className="recurring-page">
      <header className="rec-header">
        <h1>Recurring Transactions</h1>
        <button
          type="button"
          className="rec-add-btn"
          onClick={() => {
            setEditingItem(null);
            setIsFormOpen(true);
          }}
        >
          <Plus size={16} strokeWidth={2.4} aria-hidden="true" />
          <span>Add Recurring</span>
        </button>
      </header>

      {error && (
        <div className="rec-error-banner" role="alert">
          <div className="rec-error-copy">
            <AlertCircle size={18} aria-hidden="true" />
            <div>
              <strong>Unable to load recurring rules</strong>
              <span>{error}</span>
            </div>
          </div>
          <button type="button" className="rec-retry-btn" onClick={() => fetchRecurring()}>
            <RefreshCw size={14} aria-hidden="true" />
            <span>Retry</span>
          </button>
        </div>
      )}

      <section className="rec-kpi-strip" aria-label="Recurring summary">
        <div className="rec-kpi-card">
          <div className="rec-kpi-top">
            <span className="rec-kpi-label">Monthly Income</span>
            <span className="rec-kpi-icon rec-kpi-icon--emerald" aria-hidden="true">
              <TrendingUp size={16} />
            </span>
          </div>
          <div className="rec-kpi-value rec-kpi-value--emerald">
            {formatCurrency(summary.monthlyIncome)}
          </div>
          <span className="rec-kpi-note">Expected recurring inflow / mo</span>
        </div>

        <div className="rec-kpi-card">
          <div className="rec-kpi-top">
            <span className="rec-kpi-label">Essential Commitments</span>
            <span className="rec-kpi-icon rec-kpi-icon--violet" aria-hidden="true">
              <ShieldCheck size={16} />
            </span>
          </div>
          <div className="rec-kpi-value rec-kpi-value--danger">
            {formatCurrency(summary.essentialCommitments)}
          </div>
          <span className="rec-kpi-note">Bills, loans & variable caps / mo</span>
        </div>

        <div className="rec-kpi-card">
          <div className="rec-kpi-top">
            <span className="rec-kpi-label">Non-Essential (Wants)</span>
            <span className="rec-kpi-icon rec-kpi-icon--emerald" aria-hidden="true">
              <Sparkles size={16} />
            </span>
          </div>
          <div className="rec-kpi-value">{formatCurrency(summary.nonEssentialWants)}</div>
          <span className="rec-kpi-note">Deducted from Wants allowance</span>
        </div>
      </section>

      {recurring.length > 0 && (
        <section className="rec-filters-panel" aria-label="Recurring filters">
          <div className="rec-controls-row">
            <div className="rec-search-wrap">
              <Search size={15} className="rec-search-icon" aria-hidden="true" />
              <input
                type="search"
                className="rec-search-input"
                placeholder="Search description, category, schedule..."
                aria-label="Search recurring rules"
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
              />
              {searchQuery && (
                <button
                  type="button"
                  className="rec-search-clear"
                  onClick={() => setSearchQuery('')}
                  aria-label="Clear search"
                >
                  <X size={14} />
                </button>
              )}
            </div>

            <div className="rec-filter-pills" role="group" aria-label="Filter recurring rules">
              {FILTER_PILLS.map((pill) => {
                const isActive = filterPill === pill.id;
                return (
                  <button
                    key={pill.id}
                    type="button"
                    className={`rec-filter-pill ${isActive ? 'is-active' : ''}`}
                    aria-pressed={isActive}
                    onClick={() => setFilterPill(pill.id)}
                  >
                    {pill.label}
                  </button>
                );
              })}
            </div>

            {hasActiveFilters && (
              <button
                type="button"
                className="rec-reset-btn"
                onClick={handleResetFilters}
              >
                <RotateCcw size={14} aria-hidden="true" />
                <span>Reset</span>
              </button>
            )}
          </div>
        </section>
      )}

      {loading && recurring.length === 0 ? (
        <div className="rec-grid" aria-busy="true" aria-label="Loading recurring rules">
          {[0, 1, 2].map((idx) => (
            <div key={idx} className="rec-skeleton-card skeleton" />
          ))}
        </div>
      ) : recurring.length === 0 ? (
        <div className="rec-empty-card">
          <div className="rec-empty-icon" aria-hidden="true">
            <Repeat size={26} />
          </div>
          <h2>No recurring rules yet</h2>
          <p>
            Automate rent, salaries, variable utility caps, and flexible monthly items so Money
            Tracker plans your cashflow accurately.
          </p>
          <button type="button" className="rec-add-btn" onClick={() => setIsFormOpen(true)}>
            <Plus size={16} strokeWidth={2.4} aria-hidden="true" />
            <span>Create first automation</span>
          </button>
        </div>
      ) : filteredRecurring.length === 0 ? (
        <div className="rec-empty-card">
          <div className="rec-empty-icon" aria-hidden="true">
            <Search size={24} />
          </div>
          <h2>No matching recurring rules</h2>
          <p>No rules match your current search or filter pill.</p>
          <button type="button" className="rec-action-btn" onClick={handleResetFilters}>
            <RotateCcw size={14} aria-hidden="true" />
            <span>Clear filters</span>
          </button>
        </div>
      ) : (
        <div className="rec-grid">
          {filteredRecurring.map((item, idx) => {
            const isIncome = item.type === 'income';
            const isActive = item.is_active !== false;
            const expClass = resolveRecurringExpenseClass(item);
            const wantsPct =
              item.spillover_wants_pct != null ? Number(item.spillover_wants_pct) : 50;
            const nextDueYmd = computeNextRecurringDate(item, todayYmd);
            const hasEnded = Boolean(item.end_date) && nextDueYmd === null;

            return (
              <motion.article
                key={item.id}
                className={`rec-card ${!isActive ? 'is-paused' : ''}`}
                initial={{ opacity: 0, y: 8 }}
                animate={{ opacity: 1, y: 0 }}
                transition={{
                  duration: 0.22,
                  delay: Math.min(idx * 0.03, 0.24),
                  ease: [0.16, 1, 0.3, 1],
                }}
              >
                <div className="rec-card-header">
                  <div className="rec-card-main">
                    <h3>{item.description || item.categories?.name || 'Recurring Transaction'}</h3>
                    <div className="rec-card-meta">
                      <span className={`rec-type-pill ${isIncome ? 'is-income' : 'is-expense'}`}>
                        {isIncome ? 'Income' : 'Expense'}
                      </span>

                      {!isIncome && (
                        <span
                          className={`rec-class-pill ${
                            expClass === 'essential' ? 'is-essential' : 'is-wants'
                          }`}
                        >
                          {expClass === 'essential' ? 'Essential' : 'Wants'}
                        </span>
                      )}

                      {!isIncome && item.is_variable_bill && (
                        <span className="rec-variable-pill">
                          Variable Cap ({wantsPct}/{100 - wantsPct})
                        </span>
                      )}

                      {hasEnded && (
                        <span
                          className="rec-variable-pill"
                          style={{
                            background: 'rgba(240, 100, 120, 0.14)',
                            border: '1px solid rgba(240, 100, 120, 0.34)',
                            color: '#FF9BA9',
                          }}
                        >
                          Ended {formatDate(item.end_date, 'MMM d, yyyy')}
                        </span>
                      )}

                      {item.categories && (
                        <span className="rec-category-pill">
                          <CategoryIcon
                            categoryName={item.categories?.name}
                            storedIcon={item.categories?.icon}
                            size={14}
                          />
                          <span>{item.categories.name}</span>
                        </span>
                      )}
                    </div>
                  </div>

                  <div className={`rec-amount ${isIncome ? 'is-income' : 'is-expense'}`}>
                    {isIncome ? '+' : '-'}
                    {formatCurrency(item.amount)}
                  </div>
                </div>

                <div className="rec-schedule-box">
                  <div className="rec-schedule-row">
                    <CalendarClock size={14} className="rec-schedule-icon" aria-hidden="true" />
                    <span>{describeSchedule(item)}</span>
                  </div>
                  <div className="rec-schedule-sub">
                    <Clock size={13} aria-hidden="true" />
                    <span>
                      Last posted:{' '}
                      {item.last_posted_date
                        ? formatDate(item.last_posted_date, 'MMM d, yyyy')
                        : 'Never'}
                    </span>
                  </div>
                  {isActive && nextDueYmd && (
                    <div className="rec-schedule-sub">
                      <CalendarClock size={13} aria-hidden="true" />
                      <span>Next due: {formatDate(nextDueYmd, 'MMM d, yyyy')}</span>
                    </div>
                  )}
                </div>

                <div className="rec-card-footer">
                  <div className="rec-switch-wrap">
                    <button
                      type="button"
                      role="switch"
                      aria-checked={isActive}
                      aria-label={`Toggle ${item.description || 'recurring rule'} active status`}
                      className={`rec-switch ${isActive ? 'is-active' : ''}`}
                      onClick={() => handleToggleStatus(item)}
                    >
                      <motion.span
                        className="rec-switch-thumb"
                        layout
                        transition={{ type: 'spring', stiffness: 520, damping: 32 }}
                      />
                    </button>
                    <span className={`rec-status-label ${isActive ? 'is-active' : ''}`}>
                      {isActive ? 'Active' : 'Paused'}
                    </span>
                  </div>

                  <div className="rec-card-actions">
                    {isActive && nextDueYmd && (
                      <button
                        type="button"
                        className="rec-action-btn rec-action-btn--pay"
                        onClick={() =>
                          setMarkingTarget({ rule: item, occurrenceDate: nextDueYmd })
                        }
                        aria-label={`Mark ${item.description || 'recurring rule'} paid early`}
                      >
                        <CheckCircle2 size={14} aria-hidden="true" />
                        <span>Mark Paid</span>
                      </button>
                    )}
                    <button
                      type="button"
                      className="rec-action-btn rec-action-btn--edit"
                      onClick={() => handleEdit(item)}
                      aria-label={`Edit ${item.description || 'recurring rule'}`}
                    >
                      <Pencil size={14} aria-hidden="true" />
                      <span>Edit</span>
                    </button>
                    <button
                      type="button"
                      className="rec-action-btn rec-action-btn--delete"
                      onClick={() => handleDelete(item)}
                      aria-label={`Delete ${item.description || 'recurring rule'}`}
                    >
                      <Trash2 size={14} aria-hidden="true" />
                      <span>Delete</span>
                    </button>
                  </div>
                </div>
              </motion.article>
            );
          })}
        </div>
      )}

      <RecurringForm
        isOpen={isFormOpen}
        recurring={editingItem}
        wallets={wallets}
        categories={categories}
        paymentMethods={paymentMethods}
        onClose={handleCloseForm}
        onSave={async (data) => {
          const result = editingItem
            ? await updateRecurring(editingItem.id, data)
            : await addRecurring(data);

          if (result?.error) {
            showToast(`Error saving recurring rule: ${result.error}`, 'error');
          } else {
            showToast(
              editingItem ? 'Recurring rule updated' : 'Recurring rule created',
              'success',
            );
            handleCloseForm();
          }
        }}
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

export default Recurring;
