import React, { useEffect, useId, useMemo, useState } from 'react';
import {
  AlertTriangle,
  ChevronDown,
  ChevronRight,
  LineChart,
  ShieldCheck,
  Sparkles,
  X,
} from 'lucide-react';
import { formatCurrency } from '../utils/format';
import { computeBudgetForecast, DEFAULT_BUDGET_SETTINGS } from '../utils/budgetMath';
import './BudgetForecastModal.css';

const HORIZONS = [
  { count: 1, label: 'Next Month' },
  { count: 3, label: '3 Mo' },
  { count: 6, label: '6 Mo' },
  { count: 12, label: '12 Mo' },
];

function getItemLabel(item, fallback = 'Item') {
  if (!item) return fallback;
  return item.label || item.name || item.description || fallback;
}

function getItemAmount(item) {
  if (!item) return 0;
  return Number(item.amount ?? item.monthlySetAside ?? 0) || 0;
}

export default function BudgetForecastModal({
  isOpen,
  onClose,
  plan,
  budgetSettings = DEFAULT_BUDGET_SETTINGS,
  sinkingFunds = [],
  recurring = [],
  allIncome = [],
  allExpenses = [],
  bucketTransfers = [],
  isPrivacyMode = false,
}) {
  const uid = useId();
  const titleId = `bf-modal-title-${uid}`;

  const [monthsCount, setMonthsCount] = useState(1);
  const [expandedMonths, setExpandedMonths] = useState({});
  const [expandedRows, setExpandedRows] = useState({});

  useEffect(() => {
    if (isOpen) {
      setMonthsCount(1);
      setExpandedMonths({});
      setExpandedRows({});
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

  const { startYear, startMonth, currentYear, currentMonth } = useMemo(() => {
    const now = new Date();
    const curY = now.getFullYear();
    const curM = now.getMonth() + 1;
    const baseY = Number(plan?.year) || curY;
    const baseM = Number(plan?.month) || curM;
    const nextM = baseM === 12 ? 1 : baseM + 1;
    const nextY = baseM === 12 ? baseY + 1 : baseY;
    return {
      startYear: nextY,
      startMonth: nextM,
      currentYear: curY,
      currentMonth: curM,
    };
  }, [plan?.year, plan?.month]);

  const forecast = useMemo(() => {
    if (!isOpen) return null;
    return computeBudgetForecast({
      startYear,
      startMonth,
      monthsCount,
      currentYear,
      currentMonth,
      recurring,
      budgetSettings: budgetSettings || DEFAULT_BUDGET_SETTINGS,
      sinkingFunds,
      allIncome,
      allExpenses,
      bucketTransfers,
      startingEfBalance: null,
      visibleWalletIds: null,
    });
  }, [
    isOpen,
    startYear,
    startMonth,
    monthsCount,
    currentYear,
    currentMonth,
    recurring,
    budgetSettings,
    sinkingFunds,
    allIncome,
    allExpenses,
    bucketTransfers,
  ]);

  if (!isOpen || !forecast) return null;

  const fmt = (val) => formatCurrency(val, { masked: isPrivacyMode });
  const fmtSigned = (val) => {
    const n = Number(val) || 0;
    return n < 0 ? `-${fmt(Math.abs(n))}` : fmt(n);
  };

  const toggleMonth = (monthKey) => {
    setExpandedMonths((prev) => ({
      ...prev,
      [monthKey]: !prev[monthKey],
    }));
  };

  const toggleRowItems = (rowKey) => {
    setExpandedRows((prev) => ({
      ...prev,
      [rowKey]: !prev[rowKey],
    }));
  };

  const handleBackdropClick = (e) => {
    if (e.target === e.currentTarget) {
      onClose?.();
    }
  };

  const renderExpandableRow = ({
    rowKey,
    label,
    value,
    valueClass = '',
    items = [],
    isNegativeItems = false,
  }) => {
    const list = Array.isArray(items) ? items : [];
    const hasItems = list.length > 0;
    const isRowOpen = Boolean(expandedRows[rowKey]);

    return (
      <div key={rowKey} className="ww-bf-wf-group">
        {hasItems ? (
          <button
            type="button"
            className="ww-bf-wf-row ww-bf-wf-row--interactive"
            onClick={() => toggleRowItems(rowKey)}
            aria-expanded={isRowOpen}
          >
            <span className="ww-bf-wf-label">
              {isRowOpen ? (
                <ChevronDown size={14} className="ww-bf-chevron" aria-hidden="true" />
              ) : (
                <ChevronRight size={14} className="ww-bf-chevron" aria-hidden="true" />
              )}
              <span>{label}</span>
              <span className="ww-bf-count-pill">{list.length}</span>
            </span>
            <span className={`ww-bf-wf-val tabular-nums ${valueClass}`}>{value}</span>
          </button>
        ) : (
          <div className="ww-bf-wf-row">
            <span className="ww-bf-wf-label">
              <span className="ww-bf-chevron-spacer" aria-hidden="true" />
              <span>{label}</span>
            </span>
            <span className={`ww-bf-wf-val tabular-nums ${valueClass}`}>{value}</span>
          </div>
        )}

        {hasItems && isRowOpen && (
          <ul className="ww-bf-sublist">
            {list.map((item, idx) => {
              const rawAmt = getItemAmount(item);
              const displayAmt = isNegativeItems ? `-${fmt(Math.abs(rawAmt))}` : fmt(rawAmt);
              return (
                <li key={`${rowKey}-${idx}`} className="ww-bf-subitem">
                  <span className="ww-bf-subitem-name">{getItemLabel(item)}</span>
                  <span className="ww-bf-subitem-amt tabular-nums">{displayAmt}</span>
                </li>
              );
            })}
          </ul>
        )}
      </div>
    );
  };

  return (
    <div className="ww-bf-backdrop" onClick={handleBackdropClick} role="presentation">
      <div
        className="ww-bf-panel"
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
      >
        <header className="ww-bf-header">
          <div className="ww-bf-title-wrap">
            <span className="ww-bf-badge-icon" aria-hidden="true">
              <LineChart size={18} />
            </span>
            <div>
              <h2 id={titleId}>Budget Forecast</h2>
              <p className="ww-bf-subtitle">
                Clean forward projection based on your recurring plan &amp; sinking funds
              </p>
            </div>
          </div>
          <button
            type="button"
            className="ww-bf-close"
            onClick={onClose}
            aria-label="Close budget forecast"
          >
            <X size={16} />
          </button>
        </header>

        <div className="ww-bf-controls-row">
          <div className="ww-bf-segmented" role="group" aria-label="Forecast horizon">
            {HORIZONS.map((h) => {
              const active = monthsCount === h.count;
              return (
                <button
                  key={h.count}
                  type="button"
                  className={`ww-bf-seg-btn ${active ? 'is-active' : ''}`}
                  aria-pressed={active}
                  onClick={() => {
                    setMonthsCount(h.count);
                    setExpandedMonths({});
                    setExpandedRows({});
                  }}
                >
                  {h.label}
                </button>
              );
            })}
          </div>
        </div>

        <div className="ww-bf-baseline-banner" role="note">
          <Sparkles size={14} aria-hidden="true" />
          <span>
            Baseline template · Excludes overages, prior-month sweeps, windfalls &amp; one-off
            spending
          </span>
        </div>

        {monthsCount > 1 && (
          <div className="ww-bf-summary-strip" aria-label="Forecast summary">
            <div className="ww-bf-summary-card">
              <span className="ww-bf-summary-label">Avg Wants / Mo</span>
              <strong
                className={`ww-bf-summary-val tabular-nums ${
                  forecast.averageWantsAllowance < 0 ? 'is-danger' : 'is-emerald'
                }`}
              >
                {fmtSigned(forecast.averageWantsAllowance)}
              </strong>
            </div>

            <div className="ww-bf-summary-card">
              <span className="ww-bf-summary-label">Lowest Wants Month</span>
              <strong
                className={`ww-bf-summary-val tabular-nums ${
                  (forecast.lowestWantsMonth?.wantsAllowance ?? 0) < 0 ? 'is-danger' : ''
                }`}
              >
                {forecast.lowestWantsMonth
                  ? `${forecast.lowestWantsMonth.label} · ${fmtSigned(
                      forecast.lowestWantsMonth.wantsAllowance,
                    )}`
                  : '—'}
              </strong>
            </div>

            <div className="ww-bf-summary-card">
              <span className="ww-bf-summary-label">Ending Projected EF</span>
              <strong className="ww-bf-summary-val is-violet tabular-nums">
                {fmt(forecast.endingProjectedEfBalance)}
              </strong>
            </div>

            <div className="ww-bf-summary-card">
              <span className="ww-bf-summary-label">Deficit Months</span>
              <strong
                className={`ww-bf-summary-val tabular-nums ${
                  forecast.deficitMonthCount > 0 ? 'is-danger' : 'is-emerald'
                }`}
              >
                {forecast.deficitMonthCount} of {forecast.months.length}
              </strong>
            </div>
          </div>
        )}

        <div className="ww-bf-months-list">
          {forecast.months.map((m) => {
            const monthKey = `${m.year}-${String(m.month).padStart(2, '0')}`;
            const isExpanded = monthsCount === 1 || Boolean(expandedMonths[monthKey]);

            return (
              <article
                key={monthKey}
                className={`ww-bf-month-card ${m.isDeficit ? 'is-deficit' : ''} ${
                  isExpanded ? 'is-expanded' : ''
                }`}
              >
                <button
                  type="button"
                  className="ww-bf-month-head"
                  onClick={() => monthsCount > 1 && toggleMonth(monthKey)}
                  aria-expanded={isExpanded}
                  disabled={monthsCount === 1}
                >
                  <div className="ww-bf-month-title-wrap">
                    {monthsCount > 1 && (
                      <span className="ww-bf-month-chevron" aria-hidden="true">
                        {isExpanded ? <ChevronDown size={15} /> : <ChevronRight size={15} />}
                      </span>
                    )}
                    <div>
                      <h3 className="ww-bf-month-title">{m.label}</h3>
                      <span className="ww-bf-month-sub tabular-nums">
                        Income {fmt(m.recurringIncome)} · EF {fmt(m.projectedEfBalance)}
                      </span>
                    </div>
                  </div>

                  <div className="ww-bf-month-head-right">
                    {m.isDeficit && (
                      <span className="ww-bf-deficit-badge">
                        <AlertTriangle size={12} aria-hidden="true" />
                        <span>Deficit</span>
                      </span>
                    )}
                    <div className="ww-bf-month-wants-pill">
                      <span className="ww-bf-month-wants-label">Wants</span>
                      <strong
                        className={`tabular-nums ${
                          m.isDeficit || m.wantsAllowance < 0 ? 'is-danger' : 'is-emerald'
                        }`}
                      >
                        {fmtSigned(m.wantsAllowance)}
                      </strong>
                    </div>
                  </div>
                </button>

                {isExpanded && (
                  <div className="ww-bf-month-body">
                    <div className="ww-bf-waterfall">
                      {renderExpandableRow({
                        rowKey: `${monthKey}-income`,
                        label: 'Recurring Income',
                        value: fmt(m.recurringIncome),
                        valueClass: 'is-income',
                        items: m.incomeItems,
                      })}

                      {renderExpandableRow({
                        rowKey: `${monthKey}-essentials`,
                        label: '- Essential Commitments',
                        value: `-${fmt(m.essentialCommitments)}`,
                        valueClass: 'is-deduct',
                        items: m.essentialItems,
                        isNegativeItems: true,
                      })}

                      {renderExpandableRow({
                        rowKey: `${monthKey}-sinking`,
                        label: '- Sinking Funds',
                        value: `-${fmt(m.sinkingFundMonthly)}`,
                        valueClass: 'is-deduct',
                        items: m.sinkingItems,
                        isNegativeItems: true,
                      })}

                      <div className="ww-bf-wf-row">
                        <span className="ww-bf-wf-label">
                          <span className="ww-bf-chevron-spacer" aria-hidden="true" />
                          <span>- Grocery Budget</span>
                        </span>
                        <span className="ww-bf-wf-val is-deduct tabular-nums">
                          -{fmt(m.groceryBudget)}
                        </span>
                      </div>

                      {Number(m.utilitiesBudget) > 0 && (
                        <div className="ww-bf-wf-row">
                          <span className="ww-bf-wf-label">
                            <span className="ww-bf-chevron-spacer" aria-hidden="true" />
                            <span>- Utilities Budget</span>
                          </span>
                          <span className="ww-bf-wf-val is-deduct tabular-nums">
                            -{fmt(m.utilitiesBudget)}
                          </span>
                        </div>
                      )}

                      <div className="ww-bf-wf-row is-subtotal">
                        <span className="ww-bf-wf-label">= Left to Allocate</span>
                        <span className="ww-bf-wf-val tabular-nums">
                          {fmtSigned(m.leftToAllocate)}
                        </span>
                      </div>

                      <div className="ww-bf-wf-row">
                        <span className="ww-bf-wf-label">
                          <span className="ww-bf-chevron-spacer" aria-hidden="true" />
                          <span>- Emergency Fund</span>
                        </span>
                        <span className="ww-bf-wf-val is-violet tabular-nums">
                          -{fmt(m.emergencyAllocation)}
                        </span>
                      </div>

                      {renderExpandableRow({
                        rowKey: `${monthKey}-wants-rec`,
                        label: '- Recurring Wants',
                        value: `-${fmt(m.nonEssentialRecurring)}`,
                        valueClass: 'is-deduct',
                        items: m.wantsRecurringItems,
                        isNegativeItems: true,
                      })}

                      <div className="ww-bf-wf-row is-total">
                        <span className="ww-bf-wf-label">= Baseline Wants Allowance</span>
                        <span
                          className={`ww-bf-wf-val tabular-nums ${
                            m.isDeficit || m.wantsAllowance < 0 ? 'is-danger' : 'is-emerald'
                          }`}
                        >
                          {fmtSigned(m.wantsAllowance)}
                        </span>
                      </div>
                    </div>

                    <div className="ww-bf-kpis">
                      <div className="ww-bf-kpi">
                        <span>Safe / Day</span>
                        <strong
                          className={`tabular-nums ${m.wantsPerDay < 0 ? 'is-danger' : ''}`}
                        >
                          {fmtSigned(m.wantsPerDay)}
                        </strong>
                      </div>
                      <div className="ww-bf-kpi">
                        <span>Safe / Week</span>
                        <strong
                          className={`tabular-nums ${m.wantsPerWeek < 0 ? 'is-danger' : ''}`}
                        >
                          {fmtSigned(m.wantsPerWeek)}
                        </strong>
                      </div>
                      <div className="ww-bf-kpi">
                        <span className="ww-bf-kpi-ef-label">
                          <ShieldCheck size={12} aria-hidden="true" />
                          <span>Projected EF Balance</span>
                        </span>
                        <strong className="is-violet tabular-nums">
                          {fmt(m.projectedEfBalance)}
                        </strong>
                      </div>
                    </div>
                  </div>
                )}
              </article>
            );
          })}
        </div>
      </div>
    </div>
  );
}
