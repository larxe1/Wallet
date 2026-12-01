import React, { useState, useEffect, useId } from 'react';
import { format } from 'date-fns';
import { motion, AnimatePresence } from 'motion/react';
import { X, Calculator, AlertTriangle } from 'lucide-react';
import { parseLocalDate } from '../utils/format';
import { resolveIncomeAllocation } from '../utils/budgetMath';
import { getPrimaryWalletId } from '../utils/ledgerStart';
import InlineCalculator from './InlineCalculator';
import './IncomeForm.css';

const ALLOCATION_OPTIONS = [
  { id: 'exclude', label: 'Cash Only' },
  { id: 'budget', label: 'Monthly Budget' },
  { id: 'wants', label: 'Wants' },
  { id: 'emergency', label: 'Emergency Fund' },
  { id: 'sinking', label: 'Sinking Fund' },
];

const IncomeForm = ({
  isOpen,
  onClose,
  onSave,
  income,
  wallets = [],
  sinkingFunds = [],
  defaultDate,
}) => {
  const uid = useId();
  const titleId = `income-modal-title-${uid}`;
  const amountId = `income-amount-${uid}`;
  const descId = `income-desc-${uid}`;
  const dateFieldId = `income-date-${uid}`;
  const allocFieldId = `income-alloc-${uid}`;
  const sinkingFieldId = `income-sinking-${uid}`;

  const [amount, setAmount] = useState('');
  const [description, setDescription] = useState('');
  const [walletId, setWalletId] = useState('');
  const [walletError, setWalletError] = useState('');
  const [date, setDate] = useState(format(new Date(), 'yyyy-MM-dd'));
  const [budgetAllocation, setBudgetAllocation] = useState('exclude');
  const [sinkingFundId, setSinkingFundId] = useState('');
  const [showCalc, setShowCalc] = useState(false);

  const activeSinkingFunds = (sinkingFunds || []).filter((f) => f.is_active !== false);

  useEffect(() => {
    if (!isOpen) {
      setShowCalc(false);
      setWalletError('');
      return;
    }

    if (income) {
      setAmount(income.amount !== undefined && income.amount !== null ? String(income.amount) : '');
      setDescription(income.description || '');
      setWalletId(income.wallet_id || '');
      const rawDate = income.income_date || income.date;
      setDate(rawDate ? format(parseLocalDate(rawDate), 'yyyy-MM-dd') : format(new Date(), 'yyyy-MM-dd'));
      const alloc = resolveIncomeAllocation(income);
      setBudgetAllocation(alloc);
      setSinkingFundId(
        income.sinking_fund_id || (alloc === 'sinking' && activeSinkingFunds[0]?.id) || '',
      );
    } else {
      setAmount('');
      setDescription('');
      setWalletId(getPrimaryWalletId(wallets) || '');
      setDate(defaultDate ? format(parseLocalDate(defaultDate), 'yyyy-MM-dd') : format(new Date(), 'yyyy-MM-dd'));
      setBudgetAllocation('exclude');
      setSinkingFundId(activeSinkingFunds[0]?.id || '');
    }
    setWalletError('');
    setShowCalc(false);
  }, [income, wallets, sinkingFunds, defaultDate, isOpen]);

  useEffect(() => {
    if (!isOpen) return;
    const handleKeyDown = (e) => {
      if (e.key === 'Escape') {
        onClose();
      }
    };
    document.addEventListener('keydown', handleKeyDown);
    return () => document.removeEventListener('keydown', handleKeyDown);
  }, [isOpen, onClose]);

  const handleSubmit = (e) => {
    e.preventDefault();
    const numericAmount = Number(amount);
    if (!numericAmount || numericAmount <= 0) return;

    const resolvedWalletId = income ? income.wallet_id : (walletId || getPrimaryWalletId(wallets));
    if (!resolvedWalletId) {
      setWalletError('No active wallet is available. Please refresh and try again.');
      return;
    }
    if (budgetAllocation === 'sinking' && !sinkingFundId) {
      setWalletError('Select a sinking fund for this deposit, or choose another destination.');
      return;
    }
    setWalletError('');

    onSave({
      amount: numericAmount,
      description,
      wallet_id: resolvedWalletId,
      income_date: date,
      budget_allocation: budgetAllocation,
      sinking_fund_id: budgetAllocation === 'sinking' ? sinkingFundId || null : null,
    });
  };

  const handleOverlayClick = (e) => {
    if (e.target === e.currentTarget) {
      onClose();
    }
  };

  const isArchivedDate = Boolean(date && date < '2026-12-01');

  return (
    <AnimatePresence>
      {isOpen && (
        <motion.div
          className="ww-inc-backdrop"
          onClick={handleOverlayClick}
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          exit={{ opacity: 0 }}
          transition={{ duration: 0.18 }}
        >
          <motion.div
            role="dialog"
            aria-modal="true"
            aria-labelledby={titleId}
            className="ww-inc-panel"
            initial={{ opacity: 0, y: 14, scale: 0.97 }}
            animate={{ opacity: 1, y: 0, scale: 1 }}
            exit={{ opacity: 0, y: 10, scale: 0.97 }}
            transition={{ duration: 0.22, ease: [0.16, 1, 0.3, 1] }}
          >
            <div className="ww-inc-header">
              <h2 id={titleId}>{income ? 'Edit Income' : 'Add Income'}</h2>
              <button
                type="button"
                className="ww-inc-close"
                onClick={onClose}
                aria-label="Close modal"
              >
                <X size={18} strokeWidth={2.2} aria-hidden="true" />
              </button>
            </div>

            <form onSubmit={handleSubmit} className="ww-inc-form">
              <div className="ww-inc-field">
                <label htmlFor={amountId} className="ww-inc-sr-only">Amount (PHP)</label>
                <div className="ww-inc-amount-box">
                  <span className="ww-inc-currency" aria-hidden="true">₱</span>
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
                      className="ww-inc-amount-input"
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

              <div className="ww-inc-field">
                <label htmlFor={descId}>Description</label>
                <input
                  id={descId}
                  type="text"
                  value={description}
                  onChange={(e) => setDescription(e.target.value)}
                  placeholder="e.g. Salary, Freelance, Bonus"
                />
              </div>

              <div className="ww-inc-field">
                <label htmlFor={dateFieldId}>Date</label>
                <input
                  id={dateFieldId}
                  type="date"
                  value={date}
                  onChange={(e) => setDate(e.target.value)}
                  required
                />
              </div>

              <div className="ww-inc-field">
                <label htmlFor={allocFieldId}>Where does this go?</label>
                <div id={allocFieldId} className="ww-inc-alloc-chips" role="group" aria-label="Income destination">
                  {ALLOCATION_OPTIONS.map((opt) => (
                    <button
                      key={opt.id}
                      type="button"
                      className={`ww-inc-alloc-chip ${budgetAllocation === opt.id ? 'active' : ''}`}
                      onClick={() => {
                        setBudgetAllocation(opt.id);
                        if (opt.id === 'sinking' && !sinkingFundId && activeSinkingFunds[0]?.id) {
                          setSinkingFundId(activeSinkingFunds[0].id);
                        }
                      }}
                    >
                      {opt.label}
                    </button>
                  ))}
                </div>
              </div>

              {budgetAllocation === 'sinking' && (
                <div className="ww-inc-field">
                  <label htmlFor={sinkingFieldId}>Target Sinking Fund</label>
                  <select
                    id={sinkingFieldId}
                    value={sinkingFundId}
                    onChange={(e) => setSinkingFundId(e.target.value)}
                    required
                  >
                    <option value="">Select a sinking fund...</option>
                    {activeSinkingFunds.map((sf) => (
                      <option key={sf.id} value={sf.id}>
                        {sf.name}
                      </option>
                    ))}
                  </select>
                </div>
              )}

              {isArchivedDate && (
                <div className="ww-inc-date-warning" role="status">
                  <AlertTriangle size={15} aria-hidden="true" />
                  <span>
                    Dates before December 1, 2026 are in the archived period and won&apos;t show in
                    current month ledgers.
                  </span>
                </div>
              )}

              {walletError && (
                <p className="ww-inc-error" role="alert">
                  {walletError}
                </p>
              )}

              <div className="ww-inc-actions">
                <button type="button" onClick={onClose} className="ww-inc-cancel">
                  Cancel
                </button>
                <button type="submit" className="ww-inc-save">
                  {income ? 'Save Changes' : 'Save Income'}
                </button>
              </div>
            </form>
          </motion.div>
        </motion.div>
      )}
    </AnimatePresence>
  );
};

export default IncomeForm;
