import React, { useState, useMemo } from 'react';
import { motion } from 'motion/react';
import {
  Plus,
  HandCoins,
  Clock,
  CheckCircle2,
  AlertTriangle,
  AlertCircle,
  RefreshCw,
  Pencil,
  Trash2,
  ChevronDown,
  ChevronUp,
  BadgeCheck,
} from 'lucide-react';
import { useDebts } from '../hooks/useDebts';
import { useWallets } from '../hooks/useWallets';
import { useBudgetPlan } from '../hooks/useBudgetPlan';
import { useFeedback } from '../context/FeedbackContext';
import { formatCurrency, formatDate } from '../utils/format';
import {
  fromCents,
  toCents,
  todayLocalYmd,
  V2_8_MIGRATION_REQUIRED_ERROR,
} from '../utils/budgetMath';
import DebtFormModal from '../components/DebtFormModal';
import DebtSettleModal from '../components/DebtSettleModal';
import './Debts.css';

const ALLOCATION_LABELS = {
  exclude: 'Decide Later',
  budget: 'Monthly Budget',
  wants: 'Wants',
  grocery: 'Grocery',
  utilities: 'Utilities / Bills',
  emergency: 'Emergency',
  sinking: 'Sinking Fund',
  next_month: 'Next Month',
  split: 'Split',
};

const FILTER_TABS = [
  { id: 'active', label: 'Active' },
  { id: 'paid', label: 'Paid' },
  { id: 'all', label: 'All' },
];

const Debts = () => {
  const {
    debts,
    paymentsByDebt,
    loading,
    schemaMissing,
    error,
    fetchDebts,
    addDebt,
    updateDebt,
    deleteDebt,
    recordDebtPayment,
    deleteDebtPayment,
  } = useDebts();
  const { wallets } = useWallets();
  const { sinkingFunds } = useBudgetPlan();
  const { showToast, confirm } = useFeedback();

  const [filterTab, setFilterTab] = useState('active');
  const [isFormOpen, setIsFormOpen] = useState(false);
  const [editingDebt, setEditingDebt] = useState(null);
  const [settlingDebt, setSettlingDebt] = useState(null);
  const [expandedDebtIds, setExpandedDebtIds] = useState(() => new Set());

  const todayYmd = todayLocalYmd();

  const kpi = useMemo(() => {
    let totalOwedCents = 0;
    let activeCount = 0;
    let collectedCents = 0;
    let paidCount = 0;

    for (const d of debts) {
      const amtCents = Math.max(0, toCents(d.amount));
      const paidCents = Math.max(0, toCents(d.paid_amount));
      collectedCents += paidCents;
      if (d.status === 'paid') {
        paidCount += 1;
      } else {
        activeCount += 1;
        totalOwedCents += Math.max(0, amtCents - paidCents);
      }
    }

    return {
      totalOwedToMe: fromCents(totalOwedCents),
      activeCount,
      collectedTotal: fromCents(collectedCents),
      paidCount,
      allCount: debts.length,
    };
  }, [debts]);

  const filteredDebts = useMemo(() => {
    if (filterTab === 'active') return debts.filter((d) => d.status !== 'paid');
    if (filterTab === 'paid') return debts.filter((d) => d.status === 'paid');
    return debts;
  }, [debts, filterTab]);

  const toggleHistory = (debtId) => {
    setExpandedDebtIds((prev) => {
      const next = new Set(prev);
      if (next.has(debtId)) {
        next.delete(debtId);
      } else {
        next.add(debtId);
      }
      return next;
    });
  };

  const handleDeleteDebt = async (debt) => {
    const confirmed = await confirm({
      title: 'Delete Debt',
      message: `Remove IOU from "${debt.borrower_name}" (${formatCurrency(debt.amount)}) and its payment history?`,
      confirmText: 'Delete',
      cancelText: 'Cancel',
      variant: 'danger',
    });
    if (!confirmed) return;

    const res = await deleteDebt(debt.id);
    if (res?.error) {
      showToast(res.error, 'error');
    } else {
      showToast('Debt deleted', 'success');
    }
  };

  const handleDeletePayment = async (debt, payment) => {
    const linkedNote = payment.income_id
      ? ' The linked income entry will also be removed.'
      : '';
    const confirmed = await confirm({
      title: 'Delete Payment',
      message: `Remove ${formatCurrency(payment.amount)} payment recorded on ${formatDate(payment.paid_date, 'MMM d, yyyy')} for ${debt.borrower_name}?${linkedNote}`,
      confirmText: 'Delete',
      cancelText: 'Cancel',
      variant: 'danger',
    });
    if (!confirmed) return;

    const res = await deleteDebtPayment(payment, {
      deleteLinkedIncome: Boolean(payment.income_id),
    });
    if (res?.error) {
      showToast(res.error, 'error');
    } else {
      showToast('Payment deleted', 'success');
    }
  };

  const countForTab = (tabId) => {
    if (tabId === 'active') return kpi.activeCount;
    if (tabId === 'paid') return kpi.paidCount;
    return kpi.allCount;
  };

  return (
    <div className="debts-page">
      <header className="debts-header">
        <h1>Debts</h1>
        <button
          type="button"
          className="debts-add-btn"
          onClick={() => {
            setEditingDebt(null);
            setIsFormOpen(true);
          }}
        >
          <Plus size={16} strokeWidth={2.4} aria-hidden="true" />
          <span>Add Debt</span>
        </button>
      </header>

      {schemaMissing && (
        <div className="debts-migration-banner" role="status">
          <AlertTriangle size={18} aria-hidden="true" style={{ flexShrink: 0, marginTop: 2 }} />
          <div>
            <strong>Database migration required for Debts</strong>
            <span>{V2_8_MIGRATION_REQUIRED_ERROR}</span>
          </div>
        </div>
      )}

      {error && !schemaMissing && (
        <div
          className="debts-migration-banner"
          role="alert"
          style={{
            background: 'rgba(240, 100, 120, 0.12)',
            borderColor: 'rgba(240, 100, 120, 0.34)',
            color: '#ffb0bc',
            alignItems: 'center',
            justifyContent: 'space-between',
            flexWrap: 'wrap',
          }}
        >
          <div style={{ display: 'flex', alignItems: 'flex-start', gap: 10, minWidth: 0, flex: '1 1 220px' }}>
            <AlertCircle size={18} aria-hidden="true" style={{ flexShrink: 0, marginTop: 2 }} />
            <div>
              <strong style={{ color: '#ffcad2' }}>Unable to load debts</strong>
              <span>{error}</span>
            </div>
          </div>
          <button
            type="button"
            className="debts-action-btn"
            onClick={() => fetchDebts()}
            style={{
              background: 'rgba(240, 100, 120, 0.18)',
              borderColor: 'rgba(240, 100, 120, 0.4)',
              color: '#ffe0e5',
            }}
          >
            <RefreshCw size={14} aria-hidden="true" />
            <span>Retry</span>
          </button>
        </div>
      )}

      <section className="debts-kpi-strip" aria-label="Debts summary">
        <div className="debts-kpi-card">
          <div className="debts-kpi-top">
            <span className="debts-kpi-label">Total Owed to Me</span>
            <span className="debts-kpi-icon debts-kpi-icon--warning" aria-hidden="true">
              <HandCoins size={16} />
            </span>
          </div>
          <div className="debts-kpi-value debts-kpi-value--warning">
            {formatCurrency(kpi.totalOwedToMe)}
          </div>
          <span className="debts-kpi-note">Remaining balance across active IOUs</span>
        </div>

        <div className="debts-kpi-card">
          <div className="debts-kpi-top">
            <span className="debts-kpi-label">Active IOUs</span>
            <span className="debts-kpi-icon debts-kpi-icon--violet" aria-hidden="true">
              <Clock size={16} />
            </span>
          </div>
          <div className="debts-kpi-value">{kpi.activeCount}</div>
          <span className="debts-kpi-note">
            {kpi.paidCount} settled {kpi.paidCount === 1 ? 'debt' : 'debts'}
          </span>
        </div>

        <div className="debts-kpi-card">
          <div className="debts-kpi-top">
            <span className="debts-kpi-label">Collected Total</span>
            <span className="debts-kpi-icon debts-kpi-icon--emerald" aria-hidden="true">
              <CheckCircle2 size={16} />
            </span>
          </div>
          <div className="debts-kpi-value debts-kpi-value--emerald">
            {formatCurrency(kpi.collectedTotal)}
          </div>
          <span className="debts-kpi-note">Total repayments collected so far</span>
        </div>
      </section>

      <div className="debts-toolbar">
        <div className="debts-filter-tabs" role="tablist" aria-label="Filter debts">
          {FILTER_TABS.map((tab) => {
            const active = filterTab === tab.id;
            return (
              <button
                key={tab.id}
                type="button"
                role="tab"
                aria-selected={active}
                className={`debts-filter-tab ${active ? 'is-active' : ''}`}
                onClick={() => setFilterTab(tab.id)}
              >
                {active && (
                  <motion.span
                    layoutId="debts-filter-pill"
                    className="debts-filter-pill-bg"
                    transition={{ type: 'spring', stiffness: 450, damping: 32 }}
                  />
                )}
                <span>{tab.label}</span>
                <span className="debts-filter-count">{countForTab(tab.id)}</span>
              </button>
            );
          })}
        </div>
      </div>

      {loading && debts.length === 0 ? (
        <div className="debts-grid" aria-busy="true" aria-label="Loading debts">
          {[0, 1, 2].map((idx) => (
            <div key={idx} className="debts-skeleton-card skeleton" />
          ))}
        </div>
      ) : filteredDebts.length === 0 ? (
        <div className="debts-empty-card">
          <div className="debts-empty-icon" aria-hidden="true">
            <HandCoins size={26} />
          </div>
          <h2>
            {debts.length === 0
              ? 'No debts tracked yet'
              : filterTab === 'active'
                ? 'No active IOUs'
                : 'No paid debts yet'}
          </h2>
          <p>
            {debts.length === 0
              ? 'Keep track of money lent to friends or family and choose whether repayments count as income.'
              : filterTab === 'active'
                ? 'Everyone is settled up! Switch to Paid or All to view past IOUs.'
                : 'Completed repayments will appear here once an IOU is paid in full.'}
          </p>
          {debts.length === 0 && (
            <button
              type="button"
              className="debts-add-btn"
              onClick={() => {
                setEditingDebt(null);
                setIsFormOpen(true);
              }}
            >
              <Plus size={16} strokeWidth={2.4} aria-hidden="true" />
              <span>Add first debt</span>
            </button>
          )}
        </div>
      ) : (
        <div className="debts-grid">
          {filteredDebts.map((debt, idx) => {
            const totalCents = Math.max(0, toCents(debt.amount));
            const paidCents = Math.max(0, toCents(debt.paid_amount));
            const remainingCents = Math.max(0, totalCents - paidCents);
            const remaining = fromCents(remainingCents);
            const pct = totalCents > 0 ? Math.min(100, Math.round((paidCents / totalCents) * 100)) : 0;
            const isPaid = debt.status === 'paid';
            const isOverdue = Boolean(!isPaid && debt.due_date && String(debt.due_date).slice(0, 10) < todayYmd);
            const payments = paymentsByDebt[debt.id] || [];
            const isExpanded = expandedDebtIds.has(debt.id);
            const allocLabel = ALLOCATION_LABELS[debt.default_income_allocation] || 'Decide Later';

            return (
              <motion.article
                key={debt.id}
                className={`debt-card ${isPaid ? 'is-paid' : ''}`}
                initial={{ opacity: 0, y: 8 }}
                animate={{ opacity: 1, y: 0 }}
                transition={{
                  duration: 0.22,
                  delay: Math.min(idx * 0.03, 0.24),
                  ease: [0.16, 1, 0.3, 1],
                }}
              >
                <div className="debt-card-header">
                  <div className="debt-card-main">
                    <h3>{debt.borrower_name}</h3>
                    {debt.description && <p className="debt-card-desc">{debt.description}</p>}
                    <div className="debt-badges">
                      <span
                        className={`debt-pill ${
                          isPaid
                            ? 'debt-pill--paid'
                            : debt.status === 'partial'
                              ? 'debt-pill--partial'
                              : 'debt-pill--open'
                        }`}
                      >
                        {isPaid ? 'Paid' : debt.status === 'partial' ? 'Partial' : 'Open'}
                      </span>

                      {isOverdue ? (
                        <span className="debt-pill debt-pill--overdue">
                          Overdue · {formatDate(debt.due_date, 'MMM d, yyyy')}
                        </span>
                      ) : debt.due_date ? (
                        <span className="debt-pill debt-pill--due">
                          Due {formatDate(debt.due_date, 'MMM d, yyyy')}
                        </span>
                      ) : null}

                      <span
                        className={`debt-pill ${
                          debt.default_track_as_income ? 'debt-pill--income' : 'debt-pill--untracked'
                        }`}
                      >
                        {debt.default_track_as_income
                          ? `Count as Income (${allocLabel})`
                          : "Don't track"}
                      </span>
                    </div>
                  </div>

                  <div className="debt-amount-col">
                    <span className={`debt-amount-remaining ${isPaid ? 'is-paid' : ''}`}>
                      {isPaid ? formatCurrency(debt.amount) : formatCurrency(remaining)}
                    </span>
                    <span className="debt-amount-total">
                      {isPaid ? 'Settled' : `of ${formatCurrency(debt.amount)}`}
                    </span>
                  </div>
                </div>

                <div className="debt-progress-box">
                  <div className="debt-progress-meta tabular-nums">
                    <span>
                      Paid {formatCurrency(debt.paid_amount)} ({pct}%)
                    </span>
                    {!isPaid && <span>Left {formatCurrency(remaining)}</span>}
                  </div>
                  <div
                    className="debt-progress-track"
                    role="progressbar"
                    aria-valuenow={pct}
                    aria-valuemin={0}
                    aria-valuemax={100}
                    aria-label={`Repayment progress for ${debt.borrower_name}`}
                  >
                    <div className="debt-progress-fill" style={{ width: `${pct}%` }} />
                  </div>
                </div>

                <div className="debt-dates-row tabular-nums">
                  <span>Lent {formatDate(debt.lent_date, 'MMM d, yyyy')}</span>
                  {debt.settled_at && isPaid && (
                    <span>Settled {formatDate(debt.settled_at, 'MMM d, yyyy')}</span>
                  )}
                </div>

                {payments.length > 0 && (
                  <div>
                    <button
                      type="button"
                      className="debts-history-toggle"
                      aria-expanded={isExpanded}
                      onClick={() => toggleHistory(debt.id)}
                    >
                      <span>
                        Payment history ({payments.length})
                      </span>
                      {isExpanded ? (
                        <ChevronUp size={15} aria-hidden="true" />
                      ) : (
                        <ChevronDown size={15} aria-hidden="true" />
                      )}
                    </button>

                    {isExpanded && (
                      <div className="debts-history-list">
                        {payments.map((p) => (
                          <div key={p.id} className="debts-payment-row">
                            <div className="debts-payment-info">
                              <div className="debts-payment-top">
                                <span className="debts-payment-amt">
                                  +{formatCurrency(p.amount)}
                                </span>
                                <span className="debts-payment-date">
                                  {formatDate(p.paid_date, 'MMM d, yyyy')}
                                </span>
                                <span
                                  className={`debt-pill ${
                                    p.track_as_income ? 'debt-pill--income' : 'debt-pill--untracked'
                                  }`}
                                >
                                  {p.track_as_income
                                    ? `Income (${ALLOCATION_LABELS[p.income_allocation] || 'Recorded'})`
                                    : "Don't track"}
                                </span>
                              </div>
                              {p.note && <span className="debts-payment-note">{p.note}</span>}
                            </div>
                            <button
                              type="button"
                              className="debts-payment-delete"
                              onClick={() => handleDeletePayment(debt, p)}
                              aria-label={`Delete payment of ${formatCurrency(p.amount)}`}
                              title="Delete payment"
                            >
                              <Trash2 size={14} />
                            </button>
                          </div>
                        ))}
                      </div>
                    )}
                  </div>
                )}

                <div className="debt-card-footer">
                  {!isPaid && (
                    <button
                      type="button"
                      className="debts-action-btn debts-action-btn--pay"
                      onClick={() => setSettlingDebt(debt)}
                    >
                      <BadgeCheck size={14} aria-hidden="true" />
                      <span>Mark Paid</span>
                    </button>
                  )}

                  <div className="debt-card-actions">
                    <button
                      type="button"
                      className="debts-action-btn debts-action-btn--edit"
                      onClick={() => {
                        setEditingDebt(debt);
                        setIsFormOpen(true);
                      }}
                      aria-label={`Edit debt for ${debt.borrower_name}`}
                    >
                      <Pencil size={14} aria-hidden="true" />
                      <span>Edit</span>
                    </button>
                    <button
                      type="button"
                      className="debts-action-btn debts-action-btn--delete"
                      onClick={() => handleDeleteDebt(debt)}
                      aria-label={`Delete debt for ${debt.borrower_name}`}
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

      <DebtFormModal
        isOpen={isFormOpen}
        debt={editingDebt}
        onClose={() => {
          setIsFormOpen(false);
          setEditingDebt(null);
        }}
        onSave={async (payload) => {
          const res = editingDebt
            ? await updateDebt(editingDebt.id, payload)
            : await addDebt(payload);
          if (res?.error) {
            showToast(res.error, 'error');
            return res;
          }
          showToast(editingDebt ? 'Debt updated' : 'Debt added', 'success');
          setIsFormOpen(false);
          setEditingDebt(null);
          return res;
        }}
      />

      <DebtSettleModal
        isOpen={Boolean(settlingDebt)}
        debt={settlingDebt}
        wallets={wallets}
        sinkingFunds={sinkingFunds}
        onClose={() => setSettlingDebt(null)}
        onConfirm={async (paymentPayload) => {
          if (!settlingDebt) return { error: 'No debt selected.' };
          const res = await recordDebtPayment(settlingDebt, paymentPayload);
          if (res?.error) {
            showToast(res.error, 'error');
            return res;
          }
          showToast(
            paymentPayload.trackAsIncome
              ? 'Repayment recorded & added to income'
              : 'Repayment recorded',
            'success',
          );
          setSettlingDebt(null);
          return res;
        }}
      />
    </div>
  );
};

export default Debts;
