import React, { useState, useEffect, useId, useMemo, useRef } from 'react';
import { format, subDays } from 'date-fns';
import { motion, AnimatePresence } from 'motion/react';
import { X, Calculator, AlertTriangle } from 'lucide-react';
import { formatCurrency, parseLocalDate } from '../utils/format';
import {
  fromCents,
  resolveIncomeAllocation,
  toCents,
} from '../utils/budgetMath';
import { getPrimaryWalletId } from '../utils/ledgerStart';
import InlineCalculator from './InlineCalculator';
import './IncomeForm.css';

const PRESET_OPTIONS = [
  { id: 'split_50_50', allocation: 'split', label: '50/50 Split' },
  { id: 'wants', allocation: 'wants', label: 'Wants' },
  { id: 'emergency', allocation: 'emergency', label: 'Emergency' },
  { id: 'grocery', allocation: 'grocery', label: 'Grocery' },
  { id: 'utilities', allocation: 'utilities', label: 'Utilities / Bills' },
  { id: 'sinking', allocation: 'sinking', label: 'Sinking Fund' },
  { id: 'split_custom', allocation: 'split', label: 'Custom Split' },
  { id: 'next_month', allocation: 'next_month', label: 'Next Month' },
  { id: 'exclude', allocation: 'exclude', label: 'Decide Later' },
  { id: 'budget', allocation: 'budget', label: 'Monthly Budget' },
];

const EMPTY_SPLIT_DRAFT = {
  wants: '',
  grocery: '',
  utilities: '',
  emergency: '',
  sinking: '',
  sinking_fund_id: '',
  next_month: '',
};

function isExactHalfSplit(amountCents, splits) {
  if (!splits || amountCents <= 0) return false;
  const wantsCents = toCents(splits.wants);
  const emergencyCents = toCents(splits.emergency);
  const groceryCents = toCents(splits.grocery);
  const utilitiesCents = toCents(splits.utilities);
  const sinkingCents = toCents(splits.sinking);
  const nextMonthCents = toCents(splits.next_month);
  if (groceryCents !== 0 || utilitiesCents !== 0 || sinkingCents !== 0 || nextMonthCents !== 0) {
    return false;
  }
  const halfWants = Math.round(amountCents / 2);
  return wantsCents === halfWants && emergencyCents === amountCents - halfWants;
}

function formatInputVal(val) {
  const num = Number(val);
  if (!Number.isFinite(num) || num <= 0) return '';
  return String(num);
}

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
  const splitSinkingFieldId = `income-split-sinking-${uid}`;

  const [amount, setAmount] = useState('');
  const [description, setDescription] = useState('');
  const [walletId, setWalletId] = useState('');
  const [walletError, setWalletError] = useState('');
  const [date, setDate] = useState(format(new Date(), 'yyyy-MM-dd'));
  const [selectedPreset, setSelectedPreset] = useState('exclude');
  const [budgetAllocation, setBudgetAllocation] = useState('exclude');
  const [sinkingFundId, setSinkingFundId] = useState('');
  const [splitDraft, setSplitDraft] = useState(EMPTY_SPLIT_DRAFT);
  const [showCalc, setShowCalc] = useState(false);
  const amountInputRef = useRef(null);
  const isEditing = Boolean(income?.id);

  const activeSinkingFunds = useMemo(
    () => (sinkingFunds || []).filter((f) => f.is_active !== false),
    [sinkingFunds],
  );

  useEffect(() => {
    if (!isOpen) {
      setShowCalc(false);
      setWalletError('');
      return;
    }

    const defaultFundId = activeSinkingFunds[0]?.id || '';

    if (income) {
      const amtStr =
        income.amount !== undefined && income.amount !== null ? String(income.amount) : '';
      setAmount(amtStr);
      setDescription(income.description || '');
      setWalletId(income.wallet_id || getPrimaryWalletId(wallets) || '');
      const rawDate = income.income_date || income.date;
      setDate(
        rawDate
          ? format(parseLocalDate(rawDate), 'yyyy-MM-dd')
          : defaultDate
            ? format(parseLocalDate(defaultDate), 'yyyy-MM-dd')
            : format(new Date(), 'yyyy-MM-dd'),
      );
      const activeFundIds = new Set(activeSinkingFunds.map((f) => f.id));
      const alloc = resolveIncomeAllocation(income);
      setBudgetAllocation(alloc);
      setSinkingFundId(
        income.sinking_fund_id && activeFundIds.has(income.sinking_fund_id)
          ? income.sinking_fund_id
          : '',
      );

      if (alloc === 'split') {
        const rawSplits = income.allocation_splits || {};
        const amountCents = Math.max(0, toCents(income.amount));
        const halfMatch = isExactHalfSplit(amountCents, rawSplits);
        const rawSplitFundId = rawSplits.sinking_fund_id || income.sinking_fund_id || '';
        setSelectedPreset(halfMatch ? 'split_50_50' : 'split_custom');
        setSplitDraft({
          wants: formatInputVal(rawSplits.wants),
          grocery: formatInputVal(rawSplits.grocery),
          utilities: formatInputVal(rawSplits.utilities),
          emergency: formatInputVal(rawSplits.emergency),
          sinking: formatInputVal(rawSplits.sinking),
          sinking_fund_id:
            rawSplitFundId && activeFundIds.has(rawSplitFundId) ? rawSplitFundId : '',
          next_month: formatInputVal(rawSplits.next_month),
        });
      } else {
        setSelectedPreset(alloc);
        setSplitDraft({ ...EMPTY_SPLIT_DRAFT, sinking_fund_id: '' });
      }
    } else {
      setAmount('');
      setDescription('');
      setWalletId(getPrimaryWalletId(wallets) || '');
      setDate(
        defaultDate
          ? format(parseLocalDate(defaultDate), 'yyyy-MM-dd')
          : format(new Date(), 'yyyy-MM-dd'),
      );
      setSelectedPreset('exclude');
      setBudgetAllocation('exclude');
      setSinkingFundId(defaultFundId);
      setSplitDraft({ ...EMPTY_SPLIT_DRAFT, sinking_fund_id: defaultFundId });
    }
    setWalletError('');
    setShowCalc(false);
  }, [income, wallets, activeSinkingFunds, defaultDate, isOpen]);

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

  const totalAmountCents = Math.max(0, toCents(amount));
  const autoHalfSplit = useMemo(() => {
    const wantsCents = Math.round(totalAmountCents / 2);
    const emergencyCents = totalAmountCents - wantsCents;
    return {
      wantsCents,
      emergencyCents,
      wants: wantsCents / 100,
      emergency: emergencyCents / 100,
    };
  }, [totalAmountCents]);

  const splitSinkingCents = Math.max(0, toCents(splitDraft.sinking));
  const customSplitSumCents =
    Math.max(0, toCents(splitDraft.wants)) +
    Math.max(0, toCents(splitDraft.grocery)) +
    Math.max(0, toCents(splitDraft.utilities)) +
    Math.max(0, toCents(splitDraft.emergency)) +
    splitSinkingCents +
    Math.max(0, toCents(splitDraft.next_month));
  const customRemainingCents = totalAmountCents - customSplitSumCents;

  const handleSelectPreset = (opt) => {
    setSelectedPreset(opt.id);
    setBudgetAllocation(opt.allocation);
    setWalletError('');
    if (opt.allocation === 'sinking' && !sinkingFundId && activeSinkingFunds[0]?.id) {
      setSinkingFundId(activeSinkingFunds[0].id);
    }
    if (opt.id === 'split_custom' && !splitDraft.sinking_fund_id && activeSinkingFunds[0]?.id) {
      setSplitDraft((prev) => ({
        ...prev,
        sinking_fund_id: activeSinkingFunds[0].id,
      }));
    }
  };

  const handlePutRestIn = (bucket) => {
    if (customRemainingCents <= 0) return;
    setSplitDraft((prev) => {
      const currentCents = Math.max(0, toCents(prev[bucket]));
      const nextVal = fromCents(currentCents + customRemainingCents);
      return { ...prev, [bucket]: String(nextVal) };
    });
  };

  const submitIncome = (keepOpen = false) => {
    const numericAmount = Number(amount);
    if (!numericAmount || numericAmount <= 0) {
      setWalletError('Enter an amount greater than zero.');
      amountInputRef.current?.focus();
      return;
    }

    const resolvedWalletId = isEditing
      ? income.wallet_id
      : walletId || getPrimaryWalletId(wallets);
    if (!resolvedWalletId) {
      setWalletError('No active wallet is available. Please refresh and try again.');
      return;
    }
    if (budgetAllocation === 'sinking' && !sinkingFundId) {
      setWalletError('Select a sinking fund for this deposit, or choose another destination.');
      return;
    }

    let allocationSplitsPayload = null;
    if (budgetAllocation === 'split') {
      if (selectedPreset === 'split_50_50') {
        allocationSplitsPayload = {
          wants: autoHalfSplit.wants,
          grocery: 0,
          utilities: 0,
          emergency: autoHalfSplit.emergency,
          sinking: 0,
          sinking_fund_id: null,
          next_month: 0,
        };
      } else {
        if (customSplitSumCents > totalAmountCents) {
          setWalletError('Split amounts cannot exceed the total income amount.');
          return;
        }
        if (splitSinkingCents > 0 && !splitDraft.sinking_fund_id) {
          setWalletError('Select a target sinking fund for the Sinking Fund split.');
          return;
        }
        allocationSplitsPayload = {
          wants: fromCents(Math.max(0, toCents(splitDraft.wants))),
          grocery: fromCents(Math.max(0, toCents(splitDraft.grocery))),
          utilities: fromCents(Math.max(0, toCents(splitDraft.utilities))),
          emergency: fromCents(Math.max(0, toCents(splitDraft.emergency))),
          sinking: fromCents(splitSinkingCents),
          sinking_fund_id: splitSinkingCents > 0 ? splitDraft.sinking_fund_id || null : null,
          next_month: fromCents(Math.max(0, toCents(splitDraft.next_month))),
        };
      }
    }

    setWalletError('');

    const payload = {
      amount: numericAmount,
      description,
      wallet_id: resolvedWalletId,
      income_date: date,
      budget_allocation: budgetAllocation,
      sinking_fund_id: budgetAllocation === 'sinking' ? sinkingFundId || null : null,
      allocation_splits: budgetAllocation === 'split' ? allocationSplitsPayload : null,
    };

    if (keepOpen && !isEditing) {
      onSave(payload, { keepOpen: true });
      setAmount('');
      setDescription('');
      setShowCalc(false);
      if (selectedPreset === 'split_custom') {
        setSplitDraft((prev) => ({
          ...EMPTY_SPLIT_DRAFT,
          sinking_fund_id: prev.sinking_fund_id || activeSinkingFunds[0]?.id || '',
        }));
      }
      requestAnimationFrame(() => {
        amountInputRef.current?.focus();
      });
    } else {
      onSave(payload);
    }
  };

  const handleSubmit = (e) => {
    e.preventDefault();
    submitIncome(false);
  };

  const handleOverlayClick = (e) => {
    if (e.target === e.currentTarget) {
      onClose();
    }
  };

  const isArchivedDate = Boolean(date && date < '2026-12-01');
  const todayStr = format(new Date(), 'yyyy-MM-dd');
  const yesterdayStr = format(subDays(new Date(), 1), 'yyyy-MM-dd');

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
              <h2 id={titleId}>{isEditing ? 'Edit Income' : 'Add Income'}</h2>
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
                      ref={amountInputRef}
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
                <div className="ww-inc-label-row">
                  <label htmlFor={dateFieldId}>Date</label>
                  <div className="ww-inc-date-pills" role="group" aria-label="Quick date shortcuts">
                    <button
                      type="button"
                      className={`ww-inc-date-pill ${date === todayStr ? 'active' : ''}`}
                      onClick={() => setDate(todayStr)}
                      aria-pressed={date === todayStr}
                    >
                      Today
                    </button>
                    <button
                      type="button"
                      className={`ww-inc-date-pill ${date === yesterdayStr ? 'active' : ''}`}
                      onClick={() => setDate(yesterdayStr)}
                      aria-pressed={date === yesterdayStr}
                    >
                      Yesterday
                    </button>
                  </div>
                </div>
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
                  {PRESET_OPTIONS.map((opt) => (
                    <button
                      key={opt.id}
                      type="button"
                      className={`ww-inc-alloc-chip ${selectedPreset === opt.id ? 'active' : ''}`}
                      onClick={() => handleSelectPreset(opt)}
                    >
                      {opt.label}
                    </button>
                  ))}
                </div>
              </div>

              {selectedPreset === 'split_50_50' && (
                <div className="ww-inc-split-summary" role="status">
                  <span>50/50 Split Preview:</span>
                  <strong className="tabular-nums">
                    {formatCurrency(autoHalfSplit.wants)} Wants · {formatCurrency(autoHalfSplit.emergency)} Emergency
                  </strong>
                </div>
              )}

              {selectedPreset === 'split_custom' && (
                <div className="ww-inc-split-box">
                  <div className="ww-inc-split-head">
                    <span>Custom Split Amounts</span>
                    <span
                      className={`ww-inc-split-rem tabular-nums ${
                        customRemainingCents < 0 ? 'is-over' : customRemainingCents === 0 ? 'is-exact' : ''
                      }`}
                    >
                      Remaining: {formatCurrency(fromCents(customRemainingCents))}
                    </span>
                  </div>

                  <div className="ww-inc-split-grid">
                    <label className="ww-inc-split-item">
                      <span>Wants (₱)</span>
                      <input
                        type="number"
                        min="0"
                        step="0.01"
                        placeholder="0.00"
                        value={splitDraft.wants}
                        onChange={(e) =>
                          setSplitDraft((prev) => ({ ...prev, wants: e.target.value }))
                        }
                      />
                    </label>
                    <label className="ww-inc-split-item">
                      <span>Grocery (₱)</span>
                      <input
                        type="number"
                        min="0"
                        step="0.01"
                        placeholder="0.00"
                        value={splitDraft.grocery}
                        onChange={(e) =>
                          setSplitDraft((prev) => ({ ...prev, grocery: e.target.value }))
                        }
                      />
                    </label>
                    <label className="ww-inc-split-item">
                      <span>Utilities / Bills (₱)</span>
                      <input
                        type="number"
                        min="0"
                        step="0.01"
                        placeholder="0.00"
                        value={splitDraft.utilities}
                        onChange={(e) =>
                          setSplitDraft((prev) => ({ ...prev, utilities: e.target.value }))
                        }
                      />
                    </label>
                    <label className="ww-inc-split-item">
                      <span>Emergency (₱)</span>
                      <input
                        type="number"
                        min="0"
                        step="0.01"
                        placeholder="0.00"
                        value={splitDraft.emergency}
                        onChange={(e) =>
                          setSplitDraft((prev) => ({ ...prev, emergency: e.target.value }))
                        }
                      />
                    </label>
                    <label className="ww-inc-split-item">
                      <span>Sinking Fund (₱)</span>
                      <input
                        type="number"
                        min="0"
                        step="0.01"
                        placeholder="0.00"
                        value={splitDraft.sinking}
                        onChange={(e) =>
                          setSplitDraft((prev) => ({ ...prev, sinking: e.target.value }))
                        }
                      />
                    </label>
                    <label className="ww-inc-split-item">
                      <span>Next Month (₱)</span>
                      <input
                        type="number"
                        min="0"
                        step="0.01"
                        placeholder="0.00"
                        value={splitDraft.next_month}
                        onChange={(e) =>
                          setSplitDraft((prev) => ({ ...prev, next_month: e.target.value }))
                        }
                      />
                    </label>
                  </div>

                  {splitSinkingCents > 0 && (
                    <div className="ww-inc-field">
                      <label htmlFor={splitSinkingFieldId}>Target Sinking Fund</label>
                      <select
                        id={splitSinkingFieldId}
                        value={splitDraft.sinking_fund_id}
                        onChange={(e) =>
                          setSplitDraft((prev) => ({ ...prev, sinking_fund_id: e.target.value }))
                        }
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

                  <div className="ww-inc-split-quick">
                    <button
                      type="button"
                      className="ww-inc-quick-btn"
                      disabled={customRemainingCents <= 0}
                      onClick={() => handlePutRestIn('wants')}
                    >
                      Put rest in Wants
                    </button>
                    <button
                      type="button"
                      className="ww-inc-quick-btn"
                      disabled={customRemainingCents <= 0}
                      onClick={() => handlePutRestIn('emergency')}
                    >
                      Put rest in Emergency
                    </button>
                  </div>
                </div>
              )}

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

              <div className="ww-inc-actions" style={{ flexWrap: 'wrap' }}>
                <button type="button" onClick={onClose} className="ww-inc-cancel">
                  Cancel
                </button>
                {!isEditing && (
                  <button
                    type="button"
                    onClick={() => submitIncome(true)}
                    className="ww-inc-cancel"
                    style={{
                      borderColor: 'rgba(40, 201, 145, 0.4)',
                      color: '#35D49A',
                      background: 'rgba(40, 201, 145, 0.1)',
                    }}
                  >
                    Save &amp; Add Another
                  </button>
                )}
                <button type="submit" className="ww-inc-save">
                  {isEditing ? 'Save Changes' : 'Save Income'}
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
