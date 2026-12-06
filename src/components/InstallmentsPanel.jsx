import React, { useMemo, useState } from 'react';
import { motion, AnimatePresence } from 'motion/react';
import {
  ChevronDown,
  ChevronUp,
  Layers,
  Pencil,
  CheckCircle2,
  Calendar,
  CreditCard,
  X,
  Check,
} from 'lucide-react';
import { computeInstallmentPlans, todayLocalYmd } from '../utils/budgetMath';
import { formatCurrency, formatDate } from '../utils/format';
import { useFeedback } from '../context/FeedbackContext';
import CategoryIcon from './CategoryIcon';
import './InstallmentsPanel.css';

const InstallmentsPanel = ({
  allExpenses = [],
  loading = false,
  categories = [],
  paymentMethods = [],
  onUpdatePlan,
  onCancelFuture,
}) => {
  const { showToast, confirm } = useFeedback();
  const todayYmd = todayLocalYmd();

  const summary = useMemo(
    () => computeInstallmentPlans(allExpenses, todayYmd),
    [allExpenses, todayYmd],
  );

  const [userToggled, setUserToggled] = useState(false);
  const [manualExpanded, setManualExpanded] = useState(false);
  const [showCompleted, setShowCompleted] = useState(false);

  const [editingGroupId, setEditingGroupId] = useState(null);
  const [editTitle, setEditTitle] = useState('');
  const [editCategoryId, setEditCategoryId] = useState('');
  const [editPaymentMethodId, setEditPaymentMethodId] = useState('');
  const [savingGroupId, setSavingGroupId] = useState(null);
  const [cancelingGroupId, setCancelingGroupId] = useState(null);

  const isExpanded = userToggled ? manualExpanded : summary.activeCount > 0;

  const categoryMap = useMemo(() => {
    const map = new Map();
    (categories || []).forEach((c) => map.set(c.id, c));
    return map;
  }, [categories]);

  const paymentMethodMap = useMemo(() => {
    const map = new Map();
    (paymentMethods || []).forEach((p) => map.set(p.id, p));
    return map;
  }, [paymentMethods]);

  const handleToggleExpand = () => {
    setUserToggled(true);
    setManualExpanded(!isExpanded);
  };

  const handleStartEdit = (plan) => {
    setEditingGroupId(plan.groupId);
    setEditTitle(plan.title || '');
    setEditCategoryId(plan.categoryId || '');
    setEditPaymentMethodId(plan.paymentMethodId || '');
  };

  const handleCancelEdit = () => {
    setEditingGroupId(null);
    setEditTitle('');
    setEditCategoryId('');
    setEditPaymentMethodId('');
  };

  const handleSaveEdit = async (e, plan) => {
    e.preventDefault();
    if (!onUpdatePlan || plan.isLegacyGroup) return;
    const trimmed = editTitle.trim();
    if (!trimmed) {
      showToast('Plan description cannot be empty.', 'warning');
      return;
    }

    setSavingGroupId(plan.groupId);
    try {
      const res = await onUpdatePlan(plan.groupId, {
        description: trimmed,
        category_id: editCategoryId || null,
        payment_method_id: editPaymentMethodId || null,
      });
      if (res?.error) {
        showToast(res.error, 'error');
        return;
      }
      showToast('Installment plan updated across all installments', 'success');
      handleCancelEdit();
    } finally {
      setSavingGroupId(null);
    }
  };

  const handleCancelFuture = async (plan) => {
    if (!onCancelFuture || plan.isLegacyGroup) return;
    const confirmed = await confirm({
      title: 'Cancel Future / Mark Paid Off',
      message: `Remove ${plan.remainingCount} upcoming installment${plan.remainingCount === 1 ? '' : 's'} for "${plan.title}" (${formatCurrency(plan.remainingBalance)} remaining) from ${formatDate(todayYmd, 'MMM d, yyyy')} onward? Past entries will be kept.`,
      confirmText: 'Remove Future Entries',
      cancelText: 'Keep Plan',
      variant: 'danger',
    });
    if (!confirmed) return;

    setCancelingGroupId(plan.groupId);
    try {
      const res = await onCancelFuture(plan.groupId, todayYmd);
      if (res?.error) {
        showToast(res.error, 'error');
        return;
      }
      const count = res?.deletedCount ?? 0;
      showToast(
        count > 0
          ? `Removed ${count} future installment${count === 1 ? '' : 's'} for "${plan.title}"`
          : 'No future installments remained to remove',
        'success',
      );
    } finally {
      setCancelingGroupId(null);
    }
  };

  const visiblePlans = showCompleted ? summary.plans : summary.activePlans;

  return (
    <section className="inst-panel" aria-label="Installment plans tracker">
      <button
        type="button"
        className="inst-panel-header"
        onClick={handleToggleExpand}
        aria-expanded={isExpanded}
      >
        <div className="inst-header-left">
          <span className="inst-header-icon" aria-hidden="true">
            <Layers size={17} />
          </span>
          <div className="inst-header-title-wrap">
            <div className="inst-header-title-row">
              <h2>Installment Tracker</h2>
              <span className="inst-count-pill tabular-nums">
                {summary.activeCount} active
              </span>
              {summary.completedPlans.length > 0 && (
                <span className="inst-completed-pill tabular-nums">
                  {summary.completedPlans.length} completed
                </span>
              )}
            </div>
            <p className="inst-header-sub">
              {loading && summary.plans.length === 0
                ? 'Loading all-time installment plans...'
                : summary.activeCount > 0
                  ? `${formatCurrency(summary.totalMonthlyCommitment)}/mo committed · ${formatCurrency(summary.totalRemainingBalance)} remaining balance`
                  : 'No active installment plans across your ledger'}
            </p>
          </div>
        </div>

        <div className="inst-header-right">
          {summary.activeCount > 0 && (
            <div className="inst-header-stats">
              <div className="inst-mini-stat">
                <span className="inst-mini-label">Monthly</span>
                <span className="inst-mini-val tabular-nums">
                  {formatCurrency(summary.totalMonthlyCommitment)}
                </span>
              </div>
              <div className="inst-mini-stat">
                <span className="inst-mini-label">Remaining</span>
                <span className="inst-mini-val inst-mini-val--accent tabular-nums">
                  {formatCurrency(summary.totalRemainingBalance)}
                </span>
              </div>
            </div>
          )}
          <span className="inst-chevron" aria-hidden="true">
            {isExpanded ? <ChevronUp size={18} /> : <ChevronDown size={18} />}
          </span>
        </div>
      </button>

      <AnimatePresence initial={false}>
        {isExpanded && (
          <motion.div
            className="inst-panel-body"
            initial={{ opacity: 0, height: 0 }}
            animate={{ opacity: 1, height: 'auto' }}
            exit={{ opacity: 0, height: 0 }}
            transition={{ duration: 0.2, ease: [0.16, 1, 0.3, 1] }}
          >
            <div className="inst-panel-inner">
              {summary.plans.length === 0 ? (
                <div className="inst-empty-state">
                  <p>
                    No multi-month installment plans found yet. Enable{' '}
                    <strong>Installment plan</strong> when adding an expense to track payoff
                    progress here.
                  </p>
                </div>
              ) : (
                <>
                  {summary.completedPlans.length > 0 && (
                    <div className="inst-toolbar">
                      <span className="inst-toolbar-note">
                        Showing {visiblePlans.length} of {summary.plans.length} plans
                      </span>
                      <button
                        type="button"
                        className="inst-toggle-completed-btn"
                        onClick={() => setShowCompleted((prev) => !prev)}
                      >
                        {showCompleted
                          ? 'Hide Completed'
                          : `Show Completed (${summary.completedPlans.length})`}
                      </button>
                    </div>
                  )}

                  {visiblePlans.length === 0 ? (
                    <div className="inst-empty-state">
                      <p>All installment plans are completed.</p>
                    </div>
                  ) : (
                    <div className="inst-cards-grid">
                      {visiblePlans.map((plan) => {
                        const cat = categoryMap.get(plan.categoryId);
                        const pm = paymentMethodMap.get(plan.paymentMethodId);
                        const pct =
                          plan.totalMonths > 0
                            ? Math.min(100, Math.round((plan.paidCount / plan.totalMonths) * 100))
                            : 0;
                        const isEditing = editingGroupId === plan.groupId;
                        const isBusy =
                          savingGroupId === plan.groupId || cancelingGroupId === plan.groupId;

                        return (
                          <article
                            key={plan.groupId}
                            className={`inst-card ${plan.isCompleted ? 'is-completed' : ''}`}
                          >
                            <div className="inst-card-top">
                              <div className="inst-card-title-group">
                                <h3 className="inst-card-title">{plan.title}</h3>
                                <div className="inst-card-badges">
                                  {cat && (
                                    <span className="inst-badge">
                                      <CategoryIcon
                                        categoryName={cat.name}
                                        storedIcon={cat.icon}
                                        size={12}
                                      />
                                      <span>{cat.name}</span>
                                    </span>
                                  )}
                                  {pm && (
                                    <span className="inst-badge inst-badge--method">
                                      <CreditCard size={12} aria-hidden="true" />
                                      <span>{pm.label}</span>
                                    </span>
                                  )}
                                  {plan.isLegacyGroup && (
                                    <span className="inst-badge inst-badge--legacy">Legacy</span>
                                  )}
                                  {plan.isCompleted && (
                                    <span className="inst-badge inst-badge--done">
                                      <CheckCircle2 size={12} aria-hidden="true" />
                                      <span>Paid Off</span>
                                    </span>
                                  )}
                                </div>
                              </div>

                              <div className="inst-card-amount-col">
                                <span className="inst-monthly-amt tabular-nums">
                                  {formatCurrency(plan.monthlyAmount)}
                                  <span className="inst-monthly-unit">/mo</span>
                                </span>
                                <span className="inst-rem-bal tabular-nums">
                                  {plan.isCompleted
                                    ? `${formatCurrency(plan.totalAmount)} total`
                                    : `${formatCurrency(plan.remainingBalance)} left`}
                                </span>
                              </div>
                            </div>

                            <div className="inst-progress-wrap">
                              <div className="inst-progress-labels">
                                <span className="tabular-nums">
                                  {plan.paidCount} of {plan.totalMonths} paid
                                </span>
                                <span className="tabular-nums">{pct}%</span>
                              </div>
                              <div
                                className="inst-progress-track"
                                role="progressbar"
                                aria-valuenow={pct}
                                aria-valuemin={0}
                                aria-valuemax={100}
                                aria-label={`${plan.title} payoff progress`}
                              >
                                <div
                                  className={`inst-progress-fill ${
                                    plan.isCompleted ? 'is-completed' : ''
                                  }`}
                                  style={{ width: `${pct}%` }}
                                />
                              </div>
                            </div>

                            <div className="inst-dates-row">
                              <span className="inst-date-item">
                                <Calendar size={12} aria-hidden="true" />
                                <span>
                                  Next due:{' '}
                                  <strong>
                                    {plan.nextDueDate
                                      ? formatDate(plan.nextDueDate, 'MMM d, yyyy')
                                      : 'Completed'}
                                  </strong>
                                </span>
                              </span>
                              <span className="inst-date-item">
                                <span>
                                  Ends:{' '}
                                  <strong>
                                    {plan.endDate
                                      ? formatDate(plan.endDate, 'MMM d, yyyy')
                                      : '—'}
                                  </strong>
                                </span>
                              </span>
                            </div>

                            {isEditing ? (
                              <form
                                className="inst-edit-form"
                                onSubmit={(e) => handleSaveEdit(e, plan)}
                              >
                                <input
                                  type="text"
                                  className="inst-edit-input"
                                  value={editTitle}
                                  onChange={(e) => setEditTitle(e.target.value)}
                                  placeholder="Plan description"
                                  aria-label="Plan description"
                                  required
                                />
                                <div className="inst-edit-selects">
                                  <select
                                    className="inst-edit-select"
                                    value={editCategoryId}
                                    onChange={(e) => setEditCategoryId(e.target.value)}
                                    aria-label="Plan category"
                                  >
                                    <option value="">Uncategorized</option>
                                    {categories.map((c) => (
                                      <option key={c.id} value={c.id}>
                                        {c.name}
                                      </option>
                                    ))}
                                  </select>
                                  <select
                                    className="inst-edit-select"
                                    value={editPaymentMethodId}
                                    onChange={(e) => setEditPaymentMethodId(e.target.value)}
                                    aria-label="Plan payment method"
                                  >
                                    <option value="">No Payment Method</option>
                                    {paymentMethods.map((p) => (
                                      <option key={p.id} value={p.id}>
                                        {p.label}
                                      </option>
                                    ))}
                                  </select>
                                </div>
                                <div className="inst-edit-actions">
                                  <button
                                    type="button"
                                    className="inst-btn inst-btn--ghost"
                                    onClick={handleCancelEdit}
                                    disabled={isBusy}
                                  >
                                    <X size={13} aria-hidden="true" />
                                    <span>Cancel</span>
                                  </button>
                                  <button
                                    type="submit"
                                    className="inst-btn inst-btn--primary"
                                    disabled={isBusy}
                                  >
                                    <Check size={13} aria-hidden="true" />
                                    <span>{isBusy ? 'Saving...' : 'Save Plan'}</span>
                                  </button>
                                </div>
                              </form>
                            ) : (
                              <div className="inst-card-actions">
                                {!plan.isLegacyGroup ? (
                                  <>
                                    <button
                                      type="button"
                                      className="inst-btn inst-btn--ghost"
                                      onClick={() => handleStartEdit(plan)}
                                      disabled={isBusy}
                                    >
                                      <Pencil size={13} aria-hidden="true" />
                                      <span>Edit Plan</span>
                                    </button>
                                    {!plan.isCompleted && (
                                      <button
                                        type="button"
                                        className="inst-btn inst-btn--danger"
                                        onClick={() => handleCancelFuture(plan)}
                                        disabled={isBusy}
                                      >
                                        <CheckCircle2 size={13} aria-hidden="true" />
                                        <span>
                                          {cancelingGroupId === plan.groupId
                                            ? 'Removing...'
                                            : 'Mark Paid Off'}
                                        </span>
                                      </button>
                                    )}
                                  </>
                                ) : (
                                  <span className="inst-legacy-hint">
                                    Legacy plan — edit individual entries in the ledger below
                                  </span>
                                )}
                              </div>
                            )}
                          </article>
                        );
                      })}
                    </div>
                  )}
                </>
              )}
            </div>
          </motion.div>
        )}
      </AnimatePresence>
    </section>
  );
};

export default InstallmentsPanel;
