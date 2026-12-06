import React, { useEffect, useId, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  CalendarClock,
  CheckCircle2,
  ChevronDown,
  ChevronUp,
  CreditCard,
  Pencil,
  RotateCcw,
  Settings,
  X,
} from 'lucide-react';
import { formatCurrency, formatDate } from '../utils/format';
import {
  listCreditCardStatements,
  parseYmd,
  todayLocalYmd,
} from '../utils/budgetMath';
import './CreditCardStatementsModal.css';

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

export function formatStatementCoverage(coverageStartYmd, cutoffYmd) {
  const s = parseYmd(coverageStartYmd);
  const e = parseYmd(cutoffYmd);
  if (!s || !e) return '—';
  const sMon = SHORT_MONTHS[s.month - 1] || '';
  const eMon = SHORT_MONTHS[e.month - 1] || '';
  if (s.year === e.year) {
    if (s.month === e.month) {
      return `${sMon} ${s.day} – ${e.day}, ${e.year}`;
    }
    return `${sMon} ${s.day} – ${eMon} ${e.day}, ${e.year}`;
  }
  return `${sMon} ${s.day}, ${s.year} – ${eMon} ${e.day}, ${e.year}`;
}

export function getStatementBadgeMeta(stmt) {
  if (!stmt || !stmt.hasBillingCycle) {
    return { label: 'Unconfigured', tone: 'muted' };
  }
  if (stmt.status === 'paid' || stmt.isPaid) {
    return { label: 'Paid', tone: 'paid' };
  }
  if (stmt.status === 'overdue') {
    return { label: 'Overdue', tone: 'overdue' };
  }
  if (
    stmt.dueDateYmd &&
    stmt.daysUntilDue != null &&
    stmt.daysUntilDue >= 0 &&
    stmt.daysUntilDue <= 5
  ) {
    return { label: 'Due Soon', tone: 'due-soon' };
  }
  if (stmt.status === 'statement_closed') {
    return { label: 'Closed', tone: 'closed' };
  }
  return { label: 'Open Cycle', tone: 'open' };
}

export function pickSummaryStatementForCard({ card, expenses = [], todayYmd = todayLocalYmd() }) {
  const today = parseYmd(todayYmd) || parseYmd(todayLocalYmd());
  const statements = listCreditCardStatements({
    card,
    anchorYear: today.year,
    anchorMonth: today.month,
    expenses,
    todayYmd,
    monthsBack: 2,
    monthsForward: 1,
  });

  const overdue = statements.find((s) => s.status === 'overdue');
  if (overdue) return overdue;

  const closedUnpaid = [...statements]
    .reverse()
    .find((s) => s.status === 'statement_closed' && !s.isPaid);
  if (closedUnpaid) return closedUnpaid;

  const currentOpen = statements.find(
    (s) =>
      s.coverageStartYmd &&
      s.cutoffYmd &&
      todayYmd >= s.coverageStartYmd &&
      todayYmd <= s.cutoffYmd,
  );
  if (currentOpen) return currentOpen;

  const currentMonthKey = `${String(today.year).padStart(4, '0')}-${String(today.month).padStart(2, '0')}`;
  return statements.find((s) => s.statementKey === currentMonthKey) || statements[0] || null;
}

export default function CreditCardStatementsModal({
  isOpen,
  onClose,
  paymentMethods = [],
  initialCardId = null,
  allExpenses = [],
  categories = [],
  anchorYear,
  anchorMonth,
  isPrivacyMode = false,
  onUpdatePaymentMethod,
}) {
  const uid = useId();
  const titleId = `cc-stmt-title-${uid}`;

  const creditCards = useMemo(
    () =>
      (paymentMethods || []).filter(
        (pm) => String(pm?.type || '').toLowerCase() === 'credit',
      ),
    [paymentMethods],
  );

  const [selectedCardId, setSelectedCardId] = useState(initialCardId || '');
  const [editingKey, setEditingKey] = useState(null);
  const [draftDueDate, setDraftDueDate] = useState('');
  const [expandedKeys, setExpandedKeys] = useState(() => new Set());
  const [savingKey, setSavingKey] = useState(null);
  const [errorMsg, setErrorMsg] = useState('');

  useEffect(() => {
    if (!isOpen) {
      setEditingKey(null);
      setErrorMsg('');
      return;
    }
    if (initialCardId && creditCards.some((c) => c.id === initialCardId)) {
      setSelectedCardId(initialCardId);
    } else if (!selectedCardId || !creditCards.some((c) => c.id === selectedCardId)) {
      const firstConfigured = creditCards.find((c) => c.statement_cutoff_day != null);
      setSelectedCardId((firstConfigured || creditCards[0])?.id || '');
    }
  }, [isOpen, initialCardId, creditCards, selectedCardId]);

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

  const activeCard = useMemo(
    () => creditCards.find((c) => c.id === selectedCardId) || creditCards[0] || null,
    [creditCards, selectedCardId],
  );

  const categoryNameMap = useMemo(() => {
    const map = new Map();
    for (const c of categories || []) {
      if (c?.id) map.set(c.id, c.name || 'Expense');
    }
    return map;
  }, [categories]);

  const todayYmd = todayLocalYmd();
  const todayParsed = parseYmd(todayYmd);

  const statements = useMemo(() => {
    if (!activeCard || activeCard.statement_cutoff_day == null) return [];
    const list = listCreditCardStatements({
      card: activeCard,
      anchorYear: anchorYear ?? todayParsed.year,
      anchorMonth: anchorMonth ?? todayParsed.month,
      expenses: allExpenses || [],
      todayYmd,
      monthsBack: 3,
      monthsForward: 1,
    });
    return [...list].reverse();
  }, [activeCard, anchorYear, anchorMonth, todayParsed.year, todayParsed.month, allExpenses, todayYmd]);

  if (!isOpen) return null;

  const fmt = (val) => formatCurrency(val, { masked: isPrivacyMode });

  const getExistingOverrides = (card) =>
    card?.statement_due_overrides &&
    typeof card.statement_due_overrides === 'object' &&
    !Array.isArray(card.statement_due_overrides)
      ? card.statement_due_overrides
      : {};

  const handleStartEditDue = (stmt) => {
    setErrorMsg('');
    setEditingKey(stmt.statementKey);
    setDraftDueDate(stmt.dueDateYmd || stmt.cutoffYmd || todayYmd);
  };

  const handleSaveDueDate = async (stmt) => {
    if (!activeCard || !onUpdatePaymentMethod) return;
    if (!/^\d{4}-\d{2}-\d{2}$/.test(draftDueDate)) {
      setErrorMsg('Please select a valid due date.');
      return;
    }
    setSavingKey(stmt.statementKey);
    setErrorMsg('');
    const existing = getExistingOverrides(activeCard);
    const prevEntry = existing[stmt.statementKey] || {};
    const nextOverrides = {
      ...existing,
      [stmt.statementKey]: {
        ...prevEntry,
        due_date: draftDueDate,
        estimated: false,
      },
    };
    const res = await onUpdatePaymentMethod(activeCard.id, {
      statement_due_overrides: nextOverrides,
    });
    setSavingKey(null);
    if (res?.error) {
      setErrorMsg(res.error);
      return;
    }
    setEditingKey(null);
  };

  const handleClearDueOverride = async (stmt) => {
    if (!activeCard || !onUpdatePaymentMethod) return;
    setSavingKey(stmt.statementKey);
    setErrorMsg('');
    const existing = getExistingOverrides(activeCard);
    const prevEntry = existing[stmt.statementKey] || {};
    const nextOverrides = { ...existing };
    if (prevEntry.paid) {
      nextOverrides[stmt.statementKey] = { paid: true };
    } else {
      delete nextOverrides[stmt.statementKey];
    }
    const res = await onUpdatePaymentMethod(activeCard.id, {
      statement_due_overrides: nextOverrides,
    });
    setSavingKey(null);
    if (res?.error) {
      setErrorMsg(res.error);
      return;
    }
    setEditingKey(null);
  };

  const handleTogglePaid = async (stmt) => {
    if (!activeCard || !onUpdatePaymentMethod) return;
    setSavingKey(stmt.statementKey);
    setErrorMsg('');
    const existing = getExistingOverrides(activeCard);
    const prevEntry = existing[stmt.statementKey] || {};
    const nextPaid = !stmt.isPaid;
    const nextOverrides = { ...existing };

    if (!nextPaid && !prevEntry.due_date) {
      delete nextOverrides[stmt.statementKey];
    } else {
      nextOverrides[stmt.statementKey] = {
        ...prevEntry,
        paid: nextPaid,
      };
    }

    const res = await onUpdatePaymentMethod(activeCard.id, {
      statement_due_overrides: nextOverrides,
    });
    setSavingKey(null);
    if (res?.error) {
      setErrorMsg(res.error);
    }
  };

  const toggleExpanded = (key) => {
    setExpandedKeys((prev) => {
      const next = new Set(prev);
      if (next.has(key)) next.delete(key);
      else next.add(key);
      return next;
    });
  };

  const handleBackdropClick = (e) => {
    if (e.target === e.currentTarget) {
      onClose?.();
    }
  };

  return (
    <div className="ww-cc-backdrop" onClick={handleBackdropClick} role="presentation">
      <div
        className="ww-cc-panel"
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
      >
        <header className="ww-cc-header">
          <div className="ww-cc-title-wrap">
            <span className="ww-cc-badge-icon" aria-hidden="true">
              <CreditCard size={18} />
            </span>
            <div>
              <h2 id={titleId}>Credit Card Statements</h2>
              <p className="ww-cc-subtitle">
                Billing cycles, due dates, and itemized charges across cut-off windows
              </p>
            </div>
          </div>
          <button
            type="button"
            className="ww-cc-close"
            onClick={onClose}
            aria-label="Close credit card statements"
          >
            <X size={16} />
          </button>
        </header>

        {creditCards.length > 1 && (
          <div className="ww-cc-card-tabs" role="tablist" aria-label="Select credit card">
            {creditCards.map((card) => {
              const isSelected = activeCard?.id === card.id;
              return (
                <button
                  key={card.id}
                  type="button"
                  role="tab"
                  aria-selected={isSelected}
                  className={`ww-cc-card-tab ${isSelected ? 'active' : ''}`}
                  onClick={() => {
                    setSelectedCardId(card.id);
                    setEditingKey(null);
                    setErrorMsg('');
                  }}
                >
                  <span>{card.label}</span>
                  {card.statement_cutoff_day != null && (
                    <span className="ww-cc-tab-cutoff">Cut-off {card.statement_cutoff_day}</span>
                  )}
                </button>
              );
            })}
          </div>
        )}

        {errorMsg && (
          <div className="ww-cc-alert" role="alert">
            <span>{errorMsg}</span>
          </div>
        )}

        {!activeCard ? (
          <div className="ww-cc-empty">
            <p>No credit cards found in your payment methods.</p>
            <Link to="/settings" className="ww-cc-settings-link" onClick={onClose}>
              <Settings size={14} />
              <span>Add a Credit Card in Settings</span>
            </Link>
          </div>
        ) : activeCard.statement_cutoff_day == null ? (
          <div className="ww-cc-empty">
            <p>
              <strong>{activeCard.label}</strong> does not have a statement cut-off day yet.
              Configure its cut-off day to compute billing cycles and due dates.
            </p>
            <Link to="/settings" className="ww-cc-settings-link" onClick={onClose}>
              <Settings size={14} />
              <span>Configure in Settings</span>
            </Link>
          </div>
        ) : (
          <div className="ww-cc-list">
            {statements.map((stmt) => {
              const badge = getStatementBadgeMeta(stmt);
              const isEditingDue = editingKey === stmt.statementKey;
              const isExpanded = expandedKeys.has(stmt.statementKey);
              const isSaving = savingKey === stmt.statementKey;
              const hasDueOverride = Boolean(stmt.override?.due_date);

              return (
                <article
                  key={stmt.statementKey}
                  className={`ww-cc-stmt-card is-${badge.tone}`}
                >
                  <div className="ww-cc-stmt-top">
                    <div className="ww-cc-stmt-title-group">
                      <h3>{stmt.label}</h3>
                      <span className={`ww-cc-status-pill is-${badge.tone}`}>
                        {badge.label}
                      </span>
                    </div>

                    <div className="ww-cc-stmt-total-wrap">
                      <strong className="ww-cc-stmt-total tabular-nums">
                        {fmt(stmt.totalAmount)}
                      </strong>
                      <span className="ww-cc-stmt-tx-count">
                        {stmt.transactionCount}{' '}
                        {stmt.transactionCount === 1 ? 'charge' : 'charges'}
                      </span>
                    </div>
                  </div>

                  <div className="ww-cc-stmt-meta-grid">
                    <div className="ww-cc-meta-item">
                      <span className="ww-cc-meta-label">Coverage</span>
                      <span className="ww-cc-meta-val">
                        {formatStatementCoverage(stmt.coverageStartYmd, stmt.cutoffYmd)}
                      </span>
                    </div>

                    <div className="ww-cc-meta-item">
                      <span className="ww-cc-meta-label">Cut-Off Date</span>
                      <span className="ww-cc-meta-val">
                        {stmt.cutoffYmd ? formatDate(stmt.cutoffYmd, 'MMM d, yyyy') : '—'}
                      </span>
                    </div>

                    <div className="ww-cc-meta-item">
                      <span className="ww-cc-meta-label">Due Date</span>
                      <div className="ww-cc-due-val-row">
                        <span className="ww-cc-meta-val">
                          {stmt.dueDateYmd
                            ? formatDate(stmt.dueDateYmd, 'MMM d, yyyy')
                            : 'Not set'}
                        </span>
                        {stmt.dueDateYmd && stmt.isDueEstimated && (
                          <span className="ww-cc-est-pill" title="Estimated due date">
                            (est.)
                          </span>
                        )}
                        {stmt.dueDateYmd && !stmt.isDueEstimated && hasDueOverride && (
                          <span className="ww-cc-exact-pill" title="Confirmed bank due date">
                            Exact
                          </span>
                        )}
                      </div>
                    </div>
                  </div>

                  {isEditingDue && (
                    <div className="ww-cc-due-editor">
                      <label className="ww-cc-due-input-wrap">
                        <span>Bank Statement Due Date</span>
                        <input
                          type="date"
                          value={draftDueDate}
                          onChange={(e) => setDraftDueDate(e.target.value)}
                          disabled={isSaving}
                        />
                      </label>
                      <div className="ww-cc-due-editor-actions">
                        <button
                          type="button"
                          className="ww-cc-btn-primary"
                          onClick={() => handleSaveDueDate(stmt)}
                          disabled={isSaving}
                        >
                          {isSaving ? 'Saving...' : 'Save'}
                        </button>
                        {hasDueOverride && (
                          <button
                            type="button"
                            className="ww-cc-btn-ghost"
                            onClick={() => handleClearDueOverride(stmt)}
                            disabled={isSaving}
                          >
                            <RotateCcw size={13} aria-hidden="true" />
                            <span>Clear Override</span>
                          </button>
                        )}
                        <button
                          type="button"
                          className="ww-cc-btn-secondary"
                          onClick={() => setEditingKey(null)}
                          disabled={isSaving}
                        >
                          Cancel
                        </button>
                      </div>
                    </div>
                  )}

                  <div className="ww-cc-stmt-actions">
                    <div className="ww-cc-stmt-left-actions">
                      <button
                        type="button"
                        className="ww-cc-btn-ghost"
                        onClick={() =>
                          isEditingDue ? setEditingKey(null) : handleStartEditDue(stmt)
                        }
                        disabled={isSaving}
                      >
                        <Pencil size={13} aria-hidden="true" />
                        <span>{isEditingDue ? 'Close Editor' : 'Edit Due Date'}</span>
                      </button>

                      <button
                        type="button"
                        className={`ww-cc-paid-btn ${stmt.isPaid ? 'is-paid' : ''}`}
                        onClick={() => handleTogglePaid(stmt)}
                        disabled={isSaving}
                        aria-pressed={stmt.isPaid}
                      >
                        <CheckCircle2 size={14} aria-hidden="true" />
                        <span>{stmt.isPaid ? 'Paid' : 'Mark Paid'}</span>
                      </button>
                    </div>

                    {stmt.transactionCount > 0 ? (
                      <button
                        type="button"
                        className="ww-cc-expand-btn"
                        onClick={() => toggleExpanded(stmt.statementKey)}
                        aria-expanded={isExpanded}
                      >
                        <span>
                          {isExpanded
                            ? 'Hide Charges'
                            : `View ${stmt.transactionCount} ${stmt.transactionCount === 1 ? 'Charge' : 'Charges'}`}
                        </span>
                        {isExpanded ? <ChevronUp size={14} /> : <ChevronDown size={14} />}
                      </button>
                    ) : (
                      <span className="ww-cc-no-charges">
                        <CalendarClock size={13} aria-hidden="true" />
                        <span>No charges in cycle</span>
                      </span>
                    )}
                  </div>

                  {isExpanded && stmt.transactions.length > 0 && (
                    <ul className="ww-cc-tx-list">
                      {stmt.transactions.map((tx) => {
                        const catName =
                          tx.categories?.name ||
                          categoryNameMap.get(tx.category_id) ||
                          'Expense';
                        return (
                          <li key={tx.id || `${tx.expense_date}-${tx.description}`} className="ww-cc-tx-row">
                            <div className="ww-cc-tx-meta">
                              <span className="ww-cc-tx-desc">
                                {tx.description || catName}
                              </span>
                              <span className="ww-cc-tx-sub">
                                {formatDate(tx.expense_date, 'MMM d, yyyy')} · {catName}
                              </span>
                            </div>
                            <span className="ww-cc-tx-amt tabular-nums">
                              {fmt(tx.amount)}
                            </span>
                          </li>
                        );
                      })}
                    </ul>
                  )}
                </article>
              );
            })}
          </div>
        )}
      </div>
    </div>
  );
}
