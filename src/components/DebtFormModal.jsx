import React, { useState, useEffect, useId, useRef } from 'react';
import { format, subDays } from 'date-fns';
import { motion, AnimatePresence } from 'motion/react';
import {
  X,
  Calculator,
  HandCoins,
  Wallet,
  ArrowDownLeft,
  ArrowUpRight,
  Paperclip,
  Trash2,
} from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import {
  deleteReceipt,
  getReceiptSignedUrl,
  MAX_RECEIPT_BYTES,
  uploadReceipt,
} from '../utils/receiptStorage';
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
  const { user } = useAuth();
  const uid = useId();
  const titleId = `debt-modal-title-${uid}`;
  const amountId = `debt-amount-${uid}`;
  const borrowerId = `debt-borrower-${uid}`;
  const descId = `debt-desc-${uid}`;
  const lentDateId = `debt-lent-date-${uid}`;
  const dueDateId = `debt-due-date-${uid}`;
  const allocId = `debt-default-alloc-${uid}`;
  const receiptInputRef = useRef(null);

  const [direction, setDirection] = useState('owed_to_me');
  const [borrowerName, setBorrowerName] = useState('');
  const [amount, setAmount] = useState('');
  const [description, setDescription] = useState('');
  const [lentDate, setLentDate] = useState(todayLocalYmd());
  const [dueDate, setDueDate] = useState('');
  const [defaultTrackAsIncome, setDefaultTrackAsIncome] = useState(false);
  const [defaultIncomeAllocation, setDefaultIncomeAllocation] = useState('exclude');
  const [receiptPath, setReceiptPath] = useState(null);
  const [receiptUrl, setReceiptUrl] = useState('');
  const [receiptUploading, setReceiptUploading] = useState(false);
  const [receiptError, setReceiptError] = useState('');
  const [receiptLightboxOpen, setReceiptLightboxOpen] = useState(false);
  const [showCalc, setShowCalc] = useState(false);
  const [formError, setFormError] = useState('');
  const [submitting, setSubmitting] = useState(false);

  const isIOwe = direction === 'i_owe';

  useEffect(() => {
    if (!isOpen) {
      setShowCalc(false);
      setFormError('');
      setSubmitting(false);
      setReceiptLightboxOpen(false);
      setReceiptError('');
      return;
    }

    if (debt) {
      const debtDir = String(debt.direction || '').toLowerCase() === 'i_owe' ? 'i_owe' : 'owed_to_me';
      setDirection(debtDir);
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
      setDefaultTrackAsIncome(debtDir === 'i_owe' ? false : Boolean(debt.default_track_as_income));
      setDefaultIncomeAllocation(debt.default_income_allocation || 'exclude');
      const existingPath = debt.receipt_path || null;
      setReceiptPath(existingPath);
      setReceiptUrl('');
      if (existingPath) {
        getReceiptSignedUrl(existingPath).then((res) => {
          if (!res?.error && res?.url) setReceiptUrl(res.url);
        });
      }
    } else {
      setDirection('owed_to_me');
      setBorrowerName('');
      setAmount('');
      setDescription('');
      setLentDate(todayLocalYmd());
      setDueDate('');
      setDefaultTrackAsIncome(false);
      setDefaultIncomeAllocation('exclude');
      setReceiptPath(null);
      setReceiptUrl('');
    }
    setReceiptError('');
    setReceiptLightboxOpen(false);
    setFormError('');
    setShowCalc(false);
    setSubmitting(false);
  }, [debt, isOpen]);

  useEffect(() => {
    if (!isOpen) return undefined;
    const handleKeyDown = (e) => {
      if (e.key === 'Escape') {
        if (receiptLightboxOpen) {
          e.stopPropagation();
          setReceiptLightboxOpen(false);
          return;
        }
        if (!submitting) onClose();
      }
    };
    document.addEventListener('keydown', handleKeyDown);
    return () => document.removeEventListener('keydown', handleKeyDown);
  }, [isOpen, onClose, submitting, receiptLightboxOpen]);

  const handleReceiptPick = async (e) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    if (file.size > MAX_RECEIPT_BYTES) {
      setReceiptError('Receipt image must be 5 MB or smaller.');
      return;
    }
    if (!user?.id) {
      setReceiptError('Sign in required to attach receipts.');
      return;
    }
    setReceiptError('');
    setReceiptUploading(true);
    try {
      const recordId =
        debt?.id ||
        (typeof crypto !== 'undefined' && crypto.randomUUID
          ? crypto.randomUUID()
          : `tmp-${Date.now()}`);
      const res = await uploadReceipt(file, { userId: user.id, kind: 'debt', recordId });
      if (res?.error || !res?.path) {
        setReceiptError(res?.error || 'Failed to upload receipt.');
        return;
      }
      setReceiptPath(res.path);
      const signed = await getReceiptSignedUrl(res.path);
      if (signed?.url) setReceiptUrl(signed.url);
    } finally {
      setReceiptUploading(false);
    }
  };

  const handleReceiptRemove = async () => {
    const toRemove = receiptPath;
    setReceiptPath(null);
    setReceiptUrl('');
    setReceiptError('');
    setReceiptLightboxOpen(false);
    if (toRemove) {
      await deleteReceipt(toRemove);
    }
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    const trimmedBorrower = borrowerName.trim();
    const numericAmount = Number(amount);

    if (!trimmedBorrower) {
      setFormError(isIOwe ? 'Lender name is required.' : 'Borrower name is required.');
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
        direction,
        borrower_name: trimmedBorrower,
        amount: numericAmount,
        description: description.trim() || null,
        lent_date: lentDate || todayLocalYmd(),
        due_date: dueDate || null,
        default_track_as_income: isIOwe ? false : defaultTrackAsIncome,
        default_income_allocation:
          !isIOwe && defaultTrackAsIncome ? defaultIncomeAllocation : 'exclude',
        receipt_path: receiptPath || null,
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
              <h2 id={titleId}>
                {debt ? 'Edit Debt' : isIOwe ? 'Add Debt (I Owe)' : 'Add Debt (Owed to Me)'}
              </h2>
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
                <label>Direction</label>
                <div className="ww-class-toggle" role="radiogroup" aria-label="Debt direction">
                  <button
                    type="button"
                    role="radio"
                    aria-checked={!isIOwe}
                    className={`ww-class-btn ${!isIOwe ? 'is-essential' : ''}`}
                    onClick={() => setDirection('owed_to_me')}
                  >
                    <ArrowDownLeft size={14} aria-hidden="true" />
                    <span>Owed to Me</span>
                  </button>
                  <button
                    type="button"
                    role="radio"
                    aria-checked={isIOwe}
                    className={`ww-class-btn ${isIOwe ? 'is-wants' : ''}`}
                    onClick={() => {
                      setDirection('i_owe');
                      setDefaultTrackAsIncome(false);
                    }}
                  >
                    <ArrowUpRight size={14} aria-hidden="true" />
                    <span>I Owe</span>
                  </button>
                </div>
              </div>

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
                <label htmlFor={borrowerId}>{isIOwe ? 'Lender Name' : 'Borrower Name'}</label>
                <input
                  id={borrowerId}
                  type="text"
                  value={borrowerName}
                  onChange={(e) => setBorrowerName(e.target.value)}
                  placeholder={isIOwe ? 'Who do you owe?' : 'Who owes you?'}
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
                  placeholder={
                    isIOwe
                      ? 'e.g. Rent advance, split dinner'
                      : 'e.g. Dinner split, Grab fare, short-term loan'
                  }
                />
              </div>

              <div className="ww-form-row">
                <div className="ww-field">
                  <div className="ww-field-label-row">
                    <label htmlFor={lentDateId}>{isIOwe ? 'Borrowed Date' : 'Lent Date'}</label>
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

              {isIOwe ? (
                <div className="ww-receipt-card" role="note">
                  <span className="ww-receipt-hint">
                    When you settle this debt, you can optionally log each repayment as an Expense (Essential or Wants).
                  </span>
                </div>
              ) : (
                <>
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
                </>
              )}

              <div className="ww-field">
                <div className="ww-field-label-row">
                  <label>Receipt Photo (optional, max 5 MB)</label>
                  <button
                    type="button"
                    className="ww-date-pill"
                    disabled={receiptUploading || submitting}
                    onClick={() => receiptInputRef.current?.click()}
                  >
                    <Paperclip
                      size={11}
                      style={{ marginRight: 4, verticalAlign: -1 }}
                      aria-hidden="true"
                    />
                    {receiptUploading ? 'Uploading...' : receiptPath ? 'Replace' : 'Attach'}
                  </button>
                  <input
                    ref={receiptInputRef}
                    type="file"
                    accept="image/*"
                    className="ww-sr-only"
                    onChange={handleReceiptPick}
                    aria-label="Attach receipt photo"
                  />
                </div>
                {receiptError && (
                  <p className="ww-form-error" role="alert">
                    {receiptError}
                  </p>
                )}
                {receiptPath && (
                  <div className="ww-receipt-preview-row">
                    {receiptUrl ? (
                      <button
                        type="button"
                        className="ww-receipt-thumb-btn"
                        onClick={() => setReceiptLightboxOpen(true)}
                        title="View full receipt"
                      >
                        <img src={receiptUrl} alt="Receipt thumbnail" className="ww-receipt-thumb" />
                      </button>
                    ) : (
                      <span className="ww-receipt-hint">Receipt attached</span>
                    )}
                    <button
                      type="button"
                      className="ww-split-remove-btn"
                      onClick={handleReceiptRemove}
                      aria-label="Remove receipt photo"
                      title="Remove receipt"
                    >
                      <Trash2 size={14} aria-hidden="true" />
                    </button>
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
                <button
                  type="submit"
                  className="ww-btn-save"
                  disabled={submitting || receiptUploading}
                >
                  {submitting ? 'Saving...' : debt ? 'Save Changes' : 'Save Debt'}
                </button>
              </div>
            </form>

            {receiptLightboxOpen && receiptUrl && (
              <div
                className="ww-lightbox-backdrop"
                role="dialog"
                aria-modal="true"
                aria-label="Receipt full view"
                onClick={() => setReceiptLightboxOpen(false)}
              >
                <button
                  type="button"
                  className="ww-lightbox-close"
                  onClick={() => setReceiptLightboxOpen(false)}
                  aria-label="Close receipt viewer"
                >
                  <X size={20} />
                </button>
                <img
                  src={receiptUrl}
                  alt="Attached receipt"
                  className="ww-lightbox-img"
                  onClick={(e) => e.stopPropagation()}
                />
              </div>
            )}
          </motion.div>
        </motion.div>
      )}
    </AnimatePresence>
  );
};

export default DebtFormModal;
