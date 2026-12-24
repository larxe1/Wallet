import React, { useState, useEffect, useId, useMemo } from 'react';
import { format, subDays } from 'date-fns';
import { motion, AnimatePresence } from 'motion/react';
import { X, Calculator, HandCoins, Wallet, Receipt, ShieldCheck, Sparkles } from 'lucide-react';
import { formatCurrency } from '../utils/format';
import { fromCents, toCents, todayLocalYmd } from '../utils/budgetMath';
import { getPrimaryWalletId } from '../utils/ledgerStart';
import InlineCalculator from './InlineCalculator';
import './ExpenseForm.css';
import './IncomeForm.css';
import '../pages/Debts.css';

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

const DebtSettleModal = ({
  isOpen,
  onClose,
  onConfirm,
  debt,
  wallets = [],
  sinkingFunds = [],
  categories = [],
  paymentMethods = [],
}) => {
  const uid = useId();
  const titleId = `debt-settle-title-${uid}`;
  const amountId = `debt-settle-amount-${uid}`;
  const dateId = `debt-settle-date-${uid}`;
  const noteId = `debt-settle-note-${uid}`;
  const walletFieldId = `debt-settle-wallet-${uid}`;
  const allocFieldId = `debt-settle-alloc-${uid}`;
  const sinkingFieldId = `debt-settle-sinking-${uid}`;
  const splitSinkingFieldId = `debt-settle-split-sinking-${uid}`;
  const expCatFieldId = `debt-settle-exp-cat-${uid}`;
  const expPmFieldId = `debt-settle-exp-pm-${uid}`;

  const [amount, setAmount] = useState('');
  const [paidDate, setPaidDate] = useState(todayLocalYmd());
  const [note, setNote] = useState('');
  const [trackAsIncome, setTrackAsIncome] = useState(false);
  const [trackAsExpense, setTrackAsExpense] = useState(false);
  const [expCategoryId, setExpCategoryId] = useState('');
  const [expPaymentMethodId, setExpPaymentMethodId] = useState('');
  const [expClass, setExpClass] = useState('non_essential');
  const [walletId, setWalletId] = useState('');
  const [selectedPreset, setSelectedPreset] = useState('exclude');
  const [budgetAllocation, setBudgetAllocation] = useState('exclude');
  const [sinkingFundId, setSinkingFundId] = useState('');
  const [splitDraft, setSplitDraft] = useState(EMPTY_SPLIT_DRAFT);
  const [showCalc, setShowCalc] = useState(false);
  const [formError, setFormError] = useState('');
  const [submitting, setSubmitting] = useState(false);

  const isIOwe = String(debt?.direction || '').toLowerCase() === 'i_owe';

  const activeSinkingFunds = useMemo(
    () => (sinkingFunds || []).filter((f) => f && f.is_active !== false),
    [sinkingFunds],
  );

  const remainingAmount = useMemo(() => {
    if (!debt) return 0;
    const totalCents = Math.max(0, toCents(debt.amount));
    const paidCents = Math.max(0, toCents(debt.paid_amount));
    return fromCents(Math.max(0, totalCents - paidCents));
  }, [debt]);

  useEffect(() => {
    if (!isOpen || !debt) {
      setShowCalc(false);
      setFormError('');
      setSubmitting(false);
      return;
    }

    const defaultFundId = activeSinkingFunds[0]?.id || '';
    const rem = fromCents(Math.max(0, toCents(debt.amount) - toCents(debt.paid_amount)));
    setAmount(rem > 0 ? String(rem) : String(debt.amount || ''));
    setPaidDate(todayLocalYmd());
    setNote('');
    const debtIsIOwe = String(debt.direction || '').toLowerCase() === 'i_owe';
    setTrackAsIncome(debtIsIOwe ? false : Boolean(debt.default_track_as_income));
    setTrackAsExpense(false);
    setExpCategoryId(categories[0]?.id || '');
    setExpPaymentMethodId(paymentMethods[0]?.id || '');
    setExpClass('non_essential');
    setWalletId(getPrimaryWalletId(wallets) || '');

    const rawAlloc = String(debt.default_income_allocation || 'exclude').toLowerCase();
    if (rawAlloc === 'split') {
      setSelectedPreset('split_50_50');
      setBudgetAllocation('split');
    } else if (PRESET_OPTIONS.some((o) => o.id === rawAlloc)) {
      setSelectedPreset(rawAlloc);
      setBudgetAllocation(rawAlloc);
    } else {
      setSelectedPreset('exclude');
      setBudgetAllocation('exclude');
    }
    setSinkingFundId(defaultFundId);
    setSplitDraft({ ...EMPTY_SPLIT_DRAFT, sinking_fund_id: defaultFundId });
    setFormError('');
    setShowCalc(false);
    setSubmitting(false);
  }, [isOpen, debt, wallets, activeSinkingFunds, categories, paymentMethods]);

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
    setFormError('');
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

  const handleSubmit = async (e) => {
    e.preventDefault();
    const numericAmount = Number(amount);
    if (!Number.isFinite(numericAmount) || numericAmount <= 0) {
      setFormError('Payment amount must be greater than zero.');
      return;
    }

    let resolvedWalletId = null;
    let allocationSplitsPayload = null;

    if (isIOwe) {
      if (trackAsExpense) {
        resolvedWalletId = walletId || getPrimaryWalletId(wallets);
        if (!resolvedWalletId) {
          setFormError('Select a wallet to log this repayment as an expense.');
          return;
        }
        if (!expCategoryId) {
          setFormError('Select a category for the linked expense.');
          return;
        }
        if (!expPaymentMethodId) {
          setFormError('Select a payment method for the linked expense.');
          return;
        }
      }

      setFormError('');
      setSubmitting(true);
      try {
        const result = await onConfirm({
          amount: numericAmount,
          paidDate: paidDate || todayLocalYmd(),
          note: note.trim() || null,
          trackAsIncome: false,
          track_as_expense: trackAsExpense,
          category_id: trackAsExpense ? expCategoryId : null,
          payment_method_id: trackAsExpense ? expPaymentMethodId : null,
          expense_class: trackAsExpense ? expClass : null,
          walletId: trackAsExpense ? resolvedWalletId : null,
        });
        if (result?.error) {
          setFormError(result.error);
        }
      } finally {
        setSubmitting(false);
      }
      return;
    }

    if (trackAsIncome) {
      resolvedWalletId = walletId || getPrimaryWalletId(wallets);
      if (!resolvedWalletId) {
        setFormError('Select a wallet to record this repayment as income.');
        return;
      }
      if (budgetAllocation === 'sinking' && !sinkingFundId) {
        setFormError('Select a sinking fund for this deposit, or choose another destination.');
        return;
      }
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
            setFormError('Split amounts cannot exceed the payment amount.');
            return;
          }
          if (splitSinkingCents > 0 && !splitDraft.sinking_fund_id) {
            setFormError('Select a target sinking fund for the Sinking Fund split.');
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
    }

    setFormError('');
    setSubmitting(true);
    try {
      const result = await onConfirm({
        amount: numericAmount,
        paidDate: paidDate || todayLocalYmd(),
        note: note.trim() || null,
        trackAsIncome,
        incomeAllocation: trackAsIncome ? budgetAllocation : null,
        sinkingFundId: trackAsIncome && budgetAllocation === 'sinking' ? sinkingFundId || null : null,
        allocationSplits: trackAsIncome && budgetAllocation === 'split' ? allocationSplitsPayload : null,
        walletId: resolvedWalletId,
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
      {isOpen && debt && (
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
              <h2 id={titleId}>{isIOwe ? 'Record Payment Made' : 'Record Repayment'}</h2>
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
              <div className="ww-debt-settle-summary">
                <div>
                  <span className="ww-debt-settle-borrower">
                    {debt.borrower_name}
                    {isIOwe ? ' (I Owe)' : ''}
                  </span>
                  {debt.description && (
                    <span className="ww-debt-settle-desc">{debt.description}</span>
                  )}
                </div>
                <div className="ww-debt-settle-figures tabular-nums">
                  <span>Remaining: {formatCurrency(remainingAmount)}</span>
                  <small>
                    Paid {formatCurrency(debt.paid_amount)} of {formatCurrency(debt.amount)}
                  </small>
                </div>
              </div>

              <div className="ww-field">
                <div className="ww-field-label-row">
                  <label htmlFor={amountId}>Payment Amount (PHP)</label>
                  {remainingAmount > 0 && (
                    <button
                      type="button"
                      className={`ww-date-pill ${Number(amount) === remainingAmount ? 'active' : ''}`}
                      onClick={() => setAmount(String(remainingAmount))}
                    >
                      Full Balance ({formatCurrency(remainingAmount)})
                    </button>
                  )}
                </div>
                <div className="ww-amount-box ww-amount-debt-repay">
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
                      className="ww-amount-input ww-amount-input-repay"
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

                <div className="ww-field">
                  <label htmlFor={noteId}>Note (optional)</label>
                  <input
                    id={noteId}
                    type="text"
                    value={note}
                    onChange={(e) => setNote(e.target.value)}
                    placeholder="e.g. GCash, partial"
                  />
                </div>
              </div>

              {isIOwe ? (
                <>
                  <div className="ww-field">
                    <label>Accounting Treatment</label>
                    <div
                      className="ww-debt-mode-grid"
                      role="radiogroup"
                      aria-label="How should this payment be tracked?"
                    >
                      <button
                        type="button"
                        role="radio"
                        aria-checked={!trackAsExpense}
                        className={`ww-debt-mode-btn ${!trackAsExpense ? 'is-active' : ''}`}
                        onClick={() => setTrackAsExpense(false)}
                      >
                        <HandCoins size={15} aria-hidden="true" />
                        <span className="ww-debt-mode-copy">
                          <strong>Don&apos;t track</strong>
                          <small>Mark paid without creating an expense</small>
                        </span>
                      </button>
                      <button
                        type="button"
                        role="radio"
                        aria-checked={trackAsExpense}
                        className={`ww-debt-mode-btn ${trackAsExpense ? 'is-active is-income' : ''}`}
                        onClick={() => setTrackAsExpense(true)}
                      >
                        <Receipt size={15} aria-hidden="true" />
                        <span className="ww-debt-mode-copy">
                          <strong>Log repayment as Expense</strong>
                          <small>Creates a linked expense entry</small>
                        </span>
                      </button>
                    </div>
                  </div>

                  {trackAsExpense && (
                    <div className="ww-debt-income-box">
                      {wallets.length > 0 && (
                        <div className="ww-field">
                          <label htmlFor={walletFieldId}>Wallet</label>
                          <select
                            id={walletFieldId}
                            value={walletId}
                            onChange={(e) => setWalletId(e.target.value)}
                            required
                          >
                            <option value="" disabled>
                              Select Wallet
                            </option>
                            {wallets.map((w) => (
                              <option key={w.id} value={w.id}>
                                {w.name}
                              </option>
                            ))}
                          </select>
                        </div>
                      )}

                      <div className="ww-form-row">
                        <div className="ww-field">
                          <label htmlFor={expCatFieldId}>Category</label>
                          <select
                            id={expCatFieldId}
                            value={expCategoryId}
                            onChange={(e) => setExpCategoryId(e.target.value)}
                            required
                          >
                            <option value="" disabled>
                              Select Category
                            </option>
                            {categories.map((c) => (
                              <option key={c.id} value={c.id}>
                                {c.name}
                              </option>
                            ))}
                          </select>
                        </div>

                        <div className="ww-field">
                          <label htmlFor={expPmFieldId}>Payment Method</label>
                          <select
                            id={expPmFieldId}
                            value={expPaymentMethodId}
                            onChange={(e) => setExpPaymentMethodId(e.target.value)}
                            required
                          >
                            <option value="" disabled>
                              Select Method
                            </option>
                            {paymentMethods.map((pm) => (
                              <option key={pm.id} value={pm.id}>
                                {pm.label}
                              </option>
                            ))}
                          </select>
                        </div>
                      </div>

                      <div className="ww-field">
                        <label>Classification</label>
                        <div className="ww-class-toggle" role="radiogroup" aria-label="Expense classification">
                          <button
                            type="button"
                            role="radio"
                            aria-checked={expClass === 'essential'}
                            className={`ww-class-btn ${expClass === 'essential' ? 'is-essential' : ''}`}
                            onClick={() => setExpClass('essential')}
                          >
                            <ShieldCheck size={14} aria-hidden="true" />
                            <span>Essential</span>
                          </button>
                          <button
                            type="button"
                            role="radio"
                            aria-checked={expClass === 'non_essential'}
                            className={`ww-class-btn ${expClass === 'non_essential' ? 'is-wants' : ''}`}
                            onClick={() => setExpClass('non_essential')}
                          >
                            <Sparkles size={14} aria-hidden="true" />
                            <span>Wants</span>
                          </button>
                        </div>
                      </div>
                    </div>
                  )}
                </>
              ) : (
                <>
                  <div className="ww-field">
                    <label>Accounting Treatment</label>
                    <div
                      className="ww-debt-mode-grid"
                      role="radiogroup"
                      aria-label="How should this repayment be tracked?"
                    >
                      <button
                        type="button"
                        role="radio"
                        aria-checked={!trackAsIncome}
                        className={`ww-debt-mode-btn ${!trackAsIncome ? 'is-active' : ''}`}
                        onClick={() => setTrackAsIncome(false)}
                      >
                        <HandCoins size={15} aria-hidden="true" />
                        <span className="ww-debt-mode-copy">
                          <strong>Don&apos;t track</strong>
                          <small>Mark repaid without adding income</small>
                        </span>
                      </button>
                      <button
                        type="button"
                        role="radio"
                        aria-checked={trackAsIncome}
                        className={`ww-debt-mode-btn ${trackAsIncome ? 'is-active is-income' : ''}`}
                        onClick={() => setTrackAsIncome(true)}
                      >
                        <Wallet size={15} aria-hidden="true" />
                        <span className="ww-debt-mode-copy">
                          <strong>Count as Income</strong>
                          <small>Creates an income row &amp; updates wallet</small>
                        </span>
                      </button>
                    </div>
                  </div>

                  {trackAsIncome && (
                    <div className="ww-debt-income-box">
                      {wallets.length > 0 && (
                        <div className="ww-field">
                          <label htmlFor={walletFieldId}>Deposit to Wallet</label>
                          <select
                            id={walletFieldId}
                            value={walletId}
                            onChange={(e) => setWalletId(e.target.value)}
                            required
                          >
                            <option value="" disabled>
                              Select Wallet
                            </option>
                            {wallets.map((w) => (
                              <option key={w.id} value={w.id}>
                                {w.name}
                              </option>
                            ))}
                          </select>
                        </div>
                      )}

                      <div className="ww-field">
                        <label htmlFor={allocFieldId}>Where does this go?</label>
                        <div
                          id={allocFieldId}
                          className="ww-inc-alloc-chips"
                          role="group"
                          aria-label="Income destination"
                        >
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
                            {formatCurrency(autoHalfSplit.wants)} Wants ·{' '}
                            {formatCurrency(autoHalfSplit.emergency)} Emergency
                          </strong>
                        </div>
                      )}

                      {selectedPreset === 'split_custom' && (
                        <div className="ww-inc-split-box">
                          <div className="ww-inc-split-head">
                            <span>Custom Split Amounts</span>
                            <span
                              className={`ww-inc-split-rem tabular-nums ${
                                customRemainingCents < 0
                                  ? 'is-over'
                                  : customRemainingCents === 0
                                    ? 'is-exact'
                                    : ''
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
                            <div className="ww-field">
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
                        <div className="ww-field">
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
                    </div>
                  )}
                </>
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
                  {submitting ? 'Recording...' : 'Record Payment'}
                </button>
              </div>
            </form>
          </motion.div>
        </motion.div>
      )}
    </AnimatePresence>
  );
};

export default DebtSettleModal;
