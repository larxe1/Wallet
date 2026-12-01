import React, { useState } from 'react';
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
} from 'lucide-react';
import { formatCurrency, formatDate } from '../utils/format';
import { formatYmd, todayLocalYmd } from '../utils/budgetMath';
import './BudgetPlanPanel.css';

function defaultDateForViewedMonth(year, month1Based) {
  const now = new Date();
  if (Number(year) === now.getFullYear() && Number(month1Based) === now.getMonth() + 1) {
    return todayLocalYmd(now);
  }
  return formatYmd(year, month1Based, 1);
}

const CADENCE_LABELS = {
  one_time: 'One-time',
  semi_annual: 'Semi-Annual',
  annual: 'Annual',
};

const EMPTY_FUND_FORM = {
  name: '',
  target_amount: '',
  saved_amount: '0',
  target_date: '',
  cadence: 'one_time',
  monthly_override: '',
};

export default function BudgetPlanPanel({
  plan,
  budgetSettings,
  schemaMigrationRequired = false,
  isPrivacyMode = false,
  saving = false,
  onSaveBudgetSettings,
  onAddSinkingFund,
  onUpdateSinkingFund,
  onDeleteSinkingFund,
  onToggleVariableBillSettled,
  onLogFlexibleRecurring,
}) {
  const [editingEmergency, setEditingEmergency] = useState(false);
  const [emergencyDraft, setEmergencyDraft] = useState({
    emergency_mode: budgetSettings?.emergency_mode || 'percent',
    emergency_value: String(budgetSettings?.emergency_value ?? 20),
    emergency_current_balance: String(budgetSettings?.emergency_current_balance ?? 0),
    emergency_target: String(budgetSettings?.emergency_target ?? 0),
    default_spillover_wants_pct: String(budgetSettings?.default_spillover_wants_pct ?? 50),
  });

  const [fundFormOpen, setFundFormOpen] = useState(false);
  const [editingFundId, setEditingFundId] = useState(null);
  const [fundDraft, setFundDraft] = useState(EMPTY_FUND_FORM);
  const [topUpFundId, setTopUpFundId] = useState(null);
  const [topUpAmount, setTopUpAmount] = useState('');

  const [confirmFlexId, setConfirmFlexId] = useState(null);
  const [flexAmount, setFlexAmount] = useState('');
  const [flexDate, setFlexDate] = useState(todayLocalYmd());

  if (!plan) return null;

  const fmt = (val) => formatCurrency(val, { masked: isPrivacyMode });

  const openEmergencyEditor = () => {
    setEmergencyDraft({
      emergency_mode: budgetSettings?.emergency_mode || 'percent',
      emergency_value: String(budgetSettings?.emergency_value ?? 20),
      emergency_current_balance: String(budgetSettings?.emergency_current_balance ?? 0),
      emergency_target: String(budgetSettings?.emergency_target ?? 0),
      default_spillover_wants_pct: String(budgetSettings?.default_spillover_wants_pct ?? 50),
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
    const res = await onSaveBudgetSettings({
      emergency_mode: emergencyDraft.emergency_mode,
      emergency_value: Math.max(0, Number(emergencyDraft.emergency_value) || 0),
      emergency_current_balance: Math.max(
        0,
        Number(emergencyDraft.emergency_current_balance) || 0,
      ),
      emergency_target: Math.max(0, Number(emergencyDraft.emergency_target) || 0),
      default_spillover_wants_pct: Math.min(100, Math.max(0, parsedSpillover)),
    });
    if (!res?.error) {
      setEditingEmergency(false);
    }
  };

  const handleOpenAddFund = () => {
    setEditingFundId(null);
    setFundDraft({
      ...EMPTY_FUND_FORM,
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
    const amt = Number(flexAmount);
    if (!amt || amt <= 0) return;
    const targetDate = flexDate || defaultDateForViewedMonth(plan.year, plan.month);
    const res = await onLogFlexibleRecurring?.(item.rule, amt, targetDate);
    if (!res?.error) {
      setConfirmFlexId(null);
      setFlexAmount('');
    }
  };

  const wantsNegative = plan.wantsLeftMonth < 0;
  const emergencyTarget = Number(budgetSettings?.emergency_target) || 0;
  const emergencyBalance = Number(budgetSettings?.emergency_current_balance) || 0;
  const emergencyPctProgress =
    emergencyTarget > 0 ? Math.min(100, Math.round((emergencyBalance / emergencyTarget) * 100)) : 0;

  return (
    <section className="bp-section" aria-label="Monthly budget plan and Money Left">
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
            <span className={`bp-status-pill ${wantsNegative ? 'is-danger' : 'is-emerald'}`}>
              {wantsNegative ? 'Over Wants' : 'On Track'}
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
          </div>
        </article>

        {/* Monthly Money Left Waterfall */}
        <article className="surface-card bp-waterfall-card">
          <div className="bp-card-header">
            <div className="bp-card-title-group">
              <span className="bp-icon-badge bp-icon-badge--violet" aria-hidden="true">
                <ShieldCheck size={16} />
              </span>
              <div>
                <h2 className="bp-card-title">Monthly Money Left</h2>
                <p className="bp-card-sub">Zero-based allocation waterfall</p>
              </div>
            </div>
            <button
              type="button"
              className="bp-btn-ghost"
              onClick={openEmergencyEditor}
              aria-expanded={editingEmergency}
            >
              <Settings2 size={14} aria-hidden="true" />
              <span>Emergency Fund</span>
            </button>
          </div>

          <div className="bp-waterfall-list">
            <div className="bp-wf-row">
              <div className="bp-wf-label">
                <span>Monthly Income</span>
                {plan.unpostedRecurringIncome > 0 && (
                  <small className="bp-wf-note tabular-nums">
                    {fmt(plan.postedIncome)} posted + {fmt(plan.unpostedRecurringIncome)} expected
                  </small>
                )}
              </div>
              <span className="bp-wf-val is-income tabular-nums">{fmt(plan.plannedIncome)}</span>
            </div>

            <div className="bp-wf-row">
              <div className="bp-wf-label">
                <span>- Essential Commitments</span>
                <small className="bp-wf-note tabular-nums">
                  Bills, loans, variable caps & essential spend
                </small>
              </div>
              <span className="bp-wf-val is-deduct tabular-nums">
                -{fmt(plan.committedEssentials)}
              </span>
            </div>

            <div className="bp-wf-row">
              <div className="bp-wf-label">
                <span>- Sinking Funds</span>
                <small className="bp-wf-note">Monthly set-aside for upcoming targets</small>
              </div>
              <span className="bp-wf-val is-deduct tabular-nums">
                -{fmt(plan.sinkingFundMonthly)}
              </span>
            </div>

            <div className="bp-wf-row is-subtotal">
              <span className="bp-wf-label">= Money Left to Allocate</span>
              <span className="bp-wf-val tabular-nums">{fmt(plan.moneyLeftToAllocate)}</span>
            </div>

            <div className="bp-wf-row">
              <div className="bp-wf-label">
                <span>
                  - Emergency Fund (
                  {budgetSettings?.emergency_mode === 'fixed'
                    ? 'Fixed'
                    : `${Number(budgetSettings?.emergency_value ?? 20)}%`}
                  )
                </span>
                {emergencyTarget > 0 && (
                  <small className="bp-wf-note tabular-nums">
                    Saved {fmt(emergencyBalance)} of {fmt(emergencyTarget)} ({emergencyPctProgress}%)
                  </small>
                )}
              </div>
              <span className="bp-wf-val is-violet tabular-nums">
                -{fmt(plan.emergencyAllocation)}
              </span>
            </div>

            <div className="bp-wf-row">
              <div className="bp-wf-label">
                <span>= Wants Allowance</span>
                {(plan.totalSpilloverToWants > 0 || plan.totalVariableBillOverages > 0) && (
                  <small className="bp-wf-note tabular-nums">
                    {plan.totalSpilloverToWants > 0
                      ? `+${fmt(plan.totalSpilloverToWants)} bill savings`
                      : ''}
                    {plan.totalSpilloverToWants > 0 && plan.totalVariableBillOverages > 0
                      ? ' · '
                      : ''}
                    {plan.totalVariableBillOverages > 0
                      ? `-${fmt(plan.totalVariableBillOverages)} variable overage`
                      : ''}
                  </small>
                )}
              </div>
              <span className="bp-wf-val tabular-nums">{fmt(plan.wantsAllowance)}</span>
            </div>

            <div className="bp-wf-row">
              <div className="bp-wf-label">
                <span>- Non-Essential Recurring & Wants Spent</span>
                <small className="bp-wf-note tabular-nums">
                  {fmt(plan.nonEssentialRecurringCommitted)} scheduled +{' '}
                  {fmt(plan.postedNonEssentialExpenses)} spent
                </small>
              </div>
              <span className="bp-wf-val is-deduct tabular-nums">
                -{fmt(plan.wantsCommittedAndSpent)}
              </span>
            </div>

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
                <h3>Emergency Fund Settings</h3>
                <button
                  type="button"
                  className="bp-icon-close"
                  onClick={() => setEditingEmergency(false)}
                  aria-label="Close emergency settings"
                >
                  <X size={15} />
                </button>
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
                <label className="bp-field">
                  <span>
                    {emergencyDraft.emergency_mode === 'percent'
                      ? 'Allocation (%)'
                      : 'Monthly Amount (₱)'}
                  </span>
                  <input
                    type="number"
                    min="0"
                    step={emergencyDraft.emergency_mode === 'percent' ? '1' : '0.01'}
                    max={emergencyDraft.emergency_mode === 'percent' ? '100' : undefined}
                    value={emergencyDraft.emergency_value}
                    onChange={(e) =>
                      setEmergencyDraft((prev) => ({ ...prev, emergency_value: e.target.value }))
                    }
                    required
                  />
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

      {/* Variable Bills + Sinking Funds + Flexible Monthly */}
      <div className="bp-bottom-grid">
        {/* Variable / Capped Bills */}
        {plan.variableBills.length > 0 && (
          <article className="surface-card bp-sub-card">
            <div className="bp-card-header">
              <div className="bp-card-title-group">
                <span className="bp-icon-badge bp-icon-badge--warning" aria-hidden="true">
                  <Gauge size={16} />
                </span>
                <div>
                  <h2 className="bp-card-title">Variable Bills</h2>
                  <p className="bp-card-sub">Monthly caps with instant overage tracking</p>
                </div>
              </div>
            </div>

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
          </article>
        )}

        {/* Sinking Funds */}
        <article className="surface-card bp-sub-card">
          <div className="bp-card-header">
            <div className="bp-card-title-group">
              <span className="bp-icon-badge bp-icon-badge--emerald" aria-hidden="true">
                <PiggyBank size={16} />
              </span>
              <div>
                <h2 className="bp-card-title">Sinking Funds</h2>
                <p className="bp-card-sub tabular-nums">
                  {fmt(plan.sinkingFundMonthly)} / month reserved
                </p>
              </div>
            </div>
            <button type="button" className="bp-btn-ghost" onClick={handleOpenAddFund}>
              <Plus size={14} aria-hidden="true" />
              <span>Add Fund</span>
            </button>
          </div>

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
                  <span>Target Date</span>
                  <input
                    type="date"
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

                <label className="bp-field bp-field-full">
                  <span>Monthly Override (₱, optional)</span>
                  <input
                    type="number"
                    min="0"
                    step="0.01"
                    placeholder="Leave blank to auto-divide across remaining months"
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
              No sinking funds yet. Add upcoming annual or semi-annual goals like Insurance or Car
              PMS to reserve a steady monthly amount.
            </p>
          ) : (
            <div className="bp-list">
              {plan.sinkingFundContributions.map(({ fund, monthsRemaining, monthlySetAside }) => {
                const target = Math.max(1, Number(fund.target_amount) || 1);
                const saved = Math.max(0, Number(fund.saved_amount) || 0);
                const pct = Math.min(100, Math.round((saved / target) * 100));
                const isTopUpOpen = topUpFundId === fund.id;

                return (
                  <div key={fund.id} className="bp-item-well">
                    <div className="bp-item-top">
                      <div className="bp-item-title-wrap">
                        <span className="bp-item-title">{fund.name}</span>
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
        </article>

        {/* Flexible Monthly ("Due This Month") */}
        {plan.flexiblePendingItems.length > 0 && (
          <article className="surface-card bp-sub-card">
            <div className="bp-card-header">
              <div className="bp-card-title-group">
                <span className="bp-icon-badge bp-icon-badge--violet" aria-hidden="true">
                  <CalendarCheck2 size={16} />
                </span>
                <div>
                  <h2 className="bp-card-title">Due This Month</h2>
                  <p className="bp-card-sub">Flexible monthly rules (1-tap log)</p>
                </div>
              </div>
            </div>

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
                          disabled={saving}
                        >
                          <Check size={14} aria-hidden="true" />
                          <span>Confirm</span>
                        </button>
                        <button
                          type="button"
                          className="bp-btn-secondary"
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
          </article>
        )}
      </div>
    </section>
  );
}
