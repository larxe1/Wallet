import React, { useState, useEffect, useId, useMemo } from 'react';
import { format, subDays } from 'date-fns';
import { motion, AnimatePresence } from 'motion/react';
import { X, Calculator, CalendarClock } from 'lucide-react';
import { formatDate } from '../utils/format';
import {
  computeNextRecurringDate,
  computeNextScheduledAfter,
  todayLocalYmd,
} from '../utils/budgetMath';
import InlineCalculator from './InlineCalculator';
import './ExpenseForm.css';

const INCOME_ALLOC_OPTIONS = [
  { value: 'budget', label: 'Monthly Budget' },
  { value: 'wants', label: 'Wants' },
  { value: 'emergency', label: 'Emergency Fund' },
  { value: 'grocery', label: 'Grocery' },
  { value: 'utilities', label: 'Utilities / Bills' },
  { value: 'next_month', label: 'Next Month' },
  { value: 'exclude', label: 'Decide Later' },
];

const MarkRecurringPaidModal = ({
  isOpen,
  onClose,
  onConfirm,
  rule,
  occurrenceDate,
  paymentMethods = [],
}) => {
  const uid = useId();
  const titleId = `mark-rec-paid-title-${uid}`;
  const amountId = `mark-rec-amount-${uid}`;
  const dateId = `mark-rec-date-${uid}`;
  const methodId = `mark-rec-method-${uid}`;
  const allocId = `mark-rec-alloc-${uid}`;

  const [amount, setAmount] = useState('');
  const [paidDate, setPaidDate] = useState(todayLocalYmd());
  const [paymentMethodId, setPaymentMethodId] = useState('');
  const [budgetAllocation, setBudgetAllocation] = useState('budget');
  const [showCalc, setShowCalc] = useState(false);
  const [formError, setFormError] = useState('');
  const [submitting, setSubmitting] = useState(false);

  const isIncome = String(rule?.type || 'expense').toLowerCase() === 'income';

  const scheduledDueYmd = useMemo(() => {
    if (!rule) return null;
    if (occurrenceDate) return String(occurrenceDate).slice(0, 10);
    return computeNextRecurringDate(rule, todayLocalYmd());
  }, [rule, occurrenceDate]);

  const nextDeadlineYmd = useMemo(() => {
    if (!rule || !scheduledDueYmd) return null;
    return computeNextScheduledAfter(rule, scheduledDueYmd);
  }, [rule, scheduledDueYmd]);

  useEffect(() => {
    if (!isOpen || !rule) {
      setShowCalc(false);
      setFormError('');
      setSubmitting(false);
      return;
    }

    setAmount(rule.amount !== undefined && rule.amount !== null ? String(rule.amount) : '');
    setPaidDate(todayLocalYmd());
    setPaymentMethodId(rule.payment_method_id || paymentMethods[0]?.id || '');
    setBudgetAllocation('budget');
    setShowCalc(false);
    setFormError('');
    setSubmitting(false);
  }, [isOpen, rule, paymentMethods]);

  useEffect(() => {
    if (!isOpen) return undefined;
    const handleKeyDown = (e) => {
      if (e.key === 'Escape' && !submitting) {
        onClose();
      }
    };
    document.addEventListener('keydown', handleKeyDown);
    return () => document.removeEventListener('keydown', handleKeyDown);
  }, [isOpen, onClose, submitting]);

  const handleSubmit = async (e) => {
    e.preventDefault();
    const numericAmount = Number(amount);
    if (!Number.isFinite(numericAmount) || numericAmount <= 0) {
      setFormError('Payment amount must be greater than zero.');
      return;
    }

    setFormError('');
    setSubmitting(true);
    try {
      const res = await onConfirm({
        paidDate: paidDate || todayLocalYmd(),
        amount: numericAmount,
        paymentMethodId: isIncome ? undefined : paymentMethodId || null,
        occurrenceDate: scheduledDueYmd || paidDate || todayLocalYmd(),
        budgetAllocation: isIncome ? budgetAllocation : undefined,
      });
      if (res?.error) {
        setFormError(res.error);
      }
    } finally {
      setSubmitting(false);
    }
  };

  const todayStr = todayLocalYmd();
  const yesterdayStr = format(subDays(new Date(), 1), 'yyyy-MM-dd');
  const ruleLabel = rule?.description || rule?.categories?.name || (isIncome ? 'Recurring Income' : 'Recurring Expense');

  return (
    <AnimatePresence>
      {isOpen && rule && (
        <motion.div
          className="ww-modal-backdrop"
          onClick={(e) => {
            if (e.target === e.currentTarget && !submitting) onClose();
          }}
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          exit={{ opacity: 0 }}
          transition={{ duration: 0.18 }}
        >
          <motion.div
            role="dialog"
            aria-modal="true"
            aria-labelledby={titleId}
            className="ww-modal-panel"
            initial={{ opacity: 0, y: 14, scale: 0.97 }}
            animate={{ opacity: 1, y: 0, scale: 1 }}
            exit={{ opacity: 0, y: 10, scale: 0.97 }}
            transition={{ duration: 0.22, ease: [0.16, 1, 0.3, 1] }}
          >
            <div className="ww-modal-header">
              <h2 id={titleId}>{isIncome ? 'Mark Recurring Received' : 'Mark Recurring Paid'}</h2>
              <button
                type="button"
                className="ww-modal-close"
                onClick={onClose}
                disabled={submitting}
                aria-label="Close modal"
              >
                <X size={18} strokeWidth={2.2} aria-hidden="true" />
              </button>
            </div>

            <form onSubmit={handleSubmit} className="ww-expense-form">
              <div
                role="status"
                style={{
                  display: 'flex',
                  alignItems: 'flex-start',
                  gap: '10px',
                  padding: '12px 14px',
                  borderRadius: '14px',
                  background: 'rgba(40, 201, 145, 0.1)',
                  border: '1px solid rgba(40, 201, 145, 0.28)',
                  color: '#DDF9EE',
                  fontSize: '0.82rem',
                  lineHeight: 1.45,
                }}
              >
                <CalendarClock
                  size={17}
                  aria-hidden="true"
                  style={{ color: '#35D49A', flexShrink: 0, marginTop: '2px' }}
                />
                <div style={{ display: 'flex', flexDirection: 'column', gap: '3px' }}>
                  <strong style={{ color: '#F2F7F5', fontSize: '0.88rem' }}>{ruleLabel}</strong>
                  <span className="tabular-nums">
                    Paying for deadline:{' '}
                    <strong style={{ color: '#35D49A' }}>
                      {scheduledDueYmd ? formatDate(scheduledDueYmd, 'MMM d, yyyy') : 'Today'}
                    </strong>{' '}
                    • Next deadline stays:{' '}
                    <strong style={{ color: '#BCB0FF' }}>
                      {nextDeadlineYmd
                        ? formatDate(nextDeadlineYmd, 'MMM d, yyyy')
                        : 'Rule ends'}
                    </strong>
                  </span>
                </div>
              </div>

              <div className="ww-field">
                <label htmlFor={amountId}>Amount (PHP)</label>
                <div
                  className={`ww-amount-box ${isIncome ? '' : 'ww-amount-expense'}`}
                  style={
                    isIncome
                      ? { borderColor: 'rgba(40, 201, 145, 0.36)' }
                      : undefined
                  }
                >
                  <span className="ww-currency-symbol" aria-hidden="true">
                    ₱
                  </span>
                  <div className="amount-with-calc">
                    <input
                      id={amountId}
                      type="number"
                      step="0.01"
                      min="0.01"
                      value={amount}
                      onChange={(e) => setAmount(e.target.value)}
                      placeholder="0.00"
                      required
                      className={`ww-amount-input ${isIncome ? '' : 'ww-amount-input-expense'}`}
                      style={isIncome ? { color: '#28C991' } : undefined}
                      autoFocus
                    />
                    <button
                      type="button"
                      className={`calc-toggle-btn ${showCalc ? 'active' : ''}`}
                      onMouseDown={(e) => e.stopPropagation()}
                      onClick={() => setShowCalc((prev) => !prev)}
                      aria-label="Toggle inline calculator"
                      aria-expanded={showCalc}
                      title="Open calculator"
                    >
                      <Calculator size={16} strokeWidth={2.2} aria-hidden="true" />
                    </button>

                    <AnimatePresence>
                      {showCalc && (
                        <InlineCalculator
                          onResult={(val) => {
                            setAmount(val);
                            setShowCalc(false);
                          }}
                          onClose={() => setShowCalc(false)}
                        />
                      )}
                    </AnimatePresence>
                  </div>
                </div>
              </div>

              <div className="ww-form-row">
                <div className="ww-field">
                  <div className="ww-field-label-row">
                    <label htmlFor={dateId}>Paid Date</label>
                    <div className="ww-date-pills" role="group" aria-label="Quick date shortcuts">
                      <button
                        type="button"
                        className={`ww-date-pill ${paidDate === todayStr ? 'active' : ''}`}
                        onClick={() => setPaidDate(todayStr)}
                        aria-pressed={paidDate === todayStr}
                      >
                        Today
                      </button>
                      <button
                        type="button"
                        className={`ww-date-pill ${paidDate === yesterdayStr ? 'active' : ''}`}
                        onClick={() => setPaidDate(yesterdayStr)}
                        aria-pressed={paidDate === yesterdayStr}
                      >
                        Yesterday
                      </button>
                    </div>
                  </div>
                  <input
                    id={dateId}
                    type="date"
                    value={paidDate}
                    onChange={(e) => setPaidDate(e.target.value)}
                    required
                  />
                </div>

                {isIncome ? (
                  <div className="ww-field">
                    <label htmlFor={allocId}>Budget Allocation</label>
                    <select
                      id={allocId}
                      value={budgetAllocation}
                      onChange={(e) => setBudgetAllocation(e.target.value)}
                    >
                      {INCOME_ALLOC_OPTIONS.map((opt) => (
                        <option key={opt.value} value={opt.value}>
                          {opt.label}
                        </option>
                      ))}
                    </select>
                  </div>
                ) : (
                  <div className="ww-field">
                    <label htmlFor={methodId}>Payment Method</label>
                    <select
                      id={methodId}
                      value={paymentMethodId}
                      onChange={(e) => setPaymentMethodId(e.target.value)}
                    >
                      <option value="">Default / Unassigned</option>
                      {paymentMethods.map((pm) => (
                        <option key={pm.id} value={pm.id}>
                          {pm.label}
                        </option>
                      ))}
                    </select>
                  </div>
                )}
              </div>

              {formError && (
                <p className="ww-form-error" role="alert">
                  {formError}
                </p>
              )}

              <div className="ww-modal-actions">
                <button
                  type="button"
                  onClick={onClose}
                  className="ww-btn-cancel"
                  disabled={submitting}
                >
                  Cancel
                </button>
                <button type="submit" className="ww-btn-save" disabled={submitting}>
                  {submitting ? 'Saving...' : isIncome ? 'Confirm Received' : 'Confirm Paid'}
                </button>
              </div>
            </form>
          </motion.div>
        </motion.div>
      )}
    </AnimatePresence>
  );
};

export default MarkRecurringPaidModal;
