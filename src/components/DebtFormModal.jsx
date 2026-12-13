import React, { useState, useEffect, useId } from 'react';
import { format, subDays } from 'date-fns';
import { motion, AnimatePresence } from 'motion/react';
import { X, Calculator, HandCoins, Wallet } from 'lucide-react';
import { parseLocalDate } from '../utils/format';
import { todayLocalYmd } from '../utils/budgetMath';
import InlineCalculator from './InlineCalculator';
import './ExpenseForm.css';
import '../pages/Debts.css';

const ALLOCATION_OPTIONS = [
  { value: 'exclude', label: 'Decide Later' },
  { value: 'budget', label: 'Monthly Budget' },
  { value: 'wants', label: 'Wants' },
  { value: 'grocery', label: 'Grocery' },
  { value: 'utilities', label: 'Utilities / Bills' },
  { value: 'emergency', label: 'Emergency Fund' },
  { value: 'sinking', label: 'Sinking Fund' },
  { value: 'next_month', label: 'Next Month' },
  { value: 'split', label: 'Split (50/50 or Custom)' },
];

const DebtFormModal = ({ isOpen, onClose, onSave, debt }) => {
  const uid = useId();
  const titleId = `debt-modal-title-${uid}`;
  const amountId = `debt-amount-${uid}`;
  const borrowerId = `debt-borrower-${uid}`;
  const descId = `debt-desc-${uid}`;
  const lentDateId = `debt-lent-date-${uid}`;
  const dueDateId = `debt-due-date-${uid}`;
  const allocId = `debt-default-alloc-${uid}`;

  const [borrowerName, setBorrowerName] = useState('');
  const [amount, setAmount] = useState('');
  const [description, setDescription] = useState('');
  const [lentDate, setLentDate] = useState(todayLocalYmd());
  const [dueDate, setDueDate] = useState('');
  const [defaultTrackAsIncome, setDefaultTrackAsIncome] = useState(false);
  const [defaultIncomeAllocation, setDefaultIncomeAllocation] = useState('exclude');
  const [showCalc, setShowCalc] = useState(false);
  const [formError, setFormError] = useState('');
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    if (!isOpen) {
      setShowCalc(false);
      setFormError('');
      setSubmitting(false);
      return;
    }

    if (debt) {
      setBorrowerName(debt.borrower_name || '');
      setAmount(debt.amount !== undefined && debt.amount !== null ? String(debt.amount) : '');
      setDescription(debt.description || '');
      setLentDate(
        debt.lent_date
          ? format(parseLocalDate(debt.lent_date), 'yyyy-MM-dd')
          : todayLocalYmd(),
      );
      setDueDate(
        debt.due_date ? format(parseLocalDate(debt.due_date), 'yyyy-MM-dd') : '',
      );
      setDefaultTrackAsIncome(Boolean(debt.default_track_as_income));
      setDefaultIncomeAllocation(debt.default_income_allocation || 'exclude');
    } else {
      setBorrowerName('');
      setAmount('');
      setDescription('');
      setLentDate(todayLocalYmd());
      setDueDate('');
      setDefaultTrackAsIncome(false);
      setDefaultIncomeAllocation('exclude');
    }
    setFormError('');
    setShowCalc(false);
    setSubmitting(false);
  }, [debt, isOpen]);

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
    const trimmedBorrower = borrowerName.trim();
    const numericAmount = Number(amount);

    if (!trimmedBorrower) {
      setFormError('Borrower name is required.');
      return;
    }
    if (!Number.isFinite(numericAmount) || numericAmount <= 0) {
      setFormError('Amount must be greater than zero.');
      return;
    }

    setFormError('');
    setSubmitting(true);
    try {
      const result = await onSave({
        borrower_name: trimmedBorrower,
        amount: numericAmount,
        description: description.trim() || null,
        lent_date: lentDate || todayLocalYmd(),
        due_date: dueDate || null,
        default_track_as_income: defaultTrackAsIncome,
        default_income_allocation: defaultTrackAsIncome ? defaultIncomeAllocation : 'exclude',
      });
      if (result?.error) {
        setFormError(result.error);
      }
    } finally {
      setSubmitting(false);
    }
  };

  const todayStr = todayLocalYmd();
  const yesterdayStr = format(subDays(new Date(), 1), 'yyyy-MM-dd');

  return (
    <AnimatePresence>
      {isOpen && (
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
            className="ww-modal-panel ww-debt-modal"
            initial={{ opacity: 0, y: 14, scale: 0.97 }}
            animate={{ opacity: 1, y: 0, scale: 1 }}
            exit={{ opacity: 0, y: 10, scale: 0.97 }}
            transition={{ duration: 0.22, ease: [0.16, 1, 0.3, 1] }}
          >
            <div className="ww-modal-header">
              <h2 id={titleId}>{debt ? 'Edit Debt' : 'Add Debt (Owed to Me)'}</h2>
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
              <div className="ww-field">
                <label htmlFor={amountId} className="ww-sr-only">
                  Amount (PHP)
                </label>
                <div className="ww-amount-box ww-amount-debt">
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
                      className="ww-amount-input ww-amount-input-debt"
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

              <div className="ww-field">
                <label htmlFor={borrowerId}>Borrower Name</label>
                <input
                  id={borrowerId}
                  type="text"
                  value={borrowerName}
                  onChange={(e) => setBorrowerName(e.target.value)}
                  placeholder="Who owes you?"
                  required
                />
              </div>

              <div className="ww-field">
                <label htmlFor={descId}>Description / Note (optional)</label>
                <input
                  id={descId}
                  type="text"
                  value={description}
                  onChange={(e) => setDescription(e.target.value)}
                  placeholder="e.g. Dinner split, Grab fare, short-term loan"
                />
              </div>

              <div className="ww-form-row">
                <div className="ww-field">
                  <div className="ww-field-label-row">
                    <label htmlFor={lentDateId}>Lent Date</label>
                    <div className="ww-date-pills" role="group" aria-label="Quick date shortcuts">
                      <button
                        type="button"
                        className={`ww-date-pill ${lentDate === todayStr ? 'active' : ''}`}
                        onClick={() => setLentDate(todayStr)}
                        aria-pressed={lentDate === todayStr}
                      >
                        Today
                      </button>
                      <button
                        type="button"
                        className={`ww-date-pill ${lentDate === yesterdayStr ? 'active' : ''}`}
                        onClick={() => setLentDate(yesterdayStr)}
                        aria-pressed={lentDate === yesterdayStr}
                      >
                        Yesterday
                      </button>
                    </div>
                  </div>
                  <input
                    id={lentDateId}
                    type="date"
                    value={lentDate}
                    onChange={(e) => setLentDate(e.target.value)}
                    required
                  />
                </div>

                <div className="ww-field">
                  <div className="ww-field-label-row">
                    <label htmlFor={dueDateId}>Due Date (optional)</label>
                    {dueDate && (
                      <button
                        type="button"
                        className="ww-date-pill"
                        onClick={() => setDueDate('')}
                      >
                        Clear
                      </button>
                    )}
                  </div>
                  <input
                    id={dueDateId}
                    type="date"
                    value={dueDate}
                    onChange={(e) => setDueDate(e.target.value)}
                  />
                </div>
              </div>

              <div className="ww-field">
                <label>When Paid Back (Default)</label>
                <div
                  className="ww-debt-mode-grid"
                  role="radiogroup"
                  aria-label="Default payback tracking mode"
                >
                  <button
                    type="button"
                    role="radio"
                    aria-checked={!defaultTrackAsIncome}
                    className={`ww-debt-mode-btn ${!defaultTrackAsIncome ? 'is-active' : ''}`}
                    onClick={() => setDefaultTrackAsIncome(false)}
                  >
                    <HandCoins size={15} aria-hidden="true" />
                    <span className="ww-debt-mode-copy">
                      <strong>Don&apos;t track in income (IOU only)</strong>
                      <small>Reimbursement only — keeps budget income unchanged</small>
                    </span>
                  </button>
                  <button
                    type="button"
                    role="radio"
                    aria-checked={defaultTrackAsIncome}
                    className={`ww-debt-mode-btn ${defaultTrackAsIncome ? 'is-active is-income' : ''}`}
                    onClick={() => setDefaultTrackAsIncome(true)}
                  >
                    <Wallet size={15} aria-hidden="true" />
                    <span className="ww-debt-mode-copy">
                      <strong>Count as Income</strong>
                      <small>Logs a repayment income entry when settled</small>
                    </span>
                  </button>
                </div>
              </div>

              {defaultTrackAsIncome && (
                <div className="ww-field">
                  <label htmlFor={allocId}>Default Income Allocation</label>
                  <select
                    id={allocId}
                    value={defaultIncomeAllocation}
                    onChange={(e) => setDefaultIncomeAllocation(e.target.value)}
                  >
                    {ALLOCATION_OPTIONS.map((opt) => (
                      <option key={opt.value} value={opt.value}>
                        {opt.label}
                      </option>
                    ))}
                  </select>
                </div>
              )}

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
                  {submitting ? 'Saving...' : debt ? 'Save Changes' : 'Save Debt'}
                </button>
              </div>
            </form>
          </motion.div>
        </motion.div>
      )}
    </AnimatePresence>
  );
};

export default DebtFormModal;
