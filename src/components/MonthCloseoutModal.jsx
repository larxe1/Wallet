import React, { useEffect, useId, useMemo, useState } from 'react';
import {
  ArrowRight,
  Award,
  CheckCircle2,
  ChevronLeft,
  ChevronRight,
  Lock,
  Receipt,
  Sparkles,
  TrendingDown,
  TrendingUp,
  X,
} from 'lucide-react';
import { formatCurrency } from '../utils/format';
import {
  computeMonthCloseoutSummary,
  daysInMonth,
  formatYmd,
  parseYmd,
  todayLocalYmd,
} from '../utils/budgetMath';
import './MonthCloseoutModal.css';

const MONTH_NAMES = [
  'January',
  'February',
  'March',
  'April',
  'May',
  'June',
  'July',
  'August',
  'September',
  'October',
  'November',
  'December',
];

const STEPS = [
  { id: 1, title: 'Variable Bills' },
  { id: 2, title: 'Lock EF' },
  { id: 3, title: 'Sweep Leftovers' },
  { id: 4, title: 'Scorecard' },
];

export default function MonthCloseoutModal({
  isOpen,
  onClose,
  plan,
  prevPlan = null,
  bucketTransfers = [],
  sinkingFunds = [],
  saving = false,
  onToggleVariableBillSettled,
  onAddBucketTransfer,
}) {
  const uid = useId();
  const titleId = `mc-modal-title-${uid}`;

  const [step, setStep] = useState(1);
  const [busyKey, setBusyKey] = useState(null);
  const [errorMsg, setErrorMsg] = useState('');
  const [sweepTargets, setSweepTargets] = useState({});

  useEffect(() => {
    if (isOpen) {
      setStep(1);
      setBusyKey(null);
      setErrorMsg('');
      setSweepTargets({});
    }
  }, [isOpen]);

  useEffect(() => {
    if (!isOpen) return undefined;
    const handleKeyDown = (event) => {
      if (event.key === 'Escape') {
        event.preventDefault();
        onClose?.();
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [isOpen, onClose]);

  const todayYmd = todayLocalYmd();
  const summary = useMemo(() => {
    if (!plan) return null;
    return computeMonthCloseoutSummary({
      plan,
      prevPlan,
      bucketTransfers,
      todayYmd,
    });
  }, [plan, prevPlan, bucketTransfers, todayYmd]);

  const sinkingFundList = useMemo(() => {
    if (Array.isArray(plan?.sinkingFundContributions) && plan.sinkingFundContributions.length > 0) {
      return plan.sinkingFundContributions
        .map((c) => c.fund)
        .filter((f) => Boolean(f?.id));
    }
    return (sinkingFunds || []).filter((f) => Boolean(f?.id));
  }, [plan, sinkingFunds]);

  if (!isOpen || !plan || !summary) return null;

  const fmt = (val) => formatCurrency(val);
  const monthTitle = `${MONTH_NAMES[(plan.month || 1) - 1] || ''} ${plan.year || ''}`.trim();

  const todayParsed = parseYmd(todayYmd);
  const transferDateYmd =
    todayParsed &&
    Number(plan.year) === todayParsed.year &&
    Number(plan.month) === todayParsed.month
      ? todayYmd
      : formatYmd(plan.year, plan.month, daysInMonth(plan.year, plan.month));

  const leftoverRows = [
    { key: 'grocery', label: 'Grocery Budget', amount: summary.sweepableLeftovers.grocery },
    {
      key: 'utilities',
      label: 'Utilities / Bills Budget',
      amount: summary.sweepableLeftovers.utilities,
    },
    { key: 'wants', label: 'Wants Allowance', amount: summary.sweepableLeftovers.wants },
  ].filter((r) => r.amount > 0);

  const wantsSweepMode =
    plan.budgetSettings?.wants_sweep_mode ??
    plan.priorMonthAutoSweep?.wantsSweepMode ??
    'split_50_50';
  const wantsSweepModeLabel =
    wantsSweepMode === 'emergency_100'
      ? '100% Emergency Fund'
      : wantsSweepMode === 'wants_100'
        ? '100% Next Month Wants'
        : '50/50 Wants & Emergency';

  const handleSettleBill = async (ruleId) => {
    if (!onToggleVariableBillSettled) return;
    setBusyKey(`bill-${ruleId}`);
    setErrorMsg('');
    const res = await onToggleVariableBillSettled(ruleId, true);
    setBusyKey(null);
    if (res?.error) setErrorMsg(res.error);
  };

  const handleSettleAllBills = async () => {
    if (!onToggleVariableBillSettled) return;
    setBusyKey('bill-all');
    setErrorMsg('');
    for (const vb of summary.unsettledVariableBills) {
      const res = await onToggleVariableBillSettled(vb.rule.id, true);
      if (res?.error) {
        setErrorMsg(res.error);
        break;
      }
    }
    setBusyKey(null);
  };

  const handleLockEf = async () => {
    if (!onAddBucketTransfer || summary.projectedEfRemaining <= 0) return;
    setBusyKey('lock-ef');
    setErrorMsg('');
    const res = await onAddBucketTransfer({
      transfer_date: transferDateYmd,
      from_bucket: 'monthly_ef_plan',
      to_bucket: 'emergency',
      amount: summary.projectedEfRemaining,
      note: 'Month-end closeout: lock projected EF',
    });
    setBusyKey(null);
    if (res?.error) setErrorMsg(res.error);
  };

  const getTargetChoice = (bucketKey) => {
    const choice = sweepTargets[bucketKey] || 'emergency';
    if (choice.startsWith('sinking:')) {
      const fundId = choice.slice('sinking:'.length);
      if (!sinkingFundList.some((f) => f.id === fundId)) {
        return 'emergency';
      }
    }
    return choice;
  };

  const handleSweepRow = async (row) => {
    if (!onAddBucketTransfer || row.amount <= 0) return;
    const choice = getTargetChoice(row.key);
    const isSinking = choice.startsWith('sinking:');
    const fundId = isSinking ? choice.slice('sinking:'.length) : null;

    setBusyKey(`sweep-${row.key}`);
    setErrorMsg('');
    const res = await onAddBucketTransfer({
      transfer_date: transferDateYmd,
      from_bucket: row.key,
      to_bucket: isSinking ? 'sinking' : 'emergency',
      to_sinking_fund_id: fundId,
      amount: row.amount,
      note: 'Month-end closeout sweep',
    });
    setBusyKey(null);
    if (res?.error) setErrorMsg(res.error);
  };

  const handleSweepAllToEf = async () => {
    if (!onAddBucketTransfer || leftoverRows.length === 0) return;
    setBusyKey('sweep-all');
    setErrorMsg('');
    for (const row of leftoverRows) {
      const res = await onAddBucketTransfer({
        transfer_date: transferDateYmd,
        from_bucket: row.key,
        to_bucket: 'emergency',
        to_sinking_fund_id: null,
        amount: row.amount,
        note: 'Month-end closeout sweep',
      });
      if (res?.error) {
        setErrorMsg(res.error);
        break;
      }
    }
    setBusyKey(null);
  };

  const handleBackdropClick = (e) => {
    if (e.target === e.currentTarget) {
      onClose?.();
    }
  };

  const isBusy = Boolean(busyKey) || saving;

  return (
    <div className="ww-mc-backdrop" onClick={handleBackdropClick} role="presentation">
      <div
        className="ww-mc-panel"
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
      >
        <header className="ww-mc-header">
          <div className="ww-mc-title-wrap">
            <span className="ww-mc-badge-icon" aria-hidden="true">
              <Sparkles size={18} />
            </span>
            <div>
              <h2 id={titleId}>Close Month · {monthTitle}</h2>
              <p className="ww-mc-subtitle">
                Settle bills, lock Emergency Fund savings, sweep leftovers, and review your month
              </p>
            </div>
          </div>
          <button
            type="button"
            className="ww-mc-close"
            onClick={onClose}
            aria-label="Close month-end closeout wizard"
          >
            <X size={16} />
          </button>
        </header>

        {/* Stepper */}
        <nav className="ww-mc-stepper" aria-label="Closeout steps">
          {STEPS.map((s) => {
            const isActive = step === s.id;
            const isDone =
              (s.id === 1 && summary.unsettledVariableBillCount === 0) ||
              (s.id === 2 && summary.projectedEfRemaining <= 0) ||
              (s.id === 3 && leftoverRows.length === 0) ||
              (s.id === 4 && summary.isReadyToClose);
            return (
              <button
                key={s.id}
                type="button"
                className={`ww-mc-step-btn ${isActive ? 'is-active' : ''} ${
                  isDone ? 'is-done' : ''
                }`}
                onClick={() => setStep(s.id)}
              >
                <span className="ww-mc-step-num">{isDone && !isActive ? '✓' : s.id}</span>
                <span className="ww-mc-step-label">{s.title}</span>
              </button>
            );
          })}
        </nav>

        {errorMsg && (
          <div className="ww-mc-alert" role="alert">
            <span>{errorMsg}</span>
          </div>
        )}

        {/* Step 1: Variable Bills */}
        {step === 1 && (
          <section className="ww-mc-step-body" aria-label="Step 1: Settle Variable Bills">
            <div className="ww-mc-step-head">
              <div>
                <h3>1. Settle Variable Bills</h3>
                <p>
                  Lock final bill amounts so any unused cap flows into Wants &amp; Emergency Fund.
                </p>
              </div>
              {summary.unsettledVariableBills.length > 1 && (
                <button
                  type="button"
                  className="ww-mc-btn-secondary"
                  onClick={handleSettleAllBills}
                  disabled={isBusy}
                >
                  {busyKey === 'bill-all' ? 'Settling...' : 'Settle All'}
                </button>
              )}
            </div>

            {summary.unsettledVariableBills.length === 0 ? (
              <div className="ww-mc-done-box">
                <CheckCircle2 size={20} aria-hidden="true" />
                <div>
                  <strong>All settled</strong>
                  <p>Every variable bill for {monthTitle} is settled.</p>
                </div>
              </div>
            ) : (
              <div className="ww-mc-list">
                {summary.unsettledVariableBills.map((vb) => {
                  const title =
                    vb.rule.description || vb.rule.categories?.name || 'Variable Bill';
                  const rowBusy = busyKey === `bill-${vb.rule.id}`;
                  return (
                    <div key={vb.rule.id} className="ww-mc-row">
                      <div className="ww-mc-row-meta">
                        <span className="ww-mc-row-title">
                          <Receipt size={14} aria-hidden="true" />
                          <span>{title}</span>
                        </span>
                        <span className="ww-mc-row-sub tabular-nums">
                          {fmt(vb.actual)} spent of {fmt(vb.cap)} cap
                          {vb.leftover > 0 ? ` · ${fmt(vb.leftover)} leftover` : ''}
                        </span>
                      </div>
                      <button
                        type="button"
                        className="ww-mc-btn-primary"
                        onClick={() => handleSettleBill(vb.rule.id)}
                        disabled={isBusy}
                      >
                        <CheckCircle2 size={14} aria-hidden="true" />
                        <span>{rowBusy ? 'Settling...' : 'Mark Settled'}</span>
                      </button>
                    </div>
                  );
                })}
              </div>
            )}
          </section>
        )}

        {/* Step 2: Lock Projected EF */}
        {step === 2 && (
          <section className="ww-mc-step-body" aria-label="Step 2: Lock Projected Emergency Fund">
            <div className="ww-mc-step-head">
              <div>
                <h3>2. Lock Projected Emergency Fund</h3>
                <p>
                  Commit this month&apos;s planned Emergency Fund allocation into your Settled EF
                  balance.
                </p>
              </div>
            </div>

            <div className="ww-mc-ef-summary">
              <div className="ww-mc-ef-stat">
                <span>Settled EF</span>
                <strong className="tabular-nums">
                  {fmt(plan.settledEmergencyBalance ?? plan.effectiveEmergencyBalance ?? 0)}
                </strong>
              </div>
              <div className="ww-mc-ef-stat">
                <span>Remaining Planned EF</span>
                <strong className="tabular-nums is-emerald">
                  {fmt(summary.projectedEfRemaining)}
                </strong>
              </div>
              <div className="ww-mc-ef-stat">
                <span>Projected Total EF</span>
                <strong className="tabular-nums">
                  {fmt(plan.projectedEmergencyBalance ?? 0)}
                </strong>
              </div>
            </div>

            {summary.projectedEfRemaining > 0 ? (
              <div className="ww-mc-action-box">
                <p>
                  Lock <strong>{fmt(summary.projectedEfRemaining)}</strong> from this month&apos;s
                  plan into your Settled Emergency Fund.
                </p>
                <button
                  type="button"
                  className="ww-mc-btn-primary"
                  onClick={handleLockEf}
                  disabled={isBusy}
                >
                  <Lock size={14} aria-hidden="true" />
                  <span>
                    {busyKey === 'lock-ef' ? 'Locking...' : 'Lock into Settled EF'}
                  </span>
                </button>
              </div>
            ) : (
              <div className="ww-mc-done-box">
                <CheckCircle2 size={20} aria-hidden="true" />
                <div>
                  <strong>Emergency Fund locked</strong>
                  <p>All planned Emergency Fund savings for {monthTitle} are locked.</p>
                </div>
              </div>
            )}
          </section>
        )}

        {/* Step 3: Sweep Unspent Bucket Leftovers */}
        {step === 3 && (
          <section className="ww-mc-step-body" aria-label="Step 3: Sweep Unspent Bucket Leftovers">
            <div className="ww-mc-step-head">
              <div>
                <h3>3. Sweep Unspent Bucket Leftovers</h3>
                <p>
                  Move positive leftover balances from Grocery, Utilities, or Wants into Emergency
                  Fund or a Sinking Fund.
                </p>
              </div>
              {leftoverRows.length > 1 && (
                <button
                  type="button"
                  className="ww-mc-btn-secondary"
                  onClick={handleSweepAllToEf}
                  disabled={isBusy}
                >
                  {busyKey === 'sweep-all' ? 'Sweeping...' : 'Sweep All to EF'}
                </button>
              )}
            </div>

            {wantsSweepMode !== 'manual' && (
              <p className="ww-mc-autosweep-note">
                Any remaining Wants leftover not manually swept here will auto-sweep next month
                under your current setting (<strong>{wantsSweepModeLabel}</strong>). Manual sweeps
                recorded here will not be double-counted.
              </p>
            )}

            {leftoverRows.length === 0 ? (
              <div className="ww-mc-done-box">
                <CheckCircle2 size={20} aria-hidden="true" />
                <div>
                  <strong>Nothing left to sweep</strong>
                  <p>No positive leftover balances remain in Grocery, Utilities, or Wants.</p>
                </div>
              </div>
            ) : (
              <div className="ww-mc-list">
                {leftoverRows.map((row) => {
                  const rowBusy = busyKey === `sweep-${row.key}`;
                  const choice = getTargetChoice(row.key);
                  return (
                    <div key={row.key} className="ww-mc-row ww-mc-row--sweep">
                      <div className="ww-mc-row-meta">
                        <span className="ww-mc-row-title">{row.label}</span>
                        <span className="ww-mc-row-sub tabular-nums">
                          Available leftover: <strong>{fmt(row.amount)}</strong>
                        </span>
                      </div>

                      <div className="ww-mc-sweep-controls">
                        <select
                          aria-label={`Destination for ${row.label}`}
                          value={choice}
                          onChange={(e) =>
                            setSweepTargets((prev) => ({
                              ...prev,
                              [row.key]: e.target.value,
                            }))
                          }
                          disabled={isBusy}
                        >
                          <option value="emergency">Emergency Fund</option>
                          {sinkingFundList.map((f) => (
                            <option key={f.id} value={`sinking:${f.id}`}>
                              Sinking: {f.name}
                            </option>
                          ))}
                        </select>

                        <button
                          type="button"
                          className="ww-mc-btn-primary"
                          onClick={() => handleSweepRow(row)}
                          disabled={isBusy}
                        >
                          <span>{rowBusy ? 'Sweeping...' : `Sweep ${fmt(row.amount)}`}</span>
                          <ArrowRight size={14} aria-hidden="true" />
                        </button>
                      </div>
                    </div>
                  );
                })}
              </div>
            )}
          </section>
        )}

        {/* Step 4: Month Scorecard */}
        {step === 4 && (
          <section className="ww-mc-step-body" aria-label="Step 4: Month Scorecard">
            <div className="ww-mc-step-head">
              <div>
                <h3>4. Month Scorecard · {monthTitle}</h3>
                <p>Final summary of your income, spending, savings, and remaining Wants.</p>
              </div>
              <span
                className={`ww-mc-ready-pill ${
                  summary.isReadyToClose ? 'is-ready' : 'is-pending'
                }`}
              >
                <Award size={13} aria-hidden="true" />
                <span>{summary.isReadyToClose ? 'Ready to Close' : 'Checklist Pending'}</span>
              </span>
            </div>

            <div className="ww-mc-score-grid">
              <div className="ww-mc-score-card">
                <span className="ww-mc-score-label">Monthly Income</span>
                <strong className="ww-mc-score-val is-emerald tabular-nums">
                  {fmt(summary.scorecard.income)}
                </strong>
              </div>
              <div className="ww-mc-score-card">
                <span className="ww-mc-score-label">Monthly Spent</span>
                <strong className="ww-mc-score-val tabular-nums">
                  {fmt(summary.scorecard.spent)}
                </strong>
              </div>
              <div className="ww-mc-score-card">
                <span className="ww-mc-score-label">Total Saved (EF + Sinking)</span>
                <strong className="ww-mc-score-val is-violet tabular-nums">
                  {fmt(summary.scorecard.saved)}
                </strong>
              </div>
              <div className="ww-mc-score-card">
                <span className="ww-mc-score-label">Wants Left</span>
                <strong
                  className={`ww-mc-score-val tabular-nums ${
                    summary.scorecard.wantsLeft < 0 ? 'is-danger' : 'is-emerald'
                  }`}
                >
                  {fmt(summary.scorecard.wantsLeft)}
                </strong>
              </div>
            </div>

            {summary.scorecard.prevSpentDelta !== null && (
              <div
                className={`ww-mc-delta-banner ${
                  summary.scorecard.prevSpentDelta <= 0 ? 'is-good' : 'is-up'
                }`}
              >
                {summary.scorecard.prevSpentDelta <= 0 ? (
                  <TrendingDown size={16} aria-hidden="true" />
                ) : (
                  <TrendingUp size={16} aria-hidden="true" />
                )}
                <span>
                  {summary.scorecard.prevSpentDelta === 0
                    ? 'Total spending matched last month.'
                    : summary.scorecard.prevSpentDelta < 0
                      ? `Spent ${fmt(Math.abs(summary.scorecard.prevSpentDelta))} less than last month.`
                      : `Spent ${fmt(summary.scorecard.prevSpentDelta)} more than last month.`}
                </span>
              </div>
            )}

            {!summary.isReadyToClose && (
              <p className="ww-mc-pending-hint">
                Tip: {summary.unsettledVariableBillCount > 0 ? `${summary.unsettledVariableBillCount} unsettled variable bill(s)` : ''}
                {summary.unsettledVariableBillCount > 0 && summary.projectedEfRemaining > 0 ? ' and ' : ''}
                {summary.projectedEfRemaining > 0 ? `${fmt(summary.projectedEfRemaining)} unlocked EF` : ''} remaining in earlier steps.
              </p>
            )}
          </section>
        )}

        <footer className="ww-mc-footer">
          <button
            type="button"
            className="ww-mc-btn-secondary"
            onClick={() => setStep((s) => Math.max(1, s - 1))}
            disabled={step === 1}
          >
            <ChevronLeft size={15} aria-hidden="true" />
            <span>Back</span>
          </button>

          {step < 4 ? (
            <button
              type="button"
              className="ww-mc-btn-primary"
              onClick={() => setStep((s) => Math.min(4, s + 1))}
            >
              <span>Next</span>
              <ChevronRight size={15} aria-hidden="true" />
            </button>
          ) : (
            <button type="button" className="ww-mc-btn-primary" onClick={onClose}>
              <CheckCircle2 size={15} aria-hidden="true" />
              <span>Done</span>
            </button>
          )}
        </footer>
      </div>
    </div>
  );
}
